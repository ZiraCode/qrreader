package com.ziracode.qrreader

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Checks that normal and inverted QR codes are read with both binarizers. */
class QrDecodeTest {

    private val text = "https://example.com/menu"
    private val size = 300

    /** Renders [text] as a QR code; [inverted] swaps dark and light. */
    private fun render(inverted: Boolean): LuminanceSource {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
        val dark = if (inverted) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
        val light = if (inverted) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        val pixels = IntArray(size * size) { i ->
            if (matrix.get(i % size, i / size)) dark else light
        }
        return RGBLuminanceSource(size, size, pixels)
    }

    private fun decodeWith(source: LuminanceSource, global: Boolean): String =
        MultiFormatReader().apply { setHints(DECODE_HINTS) }
            .decodeWithState(BinaryBitmap(binarizer(source, global))).text

    @Test
    fun normalCode() {
        assertEquals(text, decodeStill(render(inverted = false)))
    }

    @Test
    fun invertedCode() {
        assertEquals(text, decodeStill(render(inverted = true)))
    }

    @Test
    fun bothBinarizersReadInvertedCodes() {
        for (global in listOf(false, true)) {
            assertEquals(text, decodeWith(render(inverted = true), global))
        }
    }

    /** QR at one pixel per module, as saved from a web page or an email signature. */
    private fun renderTiny(): LuminanceSource {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0)
        val width = matrix.width
        val height = matrix.height
        val pixels = IntArray(width * height) { i ->
            if (matrix.get(i % width, i / width)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        return RGBLuminanceSource(width, height, pixels)
    }

    @Test
    fun tinyCodeNeedsUpscaling() {
        val tiny = renderTiny()
        for (global in listOf(false, true)) {
            assertNull(runCatching { decodeWith(tiny, global) }.getOrNull())
        }
        assertEquals(text, decodeStill(tiny))
    }

    @Test
    fun largeImagesNotUpscaled() {
        val large = RGBLuminanceSource(1500, 800, IntArray(1500 * 800))
        assertNull(upscaled(large))
        assertEquals(4 * 300, upscaled(render(inverted = false))?.width)
    }

    @Test
    fun noCode() {
        val blank = RGBLuminanceSource(size, size, IntArray(size * size) { 0xFF808080.toInt() })
        assertNull(decodeStill(blank))
    }
}
