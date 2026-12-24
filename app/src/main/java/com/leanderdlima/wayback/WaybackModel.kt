package com.leanderdlima.wayback

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.leanderdlima.wayback.core.CapturePolicy
import com.leanderdlima.wayback.core.Climb
import com.leanderdlima.wayback.core.CompassState
import com.leanderdlima.wayback.core.DeadReckoner
import com.leanderdlima.wayback.core.Estimator
import com.leanderdlima.wayback.core.Fix
import com.leanderdlima.wayback.core.FixPolicy
import com.leanderdlima.wayback.core.Geo
import com.leanderdlima.wayback.core.GpsState
import com.leanderdlima.wayback.core.Guidance
import com.leanderdlima.wayback.core.Guide
import com.leanderdlima.wayback.core.PlusCode
import com.leanderdlima.wayback.core.Readout
import com.leanderdlima.wayback.core.Smoother
import com.leanderdlima.wayback.core.Wander
import com.leanderdlima.wayback.data.Archive
import com.leanderdlima.wayback.data.Garage
import com.leanderdlima.wayback.data.Photos
import com.leanderdlima.wayback.data.Prefs
import com.leanderdlima.wayback.data.Settings
import com.leanderdlima.wayback.data.Site
import com.leanderdlima.wayback.data.Source
import com.leanderdlima.wayback.data.Spot
import com.leanderdlima.wayback.data.Store
import com.leanderdlima.wayback.data.Vehicle
import com.leanderdlima.wayback.notify.Watch
import com.leanderdlima.wayback.rig.Rig
import com.leanderdlima.wayback.core.Moon
import com.leanderdlima.wayback.core.Sun
import com.leanderdlima.wayback.sensor.Barometer
import com.leanderdlima.wayback.sensor.HeadingSource
import com.leanderdlima.wayback.sensor.HeadingStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** There is one screen, MAIN. Everything else is a sheet that slides over it. */
enum class Place { MAIN, NOTES, LOG, RECORD, SETTINGS, CODE, MOVE, GARAGE, PHOTO, INSTRUMENTS, DIAL, BACK, PARKING, PHONE, READINGS, TOUCH, PLACES, PLACE, PASS }

/** A position being taken. Readings collect until they agree, time runs out, or the driver walks off. */
data class Capture(
    val spotId: Long,
    val startedAt: Long,
    val previousActive: Long?,
    val phase: Phase = Phase.LISTENING,
    val firstAt: Long? = null,
    val steps: Int = 0,
    /** The record as it was, when this only takes its position again. Undo goes back to it. */
    val before: Spot? = null,
) {
    enum class Phase { LISTENING, REFINING, LOCKED, NO_SKY }
    val running get() = phase == Phase.LISTENING || phase == Phase.REFINING
}

class WaybackModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    private val store = Store(app)
    private val prefs = Prefs(app)
    val photos = Photos(app)
    private val hardware = Rig.hardware(app)
    val positions = hardware.positions
    val compass = hardware.compass

    // ---- state the screens read ----

    var settings by mutableStateOf(prefs.load()); private set
    var spots by mutableStateOf(store.all()); private set
    var sites by mutableStateOf(store.sites()); private set
    var vehicles by mutableStateOf(store.vehicles()); private set
    var pins by mutableStateOf(store.pins()); private set
    /** A place the arrow points at instead of the car. The car stays on record meanwhile. */
    var aim by mutableStateOf(saved.get<Long>("aim")?.let { id -> pins.firstOrNull { it.id == id } }); private set
    /** A place that arrived from outside and has not been accepted yet. */
    var offered by mutableStateOf<com.leanderdlima.wayback.data.Pin?>(null); private set
    /** Percent, while it is low and nothing is charging it. */
    var battery by mutableStateOf<Int?>(null)
    var lowSeen by mutableStateOf(0L)
    val active by derivedStateOf { spots.firstOrNull { it.active } }

    /** Best position of the phone: real, or carried by steps when [gps] says ESTIMATED. */
    var fix by mutableStateOf<Fix?>(null); private set
    var sats by mutableStateOf<Pair<Int, Int>?>(null); private set
    var sky by mutableStateOf<com.leanderdlima.wayback.sensor.Sky?>(null); private set
    var gps by mutableStateOf(GpsState.SEARCHING); private set
    var heading by mutableStateOf(HeadingStatus()); private set
    /** Magnetic to true north, degrees east. Null until any position is known. */
    var declination by mutableStateOf<Float?>(null); private set
    var guidance by mutableStateOf<Guidance?>(null); private set
    var capture by mutableStateOf<Capture?>(null); private set
    /** Ticks once a second, for clocks and ages. */
    var wallNow by mutableStateOf(System.currentTimeMillis()); private set
    var elapsedNow by mutableStateOf(SystemClock.elapsedRealtime()); private set
    /** One-off console line that outranks the usual one. */
    var notice by mutableStateOf<String?>(null); private set
    /** Steps carried since GPS was lost. */
    var strides by mutableStateOf(0); private set
    /** The screen stays lit only while the phone is being used to walk somewhere. */
    var busy by mutableStateOf(false); private set

    /** Called on every step the phone feels. */
    var onStride: (() -> Unit)? = null

    /** Something moved. The drawing loop sleeps until this says otherwise. */
    val wake = Channel<Unit>(Channel.CONFLATED)

    // ---- leaving ----

    /** The record you parked and have not walked away from yet. */
    private var staying by mutableStateOf(prefs.staying?.first)
    private var stayedBefore: Long? = null
    private var strolled = 0
    /** Parked, saved, and still beside the car. There is nothing to find yet, so nothing is pointed at and nobody has arrived. */
    val leaving get() = capture == null && aim == null && staying != null && active.let { it != null && it.id == staying && it.hasPosition }

    private fun stay(id: Long?) { staying = id; strolled = 0; prefs.staying = id?.let { it to System.currentTimeMillis() }; wake.trySend(Unit) }

    /** Looks at the car itself, so it also notices when the arrow is pointing at a place meanwhile. */
    private fun watchLeaving() {
        val car = active ?: return; val f = fix ?: return
        if (staying != car.id || capture != null || !car.hasPosition) return
        if (gps != GpsState.LIVE && gps != GpsState.WEAK && gps != GpsState.ESTIMATED) return
        val margin = kotlin.math.sqrt(f.accuracy * f.accuracy + car.error * car.error)
        if (Guide.left(Geo.distance(f.lat, f.lon, car.lat!!, car.lon!!), margin, settings.arriveM.toDouble())) stay(null)
    }

    // ---- drawers ----

    data class Stop(val place: Place, val id: Long = 0)

    var trail by mutableStateOf(restoreTrail()); private set
    val here get() = trail.last()
    var goingBack by mutableStateOf(false); private set

    private fun restoreTrail(): List<Stop> {
        val known = saved.get<ArrayList<String>>("trail") ?: return listOf(Stop(Place.MAIN))
        return known.map { s -> s.split(':').let { Stop(Place.valueOf(it[0]), it[1].toLong()) } }
            .takeIf { t -> t.all { it.id == 0L || it.place == Place.GARAGE || it.place == Place.PLACE || spots.any { s -> s.id == it.id } } } ?: listOf(Stop(Place.MAIN))
    }

    private fun moveTo(next: List<Stop>, back: Boolean) {
        goingBack = back
        trail = next
        saved["trail"] = ArrayList(next.map { "${it.place}:${it.id}" })
        if (foreground) tune()
    }

    fun open(place: Place, id: Long = 0) { notice = null; moveTo(trail + Stop(place, id), false) }
    fun back() { if (trail.size > 1) moveTo(trail.dropLast(1), true) }
    fun home() { if (trail.size > 1) moveTo(listOf(Stop(Place.MAIN)), true) }

    // ---- lifecycle: the hardware runs only while someone is looking ----

    private var foreground = false
    private var ticker: Job? = null
    private var realFix: Fix? = null
    private val smoother = Smoother()
    private val reckoner = DeadReckoner()
    val wander = Wander()
    val barometer = Barometer(app)
    val torch = com.leanderdlima.wayback.sensor.Torch(app)
    val dusk = com.leanderdlima.wayback.sensor.Dusk(app)
    private var byCar = false
    private var noticeAt = 0L
    private var ground = prefs.ground
    private var opened: Pair<Float, Long>? = null
    /** You against the car, and you against where you opened the app. Null when it cannot be said. */
    var aboveCar by mutableStateOf<Climb?>(null); private set
    val heightKnown get() = ground != null && ground?.spot == active?.id
    var sinceOpening by mutableStateOf<Climb?>(null); private set
    /** Air pressure over the last day, as far as the app was open, and what it is doing. */
    var air by mutableStateOf(prefs.air); private set
    val airTrend by derivedStateOf { com.leanderdlima.wayback.core.Air.trend(air, wallNow) }
    /** You were on another floor than the car, and now you are not. */
    var levelled by mutableStateOf(false); private set
    private var strayed = false
    /** Where the sun stands, and when it next rises or sets. Null until a position is known. */
    var sun by mutableStateOf<Sun.Position?>(null); private set
    /** The moon, for when the sun has gone. */
    var moon by mutableStateOf<Moon.Position?>(null); private set
    var sunNext by mutableStateOf<Sun.Turn?>(null); private set
    private var sunAt = 0L
    /** A course held on the compass. Kept as the needle saw it, so learning true north later does not shift it. */
    private var needle by mutableStateOf(saved.get<Float>("course"))
    /** The held course, from true north. */
    val way: Float? get() = needle?.let { Geo.norm360(it + (declination ?: 0f)) }
    var welcome by mutableStateOf(!prefs.welcomed && !prefs.askedLocation && !positions.precise()); private set
    private var estimator = Estimator()
    private var lastUse = 0L
    private var awaySince = 0L
    private var lastUseHeading = Float.NaN

    init {
        apply(settings)
        viewModelScope.launch { positions.fix.collect { onFix(it) } }
        viewModelScope.launch { positions.sats.collect { sats = it } }
        viewModelScope.launch { positions.sky.collect { sky = it } }
        viewModelScope.launch { compass.status.collect { val was = heading; heading = it; if (it.state != was.state || it.errorDeg != was.errorDeg) refresh() } }
        positions.onRaw = ::onRawFix
        compass.onTurn = { wake.trySend(Unit) }
        compass.onStep = ::onStep
        Watch.onChange = ::reload
    }

    fun resume() {
        val wasOut = !foreground // turning the phone comes through here too
        foreground = true
        lastUse = SystemClock.elapsedRealtime()
        // Pocketed the phone without pressing Done, and back a while later: what is wanted now is the arrow.
        // After only a photo, the page you were on stays open.
        val gone = if (awaySince > 0) lastUse - awaySince else 0L
        if (gone > 30_000 && capture != null) { settle(); if (gone > 120_000) home() }
        // The app sees nothing in a pocket. The clock on the wall is for when Android closed it meanwhile.
        if (wasOut && (gone >= Guide.LEFT_MS || prefs.staying.let { it != null && System.currentTimeMillis() - it.second >= Guide.LEFT_MS })) stay(null)
        awaySince = 0
        barometer.start()
        torch.start()
        tune()
        ticker?.cancel()
        ticker = viewModelScope.launch {
            while (true) {
                tick()
                delay(1000)
            }
        }
    }

    /** Remembered for one thing only: telling you in time how long the walk back is. */
    private fun howFar() { val g = guidance; val s = active; if (s != null && aim == null && g?.distance != null && gps == GpsState.LIVE) prefs.away = s.id to g.distance.toInt() }

    fun pause() {
        foreground = false
        prefs.staying?.let { prefs.staying = it.first to System.currentTimeMillis() }
        howFar()
        if (active?.remindAt != null || later?.isActive == true) { later?.cancel(); watch() }
        awaySince = SystemClock.elapsedRealtime()
        ticker?.cancel()
        positions.stop()
        compass.stop()
        barometer.stop()
        torch.stop()
        dusk.stop()
        opened = null
        // The phone is in a pocket and walking off. Whatever is stored is the car.
        endCapture()
    }

    /** Full rate on the instrument, off in the paperwork. Slower once parked position and phone are at rest. */
    private fun tune() {
        val capturing = capture?.running == true
        when (here.place) {
            Place.MAIN, Place.INSTRUMENTS, Place.READINGS -> { positions.listen(if (capturing || aim != null || active?.hasPosition == true) 1_000 else 2_000); compass.start() }
            Place.NOTES, Place.CODE, Place.MOVE, Place.PLACES, Place.PLACE -> { positions.listen(if (capturing) 1_000 else 3_000); compass.start() }
            Place.SETTINGS, Place.LOG, Place.RECORD, Place.GARAGE, Place.PHOTO, Place.PASS, Place.DIAL, Place.BACK, Place.PARKING, Place.PHONE, Place.TOUCH -> {
                positions.stop()
                // Steps still count on the way back. With nowhere to go, nobody needs the compass behind a sheet of settings.
                if (here.place == Place.PHONE || active != null || aim != null || capture != null) compass.start() else compass.stop()
            }
        }
        // The light sensor only runs for the things that ask it.
        val s = settings
        if (s.torch == com.leanderdlima.wayback.data.TorchButton.DARK && active != null || here.place == Place.READINGS ||
            s.detail == com.leanderdlima.wayback.data.Detail.FULL && com.leanderdlima.wayback.data.Extra.LIGHT in s.extras) dusk.start() else dusk.stop()
        refresh()
    }

    // ---- places ----

    fun savePin(name: String) { val f = fix ?: return; store.save(com.leanderdlima.wayback.data.Pin(name = name, lat = f.lat, lon = f.lon, accuracy = f.accuracy, created = System.currentTimeMillis())); pins = store.pins() }
    fun rename(p: com.leanderdlima.wayback.data.Pin, name: String) { store.save(p.copy(name = name)); pins = store.pins(); if (aim?.id == p.id) aim = pins.firstOrNull { it.id == p.id } }
    fun deletePin(p: com.leanderdlima.wayback.data.Pin) { if (aim?.id == p.id) turnTo(null); back(); store.deletePin(p.id); pins = store.pins() }
    fun aimAt(p: com.leanderdlima.wayback.data.Pin) { settle(); home(); turnTo(p) }
    fun dropAim() { turnTo(null); notice = null }
    /** To the car, whatever the arrow was pointing at. */
    fun toCar() { if (aim != null) turnTo(null); home() }
    private fun turnTo(p: com.leanderdlima.wayback.data.Pin?) { aim = p; saved["aim"] = p?.id; guidance = null; if (foreground) tune() else refresh(); wake.trySend(Unit) }

    /** A geo: link, from a QR code or another app. Shown first: a link must not be able to move the arrow by itself. */
    fun receive(link: String) {
        home()
        offered = com.leanderdlima.wayback.data.Pin.from(link)
        if (offered != null) open(Place.PLACE) else notice = "There was no place in that link."
    }
    fun accept(name: String) { val p = offered ?: return; val id = store.save(p.copy(name = name, created = System.currentTimeMillis())); pins = store.pins(); pins.firstOrNull { it.id == id }?.let(::aimAt) }

    // ---- what it costs ----

    /** The garage's price if it has one, otherwise the one typed for this record. */
    fun rate(s: Spot): Pair<Double?, Int?> = sites.firstOrNull { it.id == s.site && it.rate != null }?.let { it.rate to it.freeMin } ?: (s.rate to null)
    fun cost(s: Spot): String? { val (r, free) = rate(s); return com.leanderdlima.wayback.notify.Pictures.cost((s.foundAt ?: wallNow) - s.created, r, free, settings.currency) }
    fun setRate(s: Spot, rate: Double?) { val site = sites.firstOrNull { it.id == s.site }; if (site != null) { saveSite(site.copy(rate = rate)); watch() } else save(s.copy(rate = rate)) }

    private fun charge() {
        val i = getApplication<Application>().registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)) ?: return
        val pct = i.getIntExtra("level", -1) * 100 / i.getIntExtra("scale", 100).coerceAtLeast(1)
        battery = pct.takeIf { it in 0..12 && i.getIntExtra("plugged", 0) == 0 }
    }
    private var ticks = 0

    fun welcomed() { prefs.welcomed = true; welcome = false }

    fun holdWay() { trueHeading().takeIf { !it.isNaN() }?.let { keepWay(Geo.norm360(it - (declination ?: 0f))) } }
    fun dropWay() = keepWay(null)
    private fun keepWay(v: Float?) { needle = v; saved["course"] = v; notice = null; wake.trySend(Unit) }

    /** A direction from true north, as a number on the dial the user chose. */
    fun onDial(trueDeg: Float) = Geo.norm360(trueDeg - if (settings.north == com.leanderdlima.wayback.data.North.MAGNETIC) declination ?: 0f else 0f)

    /** A time of day, the way this phone writes them. */
    fun clock(ms: Long): String = android.text.format.DateFormat.getTimeFormat(getApplication()).format(java.util.Date(ms))

    /** It moves a degree in four minutes, so twice a minute is plenty. */
    private fun shine() {
        if (sun != null && elapsedNow - sunAt < 30_000) return
        val at = realFix ?: positions.lastKnown() ?: return
        sunAt = elapsedNow
        sun = Sun.at(at.lat, at.lon, wallNow)
        moon = Moon.at(at.lat, at.lon, wallNow)
        if (sunNext.let { it == null || it.at <= wallNow }) sunNext = Sun.next(at.lat, at.lon, wallNow)
        wake.trySend(Unit)
    }

    fun permissionChanged() { positions.stop(); if (foreground) tune() }

    var askedLocation: Boolean
        get() = prefs.askedLocation
        set(v) { prefs.askedLocation = v }

    private fun tick() {
        wallNow = System.currentTimeMillis()
        elapsedNow = SystemClock.elapsedRealtime()
        climb()
        shine()
        if (ticks++ % 20 == 0) charge()
        // The line under the number has a job, so a remark there does not stay.
        if (notice == null) noticeAt = 0 else if (noticeAt == 0L) noticeAt = elapsedNow else if (elapsedNow - noticeAt > 10_000) notice = null
        // Catches location being switched on, or permission taken away, while we are open.
        if (positions.blocker() != null) positions.stop() else tune()
        capture?.let { c ->
            val waited = elapsedNow - c.startedAt
            if (c.phase == Capture.Phase.LISTENING && waited > CapturePolicy.GIVE_UP_MS) endCapture()
            else if (c.phase == Capture.Phase.REFINING && elapsedNow - (c.firstAt ?: elapsedNow) > CapturePolicy.REFINE_MS) endCapture()
        }
        // Clearly somewhere else by now, whether or not the steps were felt.
        val g = guidance
        if (capture?.running == false && gps == GpsState.LIVE && g?.distance != null && g.distance > 20 + 2 * (g.margin ?: 0f)) settle()
        val h = trueHeading()
        if (!h.isNaN() && (lastUseHeading.isNaN() || !Geo.within(h, lastUseHeading, 12f))) { lastUseHeading = h; lastUse = elapsedNow }
        busy = guidance?.arrived != true && elapsedNow - lastUse < settings.awakeMin * 60_000L
        refresh()
    }

    private fun climb() {
        val p = barometer.hpa
        if (p.isNaN()) { aboveCar = null; sinceOpening = null; levelled = false; return }
        com.leanderdlima.wayback.core.Air.add(air, com.leanderdlima.wayback.core.Air.Sample(wallNow, p, realFix?.takeIf { gps == GpsState.LIVE }?.altitude?.toFloat())).let { if (it !== air) { air = it; prefs.air = it } }
        val c = capture
        // The height of the car is the height of the phone while it is being parked.
        if (c != null && c.steps < CapturePolicy.WALKED_OFF && ground?.spot != c.spotId && elapsedNow - c.startedAt < 20_000) { ground = Prefs.Ground(c.spotId, p, wallNow); prefs.ground = ground }
        if (opened == null) opened = p to elapsedNow
        aboveCar = ground?.takeIf { it.spot == active?.id }?.let { Climb.between(it.hpa, p, wallNow - it.at) }
        // Air this fresh can tell one floor from the next. Later the weather could be fooling it, so it says nothing.
        aboveCar.let { if (it == null || it.error > 2.5) { strayed = false; levelled = false } else if (it.telling) { strayed = true; levelled = false } else if (strayed && kotlin.math.abs(it.metres) < 1.3) levelled = true }
        sinceOpening = opened?.let { Climb.between(it.first, p, elapsedNow - it.second) }
    }

    private fun onFix(f: Fix?) {
        realFix = f?.let(smoother::push)
        if (f == null) { smoother.reset(); reckoner.reset() } else { compass.calibrateFor(f); reckoner.anchor(realFix!!) }
        refresh()
    }

    private fun onStep() {
        wander.moved()
        lastUse = SystemClock.elapsedRealtime()
        capture?.takeIf { it.running }?.let {
            val n = it.steps + 1
            capture = it.copy(steps = n)
            if (n >= CapturePolicy.WALKED_OFF) endCapture()
        }
        if (staying != null && capture == null && gps != GpsState.LIVE && gps != GpsState.WEAK && ++strolled >= Guide.LEFT_STEPS) { stay(null); refresh() }
        onStride?.invoke()
        val base = realFix ?: return
        val h = course() ?: trueHeading()
        // Between two GPS readings the distance still counts down with your feet. The next reading corrects it.
        if (capture == null && gps == GpsState.LIVE && !h.isNaN() && base.ageMs(lastUse) < 3_000) {
            realFix = (smoother.walk(h, DeadReckoner.STRIDE) ?: base).also(reckoner::anchor)
            refresh()
        }
        if (base.ageMs(lastUse) > 3_000 && heading.state != CompassState.TILT && heading.state != CompassState.UNCALIBRATED) {
            reckoner.step(trueHeading())
            refresh()
        }
    }

    private class Modelled(val lat: Double, val lon: Double, val at: Long, val value: Float)
    private var modelled: Modelled? = null

    fun refresh() {
        val now = SystemClock.elapsedRealtime()
        val base = FixPolicy.state(positions.blocker(), realFix, now)
        val carried = if (base == GpsState.STALE) reckoner.position() else null
        gps = if (carried != null) GpsState.ESTIMATED else base
        fix = carried ?: realFix
        strides = if (carried != null) reckoner.steps else 0
        val at = realFix?.let { Triple(it.lat, it.lon, it.altitude) }
            ?: active?.takeIf { it.hasPosition }?.let { Triple(it.lat!!, it.lon!!, it.altitude) }
        declination = at?.let { (lat, lon, alt) ->
            // The field model is heavy, and within a kilometre and an hour its answer is the same to a hundredth of a degree.
            val m = modelled
            if (m != null && kotlin.math.abs(m.lat - lat) < .01 && kotlin.math.abs(m.lon - lon) < .01 && now - m.at < 3_600_000) m.value
            else HeadingSource.declination(lat, lon, alt, System.currentTimeMillis()).also { modelled = Modelled(lat, lon, now, it) }
        }
        watchLeaving()
        val target = active
        val pin = aim
        val next = if (pin != null) Guide.compute(pin.lat, pin.lon, pin.accuracy ?: 5f, fix, gps, compassState(), heading.errorDeg, guidance?.arrived == true, now, settings.arriveM.toDouble())
        else if (target == null) null else Guide.compute(
            target.lat, target.lon, target.error, fix, gps, compassState(), heading.errorDeg,
            guidance?.arrived == true, now, settings.arriveM.toDouble(),
        ).let { if (leaving) it.copy(arrived = false) else it } // you cannot arrive at a car you have not left
        if (next != guidance) { guidance = next; wake.trySend(Unit) }
    }

    /** Without a compass, GPS still knows which way you are walking, as long as you walk. */
    private fun compassState(): CompassState =
        if (heading.state == CompassState.ABSENT && course() != null) CompassState.GPS_COURSE else heading.state

    private fun course(): Float? = realFix?.takeIf {
        gps == GpsState.LIVE && (it.speed ?: 0f) > 0.8f && it.ageMs(SystemClock.elapsedRealtime()) < 4_000
    }?.course

    /** Heading from true north, read every frame. NaN when there is none. */
    fun trueHeading(): Float {
        val m = compass.magnetic
        if (!m.isNaN()) return Geo.norm360(m + (declination ?: 0f))
        return if (heading.state == CompassState.ABSENT) course() ?: Float.NaN else Float.NaN
    }

    // ---- parking ----

    /** Writes the record first and improves it second, so nothing is lost if the phone dies now. */
    fun park() {
        val now = System.currentTimeMillis()
        val started = SystemClock.elapsedRealtime()
        val previous = active?.id
        val fresh = realFix?.takeIf { it.ageMs(started) < 4_000 }
        val known = if (fresh == null) positions.lastKnown()?.takeIf { it.ageMs(started) < CapturePolicy.LAST_KNOWN_MAX_MS } else null
        val garage = Site.near(sites, (fresh ?: known)?.lat, (fresh ?: known)?.lon)
        val spot = store.insertActive(
            Spot(
                created = now, heading = trueHeading().takeIf { !it.isNaN() && declination != null },
                lat = known?.lat, lon = known?.lon, accuracy = known?.accuracy, altitude = known?.altitude, mock = known?.mock == true,
                fixTime = known?.let { now - it.ageMs(started) }, source = if (known != null) Source.LAST_KNOWN else Source.NONE,
                site = garage?.id, vehicle = vehicles.firstOrNull { it.id == prefs.lastVehicle }?.id ?: vehicles.singleOrNull()?.id,
            )
        )
        notice = null
        needle = null; saved["course"] = null as Float?
        aim = null; saved["aim"] = null as Long?; guidance = null
        estimator = Estimator()
        strayed = false; levelled = false
        capture = Capture(spot.id, started, previous)
        stay(spot.id)
        kept = null
        reload()
        positions.stop(); tune()
        if (fresh != null) onRawFix(fresh)
    }

    private fun onRawFix(f: Fix) {
        wander.push(f)
        val c = capture?.takeIf { it.running } ?: return
        if (f.elapsed < c.startedAt - 4_000) return
        // Bluetooth also drops out on the road. Nobody parks at this speed.
        if (byCar && (f.speed ?: 0f) > 3f) { byCar = false; discardCapture(); notice = "You're still moving, so nothing was saved."; return }
        val s = spots.firstOrNull { it.id == c.spotId } ?: return
        estimator.add(f)
        val e = estimator.estimate() ?: return
        // A worse live fix must not replace a decent last-known one.
        if (s.source == Source.LAST_KNOWN && e.accuracy > s.error) return
        save(
            s.copy(
                lat = e.lat, lon = e.lon, accuracy = e.accuracy, altitude = e.best.altitude, mock = f.mock, readings = e.used,
                fixTime = System.currentTimeMillis() - e.best.ageMs(SystemClock.elapsedRealtime()), source = Source.GPS, sensorLat = null, sensorLon = null,
                site = s.site ?: Site.near(sites, e.lat, e.lon)?.id,
            )
        )
        capture = c.copy(phase = Capture.Phase.REFINING, firstAt = c.firstAt ?: SystemClock.elapsedRealtime())
        if (e.used >= CapturePolicy.ENOUGH && e.accuracy <= CapturePolicy.GOOD_M) endCapture()
    }

    /** Stop improving the position and keep what is stored. */
    fun endCapture() {
        val c = capture ?: return
        capture = when (c.phase) {
            Capture.Phase.LISTENING -> c.copy(phase = Capture.Phase.NO_SKY)
            Capture.Phase.REFINING -> c.copy(phase = Capture.Phase.LOCKED)
            else -> c
        }
    }

    /** Take the position again, for a record the driver is still standing next to. */
    fun retake(id: Long) {
        val now = SystemClock.elapsedRealtime()
        val c = capture?.takeIf { it.spotId == id }
        if (c == null) { groundWas = ground; stayedBefore = staying }
        stay(id)
        estimator = Estimator()
        ground = null
        // A record from earlier is remembered as it was. One you are just making has nothing to go back to.
        capture = Capture(id, now, c?.previousActive, before = if (c == null) spot(id) else c.before)
        realFix?.takeIf { it.ageMs(now) < 4_000 }?.let(::onRawFix)
    }

    private var groundWas: Prefs.Ground? = null

    /** Undo an accidental save: the new record goes, the old destination comes back. A record that was there before never goes, only its position goes back. */
    fun discardCapture() {
        val c = capture ?: return
        capture = null
        c.before?.let { old ->
            ground = groundWas; prefs.ground = groundWas
            stay(stayedBefore)
            spot(c.spotId)?.let { save(it.copy(lat = old.lat, lon = old.lon, accuracy = old.accuracy, altitude = old.altitude, fixTime = old.fixTime, source = old.source, mock = old.mock, readings = old.readings, sensorLat = old.sensorLat, sensorLon = old.sensorLon)) }
            home()
            notice = "Undone. The position is as it was."
            return
        }
        stay(null)
        store.delete(c.spotId)
        store.activate(c.previousActive?.takeIf { p -> spots.any { it.id == p } })
        home()
        reload()
        notice = "Undone. Nothing was saved."
    }

    /** The driver is done at the car. From here the instrument points back. An open page stays open: somebody may be typing in it. */
    fun settle() { val was = capture; byCar = false; endCapture(); capture = null; notice = null; if (was != null) refresh() }

    // ---- the record ----

    fun spot(id: Long) = spots.firstOrNull { it.id == id }
    fun edit(id: Long, garage: Garage) { spot(id)?.let { save(it.copy(garage = garage)) } }
    /** Typed letter by letter, so it is stored as typed. An empty name brings the number back. */
    fun nameTicket(id: Long, name: String) { spot(id)?.let { save(it.copy(name = name)) } }
    fun useVehicle(id: Long, vehicle: Long?) { prefs.lastVehicle = vehicle ?: 0; spot(id)?.let { save(it.copy(vehicle = vehicle)) } }
    fun useSite(id: Long, site: Long?) { spot(id)?.let { save(it.copy(site = site)) } }
    fun remind(id: Long, at: Long?) { spot(id)?.let { howFar(); save(it.copy(remindAt = at)); watch() } }

    fun remindIn(id: Long, min: Int) { val at = System.currentTimeMillis() + min * 60_000L; prefs.endPick = at to min; remind(id, at) }
    /** The minutes picked for this end time, or null if it was not set with those buttons. */
    fun endPick(s: Spot): Int? = prefs.endPick?.takeIf { it.first == s.remindAt }?.second

    /** Moves the point by hand. What GPS said stays in the record. */
    fun movePoint(id: Long, lat: Double, lon: Double) {
        val s = spot(id) ?: return
        endCapture()
        save(s.copy(lat = lat, lon = lon, sensorLat = s.sensorLat ?: s.lat, sensorLon = s.sensorLon ?: s.lon))
    }

    fun undoMove(id: Long) {
        val s = spot(id) ?: return
        if (s.refined) save(s.copy(lat = s.sensorLat, lon = s.sensorLon, sensorLat = null, sensorLon = null))
    }

    /** Whose picture the camera is taking. Below zero it is the car park's ticket and not the spot. Survives the camera app pushing us out of memory. */
    var photoFor: Long
        get() = saved["photoFor"] ?: 0L
        set(v) { saved["photoFor"] = v }

    fun photoTaken() {
        val id = kotlin.math.abs(photoFor)
        if (photoFor < 0) { passTaken(id); return }
        viewModelScope.launch {
            val name = withContext(Dispatchers.IO) { photos.keep(id) } ?: return@launch
            spot(id)?.let { save(it.copy(photo = name)) }
            sweep()
        }
    }

    fun dropPhoto(id: Long) { spot(id)?.let { save(it.copy(photo = null)) }; sweep() }

    /** The car park's ticket is being looked at for a code. That can take a second or two. */
    var readingPass by mutableStateOf(false); private set

    private fun passTaken(id: Long) {
        readingPass = true
        viewModelScope.launch {
            try {
                val (code, name) = withContext(Dispatchers.IO) { photos.code() to photos.keep(id) }
                if (name != null) spot(id)?.let { save(it.copy(pass = name, passCode = code?.text, passKind = code?.kind)) }
                sweep()
            } finally { readingPass = false }
        }
    }

    fun dropPass(id: Long) { spot(id)?.let { save(it.copy(pass = null, passCode = null, passKind = null)) }; sweep() }
    private fun sweep() = photos.sweep(spots.flatMap { it.pictures }.toSet())

    /** Set by the tile and the shortcut, acted on once the screen is there to ask for permission. */
    var parkRequest by mutableStateOf(false)
    fun wantPark() { home(); val s = active; if (s == null) parkRequest = true else notice = "${s.serial} is still open. Hold Park again to replace it." }

    /** The answer to "Parked here?". Late answers are not saved, because by then you may be standing somewhere else. */
    fun parkedByCar(vehicle: Long) {
        Watch.forgetCar(getApplication())
        val ago = System.currentTimeMillis() - prefs.leftCarAt
        home()
        when {
            active != null -> notice = "${active!!.serial} is still open. Hold Park again to replace it."
            ago > com.leanderdlima.wayback.notify.CarLink.FRESH_MS -> notice = "Your car switched off ${Readout.age(ago).lowercase()} ago. Park only if you're still beside it."
            else -> { if (vehicle > 0) prefs.lastVehicle = vehicle; byCar = true; parkRequest = true }
        }
    }

    /** "Back in the car?" answered with yes. Only closes the record that was asked about. */
    fun foundByCar(id: Long) { Watch.forgetCar(getApplication()); if (active?.id == id) found() else home() }

    /** The record that was just closed, until its slide has been put away on screen. */
    var kept by mutableStateOf<Spot?>(null); private set
    fun putAway() { kept = null }

    fun found() {
        val s = active ?: return
        val now = System.currentTimeMillis()
        val done = s.copy(foundAt = now, active = false, remindAt = null)
        store.update(done)
        kept = done
        capture = null
        stay(null)
        home()
        reload()
        notice = Voice.found(now - s.created) + (cost(s.copy(foundAt = now))?.let { " Parking came to $it." } ?: "")
        aim = null; saved["aim"] = null as Long?; guidance = null; strayed = false; levelled = false; refresh()
    }

    fun setDestination(id: Long) {
        capture = null; strayed = false; levelled = false
        if (aim != null) turnTo(null)
        // A parking time from back then has nothing to say now.
        spot(id)?.takeIf { (it.remindAt ?: Long.MAX_VALUE) < System.currentTimeMillis() }?.let { store.update(it.copy(remindAt = null)) }
        kept = null
        store.activate(id); home(); reload()
    }

    /** Points the instrument at a code somebody gave you. */
    fun goToCode(full: String) {
        val a = PlusCode.decode(full)
        capture = null; strayed = false; levelled = false
        if (aim != null) turnTo(null)
        kept = null
        store.insertActive(Spot(created = System.currentTimeMillis(), lat = a.lat, lon = a.lon, accuracy = (PlusCode.cellMetres(a.length) / 2).toFloat().coerceAtLeast(1f), source = Source.CODE))
        home()
        reload()
    }

    fun delete(id: Long) { if (here.id == id) back(); if (capture?.spotId == id) capture = null; if (staying == id) stay(null); store.delete(id); reload(); sweep() }
    fun clearHistory() { store.clearHistory(); reload(); sweep() }

    fun saveSite(s: Site): Long = store.save(s).also { sites = store.sites() }
    fun deleteSite(id: Long) { store.deleteSite(id); sites = store.sites() }
    fun saveVehicle(v: Vehicle): Long = store.save(v).also { vehicles = store.vehicles() }
    fun deleteVehicle(id: Long) { store.deleteVehicle(id); vehicles = store.vehicles() }

    fun eraseEverything() {
        store.eraseEverything(); prefs.erase(); ground = null; air = emptyList()
        aim = null; offered = null; pins = emptyList(); kept = null; stay(null)
        capture = null
        positions.clear()
        configure(prefs.load())
        home()
        reload()
        photos.clear(); java.io.File(getApplication<Application>().cacheDir, "cards").deleteRecursively()
        needle = null; saved["course"] = null as Float?
        notice = Voice.ERASED
    }

    private fun apply(s: Settings) {
        com.leanderdlima.wayback.ui.Ink.tint(s.accent.argb)
        com.leanderdlima.wayback.ui.Touch.fit(getApplication())
        com.leanderdlima.wayback.ui.Touch.feel = s.feel
        compass.respond(s.response.cutoff, s.response.beta)
    }

    /** Leaving the app while clearly on the way back, and not in the first minutes when you are walking away. */
    fun guidesAway(): Boolean {
        val s = active ?: return false; val g = guidance ?: return false
        return settings.guideAway && aim == null && s.hasPosition && capture == null && !leaving && System.currentTimeMillis() - s.created > 5 * 60_000 && !g.arrived && (g.distance ?: 1e9) < 5_000 && (gps == GpsState.LIVE || gps == GpsState.WEAK)
    }

    fun configure(s: Settings) { settings = s; apply(s); prefs.save(s); watch(); if (foreground) tune(); wake.trySend(Unit) }

    private var later: Job? = null

    /** One record changed. Typing does this with every letter, so the alarm and the widget wait until it goes quiet. */
    private fun save(s: Spot) {
        store.update(s)
        spots = spots.map { if (it.id == s.id) s else it }
        refresh()
        later?.cancel()
        later = viewModelScope.launch { delay(500); watch() }
    }

    fun reload() {
        spots = store.all(); sites = store.sites(); vehicles = store.vehicles(); pins = store.pins()
        refresh(); watch()
    }

    fun watch() = Watch.sync(getApplication(), active)

    /** Lets the DEV app put test records straight into the store. */
    fun edit(block: (Store) -> Unit) { block(store); reload() }

    // ---- files ----

    var fileResult by mutableStateOf<String?>(null); private set

    fun export(to: Uri) = file { resolver -> exportTo(resolver.openOutputStream(to, "wt") ?: error("no stream")) }

    fun exportTo(out: java.io.OutputStream): String {
        val pictures = spots.flatMap { it.pictures }.distinct().mapNotNull(photos::file)
        val there = pictures.map { it.name }.toSet()
        out.use { Archive.pack(it, Archive.write(spots.map { s -> s.copy(photo = s.photo?.takeIf { it in there }, pass = s.pass?.takeIf { it in there }) }, sites, vehicles, pins, prefs.pack()), pictures) }
        return "Exported ${counted(spots.size, "record")}${if (pictures.isEmpty()) "" else ", ${counted(pictures.size, "photo")}"} and your settings."
    }

    fun import(from: Uri) = file { resolver ->
        importFrom(resolver.openInputStream(from) ?: error("no stream")).also { withContext(Dispatchers.Main) { configure(prefs.load()) } }
    }

    fun importFrom(source: java.io.InputStream): String {
        val desk = java.io.File(getApplication<Application>().cacheDir, "import").apply { deleteRecursively(); mkdirs() }
        try {
            val c = Archive.read(source.use { Archive.unpack(it, desk) })
            var pictures = 0
            fun others() = store.sites().size + store.vehicles().size + store.pins().size
            val had = others()
            val added = store.merge(c) { name -> java.io.File(desk, name).takeIf { it.isFile }?.let(photos::adopt)?.also { pictures++ } }
            prefs.unpack(c.settings)
            return if (added == 0) (if (others() > had) "Imported your places, garages and cars." else "No new records in that file.") else "Imported ${counted(added, "record")}${if (pictures == 0) "" else " and ${counted(pictures, "photo")}"}."
        } finally { desk.deleteRecursively() }
    }

    private fun counted(n: Int, what: String) = "$n $what${if (n == 1) "" else "s"}"

    private fun file(work: suspend (android.content.ContentResolver) -> String) {
        viewModelScope.launch {
            fileResult = withContext(Dispatchers.IO) {
                runCatching { work(getApplication<Application>().contentResolver) }.getOrElse {
                    if (it is IllegalArgumentException) "That is not a WAYBACK file." else "Could not use that file. Nothing changed."
                }
            }
            reload()
        }
    }

    override fun onCleared() { Watch.onChange = null; positions.stop(); compass.stop(); store.close() }
}
