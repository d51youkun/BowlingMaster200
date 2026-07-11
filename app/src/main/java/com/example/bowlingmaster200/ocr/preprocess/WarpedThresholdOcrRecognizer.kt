package com.example.bowlingmaster200.ocr.preprocess

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/**
 * warped_threshold Bitmap を ML Kit Text Recognition (V2) に渡し、結果を Logcat に出力する。
 * スコア解析は行わない。
 */
object WarpedThresholdOcrRecognizer {

    private const val MIN_ML_KIT_DIMENSION_PX = 32

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    /**
     * [thresholdBitmap] は warped_threshold.png と同一の Bitmap インスタンスを渡すこと。
     * ML Kit 処理完了後に recycle する。
     */
    fun recognize(
        thresholdBitmap: Bitmap,
        recognitionLogKey: String = "recognitionText",
    ) {
        if (thresholdBitmap.isRecycled) {
            WarpedThresholdOcrLog.logSkipped("bitmap already recycled")
            return
        }
        if (thresholdBitmap.width <= 0 || thresholdBitmap.height <= 0) {
            WarpedThresholdOcrLog.logSkipped("invalid bitmap size")
            return
        }

        val (baseBitmap, ownsArgbCopy) = WarpedThresholdBitmapConverter.ensureArgb8888(thresholdBitmap)
        val ocrBitmap = scaleToMinMlKitSize(baseBitmap)
        val recycleTargets = mutableListOf<Bitmap>()
        recycleTargets += thresholdBitmap
        if (ownsArgbCopy) {
            recycleTargets += baseBitmap
        }
        if (ocrBitmap !== baseBitmap) {
            recycleTargets += ocrBitmap
        }

        WarpedThresholdOcrLog.logInputBitmap(ocrBitmap)

        try {
            val inputImage = InputImage.fromBitmap(ocrBitmap, 0)
            recognizer.process(inputImage)
                .addOnSuccessListener { visionText ->
                    WarpedThresholdOcrLog.logSuccess(
                        visionText = visionText,
                        ocrWidth = ocrBitmap.width,
                        ocrHeight = ocrBitmap.height,
                        recognitionLogKey = recognitionLogKey,
                    )
                }
                .addOnFailureListener { error ->
                    WarpedThresholdOcrLog.logFailure(
                        error as? Exception ?: Exception(error),
                    )
                }
                .addOnCompleteListener {
                    recycleTargets.forEach { bitmap ->
                        if (!bitmap.isRecycled) {
                            bitmap.recycle()
                        }
                    }
                }
        } catch (error: Exception) {
            WarpedThresholdOcrLog.logFailure(error)
            recycleTargets.forEach { bitmap ->
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
        }
    }

    private fun scaleToMinMlKitSize(bitmap: Bitmap): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val scale = maxOf(
            MIN_ML_KIT_DIMENSION_PX.toFloat() / width,
            MIN_ML_KIT_DIMENSION_PX.toFloat() / height,
            1f,
        )
        if (scale <= 1f) {
            return bitmap
        }
        val targetWidth = (width * scale).toInt().coerceAtLeast(MIN_ML_KIT_DIMENSION_PX)
        val targetHeight = (height * scale).toInt().coerceAtLeast(MIN_ML_KIT_DIMENSION_PX)
        return Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)
    }
}
