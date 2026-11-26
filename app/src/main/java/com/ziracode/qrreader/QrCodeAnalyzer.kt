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
 * Decode hints shared between the camera and the gallery: QR codes only,
 * with extra effort for difficult codes.
 */
internal val DECODE_HINTS: Map<DecodeHintType, Any> = mapOf(
    DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
    DecodeHintType.TRY_HARDER to true
)

private const val TAG = "QrCodeAnalyzer"

/**
 * Analyzes camera frames and decodes QR codes with ZXing.
 *
 * Only the luminance plane (grayscale) of each frame is used: all the
 * computation happens on the phone and nothing leaves it.
 *
 * Also, only the part of the frame actually visible on screen is analyzed.
 * The sensor captures in landscape, the frame arrives rotated
 * (rotationDegrees) and the portrait view crops the excess to fill the
 * screen: without this crop, codes not yet in view would be read. The crop
 * accounts for the rotation, because the visible area of the frame is a
 * horizontal band (not vertical) when the frame arrives rotated 90°.
 *
 * @param viewAspectRatio width/height ratio of the view on screen.
 */
class QrCodeAnalyzer(
    private val onCodeRead: (String) -> Unit,
    private val viewAspectRatio: Float = 9f / 19.5f
) : ImageAnalysis.Analyzer {

    private val reader = MultiFormatReader().apply {
        setHints(DECODE_HINTS)
    }

    private var cropLogged = false

    override fun analyze(image: ImageProxy) {
        try {
            val source = luminanceSource(image) ?: return
            val result = reader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
            onCodeRead(result.text)
        } catch (_: NotFoundException) {
            // Frame with no code: the usual case, keep trying.
        } catch (e: Exception) {
            // Unexpected error: logged to logcat so it can be diagnosed,
            // never silenced.
            Log.w(TAG, "Error analyzing frame", e)
        } finally {
            reader.reset()
            image.close()
        }
    }

    /**
     * Extracts the luminance (Y) matrix from the frame, discarding the row
     * padding at the end of each row if any, and crops it to the visible area.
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
            // The plane may carry padding at the end of each row: discard it.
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

        // --- Crop to the area visible on screen ----------------------------
        val rotation = image.imageInfo.rotationDegrees
        val rotated = rotation == 90 || rotation == 270
        // Frame aspect ratio as seen on screen (already rotated).
        val screenAspectRatio =
            if (rotated) height.toFloat() / width else width.toFloat() / height

        if (viewAspectRatio <= 0f || viewAspectRatio >= screenAspectRatio) {
            // The view is "wider" than the frame: everything is visible.
            logCrop(width, height, width, height, rotation)
            return PlanarYUVLuminanceSource(data, width, height, 0, 0, width, height, false)
        }

        // Fraction of the dimension matching the width shown on screen.
        val fraction = viewAspectRatio / screenAspectRatio
        return if (rotated) {
            // Rotated frame: the visible area is a HORIZONTAL band of the
            // frame (full width, centered partial height).
            val visibleHeight = (height * fraction).toInt().coerceAtLeast(1)
            val top = (height - visibleHeight) / 2
            logCrop(width, visibleHeight, width, height, rotation)
            PlanarYUVLuminanceSource(data, width, height, 0, top, width, visibleHeight, false)
        } else {
            // Upright frame: the visible area is a VERTICAL strip.
            val visibleWidth = (width * fraction).toInt().coerceAtLeast(1)
            val left = (width - visibleWidth) / 2
            logCrop(visibleWidth, height, width, height, rotation)
            PlanarYUVLuminanceSource(
                data, width, height, left, 0, visibleWidth, height, false
            )
        }
    }

    /** Logs (only once) the crop currently being applied. */
    private fun logCrop(
        analyzedWidth: Int,
        analyzedHeight: Int,
        totalWidth: Int,
        totalHeight: Int,
        rotation: Int
    ) {
        if (cropLogged) return
        cropLogged = true
        Log.d(
            TAG,
            "frame ${totalWidth}x${totalHeight} rotation=$rotation: analyzing " +
                "${analyzedWidth}x${analyzedHeight}"
        )
    }
}
