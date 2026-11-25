package com.ziracode.lector

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer

/**
 * Analiza los fotogramas de la cámara y decodifica códigos QR con ZXing.
 *
 * Se usa solo el plano de luminancia (escala de grises) de cada fotograma:
 * el cálculo entero ocurre en el móvil y nada sale de él.
 */
class QrCodeAnalyzer(private val onCodeRead: (String) -> Unit) : ImageAnalysis.Analyzer {

    private val reader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true
            )
        )
    }

    override fun analyze(image: ImageProxy) {
        try {
            val source = luminanceSource(image) ?: return
            val result = reader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
            onCodeRead(result.text)
        } catch (_: NotFoundException) {
            // Fotograma sin ningún código: es lo habitual, seguimos intentándolo.
        } catch (_: Exception) {
            // Cualquier otro error no debe bloquear el análisis.
        } finally {
            reader.reset()
            image.close()
        }
    }

    /**
     * Extrae la matriz de luminancia (Y) del fotograma, descarta el relleno
     * de cada fila si lo hay y la orienta según la rotación de la cámara
     * para que ZXing la lea correctamente.
     */
    private fun luminanceSource(image: ImageProxy): LuminanceSource? {
        val width = image.width
        val height = image.height
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val rowStride = plane.rowStride

        val data = if (rowStride == width) {
            ByteArray(buffer.remaining()).also { buffer.get(it) }
        } else {
            // El plano puede traer relleno al final de cada fila: lo descartamos.
            ByteArray(width * height).also { out ->
                var offset = 0
                for (row in 0 until height) {
                    for (col in 0 until width) {
                        out[offset++] = buffer.get()
                    }
                    var padding = rowStride - width
                    while (padding > 0 && buffer.hasRemaining()) {
                        buffer.get()
                        padding--
                    }
                }
            }
        }

        val raw = PlanarYUVLuminanceSource(data, width, height, 0, 0, width, height, false)
        return when (image.imageInfo.rotationDegrees) {
            90 -> raw.rotateCounterClockwise()
            180 -> raw.rotateCounterClockwise().rotateCounterClockwise()
            270 -> raw.rotateCounterClockwise().rotateCounterClockwise().rotateCounterClockwise()
            else -> raw
        }
    }
}
