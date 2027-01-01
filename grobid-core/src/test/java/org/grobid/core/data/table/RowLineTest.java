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
package org.grobid.core.data.table;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.Test;

import org.grobid.core.layout.LayoutToken;

/**
 * Line-based reconstruction of the rows and cells of a table from the coordinates of its
 * tokens, as chained by {@code Table.processTableContent}: tokens are grouped into line parts
 * (one per PDF text line of a cell), line parts into lines by vertical overlap, the line parts
 * of a line into cells by horizontal overlap, then empty and multi-column cells are identified
 * from the column borders.
 *
 * <p>The synthetic tables use three columns starting at x = 10, 100 and 200, cells 20 wide
 * and 10 high, and rows 20 apart starting at y = 100.
 */
public class RowLineTest {

    private static final double COLUMN_1 = 10;
    private static final double COLUMN_2 = 100;
    private static final double COLUMN_3 = 200;

    private static final double ROW_1 = 100;
    private static final double ROW_2 = 120;
    private static final double ROW_3 = 140;

    private static final double CELL_WIDTH = 20;
    private static final double CELL_HEIGHT = 10;

    // ---------- LinePart ----------

    @Test
    public void linePart_new_shouldBeEmptyWithoutBorders() {
        LinePart linePart = new LinePart();

        assertThat(linePart.isEmpty(), is(true));
        assertThat(linePart.getText(), is(""));
        assertThat(linePart.getTop(), is(LinePart.GROBID_TOKEN_DEFAULT_DOUBLE));
        assertThat(linePart.getBottom(), is(LinePart.GROBID_TOKEN_DEFAULT_DOUBLE));
        assertThat(linePart.getLeft(), is(LinePart.GROBID_TOKEN_DEFAULT_DOUBLE));
        assertThat(linePart.getRight(), is(LinePart.GROBID_TOKEN_DEFAULT_DOUBLE));
    }

    @Test
    public void linePart_add_shouldConcatenateTextAndExtendBorders() {
        LinePart linePart = new LinePart();

        linePart.add(token("World", 45, 102, 30, 12));
        linePart.add(space());
        linePart.add(token("Hello", 10, 100, 30, 10));

        assertThat(linePart.isEmpty(), is(false));
        assertThat(linePart.getText(), is("World Hello"));
        assertThat(linePart.getTop(), is(100.0));
        assertThat(linePart.getBottom(), is(114.0));
        assertThat(linePart.getLeft(), is(10.0));
        assertThat(linePart.getRight(), is(75.0));
    }

    @Test
    public void linePart_add_tokenWithoutCoordinates_shouldNotChangeBorders() {
        LinePart linePart = new LinePart();

        linePart.add(space());

        assertThat(linePart.isEmpty(), is(false));
        assertThat(linePart.getText(), is(" "));
        assertThat(linePart.getTop(), is(LinePart.GROBID_TOKEN_DEFAULT_DOUBLE));
        assertThat(linePart.getBottom(), is(LinePart.GROBID_TOKEN_DEFAULT_DOUBLE));
        assertThat(linePart.getLeft(), is(LinePart.GROBID_TOKEN_DEFAULT_DOUBLE));
        assertThat(linePart.getRight(), is(LinePart.GROBID_TOKEN_DEFAULT_DOUBLE));
    }

    // ---------- Line.extractLineParts ----------

    @Test
    public void extractLineParts_noToken_shouldReturnNoPart() {
        assertThat(Line.extractLineParts(new ArrayList<>()), is(empty()));
    }

    @Test
    public void extractLineParts_shouldSplitOnLineBreakTokens() {
        List<LayoutToken> tokens = Arrays.asList(
                token("Mean", 10, 100, 25, 10),
                space(),
                token("value", 40, 100, 30, 10),
                lineBreak(),
                token("12.5", 100, 100, 20, 10));

        List<LinePart> lineParts = Line.extractLineParts(tokens);

        assertThat(texts(lineParts), contains("Mean value", "12.5"));
        assertThat(lineParts.get(0).getLeft(), is(10.0));
        assertThat(lineParts.get(0).getRight(), is(70.0));
        assertThat(lineParts.get(0).getTop(), is(100.0));
        assertThat(lineParts.get(0).getBottom(), is(110.0));
        assertThat(lineParts.get(1).getLeft(), is(100.0));
        assertThat(lineParts.get(1).getRight(), is(120.0));
    }

    @Test
    public void extractLineParts_finalLineBreak_shouldOpenAnEmptyPart() {
        List<LinePart> lineParts = Line.extractLineParts(tableTokens(row(ROW_1, "A1", "B1")));

        assertThat(texts(lineParts), contains("A1", "B1", ""));
        assertThat(lineParts.get(2).isEmpty(), is(true));
    }

    @Test
    public void extractLineParts_consecutiveLineBreaks_shouldGiveEmptyParts() {
        List<LayoutToken> tokens = Arrays.asList(
                lineBreak(),
                token("A1", 10, 100, 20, 10),
                lineBreak(),
                lineBreak(),
                token("B1", 100, 100, 20, 10));

        assertThat(texts(Line.extractLineParts(tokens)), contains("", "A1", "", "B1"));
    }

    // ---------- Line ----------

    @Test
    public void line_add_shouldExtendBordersWithEachPart() {
        Line line = new Line();
        assertThat(line.isEmpty(), is(true));

        line.add(part("B1", COLUMN_2, ROW_1 + 2));
        line.add(part("A1", COLUMN_1, ROW_1));

        assertThat(line.isEmpty(), is(false));
        assertThat(texts(line.getContent()), contains("B1", "A1"));
        assertThat(line.getText(), is("B1A1"));
        assertThat(line.getTop(), is(100.0));
        assertThat(line.getBottom(), is(112.0));
        assertThat(line.getLeft(), is(10.0));
        assertThat(line.getRight(), is(120.0));
    }

    @Test
    public void line_linePartInBorders_shouldTellVerticalOverlap() {
        Line line = new Line();
        assertThat(line.linePartInBorders(part("A1", COLUMN_1, ROW_1)), is(true));

        line.add(part("A1", COLUMN_1, ROW_1));

        assertThat(line.linePartInBorders(part("B1", COLUMN_2, ROW_1)), is(true));
        assertThat(line.linePartInBorders(part("B1", COLUMN_2, ROW_1 + 5)), is(true));
        assertThat(line.linePartInBorders(part("B1", COLUMN_2, ROW_1 - 5)), is(true));
        assertThat(line.linePartInBorders(part("B2", COLUMN_2, ROW_2)), is(false));
        assertThat(line.linePartInBorders(part("B0", COLUMN_2, ROW_1 - 20)), is(false));
    }

    @Test
    public void cell_linePartInBorders_shouldTellHorizontalOverlap() {
        Cell cell = new Cell();
        cell.add(part("A1", COLUMN_1, ROW_1));

        assertThat(cell.linePartInBorders(part("A2", COLUMN_1, ROW_2)), is(true));
        assertThat(cell.linePartInBorders(part("A2", COLUMN_1 + 15, ROW_2)), is(true));
        assertThat(cell.linePartInBorders(part("B1", COLUMN_2, ROW_1)), is(false));
        assertThat(cell.linePartInBorders(part("Z1", COLUMN_1 - 30, ROW_1)), is(false));
    }

    // ---------- Line.extractLines ----------

    @Test
    public void extractLines_noPart_shouldReturnNoLine() {
        assertThat(Line.extractLines(new ArrayList<>()), is(empty()));
    }

    @Test
    public void extractLines_onlyEmptyParts_shouldReturnNoLine() {
        List<LinePart> lineParts = Line.extractLineParts(Arrays.asList(lineBreak(), lineBreak()));

        assertThat(Line.extractLines(lineParts), is(empty()));
    }

    @Test
    public void extractLines_twoRowsOfTwoCells_shouldGroupPartsByVerticalPosition() {
        List<LinePart> lineParts = Line
                .extractLineParts(tableTokens(row(ROW_1, "A1", "B1"), row(ROW_2, "A2", "B2")));

        List<Line> lines = Line.extractLines(lineParts);

        assertThat(lines, hasSize(2));
        assertThat(texts(lines.get(0).getContent()), containsInAnyOrder("A1", "B1"));
        assertThat(texts(lines.get(1).getContent()), containsInAnyOrder("A2", "B2"));

        assertThat(lines.get(0).getTop(), is(100.0));
        assertThat(lines.get(0).getBottom(), is(110.0));
        assertThat(lines.get(0).getLeft(), is(10.0));
        assertThat(lines.get(0).getRight(), is(120.0));
        assertThat(lines.get(1).getTop(), is(120.0));
        assertThat(lines.get(1).getBottom(), is(130.0));
    }

    @Test
    public void extractLines_rowsGivenBottomUp_shouldBeSortedFromTopToBottom() {
        List<LinePart> lineParts = Line.extractLineParts(
                tableTokens(row(ROW_3, "A3", "B3"), row(ROW_1, "A1", "B1"), row(ROW_2, "A2", "B2")));

        List<Line> lines = Line.extractLines(lineParts);

        assertThat(lines, hasSize(3));
        assertThat(texts(lines.get(0).getContent()), containsInAnyOrder("A1", "B1"));
        assertThat(texts(lines.get(1).getContent()), containsInAnyOrder("A2", "B2"));
        assertThat(texts(lines.get(2).getContent()), containsInAnyOrder("A3", "B3"));
    }

    @Test
    public void extractLines_slightlyShiftedBaselines_shouldStayOnTheSameLine() {
        List<LinePart> lineParts = new ArrayList<>(Arrays.asList(
                part("A1", COLUMN_1, ROW_1),
                part("B1", COLUMN_2, ROW_1 + 3),
                part("C1", COLUMN_3, ROW_1 - 3),
                part("A2", COLUMN_1, ROW_2 + 5)));

        List<Line> lines = Line.extractLines(lineParts);

        assertThat(lines, hasSize(2));
        assertThat(texts(lines.get(0).getContent()), containsInAnyOrder("A1", "B1", "C1"));
        assertThat(texts(lines.get(1).getContent()), contains("A2"));
    }

    @Test
    public void extractLines_partsChainedByVerticalOverlap_shouldFormOneLine() {
        // "tall" overlaps both other parts, which do not overlap each other
        LinePart tall = new LinePart();
        tall.add(token("tall", COLUMN_2, ROW_1 + 5, CELL_WIDTH, 20));
        List<LinePart> lineParts = new ArrayList<>(Arrays.asList(
                part("upper", COLUMN_1, ROW_1),
                tall,
                part("lower", COLUMN_3, ROW_2)));

        List<Line> lines = Line.extractLines(lineParts);

        assertThat(lines, hasSize(1));
        assertThat(texts(lines.get(0).getContent()), containsInAnyOrder("upper", "tall", "lower"));
        assertThat(lines.get(0).getTop(), is(100.0));
        assertThat(lines.get(0).getBottom(), is(130.0));
    }

    // ---------- Row.extractRows ----------

    @Test
    public void extractRows_noLine_shouldReturnNoRow() {
        assertThat(Row.extractRows(new ArrayList<>()), is(empty()));
    }

    @Test
    public void extractRows_lineWithoutText_shouldBeSkipped() {
        assertThat(Row.extractRows(Arrays.asList(new Line())), is(empty()));
    }

    @Test
    public void extractRows_twoRowsOfTwoCells_shouldGiveCellsFromLeftToRight() {
        List<Row> rows = extractRows(tableTokens(row(ROW_1, "A1", "B1"), row(ROW_2, "A2", "B2")));

        assertThat(rows, hasSize(2));
        assertThat(texts(rows.get(0).getContent()), contains("A1", "B1"));
        assertThat(texts(rows.get(1).getContent()), contains("A2", "B2"));
    }

    @Test
    public void extractRows_cellsGivenFromRightToLeft_shouldBeSortedFromLeftToRight() {
        Line line = new Line();
        line.add(part("C1", COLUMN_3, ROW_1));
        line.add(part("A1", COLUMN_1, ROW_1));
        line.add(part("B1", COLUMN_2, ROW_1));

        List<Row> rows = Row.extractRows(Arrays.asList(line));

        assertThat(rows, hasSize(1));
        assertThat(texts(rows.get(0).getContent()), contains("A1", "B1", "C1"));
    }

    @Test
    public void extractRows_shouldSetTheBordersOfCells() {
        List<Row> rows = extractRows(tableTokens(row(ROW_1, "A1", "B1")));

        Row row = rows.get(0);
        assertThat(row.isEmpty(), is(false));

        Cell firstCell = row.getContent().get(0);
        assertThat(firstCell.getTop(), is(100.0));
        assertThat(firstCell.getBottom(), is(110.0));
        assertThat(firstCell.getLeft(), is(10.0));
        assertThat(firstCell.getRight(), is(30.0));

        Cell secondCell = row.getContent().get(1);
        assertThat(secondCell.getTop(), is(100.0));
        assertThat(secondCell.getBottom(), is(110.0));
        assertThat(secondCell.getLeft(), is(100.0));
        assertThat(secondCell.getRight(), is(120.0));
    }

    @Test
    public void extractRows_cellOnTwoTextLines_shouldGiveOneCellWithBothLines() {
        // first column: "Long " and "text" one under the other, second column: one tall token
        List<LayoutToken> tokens = Arrays.asList(
                token("Long", COLUMN_1, ROW_1, 30, CELL_HEIGHT),
                space(),
                lineBreak(),
                token("text", COLUMN_1, ROW_1 + 12, 25, CELL_HEIGHT),
                lineBreak(),
                token("B1", COLUMN_2, ROW_1, CELL_WIDTH, 22),
                lineBreak());

        List<Row> rows = extractRows(tokens);

        assertThat(rows, hasSize(1));
        assertThat(texts(rows.get(0).getContent()), contains("Long text", "B1"));
        Cell firstCell = rows.get(0).getContent().get(0);
        assertThat(firstCell.getTop(), is(100.0));
        assertThat(firstCell.getBottom(), is(122.0));
        assertThat(firstCell.getLeft(), is(10.0));
        assertThat(firstCell.getRight(), is(40.0));
    }

    @Test
    public void extractRows_rowWithMissingCell_shouldNotIncludeAnEmptyCell() {
        List<Row> rows = extractRows(tableTokens(row(ROW_1, "A1", "B1", "C1"), row(ROW_2, "A2", null, "C2")));

        assertThat(texts(rows.get(0).getContent()), contains("A1", "B1", "C1"));
        assertThat(texts(rows.get(1).getContent()), contains("A2", "C2"));
    }

    // ---------- Row.columnCount ----------

    @Test
    public void columnCount_noRow_shouldBeZero() {
        assertThat(Row.columnCount(new ArrayList<>()), is(0));
    }

    @Test
    public void columnCount_shouldBeTheLargestNumberOfCellsInARow() {
        List<Row> rows = extractRows(
                tableTokens(row(ROW_1, "A1", "B1"), row(ROW_2, "A2", "B2", "C2"), row(ROW_3, "A3")));

        assertThat(Row.columnCount(rows), is(3));
    }

    // ---------- Row.insertEmptyCells ----------

    @Test
    public void insertEmptyCells_regularTable_shouldOnlySetCellPositions() {
        List<Row> rows = extractRows(tableTokens(row(ROW_1, "A1", "B1"), row(ROW_2, "A2", "B2")));

        Row.insertEmptyCells(rows, Row.columnCount(rows));

        assertThat(texts(rows.get(0).getContent()), contains("A1", "B1"));
        assertThat(texts(rows.get(1).getContent()), contains("A2", "B2"));
        for (int i = 0; i < rows.size(); i++) {
            List<Cell> cells = rows.get(i).getContent();
            for (int j = 0; j < cells.size(); j++) {
                assertThat(cells.get(j).getPositionRow(), is(i));
                assertThat(cells.get(j).getPositionColumn(), is(j));
                assertThat(cells.get(j).getColspan(), is(1));
                assertThat(cells.get(j).isMerged(), is(false));
            }
        }
    }

    @Test
    public void insertEmptyCells_missingCellInTheMiddle_shouldInsertAnEmptyCell() {
        List<Row> rows = extractRows(
                tableTokens(
                        row(ROW_1, "A1", "B1", "C1"),
                        row(ROW_2, "A2", null, "C2"),
                        row(ROW_3, "A3", "B3", "C3")));

        Row.insertEmptyCells(rows, Row.columnCount(rows));

        assertThat(texts(rows.get(0).getContent()), contains("A1", "B1", "C1"));
        assertThat(texts(rows.get(1).getContent()), contains("A2", "", "C2"));
        assertThat(texts(rows.get(2).getContent()), contains("A3", "B3", "C3"));

        Cell inserted = rows.get(1).getContent().get(1);
        assertThat(inserted.isEmpty(), is(true));
        assertThat(inserted.isMerged(), is(false));
        assertThat(inserted.getColspan(), is(1));
        assertThat(inserted.getPositionRow(), is(1));
        assertThat(inserted.getPositionColumn(), is(1));
        assertThat(rows.get(1).getContent().get(2).getPositionColumn(), is(2));
    }

    @Test
    public void insertEmptyCells_missingFirstCell_shouldInsertAnEmptyCell() {
        List<Row> rows = extractRows(
                tableTokens(
                        row(ROW_1, "A1", "B1", "C1"),
                        row(ROW_2, null, "B2", "C2"),
                        row(ROW_3, "A3", "B3", "C3")));

        Row.insertEmptyCells(rows, Row.columnCount(rows));

        assertThat(texts(rows.get(1).getContent()), contains("", "B2", "C2"));
        Cell inserted = rows.get(1).getContent().get(0);
        assertThat(inserted.isEmpty(), is(true));
        assertThat(inserted.isMerged(), is(false));
        assertThat(inserted.getPositionRow(), is(1));
        assertThat(inserted.getPositionColumn(), is(0));
    }

    @Test
    public void insertEmptyCells_missingLastCell_shouldAppendAnEmptyCell() {
        List<Row> rows = extractRows(
                tableTokens(
                        row(ROW_1, "A1", "B1", "C1"),
                        row(ROW_2, "A2", "B2"),
                        row(ROW_3, "A3", "B3", "C3")));

        Row.insertEmptyCells(rows, Row.columnCount(rows));

        assertThat(texts(rows.get(1).getContent()), contains("A2", "B2", ""));
        Cell inserted = rows.get(1).getContent().get(2);
        assertThat(inserted.isEmpty(), is(true));
        assertThat(inserted.isMerged(), is(false));
        assertThat(inserted.getPositionRow(), is(1));
        assertThat(inserted.getPositionColumn(), is(2));
    }

    @Test
    public void insertEmptyCells_severalMissingCells_shouldCompleteEveryRow() {
        List<Row> rows = extractRows(
                tableTokens(
                        row(ROW_1, "A1", "B1", "C1"),
                        row(ROW_2, null, "B2"),
                        row(ROW_3, "A3", null, "C3")));

        Row.insertEmptyCells(rows, Row.columnCount(rows));

        assertThat(texts(rows.get(0).getContent()), contains("A1", "B1", "C1"));
        assertThat(texts(rows.get(1).getContent()), contains("", "B2", ""));
        assertThat(texts(rows.get(2).getContent()), contains("A3", "", "C3"));
    }

    @Test
    public void insertEmptyCells_headerCellOverAllColumns_shouldMarkTheColumnSpan() {
        List<LayoutToken> tokens = new ArrayList<>();
        tokens.add(token("Results", COLUMN_1, ROW_1, 210, CELL_HEIGHT));
        tokens.add(lineBreak());
        tokens.addAll(tableTokens(row(ROW_2, "A2", "B2", "C2"), row(ROW_3, "A3", "B3", "C3")));
        List<Row> rows = extractRows(tokens);
        assertThat(texts(rows.get(0).getContent()), contains("Results"));

        Row.insertEmptyCells(rows, Row.columnCount(rows));

        List<Cell> headerCells = rows.get(0).getContent();
        assertThat(texts(headerCells), contains("Results", "", ""));
        assertThat(headerCells.get(0).getColspan(), is(3));
        assertThat(headerCells.get(0).isMerged(), is(false));
        assertThat(headerCells.get(0).getPositionColumn(), is(0));
        assertThat(headerCells.get(1).isMerged(), is(true));
        assertThat(headerCells.get(1).getPositionColumn(), is(1));
        assertThat(headerCells.get(2).isMerged(), is(true));
        assertThat(headerCells.get(2).getPositionColumn(), is(2));

        assertThat(texts(rows.get(1).getContent()), contains("A2", "B2", "C2"));
        assertThat(texts(rows.get(2).getContent()), contains("A3", "B3", "C3"));
        assertThat(rows.get(1).getContent().get(0).getColspan(), is(1));
    }

    // ---------- Row.mergeMulticolumnCells ----------

    @Test
    public void mergeMulticolumnCells_shouldRemoveMergedCellsOnly() {
        Cell content = new Cell();
        content.add(part("A1", COLUMN_1, ROW_1));
        Cell merged = new Cell();
        merged.setMerged(true);
        Cell emptyCell = new Cell();
        Row row = new Row();
        row.getContent().addAll(Arrays.asList(content, merged, emptyCell));

        Row.mergeMulticolumnCells(Arrays.asList(row));

        assertThat(row.getContent(), contains(content, emptyCell));
    }

    // ---------- the whole chain, as in Table.processTableContent ----------

    @Test
    public void table_twoByTwo_shouldGiveTwoRowsOfTwoCells() {
        List<Row> rows = buildTable(tableTokens(row(ROW_1, "A1", "B1"), row(ROW_2, "A2", "B2")));

        assertThat(describe(rows), contains("A1|B1", "A2|B2"));
    }

    @Test
    public void table_cellsWithSeveralWords_shouldKeepTheWordsTogether() {
        List<LayoutToken> tokens = Arrays.asList(
                token("Mean", COLUMN_1, ROW_1, 25, CELL_HEIGHT),
                space(),
                token("value", COLUMN_1 + 30, ROW_1, 30, CELL_HEIGHT),
                lineBreak(),
                token("Std", COLUMN_2, ROW_1, 15, CELL_HEIGHT),
                space(),
                token("dev", COLUMN_2 + 20, ROW_1, 15, CELL_HEIGHT),
                lineBreak(),
                token("12.5", COLUMN_1, ROW_2, 20, CELL_HEIGHT),
                lineBreak(),
                token("0.3", COLUMN_2, ROW_2, 15, CELL_HEIGHT),
                lineBreak());

        List<Row> rows = buildTable(tokens);

        assertThat(describe(rows), contains("Mean value|Std dev", "12.5|0.3"));
    }

    @Test
    public void table_threeColumnsWithAnEmptyCell_shouldKeepTheColumnsAligned() {
        List<Row> rows = buildTable(
                tableTokens(
                        row(ROW_1, "A1", "B1", "C1"),
                        row(ROW_2, "A2", null, "C2"),
                        row(ROW_3, "A3", "B3", "C3")));

        assertThat(describe(rows), contains("A1|B1|C1", "A2||C2", "A3|B3|C3"));
    }

    @Test
    public void table_headerCellOverAllColumns_shouldGiveOneCellSpanningThreeColumns() {
        List<LayoutToken> tokens = new ArrayList<>();
        tokens.add(token("Results", COLUMN_1, ROW_1, 210, CELL_HEIGHT));
        tokens.add(lineBreak());
        tokens.addAll(tableTokens(row(ROW_2, "A2", "B2", "C2"), row(ROW_3, "A3", "B3", "C3")));

        List<Row> rows = buildTable(tokens);

        assertThat(describe(rows), contains("Results[3]", "A2|B2|C2", "A3|B3|C3"));
    }

    @Test
    public void table_headerCellOverTheFirstTwoColumns_shouldGiveOneCellSpanningTwoColumns() {
        List<LayoutToken> tokens = new ArrayList<>();
        tokens.add(token("Group", COLUMN_1, ROW_1, 110, CELL_HEIGHT));
        tokens.add(lineBreak());
        tokens.add(token("C1", COLUMN_3, ROW_1, CELL_WIDTH, CELL_HEIGHT));
        tokens.add(lineBreak());
        tokens.addAll(tableTokens(row(ROW_2, "A2", "B2", "C2"), row(ROW_3, "A3", "B3", "C3")));

        List<Row> rows = buildTable(tokens);

        assertThat(describe(rows), contains("Group[2]|C1", "A2|B2|C2", "A3|B3|C3"));
    }

    @Test
    public void table_headerCellOverTheLastTwoColumns_shouldGiveOneCellSpanningTwoColumns() {
        List<LayoutToken> tokens = new ArrayList<>();
        tokens.add(token("A1", COLUMN_1, ROW_1, CELL_WIDTH, CELL_HEIGHT));
        tokens.add(lineBreak());
        tokens.add(token("Group", COLUMN_2, ROW_1, 120, CELL_HEIGHT));
        tokens.add(lineBreak());
        tokens.addAll(tableTokens(row(ROW_2, "A2", "B2", "C2"), row(ROW_3, "A3", "B3", "C3")));

        List<Row> rows = buildTable(tokens);

        assertThat(describe(rows), contains("A1|Group[2]", "A2|B2|C2", "A3|B3|C3"));
    }

    // ---------- helpers ----------

    private static LayoutToken token(String text, double x, double y, double width, double height) {
        LayoutToken token = new LayoutToken(text);
        token.setX(x);
        token.setY(y);
        token.setWidth(width);
        token.setHeight(height);
        return token;
    }

    /** A space between two words: like a line break, it has no coordinates. */
    private static LayoutToken space() {
        return new LayoutToken(" ");
    }

    private static LayoutToken lineBreak() {
        return new LayoutToken("\n");
    }

    /** A line part made of one token of the standard cell size. */
    private static LinePart part(String text, double x, double y) {
        LinePart linePart = new LinePart();
        linePart.add(token(text, x, y, CELL_WIDTH, CELL_HEIGHT));
        return linePart;
    }

    /**
     * The tokens of one table row at the given vertical position: one token per cell text,
     * each followed by a line break, in the first, second and third columns; a null text
     * leaves the cell of that column out.
     */
    private static List<LayoutToken> row(double y, String... cellTexts) {
        double[] columns = {COLUMN_1, COLUMN_2, COLUMN_3};
        List<LayoutToken> tokens = new ArrayList<>();
        for (int i = 0; i < cellTexts.length; i++) {
            if (cellTexts[i] == null) {
                continue;
            }
            tokens.add(token(cellTexts[i], columns[i], y, CELL_WIDTH, CELL_HEIGHT));
            tokens.add(lineBreak());
        }
        return tokens;
    }

    @SafeVarargs
    private static List<LayoutToken> tableTokens(List<LayoutToken>... rows) {
        List<LayoutToken> tokens = new ArrayList<>();
        for (List<LayoutToken> row : rows) {
            tokens.addAll(row);
        }
        return tokens;
    }

    private static List<Row> extractRows(List<LayoutToken> tokens) {
        return Row.extractRows(Line.extractLines(Line.extractLineParts(tokens)));
    }

    /** The same sequence of calls as in Table.processTableContent. */
    private static List<Row> buildTable(List<LayoutToken> tokens) {
        List<LinePart> lineParts = Line.extractLineParts(tokens);
        List<Line> lines = Line.extractLines(lineParts);
        List<Row> rows = Row.extractRows(lines);
        int columnCount = Row.columnCount(rows);
        Row.insertEmptyCells(rows, columnCount);
        Row.mergeMulticolumnCells(rows);
        return rows;
    }

    /** One string per row: the trimmed cell texts joined by "|", with "[n]" after a cell spanning n columns. */
    private static List<String> describe(List<Row> rows) {
        List<String> description = new ArrayList<>();
        for (Row row : rows) {
            description.add(
                    row.getContent()
                            .stream()
                            .map(
                                    cell -> cell.getText().trim()
                                            + (cell.getColspan() > 1 ? "[" + cell.getColspan() + "]" : ""))
                            .collect(Collectors.joining("|")));
        }
        return description;
    }

    private static List<String> texts(List<? extends LinePart> lineParts) {
        return lineParts.stream().map(LinePart::getText).collect(Collectors.toList());
    }
}
