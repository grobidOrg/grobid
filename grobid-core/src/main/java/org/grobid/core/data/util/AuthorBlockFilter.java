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
import java.util.List;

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
 * with the name fragments it contains. The rule looks only at the blocks themselves, never at their
 * wording or position.</p>
 * <p>When the author list itself is printed twice (repository cover page, journal first page), only
 * one of the two usually carries the affiliation markers. A re-mention therefore replaces the list,
 * instead of being dropped, when it names at least half of the persons of the list and more of its
 * persons have a marker with a letter or a digit. Symbols alone do not count: they usually mark the
 * corresponding author. A contact or contribution line names too few persons to replace the list.</p>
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
                    completeForenames(block, result);
                    result = new ArrayList<>(block);
                    continue;
                }
                LOGGER.debug("Author block {} dropped: {} of {} persons already listed", k, known, named);
                continue;
            }
            result.addAll(block);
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
        return repeated * 2 >= named;
    }

    private static long countWithAffiliationMarker(List<Person> persons) {
        return persons.stream()
                .filter(person -> StringUtils.isNotBlank(person.getLastName()))
                .filter(
                        person -> CollectionUtils.emptyIfNull(person.getMarkers())
                                .stream()
                                .anyMatch(marker -> marker.chars().anyMatch(Character::isLetterOrDigit)))
                .count();
    }

    /** Gives the persons known only by their initials the forenames that the other list has in full. */
    private static void completeForenames(List<Person> persons, List<Person> others) {
        for (Person person : persons) {
            if (!hasOnlyInitials(person)) {
                continue;
            }
            for (Person other : others) {
                if (StringUtils.isNotBlank(other.getFirstName())
                        && !hasOnlyInitials(other)
                        && Person.isSamePerson(other, person)) {
                    person.setFirstName(other.getFirstName());
                    person.setMiddleName(other.getMiddleName());
                    break;
                }
            }
        }
    }

    private static boolean hasOnlyInitials(Person person) {
        String forenames = StringUtils.defaultString(person.getFirstName())
                + " "
                + StringUtils.defaultString(person.getMiddleName());
        for (String token : forenames.split("[^\\p{L}\\p{M}]+")) {
            if (token.length() > 1) {
                return false;
            }
        }
        return StringUtils.isNotBlank(forenames);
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
