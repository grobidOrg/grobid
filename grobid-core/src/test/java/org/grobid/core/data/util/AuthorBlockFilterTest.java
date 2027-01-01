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
        authors.get(2).addMarker("3");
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
        articleList.get(2).setORCID(ORCID_1);
        List<Person> result = AuthorBlockFilter
                .filter(blocks(block("Eva Gril", "Fabien Spicher"), articleList, block("Jonathan Lenoir")));

        assertThat(surnames(result), contains("Gril", "Spicher", "Lenoir"));
        assertThat(orcids(result), is(Arrays.asList(null, null, ORCID_1)));
    }

    @Test
    public void testMarkersOnlyTakenFromTheAuthorListPrintedAgain() {
        // a contact line
        List<Person> contact = block("Anita Burgun");
        contact.get(0).addMarker("b");
        List<Person> result = AuthorBlockFilter.filter(blocks(block("Emma Priol", "Anita Burgun"), contact));
        assertThat(result.get(1).getMarkers(), is(nullValue()));

        // the symbol of the corresponding author is not an affiliation marker
        List<Person> again = block("Emma Priol", "Anita Burgun", "Anne Tsopra");
        again.get(0).addMarker("*");
        again.get(1).addMarker("2");
        List<Person> authors = block("Emma Priol", "Anita Burgun", "Anne Tsopra^1");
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
    public void testContactLineWithMostAuthorsDoesNotReplaceTheList() {
        List<Person> result = AuthorBlockFilter
                .filter(
                        blocks(
                                block("Shaun Jackman", "Inanc Birol", "Rene Warren"),
                                block("Shaun Jackman^a", "Inanc Birol^b")));

        assertThat(surnames(result), contains("Jackman", "Birol", "Warren"));
    }

    @Test
    public void testRepeatedListReplacesAListReadWithWrongNames() {
        List<Person> result = AuthorBlockFilter.filter(
                blocks(
                        block("Yong Oser", "Gaia Urbinati", "Yu Zhang", "Patrick Remy"),
                        block("Yong Yu^1", "Dorian Oser^2", "Yu Zhang^1", "Patrick Remy^5")));

        assertThat(surnames(result), contains("Yu", "Oser", "Zhang", "Remy"));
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

    @Test
    public void testReplacingListCompletedWithTheReplacedOne() {
        List<Person> coverPage = block("Emma Priol^1", "Anita Burgun", "Anne Tsopra^3");
        coverPage.get(0).setORCID(ORCID_1);
        List<Person> contact = block("Emma Priol");
        contact.get(0).setORCID(ORCID_2);
        List<Person> article = block("E Priol^1", "A Burgun^2", "Anne Tsopra", "Marie Curie^2");
        article.get(1).setORCID(ORCID_3);

        List<Person> result = AuthorBlockFilter.filter(blocks(coverPage, contact, article));

        assertThat(surnames(result), contains("Priol", "Burgun", "Tsopra", "Curie"));
        assertThat(firstNames(result), contains("Emma", "Anita", "Anne", "Marie"));
        // the replaced list comes before the contact line
        assertThat(orcids(result), is(Arrays.asList(ORCID_1, ORCID_3, null, null)));
        assertThat(result.get(2).getMarkers(), contains("3"));
    }

    private static final String ORCID_1 = "0009-0004-0958-6949";
    private static final String ORCID_2 = "0000-0002-8019-6159";
    private static final String ORCID_3 = "0000-0001-6855-4366";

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

    private static List<String> firstNames(List<Person> persons) {
        return persons.stream().map(Person::getFirstName).collect(Collectors.toList());
    }

    private static List<String> orcids(List<Person> persons) {
        return persons.stream().map(Person::getORCID).collect(Collectors.toList());
    }
}
