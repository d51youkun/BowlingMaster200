package com.example.bowlingmaster200.ocr.detection

/**
 * DEBUG: adaptiveThreshold の C。
 * 既定値は [TWO]（[ScoreFrameFindContoursDebugConfig.adaptiveC] で変更可）。
 */
enum class AdaptiveC(
    val value: Double,
    val label: String,
) {
    TWO(2.0, "2"),
    FIVE(5.0, "5"),
    EIGHT(8.0, "8"),
    TEN(10.0, "10"),
}
