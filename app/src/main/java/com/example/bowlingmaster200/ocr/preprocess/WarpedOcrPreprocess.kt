package com.example.bowlingmaster200.ocr.preprocess

import android.graphics.Bitmap
import com.example.bowlingmaster200.ocr.detection.ScoreFrameFindContoursDebugConfig
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * warpedBitmap 領域に対する OCR 前処理（gray / blur / adaptiveThreshold）の共通実装。
 */
internal object WarpedOcrPreprocess {

    const val GAUSSIAN_KERNEL_SIZE = 5

    data class Result(
        val gray: Mat,
        val blurred: Mat,
        val threshold: Mat,
    ) {
        fun release() {
            gray.release()
            blurred.release()
            threshold.release()
        }
    }

    fun fromBitmap(bitmap: Bitmap): Result? {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return null
        }

        val srcMat = Mat()
        val gray = Mat()
        val blurred = Mat()
        val threshold = Mat()
        return try {
            Utils.bitmapToMat(bitmap, srcMat)
            toGray(srcMat, gray)
            applyBlur(gray, blurred)
            applyAdaptiveThreshold(blurred, threshold)
            Result(gray = gray, blurred = blurred, threshold = threshold)
        } catch (error: Exception) {
            gray.release()
            blurred.release()
            threshold.release()
            null
        } finally {
            srcMat.release()
        }
    }

    private fun toGray(src: Mat, gray: Mat) {
        when (src.channels()) {
            4 -> Imgproc.cvtColor(src, gray, Imgproc.COLOR_RGBA2GRAY)
            3 -> Imgproc.cvtColor(src, gray, Imgproc.COLOR_BGR2GRAY)
            1 -> src.copyTo(gray)
            else -> {
                val converted = Mat()
                try {
                    Imgproc.cvtColor(src, converted, Imgproc.COLOR_BGR2GRAY)
                    converted.copyTo(gray)
                } finally {
                    converted.release()
                }
            }
        }
    }

    private fun applyBlur(gray: Mat, blurred: Mat) {
        Imgproc.GaussianBlur(
            gray,
            blurred,
            Size(GAUSSIAN_KERNEL_SIZE.toDouble(), GAUSSIAN_KERNEL_SIZE.toDouble()),
            0.0,
        )
    }

    private fun applyAdaptiveThreshold(blurred: Mat, threshold: Mat) {
        Imgproc.adaptiveThreshold(
            blurred,
            threshold,
            255.0,
            Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
            Imgproc.THRESH_BINARY,
            ScoreFrameFindContoursDebugConfig.adaptiveBlockSize.value,
            ScoreFrameFindContoursDebugConfig.adaptiveC.value,
        )
    }
}
