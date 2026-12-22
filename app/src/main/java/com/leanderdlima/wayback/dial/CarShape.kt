package com.leanderdlima.wayback.dial

import android.graphics.Paint
import android.graphics.Path

/** A car from the front, in units of the tile it sits on. One closed shape with real holes, so it can be cut from solid. */
object CarShape {
    val path: Path by lazy {
        val roof = Path().apply {
            moveTo(-.30f, -.02f); lineTo(-.215f, -.235f); quadTo(-.19f, -.30f, -.12f, -.30f)
            lineTo(.12f, -.30f); quadTo(.19f, -.30f, .215f, -.235f); lineTo(.30f, -.02f)
        }
        // Android rounds small strokes coarsely, so it is worked out a hundred times larger.
        val up = android.graphics.Matrix().apply { setScale(100f, 100f) }; val down = android.graphics.Matrix().apply { setScale(.01f, .01f) }
        roof.transform(up)
        val all = Path()
        Paint().apply { style = Paint.Style.STROKE; strokeWidth = 7.5f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }.getFillPath(roof, all)
        fun box(l: Float, t: Float, r: Float, b: Float, c: Float) = Path().apply { addRoundRect(l, t, r, b, c, c, Path.Direction.CW) }
        all.op(box(-37f, -5f, 37f, 22f, 10f), Path.Op.UNION)
        for (s in listOf(-1f, 1f)) {
            all.op(box(s * 26.5f - 6f, 14f, s * 26.5f + 6f, 31f, 4f), Path.Op.UNION)
            all.op(Path().apply { addCircle(s * 23.5f, 8.5f, 4.6f, Path.Direction.CW) }, Path.Op.DIFFERENCE)
        }
        all.transform(down); all
    }
}
