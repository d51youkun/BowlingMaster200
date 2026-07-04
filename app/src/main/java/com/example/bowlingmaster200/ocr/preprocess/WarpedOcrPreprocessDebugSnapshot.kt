package com.example.bowlingmaster200.ocr.preprocess

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.example.bowlingmaster200.BuildConfig
import com.example.bowlingmaster200.ocr.detection.ScoreFrameFindContoursDebugConfig
import org.opencv.core.Mat
import java.io.File

/**
 * DEBUG: warpedBitmap の OCR 前処理各段階 Mat を PNG 保存する。
 */
object WarpedOcrPreprocessDebugSnapshot {

    private const val TAG = "WarpedOcrPreprocessDebugSnapshot"
    private const val PARENT_DIR = "ocr_debug"
    private const val DIR_NAME = "warped_preprocess"

    fun snapshotDir(context: Context): File {
        val parent = context.getExternalFilesDir(PARENT_DIR)
            ?: File(context.cacheDir, PARENT_DIR)
        return File(parent, DIR_NAME)
    }

    fun savePipelineMats(
        gray: Mat,
        blur: Mat,
        threshold: Mat,
        thresholdBitmap: Bitmap? = null,
        context: Context? = ScoreFrameFindContoursDebugConfig.snapshotContext,
    ) {
        if (!BuildConfig.DEBUG || !ScoreFrameFindContoursDebugConfig.saveSnapshots) return
        val ctx = context ?: return
        try {
            val dir = snapshotDir(ctx)
            if (!dir.exists()) {
                dir.mkdirs()
            }
            saveMat(ctx, gray, "warped_gray.png")
            saveMat(ctx, blur, "warped_blur.png")
            if (thresholdBitmap != null) {
                saveBitmap(ctx, thresholdBitmap, "warped_threshold.png")
            } else {
                saveMat(ctx, threshold, "warped_threshold.png")
            }
            Log.d(TAG, "pipeline snapshots saved to ${dir.absolutePath}")
        } catch (error: Exception) {
            Log.w(TAG, "failed to save warped preprocess pipeline snapshots", error)
        }
    }

    private fun saveMat(context: Context, mat: Mat, fileName: String) {
        val bitmap = WarpedThresholdBitmapConverter.fromMat(mat) ?: run {
            Log.w(TAG, "skip snapshot $fileName: unsupported mat channels=${mat.channels()}")
            return
        }
        try {
            writeBitmap(context, bitmap, fileName)
        } finally {
            bitmap.recycle()
        }
    }

    private fun saveBitmap(context: Context, bitmap: Bitmap, fileName: String) {
        if (bitmap.isRecycled) {
            Log.w(TAG, "skip snapshot $fileName: bitmap recycled")
            return
        }
        writeBitmap(context, bitmap, fileName)
    }

    private fun writeBitmap(context: Context, bitmap: Bitmap, fileName: String) {
        val file = File(snapshotDir(context), fileName)
        file.outputStream().use { output ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                "PNG compress failed for $fileName"
            }
        }
        Log.d(TAG, "saved $fileName -> ${file.absolutePath}")
    }
}
