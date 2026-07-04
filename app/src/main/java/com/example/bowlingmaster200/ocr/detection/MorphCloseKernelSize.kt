package com.example.bowlingmaster200.ocr.detection

/**
 * DEBUG: MORPH_CLOSE の構造化カーネル辺長。
 * 既定値は [THREE]（[ScoreFrameFindContoursDebugConfig.morphCloseKernelSize] で変更可）。
 */
enum class MorphCloseKernelSize(
    val size: Int,
    val label: String,
) {
    THREE(3, "3x3"),
    FIVE(5, "5x5"),
    SEVEN(7, "7x7"),
}
