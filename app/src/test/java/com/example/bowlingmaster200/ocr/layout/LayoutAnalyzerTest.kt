package com.example.bowlingmaster200.ocr.layout

import android.graphics.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutAnalyzerTest {

    @Test
    fun analyze_emptyElements_returnsEmptyResult() {
        val result = LayoutAnalyzer.analyze(
            elements = emptyList(),
            ocrWidth = 1280,
            ocrHeight = 400,
        )

        assertTrue(result.rows.isEmpty())
        assertEquals(0, result.elementCount)
        assertEquals(1280, result.ocrWidth)
        assertEquals(400, result.ocrHeight)
    }

    @Test
    fun analyze_singleElement_placesInRowZeroColumnZero() {
        val result = LayoutAnalyzer.analyze(
            elements = listOf(element("7", Rect(98, 72, 118, 96))),
            ocrWidth = 1280,
            ocrHeight = 400,
        )

        assertEquals(1, result.rows.size)
        val positioned = result.rows[0].elements.single()
        assertEquals("7", positioned.text)
        assertEquals(0, positioned.rowIndex)
        assertEquals(0, positioned.columnIndex)
        assertEquals(108f, positioned.centerX, 0.01f)
        assertEquals(84f, positioned.centerY, 0.01f)
    }

    @Test
    fun analyze_sameRow_sortsByCenterXAscending() {
        val result = LayoutAnalyzer.analyze(
            elements = listOf(
                element("2", Rect(130, 72, 148, 96)),
                element("7", Rect(98, 72, 118, 96)),
            ),
            ocrWidth = 1280,
            ocrHeight = 400,
        )

        assertEquals(1, result.rows.size)
        assertEquals(listOf("7", "2"), result.rows[0].elements.map { it.text })
        assertEquals(listOf(0, 1), result.rows[0].elements.map { it.columnIndex })
    }

    @Test
    fun analyze_differentRows_clustersByCenterY() {
        val result = LayoutAnalyzer.analyze(
            elements = listOf(
                element("26", Rect(220, 310, 252, 334)),
                element("7", Rect(98, 72, 118, 96)),
                element("2", Rect(130, 72, 148, 96)),
                element("44", Rect(340, 310, 372, 334)),
            ),
            ocrWidth = 1280,
            ocrHeight = 400,
        )

        assertEquals(2, result.rows.size)
        assertEquals(listOf("7", "2"), result.rows[0].elements.map { it.text })
        assertEquals(listOf("26", "44"), result.rows[1].elements.map { it.text })
        assertEquals(listOf(0, 1), result.rows[0].elements.map { it.rowIndex })
        assertEquals(listOf(1, 1), result.rows[1].elements.map { it.rowIndex })
    }

    @Test
    fun analyze_preservesOriginalText() {
        val result = LayoutAnalyzer.analyze(
            elements = listOf(element("  X  ", Rect(10, 10, 30, 30))),
            ocrWidth = 100,
            ocrHeight = 100,
        )

        assertEquals("  X  ", result.flatElements.single().text)
    }

    @Test
    fun analyze_preservesConfidenceWhenProvided() {
        val result = LayoutAnalyzer.analyze(
            elements = listOf(
                LayoutOcrElement(
                    text = "7",
                    boundingBox = Rect(98, 72, 118, 96),
                    confidence = 0.91f,
                ),
            ),
            ocrWidth = 1280,
            ocrHeight = 400,
        )

        assertEquals(0.91f, result.flatElements.single().confidence)
    }

    private fun element(text: String, bbox: Rect): LayoutOcrElement {
        return LayoutOcrElement(
            text = text,
            boundingBox = bbox,
            confidence = null,
        )
    }
}
