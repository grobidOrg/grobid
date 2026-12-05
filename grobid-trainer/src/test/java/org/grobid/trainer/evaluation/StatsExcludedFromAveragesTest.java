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
package org.grobid.trainer.evaluation;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.junit.Assert.assertThat;

import java.util.Collections;

import org.junit.Test;

public class StatsExcludedFromAveragesTest {

    /** title: 1 of 2 right; authors_fullname: 0 of 2 right. */
    private static Stats stats() {
        Stats stats = new Stats();
        stats.incrementExpected("title", 2);
        stats.incrementObserved("title", 1);
        stats.incrementFalsePositive("title", 1);
        stats.incrementExpected("authors_fullname", 2);
        stats.incrementFalsePositive("authors_fullname", 2);
        return stats;
    }

    @Test
    public void testExcludedLabel_leftOutOfMicroAndMacroAverages() {
        Stats stats = stats();
        assertThat(stats.getMicroAverageRecall(), is(0.25));

        stats.setExcludedFromAverages(Collections.singleton("authors_fullname"));

        assertThat(stats.getMicroAverageRecall(), is(0.5));
        assertThat(stats.getMicroAveragePrecision(), is(0.5));
        assertThat(stats.getMacroAverageRecall(), is(0.5));
        assertThat(stats.getTotalValidFields(), is(1));
    }

    @Test
    public void testExcludedLabel_stillReportedOnItsOwnRow_notInTheSupportTotal() {
        Stats stats = stats();
        stats.setExcludedFromAverages(Collections.singleton("authors_fullname"));

        String report = stats.getMarkDownReport();
        assertThat(report, containsString("| authors_fullname \u2020 | 0 | 0 | 0 | 2 |"));
        assertThat(report, containsString("| title | 50 | 50 | 50 | 2 |"));
        assertThat(report, containsString("| **all fields (micro avg.)** | **50** | **50** | **50** | 2 |"));
        assertThat(report, containsString(Stats.EXCLUDED_FROM_AVERAGES_LEGEND));
        assertThat(stats.getTextReport(), containsString("authors_fullname \u2020"));
    }

    @Test
    public void testNoExcludedLabel_noMarkNorLegend() {
        String report = stats().getMarkDownReport();
        assertThat(report.contains("\u2020"), is(false));
    }
}
