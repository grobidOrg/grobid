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
package org.grobid.core.data;

import static org.hamcrest.CoreMatchers.*;
import static org.hamcrest.core.IsNull.notNullValue;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class PersonDeduplicationTest {
    Person target;

    @Test
    public void testDeduplication0() {
        // test nothing to deduplicate
        target = new Person();
        target.setFirstName("OJ");
        target.setLastName("Simpson");
        target.normalizeName();
        List<Person> persons = new ArrayList<Person>();
        persons.add(target);
        target.deduplicate(persons);
        assertThat(persons.size(), is(1));
    }

    @Test
    public void testDeduplication1() {
        // test simple deduplication, removal of second
        target = new Person();
        target.setFirstName("OJ");
        target.setLastName("Simpson");
        target.normalizeName();

        Person other = new Person();
        other.setFirstName("O");
        other.setLastName("Simpson");
        other.normalizeName();

        List<Person> persons = new ArrayList<Person>();
        persons.add(target);
        persons.add(other);

        target.deduplicate(persons);
        assertThat(persons.size(), is(1));
        assertThat(persons.get(0).getFirstName(), is("O"));
        assertThat(persons.get(0).getMiddleName(), is("J"));
        assertThat(persons.get(0).getLastName(), is("Simpson"));
    }

    @Test
    public void testDeduplication2() {
        // test simple deduplication, removal of first
        target = new Person();
        target.setFirstName("O");
        target.setLastName("Simpson");
        target.normalizeName();

        Person other = new Person();
        other.setFirstName("O");
        other.setMiddleName("J");
        other.setLastName("Simpson");
        other.normalizeName();

        List<Person> persons = new ArrayList<Person>();
        persons.add(target);
        persons.add(other);

        target.deduplicate(persons);
        assertThat(persons.size(), is(1));
        assertThat(persons.get(0).getFirstName(), is("O"));
        assertThat(persons.get(0).getMiddleName(), is("J"));
        assertThat(persons.get(0).getLastName(), is("Simpson"));
    }

    @Test
    public void testDeduplication3() {
        // test less simple deduplication, keep most detailed firstname
        target = new Person();
        target.setFirstName("O");
        target.setMiddleName("J");
        target.setLastName("Simpson");
        target.normalizeName();

        Person other = new Person();
        other.setFirstName("Orenthal");
        other.setMiddleName("James");
        other.setLastName("Simpson");
        other.normalizeName();

        List<Person> persons = new ArrayList<Person>();
        persons.add(target);
        persons.add(other);

        target.deduplicate(persons);
        assertThat(persons.size(), is(1));
        assertThat(persons.get(0).getFirstName(), is("Orenthal"));
        assertThat(persons.get(0).getMiddleName(), is("James"));
        assertThat(persons.get(0).getLastName(), is("Simpson"));
    }

    @Test
    public void testDeduplication4() {
        // test less simple deduplication, keep most detailed firstname
        target = new Person();
        target.setFirstName("Orenthal");
        target.setMiddleName("J");
        target.setLastName("Simpson");
        target.normalizeName();

        Person other = new Person();
        other.setFirstName("Orenthal");
        other.setMiddleName("James");
        other.setLastName("Simpson");
        other.normalizeName();

        List<Person> persons = new ArrayList<Person>();
        persons.add(target);
        persons.add(other);

        target.deduplicate(persons);
        assertThat(persons.size(), is(1));
        assertThat(persons.get(0).getFirstName(), is("Orenthal"));
        assertThat(persons.get(0).getMiddleName(), is("James"));
        assertThat(persons.get(0).getLastName(), is("Simpson"));
    }

    @Test
    public void testDeduplication5() {
        // test deduplication with more duplicated guys
        target = new Person();
        target.setFirstName("O");
        target.setMiddleName("J");
        target.setLastName("Simpson");
        target.normalizeName();

        Person other = new Person();
        other.setFirstName("Orenthal");
        other.setMiddleName("James");
        other.setLastName("Simpson");
        other.normalizeName();

        Person other2 = new Person();
        other2.setFirstName("Orenthal");
        other2.setLastName("Simpson");
        other2.normalizeName();

        Person other3 = new Person();
        other3.setFirstName("O");
        other3.setLastName("Simpson");
        other3.normalizeName();

        Person other4 = new Person();
        other4.setFirstName("Orenthal");
        other4.setMiddleName("J");
        other4.setLastName("Simpson");
        other4.normalizeName();

        List<Person> persons = new ArrayList<Person>();
        persons.add(target);
        persons.add(other);
        persons.add(other2);
        persons.add(other3);
        persons.add(other4);

        target.deduplicate(persons);
        assertThat(persons.size(), is(1));
        assertThat(persons.get(0).getFirstName(), is("Orenthal"));
        assertThat(persons.get(0).getMiddleName(), is("James"));
        assertThat(persons.get(0).getLastName(), is("Simpson"));
    }

    @Test
    public void testDeduplication6() {
        // test deduplication with affiliation to be kept from other guy
        target = new Person();
        target.setFirstName("O");
        target.setMiddleName("J");
        target.setLastName("Simpson");
        target.normalizeName();

        Person other = new Person();
        other.setFirstName("O");
        other.setLastName("Simpson");
        other.normalizeName();
        Affiliation aff = new Affiliation();
        aff.addInstitution("National Football League");
        other.addAffiliation(aff);

        List<Person> persons = new ArrayList<Person>();
        persons.add(target);
        persons.add(other);

        target.deduplicate(persons);
        assertThat(persons.size(), is(1));
        assertThat(persons.get(0).getFirstName(), is("O"));
        assertThat(persons.get(0).getMiddleName(), is("J"));
        assertThat(persons.get(0).getLastName(), is("Simpson"));
        assertThat(persons.get(0).getAffiliations(), notNullValue());
    }

    @Test
    public void testDeduplication7() {
        // test no deduplication, middlename clashing
        target = new Person();
        target.setFirstName("O");
        target.setMiddleName("J");
        target.setLastName("Simpson");
        target.normalizeName();

        Person other = new Person();
        other.setFirstName("O");
        other.setMiddleName("P");
        other.setLastName("Simpson");
        other.normalizeName();

        List<Person> persons = new ArrayList<Person>();
        persons.add(target);
        persons.add(other);

        target.deduplicate(persons);
        assertThat(persons.size(), is(2));
    }

    @Test
    public void test_phantom_middle_I_from_allcaps_split_dropped() {
        // arXiv 1108.5164 reproduction. Front-of-paper "YI HU" goes through
        // Person.normalizeName() and is split into firstName="Y", middleName="I"
        // (because "YI" is exactly 2 ALLCAPS chars). The back-of-paper "Yi Hu"
        // parses cleanly. Dedup must not preserve the redundant middle "I".
        target = new Person();
        target.setFirstName("YI");
        target.setLastName("Hu");
        target.normalizeName();
        // sanity check the splitting heuristic still fires
        assertThat(target.getFirstName(), is("Y"));
        assertThat(target.getMiddleName(), is("I"));

        Person other = new Person();
        other.setFirstName("Yi");
        other.setLastName("Hu");
        other.normalizeName();
        // "Yi" is mixed case so normalizeName must NOT split it
        assertThat(other.getFirstName(), is("Yi"));
        assertThat(other.getMiddleName(), is(nullValue()));

        List<Person> persons = new ArrayList<Person>();
        persons.add(target);
        persons.add(other);

        target.deduplicate(persons);

        assertThat(persons.size(), is(1));
        assertThat(persons.get(0).getFirstName(), is("Yi"));
        assertThat(persons.get(0).getMiddleName(), is(nullValue()));
        assertThat(persons.get(0).getLastName(), is("Hu"));
    }

    @Test
    public void test_phantom_middle_I_symmetric() {
        // Same scenario, but with the non-split form added first (so it becomes
        // the kept localPerson and the split form is the "other"). The phantom
        // middle still has to be dropped after the merge.
        target = new Person();
        target.setFirstName("Yi");
        target.setLastName("Hu");
        target.normalizeName();

        Person other = new Person();
        other.setFirstName("YI");
        other.setLastName("Hu");
        other.normalizeName();

        List<Person> persons = new ArrayList<Person>();
        persons.add(target);
        persons.add(other);

        target.deduplicate(persons);

        assertThat(persons.size(), is(1));
        assertThat(persons.get(0).getFirstName(), is("Yi"));
        assertThat(persons.get(0).getMiddleName(), is(nullValue()));
        assertThat(persons.get(0).getLastName(), is("Hu"));
    }

    @Test
    public void test_real_middle_initial_preserved_when_no_short_firstname() {
        // Real middle initial must be preserved when neither merging Person has
        // a length-1 firstName (the ALLCAPS-split signature). "John F." Kennedy
        // merging with "John" Kennedy keeps "F".
        target = new Person();
        target.setFirstName("John");
        target.setMiddleName("F");
        target.setLastName("Kennedy");
        target.normalizeName();

        Person other = new Person();
        other.setFirstName("John");
        other.setLastName("Kennedy");
        other.normalizeName();

        List<Person> persons = new ArrayList<Person>();
        persons.add(target);
        persons.add(other);

        target.deduplicate(persons);

        assertThat(persons.size(), is(1));
        assertThat(persons.get(0).getFirstName(), is("John"));
        assertThat(persons.get(0).getMiddleName(), is("F"));
        assertThat(persons.get(0).getLastName(), is("Kennedy"));
    }

    @Test
    public void test_real_middle_initial_preserved_when_firstname_ends_with_initial_letter() {
        // "Anna A. Smith" merged with "A. Smith": the merged firstName "Anna"
        // coincidentally ends with the middle initial "A", but it is a real middle
        // initial on a multi-char first name, so it must be preserved. The phantom
        // guard only applies to a 2-char reconstructed firstName (ALLCAPS split).
        target = new Person();
        target.setFirstName("Anna");
        target.setMiddleName("A");
        target.setLastName("Smith");
        target.normalizeName();

        Person other = new Person();
        other.setFirstName("A");
        other.setLastName("Smith");
        other.normalizeName();

        List<Person> persons = new ArrayList<Person>();
        persons.add(target);
        persons.add(other);

        target.deduplicate(persons);

        assertThat(persons.size(), is(1));
        assertThat(persons.get(0).getMiddleName(), is("A"));
        assertThat(persons.get(0).getLastName(), is("Smith"));
    }

    @Test
    public void test_real_middle_initial_preserved_when_one_short_firstname_does_not_overlap() {
        // anyShortFirstName=true via the J. variant, but the upgraded firstName
        // ("John") does not end with the middle initial ("F"), so the middle
        // must be preserved.
        target = new Person();
        target.setFirstName("J");
        target.setMiddleName("F");
        target.setLastName("Kennedy");
        target.normalizeName();

        Person other = new Person();
        other.setFirstName("John");
        other.setLastName("Kennedy");
        other.normalizeName();

        List<Person> persons = new ArrayList<Person>();
        persons.add(target);
        persons.add(other);

        target.deduplicate(persons);

        assertThat(persons.size(), is(1));
        assertThat(persons.get(0).getFirstName(), is("John"));
        assertThat(persons.get(0).getMiddleName(), is("F"));
        assertThat(persons.get(0).getLastName(), is("Kennedy"));
    }

    @Test
    public void testNoDeduplication_fullFirstNamePrefix() {
        // "Hao" is a prefix of "Haotian" but both are full first names: two different authors
        target = new Person();
        target.setFirstName("Hao");
        target.setLastName("Wang");
        target.normalizeName();

        Person other = new Person();
        other.setFirstName("Haotian");
        other.setLastName("Wang");
        other.normalizeName();

        List<Person> persons = new ArrayList<Person>();
        persons.add(target);
        persons.add(other);

        target.deduplicate(persons);
        assertThat(persons.size(), is(2));
    }

    @Test
    public void testDeduplication_firstNameHyphenAndAccentVariants() {
        // the same first name written with and without hyphen, or with and without accent
        target = new Person();
        target.setFirstName("Zhen-Liang");
        target.setLastName("Ni");
        target.normalizeName();

        Person other = new Person();
        other.setFirstName("Zhenliang");
        other.setLastName("Ni");
        other.normalizeName();

        Person accent = new Person();
        accent.setFirstName("José");
        accent.setLastName("Garcia");
        accent.normalizeName();

        Person noAccent = new Person();
        noAccent.setFirstName("Jose");
        noAccent.setLastName("Garcia");
        noAccent.normalizeName();

        List<Person> persons = new ArrayList<Person>();
        persons.add(target);
        persons.add(other);
        persons.add(accent);
        persons.add(noAccent);

        target.deduplicate(persons);
        assertThat(persons.size(), is(2));
    }

    @Test
    public void testCompleteWith() {
        String orcid = "0000-0002-8019-6159";
        assertEquals("John A", forenamesCompletedWith("John", null, "John", "A"));
        assertEquals("Jean Pierre", forenamesCompletedWith("J", "P", "Jean", "Pierre"));
        // the other form is not longer, loses a part of the name, or has a symbol in it
        assertEquals("John", forenamesCompletedWith("John", null, "J", null));
        assertEquals("J A", forenamesCompletedWith("J", "A", "John", null));
        assertEquals("John A", forenamesCompletedWith("John", "A", "J", "Andrew"));
        assertEquals("Brendan", forenamesCompletedWith("Brendan", null, "Brendan", "@"));

        Person person = new Person();
        person.setTitle("Dr");
        Person other = new Person();
        other.setTitle("Prof");
        other.setSuffix("Jr");
        other.setORCID(orcid);
        person.completeWith(other);
        assertEquals("Dr", person.getTitle());
        assertEquals("Jr", person.getSuffix());
        assertEquals(orcid, person.getORCID());
        person.completeWith(new Person());
        assertEquals(orcid, person.getORCID());
    }

    private static String forenamesCompletedWith(String first, String middle, String otherFirst, String otherMiddle) {
        Person person = new Person();
        person.setFirstName(first);
        person.setMiddleName(middle);
        Person other = new Person();
        other.setFirstName(otherFirst);
        other.setMiddleName(otherMiddle);
        person.completeWith(other);
        return person.getMiddleName() == null ? person.getFirstName()
                : person.getFirstName() + " " + person.getMiddleName();
    }
}
