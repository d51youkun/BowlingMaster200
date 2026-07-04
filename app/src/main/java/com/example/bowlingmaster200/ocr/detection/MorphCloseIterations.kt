package com.example.bowlingmaster200.ocr.detection

/**
 * DEBUG: MORPH_CLOSE の iterations。
 * 既定値は [ONE]（[ScoreFrameFindContoursDebugConfig.morphCloseIterations] で変更可）。
 */
enum class MorphCloseIterations(
    val value: Int,
    val label: String,
) {
    ONE(1, "1"),
    TWO(2, "2"),
    THREE(3, "3"),
}
