package com.example.bowlingmaster200.ocr.preprocess

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.example.bowlingmaster200.BuildConfig
import com.example.bowlingmaster200.ocr.detection.ScoreFrameFindContoursDebugConfig
import com.example.bowlingmaster200.ocr.service.OcrDebugSnapshot
import java.io.File
import org.opencv.core.Mat

/**
 * DEBUG: warpedBitmap の OCR 前処理 threshold 画像を PNG 保存する。
 */
object WarpedOcrPreprocessDebugSnapshot {

    private const val TAG = "WarpedOcrPreprocessDebugSnapshot"

    fun saveOcrRoi(
        regionPrefix: String,
        roiBitmap: Bitmap,
        context: Context?,
    ) {
        val fileName = "04_ocr_roi_$regionPrefix.png"
        if (!BuildConfig.DEBUG) {
            Log.w(TAG, "skip $fileName: BuildConfig.DEBUG=false")
            return
        }
        if (!ScoreFrameFindContoursDebugConfig.saveSnapshots) {
            Log.w(TAG, "skip $fileName: saveSnapshots=false")
            return
        }
        val ctx = context ?: run {
            Log.w(TAG, "skip $fileName: context=null")
            return
        }
        saveBitmap(ctx, roiBitmap, fileName)
    }

    fun saveRegionMats(
        regionPrefix: String,
        gray: Mat,
        threshold: Mat,
        thresholdBitmap: Bitmap? = null,
        context: Context?,
    ) {
        if (!BuildConfig.DEBUG || !ScoreFrameFindContoursDebugConfig.saveSnapshots) return
        if (regionPrefix != "upper") return

        val ctx = context ?: return

        try {
            if (thresholdBitmap != null) {
                OcrDebugSnapshot.saveThreshold(ctx, thresholdBitmap)
            } else {
                OcrDebugSnapshot.saveThresholdFromMat(ctx, threshold)
            }
            Log.d(
                TAG,
                "threshold snapshot saved to ${OcrDebugSnapshot.snapshotDir(ctx).absolutePath}",
            )
        } catch (error: Exception) {
            Log.w(TAG, "failed to save threshold snapshot", error)
        }
    }

    private fun saveBitmap(context: Context, bitmap: Bitmap, fileName: String) {
        if (bitmap.isRecycled) {
            Log.w(TAG, "skip $fileName: bitmap recycled")
            return
        }
        try {
            val dir = OcrDebugSnapshot.snapshotDir(context)
            if (!dir.exists()) {
                dir.mkdirs()
            }
            val file = File(dir, fileName)
            file.outputStream().use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                    "PNG compress failed for $fileName"
                }
            }
            Log.d(TAG, "saved $fileName -> ${file.absolutePath}")
        } catch (error: Exception) {
            Log.w(TAG, "failed to save $fileName", error)
        }
    }
}
