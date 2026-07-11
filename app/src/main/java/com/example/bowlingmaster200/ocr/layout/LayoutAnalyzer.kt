package com.example.bowlingmaster200.ocr.layout

import android.graphics.Rect
import com.google.mlkit.vision.text.Text
import kotlin.math.abs

/**
 * ML Kit OCR 結果を BoundingBox 中心座標で行・列クラスタリングする。
 *
 * OCR 文字列は変更しない。ボウリングルール判定やスコア解析は行わない。
 */
object LayoutAnalyzer {

    private const val ROW_Y_THRESHOLD_RATIO = 0.5f
    private const val MIN_ROW_Y_THRESHOLD_PX = 4f

    fun analyzeFromMlKit(
        visionText: Text,
        ocrWidth: Int,
        ocrHeight: Int,
    ): LayoutAnalysisResult {
        val elements = LayoutMlKitInputAdapter.extract(visionText)
        return analyze(elements, ocrWidth, ocrHeight)
    }

    fun analyze(
        elements: List<LayoutOcrElement>,
        ocrWidth: Int,
        ocrHeight: Int,
    ): LayoutAnalysisResult {
        val result = buildResult(
            elements = elements,
            ocrWidth = ocrWidth,
            ocrHeight = ocrHeight,
        )
        LayoutAnalyzerLog.log(result)
        return result
    }

    private fun buildResult(
        elements: List<LayoutOcrElement>,
        ocrWidth: Int,
        ocrHeight: Int,
    ): LayoutAnalysisResult {
        if (elements.isEmpty()) {
            return LayoutAnalysisResult(
                rows = emptyList(),
                ocrWidth = ocrWidth,
                ocrHeight = ocrHeight,
            )
        }

        val centered = elements.map { element ->
            val bbox = element.boundingBox
            CenteredElement(
                element = element,
                centerX = (bbox.left + bbox.right) / 2f,
                centerY = (bbox.top + bbox.bottom) / 2f,
            )
        }

        val rowThreshold = rowYThreshold(centered)
        val clusteredRows = clusterRowsByCenterY(centered, rowThreshold)
        val rows = clusteredRows.mapIndexed { rowIndex, rowElements ->
            val positioned = rowElements
                .sortedBy { it.centerX }
                .mapIndexed { columnIndex, centeredElement ->
                    val source = centeredElement.element
                    LayoutPositionedElement(
                        text = source.text,
                        boundingBox = Rect(source.boundingBox),
                        centerX = centeredElement.centerX,
                        centerY = centeredElement.centerY,
                        confidence = source.confidence,
                        rowIndex = rowIndex,
                        columnIndex = columnIndex,
                    )
                }
            LayoutRow(
                rowIndex = rowIndex,
                elements = positioned,
            )
        }

        return LayoutAnalysisResult(
            rows = rows,
            ocrWidth = ocrWidth,
            ocrHeight = ocrHeight,
        )
    }

    private fun rowYThreshold(elements: List<CenteredElement>): Float {
        val heights = elements
            .map { it.element.boundingBox.height().toFloat() }
            .sorted()
        val medianHeight = heights[heights.size / 2]
        return maxOf(medianHeight * ROW_Y_THRESHOLD_RATIO, MIN_ROW_Y_THRESHOLD_PX)
    }

    private fun clusterRowsByCenterY(
        elements: List<CenteredElement>,
        rowThreshold: Float,
    ): List<List<CenteredElement>> {
        val sortedByY = elements.sortedBy { it.centerY }
        val rows = mutableListOf<MutableList<CenteredElement>>()
        var currentRow = mutableListOf<CenteredElement>()
        var currentRowCenterY = sortedByY.first().centerY

        for (element in sortedByY) {
            if (currentRow.isEmpty()) {
                currentRow.add(element)
                currentRowCenterY = element.centerY
                continue
            }

            if (abs(element.centerY - currentRowCenterY) <= rowThreshold) {
                currentRow.add(element)
                currentRowCenterY = currentRow.map { it.centerY }.average().toFloat()
            } else {
                rows.add(currentRow)
                currentRow = mutableListOf(element)
                currentRowCenterY = element.centerY
            }
        }
        if (currentRow.isNotEmpty()) {
            rows.add(currentRow)
        }
        return rows
    }

    private data class CenteredElement(
        val element: LayoutOcrElement,
        val centerX: Float,
        val centerY: Float,
    )

}
