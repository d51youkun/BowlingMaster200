package com.example.bowlingmaster200.ocr.service

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.example.bowlingmaster200.BuildConfig
import com.example.bowlingmaster200.ocr.preprocess.WarpedThresholdBitmapConverter
import java.io.File
import org.opencv.core.Mat

/**
 * DEBUG: OCR パイプライン各段階の画像を [ocr_debug] に保存する。
 */
object OcrDebugSnapshot {

    private const val TAG = "OcrDebugSnapshot"
    private const val DIR_NAME = "ocr_debug"

    const val FILE_ORIGINAL = "01_original.png"
    const val FILE_WARP = "02_warp.png"
    const val FILE_THRESHOLD = "03_threshold.png"

    fun snapshotDir(context: Context): File {
        return context.getExternalFilesDir(DIR_NAME)
            ?: File(context.cacheDir, DIR_NAME)
    }

    fun originalFile(context: Context): File = File(snapshotDir(context), FILE_ORIGINAL)

    fun existsOriginal(context: Context): Boolean {
        if (!BuildConfig.DEBUG) return false
        val file = originalFile(context)
        return file.exists() && file.length() > 0L
    }

    fun saveOriginal(context: Context, bitmap: Bitmap) {
        saveBitmap(context, bitmap, FILE_ORIGINAL)
    }

    fun saveWarp(context: Context, bitmap: Bitmap) {
        saveBitmap(context, bitmap, FILE_WARP)
    }

    fun saveThreshold(context: Context, bitmap: Bitmap) {
        saveBitmap(context, bitmap, FILE_THRESHOLD)
    }

    fun saveThresholdFromMat(context: Context, mat: Mat) {
        if (!BuildConfig.DEBUG) return
        val bitmap = WarpedThresholdBitmapConverter.fromMat(mat) ?: run {
            Log.w(TAG, "skip $FILE_THRESHOLD: unsupported mat channels=${mat.channels()}")
            return
        }
        try {
            saveThreshold(context, bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    private fun saveBitmap(context: Context, bitmap: Bitmap, fileName: String) {
        if (!BuildConfig.DEBUG) return
        if (bitmap.isRecycled) {
            Log.w(TAG, "skip $fileName: bitmap recycled")
            return
        }
        try {
            val dir = snapshotDir(context)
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
