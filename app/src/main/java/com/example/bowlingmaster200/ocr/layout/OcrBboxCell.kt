package com.example.bowlingmaster200.ocr.layout

import android.graphics.Rect

/**
 * ML Kit 認識結果から flatten した bbox 付きセル（Step1 データ取得用 DTO）。
 */
data class OcrBboxCell(
    val text: String,
    val bbox: Rect,
    val normCenterX: Float,
    val normCenterY: Float,
    val source: Source,
    val region: ScoreSheetRegion,
) {
    enum class Source {
        ELEMENT,
        LINE,
    }
}
