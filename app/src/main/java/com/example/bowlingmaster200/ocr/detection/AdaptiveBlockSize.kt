package com.example.bowlingmaster200.ocr.detection

/**
 * DEBUG: adaptiveThreshold の blockSize。
 * 既定値は [ELEVEN]（[ScoreFrameFindContoursDebugConfig.adaptiveBlockSize] で変更可）。
 */
enum class AdaptiveBlockSize(
    val value: Int,
    val label: String,
) {
    ELEVEN(11, "11"),
    FIFTEEN(15, "15"),
    TWENTY_ONE(21, "21"),
    THIRTY_ONE(31, "31"),
}
