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

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.grobid.core.data.Person;

/**
 * Selects the persons of the header author blocks that form the author list.
 *
 * <p>The HEADER model labels every name list it sees as {@code <author>}, so besides the author
 * list a header can carry later mentions of the same people (contact or correspondence lines,
 * contribution statements, ORCID lists, funding tables) and of other people (funders, editors).
 * Each {@code <author>} cluster is parsed as a separate block. The first block yielding persons is
 * always kept; a later block is a re-mention when at least half of its persons are already in the
 * list (see {@link Person#isSamePerson(Person, Person)}), and is then dropped entirely, together
 * with the name fragments it contains, after completing the authors with what only it has (ORCID,
 * affiliation markers, full forenames...). The rule looks only at the blocks themselves, never at their
 * wording or position.</p>
 * <p>When the author list itself is printed twice (repository cover page, journal first page), only
 * one of the two usually carries the affiliation markers. A re-mention therefore replaces the list,
 * instead of being dropped, when it names at least half of the persons of the list, no fewer persons
 * than the list, and more of its persons have a marker with a letter or a digit. Symbols alone do not
 * count: they usually mark the corresponding author. A contact or contribution line names fewer persons
 * than the list and does not replace it. The replaced list then completes the new one, like any other
 * re-mention.</p>
 * <p>Remaining exact duplicates are handled afterwards by {@link Person#deduplicate(List)}.</p>
 */
public class AuthorBlockFilter {

    private static final Logger LOGGER = LoggerFactory.getLogger(AuthorBlockFilter.class);

    /**
     * @param blocks persons of each author block, in document order
     * @return the persons kept, in document order
     */
    public static List<Person> filter(List<List<Person>> blocks) {
        List<Person> result = new ArrayList<>();
        List<List<Person>> reMentions = new ArrayList<>();
        if (CollectionUtils.isEmpty(blocks)) {
            return result;
        }

        for (int k = 0; k < blocks.size(); k++) {
            List<Person> block = blocks.get(k);
            if (CollectionUtils.isEmpty(block)) {
                continue;
            }
            if (!hasNamedPerson(result)) {
                result.addAll(block);
                continue;
            }
            int named = 0;
            int known = 0;
            for (Person person : block) {
                if (StringUtils.isBlank(person.getLastName())) {
                    continue;
                }
                named++;
                for (Person accepted : result) {
                    if (Person.isSamePerson(accepted, person)) {
                        known++;
                        break;
                    }
                }
            }
            if (named > 0 && known * 2 >= named) {
                if (isBetterMarkedList(result, block)) {
                    LOGGER.debug(
                            "Author block {} replaces the author list: more persons have an affiliation marker",
                            k);
                    // before the other re-mentions: an author list is a better source than a contact line
                    reMentions.add(0, result);
                    result = new ArrayList<>(block);
                    continue;
                }
                LOGGER.debug("Author block {} dropped: {} of {} persons already listed", k, known, named);
                reMentions.add(block);
                continue;
            }
            result.addAll(block);
        }
        // at the end: the list of a cover page can be cut, its last authors are then in a later block
        for (List<Person> reMention : reMentions) {
            completeAuthors(result, reMention);
        }
        return result;
    }

    private static boolean isBetterMarkedList(List<Person> accepted, List<Person> block) {
        if (countWithAffiliationMarker(block) <= countWithAffiliationMarker(accepted)) {
            return false;
        }
        int named = 0;
        int repeated = 0;
        for (Person person : accepted) {
            if (StringUtils.isBlank(person.getLastName())) {
                continue;
            }
            named++;
            if (block.stream().anyMatch(other -> Person.isSamePerson(person, other))) {
                repeated++;
            }
        }
        long namedInBlock = block.stream().filter(person -> StringUtils.isNotBlank(person.getLastName())).count();
        // a list with fewer persons, such as a contact line, would lose authors
        return repeated * 2 >= named && namedInBlock >= named;
    }

    private static long countWithAffiliationMarker(List<Person> persons) {
        return persons.stream()
                .filter(person -> StringUtils.isNotBlank(person.getLastName()))
                .filter(AuthorBlockFilter::hasAffiliationMarker)
                .count();
    }

    /**
     * Completes the authors with what a later mention of them has and they have not, such as the ORCID. A
     * mention that can be of several authors ("J. Wang"), or an author that can be several persons of the
     * block, is ignored.
     *
     * The affiliation markers are only taken from a block that names most of the authors, which is the author
     * list printed again: the marker of a contact line can be for something else.
     */
    private static void completeAuthors(List<Person> authors, List<Person> block) {
        Map<Person, List<Person>> mentionsOfAuthor = new IdentityHashMap<>();
        for (Person mention : block) {
            Person author = onlyAuthorOf(mention, authors);
            if (author != null) {
                mentionsOfAuthor.computeIfAbsent(author, key -> new ArrayList<>()).add(mention);
            }
        }
        boolean isAuthorList = mentionsOfAuthor.size() * 2 > authors.size();
        for (Person author : authors) {
            List<Person> mentions = mentionsOfAuthor.get(author);
            if (mentions == null || !areOnePerson(mentions)) {
                continue;
            }
            for (Person mention : mentions) {
                boolean orcidOfAnother = mention.getORCID() != null
                        && authors.stream()
                                .anyMatch(other -> other != author && mention.getORCID().equals(other.getORCID()));
                if (orcidOfAnother) {
                    mention.clearORCID();
                }
                author.completeWith(mention);
                if (isAuthorList && !hasAffiliationMarker(author) && hasAffiliationMarker(mention)) {
                    mention.getMarkers().forEach(author::addMarker);
                }
            }
        }
    }

    private static boolean areOnePerson(List<Person> mentions) {
        return mentions.stream()
                .allMatch(
                        a -> mentions.stream().allMatch(b -> Person.isSamePerson(a, b) || Person.isSamePerson(b, a)));
    }

    /** True when a marker has a letter or a digit: a symbol alone usually marks the corresponding author. */
    private static boolean hasAffiliationMarker(Person person) {
        return CollectionUtils.emptyIfNull(person.getMarkers())
                .stream()
                .anyMatch(marker -> marker.chars().anyMatch(Character::isLetterOrDigit));
    }

    /** The author with exactly the name of the mention, otherwise with a compatible one; null if not only one. */
    private static Person onlyAuthorOf(Person mention, List<Person> authors) {
        List<Person> candidates = authors.stream()
                .filter(author -> Person.hasSameName(author, mention))
                .collect(Collectors.toList());
        if (candidates.isEmpty()) {
            candidates = authors.stream()
                    .filter(author -> Person.isSamePerson(author, mention))
                    .collect(Collectors.toList());
        }
        return candidates.size() == 1 ? candidates.get(0) : null;
    }

    private static boolean hasNamedPerson(List<Person> persons) {
        for (Person person : persons) {
            if (StringUtils.isNotBlank(person.getLastName())) {
                return true;
            }
        }
        return false;
    }
}
