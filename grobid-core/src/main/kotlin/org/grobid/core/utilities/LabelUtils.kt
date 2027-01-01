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
package org.grobid.core.utilities

import org.apache.commons.lang3.StringUtils
import org.grobid.core.engines.label.TaggingLabels

object LabelUtils {
    /**
     * Post-process text labeled by the fulltext model on chunks that are known to be text (no table, or figure)
     * It converts table and figure labels to paragraph labels.
     */
    @JvmStatic
    fun postProcessFullTextLabeledText(fulltextLabeledText: String): String {
        val result = StringBuilder()

        val lines = fulltextLabeledText
            .split("\n".toRegex())
            .dropLastWhile { it.isEmpty() }
            .toTypedArray()
        var previousLabel: String? = null

        for (i in lines.indices) {
            val line = lines[i]
            if (StringUtils.isBlank(line)) continue

            val pieces = line.split("\t".toRegex()).dropLastWhile { it.isEmpty() }.toTypedArray()
            val label = pieces[pieces.size - 1]
            if (label == "I-" + TaggingLabels.FIGURE.label || label == "I-" + TaggingLabels.TABLE.label) {
                if (previousLabel == null || !previousLabel.endsWith(TaggingLabels.PARAGRAPH.label)) {
                    pieces[pieces.size - 1] = "I-" + TaggingLabels.PARAGRAPH.label
                } else {
                    pieces[pieces.size - 1] = TaggingLabels.PARAGRAPH.label
                }
            } else if (label == TaggingLabels.FIGURE.label || label == TaggingLabels.TABLE.label) {
                pieces[pieces.size - 1] = TaggingLabels.PARAGRAPH.label
            }
            result.append(pieces.joinToString("\t"))
            previousLabel = label
            result.append("\n")
        }

        return result.toString()
    }

    /**
     * This method correct the fulltext sequence when the model has predicted several unlikely
     * start sequences of table or figures.
     * For example: I-<figure> followed by another I-<figure> (or table) </figure></figure>
     **/
    @JvmStatic
    fun postProcessFulltextFixInvalidTableOrFigure(fulltextLabeledText: String): String {
        val result = StringBuilder()

        val lines = fulltextLabeledText
            .split("\n".toRegex())
            .dropLastWhile { it.isEmpty() }
            .toTypedArray()

        var previousLabel: String? = null
        for (i in lines.indices) {
            val line = lines[i]
            if (StringUtils.isBlank(line)) continue

            val pieces = line
                .split("\t".toRegex())
                .dropLastWhile { it.isEmpty() }
                .toTypedArray()

            val label = pieces[pieces.size - 1]
            if (label == "I-" + TaggingLabels.FIGURE.label) {
                if (StringUtils.equals(previousLabel, "I-" + TaggingLabels.FIGURE.label)) {
                    pieces[pieces.size - 1] = TaggingLabels.FIGURE.label
                }
            } else if (label == "I-" + TaggingLabels.TABLE.label) {
                if (StringUtils.equals(previousLabel, "I-" + TaggingLabels.TABLE.label)) {
                    pieces[pieces.size - 1] = TaggingLabels.TABLE.label
                }
            }

            result.append(pieces.joinToString("\t"))
            previousLabel = label
            result.append("\n")
        }

        return result.toString()
    }

    // positions of the block status (BLOCKSTART, BLOCKIN, BLOCKEND) and of the line status (LINESTART, LINEIN,
    // LINEEND) in a line labeled by the fulltext model
    private const val FULLTEXT_BLOCK_STATUS_INDEX = 10
    private const val FULLTEXT_LINE_STATUS_INDEX = 11

    private val FULLTEXT_MARKER_LABELS = setOf(
        TaggingLabels.CITATION_MARKER_LABEL,
        TaggingLabels.FIGURE_MARKER_LABEL,
        TaggingLabels.TABLE_MARKER_LABEL,
        TaggingLabels.EQUATION_MARKER_LABEL,
    )

    /**
     * This method joins the pieces of a figure (or table) that the fulltext model has interrupted at a callout
     * (reference marker), in the same way as a paragraph continues after a callout.
     *
     * A figure does not start in the middle of a line right after the text of a figure. So when a new figure
     * sequence starts on the line where the previous figure sequence ends, with nothing in between or only
     * callouts, it is a continuation: the new sequence, and the callouts in between, are attached to the
     * previous figure. For example the caption "Reprinted with permission from [84]. Copyright 2015", where the
     * model starts a new figure at "[" and at ".", remains one figure.
     *
     * The continuation ends with the block of text (a caption is a block). The model often marks the new figure
     * at the full stop closing the caption, after a callout, and the figure that follows comes without a start
     * of its own: when the attached sequence goes on into a new block, the new figure starts at this block.
     *
     * A figure sequence that starts at the beginning of a line is left as it is: it can be a new figure.
     **/
    @JvmStatic
    fun postProcessFulltextJoinInterruptedTableOrFigure(fulltextLabeledText: String): String {
        val rows = fulltextLabeledText
            .split("\n".toRegex())
            .filter { StringUtils.isNotBlank(it) }
            .map { line -> line.split("\t".toRegex()).dropLastWhile { it.isEmpty() }.toTypedArray() }

        for (i in 1 until rows.size) {
            val label = rows[i].last()
            val plainLabel = plainLabel(label)
            if (plainLabel != TaggingLabels.FIGURE_LABEL && plainLabel != TaggingLabels.TABLE_LABEL) {
                continue
            }

            val startsSequence = label.startsWith("I-") || plainLabel(rows[i - 1].last()) != plainLabel
            if (!startsSequence) {
                continue
            }

            // go back over the callouts, if any, to the token before them
            var previous = i - 1
            while (previous >= 0 && FULLTEXT_MARKER_LABELS.contains(plainLabel(rows[previous].last()))) {
                previous--
            }

            if (previous < 0 || plainLabel(rows[previous].last()) != plainLabel) {
                continue
            }

            // everything after the previous figure (or table) token must be on its line
            if ((previous + 1..i).any { startsLine(rows, it) }) {
                continue
            }

            for (j in previous + 1..i) {
                rows[j][rows[j].size - 1] = plainLabel
            }

            // the start that the model gave to this sequence goes to the next block of the sequence, if any
            var next = i + 1
            while (next < rows.size && rows[next].last() == plainLabel) {
                if (startsBlock(rows, next)) {
                    rows[next][rows[next].size - 1] = "I-$plainLabel"
                    break
                }
                next++
            }
        }

        val result = StringBuilder()
        for (row in rows) {
            result.append(row.joinToString("\t")).append("\n")
        }
        return result.toString()
    }

    private fun plainLabel(label: String): String = if (label.startsWith("I-")) label.substring(2) else label

    /**
     * A token starts a line when it is marked as such or when the previous token ends a line (a line made of a
     * single token can be marked as LINEEND). Without the line status, we cannot tell: we consider it does.
     */
    private fun startsLine(rows: List<Array<String>>, index: Int): Boolean = starts(rows, index, FULLTEXT_LINE_STATUS_INDEX, "LINESTART", "LINEEND")

    /**
     * Same as for the lines: a token starts a block when it is marked as such or when the previous token ends a
     * block.
     */
    private fun startsBlock(rows: List<Array<String>>, index: Int): Boolean = starts(rows, index, FULLTEXT_BLOCK_STATUS_INDEX, "BLOCKSTART", "BLOCKEND")

    private fun starts(
        rows: List<Array<String>>,
        index: Int,
        statusIndex: Int,
        startStatus: String,
        endStatus: String,
    ): Boolean {
        val row = rows[index]
        // the last column is the label, the status must be before it
        if (row.size <= statusIndex + 1) {
            return true
        }
        if (row[statusIndex] == startStatus) {
            return true
        }
        if (index == 0) {
            return true
        }
        val previousRow = rows[index - 1]
        return previousRow.size <= statusIndex + 1 || previousRow[statusIndex] == endStatus
    }
}
