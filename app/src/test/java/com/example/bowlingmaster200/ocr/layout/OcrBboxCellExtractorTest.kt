package com.example.bowlingmaster200.ocr.layout

import android.graphics.Rect
import com.google.mlkit.vision.text.Text
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrBboxCellExtractorTest {

    @Test
    fun extract_emptyVisionText_returnsEmpty() {
        val visionText = mockk<Text>()
        every { visionText.textBlocks } returns emptyList()

        assertTrue(
            OcrBboxCellExtractor.extract(visionText, 1280, 400).isEmpty(),
        )
    }

    @Test
    fun extract_invalidOcrSize_returnsEmpty() {
        val visionText = mockk<Text>()
        every { visionText.textBlocks } returns emptyList()

        assertTrue(OcrBboxCellExtractor.extract(visionText, 0, 400).isEmpty())
        assertTrue(OcrBboxCellExtractor.extract(visionText, 1280, 0).isEmpty())
    }

    @Test
    fun extract_prefersElementsOverLine() {
        val element = mockElement("7", Rect(98, 72, 118, 96))
        val line = mockLine("7", Rect(98, 72, 118, 96), listOf(element))
        val block = mockBlock(listOf(line))
        val visionText = mockVisionText(listOf(block))

        val cells = OcrBboxCellExtractor.extract(visionText, 1280, 400)

        assertEquals(1, cells.size)
        assertEquals("7", cells[0].text)
        assertEquals(OcrBboxCell.Source.ELEMENT, cells[0].source)
        assertEquals(0.084375f, cells[0].normCenterX, 0.0001f)
        assertEquals(0.210f, cells[0].normCenterY, 0.0001f)
    }

    @Test
    fun extract_usesLineWhenElementsEmpty() {
        val line = mockLine("26", Rect(220, 310, 252, 334), emptyList())
        val block = mockBlock(listOf(line))
        val visionText = mockVisionText(listOf(block))

        val cells = OcrBboxCellExtractor.extract(visionText, 1280, 400)

        assertEquals(1, cells.size)
        assertEquals("26", cells[0].text)
        assertEquals(OcrBboxCell.Source.LINE, cells[0].source)
    }

    @Test
    fun extract_fixtureLikeHierarchy_matchesExpectedCountAndSources() {
        val bowlingLine1 = mockLine(
            text = "7",
            bbox = Rect(98, 72, 118, 96),
            elements = listOf(mockElement("7", Rect(98, 72, 118, 96))),
        )
        val bowlingLine2 = mockLine(
            text = "2",
            bbox = Rect(130, 72, 148, 96),
            elements = listOf(mockElement("2", Rect(130, 72, 148, 96))),
        )
        val cumulativeLine1 = mockLine(
            text = "26",
            bbox = Rect(220, 310, 252, 334),
            elements = emptyList(),
        )
        val cumulativeLine2 = mockLine(
            text = "44",
            bbox = Rect(340, 310, 372, 334),
            elements = emptyList(),
        )
        val visionText = mockVisionText(
            listOf(
                mockBlock(listOf(bowlingLine1, bowlingLine2)),
                mockBlock(listOf(cumulativeLine1)),
                mockBlock(listOf(cumulativeLine2)),
            ),
        )

        val cells = OcrBboxCellExtractor.extract(visionText, 1280, 400)

        assertEquals(4, cells.size)
        assertEquals(
            listOf(
                OcrBboxCell.Source.ELEMENT,
                OcrBboxCell.Source.ELEMENT,
                OcrBboxCell.Source.LINE,
                OcrBboxCell.Source.LINE,
            ),
            cells.map { it.source },
        )
        assertEquals(listOf("7", "2", "26", "44"), cells.map { it.text })
        assertEquals(
            listOf(
                ScoreSheetRegion.BOWLING_RESULT,
                ScoreSheetRegion.BOWLING_RESULT,
                ScoreSheetRegion.CUMULATIVE_SCORE,
                ScoreSheetRegion.CUMULATIVE_SCORE,
            ),
            cells.map { it.region },
        )
    }

    @Test
    fun extract_dedupesIdenticalBbox() {
        val element1 = mockElement("7", Rect(98, 72, 118, 96))
        val element2 = mockElement("7", Rect(98, 72, 118, 96))
        val line = mockLine("7", Rect(98, 72, 118, 96), listOf(element1, element2))
        val block = mockBlock(listOf(line))
        val visionText = mockVisionText(listOf(block))

        val cells = OcrBboxCellExtractor.extract(visionText, 1280, 400)

        assertEquals(1, cells.size)
    }

    @Test
    fun extract_skipsBlankTextAndNullBbox() {
        val blankElement = mockElement("   ", Rect(10, 10, 20, 20))
        val nullBboxElement = mockElement("7", null)
        val line = mockLine("26", null, listOf(blankElement, nullBboxElement))
        val block = mockBlock(listOf(line))
        val visionText = mockVisionText(listOf(block))

        assertTrue(OcrBboxCellExtractor.extract(visionText, 1280, 400).isEmpty())
    }

    @Test
    fun extract_sortsByTopThenLeft() {
        val lineRight = mockLine("2", Rect(130, 72, 148, 96), emptyList())
        val lineLeft = mockLine("7", Rect(98, 72, 118, 96), emptyList())
        val lineLower = mockLine("26", Rect(220, 310, 252, 334), emptyList())
        val block = mockBlock(listOf(lineRight, lineLower, lineLeft))
        val visionText = mockVisionText(listOf(block))

        val cells = OcrBboxCellExtractor.extract(visionText, 1280, 400)

        assertEquals(listOf("7", "2", "26"), cells.map { it.text })
    }

    private fun mockVisionText(blocks: List<Text.TextBlock>): Text {
        val visionText = mockk<Text>()
        every { visionText.textBlocks } returns blocks
        return visionText
    }

    private fun mockBlock(lines: List<Text.Line>): Text.TextBlock {
        val block = mockk<Text.TextBlock>()
        every { block.lines } returns lines
        return block
    }

    private fun mockLine(
        text: String,
        bbox: Rect?,
        elements: List<Text.Element>,
    ): Text.Line {
        val line = mockk<Text.Line>()
        every { line.text } returns text
        every { line.boundingBox } returns bbox
        every { line.elements } returns elements
        return line
    }

    private fun mockElement(text: String, bbox: Rect?): Text.Element {
        val element = mockk<Text.Element>()
        every { element.text } returns text
        every { element.boundingBox } returns bbox
        return element
    }
}
