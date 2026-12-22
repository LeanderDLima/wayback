package com.leanderdlima.wayback

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.content.Intent
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.leanderdlima.wayback.dial.rememberMotion
import com.leanderdlima.wayback.notify.GuideService
import com.leanderdlima.wayback.notify.Shortcuts
import com.leanderdlima.wayback.notify.Watch
import com.leanderdlima.wayback.rig.Rig
import com.leanderdlima.wayback.ui.BackPage
import com.leanderdlima.wayback.ui.CodePage
import com.leanderdlima.wayback.ui.DialPage
import com.leanderdlima.wayback.ui.GaragePage
import com.leanderdlima.wayback.ui.LocalStill
import com.leanderdlima.wayback.ui.InstrumentsPage
import com.leanderdlima.wayback.ui.LogPage
import com.leanderdlima.wayback.ui.MainScreen
import com.leanderdlima.wayback.ui.MovePage
import com.leanderdlima.wayback.ui.NotesPage
import com.leanderdlima.wayback.ui.ParkingPage
import com.leanderdlima.wayback.ui.PhonePage
import com.leanderdlima.wayback.ui.PhotoPage
import com.leanderdlima.wayback.ui.RecordPage
import com.leanderdlima.wayback.ui.SettingsPage
import com.leanderdlima.wayback.ui.Sheet
import com.leanderdlima.wayback.ui.signs

class MainActivity : ComponentActivity() {
    val vm: WaybackModel by viewModels()

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        act(intent)
    }

    private fun act(i: Intent) = when (i.action) { RETURN -> vm.home(); PARK -> vm.wantPark(); LOG -> { vm.home(); vm.open(Place.LOG) }; PARKED_HERE -> vm.parkedByCar(i.getLongExtra("id", 0)); FOUND -> vm.foundByCar(i.getLongExtra("id", 0)); Intent.ACTION_VIEW -> vm.receive(i.dataString.orEmpty()); else -> Unit }

    companion object { const val RETURN = "com.leanderdlima.wayback.RETURN"; const val PARK = "com.leanderdlima.wayback.PARK"; const val LOG = "com.leanderdlima.wayback.LOG"; const val PARKED_HERE = "com.leanderdlima.wayback.PARKED_HERE"; const val FOUND = "com.leanderdlima.wayback.FOUND" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        fastest()
        Shortcuts.publish(this)
        if (savedInstanceState == null) act(intent)
        setContent { App(vm, ::canAsk, ::openAppSettings) }
    }

    /** Ask for the screen's highest refresh rate at the current resolution. It idles by itself when nothing is drawn. */
    @Suppress("DEPRECATION")
    private fun fastest() {
        val d = windowManager.defaultDisplay
        val now = d.mode
        val best = d.supportedModes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }.maxByOrNull { it.refreshRate } ?: return
        if (best.refreshRate > now.refreshRate + 1) window.attributes = window.attributes.also { it.preferredDisplayModeId = best.modeId }
    }

    override fun onStart() {
        super.onStart()
        readRotation()
        getSystemService(DisplayManager::class.java).registerDisplayListener(flips, null)
        vm.resume()
    }

    override fun onResume() { super.onResume(); GuideService.stop(this) }

    // Android only lets an app go on using location if that starts while it is still in front of you.
    override fun onPause() { if (!isChangingConfigurations && vm.guidesAway()) GuideService.start(this); super.onPause() }

    override fun onStop() {
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(flips)
        // A rotation is not the driver leaving, so let a position that is still settling go on.
        if (!isChangingConfigurations) vm.pause()
        super.onStop()
    }

    /** Turning from one landscape side to the other restarts nothing, but it does swap which edge is up. */
    private val flips = object : DisplayManager.DisplayListener {
        override fun onDisplayChanged(displayId: Int) = readRotation()
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
    }

    /** The compass must know which edge of the screen is up. */
    @Suppress("DEPRECATION") // the replacement needs Android 11, this works on all of them
    private fun readRotation() { vm.compass.displayRotation = windowManager.defaultDisplay.rotation }

    /** Android stops showing the question after two refusals. Then only system settings can help. */
    private fun canAsk() = !vm.askedLocation || shouldShowRequestPermissionRationale(ACCESS_FINE_LOCATION)

    private fun openAppSettings() {
        runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))) }
    }
}

@Composable
fun App(vm: WaybackModel, canAsk: () -> Boolean, openSettings: () -> Unit) {
    val motion = rememberMotion(vm)
    val context = LocalContext.current
    // Android's own "remove animations" switch counts as a request too.
    motion.systemStill = remember { android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val pending = remember { arrayOfNulls<() -> Unit>(2) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { got ->
        vm.askedLocation = true
        vm.permissionChanged()
        // Said yes to notifications? Then the parked one is what they are for. It can be switched off in Settings, Parking.
        if (got[android.Manifest.permission.POST_NOTIFICATIONS] == true) vm.configure(vm.settings.copy(parkedNotice = true)) else vm.watch()
        pending[0]?.invoke()
        pending[0] = null
    }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Without permission the choice is still kept. It simply stays silent until Android allows it.
        pending[1]?.invoke()
        pending[1] = null
        vm.watch()
    }
    fun request(then: (() -> Unit)?) {
        vm.welcomed()
        pending[0] = then
        // The first time, notifications are asked for in the same go. Android shows one question after the other.
        val first = !vm.askedLocation && Build.VERSION.SDK_INT >= 33
        ask.launch(listOfNotNull(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION, android.Manifest.permission.POST_NOTIFICATIONS.takeIf { first }).toTypedArray())
    }
    val allow = { if (canAsk()) request(null) else openSettings() }
    // Asks once, at the moment it makes sense. If refused, the record is still made, with notes only.
    val park = { if (!vm.positions.precise() && !vm.askedLocation) request(vm::park) else vm.park() }
    val notify = { then: () -> Unit ->
        if (Build.VERSION.SDK_INT >= 33 && !Watch.allowed(context)) { pending[1] = then; askNotify.launch(android.Manifest.permission.POST_NOTIFICATIONS) } else then()
    }

    LaunchedEffect(vm.parkRequest) { if (vm.parkRequest) { vm.parkRequest = false; park() } }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) vm.photoTaken() }
    val shoot = { id: Long -> vm.photoFor = id; runCatching { camera.launch(vm.photos.draftUri()) }; Unit }

    BackHandler(vm.trail.size > 1) { vm.back() }
    LaunchedEffect(vm.settings, vm.here) { motion.poke() }

    val sheet = remember { Animatable(if (vm.trail.size > 1) 1f else 0f) }
    CompositionLocalProvider(LocalStill provides motion.still) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            // The one screen. Under a sheet it steps back and goes out of focus, like a lens pulling to the front.
            Box(
                // Covered means covered: a screen reader should not wander behind the sheet.
                (if (vm.trail.size > 1) Modifier.clearAndSetSemantics {} else Modifier).fillMaxSize().graphicsLayer {
                    val p = sheet.value.coerceIn(0f, 1f)
                    scaleX = 1f - .07f * p; scaleY = scaleX
                    translationY = -14.dp.toPx() * p
                    alpha = 1f - .25f * p
                    val r = 30.dp.toPx() * p
                    renderEffect = if (Build.VERSION.SDK_INT >= 31 && r > 1f) BlurEffect(r, r, TileMode.Clamp) else null
                },
            ) { MainScreen(vm, motion, park, allow, shoot, notify) }
            Sheet(vm, sheet) { stop ->
                when (stop.place) {
                    Place.MAIN -> Unit
                    Place.NOTES -> NotesPage(vm, stop.id, shoot, notify)
                    Place.LOG -> LogPage(vm)
                    Place.RECORD -> RecordPage(vm, stop.id)
                    Place.SETTINGS -> SettingsPage(vm)
                    Place.CODE -> CodePage(vm, stop.id)
                    Place.PHOTO -> PhotoPage(vm, stop.id, shoot)
                    Place.BACK -> BackPage(vm, notify)
                    Place.PARKING -> ParkingPage(vm, notify)
                    Place.PHONE -> PhonePage(vm, allow)
                    Place.DIAL -> DialPage(vm)
                    Place.PLACES -> com.leanderdlima.wayback.ui.PlacesPage(vm)
                    Place.PLACE -> com.leanderdlima.wayback.ui.PlacePage(vm, stop.id)
                    Place.READINGS -> com.leanderdlima.wayback.ui.ReadingsPage(vm)
                    Place.TOUCH -> com.leanderdlima.wayback.ui.TouchPage(vm)
                    Place.INSTRUMENTS -> InstrumentsPage(vm, motion)
                    Place.MOVE -> MovePage(vm, stop.id)
                    Place.GARAGE -> GaragePage(vm, stop.id)
                }
            }
            val low = vm.battery; val car = vm.active
            if (low != null && car != null && vm.capture == null && car.garage.signs().isNotEmpty() && vm.lowSeen != car.id) com.leanderdlima.wayback.ui.LowBattery(low, car) { vm.lowSeen = car.id }
            if (vm.welcome && vm.trail.size == 1) com.leanderdlima.wayback.ui.Welcome({ request(null) }, vm::welcomed)
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) { Rig.Bench(vm, motion) }
        }
    }
}
