package com.example.bowlingmaster200.ocr.layout

import android.util.Log
import com.example.bowlingmaster200.BuildConfig

/**
 * [LayoutAnalyzer] のデバッグログ出力。
 */
internal object LayoutAnalyzerLog {

    private const val TAG = "LayoutAnalysis"

    fun log(result: LayoutAnalysisResult) {
        if (!BuildConfig.DEBUG) return

        if (result.rows.isEmpty()) {
            Log.d(TAG, "[LayoutAnalysis] (empty)")
            Log.d(TAG, "[LayoutAnalysis] Rows = 0")
            Log.d(TAG, "[LayoutAnalysis] Elements = 0")
            return
        }

        logRowListing(result)
        logElementDetails(result)
        logSummary(result)
    }

    private fun logRowListing(result: LayoutAnalysisResult) {
        Log.d(
            TAG,
            buildString {
                appendLine("[LayoutAnalysis]")
                result.rows.forEach { row ->
                    appendLine("Row ${row.rowIndex}")
                    row.elements.forEach { element ->
                        appendLine("  [${element.columnIndex}] \"${element.text}\"")
                    }
                    if (row.rowIndex < result.rows.lastIndex) {
                        appendLine()
                    }
                }
            },
        )
    }

    private fun logElementDetails(result: LayoutAnalysisResult) {
        result.flatElements.forEachIndexed { index, element ->
            val total = result.elementCount
            val confidenceText = element.confidence?.let { "%.3f".format(it) } ?: "n/a"
            Log.d(
                TAG,
                "[LayoutAnalysis] [${index + 1}/$total] " +
                    "text=\"${element.text}\" " +
                    "centerX=${"%.1f".format(element.centerX)} " +
                    "centerY=${"%.1f".format(element.centerY)} " +
                    "boundingBox=${element.boundingBox} " +
                    "confidence=$confidenceText " +
                    "row=${element.rowIndex} " +
                    "rowInnerIndex=${element.columnIndex}",
            )
        }
    }

    private fun logSummary(result: LayoutAnalysisResult) {
        Log.d(TAG, "[LayoutAnalysis] Rows = ${result.rows.size}")
        Log.d(TAG, "[LayoutAnalysis] Elements = ${result.elementCount}")
    }
}
