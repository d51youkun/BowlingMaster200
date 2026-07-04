package com.example.bowlingmaster200.ocr.detection

import org.opencv.imgproc.Imgproc

/**
 * DEBUG: [Imgproc.findContours] の retrieval モード切替。
 * 既定値は [TREE]（[ScoreFrameFindContoursDebugConfig.retrievalMode] で変更可）。
 */
enum class FindContoursRetrievalMode(
    val imgprocConstant: Int,
    val label: String,
) {
    EXTERNAL(Imgproc.RETR_EXTERNAL, "RETR_EXTERNAL"),
    LIST(Imgproc.RETR_LIST, "RETR_LIST"),
    TREE(Imgproc.RETR_TREE, "RETR_TREE"),
}
