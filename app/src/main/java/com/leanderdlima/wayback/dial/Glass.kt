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
class Backdrop(val layer: GraphicsLayer, val motion: Motion) { var origin = Offset.Zero }

val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }

@Composable
fun rememberBackdrop(motion: Motion): Backdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { Backdrop(layer, motion) }
}

/** Put this on what should show through. */
fun Modifier.behindGlass(b: Backdrop) = onGloballyPositioned { b.origin = it.positionInRoot() }.drawWithContent {
    b.layer.record { this@drawWithContent.drawContent() }
    drawLayer(b.layer)
}

/**
 * A pane of real glass: it blurs what is actually behind it, bends it at the rim like a lens, and its edge
 * lights up on the side the red light comes from. Before Android 12 there is no blur, so it is smoked glass.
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
                    pane.renderEffect = effect(lens, size, r, b.motion.look, 22.dp.toPx(), 26.dp.toPx())
                    drawLayer(pane)
                    drawRect(tint)
                } else drawRect(Color(0xFF141416))
                // Light along the top edge, fading down the sides. This is what makes it read as a solid pane.
                val w = 1.dp.toPx()
                drawRoundRect(
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = .30f), Color.White.copy(alpha = .07f), Color.White.copy(alpha = .11f))),
                    Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(r - w / 2), style = Stroke(w),
                )
            },
        content = content,
    )
}

@RequiresApi(31)
private fun effect(lens: Any?, size: Size, radius: Float, l: Look, blur: Float, rim: Float): androidx.compose.ui.graphics.RenderEffect {
    val soft = RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
    if (Build.VERSION.SDK_INT >= 33 && lens is Lens) return RenderEffect.createChainEffect(lens.effect(size, radius, rim, l), soft).asComposeRenderEffect()
    return soft.asComposeRenderEffect()
}

@RequiresApi(33)
private class Lens {
    private val shader = RuntimeShader(CODE)

    fun effect(size: Size, radius: Float, rim: Float, l: Look): RenderEffect {
        val a = Math.toRadians(l.angle.toDouble())
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("radius", radius)
        shader.setFloatUniform("rim", rim)
        shader.setFloatUniform("sun", (kotlin.math.sin(a) * l.reach).toFloat(), (-kotlin.math.cos(a) * l.reach).toFloat())
        com.leanderdlima.wayback.ui.Ink.accent.let { shader.setFloatUniform("tint", it.red, it.green, it.blue) }
        shader.setFloatUniform("glow", l.light * l.reach)
        return RenderEffect.createRuntimeShaderEffect(shader, "content")
    }

    private companion object {
        const val CODE = """
            uniform shader content; uniform float2 size; uniform float radius; uniform float rim; uniform float2 sun; uniform float glow; uniform float3 tint;
            float box(float2 p) { float2 q = abs(p) - size * .5 + radius; return min(max(q.x, q.y), 0.) + length(max(q, float2(0.))) - radius; }
            half4 main(float2 c) {
                float2 p = c - size * .5;
                float d = box(p);
                float2 n = float2(box(p + float2(1., 0.)) - box(p - float2(1., 0.)), box(p + float2(0., 1.)) - box(p - float2(0., 1.)));
                n /= max(length(n), .001);
                float e = clamp(1. + d / rim, 0., 1.);
                half4 k = content.eval(c - n * e * e * rim * 1.5);
                float3 rgb = float3(k.rgb) * 1.28;
                float facing = max(dot(n, sun), 0.);
                rgb += mix(tint, float3(1.), .2) * e * e * e * facing * glow * .55;
                rgb += float3(1.) * pow(e, 9.) * .05;
                return half4(half3(rgb), 1.);
            }
        """
    }
}
