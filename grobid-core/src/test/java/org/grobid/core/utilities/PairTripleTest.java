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
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.CoreMatchers.sameInstance;
import static org.hamcrest.MatcherAssert.assertThat;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

/**
 * The GROBID {@link Pair} and {@link Triple} value holders (not the Apache Commons ones).
 */
public class PairTripleTest {

    // Pair

    @Test
    public void pair_gettersAndFields_shouldReturnConstructorArguments() {
        List<String> second = Arrays.asList("x", "y");
        Pair<String, List<String>> pair = new Pair<>("label", second);

        assertThat(pair.getA(), is("label"));
        assertThat(pair.getB(), is(sameInstance(second)));
        assertThat(pair.a, is("label"));
        assertThat(pair.b, is(sameInstance(second)));
    }

    @Test
    public void pair_nullElements_shouldBeAccepted() {
        Pair<String, Integer> pair = new Pair<>(null, null);

        assertThat(pair.getA(), is(nullValue()));
        assertThat(pair.getB(), is(nullValue()));
        assertThat(pair.equals(new Pair<String, Integer>(null, null)), is(true));
        assertThat(pair.hashCode(), is(new Pair<String, Integer>(null, null).hashCode()));
    }

    @Test
    public void pair_equals_sameElements_shouldBeEqualWithSameHashCode() {
        Pair<String, Integer> first = new Pair<>("label", 3);
        Pair<String, Integer> second = new Pair<>("label", 3);

        assertThat(first.equals(second), is(true));
        assertThat(second.equals(first), is(true));
        assertThat(first.equals(first), is(true));
        assertThat(first.hashCode(), is(second.hashCode()));
    }

    @Test
    public void pair_equals_differentElement_shouldNotBeEqual() {
        Pair<String, Integer> pair = new Pair<>("label", 3);

        assertThat(pair.equals(new Pair<>("other", 3)), is(false));
        assertThat(pair.equals(new Pair<>("label", 4)), is(false));
        assertThat(pair.equals(new Pair<>("label", null)), is(false));
        assertThat(pair.equals(new Pair<>(null, 3)), is(false));
    }

    /** The order of the elements matters. */
    @Test
    public void pair_equals_swappedElements_shouldNotBeEqual() {
        Pair<String, String> pair = new Pair<>("x", "y");
        Pair<String, String> swapped = new Pair<>("y", "x");

        assertThat(pair.equals(swapped), is(false));
        assertThat(pair.hashCode(), is(not(swapped.hashCode())));
    }

    @Test
    public void pair_equals_nullOrOtherType_shouldNotBeEqual() {
        Pair<String, Integer> pair = new Pair<>("label", 3);

        assertThat(pair.equals(null), is(false));
        assertThat(pair.equals("label"), is(false));
        assertThat(pair.equals(new Triple<>("label", 3, null)), is(false));
        assertThat(pair.equals(org.apache.commons.lang3.tuple.Pair.of("label", 3)), is(false));
    }

    @Test
    public void pair_hashCode_usedAsMapKey_shouldFindEqualPair() {
        Map<Pair<String, Integer>, String> map = new HashMap<>();
        map.put(new Pair<>("label", 3), "value");

        assertThat(map.get(new Pair<>("label", 3)), is("value"));
        assertThat(map.get(new Pair<>("label", 4)), is(nullValue()));
    }

    @Test
    public void pair_toString_shouldListBothElements() {
        assertThat(new Pair<>("label", 3).toString(), is("Pair[a=label,b=3]"));
        assertThat(new Pair<String, Integer>(null, null).toString(), is("Pair[a=<null>,b=<null>]"));
    }

    // Triple

    @Test
    public void triple_getters_shouldReturnConstructorArguments() {
        List<String> third = Arrays.asList("x", "y");
        Triple<String, Integer, List<String>> triple = new Triple<>("label", 3, third);

        assertThat(triple.getA(), is("label"));
        assertThat(triple.getB(), is(3));
        assertThat(triple.getC(), is(sameInstance(third)));
    }

    @Test
    public void triple_nullElements_shouldBeAccepted() {
        Triple<String, Integer, Double> triple = new Triple<>(null, null, null);

        assertThat(triple.getA(), is(nullValue()));
        assertThat(triple.getB(), is(nullValue()));
        assertThat(triple.getC(), is(nullValue()));
        assertThat(triple.equals(new Triple<String, Integer, Double>(null, null, null)), is(true));
        assertThat(triple.hashCode(), is(new Triple<String, Integer, Double>(null, null, null).hashCode()));
    }

    @Test
    public void triple_equals_sameElements_shouldBeEqualWithSameHashCode() {
        Triple<String, Integer, Double> first = new Triple<>("label", 3, 0.5);
        Triple<String, Integer, Double> second = new Triple<>("label", 3, 0.5);

        assertThat(first.equals(second), is(true));
        assertThat(second.equals(first), is(true));
        assertThat(first.equals(first), is(true));
        assertThat(first.hashCode(), is(second.hashCode()));
    }

    @Test
    public void triple_equals_differentElement_shouldNotBeEqual() {
        Triple<String, Integer, Double> triple = new Triple<>("label", 3, 0.5);

        assertThat(triple.equals(new Triple<>("other", 3, 0.5)), is(false));
        assertThat(triple.equals(new Triple<>("label", 4, 0.5)), is(false));
        assertThat(triple.equals(new Triple<>("label", 3, 0.75)), is(false));
        assertThat(triple.equals(new Triple<>("label", 3, null)), is(false));
    }

    /** The order of the elements matters. */
    @Test
    public void triple_equals_permutedElements_shouldNotBeEqual() {
        Triple<String, String, String> triple = new Triple<>("x", "y", "z");
        Triple<String, String, String> permuted = new Triple<>("z", "x", "y");

        assertThat(triple.equals(permuted), is(false));
        assertThat(triple.hashCode(), is(not(permuted.hashCode())));
    }

    @Test
    public void triple_equals_nullOrOtherType_shouldNotBeEqual() {
        Triple<String, Integer, Double> triple = new Triple<>("label", 3, 0.5);

        assertThat(triple.equals(null), is(false));
        assertThat(triple.equals("label"), is(false));
        assertThat(triple.equals(new Pair<>("label", 3)), is(false));
    }

    @Test
    public void triple_hashCode_usedAsMapKey_shouldFindEqualTriple() {
        Map<Triple<String, Integer, Double>, String> map = new HashMap<>();
        map.put(new Triple<>("label", 3, 0.5), "value");

        assertThat(map.get(new Triple<>("label", 3, 0.5)), is("value"));
        assertThat(map.get(new Triple<>("label", 3, 0.75)), is(nullValue()));
    }

    @Test
    public void triple_toString_shouldListTheThreeElements() {
        assertThat(new Triple<>("label", 3, 0.5).toString(), is("Triple[a=label,b=3,c=0.5]"));
        assertThat(
                new Triple<String, Integer, Double>(null, null, null).toString(),
                is("Triple[a=<null>,b=<null>,c=<null>]"));
    }
}
