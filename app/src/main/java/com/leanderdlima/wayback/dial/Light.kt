package com.leanderdlima.wayback.dial

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.leanderdlima.wayback.ui.Ink
import kotlin.math.cos
import kotlin.math.sin

/** The test renderer is older than the shaders, so tests look at the plain gradient instead. */
var shaders = true

/** Where the dial sits, in pixels of the whole screen. Set by the layout. */
class Place2D { var centre = Offset.Zero; var radius = 0f }

/**
 * The car is a light. It stands where the car is, so the room brightens on that side and the glass catches it.
 * A good fix is a tight, bright light. Doubt spreads it out and thins it.
 */
@Composable
fun Light(motion: Motion, at: Place2D, modifier: Modifier) {
    val shader = remember { if (shaders && Build.VERSION.SDK_INT >= 33) runCatching { Glow() }.getOrNull() else null }
    Canvas(modifier) {
        motion.revision
        val l = motion.look
        if (at.radius <= 0f) return@Canvas
        val a = Math.toRadians(l.angle.toDouble())
        val r = at.radius * l.reach * 1.02f
        val src = at.centre + Offset(sin(a).toFloat() * r, -cos(a).toFloat() * r) + Offset(-l.leanX, l.leanY) * (at.radius * .5f)
        val power = l.light * (1f + l.breath * .25f)
        if (Build.VERSION.SDK_INT >= 33 && shader != null) shader.draw(this, src, at, l, power)
        else if (power > .01f) drawRect(
            Brush.radialGradient(listOf(Ink.accent.copy(alpha = .5f * power), Ink.accent.copy(alpha = .11f * power), Color.Transparent), src, size.minDimension * (l.spread * 1.25f))
        )
    }
}

@RequiresApi(33)
private class Glow {
    private val shader = RuntimeShader(CODE)
    private val brush = ShaderBrush(shader)

    fun draw(scope: DrawScope, src: Offset, at: Place2D, l: Look, power: Float) = with(scope) {
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("src", src.x, src.y)
        shader.setFloatUniform("mid", at.centre.x, at.centre.y)
        shader.setFloatUniform("ring", at.radius)
        shader.setFloatUniform("power", power)
        shader.setFloatUniform("spread", l.spread)
        shader.setFloatUniform("flow", l.angle * .03f + l.leanX * 3f, l.leanY * 3f)
        shader.setFloatUniform("wave", l.wave)
        Ink.accent.let { shader.setFloatUniform("tint", it.red, it.green, it.blue) }
        drawRect(brush)
    }

    private companion object {
        // Two soft lobes and a hot core, bent a little by slow waves so it reads as light in air and not as a
        // gradient. The last line is dither: without it, dark reds on an OLED show bands.
        const val CODE = """
            uniform float2 size; uniform float2 src; uniform float2 mid; uniform float ring;
            uniform float power; uniform float spread; uniform float2 flow; uniform float wave; uniform float3 tint;
            float hash(float2 p) { return fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453); }
            half4 main(float2 p) {
                float2 d = (p - src) / min(size.x, size.y);
                d += .045 * float2(sin(d.y * 7. + flow.x * 6.2831), cos(d.x * 6. + flow.y * 4. + flow.x * 3.));
                float r = length(d);
                float wide = exp(-r * r / (spread * spread));
                float tight = exp(-r * r / (spread * spread * .10));
                float3 c = tint * wide * .40 + mix(tint, float3(1.), .16) * tight * .46;
                c *= power;
                float out_ = length(p - mid) / ring;
                float w = wave * 2.4;
                float band = exp(-pow((out_ - w) / .10, 2.)) * max(0., 1. - wave);
                c += mix(tint, float3(1.), .2) * band * .5;
                // Below this the pixel is switched off. The room is black, not dark grey.
                c = max(c - .018, 0.);
                c += (hash(p) - .5) / 200. * step(.004, c.r);
                return half4(half3(max(c, 0.)), 1.);
            }
        """
    }
}
