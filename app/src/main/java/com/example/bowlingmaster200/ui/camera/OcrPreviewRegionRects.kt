package com.example.bowlingmaster200.ui.camera

import android.graphics.Rect
import com.example.bowlingmaster200.ocr.image.CaptureGuideFrame

/**
 * DEBUG オーバーレイ用。拡張比率は [com.example.bowlingmaster200.ocr.image.OcrInputBitmapPipeline] と同一。
 */
internal object OcrPreviewRegionRects {

    private const val OCR_BOTTOM_EXTEND_IMAGE_RATIO = 0.022f
    private const val OCR_LEFT_EXTEND_IMAGE_RATIO = 0.09f
    private const val OCR_RIGHT_EXTEND_IMAGE_RATIO = 0.13f

    fun orientedSize(bufferWidth: Int, bufferHeight: Int, rotationDegrees: Int): Pair<Int, Int> {
        return if (rotationDegrees % 180 == 90) {
            bufferHeight to bufferWidth
        } else {
            bufferWidth to bufferHeight
        }
    }

    fun guideRect(orientedWidth: Int, orientedHeight: Int): Rect =
        CaptureGuideFrame.toPixelRect(orientedWidth, orientedHeight)

    fun ocrRect(orientedWidth: Int, orientedHeight: Int): Rect {
        val guide = CaptureGuideFrame.toPixelRect(orientedWidth, orientedHeight)
        val leftExt = (orientedWidth * OCR_LEFT_EXTEND_IMAGE_RATIO).toInt()
        val rightExt = (orientedWidth * OCR_RIGHT_EXTEND_IMAGE_RATIO).toInt()
        val bottomExt = (orientedHeight * OCR_BOTTOM_EXTEND_IMAGE_RATIO).toInt()

        val extendedLeft = (guide.left - leftExt).coerceAtLeast(0)
        val extendedRight = (guide.right + rightExt).coerceAtMost(orientedWidth)
        val extendedBottom = (guide.bottom + bottomExt).coerceAtMost(orientedHeight)
        return Rect(extendedLeft, guide.top, extendedRight, extendedBottom)
    }
}
