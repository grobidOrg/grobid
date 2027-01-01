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
import static org.hamcrest.Matchers.nullValue;
import static org.junit.Assert.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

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
    public void testAuthorsCompletedWithTheirReMention() {
        List<Person> authors = block("E. Priol", "Manissa Talmatkadi", "Anita Burgun");
        authors.get(0).addMarker("1");
        authors.get(2).setORCID(ORCID_3);
        List<Person> orcidList = block("Emma Priol", "M. Talmatkadi", "Anita Burgun");
        orcidList.get(0).setORCID(ORCID_1);
        orcidList.get(0).addMarker("a");
        orcidList.get(1).setORCID(ORCID_2);
        orcidList.get(1).addMarker("b");
        orcidList.get(2).setORCID("0000-0002-0000-0009");

        List<Person> result = AuthorBlockFilter.filter(blocks(authors, orcidList));

        assertThat(surnames(result), contains("Priol", "Talmatkadi", "Burgun"));
        // the longer form of the forename, whichever mention has it
        assertThat(firstNames(result), contains("Emma", "Manissa", "Anita"));
        // what an author already has is kept
        assertThat(orcids(result), contains(ORCID_1, ORCID_2, ORCID_3));
        assertThat(result.get(0).getMarkers(), contains("1"));
        assertThat(result.get(1).getMarkers(), contains("b"));
    }

    @Test
    public void testAuthorAddedAfterTheReMentionCompleted() {
        // the list of the cover page is cut ("et al."), its last author is in a later block
        List<Person> articleList = block("Eva Gril", "Fabien Spicher", "Jonathan Lenoir");
        articleList.forEach(author -> author.addMarker("1"));
        List<Person> result = AuthorBlockFilter
                .filter(blocks(block("Eva Gril", "Fabien Spicher"), articleList, block("Jonathan Lenoir")));

        assertThat(surnames(result), contains("Gril", "Spicher", "Lenoir"));
        result.forEach(author -> assertThat(author.getMarkers(), contains("1")));
    }

    @Test
    public void testMarkersOnlyTakenFromTheAuthorListPrintedAgain() {
        // a contact line
        List<Person> contact = block("Anita Burgun");
        contact.get(0).addMarker("b");
        List<Person> result = AuthorBlockFilter.filter(blocks(block("Emma Priol", "Anita Burgun"), contact));
        assertThat(result.get(1).getMarkers(), is(nullValue()));

        // the symbol of the corresponding author is not an affiliation marker
        List<Person> again = block("Emma Priol", "Anita Burgun");
        again.get(0).addMarker("*");
        again.get(1).addMarker("2");
        List<Person> authors = block("Emma Priol", "Anita Burgun");
        authors.get(1).addMarker("*");
        result = AuthorBlockFilter.filter(blocks(authors, again));
        assertThat(result.get(0).getMarkers(), is(nullValue()));
        assertThat(result.get(1).getMarkers(), contains("*", "2"));
    }

    @Test
    public void testAuthorsNotCompletedWithAnAmbiguousReMention() {
        // "J. Wang" can be one or the other author, "Jun Wang" only one of them
        List<Person> mentions = block("J. Wang", "Jun Wang");
        mentions.get(0).setORCID(ORCID_1);
        mentions.get(1).setORCID(ORCID_2);
        List<Person> result = AuthorBlockFilter.filter(blocks(block("Jing Wang", "Jun Wang"), mentions));
        assertThat(orcids(result), is(Arrays.asList(null, ORCID_2)));

        // "J. Wang" is one of two persons of the later list
        mentions = block("Jing Wang", "Jun Wang");
        mentions.get(0).setORCID(ORCID_1);
        mentions.get(1).setORCID(ORCID_2);
        result = AuthorBlockFilter.filter(blocks(block("J. Wang", "Anita Burgun"), mentions));
        assertThat(firstNames(result), contains("J.", "Anita"));
        assertThat(orcids(result), is(Arrays.asList(null, null)));
    }

    @Test
    public void testOrcidOfAnotherAuthorNotCopied() {
        List<Person> authors = block("Emma Priol", "Anita Burgun");
        authors.get(1).setORCID(ORCID_1);
        List<Person> mentions = block("Emma Priol");
        mentions.get(0).setORCID(ORCID_1);

        assertThat(orcids(AuthorBlockFilter.filter(blocks(authors, mentions))), is(Arrays.asList(null, ORCID_1)));
    }

    private static final String ORCID_1 = "0009-0004-0958-6949";
    private static final String ORCID_2 = "0000-0002-8019-6159";
    private static final String ORCID_3 = "0000-0001-6855-4366";

    /** "First Last", "_" for no first name */
    private static Person person(String name) {
        String[] parts = name.split(" ");
        Person person = new Person();
        if (!parts[0].equals("_")) {
            person.setFirstName(parts[0]);
        }
        person.setLastName(parts[parts.length - 1]);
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

    private static List<String> firstNames(List<Person> persons) {
        return persons.stream().map(Person::getFirstName).collect(Collectors.toList());
    }

    private static List<String> orcids(List<Person> persons) {
        return persons.stream().map(Person::getORCID).collect(Collectors.toList());
    }
}
