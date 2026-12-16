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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.leanderdlima.wayback.notify.Watch
import com.leanderdlima.wayback.pixel.rememberMotion
import com.leanderdlima.wayback.rig.Rig
import com.leanderdlima.wayback.ui.CodeScreen
import com.leanderdlima.wayback.ui.GarageScreen
import com.leanderdlima.wayback.ui.LocalStill
import com.leanderdlima.wayback.ui.LogScreen
import com.leanderdlima.wayback.ui.MainScreen
import com.leanderdlima.wayback.ui.MoveScreen
import com.leanderdlima.wayback.ui.NotesScreen
import com.leanderdlima.wayback.ui.RecordScreen
import com.leanderdlima.wayback.ui.SettingsScreen
import com.leanderdlima.wayback.ui.WaybackTheme
import com.leanderdlima.wayback.ui.pal

class MainActivity : ComponentActivity() {
    val vm: WaybackModel by viewModels()

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == RETURN) vm.home()
    }

    companion object { const val RETURN = "com.leanderdlima.wayback.RETURN" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { WaybackTheme(vm.settings.skin) { Bars(); App(vm, ::canAsk, ::openAppSettings) } }
    }

    override fun onStart() {
        super.onStart()
        readRotation()
        getSystemService(DisplayManager::class.java).registerDisplayListener(flips, null)
        vm.resume()
    }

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

    @Composable
    private fun Bars() {
        val p = pal
        LaunchedEffect(p) {
            val clear = android.graphics.Color.TRANSPARENT
            val style = if (p.light) SystemBarStyle.light(clear, clear) else SystemBarStyle.dark(clear)
            enableEdgeToEdge(style, style)
            window.decorView.setBackgroundColor(p.ground.toArgb())
        }
    }
}

@Composable
fun App(vm: WaybackModel, canAsk: () -> Boolean, openSettings: () -> Unit) {
    val motion = rememberMotion(vm)
    val context = LocalContext.current
    // Android's own "remove animations" switch counts as a request too.
    motion.systemStill = remember { android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val pending = remember { arrayOfNulls<() -> Unit>(2) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.askedLocation = true
        vm.permissionChanged()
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
        pending[0] = then
        ask.launch(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION))
    }
    val allow = { if (canAsk()) request(null) else openSettings() }
    // Asks once, at the moment it makes sense. If refused, the record is still made, with notes only.
    val park = { if (!vm.positions.precise() && !vm.askedLocation) request(vm::park) else vm.park() }
    val notify = { then: () -> Unit ->
        if (Build.VERSION.SDK_INT >= 33 && !Watch.allowed(context)) { pending[1] = then; askNotify.launch(android.Manifest.permission.POST_NOTIFICATIONS) } else then()
    }

    BackHandler(vm.trail.size > 1) { vm.back() }
    LaunchedEffect(vm.settings, vm.here) { motion.poke() }

    CompositionLocalProvider(LocalStill provides motion.still) {
        Box(Modifier.fillMaxSize().background(pal.ground).windowInsetsPadding(WindowInsets.safeDrawing)) {
            Shutter(vm, motion.still) { stop ->
                when (stop.place) {
                    Place.MAIN -> MainScreen(vm, motion, park, allow)
                    Place.NOTES -> NotesScreen(vm, stop.id, notify)
                    Place.LOG -> LogScreen(vm)
                    Place.RECORD -> RecordScreen(vm, stop.id)
                    Place.SETTINGS -> SettingsScreen(vm, motion, allow, notify)
                    Place.CODE -> CodeScreen(vm, stop.id)
                    Place.MOVE -> MoveScreen(vm, stop.id)
                    Place.GARAGE -> GarageScreen(vm, stop.id)
                }
            }
            Rig.Bench(vm, motion)
        }
    }
}

/** Screens change the way an old display refreshes: one scan line, top to bottom, or back up again. */
@Composable
private fun Shutter(vm: WaybackModel, still: Boolean, content: @Composable (WaybackModel.Stop) -> Unit) {
    val line = pal.ink
    val ground = pal.ground
    AnimatedContent(
        vm.here,
        transitionSpec = { EnterTransition.None togetherWith fadeOut(tween(1, if (still) 0 else 230)) },
        label = "shutter",
    ) { stop ->
        val open by transition.animateFloat({ tween(if (still) 0 else 220, easing = FastOutSlowInEasing) }, label = "open") { if (it == EnterExitState.PreEnter) 0f else 1f }
        val entering = transition.targetState == EnterExitState.Visible
        Box(
            Modifier.fillMaxSize().drawWithContent {
                if (!entering || open >= 1f) { drawContent(); return@drawWithContent }
                val up = vm.goingBack
                val y = size.height * if (up) 1 - open else open
                clipRect(top = if (up) y else 0f, bottom = if (up) size.height else y) {
                    drawRect(ground)
                    this@drawWithContent.drawContent()
                }
                drawLine(line, Offset(0f, y), Offset(size.width, y), 2.dp.toPx())
            }
        ) { content(stop) }
    }
}
