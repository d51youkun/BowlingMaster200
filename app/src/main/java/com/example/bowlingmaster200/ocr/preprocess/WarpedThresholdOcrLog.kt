package com.example.bowlingmaster200.ocr.preprocess

import android.graphics.Bitmap
import android.util.Log
import com.example.bowlingmaster200.ocr.layout.LayoutAnalyzer
import com.example.bowlingmaster200.ocr.service.MlKitTextStructureLog
import com.google.mlkit.vision.text.Text

/**
 * warped_threshold の ML Kit 認識結果を Logcat に出力する。
 */
internal object WarpedThresholdOcrLog {

    private const val TAG = "WarpedThresholdOcr"

    fun logInputBitmap(bitmap: Bitmap) {
        Log.d(
            TAG,
            buildString {
                appendLine("InputImage bitmap diagnostics (before fromBitmap):")
                appendLine("Bitmap width=${bitmap.width}")
                appendLine("Bitmap height=${bitmap.height}")
                appendLine("Bitmap config=${bitmap.config}")
                appendLine("Bitmap isMutable=${bitmap.isMutable}")
                appendLine("Bitmap recycled=${bitmap.isRecycled}")
            },
        )
    }

    fun logSuccess(
        visionText: Text,
        ocrWidth: Int,
        ocrHeight: Int,
        recognitionLogKey: String = "recognitionText",
    ) {
        MlKitTextStructureLog.log(visionText)
        Log.d(
            TAG,
            buildString {
                appendLine("$recognitionLogKey=${visionText.text}")
                visionText.textBlocks.forEachIndexed { blockIndex, block ->
                    block.lines.forEachIndexed { lineIndex, line ->
                        appendLine(
                            "line[$blockIndex/$lineIndex] text=\"${line.text}\" " +
                                "boundingBox=${line.boundingBox}",
                        )
                        line.elements.forEachIndexed { elementIndex, element ->
                            appendLine(
                                "element[$blockIndex/$lineIndex/$elementIndex] " +
                                    "text=\"${element.text}\" boundingBox=${element.boundingBox}",
                            )
                        }
                    }
                }
            },
        )
        LayoutAnalyzer.analyzeFromMlKit(
            visionText = visionText,
            ocrWidth = ocrWidth,
            ocrHeight = ocrHeight,
        )
    }

    fun logFailure(error: Exception) {
        Log.e(TAG, "warped_threshold OCR failed: ${error.message}", error)
    }

    fun logSkipped(reason: String) {
        Log.d(TAG, "warped_threshold OCR skipped: $reason")
    }
}
