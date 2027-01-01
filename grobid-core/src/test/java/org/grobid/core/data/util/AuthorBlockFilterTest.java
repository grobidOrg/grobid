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
package org.grobid.core.data.util;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.junit.Assert.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

import org.grobid.core.data.Person;

public class AuthorBlockFilterTest {

    @Test
    public void testSingleBlockKept() {
        List<Person> result = AuthorBlockFilter.filter(blocks(block("Kerstin Seidel", "Pauline Marangoni")));

        assertThat(surnames(result), contains("Seidel", "Marangoni"));
    }

    @Test
    public void testSameSurnameCoAuthorsInFirstBlockKept() {
        List<Person> result = AuthorBlockFilter.filter(blocks(block("Ji Young Lee", "Ji Youl Lee", "Hye Seung Lee")));

        assertThat(surnames(result), contains("Lee", "Lee", "Lee"));
    }

    @Test
    public void testReMentionBlockDropped() {
        List<Person> result = AuthorBlockFilter
                .filter(blocks(block("Shaun Jackman", "Inanc Birol"), block("Inanc Birol")));

        assertThat(surnames(result), contains("Jackman", "Birol"));
    }

    @Test
    public void testReMentionBlockDroppedWithItsFragments() {
        // "Author ORCIDs Pauline Marangoni" parsed as "Pauline [Orcids]" + "[Marangoni]"
        List<Person> result = AuthorBlockFilter
                .filter(blocks(block("Kerstin Seidel", "Pauline Marangoni"), block("Pauline Orcids", "_ Marangoni")));

        assertThat(surnames(result), contains("Seidel", "Marangoni"));
    }

    @Test
    public void testNewNamesInLaterBlockKept() {
        // author list split over two blocks, e.g. by interleaved affiliations
        List<Person> result = AuthorBlockFilter
                .filter(blocks(block("Kerstin Seidel"), block("Pauline Marangoni", "Cynthia Tang")));

        assertThat(surnames(result), contains("Seidel", "Marangoni", "Tang"));
    }

    @Test
    public void testReMentionWithDamagedNamesDropped() {
        // re-mention with a stray marker and a missing forename still counts as already listed
        List<Person> result = AuthorBlockFilter
                .filter(blocks(block("Carina Jagers", "Henk Roelink"), block("Carina Jagers1", "_ Roelink")));

        assertThat(surnames(result), contains("Jagers", "Roelink"));
    }

    @Test
    public void testRepeatedListWithMarkersReplacesTheListWithout() {
        // repository cover page, with the first authors only, then the article itself
        List<Person> result = AuthorBlockFilter.filter(
                blocks(
                        block("Yining Huo", "Marcelo Goulart"),
                        block("Yining Huo^1", "Marcelo Goulart^1", "Thomas Schlatholter^1,5")));

        assertThat(surnames(result), contains("Huo", "Goulart", "Schlatholter"));
        assertThat(result.get(2).getMarkers(), contains("1", "5"));
    }

    @Test
    public void testRepeatedListWithMoreMarkersReplacesTheListWithFewer() {
        // first page with the corresponding author sign only, then the list with the affiliation numbers
        List<Person> result = AuthorBlockFilter.filter(
                blocks(
                        block("Xiaoming Zhou", "Lily Sumrow", "Steven McKnight^*"),
                        block("Xiaoming Zhou^1", "Lily Sumrow^1", "Steven McKnight^1,*")));

        assertThat(surnames(result), contains("Zhou", "Sumrow", "McKnight"));
        assertThat(result.get(0).getMarkers(), contains("1"));
    }

    @Test
    public void testContactLineWithMarkersDoesNotReplaceTheList() {
        List<Person> result = AuthorBlockFilter
                .filter(blocks(block("Shaun Jackman", "Inanc Birol", "Rene Warren"), block("Inanc Birol^*")));

        assertThat(surnames(result), contains("Jackman", "Birol", "Warren"));
    }

    @Test
    public void testRepeatedListWithTheCorrespondingAuthorSignOnlyIsDropped() {
        List<Person> result = AuthorBlockFilter.filter(
                blocks(
                        block("Georges Repetto", "Caroline Heib", "Vojtech Soltesz"),
                        block("G Repetto", "C Heib^*")));

        assertThat(surnames(result), contains("Repetto", "Heib", "Soltesz"));
    }

    @Test
    public void testRepeatedListWithoutMarkersIsDropped() {
        List<Person> result = AuthorBlockFilter.filter(
                blocks(
                        block("Yining Huo^1", "Marcelo Goulart^2"),
                        block("Yining Huo", "Marcelo Goulart", "Thomas Schlatholter")));

        assertThat(surnames(result), contains("Huo", "Goulart"));
        assertThat(result.get(0).getMarkers(), contains("1"));
    }

    @Test
    public void testReplacingListKeepsTheFullForenames() {
        List<Person> result = AuthorBlockFilter
                .filter(blocks(block("Juul Kusters", "Christian Zuidema"), block("J Kusters^a", "C Zuidema^a")));

        assertThat(surnames(result), contains("Kusters", "Zuidema"));
        assertThat(result.get(0).getFirstName(), is("Juul"));
        assertThat(result.get(0).getMarkers(), contains("a"));
    }

    /** "First Last" or "First Last^1,2" with markers, "_" for no first name */
    private static Person person(String name) {
        String[] nameAndMarkers = name.split("\\^");
        String[] parts = nameAndMarkers[0].split(" ");
        Person person = new Person();
        if (!parts[0].equals("_")) {
            person.setFirstName(parts[0]);
        }
        person.setLastName(parts[parts.length - 1]);
        if (nameAndMarkers.length > 1) {
            person.setMarkers(new ArrayList<>(Arrays.asList(nameAndMarkers[1].split(","))));
        }
        return person;
    }

    private static List<Person> block(String... names) {
        List<Person> block = new ArrayList<>();
        for (String name : names) {
            block.add(person(name));
        }
        return block;
    }

    @SafeVarargs
    private static List<List<Person>> blocks(List<Person>... blocks) {
        return Arrays.asList(blocks);
    }

    private static List<String> surnames(List<Person> persons) {
        List<String> result = new ArrayList<>();
        for (Person person : persons) {
            result.add(person.getLastName());
        }
        return result;
    }
}
