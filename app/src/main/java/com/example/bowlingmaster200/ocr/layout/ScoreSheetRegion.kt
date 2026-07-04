package com.example.bowlingmaster200.ocr.layout

/**
 * スコアシート OCR 画像内の Y 帯による領域分類（Step2 調査用）。
 */
enum class ScoreSheetRegion(val logKey: String) {
    BOWLING_RESULT("bowling_result"),
    CUMULATIVE_SCORE("cumulative_score"),
    OVERLAP_BAND("overlap_band"),
    OUTSIDE_OCR("outside_ocr"),
}
