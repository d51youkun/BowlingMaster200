package com.example.bowlingmaster200.ocr.service

import android.content.Context
import android.graphics.Bitmap

/**
 * DEBUG 専用: ML Kit 投入直前の Bitmap を PNG 保存し、Logcat にパスを出力する。
 */
object OcrMlKitInputDebugSnapshot {

    const val FILE_NAME = OcrDebugSnapshot.FILE_ORIGINAL

    fun snapshotFile(context: Context) = OcrDebugSnapshot.originalFile(context)

    fun exists(context: Context): Boolean = OcrDebugSnapshot.existsOriginal(context)

    fun save(context: Context, bitmap: Bitmap, rotationDegrees: Int) {
        OcrDebugSnapshot.saveOriginal(context, bitmap)
    }
}
