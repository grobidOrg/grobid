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

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;

import org.junit.Before;
import org.junit.Test;

public class LabelStatTest {

    private LabelStat target;

    @Before
    public void setUp() {
        target = LabelStat.create();
    }

    @Test
    public void create_newInstance_allCountsAreZero() {
        assertThat(target.getExpected(), is(0));
        assertThat(target.getObserved(), is(0));
        assertThat(target.getFalsePositive(), is(0));
        assertThat(target.getFalseNegative(), is(0));
        assertThat(target.getAll(), is(0));
        assertThat(target.getSupport(), is(0L));
    }

    // hasChanged

    @Test
    public void hasChanged_newInstance_false() {
        assertThat(target.hasChanged(), is(false));
    }

    @Test
    public void hasChanged_afterASetter_true() {
        target.setExpected(1);
        assertThat(target.hasChanged(), is(true));

        target.setObserved(1);
        assertThat(target.hasChanged(), is(true));

        target.setFalsePositive(1);
        assertThat(target.hasChanged(), is(true));

        target.setFalseNegative(1);
        assertThat(target.hasChanged(), is(true));
    }

    @Test
    public void hasChanged_afterAnIncrement_true() {
        target.incrementExpected();
        assertThat(target.hasChanged(), is(true));

        target.incrementObserved();
        assertThat(target.hasChanged(), is(true));

        target.incrementFalsePositive();
        assertThat(target.hasChanged(), is(true));

        target.incrementFalseNegative();
        assertThat(target.hasChanged(), is(true));
    }

    @Test
    public void hasChanged_afterAnIncrementByACount_true() {
        target.incrementExpected(2);
        assertThat(target.hasChanged(), is(true));

        target.incrementObserved(2);
        assertThat(target.hasChanged(), is(true));

        target.incrementFalsePositive(2);
        assertThat(target.hasChanged(), is(true));

        target.incrementFalseNegative(2);
        assertThat(target.hasChanged(), is(true));
    }

    @Test
    public void hasChanged_calledTwice_secondCallIsFalse() {
        target.incrementExpected();

        assertThat(target.hasChanged(), is(true));
        assertThat(target.hasChanged(), is(false));
    }

    @Test
    public void hasChanged_afterReadingTheCounts_false() {
        target.setExpected(4);
        target.hasChanged();

        target.getExpected();
        target.getPrecision();
        target.getRecall();
        target.getF1Score();

        assertThat(target.hasChanged(), is(false));
    }

    // increments

    @Test
    public void incrementExpected_noArgument_addsOne() {
        target.incrementExpected();
        target.incrementExpected();

        assertThat(target.getExpected(), is(2));
        assertThat(target.getSupport(), is(2L));
    }

    @Test
    public void incrementExpected_count_addsTheCount() {
        target.setExpected(3);
        target.incrementExpected(4);

        assertThat(target.getExpected(), is(7));
    }

    @Test
    public void incrementObserved_noArgument_addsOne() {
        target.incrementObserved();
        target.incrementObserved();

        assertThat(target.getObserved(), is(2));
    }

    @Test
    public void incrementObserved_count_addsTheCount() {
        target.setObserved(3);
        target.incrementObserved(4);

        assertThat(target.getObserved(), is(7));
    }

    @Test
    public void incrementFalsePositive_noArgument_addsOne() {
        target.incrementFalsePositive();
        target.incrementFalsePositive();

        assertThat(target.getFalsePositive(), is(2));
    }

    @Test
    public void incrementFalsePositive_count_addsTheCount() {
        target.setFalsePositive(3);
        target.incrementFalsePositive(4);

        assertThat(target.getFalsePositive(), is(7));
    }

    @Test
    public void incrementFalseNegative_noArgument_addsOne() {
        target.incrementFalseNegative();
        target.incrementFalseNegative();

        assertThat(target.getFalseNegative(), is(2));
    }

    @Test
    public void incrementFalseNegative_count_addsTheCount() {
        target.setFalseNegative(3);
        target.incrementFalseNegative(4);

        assertThat(target.getFalseNegative(), is(7));
    }

    @Test
    public void increments_eachCounter_areIndependent() {
        target.incrementExpected(4);
        target.incrementObserved(3);
        target.incrementFalsePositive(2);
        target.incrementFalseNegative(1);

        assertThat(target.getExpected(), is(4));
        assertThat(target.getObserved(), is(3));
        assertThat(target.getFalsePositive(), is(2));
        assertThat(target.getFalseNegative(), is(1));
    }

    @Test
    public void getAll_counts_observedPlusFalseNegativesPlusFalsePositives() {
        target.setExpected(10);
        target.setObserved(3);
        target.setFalsePositive(2);
        target.setFalseNegative(1);

        assertThat(target.getAll(), is(6));
    }

    @Test
    public void getSupport_counts_isTheExpectedCount() {
        target.setExpected(10);
        target.setObserved(3);

        assertThat(target.getSupport(), is(10L));
    }

    // precision

    @Test
    public void getPrecision_nothingObserved_zero() {
        assertThat(target.getPrecision(), is(0.0));
    }

    @Test
    public void getPrecision_onlyFalsePositives_zero() {
        target.setFalsePositive(3);

        assertThat(target.getPrecision(), is(0.0));
    }

    @Test
    public void getPrecision_noFalsePositive_one() {
        target.setExpected(4);
        target.setObserved(2);
        target.setFalseNegative(2);

        assertThat(target.getPrecision(), is(1.0));
    }

    @Test
    public void getPrecision_observedAndFalsePositives_ratioOfTheObserved() {
        target.setObserved(3);
        target.setFalsePositive(1);

        assertThat(target.getPrecision(), is(0.75));
    }

    // recall

    @Test
    public void getRecall_nothingExpected_zero() {
        assertThat(target.getRecall(), is(0.0));
    }

    @Test
    public void getRecall_nothingExpectedButFalsePositives_zero() {
        target.setFalsePositive(3);

        assertThat(target.getRecall(), is(0.0));
    }

    @Test
    public void getRecall_nothingObserved_zero() {
        target.setExpected(4);
        target.setFalseNegative(4);

        assertThat(target.getRecall(), is(0.0));
    }

    @Test
    public void getRecall_allObserved_one() {
        target.setExpected(4);
        target.setObserved(4);

        assertThat(target.getRecall(), is(1.0));
    }

    @Test
    public void getRecall_partlyObserved_ratioOfTheExpected() {
        target.setExpected(4);
        target.setObserved(1);
        target.setFalseNegative(3);

        assertThat(target.getRecall(), is(0.25));
    }

    // f1

    @Test
    public void getF1Score_precisionAndRecallAtZero_zero() {
        assertThat(target.getF1Score(), is(0.0));

        target.setExpected(4);
        target.setFalseNegative(4);
        target.setFalsePositive(2);

        assertThat(target.getF1Score(), is(0.0));
    }

    @Test
    public void getF1Score_precisionAndRecallAtOne_one() {
        target.setExpected(4);
        target.setObserved(4);

        assertThat(target.getF1Score(), is(1.0));
    }

    @Test
    public void getF1Score_precisionAndRecall_harmonicMean() {
        target.setExpected(4);
        target.setObserved(2);
        target.setFalseNegative(2);
        target.setFalsePositive(2);

        // precision 0.5, recall 0.5
        assertThat(target.getF1Score(), is(0.5));
    }

    @Test
    public void getF1Score_differentPrecisionAndRecall_harmonicMean() {
        target.setExpected(4);
        target.setObserved(3);
        target.setFalseNegative(1);
        target.setFalsePositive(3);

        // precision 0.5, recall 0.75
        assertThat(target.getF1Score(), is((2.0 * 0.5 * 0.75) / (0.5 + 0.75)));
    }

    // accuracy

    @Test
    public void getAccuracy_withTrueNegatives_ratioOfTheCorrectDecisions() {
        target.setObserved(3);
        target.setFalsePositive(1);
        target.setFalseNegative(1);
        target.setTrueNegative(5);

        assertThat(target.getAccuracy(), is(0.8));
    }

    @Test
    public void getAccuracy_onlyTrueNegatives_one() {
        target.setTrueNegative(5);

        assertThat(target.getAccuracy(), is(1.0));
    }

    @Test
    public void getAccuracy_noCorrectDecision_zero() {
        target.setFalsePositive(2);
        target.setFalseNegative(3);

        assertThat(target.getAccuracy(), is(0.0));
    }

    @Test
    public void toString_counts_listsTheFourCounts() {
        target.setFalsePositive(1);
        target.setFalseNegative(2);
        target.setObserved(3);
        target.setExpected(4);

        assertThat(target.toString(), is("falsePositive: 1; falseNegative: 2; observed: 3; expected: 4"));
    }
}
