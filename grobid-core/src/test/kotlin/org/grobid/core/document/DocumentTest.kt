/*
 * Copyright 2008-2026 GROBID contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.grobid.core.document

import org.grobid.core.analyzers.GrobidAnalyzer
import org.grobid.core.data.Figure
import org.grobid.core.layout.Block
import org.grobid.core.layout.BoundingBox
import org.grobid.core.layout.GraphicObject
import org.grobid.core.layout.GraphicObjectType
import org.grobid.core.layout.Page
import org.grobid.core.utilities.GrobidProperties
import org.grobid.core.utilities.LayoutTokensUtil
import org.hamcrest.CoreMatchers.`is`
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.hasSize
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.*
import javax.xml.parsers.SAXParserFactory

/**
 * See https://github.com/kermitt2/grobid/pull/475
 *
 */
class DocumentTest {
    @Before
    @Throws(Exception::class)
    fun setUp() {
        GrobidProperties.getInstance()
    }

    @Test
    @Throws(Exception::class)
    fun shouldNotFailToParseValidXml() {
        Document.parseInputStream(
            ByteArrayInputStream(validXmlBytes),
            SAXParserFactory.newInstance(),
            DefaultHandler(),
        )
    }

    @Test
    @Throws(Exception::class)
    fun shouldNotFailToParseInvalidUtf8ByteSequenceXmlByDefault() {
        Document.parseInputStream(
            ByteArrayInputStream(xmlBytesWithInvalidUtf8Sequence),
            SAXParserFactory.newInstance(),
            DefaultHandler(),
        )
    }

    @Test
    @Throws(Exception::class)
    fun testGetFigureLayoutTokens_paragraphFarFromCaption_shouldRemoveParagraph() {
        val text = "This is some garbage that comes before the figure..\n" +
            "d\n" +
            "d\n" +
            "d\n" +
            "sss\n" +
            "Figure 1: This is a caption.\n" +
            "d\n" +
            "and a paragraph we want to keep or revert back into the fulltext.\n"

        val tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(text)
        val figure = Figure()

        val block1 = Block()
        block1.tokens = tokens.subList(0, 20)
        block1.boundingBox = BoundingBox.fromPointAndDimensions(1, 10.0, 10.0, 10.0, 10.0)
        val block2 = Block()
        block2.tokens = tokens.subList(20, 25)
        block2.boundingBox = BoundingBox.fromPointAndDimensions(1, 10.0, 20.0, 10.0, 10.0)
        val block3 = Block()
        block3.tokens = tokens.subList(25, 28)
        block3.boundingBox = BoundingBox.fromPointAndDimensions(1, 10.0, 30.0, 10.0, 10.0)
        val block4 = Block()
        block4.tokens = tokens.subList(28, 41)
        block4.boundingBox = BoundingBox.fromPointAndDimensions(1, 10.0, 50.0, 10.0, 10.0)
        val block5 = Block()
        block5.tokens = tokens.subList(41, 71)
        block5.boundingBox = BoundingBox.fromPointAndDimensions(1, 10.0, 80.0, 10.0, 10.0)

        val doc = Document()
        doc.blocks = Arrays.asList(block1, block2, block3, block4, block5)

        figure.blockPtrs = TreeSet(Arrays.asList(0, 1, 2, 3, 4))

        val captionString = "This is a caption."
        val captionLayoutTokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(captionString)
        figure.setCaption(StringBuilder(captionString))
        figure.layoutTokens = tokens
        figure.captionLayoutTokens = captionLayoutTokens

        val output = doc.getFigureLayoutTokens(figure)

        assertThat(LayoutTokensUtil.toText(output.left), `is`("Figure 1: This is a caption."))
        assertThat(output.right, hasSize(1))
        assertThat(
            LayoutTokensUtil.toText(output.right[0]),
            `is`(LayoutTokensUtil.toText(block5.tokens)),
        )
    }

    @Test
    @Throws(Exception::class)
    fun testGetFigureLayoutTokens_paragraphFarFromCaptionWithBlockNotMatching_shouldRemoveParagraph() {
        val text = "This is some garbage that comes before the figure..\n" +
            "d\n" +
            "d\n" +
            "d\n" +
            "sss\n" +
            "Figure 1: This is a caption.\n" +
            "d\n" +
            "and a paragraph we want to keep or revert back into the fulltext.\n"

        val tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(text)
        val figure = Figure()

        val block1 = Block()
        block1.tokens = tokens.subList(0, 20)
        block1.boundingBox = BoundingBox.fromPointAndDimensions(1, 10.0, 10.0, 10.0, 10.0)
        val block2 = Block()
        block2.tokens = tokens.subList(20, 25)
        block2.boundingBox = BoundingBox.fromPointAndDimensions(1, 10.0, 20.0, 10.0, 10.0)
        val block3 = Block()
        block3.tokens = tokens.subList(25, 28)
        block3.boundingBox = BoundingBox.fromPointAndDimensions(1, 10.0, 30.0, 10.0, 10.0)
        val block4 = Block()
        block4.tokens = tokens.subList(28, 41)
        block4.boundingBox = BoundingBox.fromPointAndDimensions(1, 10.0, 50.0, 10.0, 10.0)
        val block5 = Block()
        val block5OriginalTokens = tokens.subList(41, 71)
        block5.tokens = block5OriginalTokens + GrobidAnalyzer.getInstance().tokenizeWithLayoutToken("Some additional text.")
        block5.boundingBox = BoundingBox.fromPointAndDimensions(1, 10.0, 80.0, 10.0, 10.0)

        val doc = Document()
        doc.blocks = Arrays.asList(
            block1,
            block2,
            block3,
            block4,
            block5,
        )

        figure.blockPtrs = TreeSet(listOf(0, 1, 2, 3, 4))

        val captionString = "This is a caption."
        val captionLayoutTokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(captionString)
        figure.setCaption(StringBuilder(captionString))
        figure.layoutTokens = tokens
        figure.captionLayoutTokens = captionLayoutTokens

        val output = doc.getFigureLayoutTokens(figure)

        assertThat(LayoutTokensUtil.toText(output.left), `is`("Figure 1: This is a caption."))
        assertThat(
            LayoutTokensUtil.toText(output.right[0]),
            `is`(LayoutTokensUtil.toText(block5OriginalTokens)),
        )
    }

    @Test
    @Throws(Exception::class)
    fun testGetFigureLayoutTokens_paragraphClosedFromCaption_shouldNotRemoveParagraph() {
        val text = "This is some garbage that comes before the figure..\n" +
            "d\n" +
            "d\n" +
            "d\n" +
            "sss\n" +
            "Figure 1: This is a caption.\n" +
            "d\n" +
            "and a paragraph we want to keep or revert back into the fulltext.\n"

        val tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(text)
        val figure = Figure()

        val block1 = Block()
        block1.tokens = tokens.subList(0, 20)
        block1.boundingBox = BoundingBox.fromPointAndDimensions(1, 10.0, 10.0, 10.0, 10.0)
        val block2 = Block()
        block2.tokens = tokens.subList(20, 25)
        block2.boundingBox = BoundingBox.fromPointAndDimensions(1, 10.0, 20.0, 10.0, 10.0)
        val block3 = Block()
        block3.tokens = tokens.subList(25, 28)
        block3.boundingBox = BoundingBox.fromPointAndDimensions(1, 10.0, 30.0, 10.0, 10.0)
        val block4 = Block()
        block4.tokens = tokens.subList(28, 41)
        block4.boundingBox = BoundingBox.fromPointAndDimensions(1, 10.0, 40.0, 10.0, 10.0)
        val block5 = Block()
        block5.tokens = tokens.subList(41, 71)
        block5.boundingBox = BoundingBox.fromPointAndDimensions(1, 10.0, 50.0, 10.0, 10.0)

        val doc = Document()
        doc.blocks = Arrays.asList(block1, block2, block3, block4, block5)

        figure.blockPtrs = TreeSet(Arrays.asList(0, 1, 2, 3, 4))

        val captionString = "This is a caption."
        val captionLayoutTokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(captionString)
        figure.setCaption(StringBuilder(captionString))
        figure.layoutTokens = tokens
        figure.captionLayoutTokens = captionLayoutTokens

        val output = doc.getFigureLayoutTokens(figure)

        assertThat(
            LayoutTokensUtil.toText(output.left),
            `is`("Figure 1: This is a caption.\nd\nand a paragraph we want to keep or revert back into the fulltext.\n"),
        )
    }

    /** A caption in two blocks, the second one 20 points on the right of the first. */
    private fun captionOverTwoColumns(
        secondBlockY: Double = 500.0,
        secondBlockFontSize: Double = 8.0,
        configure: (Document) -> Unit = {},
    ): String {
        fun block(text: String, x: Double, y: Double, size: Double) = Block().apply {
            tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(text)
            tokens.forEach { it.fontSize = size }
            page = Page(1)
            boundingBox = BoundingBox.fromPointAndDimensions(1, x, y, 250.0, 40.0)
        }

        val start = block("Figure 1: The start of the caption and", 40.0, 500.0, 8.0)
        val rest = block(" the rest of it.", 310.0, secondBlockY, secondBlockFontSize)
        val doc = Document()
        doc.blocks = mutableListOf(start, rest)
        doc.images = mutableListOf()
        configure(doc)

        val figure = Figure()
        figure.blockPtrs = TreeSet(listOf(0, 1))
        figure.layoutTokens = start.tokens + rest.tokens
        return LayoutTokensUtil.toText(doc.getFigureLayoutTokens(figure).left)
    }

    private fun graphic(left: Double, right: Double) = GraphicObject(BoundingBox.fromTwoPoints(1, left, 30.0, right, 730.0), GraphicObjectType.VECTOR)

    private val startOfCaption = "Figure 1: The start of the caption and"
    private val wholeCaption = "$startOfCaption the rest of it."

    @Test
    fun testGetFigureLayoutTokens_captionOverTwoColumns_shouldKeepBothColumns() {
        assertThat(captionOverTwoColumns(), `is`(wholeCaption))
    }

    @Test
    fun testGetFigureLayoutTokens_nextColumnAtAnotherHeight_shouldNotBeInCaption() {
        assertThat(captionOverTwoColumns(secondBlockY = 480.0), `is`(startOfCaption))
    }

    @Test
    fun testGetFigureLayoutTokens_nextColumnInAnotherFontSize_shouldNotBeInCaption() {
        assertThat(captionOverTwoColumns(secondBlockFontSize = 10.0), `is`(startOfCaption))
    }

    @Test
    fun testGetFigureLayoutTokens_graphicBetweenColumns_shouldNotBeInCaption() {
        assertThat(captionOverTwoColumns { it.images.add(graphic(300.0, 301.0)) }, `is`(startOfCaption))
    }

    @Test
    fun testGetFigureLayoutTokens_frameAroundBothColumns_shouldKeepBothColumns() {
        assertThat(captionOverTwoColumns { it.images.add(graphic(30.0, 570.0)) }, `is`(wholeCaption))
    }

    companion object {
        @JvmStatic
        @BeforeClass
        @Throws(Exception::class)
        fun setInitialContext() {
            GrobidProperties.getInstance()
        }

        private val validXmlBytes: ByteArray
            get() = "<xml>test</xml>".toByteArray()

        @get:Throws(IOException::class)
        private val xmlBytesWithInvalidUtf8Sequence: ByteArray
            get() {
                val out = ByteArrayOutputStream()
                out.write("<xml>".toByteArray())
                out.write(0xe0)
                out.write(0xd8)
                out.write(0x35)
                out.write("</xml>".toByteArray())
                return out.toByteArray()
            }
    }
}
