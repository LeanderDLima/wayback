package com.leanderdlima.wayback.data

import android.graphics.Bitmap
import android.graphics.Matrix
import com.google.zxing.BarcodeFormat
import com.google.zxing.Binarizer
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.MultiFormatWriter
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer

/**
 * The code on a car park's own ticket. Read out of a picture, on this phone, by ZXing. There is no camera permission and
 * nothing is sent anywhere.
 */
object PassCode {
    data class Found(val text: String, val kind: String)

    const val MAX = 1_000
    /** What gates really print. The loose old kinds are left out, because they see codes in ordinary pictures. */
    private val KINDS = listOf(
        BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC, BarcodeFormat.PDF_417,
        BarcodeFormat.CODE_128, BarcodeFormat.CODE_39, BarcodeFormat.EAN_13, BarcodeFormat.ITF,
    )

    fun known(kind: String) = KINDS.any { it.name == kind }

    /** Tries the picture large and small, upright and on its side. Null if there is no code in it that can be read for sure. */
    fun read(b: Bitmap): Found? {
        val hints = mapOf(DecodeHintType.POSSIBLE_FORMATS to KINDS, DecodeHintType.TRY_HARDER to true)
        val long = maxOf(b.width, b.height)
        for (k in listOf(minOf(1f, 2000f / long), minOf(1f, 1000f / long)).distinct()) for (turn in listOf(0f, 90f)) {
            val p = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postScale(k, k); postRotate(turn) }, true)
            val px = IntArray(p.width * p.height).also { p.getPixels(it, 0, p.width, 0, 0, p.width, p.height) }
            val light = RGBLuminanceSource(p.width, p.height, px)
            for (split in listOf<(LuminanceSource) -> Binarizer>(::HybridBinarizer, ::GlobalHistogramBinarizer)) {
                val r = runCatching { MultiFormatReader().decode(BinaryBitmap(split(light)), hints) }.getOrNull() ?: continue
                if (r.text.length in 4..MAX) return Found(r.text, r.barcodeFormat.name)
            }
        }
        return null
    }

    /** The same code drawn again, one cell to a square. Bars come back as a single row. Null if it cannot be drawn. */
    fun draw(text: String, kind: String): BitMatrix? = runCatching {
        val hints = mutableMapOf<EncodeHintType, Any>(EncodeHintType.MARGIN to 0)
        if (text.any { it.code > 0xFF }) hints[EncodeHintType.CHARACTER_SET] = "UTF-8"
        MultiFormatWriter().encode(text, BarcodeFormat.valueOf(kind), 0, 0, hints)
    }.getOrNull()
}
