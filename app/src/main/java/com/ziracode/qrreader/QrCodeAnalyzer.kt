package com.ziracode.qrreader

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
 * Además, solo se analiza la parte del fotograma que realmente se ve en
 * pantalla. El sensor captura en horizontal, el fotograma llega girado
 * (rotationDegrees) y la vista en vertical recorta lo que sobre para llenar
 * la pantalla: sin este recorte se leerían códigos que aún no están a la
 * vista. El recorte se calcula teniendo en cuenta el giro, porque la zona
 * visible del fotograma es una banda horizontal (no vertical) cuando el
 * fotograma llega girado 90°.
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

    private var recorteRegistrado = false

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
     * de cada fila si lo hay, y la recorta a la zona visible.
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

        // --- Recorte a la zona visible en pantalla -------------------------
        val rotacion = image.imageInfo.rotationDegrees
        val girado = rotacion == 90 || rotacion == 270
        // Aspecto del fotograma tal y como se ve en pantalla (ya girado).
        val aspectoPantalla =
            if (girado) height.toFloat() / width else width.toFloat() / height

        if (aspectoVista <= 0f || aspectoVista >= aspectoPantalla) {
            // La vista es más "ancha" que el fotograma: todo es visible.
            registrarRecorte(width, height, width, height, rotacion)
            return PlanarYUVLuminanceSource(data, width, height, 0, 0, width, height, false)
        }

        // Fracción de la dimensión que corresponde al ancho en pantalla.
        val fraccion = aspectoVista / aspectoPantalla
        return if (girado) {
            // Fotograma girado: la zona visible es una banda HORIZONTAL del
            // fotograma (todo el ancho, altura parcial centrada).
            val altoVisible = (height * fraccion).toInt().coerceAtLeast(1)
            val arriba = (height - altoVisible) / 2
            registrarRecorte(width, altoVisible, width, height, rotacion)
            PlanarYUVLuminanceSource(data, width, height, 0, arriba, width, altoVisible, false)
        } else {
            // Fotograma sin girar: la zona visible es una franja VERTICAL.
            val anchoVisible = (width * fraccion).toInt().coerceAtLeast(1)
            val izquierda = (width - anchoVisible) / 2
            registrarRecorte(anchoVisible, height, width, height, rotacion)
            PlanarYUVLuminanceSource(
                data, width, height, izquierda, 0, anchoVisible, height, false
            )
        }
    }

    /** Anota en el log (una sola vez) el recorte que se está aplicando. */
    private fun registrarRecorte(
        anchoAnalizado: Int,
        altoAnalizado: Int,
        anchoTotal: Int,
        altoTotal: Int,
        rotacion: Int
    ) {
        if (recorteRegistrado) return
        recorteRegistrado = true
        Log.d(
            TAG,
            "fotograma ${anchoTotal}x${altoTotal} rotacion=$rotacion: se analiza " +
                "${anchoAnalizado}x${altoAnalizado}"
        )
    }
}
