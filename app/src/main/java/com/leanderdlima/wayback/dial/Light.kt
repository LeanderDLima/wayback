package com.leanderdlima.wayback.dial

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import com.leanderdlima.wayback.ui.Ink
import kotlin.math.cos
import kotlin.math.sin

/** The test renderer is older than the shaders, so tests look at the plain gradient instead. */
var shaders = true

/** Where the dial sits, in pixels of the whole screen. Set by the layout. */
class Place2D {
    var centre = Offset.Zero; var radius = 0f
    /** Where the lamp stands right now. */
    fun lamp(l: Look, gap: Float): Offset {
        val a = Math.toRadians(l.angle.toDouble()); val r = (radius + gap) * l.reach
        return centre + Offset(sin(a).toFloat() * r, -cos(a).toFloat() * r)
    }
}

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
        if (at.radius <= 0f || l.shine <= 0f) return@Canvas
        val src = at.lamp(l, 15.dp.toPx())
        val power = l.light * (1f + l.breath * .25f) * l.shine
        if (power < .001f && l.wave >= 1f) return@Canvas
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
        shader.setFloatUniform("body", ((l.arrow + l.drop) * l.reach * (1 - l.haze * .7f)).coerceIn(0f, 1f))
        shader.setFloatUniform("wave", l.wave)
        Ink.accent.let { shader.setFloatUniform("tint", it.red, it.green, it.blue) }
        // Past this distance every pixel comes out black, and it already is. No ring running outwards: only the lit part is worked out.
        val far = l.spread * 1.30f * 4.2f * at.radius
        if (l.wave < 1f || power > 1.6f) drawRect(brush)
        else {
            val x = (src.x - far).coerceIn(0f, size.width); val y = (src.y - far).coerceIn(0f, size.height)
            drawRect(brush, Offset(x, y), Size((src.x + far).coerceIn(0f, size.width) - x, (src.y + far).coerceIn(0f, size.height) - y))
        }
    }

    private companion object {
        // A lamp standing on the ring. Three things reach the eye: the floor it lights (falling off the way light
        // does on a surface), the haze of the air around it, and the lamp itself. The arrow stands in the way, so
        // there is a wedge behind it that the lamp does not reach, softer the further back it falls.
        // Summed as light, turned into screen values last, then dithered: without that, dark reds on an OLED band.
        const val CODE = """
            uniform float2 size; uniform float2 src; uniform float2 mid; uniform float ring;
            uniform float power; uniform float spread; uniform float body; uniform float wave; uniform float3 tint;
            float hash(float2 p) { return fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453); }
            half4 main(float2 p) {
                float2 v = (p - src) / ring;
                float d = length(v);
                float h = spread * 1.30;
                float q = 1. + d * d / (h * h);
                float ground = 1. / (q * sqrt(q));
                float reach = max(0., 1. - d / (h * 4.2));
                float air = .034 * h / (d + .16 * h) * reach * reach;
                float lamp = exp(-d * d / (h * h * .022));

                float2 m = (mid - src) / ring;
                float far = length(m) + .0001;
                float2 dir = v / (d + .0001);
                float along = dot(m, dir);
                float off = length(m - dir * along);
                float behind = smoothstep(far * .55, far * 1.35, d) * step(0., along);
                float edge = .16 + .20 * max(0., d - far);
                float shade = body * behind * (1. - smoothstep(.26 - edge, .26 + edge, off));
                ground *= 1. - .70 * shade;
                air *= 1. - .40 * shade;

                float3 c = pow(tint, float3(2.2));
                float3 sum = c * (ground * .30 + air) + (c + float3(.10)) * lamp * .9;
                sum *= power;

                float out_ = length(p - mid) / ring;
                float w = (out_ - wave * 2.4) / .10;
                float band = exp(-w * w) * max(0., 1. - wave);
                sum += (c + float3(.04)) * band * .30;

                // Below this the pixel is switched off. The room is black, not dark grey.
                // Taken off evenly, so the edge of the glow keeps its colour.
                float most = max(sum.r, max(sum.g, sum.b));
                float keep = max(most - .0065, 0.) / max(most, .0001);
                sum *= keep * keep * keep;
                sum = 1. - exp(-sum * 1.5);
                float3 o = pow(sum, float3(1. / 2.2));
                o += (hash(p) - .5) / 170. * step(.004, o);
                return half4(half3(clamp(o, 0., 1.)), 1.);
            }
        """
    }
}
