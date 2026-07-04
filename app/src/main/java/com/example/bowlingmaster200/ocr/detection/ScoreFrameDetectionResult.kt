package com.example.bowlingmaster200.ocr.detection

import android.graphics.Bitmap
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f

data class ScoreFrameDetectionResult(
    val contour: MatOfPoint?,
    val polygon: MatOfPoint2f?,
    val warpedBitmap: Bitmap?,
    val debugBitmap: Bitmap?,
    val diagnostics: ScoreFrameDetectionDiagnostics,
)
