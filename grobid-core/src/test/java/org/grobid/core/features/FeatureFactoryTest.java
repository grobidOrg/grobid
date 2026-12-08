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
package org.grobid.core.features;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;

import org.junit.BeforeClass;
import org.junit.Test;

import org.grobid.core.lexicon.Lexicon;
import org.grobid.core.utilities.GrobidProperties;

/**
 * The predicates of {@link FeatureFactory} feed the feature vectors of every model: a change
 * in what they return changes the features the models were trained on.
 */
public class FeatureFactoryTest {

    private static FeatureFactory target;

    @BeforeClass
    public static void setInitialContext() {
        GrobidProperties.getInstance();
        Lexicon.getInstance();
        target = FeatureFactory.getInstance();
    }

    @Test
    public void test_first_capital_nullOrEmpty_shouldReturnFalse() {
        assertThat(target.test_first_capital(null), is(false));
        assertThat(target.test_first_capital(""), is(false));
    }

    @Test
    public void test_first_capital_shouldOnlyLookAtTheFirstCharacter() {
        assertThat(target.test_first_capital("Paris"), is(true));
        assertThat(target.test_first_capital("PARIS"), is(true));
        assertThat(target.test_first_capital("Élan"), is(true));
        assertThat(target.test_first_capital("pariS"), is(false));
        assertThat(target.test_first_capital("1A"), is(false));
        assertThat(target.test_first_capital("-A"), is(false));
    }

    @Test
    public void test_all_capital_nullOrEmpty_shouldReturnFalse() {
        assertThat(target.test_all_capital(null), is(false));
        assertThat(target.test_all_capital(""), is(false));
    }

    /** Only a lowercase letter makes the test fail: digits and punctuation alone pass it. */
    @Test
    public void test_all_capital_shouldFailOnlyOnLowercaseLetters() {
        assertThat(target.test_all_capital("NASA"), is(true));
        assertThat(target.test_all_capital("H2O"), is(true));
        assertThat(target.test_all_capital("ÉCOLE"), is(true));
        assertThat(target.test_all_capital("2019"), is(true));
        assertThat(target.test_all_capital("-"), is(true));
        assertThat(target.test_all_capital("NaSA"), is(false));
        assertThat(target.test_all_capital("nasa"), is(false));
    }

    @Test
    public void test_digit_nullOrEmpty_shouldReturnFalse() {
        assertThat(target.test_digit(null), is(false));
        assertThat(target.test_digit(""), is(false));
    }

    @Test
    public void test_digit_shouldReturnTrueWhenAtLeastOneDigit() {
        assertThat(target.test_digit("2019"), is(true));
        assertThat(target.test_digit("H2O"), is(true));
        assertThat(target.test_digit("12-14"), is(true));
        assertThat(target.test_digit("water"), is(false));
        assertThat(target.test_digit("-"), is(false));
    }

    @Test
    public void test_number_nullOrEmpty_shouldReturnFalse() {
        assertThat(target.test_number(null), is(false));
        assertThat(target.test_number(""), is(false));
    }

    @Test
    public void test_number_shouldReturnTrueOnlyWhenAllDigits() {
        assertThat(target.test_number("2019"), is(true));
        assertThat(target.test_number("0"), is(true));
        assertThat(target.test_number("12.5"), is(false));
        assertThat(target.test_number("12-14"), is(false));
        assertThat(target.test_number("H2O"), is(false));
    }

    @Test
    public void test_common_nullOrEmpty_shouldReturnFalse() {
        assertThat(target.test_common(null), is(false));
        assertThat(target.test_common(""), is(false));
    }

    /** The lookup trims and lowercases its input before querying the dictionary. */
    @Test
    public void test_common_shouldIgnoreCaseAndSurroundingSpaces() {
        assertThat(target.test_common("house"), is(true));
        assertThat(target.test_common(" House "), is(true));
        assertThat(target.test_common("HOUSE"), is(true));
        assertThat(target.test_common("xqzvtk"), is(false));
    }

    @Test
    public void test_names_shouldMatchFirstNamesAndLastNames() {
        assertThat(target.test_first_names("John"), is(true));
        assertThat(target.test_last_names("Smith"), is(true));
        assertThat(target.test_names("John"), is(true));
        assertThat(target.test_names("Smith"), is(true));
        assertThat(target.test_names("xqzvtk"), is(false));
        assertThat(target.test_first_names("xqzvtk"), is(false));
        assertThat(target.test_last_names("xqzvtk"), is(false));
    }

    @Test
    public void test_month_shouldIgnoreCase() {
        assertThat(target.test_month("January"), is(true));
        assertThat(target.test_month("JANUARY"), is(true));
        assertThat(target.test_month("dec"), is(true));
        assertThat(target.test_month("Monday"), is(false));
        assertThat(target.test_month(""), is(false));
    }

    /** Country and kind codes are matched as written: lowercase forms are not codes. */
    @Test
    public void test_country_codes_shouldBeCaseSensitive() {
        assertThat(target.test_country_codes("US"), is(true));
        assertThat(target.test_country_codes("EP"), is(true));
        assertThat(target.test_country_codes("WO"), is(true));
        assertThat(target.test_country_codes("us"), is(false));
        assertThat(target.test_country_codes("ZZ"), is(false));
    }

    @Test
    public void test_kind_codes_shouldBeCaseSensitive() {
        assertThat(target.test_kind_codes("A"), is(true));
        assertThat(target.test_kind_codes("U"), is(true));
        assertThat(target.test_kind_codes("a"), is(false));
        assertThat(target.test_kind_codes("A1"), is(false));
        assertThat(target.test_kind_codes("Z"), is(false));
    }

    @Test
    public void test_country_shouldIgnoreCase() {
        assertThat(target.test_country("France"), is(true));
        assertThat(target.test_country("FRANCE"), is(true));
        assertThat(target.test_country("xqzvtk"), is(false));
    }

    @Test
    public void test_city_shouldIgnoreCase() {
        assertThat(target.test_city("Paris"), is(true));
        assertThat(target.test_city("PARIS"), is(true));
        assertThat(target.test_city("xqzvtk"), is(false));
    }

    @Test
    public void getPattern_shouldKeepOnlyAsciiLettersInLowercase() {
        assertThat(target.getPattern("Vol. 12, No. 3"), is("volno"));
        assertThat(target.getPattern("pp. 123-145"), is("pp"));
        assertThat(target.getPattern("2019"), is(""));
        assertThat(target.getPattern(""), is(""));
        // non-ASCII letters are dropped, not transliterated
        assertThat(target.getPattern("Été"), is("t"));
    }
}
