package com.leanderdlima.wayback.ui

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition
import android.os.Vibrator
import android.view.HapticFeedbackConstants
import android.view.View
import com.leanderdlima.wayback.data.Feel

/**
 * Everything you feel. Built from the motor's own crisp pulses where the phone has them, so a press, a dial click
 * and an arrival are three different things in the hand. What is in doubt feels softer and looser, the way it is drawn
 * out of focus. Marked as touch feedback, so Android's own switch still rules.
 */
object Touch {
    var feel = Feel.STRONG
    private var motor: Vibrator? = null
    private var crisp = false
    private var deep = false

    fun fit(c: Context) {
        @Suppress("DEPRECATION")
        motor = (c.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.takeIf { it.hasVibrator() }
        if (Build.VERSION.SDK_INT >= 30) crisp = motor?.areAllPrimitivesSupported(Composition.PRIMITIVE_CLICK, Composition.PRIMITIVE_TICK) == true
        if (Build.VERSION.SDK_INT >= 31) deep = motor?.areAllPrimitivesSupported(Composition.PRIMITIVE_THUD) == true
    }

    private enum class P { TICK, CLICK, THUD }
    /** One pulse: what, how hard, and how long after the one before. */
    private class Beat(val what: P, val force: Float, val wait: Int = 0)

    /** From how far out of focus the arrow is to how unsure the hand should feel. A rough direction already has to be noticeable. */
    private fun doubt(haze: Float) = (haze * 1.6f).coerceIn(0f, 1f)

    private fun play(v: View, spare: Int, plain: Int, vararg beats: Beat, haze: Float = 0f) {
        val loose = doubt(haze)
        if (feel == Feel.OFF) return
        val m = motor
        val done = m != null && runCatching {
            when {
                Build.VERSION.SDK_INT >= 30 && crisp -> {
                    val c = VibrationEffect.startComposition()
                    beats.forEach {
                        val what = if (loose > .9f) P.TICK else if (loose > .3f && it.what == P.THUD) P.CLICK else it.what
                        val id = when (what) { P.TICK -> Composition.PRIMITIVE_TICK; P.CLICK -> Composition.PRIMITIVE_CLICK; P.THUD -> if (deep && Build.VERSION.SDK_INT >= 31) Composition.PRIMITIVE_THUD else Composition.PRIMITIVE_CLICK }
                        c.addPrimitive(id, (it.force * feel.force * (1 - .5f * loose)).coerceIn(.05f, 1f), (it.wait * (1 + loose)).toInt())
                    }
                    send(m, c.compose()); true
                }
                Build.VERSION.SDK_INT >= 29 && feel.force > .5f -> { send(m, VibrationEffect.createPredefined(if (loose > .3f) VibrationEffect.EFFECT_TICK else plain)); true }
                else -> false
            }
        }.getOrDefault(false)
        if (!done) v.performHapticFeedback(spare)
    }

    private fun send(m: Vibrator, e: VibrationEffect) { if (Build.VERSION.SDK_INT >= 33) m.vibrate(e, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)) else m.vibrate(e) }

    private const val TICK = 2  // VibrationEffect.EFFECT_TICK
    private const val CLICK = 0 // EFFECT_CLICK
    private const val HEAVY = 5 // EFFECT_HEAVY_CLICK
    private const val TWICE = 1 // EFFECT_DOUBLE_CLICK

    fun down(v: View) = play(v, HapticFeedbackConstants.VIRTUAL_KEY, CLICK, Beat(P.CLICK, .8f))
    /** The button coming back up. Lighter, like a real key. */
    fun up(v: View) { if (crisp) play(v, HapticFeedbackConstants.CLOCK_TICK, TICK, Beat(P.TICK, .55f)) }
    fun detent(v: View) = play(v, HapticFeedbackConstants.CLOCK_TICK, CLICK, Beat(P.CLICK, .7f))
    /** One of the small numbers going past the mark. */
    fun tick(v: View, haze: Float = 0f) = play(v, HapticFeedbackConstants.CLOCK_TICK, TICK, Beat(P.TICK, .6f), haze = haze)
    /** North, east, south or west going past. North is the heavy one, so you can find it in the dark. */
    fun point(v: View, north: Boolean, haze: Float = 0f) = if (north) play(v, HapticFeedbackConstants.VIRTUAL_KEY, HEAVY, Beat(P.THUD, .9f), Beat(P.CLICK, .9f, 20), haze = haze) else play(v, HapticFeedbackConstants.VIRTUAL_KEY, CLICK, Beat(P.CLICK, .95f), haze = haze)
    /** The arrow locking on to the car. */
    fun lock(v: View, haze: Float = 0f) = play(v, HapticFeedbackConstants.VIRTUAL_KEY, HEAVY, Beat(P.TICK, .6f), Beat(P.CLICK, 1f, 45), haze = haze)
    fun confirm(v: View) = play(v, if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS, TWICE, Beat(P.CLICK, .75f), Beat(P.THUD, 1f, 90))
    /** Getting there: two knocks while the ring closes. */
    fun nearly(v: View) { if (crisp) play(v, HapticFeedbackConstants.CLOCK_TICK, TICK, Beat(P.CLICK, .5f), Beat(P.CLICK, .75f, 330)) }
    /** And the arrow coming down on the tile: heavy, with a small bounce. */
    fun arrive(v: View) = play(v, if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS, TWICE, Beat(P.THUD, 1f), Beat(P.CLICK, 1f, 20), Beat(P.TICK, .5f, 90))
    /** Glass swelling out of glass. */
    fun swell(v: View) { if (crisp) play(v, HapticFeedbackConstants.CLOCK_TICK, TICK, Beat(P.TICK, .18f), Beat(P.TICK, .26f, 70), Beat(P.TICK, .36f, 65), Beat(P.TICK, .46f, 60)) }
    /** And letting go of it. */
    fun loose(v: View) { if (crisp) play(v, HapticFeedbackConstants.CLOCK_TICK, TICK, Beat(P.CLICK, .5f)) }
    /** A drop landing: soft, and then the ripples. */
    fun drop(v: View) = play(v, HapticFeedbackConstants.VIRTUAL_KEY, HEAVY, Beat(P.THUD, .75f), Beat(P.TICK, .40f, 75), Beat(P.TICK, .22f, 95))
    /** Glass set down against glass. */
    fun clink(v: View) = play(v, HapticFeedbackConstants.VIRTUAL_KEY, TWICE, Beat(P.CLICK, 1f), Beat(P.TICK, .75f, 34), Beat(P.TICK, .40f, 48), Beat(P.TICK, .20f, 66))
    /** One slide rocking against the next as your finger goes over it. */
    fun slide(v: View) = play(v, HapticFeedbackConstants.CLOCK_TICK, TICK, Beat(P.CLICK, .42f), Beat(P.TICK, .45f, 26))
    /** Uneven on purpose: something is not as good as it should be. */
    fun unsure(v: View) = play(v, if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS, TWICE, Beat(P.CLICK, .9f), Beat(P.TICK, .6f, 60), Beat(P.TICK, .9f, 150))
    /** A button filling up under your finger. [full] runs from 0 to 1. */
    fun filling(v: View, full: Float) { if (crisp) play(v, HapticFeedbackConstants.CLOCK_TICK, TICK, Beat(P.TICK, .25f + .75f * full)) }
    /** Guide by touch. [near] is 0 off to the side and 1 almost there. */
    fun guide(v: View, near: Float, haze: Float = 0f) = play(v, HapticFeedbackConstants.CLOCK_TICK, CLICK, Beat(P.CLICK, .45f + .5f * near), haze = haze)
    /** How long until the next beat. Sure keeps time, unsure drags and stumbles. */
    fun pace(ms: Float, haze: Float): Long = (ms * (1 + doubt(haze) * (.15f + .5f * Math.random().toFloat()))).toLong()
    fun onIt(v: View, haze: Float = 0f) = play(v, HapticFeedbackConstants.VIRTUAL_KEY, TWICE, Beat(P.CLICK, 1f), Beat(P.CLICK, 1f, 100), haze = haze)
}
