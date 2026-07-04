package com.example.bowlingmaster200.ocr.preprocess

import android.graphics.Bitmap
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

/**
 * warped_threshold Mat を warped_threshold.png と同一手順の Bitmap に変換する。
 */
internal object WarpedThresholdBitmapConverter {

    fun fromMat(mat: Mat): Bitmap? {
        if (mat.empty() || mat.cols() <= 0 || mat.rows() <= 0) {
            return null
        }
        val export = Mat()
        return try {
            when (mat.channels()) {
                1 -> Imgproc.cvtColor(mat, export, Imgproc.COLOR_GRAY2RGBA)
                3 -> Imgproc.cvtColor(mat, export, Imgproc.COLOR_BGR2RGBA)
                4 -> mat.copyTo(export)
                else -> return null
            }
            val bitmap = Bitmap.createBitmap(export.cols(), export.rows(), Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(export, bitmap)
            bitmap
        } finally {
            export.release()
        }
    }

    /**
     * @return bitmap と、呼び出し側が recycle すべきコピーかどうか
     */
    fun ensureArgb8888(bitmap: Bitmap): Pair<Bitmap, Boolean> {
        if (bitmap.config == Bitmap.Config.ARGB_8888) {
            return bitmap to false
        }
        val copy = bitmap.copy(Bitmap.Config.ARGB_8888, false)
            ?: return bitmap to false
        return copy to true
    }
}
