package com.example.bowlingmaster200.ocr.detection

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.example.bowlingmaster200.BuildConfig
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc
import java.io.File

/**
 * DEBUG: findContours 直前の各処理段階 Mat を PNG 保存する。
 */
object ScoreFrameFindContoursDebugSnapshot {

    private const val TAG = "ScoreFrameFindContoursDebugSnapshot"
    private const val PARENT_DIR = "ocr_debug"
    private const val DIR_NAME = "find_contours"

    fun snapshotDir(context: Context): File {
        val parent = context.getExternalFilesDir(PARENT_DIR)
            ?: File(context.cacheDir, PARENT_DIR)
        return File(parent, DIR_NAME)
    }

    fun savePipelineMats(
        gray: Mat,
        blur: Mat,
        threshold: Mat,
        morph: Mat,
        findContoursInput: Mat,
        context: Context? = ScoreFrameFindContoursDebugConfig.snapshotContext,
    ) {
        if (!BuildConfig.DEBUG || !ScoreFrameFindContoursDebugConfig.saveSnapshots) return
        val ctx = context ?: return
        try {
            val dir = snapshotDir(ctx)
            if (!dir.exists()) {
                dir.mkdirs()
            }
            saveMat(ctx, gray, "gray.png")
            saveMat(ctx, blur, "blur.png")
            saveMat(ctx, threshold, "threshold.png")
            saveMat(ctx, morph, "morph.png")
            saveMat(ctx, findContoursInput, "findContours_input.png")
            Log.d(TAG, "pipeline snapshots saved to ${dir.absolutePath}")
        } catch (error: Exception) {
            Log.w(TAG, "failed to save findContours pipeline snapshots", error)
        }
    }

    private fun saveMat(context: Context, mat: Mat, fileName: String) {
        val bitmap = matToBitmap(mat) ?: run {
            Log.w(TAG, "skip snapshot $fileName: unsupported mat channels=${mat.channels()}")
            return
        }
        try {
            val file = File(snapshotDir(context), fileName)
            file.outputStream().use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                    "PNG compress failed for $fileName"
                }
            }
            Log.d(TAG, "saved $fileName -> ${file.absolutePath}")
        } finally {
            bitmap.recycle()
        }
    }

    private fun matToBitmap(mat: Mat): Bitmap? {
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
}
