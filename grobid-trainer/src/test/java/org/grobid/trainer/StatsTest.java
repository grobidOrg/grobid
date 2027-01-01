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
package org.grobid.trainer;

import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.is;
import static org.junit.Assert.assertThat;

import java.util.TreeMap;

import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;

import org.grobid.trainer.evaluation.LabelResult;
import org.grobid.trainer.evaluation.LabelStat;
import org.grobid.trainer.evaluation.Stats;

public class StatsTest {
    Stats target;

    @Before
    public void setUp() throws Exception {
        target = new Stats();
    }

    @Test
    public void testPrecision_fullMatch() throws Exception {
        target.getLabelStat("BAO").setExpected(4);
        target.getLabelStat("BAO").setObserved(4);
        assertThat(target.getLabelStat("BAO").getPrecision(), is(1.0));
    }

    @Test
    public void testPrecision_noMatch() throws Exception {
        target.getLabelStat("MIAO").setExpected(4);
        target.getLabelStat("MIAO").setObserved(0);
        target.getLabelStat("MIAO").setFalsePositive(3);
        target.getLabelStat("MIAO").setFalseNegative(1);
        assertThat(target.getLabelStat("MIAO").getPrecision(), is(0.0));
        assertThat(target.getLabelStat("MIAO").getSupport(), is(4L));
    }

    @Test
    public void testPrecision_missingMatch() throws Exception {
        // The precision stays at 1.0 because none of the observed
        // is wrong (no false positives)
        target.getLabelStat("CIAO").setExpected(4);
        target.getLabelStat("CIAO").setObserved(1);
        target.getLabelStat("CIAO").setFalseNegative(3);
        assertThat(target.getLabelStat("CIAO").getPrecision(), is(1.0));
    }

    @Test
    public void testPrecision_2wronglyRecognised() throws Exception {
        target.getLabelStat("ZIAO").setExpected(4);
        target.getLabelStat("ZIAO").setObserved(1);
        target.getLabelStat("ZIAO").setFalsePositive(2);

        assertThat(target.getLabelStat("ZIAO").getPrecision(), is(0.3333333333333333));
    }

    @Test
    public void testRecall_fullMatch() throws Exception {
        target.getLabelStat("BAO").setExpected(4);
        target.getLabelStat("BAO").setObserved(4);
        assertThat(target.getLabelStat("BAO").getRecall(), is(1.0));
    }

    @Test
    public void testRecall_noMatch() throws Exception {
        target.getLabelStat("MIAO").setExpected(4);
        target.getLabelStat("MIAO").setObserved(0);
        target.getLabelStat("MIAO").setFalsePositive(3);
        target.getLabelStat("MIAO").setFalseNegative(1);
        assertThat(target.getLabelStat("MIAO").getRecall(), is(0.0));
    }

    @Test
    public void testRecall_oneOverFour() throws Exception {
        target.getLabelStat("CIAO").setExpected(4);
        target.getLabelStat("CIAO").setObserved(1);
        target.getLabelStat("CIAO").setFalseNegative(3);
        assertThat(target.getLabelStat("CIAO").getRecall(), is(0.25));

    }

    @Test
    public void testRecall_partialMatch() throws Exception {
        target.getLabelStat("ZIAO").setExpected(4);
        target.getLabelStat("ZIAO").setObserved(3);
        target.getLabelStat("ZIAO").setFalsePositive(1);

        assertThat(target.getLabelStat("ZIAO").getRecall(), is(0.75));
    }

    // Average measures

    @Test
    public void testMicroAvgPrecision_shouldWork() throws Exception {
        target.getLabelStat("BAO").setExpected(4);
        target.getLabelStat("BAO").setObserved(4);

        target.getLabelStat("MIAO").setExpected(4);
        target.getLabelStat("MIAO").setObserved(0);
        target.getLabelStat("MIAO").setFalsePositive(3);
        target.getLabelStat("MIAO").setFalseNegative(1);

        target.getLabelStat("CIAO").setExpected(4);
        target.getLabelStat("CIAO").setObserved(1);
        target.getLabelStat("CIAO").setFalseNegative(3);

        target.getLabelStat("ZIAO").setExpected(4);
        target.getLabelStat("ZIAO").setObserved(0);
        target.getLabelStat("ZIAO").setFalsePositive(2);

        assertThat(target.getMicroAveragePrecision(), is(((double) 4 + 0 + 1 + 0) / (4 + 0 + 3 + 1 + 0 + 2)));
    }

    @Test
    public void testMacroAvgPrecision_shouldWork() throws Exception {

        target.getLabelStat("BAO").setExpected(4);
        target.getLabelStat("BAO").setObserved(4);

        target.getLabelStat("MIAO").setExpected(4);
        target.getLabelStat("MIAO").setObserved(0);
        target.getLabelStat("MIAO").setFalsePositive(3);
        target.getLabelStat("MIAO").setFalseNegative(1);

        target.getLabelStat("CIAO").setExpected(4);
        target.getLabelStat("CIAO").setObserved(1);
        target.getLabelStat("CIAO").setFalseNegative(3);

        target.getLabelStat("ZIAO").setExpected(4);
        target.getLabelStat("ZIAO").setObserved(0);
        target.getLabelStat("ZIAO").setFalsePositive(2);

        final double precisionBao = target.getLabelStat("BAO").getPrecision();
        final double precisionMiao = target.getLabelStat("MIAO").getPrecision();
        final double precisionCiao = target.getLabelStat("CIAO").getPrecision();
        final double precisionZiao = target.getLabelStat("ZIAO").getPrecision();
        assertThat(
                target.getMacroAveragePrecision(),
                is((precisionBao + precisionMiao + precisionCiao + precisionZiao) / (4)));
    }

    @Test
    public void testMicroAvgRecall_shouldWork() throws Exception {

        target.getLabelStat("BAO").setExpected(4);
        target.getLabelStat("BAO").setObserved(4);     //TP

        target.getLabelStat("MIAO").setExpected(4);
        target.getLabelStat("MIAO").setObserved(0);
        target.getLabelStat("MIAO").setFalsePositive(3);
        target.getLabelStat("MIAO").setFalseNegative(1);

        target.getLabelStat("CIAO").setExpected(4);
        target.getLabelStat("CIAO").setObserved(1);
        target.getLabelStat("CIAO").setFalseNegative(3);

        target.getLabelStat("ZIAO").setExpected(4);
        target.getLabelStat("ZIAO").setObserved(0);
        target.getLabelStat("ZIAO").setFalsePositive(2);

        assertThat(target.getMicroAverageRecall(), is(((double) 4 + 0 + 1 + 0) / (4 + 4 + 4 + 4)));
    }

    @Test
    public void testMacroAvgRecall_shouldWork() throws Exception {

        target.getLabelStat("BAO").setExpected(4);
        target.getLabelStat("BAO").setObserved(4);

        target.getLabelStat("MIAO").setExpected(4);
        target.getLabelStat("MIAO").setObserved(0);
        target.getLabelStat("MIAO").setFalsePositive(3);
        target.getLabelStat("MIAO").setFalseNegative(1);

        target.getLabelStat("CIAO").setExpected(4);
        target.getLabelStat("CIAO").setObserved(1);
        target.getLabelStat("CIAO").setFalseNegative(3);

        target.getLabelStat("ZIAO").setExpected(4);
        target.getLabelStat("ZIAO").setObserved(0);
        target.getLabelStat("ZIAO").setFalsePositive(2);

        final double recallBao = target.getLabelStat("BAO").getRecall();
        final double recallMiao = target.getLabelStat("MIAO").getRecall();
        final double recallCiao = target.getLabelStat("CIAO").getRecall();
        final double recallZiao = target.getLabelStat("ZIAO").getRecall();
        assertThat(
                target.getMacroAverageRecall(),
                is((recallBao + recallMiao + recallCiao + recallZiao) / (4)));
    }

    @Test
    public void testMicroAvgF0_shouldWork() throws Exception {

        target.getLabelStat("BAO").setExpected(4);
        target.getLabelStat("BAO").setObserved(4);     //TP

        target.getLabelStat("MIAO").setExpected(4);
        target.getLabelStat("MIAO").setObserved(0);
        target.getLabelStat("MIAO").setFalsePositive(3);
        target.getLabelStat("MIAO").setFalseNegative(1);

        target.getLabelStat("CIAO").setExpected(4);
        target.getLabelStat("CIAO").setObserved(1);
        target.getLabelStat("CIAO").setFalseNegative(3);

        target.getLabelStat("ZIAO").setExpected(4);
        target.getLabelStat("ZIAO").setObserved(0);
        target.getLabelStat("ZIAO").setFalsePositive(2);

        assertThat(
                target.getMicroAverageF1(),
                is(
                        ((double) 2 * target.getMicroAveragePrecision()
                                * target.getMicroAverageRecall())
                                / (target.getMicroAveragePrecision() + target.getMicroAverageRecall())));
    }

    @Test
    public void testMacroAvgF0_shouldWork() throws Exception {

        target.getLabelStat("BAO").setExpected(4);
        target.getLabelStat("BAO").setObserved(4);

        target.getLabelStat("MIAO").setExpected(4);
        target.getLabelStat("MIAO").setObserved(0);
        target.getLabelStat("MIAO").setFalsePositive(3);
        target.getLabelStat("MIAO").setFalseNegative(1);

        target.getLabelStat("CIAO").setExpected(4);
        target.getLabelStat("CIAO").setObserved(1);
        target.getLabelStat("CIAO").setFalseNegative(3);

        target.getLabelStat("ZIAO").setExpected(4);
        target.getLabelStat("ZIAO").setObserved(0);
        target.getLabelStat("ZIAO").setFalsePositive(2);

        final double f1Bao = target.getLabelStat("BAO").getF1Score();
        final double f1Miao = target.getLabelStat("MIAO").getF1Score();
        final double f1Ciao = target.getLabelStat("CIAO").getF1Score();
        final double f1Ziao = target.getLabelStat("ZIAO").getF1Score();

        assertThat(
                target.getMacroAverageF1(),
                is((f1Bao + f1Miao + f1Ciao + f1Ziao) / (4)));
    }

    @Ignore("Not really useful")
    @Test
    public void testMicroMacroAveragePrecision() throws Exception {
        final LabelStat conceptual = target.getLabelStat("CONCEPTUAL");
        conceptual.setFalsePositive(1);
        conceptual.setFalseNegative(1);
        conceptual.setObserved(2);
        conceptual.setExpected(3);

        final LabelStat location = target.getLabelStat("LOCATION");
        location.setFalsePositive(0);
        location.setFalseNegative(0);
        location.setObserved(2);
        location.setExpected(2);

        final LabelStat media = target.getLabelStat("MEDIA");
        media.setFalsePositive(0);
        media.setFalseNegative(0);
        media.setObserved(7);
        media.setExpected(7);

        final LabelStat national = target.getLabelStat("NATIONAL");
        national.setFalsePositive(1);
        national.setFalseNegative(0);
        national.setObserved(0);
        national.setExpected(0);

        final LabelStat other = target.getLabelStat("O");
        other.setFalsePositive(0);
        other.setFalseNegative(1);
        other.setObserved(33);
        other.setExpected(34);

        final LabelStat organisation = target.getLabelStat("ORGANISATION");
        organisation.setFalsePositive(0);
        organisation.setFalseNegative(0);
        organisation.setObserved(2);
        organisation.setExpected(2);

        final LabelStat period = target.getLabelStat("PERIOD");
        period.setFalsePositive(0);
        period.setFalseNegative(0);
        period.setObserved(8);
        period.setExpected(8);

        final LabelStat person = target.getLabelStat("PERSON");
        person.setFalsePositive(1);
        person.setFalseNegative(0);
        person.setObserved(0);
        person.setExpected(0);

        final LabelStat personType = target.getLabelStat("PERSON_TYPE");
        personType.setFalsePositive(0);
        personType.setFalseNegative(1);
        personType.setObserved(0);
        personType.setExpected(1);

        for (String label : target.getLabels()) {
            System.out.println(label + " precision --> " + target.getLabelStat(label).getPrecision());
            System.out.println(label + " recall --> " + target.getLabelStat(label).getRecall());
        }

        System.out.println(target.getMacroAveragePrecision());
        System.out.println(target.getMicroAveragePrecision());
    }

    @Test
    public void testMicroMacroAverageMeasures_realTest() throws Exception {
        LabelStat otherLabelStats = target.getLabelStat("O");
        otherLabelStats.setExpected(33);
        otherLabelStats.setObserved(33);
        otherLabelStats.setFalseNegative(1);

        assertThat(otherLabelStats.getPrecision(), is(1.0));
        assertThat(otherLabelStats.getRecall(), is(1.0));

        LabelStat conceptualLabelStats = target.getLabelStat("CONCEPTUAL");
        conceptualLabelStats.setObserved(2);
        conceptualLabelStats.setExpected(3);
        conceptualLabelStats.setFalseNegative(1);
        conceptualLabelStats.setFalsePositive(1);

        assertThat(conceptualLabelStats.getPrecision(), is(0.6666666666666666));
        assertThat(conceptualLabelStats.getRecall(), is(0.6666666666666666));

        LabelStat periodLabelStats = target.getLabelStat("PERIOD");
        periodLabelStats.setObserved(8);
        periodLabelStats.setExpected(8);

        assertThat(periodLabelStats.getPrecision(), is(1.0));
        assertThat(periodLabelStats.getRecall(), is(1.0));

        LabelStat mediaLabelStats = target.getLabelStat("MEDIA");
        mediaLabelStats.setObserved(7);
        mediaLabelStats.setExpected(7);

        assertThat(mediaLabelStats.getPrecision(), is(1.0));
        assertThat(mediaLabelStats.getRecall(), is(1.0));

        LabelStat personTypeLabelStats = target.getLabelStat("PERSON_TYPE");
        personTypeLabelStats.setObserved(0);
        personTypeLabelStats.setExpected(1);
        personTypeLabelStats.setFalseNegative(1);

        assertThat(personTypeLabelStats.getPrecision(), is(0.0));
        assertThat(personTypeLabelStats.getRecall(), is(0.0));

        LabelStat locationTypeLabelStats = target.getLabelStat("LOCATION");
        locationTypeLabelStats.setObserved(2);
        locationTypeLabelStats.setExpected(2);

        assertThat(locationTypeLabelStats.getPrecision(), is(1.0));
        assertThat(locationTypeLabelStats.getRecall(), is(1.0));

        LabelStat organisationTypeLabelStats = target.getLabelStat("ORGANISATION");
        organisationTypeLabelStats.setObserved(2);
        organisationTypeLabelStats.setExpected(2);

        assertThat(organisationTypeLabelStats.getPrecision(), is(1.0));
        assertThat(organisationTypeLabelStats.getRecall(), is(1.0));

        LabelStat personLabelStats = target.getLabelStat("PERSON");
        personLabelStats.setFalsePositive(1);

        assertThat(personLabelStats.getPrecision(), is(0.0));
        assertThat(personLabelStats.getRecall(), is(0.0));

        // 2+8+2+2+7 / (2+8+2+2+7+1)
        assertThat(target.getMicroAverageRecall(), is(0.9130434782608695)); //91.3

        // 2+8+2+2+7 / (3+8+7+2+2+1)
        assertThat(target.getMicroAveragePrecision(), is(0.9545454545454546)); //95.45

        // 0.66 + 1.0 + 1.0 + 0.0 + 1.0 + 1.0 / 6
        assertThat(target.getMacroAverageRecall(), is(0.7777777777777777)); //77.78

        // same as above
        assertThat(target.getMacroAveragePrecision(), is(0.7777777777777777)); //77.78
    }

    @Test
    public void testMerge_shouldCombineStats() throws Exception {
        target.getLabelStat("FOO").setExpected(4);
        target.getLabelStat("FOO").setObserved(3);
        target.getLabelStat("FOO").setFalsePositive(1);
        target.getLabelStat("FOO").setFalseNegative(1);

        Stats other = new Stats();
        other.getLabelStat("FOO").setExpected(2);
        other.getLabelStat("FOO").setObserved(1);
        other.getLabelStat("FOO").setFalsePositive(2);
        other.getLabelStat("FOO").setFalseNegative(1);
        other.getLabelStat("BAR").setExpected(3);
        other.getLabelStat("BAR").setObserved(3);

        target.merge(other);

        assertThat(target.getLabelStat("FOO").getExpected(), is(6));
        assertThat(target.getLabelStat("FOO").getObserved(), is(4));
        assertThat(target.getLabelStat("FOO").getFalsePositive(), is(3));
        assertThat(target.getLabelStat("FOO").getFalseNegative(), is(2));
        assertThat(target.getLabelStat("BAR").getExpected(), is(3));
        assertThat(target.getLabelStat("BAR").getObserved(), is(3));
    }

    @Test
    public void testMerge_emptySourceShouldNotChange() throws Exception {
        target.getLabelStat("FOO").setExpected(4);
        target.getLabelStat("FOO").setObserved(3);

        target.merge(new Stats());

        assertThat(target.getLabelStat("FOO").getExpected(), is(4));
        assertThat(target.getLabelStat("FOO").getObserved(), is(3));
    }

    @Test
    public void testSupportOverride_changesDisplayedSupportAndTotalOnly() throws Exception {
        target.getLabelStat("FOO").setExpected(4);
        target.getLabelStat("FOO").setObserved(4);

        target.getLabelStat("AFF").setExpected(10);
        target.getLabelStat("AFF").setObserved(8);
        target.getLabelStat("AFF").setFalseNegative(2);
        target.getLabelStat("AFF").setFalsePositive(2);

        double microPrecisionBefore = target.getMicroAveragePrecision();

        String before = target.getMarkDownReport();
        assertThat(supportCellOf("| AFF ", before), is("10"));
        assertThat(supportCellOf("micro avg", before), is("14"));

        // Report AFF's support as an article count (3) instead of its 10 links.
        target.setSupportOverride(java.util.Collections.singletonMap("AFF", 3L));
        String after = target.getMarkDownReport();

        // Displayed support for AFF and the support column total now reflect the override...
        assertThat(supportCellOf("| AFF ", after), is("3"));
        assertThat(supportCellOf("micro avg", after), is("7"));
        // ...while precision/recall/F1 are computed from the underlying counts, unchanged.
        assertThat(target.getMicroAveragePrecision(), is(microPrecisionBefore));
        assertThat(target.getLabelStat("AFF").getPrecision(), is(0.8));
        assertThat(target.getLabelStat("AFF").getRecall(), is(0.8));
    }

    // Reports

    @Test
    public void testGetTextReport_threeLabels_shouldBeTheFullReport() throws Exception {
        fillAuthorTitleAndDate();

        assertThat(
                target.getTextReport(),
                is(
                        "\n"
                                + "label                accuracy     precision    recall       f1           support\n"
                                + "\n"
                                + "author               82.35        88.89        80           84.21        10     \n"
                                + "date                 88.24        0            0            0            0      \n"
                                + "title                100          100          100          100          4      \n"
                                + "\n"
                                + "all (micro avg.)     91.18        92.31        85.71        88.89        14     \n"
                                + "all (macro avg.)     91.18        94.44        90           92.11        14     \n"));
    }

    @Test
    public void testGetMarkDownReport_threeLabels_shouldBeTheFullReport() throws Exception {
        fillAuthorTitleAndDate();

        assertThat(
                target.getMarkDownReport(),
                is(
                        "\n"
                                + "| label            |  precision |   recall  |     f1     | support |\n"
                                + "|---               |---         |---        |---         |---      |\n"
                                + "| author | 88.89 | 80 | 84.21 | 10 |\n"
                                + "| date | 0 | 0 | 0 | 0 |\n"
                                + "| title | 100 | 100 | 100 | 4 |\n"
                                + "|                  |            |           |            |         |\n"
                                + "| **all fields (micro avg.)** | **92.31** | **85.71** | **88.89** | 14 |\n"
                                + "| all fields (macro avg.) | 94.44 | 90 | 92.11 | 14 |\n"
                                + "\n"));
    }

    /**
     * The markdown tables are parsed by .github/scripts/evaluation/compare_reports.py, which relies on: rows of
     * exactly five cells, the "|---" separator row, the micro average row in bold and the macro average row.
     */
    @Test
    public void testGetMarkDownReport_threeLabels_shouldHaveTheLayoutParsedByTheReportComparison()
            throws Exception {
        fillAuthorTitleAndDate();

        String[] lines = target.getMarkDownReport().trim().split("\n");

        assertThat(lines.length, is(8));
        for (String line : lines) {
            assertThat(line, markdownCells(line).length, is(5));
        }
        assertThat(markdownCells(lines[0]), is(new String[]{"label", "precision", "recall", "f1", "support"}));
        assertThat(lines[1].startsWith("|---"), is(true));
        assertThat(markdownCells(lines[2]), is(new String[]{"author", "88.89", "80", "84.21", "10"}));
        assertThat(markdownCells(lines[3]), is(new String[]{"date", "0", "0", "0", "0"}));
        assertThat(markdownCells(lines[4]), is(new String[]{"title", "100", "100", "100", "4"}));
        assertThat(markdownCells(lines[5]), is(new String[]{"", "", "", "", ""}));
        assertThat(
                markdownCells(lines[6]),
                is(new String[]{"**all fields (micro avg.)**", "**92.31**", "**85.71**", "**88.89**", "14"}));
        assertThat(
                markdownCells(lines[7]),
                is(new String[]{"all fields (macro avg.)", "94.44", "90", "92.11", "14"}));
    }

    @Test
    public void testGetTextReport_otherLabel_shouldNotBeReported() throws Exception {
        fillTitleAndOther();

        assertThat(
                target.getTextReport(),
                is(
                        "\n"
                                + "label                accuracy     precision    recall       f1           support\n"
                                + "\n"
                                + "title                90           100          75           85.71        4      \n"
                                + "\n"
                                + "all (micro avg.)     90           100          75           85.71        4      \n"
                                + "all (macro avg.)     90           100          75           85.71        4      \n"));
    }

    @Test
    public void testGetMarkDownReport_otherLabel_shouldNotBeReported() throws Exception {
        fillTitleAndOther();

        assertThat(
                target.getMarkDownReport(),
                is(
                        "\n"
                                + "| label            |  precision |   recall  |     f1     | support |\n"
                                + "|---               |---         |---        |---         |---      |\n"
                                + "| title | 100 | 75 | 85.71 | 4 |\n"
                                + "|                  |            |           |            |         |\n"
                                + "| **all fields (micro avg.)** | **100** | **75** | **85.71** | 4 |\n"
                                + "| all fields (macro avg.) | 100 | 75 | 85.71 | 4 |\n"
                                + "\n"));
    }

    @Test
    public void testGetMarkDownReport_baseAndOLabels_shouldNotBeReported() throws Exception {
        target.getLabelStat("title").setExpected(4);
        target.getLabelStat("title").setObserved(4);
        target.getLabelStat("base").setExpected(3);
        target.getLabelStat("base").setObserved(3);
        target.getLabelStat("O").setExpected(2);
        target.getLabelStat("O").setObserved(2);

        assertThat(
                target.getMarkDownReport(),
                is(
                        "\n"
                                + "| label            |  precision |   recall  |     f1     | support |\n"
                                + "|---               |---         |---        |---         |---      |\n"
                                + "| title | 100 | 100 | 100 | 4 |\n"
                                + "|                  |            |           |            |         |\n"
                                + "| **all fields (micro avg.)** | **100** | **100** | **100** | 4 |\n"
                                + "| all fields (macro avg.) | 100 | 100 | 100 | 4 |\n"
                                + "\n"));
    }

    @Test
    public void testGetTextReport_supportOverride_shouldChangeTheSupportColumnOnly() throws Exception {
        fillAuthorTitleAndDate();
        target.setSupportOverride(java.util.Collections.singletonMap("author", 3L));

        String report = target.getTextReport();

        assertThat(
                report,
                containsString("author               82.35        88.89        80           84.21        3      \n"));
        assertThat(
                report,
                containsString("all (micro avg.)     91.18        92.31        85.71        88.89        7      \n"));
        assertThat(
                report,
                containsString("all (macro avg.)     91.18        94.44        90           92.11        7      \n"));
    }

    // Metrics computation

    @Test
    public void testComputeMetrics_shouldSetTheTrueNegativesUsedByTheLabelAccuracy() throws Exception {
        fillAuthorTitleAndDate();

        target.computeMetrics();

        // 17 fields in total: 8 + 2 + 1 for author, 4 for title, 2 for date
        assertThat(target.getLabelStat("author").getAccuracy(), is((8.0 + 6) / 17));
        assertThat(target.getLabelStat("title").getAccuracy(), is((4.0 + 13) / 17));
        assertThat(target.getLabelStat("date").getAccuracy(), is((0.0 + 15) / 17));
    }

    @Test
    public void testMacroAvgAccuracy_shouldWork() throws Exception {
        fillAuthorTitleAndDate();

        // over the labels having a support (author and title): (TP + TN) / (TP + FP + TN + FN)
        assertThat(target.getMacroAverageAccuracy(), is(closeTo((12.0 + 19) / (12 + 1 + 19 + 2), 1e-12)));
    }

    @Test
    public void testMicroAvgAccuracy_shouldWork() throws Exception {
        fillAuthorTitleAndDate();

        // average of the accuracy of the labels having a support (author and title)
        assertThat(target.getMicroAverageAccuracy(), is(closeTo((14.0 / 17 + 17.0 / 17) / 2, 1e-12)));
    }

    @Test
    public void testMacroAvgAccuracy_allCorrect_shouldBeOne() throws Exception {
        target.getLabelStat("BAO").setExpected(4);
        target.getLabelStat("BAO").setObserved(4);
        target.getLabelStat("MIAO").setExpected(2);
        target.getLabelStat("MIAO").setObserved(2);

        assertThat(target.getMacroAverageAccuracy(), is(1.0));
    }

    @Test
    public void testMacroAvgAccuracy_noLabel_shouldBeZero() throws Exception {
        assertThat(target.getMacroAverageAccuracy(), is(0.0));
    }

    @Test
    public void testAverages_noLabel_shouldBeZero() throws Exception {
        assertThat(target.getMicroAverageAccuracy(), is(0.0));
        assertThat(target.getMicroAveragePrecision(), is(0.0));
        assertThat(target.getMicroAverageRecall(), is(0.0));
        assertThat(target.getMicroAverageF1(), is(0.0));
        assertThat(target.getMacroAveragePrecision(), is(0.0));
        assertThat(target.getMacroAverageRecall(), is(0.0));
        assertThat(target.getMacroAverageF1(), is(0.0));
    }

    @Test
    public void testTotalValidFields_labelWithoutSupport_shouldNotBeCounted() throws Exception {
        fillAuthorTitleAndDate();

        // author and title; date is never expected
        assertThat(target.getTotalValidFields(), is(2));
    }

    @Test
    public void testTotalValidFields_otherBaseAndOLabels_shouldNotBeCounted() throws Exception {
        target.getLabelStat("title").setExpected(4);
        target.getLabelStat("title").setObserved(4);
        target.getLabelStat("<other>").setExpected(5);
        target.getLabelStat("<other>").setObserved(5);
        target.getLabelStat("base").setExpected(3);
        target.getLabelStat("base").setObserved(3);
        target.getLabelStat("O").setExpected(2);
        target.getLabelStat("O").setObserved(2);

        assertThat(target.getTotalValidFields(), is(1));
    }

    @Test
    public void testTotalValidFields_noLabel_shouldBeZero() throws Exception {
        assertThat(target.getTotalValidFields(), is(0));
    }

    @Test
    public void testLabelsResults_shouldGiveTheMetricsOfEachReportedLabel() throws Exception {
        fillAuthorTitleAndDate();
        target.getLabelStat("<other>").setExpected(5);
        target.getLabelStat("<other>").setObserved(5);

        TreeMap<String, LabelResult> results = target.getLabelsResults();

        assertThat(results.keySet(), contains("author", "date", "title"));
        LabelResult author = results.get("author");
        assertThat(author.getLabel(), is("author"));
        assertThat(author.getPrecision(), is(8.0 / 9));
        assertThat(author.getRecall(), is(8.0 / 10));
        assertThat(author.getF1Score(), is((2.0 * (8.0 / 9) * (8.0 / 10)) / ((8.0 / 9) + (8.0 / 10))));
        // 22 fields in total with the 5 of <other>
        assertThat(author.getAccuracy(), is((8.0 + 11) / 22));
        assertThat(author.getSupport(), is(10L));
        assertThat(results.get("date").getSupport(), is(0L));
        assertThat(results.get("date").getPrecision(), is(0.0));
        assertThat(results.get("title").getPrecision(), is(1.0));
    }

    // Labels

    @Test
    public void testIncrement_shouldUpdateTheCountsOfTheLabel() throws Exception {
        target.incrementExpected("FOO");
        target.incrementExpected("FOO", 3);
        target.incrementObserved("FOO");
        target.incrementObserved("FOO", 1);
        target.incrementFalsePositive("FOO");
        target.incrementFalsePositive("FOO", 5);
        target.incrementFalseNegative("FOO");
        target.incrementFalseNegative("FOO", 1);

        assertThat(target.getLabelStat("FOO").getExpected(), is(4));
        assertThat(target.getLabelStat("FOO").getObserved(), is(2));
        assertThat(target.getLabelStat("FOO").getFalsePositive(), is(6));
        assertThat(target.getLabelStat("FOO").getFalseNegative(), is(2));
        assertThat(target.getPrecision("FOO"), is(2.0 / 8));
        assertThat(target.getRecall("FOO"), is(2.0 / 4));
        assertThat(target.getF1Score("FOO"), is((2.0 * 0.25 * 0.5) / (0.25 + 0.5)));
    }

    @Test
    public void testGetLabelStat_unknownLabel_shouldCreateIt() throws Exception {
        assertThat(target.size(), is(0));

        LabelStat labelStat = target.getLabelStat("FOO");

        assertThat(labelStat.getExpected(), is(0));
        assertThat(target.size(), is(1));
        assertThat(target.getLabels(), contains("FOO"));
        assertThat(target.getLabelStat("FOO") == labelStat, is(true));
    }

    @Test
    public void testRemoveLabel_shouldRemoveItFromTheLabels() throws Exception {
        fillAuthorTitleAndDate();

        target.removeLabel("date");

        assertThat(target.getLabels(), contains("author", "title"));
        assertThat(target.size(), is(2));
    }

    @Test
    public void testRemoveLabel_unknownLabel_shouldNotChange() throws Exception {
        fillAuthorTitleAndDate();

        target.removeLabel("MIAO");

        assertThat(target.getLabels(), contains("author", "date", "title"));
    }

    @Test
    public void testRemoveLabel_lastLabel_shouldLeaveNoLabel() throws Exception {
        target.getLabelStat("FOO").setExpected(4);

        target.removeLabel("FOO");

        assertThat(target.getLabels(), is(empty()));
        assertThat(target.size(), is(0));
    }

    @Test
    public void testRemoveLabel_beforeTheReport_shouldNotBeReported() throws Exception {
        fillAuthorTitleAndDate();

        target.removeLabel("author");

        assertThat(
                target.getMarkDownReport(),
                is(
                        "\n"
                                + "| label            |  precision |   recall  |     f1     | support |\n"
                                + "|---               |---         |---        |---         |---      |\n"
                                + "| date | 0 | 0 | 0 | 0 |\n"
                                + "| title | 100 | 100 | 100 | 4 |\n"
                                + "|                  |            |           |            |         |\n"
                                + "| **all fields (micro avg.)** | **100** | **100** | **100** | 4 |\n"
                                + "| all fields (macro avg.) | 100 | 100 | 100 | 4 |\n"
                                + "\n"));
    }

    /**
     * Three labels with different counts: author (10 expected, 8 found, 1 wrongly predicted), title (4 expected, all
     * found) and date, which has no support: never expected, predicted twice.
     */
    private void fillAuthorTitleAndDate() {
        target.getLabelStat("author").setExpected(10);
        target.getLabelStat("author").setObserved(8);
        target.getLabelStat("author").setFalseNegative(2);
        target.getLabelStat("author").setFalsePositive(1);

        target.getLabelStat("title").setExpected(4);
        target.getLabelStat("title").setObserved(4);

        target.getLabelStat("date").setFalsePositive(2);
    }

    /** One title out of four is labelled as other. */
    private void fillTitleAndOther() {
        target.getLabelStat("title").setExpected(4);
        target.getLabelStat("title").setObserved(3);
        target.getLabelStat("title").setFalseNegative(1);

        target.getLabelStat("<other>").setExpected(5);
        target.getLabelStat("<other>").setObserved(5);
        target.getLabelStat("<other>").setFalsePositive(1);
    }

    /** The trimmed cells of a row of a markdown table, as compare_reports.py splits them. */
    private static String[] markdownCells(String row) {
        String trimmed = row.trim();
        String[] cells = trimmed.substring(1, trimmed.length() - 1).split("\\|", -1);
        for (int i = 0; i < cells.length; i++) {
            cells[i] = cells[i].trim();
        }
        return cells;
    }

    /** Returns the trimmed support (last markdown cell) of the row whose text contains {@code needle}. */
    private static String supportCellOf(String needle, String markdownReport) {
        for (String line : markdownReport.split("\n")) {
            if (line.contains(needle)) {
                String trimmed = line.trim();
                if (trimmed.endsWith("|")) {
                    trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
                }
                return trimmed.substring(trimmed.lastIndexOf('|') + 1).trim();
            }
        }
        return null;
    }

}
