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
package org.grobid.core.utilities;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.not;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.lessThan;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.Test;

/**
 * {@link OffsetPosition} is a span with an inclusive start and an exclusive end.
 */
public class OffsetPositionTest {

    @Test
    public void constructor_default_shouldSetStartAndEndToMinusOne() {
        OffsetPosition position = new OffsetPosition();

        assertThat(position.start, is(-1));
        assertThat(position.end, is(-1));
    }

    @Test
    public void constructor_startAndEnd_shouldSetFields() {
        OffsetPosition position = new OffsetPosition(3, 8);

        assertThat(position.start, is(3));
        assertThat(position.end, is(8));
    }

    // overlaps

    @Test
    public void overlaps_partiallyOverlappingSpans_shouldReturnTrue() {
        OffsetPosition first = new OffsetPosition(0, 5);
        OffsetPosition second = new OffsetPosition(3, 8);

        assertThat(first.overlaps(second), is(true));
        assertThat(second.overlaps(first), is(true));
    }

    @Test
    public void overlaps_spanContainedInTheOther_shouldReturnTrue() {
        OffsetPosition outer = new OffsetPosition(0, 10);
        OffsetPosition inner = new OffsetPosition(3, 5);

        assertThat(outer.overlaps(inner), is(true));
        assertThat(inner.overlaps(outer), is(true));
    }

    @Test
    public void overlaps_identicalSpans_shouldReturnTrue() {
        OffsetPosition position = new OffsetPosition(3, 8);

        assertThat(position.overlaps(position), is(true));
        assertThat(position.overlaps(new OffsetPosition(3, 8)), is(true));
    }

    @Test
    public void overlaps_spansSharingOneBoundary_shouldReturnTrue() {
        OffsetPosition position = new OffsetPosition(3, 8);

        assertThat(position.overlaps(new OffsetPosition(3, 5)), is(true));
        assertThat(position.overlaps(new OffsetPosition(6, 8)), is(true));
    }

    @Test
    public void overlaps_singleCharacterInCommon_shouldReturnTrue() {
        OffsetPosition first = new OffsetPosition(0, 5);
        OffsetPosition second = new OffsetPosition(4, 8);

        assertThat(first.overlaps(second), is(true));
        assertThat(second.overlaps(first), is(true));
    }

    /** The end is exclusive: a span starting where the other one ends does not overlap it. */
    @Test
    public void overlaps_adjacentSpans_shouldReturnFalse() {
        OffsetPosition first = new OffsetPosition(0, 5);
        OffsetPosition second = new OffsetPosition(5, 8);

        assertThat(first.overlaps(second), is(false));
        assertThat(second.overlaps(first), is(false));
    }

    @Test
    public void overlaps_disjointSpans_shouldReturnFalse() {
        OffsetPosition first = new OffsetPosition(0, 5);
        OffsetPosition second = new OffsetPosition(10, 15);

        assertThat(first.overlaps(second), is(false));
        assertThat(second.overlaps(first), is(false));
    }

    // compareTo

    @Test
    public void compareTo_sameStartAndEnd_shouldReturnZero() {
        assertThat(new OffsetPosition(3, 8).compareTo(new OffsetPosition(3, 8)), is(0));
    }

    @Test
    public void compareTo_differentStart_shouldOrderByStart() {
        OffsetPosition first = new OffsetPosition(3, 20);
        OffsetPosition second = new OffsetPosition(5, 8);

        assertThat(first.compareTo(second), is(lessThan(0)));
        assertThat(second.compareTo(first), is(greaterThan(0)));
    }

    @Test
    public void compareTo_sameStart_shouldOrderByEnd() {
        OffsetPosition shorter = new OffsetPosition(3, 8);
        OffsetPosition longer = new OffsetPosition(3, 12);

        assertThat(shorter.compareTo(longer), is(lessThan(0)));
        assertThat(longer.compareTo(shorter), is(greaterThan(0)));
    }

    @Test
    public void compareTo_usedForSorting_shouldOrderByStartThenEnd() {
        OffsetPosition a = new OffsetPosition(0, 4);
        OffsetPosition b = new OffsetPosition(3, 8);
        OffsetPosition c = new OffsetPosition(3, 12);
        OffsetPosition d = new OffsetPosition(10, 11);
        List<OffsetPosition> positions = new ArrayList<>(Arrays.asList(d, c, a, b));

        Collections.sort(positions);

        assertThat(positions, contains(a, b, c, d));
    }

    // equals / hashCode

    @Test
    public void equals_sameStartAndEnd_shouldBeEqualWithSameHashCode() {
        OffsetPosition first = new OffsetPosition(3, 8);
        OffsetPosition second = new OffsetPosition(3, 8);

        assertThat(first.equals(second), is(true));
        assertThat(second.equals(first), is(true));
        assertThat(first.equals(first), is(true));
        assertThat(first.hashCode(), is(second.hashCode()));
    }

    @Test
    public void equals_defaultPositions_shouldBeEqual() {
        assertThat(new OffsetPosition().equals(new OffsetPosition()), is(true));
        assertThat(new OffsetPosition().equals(new OffsetPosition(-1, -1)), is(true));
    }

    @Test
    public void equals_differentStartOrEnd_shouldNotBeEqual() {
        OffsetPosition position = new OffsetPosition(3, 8);

        assertThat(position.equals(new OffsetPosition(4, 8)), is(false));
        assertThat(position.equals(new OffsetPosition(3, 9)), is(false));
        assertThat(position.equals(new OffsetPosition(8, 3)), is(false));
    }

    @Test
    public void equals_nullOrOtherType_shouldNotBeEqual() {
        OffsetPosition position = new OffsetPosition(3, 8);

        assertThat(position.equals(null), is(false));
        assertThat(position.equals("3\t8"), is(false));
    }

    @Test
    public void hashCode_swappedStartAndEnd_shouldDiffer() {
        assertThat(new OffsetPosition(3, 8).hashCode(), is(not(new OffsetPosition(8, 3).hashCode())));
    }

    @Test
    public void hashCode_equalPositionsInHashSet_shouldBeDeduplicated() {
        Set<OffsetPosition> positions = new HashSet<>();
        positions.add(new OffsetPosition(3, 8));
        positions.add(new OffsetPosition(3, 8));
        positions.add(new OffsetPosition(3, 9));

        assertThat(positions.size(), is(2));
        assertThat(positions.contains(new OffsetPosition(3, 9)), is(true));
    }

    // toString

    @Test
    public void toString_shouldReturnStartAndEndSeparatedByTab() {
        assertThat(new OffsetPosition(3, 8).toString(), is("3\t8"));
        assertThat(new OffsetPosition().toString(), is("-1\t-1"));
    }
}
