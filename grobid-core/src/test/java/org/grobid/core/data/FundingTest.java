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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class FundingTest {

    @Test
    public void testAssignIdentifiers_followsDocumentOrder() {
        List<Funding> fundings = List.of(grant("1"), grant("2"), grant("3"));
        Funding.assignIdentifiers(fundings);

        assertEquals(List.of("_funding_1", "_funding_2", "_funding_3"), identifiers(fundings));
    }

    @Test
    public void testAssignIdentifiers_emptyFundingGetsNoGeneratedIdentifier() {
        Funding empty = new Funding();
        empty.setFunder(new Funder("Research Foundation"));
        List<Funding> fundings = List.of(grant("1"), empty, grant("2"));
        Funding.assignIdentifiers(fundings);

        assertFalse(empty.isNonEmptyFunding());
        assertEquals("_funding_1", fundings.get(0).getIdentifier());
        assertEquals("_funding_2", fundings.get(2).getIdentifier());
        assertFalse(empty.getIdentifier().startsWith("_funding_"));
    }

    @Test
    public void testAssignIdentifiers_keepsExplicitIdentifier() {
        Funding explicit = grant("1");
        explicit.setIdentifier("grant-a");
        Funding.assignIdentifiers(List.of(explicit, grant("2")));

        assertEquals("grant-a", explicit.getIdentifier());
    }

    @Test
    public void testAssignIdentifiers_skipsSeveralExplicitIdentifiers() {
        List<Funding> fundings = List.of(grant("1"), grant("2"), grant("3"), grant("4"));
        fundings.get(1).setIdentifier("_funding_2");
        fundings.get(2).setIdentifier("custom");
        Funding.assignIdentifiers(fundings);

        assertEquals(List.of("_funding_1", "_funding_2", "custom", "_funding_3"), identifiers(fundings));
    }

    @Test
    public void testAssignIdentifiers_explicitIdentifierLaterInListIsReserved() {
        List<Funding> fundings = List.of(grant("1"), grant("2"));
        fundings.get(1).setIdentifier("_funding_1");
        Funding.assignIdentifiers(fundings);

        assertEquals(List.of("_funding_2", "_funding_1"), identifiers(fundings));
    }

    @Test
    public void testAssignIdentifiers_isIdempotent() {
        List<Funding> fundings = List.of(grant("1"), grant("2"));
        Funding.assignIdentifiers(fundings);
        List<String> first = identifiers(fundings);
        Funding.assignIdentifiers(fundings);

        assertEquals(first, identifiers(fundings));
    }

    @Test
    public void testAssignIdentifiers_reassignsGrantsMovedFromSeparateDocuments() {
        Funding first = grant("1");
        Funding second = grant("2");
        Funding.assignIdentifiers(List.of(first));
        Funding.assignIdentifiers(List.of(second));
        Funding.assignIdentifiers(List.of(first, second));

        assertEquals(List.of("_funding_1", "_funding_2"), identifiers(List.of(first, second)));
    }

    @Test
    public void testSetIdentifier_replacesGeneratedIdentifier() {
        Funding funding = grant("1");
        Funding.assignIdentifiers(List.of(funding));
        String generated = funding.getIdentifier();

        funding.setIdentifier("grant-a");
        assertEquals("grant-a", funding.getIdentifier());

        funding.setIdentifier(null);
        assertNotEquals(generated, funding.getIdentifier());
    }

    @Test
    public void testAssignIdentifiers_emptyOrNullList() {
        Funding.assignIdentifiers(new ArrayList<>());
        Funding.assignIdentifiers(null);
    }

    private static Funding grant(String number) {
        Funding funding = new Funding();
        funding.setFunder(new Funder("Research Foundation"));
        funding.setGrantNumber(number);
        return funding;
    }

    private static List<String> identifiers(List<Funding> fundings) {
        return fundings.stream().map(Funding::getIdentifier).toList();
    }
}
