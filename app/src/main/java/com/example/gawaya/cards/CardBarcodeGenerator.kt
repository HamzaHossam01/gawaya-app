package com.example.gawaya.cards

import android.graphics.Bitmap
import android.graphics.Color
import com.example.gawaya.data.CardBarcodeFormat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.MultiFormatWriter
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * 100% offline barcode and QR code generator/decoder backed by ZXing core.
 * Always renders crisp pure-black bars/modules on a pure-white background with
 * generous quiet zones so real-world optical scanners can read them reliably.
 */
object CardBarcodeGenerator {

    fun generateBitmap(
        content: String,
        format: CardBarcodeFormat,
        widthPx: Int = if (format == CardBarcodeFormat.QR_CODE) 768 else 1024,
        heightPx: Int = if (format == CardBarcodeFormat.QR_CODE) 768 else 320,
        quietZonePx: Int = if (format == CardBarcodeFormat.QR_CODE) 32 else 40
    ): Bitmap? {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return null
        val safeW = widthPx.coerceAtLeast(160)
        val safeH = heightPx.coerceAtLeast(120)
        val safeQuiet = quietZonePx.coerceAtLeast(8)
        val innerW = (safeW - safeQuiet * 2).coerceAtLeast(64)
        val innerH = (safeH - safeQuiet * 2).coerceAtLeast(64)

        val zxingFormat = when (format) {
            CardBarcodeFormat.CODE_128 -> BarcodeFormat.CODE_128
            CardBarcodeFormat.QR_CODE -> BarcodeFormat.QR_CODE
        }

        val hints = buildMap<EncodeHintType, Any> {
            if (format == CardBarcodeFormat.QR_CODE) {
                put(EncodeHintType.CHARACTER_SET, "UTF-8")
                put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M)
                put(EncodeHintType.MARGIN, 4)
            } else {
                put(EncodeHintType.MARGIN, 10)
            }
        }

        return try {
            val matrix = MultiFormatWriter().encode(trimmed, zxingFormat, innerW, innerH, hints)
            val matW = matrix.width
            val matH = matrix.height
            val outW = matW + safeQuiet * 2
            val outH = matH + safeQuiet * 2
            val pixels = IntArray(outW * outH) { Color.WHITE }

            for (y in 0 until matH) {
                val rowOffset = (y + safeQuiet) * outW + safeQuiet
                for (x in 0 until matW) {
                    if (matrix.get(x, y)) {
                        pixels[rowOffset + x] = Color.BLACK
                    }
                }
            }

            Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, outW, 0, 0, outW, outH)
            }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Decodes a generated barcode or QR bitmap locally using ZXing MultiFormatReader.
     * Used by round-trip unit tests and internal validation.
     */
    fun decodeBitmap(bitmap: Bitmap): String? {
        return try {
            val w = bitmap.width
            val h = bitmap.height
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            val source = RGBLuminanceSource(w, h, pixels)
            val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
            val hints = mapOf(
                DecodeHintType.TRY_HARDER to true,
                DecodeHintType.CHARACTER_SET to "UTF-8",
                DecodeHintType.POSSIBLE_FORMATS to listOf(
                    BarcodeFormat.CODE_128,
                    BarcodeFormat.QR_CODE
                )
            )
            MultiFormatReader().decode(binaryBitmap, hints).text
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Code128 encodes printable ASCII (0x20..0x7E) reliably across retail scanners.
     */
    fun isCode128Supported(content: String): Boolean {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return false
        return trimmed.all { ch -> ch.code in 0x20..0x7E }
    }
}
