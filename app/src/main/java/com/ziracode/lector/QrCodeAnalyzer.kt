package com.ziracode.lector

import android.util.Log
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
 * Pistas de decodificación compartidas entre la cámara y la galería:
 * solo códigos QR, con esfuerzo extra para códigos difíciles.
 */
internal val PISTAS_DECODIFICACION: Map<DecodeHintType, Any> = mapOf(
    DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
    DecodeHintType.TRY_HARDER to true
)

private const val TAG = "QrCodeAnalyzer"

/**
 * Analiza los fotogramas de la cámara y decodifica códigos QR con ZXing.
 *
 * Se usa solo el plano de luminancia (escala de grises) de cada fotograma:
 * el cálculo entero ocurre en el móvil y nada sale de él.
 *
 * Además, solo se analiza la franja del fotograma que realmente se ve en
 * pantalla: el sensor captura en horizontal y la vista vertical recorta los
 * laterales para llenar la pantalla, así que sin este recorte se leerían
 * códigos que están fuera de lo que el usuario está apuntando.
 *
 * @param aspectoVista relación anchura/altura de la vista en pantalla.
 */
class QrCodeAnalyzer(
    private val onCodeRead: (String) -> Unit,
    private val aspectoVista: Float = 9f / 19.5f
) : ImageAnalysis.Analyzer {

    private val reader = MultiFormatReader().apply {
        setHints(PISTAS_DECODIFICACION)
    }

    override fun analyze(image: ImageProxy) {
        try {
            val source = luminanceSource(image) ?: return
            val result = reader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
            onCodeRead(result.text)
        } catch (_: NotFoundException) {
            // Fotograma sin ningún código: es lo habitual, seguimos intentándolo.
        } catch (e: Exception) {
            // Error inesperado: se registra en logcat para poder diagnosticarlo,
            // nunca se silencia.
            Log.w(TAG, "Error al analizar el fotograma", e)
        } finally {
            reader.reset()
            image.close()
        }
    }

    /**
     * Extrae la matriz de luminancia (Y) del fotograma, descartando el relleno
     * de cada fila si lo hay.
     *
     * No hace falta enderezar el fotograma: ZXing detecta códigos QR girados
     * (90/180/270) por sí mismo a partir de los patrones de posición.
     * (Ojo: PlanarYUVLuminanceSource no soporta rotateCounterClockwise():
     * lanzaría UnsupportedOperationException en cada fotograma.)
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

        // La vista en vertical muestra solo la franja central del fotograma
        // horizontal del sensor (la vista recorta los laterales para llenar la
        // pantalla). Se analiza únicamente esa franja: así el código se lee
        // cuando de verdad está a la vista, no antes.
        val aspectoFotograma = width.toFloat() / height.toFloat()
        val anchoVisible = when {
            aspectoVista <= 0f || aspectoVista >= aspectoFotograma ->
                width // todo el fotograma es visible
            else ->
                (width * (aspectoVista / aspectoFotograma)).toInt().coerceAtLeast(1)
        }
        val izquierda = (width - anchoVisible) / 2

        return PlanarYUVLuminanceSource(
            data, width, height, izquierda, 0, anchoVisible, height, false
        )
    }
}
