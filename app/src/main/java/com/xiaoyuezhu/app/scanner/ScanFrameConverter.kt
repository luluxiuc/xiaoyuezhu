package com.xiaoyuezhu.app.scanner

import androidx.camera.core.ImageProxy
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import timber.log.Timber
import java.nio.ByteBuffer

/**
 * Converts a CameraX ImageProxy to an OpenCV grayscale Mat.
 *
 * Extracts the Y plane directly from YUV_420_888 (no NV21 interleaving copy),
 * handles row/pixel stride padding safely, and applies the display rotation
 * with [Core.rotate] so the full frame is preserved in the correct orientation.
 */
object ScanFrameConverter {

    /**
     * Extract a rotated grayscale Mat from [proxy].
     * Returns null if the image is unavailable or conversion fails.
     */
    fun toGray(proxy: ImageProxy): Mat? {
        var created: Mat? = null
        try {
            val image = proxy.image ?: return null
            val planes = image.planes
            if (planes.isEmpty()) return null

            val w = image.width
            val h = image.height
            if (w <= 0 || h <= 0) return null

            // Plane[0] is Y (luminance) — already grayscale.
            val yPlane = planes[0]
            val yBuffer = yPlane.buffer
            val yRowStride = yPlane.rowStride
            val yPixelStride = yPlane.pixelStride

            val gray = Mat(h, w, CvType.CV_8UC1)
            created = gray
            fillYPlane(gray, yBuffer, w, h, yRowStride, yPixelStride)

            // imageInfo.rotationDegrees = clockwise rotation needed to align the
            // sensor image with the display.
            val cwDegrees = ((proxy.imageInfo.rotationDegrees % 360) + 360) % 360
            if (cwDegrees == 0) {
                created = null
                return gray
            }
            val rotated = rotateMat(gray, cwDegrees)
            gray.release()
            created = null
            return rotated
        } catch (e: Exception) {
            created?.release()
            Timber.e(e, "帧转换失败")
            return null
        }
    }

    /**
     * Copy the Y plane into [gray] row by row. Handles row stride padding
     * (rowStride > width), pixel stride (interleaved planes), and truncated
     * buffers (pads with 0) without out-of-bounds reads.
     */
    private fun fillYPlane(
        gray: Mat,
        yBuffer: ByteBuffer,
        w: Int,
        h: Int,
        rowStride: Int,
        pixelStride: Int
    ) {
        val limit = yBuffer.limit()
        // Fast path: contiguous Y plane with at least w*h bytes available.
        if (pixelStride == 1 && rowStride == w && limit >= w * h) {
            val data = ByteArray(w * h)
            val dup = yBuffer.duplicate()
            dup.position(0)
            dup.get(data, 0, w * h)
            gray.put(0, 0, data)
            return
        }

        val rowBuf = ByteArray(w)
        for (row in 0 until h) {
            val rowStart = row * rowStride
            if (rowStart >= limit) {
                rowBuf.fill(0)
            } else if (pixelStride == 1) {
                val available = minOf(w, limit - rowStart)
                if (available > 0) {
                    val dup = yBuffer.duplicate()
                    dup.position(rowStart)
                    dup.get(rowBuf, 0, available)
                }
                if (available < w) rowBuf.fill(0, available, w)
            } else {
                for (col in 0 until w) {
                    val idx = rowStart + col * pixelStride
                    rowBuf[col] = if (idx >= 0 && idx < limit) yBuffer.get(idx) else 0
                }
            }
            gray.put(row, 0, rowBuf)
        }
    }

    /**
     * Rotate the image clockwise by [cwDegrees] to match display orientation.
     *
     * Uses [Core.rotate] instead of a warpAffine matrix: the full source is
     * preserved and 90/270 outputs have the rotated dimensions (no clipping,
     * no blank borders). Non-quarter-turn angles are snapped to the nearest
     * quarter turn (CameraX reports 0/90/180/270).
     */
    private fun rotateMat(src: Mat, cwDegrees: Int): Mat {
        val normalized = ((cwDegrees % 360) + 360) % 360
        val quarterTurns = ((normalized + 45) / 90) % 4
        if (quarterTurns == 0) return src.clone()
        val dst = Mat()
        val code = when (quarterTurns) {
            1 -> Core.ROTATE_90_CLOCKWISE
            2 -> Core.ROTATE_180
            else -> Core.ROTATE_90_COUNTERCLOCKWISE
        }
        Core.rotate(src, dst, code)
        return dst
    }
}
