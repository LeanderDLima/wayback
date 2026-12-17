package com.leanderdlima.wayback.dial

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/** Everything behind the glass, kept as one picture the glass can look through. */
class Backdrop(val layer: GraphicsLayer, val motion: Motion, val at: Place2D) {
    var origin = Offset.Zero
    /** How bright the car's light is, as far as anything lit by it is concerned. */
    val power get() = motion.look.let { it.light * (1f + it.breath * .25f) * it.shine }
}

val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }

@Composable
fun rememberBackdrop(motion: Motion, at: Place2D): Backdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { Backdrop(layer, motion, at) }
}

/** Put this on what should show through. */
fun Modifier.behindGlass(b: Backdrop) = onGloballyPositioned { b.origin = it.positionInRoot() }.drawWithContent {
    b.layer.record { this@drawWithContent.drawContent() }
    drawLayer(b.layer)
}

/**
 * A button is a solid thing too. The car's light lands on the part of it that is nearest, runs along that edge,
 * and dies away with distance. Draws nothing where there is no car, and nothing on pages away from the dial.
 */
fun Modifier.lit(corner: Dp = 100.dp): Modifier = composed {
    val b = LocalBackdrop.current ?: return@composed Modifier
    var pos by remember { mutableStateOf(Offset.Zero) }
    Modifier.onGloballyPositioned { pos = it.positionInRoot() }.drawWithContent {
        b.motion.revision
        val power = b.power
        if (power > .01f && b.at.radius > 0f) {
            val lamp = b.at.lamp(b.motion.look, 15.dp.toPx()) + b.origin - pos
            val near = Offset(lamp.x.coerceIn(0f, size.width), lamp.y.coerceIn(0f, size.height))
            val d = (lamp - near).getDistance() / b.at.radius
            val k = power / (1f + d * d / 2.2f) // falls off the way light does, measured in dials
            val r = minOf(corner.toPx(), size.minDimension / 2); val w = 1.5.dp.toPx(); val c = com.leanderdlima.wayback.ui.Ink.accent
            // Further away the light comes in flatter and spreads wider over the surface.
            val wide = b.at.radius * (.55f + .30f * d)
            drawRect(Brush.radialGradient(listOf(c.copy(alpha = (.42f * k).coerceIn(0f, 1f)), c.copy(alpha = (.12f * k).coerceIn(0f, 1f)), Color.Transparent), near, wide))
            drawRoundRect(Brush.radialGradient(listOf(c.copy(alpha = (1.25f * k).coerceIn(0f, 1f)), c.copy(alpha = (.35f * k).coerceIn(0f, 1f)), Color.Transparent), near, wide * 1.25f),
                Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(r - w / 2), style = Stroke(w))
        }
        drawContent()
    }
}

/**
 * A pane of real glass, with a thickness. It blurs what is actually behind it and bends it at the rim like a lens.
 * The car's light stands somewhere real: it pools on the face, catches the bevel facing it, goes in, and comes out
 * gathered along the far edge. A white glint rolls along the rim as you tilt the phone. Before Android 12 there is no blur, so it is smoked glass.
 */
@Composable
fun Glass(modifier: Modifier = Modifier, corner: Dp = 30.dp, tint: Color = Color.White.copy(alpha = .055f), content: @Composable BoxScope.() -> Unit) {
    val b = LocalBackdrop.current
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(corner)
    var me by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var pos by remember { mutableStateOf(Offset.Zero) }
    val pane = if (b != null && Build.VERSION.SDK_INT >= 31) rememberGraphicsLayer() else null
    val lens = remember { if (Build.VERSION.SDK_INT >= 33) runCatching { Lens() }.getOrNull() else null }
    Box(
        modifier
            .onGloballyPositioned { me = it; pos = it.positionInRoot() }
            .clip(shape)
            .drawBehind {
                val r = minOf(corner.toPx(), size.minDimension / 2)
                if (b != null && pane != null && Build.VERSION.SDK_INT >= 31) {
                    b.motion.revision // look again whenever the world behind moves
                    val at = pos - b.origin
                    pane.record(size = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1))) {
                        drawRect(Color.Black)
                        translate(-at.x, -at.y) { drawLayer(b.layer) }
                    }
                    pane.renderEffect = effect(lens, size, r, b, b.at.lamp(b.motion.look, 15.dp.toPx()) - at, 22.dp.toPx(), 26.dp.toPx())
                    drawLayer(pane)
                    if (lens == null) drawRect(tint)
                } else drawRect(Color(0xFF141416))
                // Light along the top edge, fading down the sides. This is what makes it read as a solid pane.
                val w = 1.dp.toPx()
                if (lens == null || pane == null) drawRoundRect(
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = .30f), Color.White.copy(alpha = .07f), Color.White.copy(alpha = .11f))),
                    Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(r - w / 2), style = Stroke(w),
                )
            },
        content = content,
    )
}

@RequiresApi(31)
private fun effect(lens: Any?, size: Size, radius: Float, b: Backdrop, lamp: Offset, blur: Float, rim: Float): androidx.compose.ui.graphics.RenderEffect {
    val soft = RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
    if (Build.VERSION.SDK_INT >= 33 && lens is Lens) return RenderEffect.createChainEffect(lens.effect(size, radius, rim, b, lamp), soft).asComposeRenderEffect()
    return soft.asComposeRenderEffect()
}

@RequiresApi(33)
private class Lens {
    private val shader = RuntimeShader(CODE)

    fun effect(size: Size, radius: Float, rim: Float, b: Backdrop, lamp: Offset): RenderEffect {
        val l = b.motion.look
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("radius", radius)
        shader.setFloatUniform("rim", rim)
        shader.setFloatUniform("lamp", lamp.x, lamp.y)
        shader.setFloatUniform("ring", b.at.radius.coerceAtLeast(1f))
        // The room's own light comes from overhead, so it slides along the rim as the phone leans.
        shader.setFloatUniform("sky", (l.upX * 1.8f).coerceIn(-1f, 1f), -(1f - .5f * kotlin.math.abs(l.upX)))
        com.leanderdlima.wayback.ui.Ink.accent.let { shader.setFloatUniform("tint", it.red, it.green, it.blue) }
        shader.setFloatUniform("glow", b.power)
        return RenderEffect.createRuntimeShaderEffect(shader, "content")
    }

    private companion object {
        const val CODE = """
            uniform shader content; uniform float2 size; uniform float radius; uniform float rim; uniform float2 lamp; uniform float ring; uniform float2 sky; uniform float glow; uniform float3 tint;
            float box(float2 p) { float2 q = abs(p) - size * .5 + radius; return min(max(q.x, q.y), 0.) + length(max(q, float2(0.))) - radius; }
            half4 main(float2 c) {
                float2 p = c - size * .5;
                float d = box(p);
                float2 n = float2(box(p + float2(1., 0.)) - box(p - float2(1., 0.)), box(p + float2(0., 1.)) - box(p - float2(0., 1.)));
                n /= max(length(n), .001);
                float e = clamp(1. + d / rim, 0., 1.);
                half4 k = content.eval(c - n * e * e * rim * 1.5);
                float3 rgb = float3(k.rgb) * 1.28 + .055;

                // The face is flat and the rim is rounded off, so the surface leans outwards more and more towards the edge.
                float lean = e * e * .95;
                float3 N = normalize(float3(n * lean, 1. - .72 * lean));
                float3 L = float3((lamp - c) / ring, .42);
                float d2 = dot(L, L);
                float3 to = L / sqrt(d2);
                float fall = glow / (1. + d2 / 3.2);
                float3 red = mix(tint, float3(1.), .12);
                float face = max(dot(N, to), 0.);
                rgb += red * face * face * fall * .20;
                float3 H = normalize(to + float3(0., 0., 1.));
                rgb += mix(tint, float3(1.), .45) * pow(max(dot(N, H), 0.), 70.) * fall * .55 * smoothstep(.02, .5, e);
                float edge = pow(e, 7.);
                float toward = dot(n, to.xy);
                rgb += red * edge * max(toward, 0.) * fall * 1.7;
                // What went in on the near side comes out on the far one, gathered into a thinner line.
                float w = (d + rim * .34) / (rim * .16);
                float inner = exp(-w * w);
                rgb += red * (inner * .34 + pow(e, 14.) * .5) * max(-toward, 0.) * max(-toward, 0.) * fall;
                float over = max(dot(n, normalize(sky)), 0.);
                rgb += float3(1.) * pow(e, 18.) * (.07 + .24 * over * over * over);
                rgb += (fract(sin(dot(c, float2(12.9898, 78.233))) * 43758.5453) - .5) / 200.;
                return half4(half3(clamp(rgb, 0., 1.)), 1.);
            }
        """
    }
}
