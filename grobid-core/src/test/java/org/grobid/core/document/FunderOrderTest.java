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
package org.grobid.core.document;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import org.junit.BeforeClass;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import org.grobid.core.data.Funder;
import org.grobid.core.data.Funding;
import org.grobid.core.engines.config.GrobidAnalysisConfig;
import org.grobid.core.utilities.Consolidation;
import org.grobid.core.utilities.GrobidProperties;

public class FunderOrderTest {

    private static final Pattern FUNDER = Pattern.compile(
            "<funder(?: ref=\"([^\"]+)\")?>\\s*<orgName type=\"[a-z]+\">([^<]*)</orgName>(.*?)</funder>",
            Pattern.DOTALL);
    private static final Pattern DOI = Pattern.compile("<idno type=\"DOI\"[^>]*>([^<]+)</idno>");

    @BeforeClass
    public static void setInitialContext() {
        GrobidProperties.getInstance();
    }

    @Test
    public void testFundersFollowFirstOccurrenceAndKeepTheirGrantReferences() {
        Funder alpha = funder("Alpha", 0);
        Funder zeta = funder("Zeta", 1);
        Funding firstAlpha = funding(alpha, "a1");
        Funding secondAlpha = funding(funder("Alpha", 2), "a2");
        Funding firstZeta = funding(zeta, "z1");
        Funding noFunder = funding(null, "unattributed");

        assertEquals(
                List.of("Zeta: #z1", "unknown: #unattributed", "Alpha: #a1 #a2"),
                references(List.of(firstZeta, noFunder, firstAlpha, secondAlpha)));
        assertEquals(
                List.of("Alpha: #a1 #a2", "unknown: #unattributed", "Zeta: #z1"),
                references(List.of(firstAlpha, noFunder, firstZeta, secondAlpha)));
    }

    @Test
    public void testSingleFunder() {
        assertEquals(
                List.of("Alpha: #a1 #a2"),
                references(List.of(funding(funder("Alpha", 0), "a1"), funding(funder("Alpha", 1), "a2"))));
    }

    @Test
    public void testOnlyUnknownFunders() {
        assertEquals(List.of("unknown: #u1 #u2"), references(List.of(funding(null, "u1"), funding(null, "u2"))));
    }

    @Test
    public void testFundersWithoutFullNameFollowFirstOccurrenceAndAreNotMerged() {
        assertEquals(
                List.of("BBB: #b1", "AAA: #a1", "BBB: #b2"),
                references(
                        List.of(
                                funding(abbreviatedFunder("BBB", 1), "b1"),
                                funding(abbreviatedFunder("AAA", 0), "a1"),
                                funding(abbreviatedFunder("BBB", 2), "b2"))));
    }

    @Test
    public void testFullNamesDifferingByCaseOrWhitespaceAreNotMerged() {
        assertEquals(
                List.of("Alpha: #a1 #a4", "alpha: #a2", "Alpha : #a3"),
                references(
                        List.of(
                                funding(funder("Alpha", 3), "a1"),
                                funding(funder("alpha", 2), "a2"),
                                funding(funder("Alpha ", 1), "a3"),
                                funding(funder("Alpha", 0), "a4"))));
    }

    @Test
    public void testManyFundersWithCollidingHashBucketsFollowFirstOccurrence() {
        // four funders share each hash code, and the hash codes run against document order
        int count = 20;
        List<Funding> fundings = IntStream.range(0, count)
                .mapToObj(i -> funding(funder("Funder " + i, (count - 1 - i) / 4), "g" + i))
                .toList();

        assertEquals(
                IntStream.range(0, count).mapToObj(i -> "Funder " + i + ": #g" + i).toList(),
                references(fundings));
    }

    @Test
    public void testEmptyFundingList() {
        assertFalse(header(new ArrayList<>(), GrobidAnalysisConfig.defaultInstance()).contains("<funder"));
    }

    @Test
    public void testConsolidationReceivesFundersInFirstOccurrenceOrder() {
        List<String> consolidated = new ArrayList<>();
        headerWithConsolidation(
                List.of(funding(funder("Zeta", 1), "z1"), funding(funder("Alpha", 0), "a1")),
                consolidated);

        assertEquals(List.of("Zeta", "Alpha"), consolidated);
    }

    @Test
    public void testConsolidatedFunderIsAppliedToTheFunderItWasRequestedFor() {
        List<String> consolidated = new ArrayList<>();
        String header = headerWithConsolidation(
                List.of(funding(funder("Zeta", 1), "z1"), funding(funder("Alpha", 0), "a1")),
                consolidated);

        assertEquals(
                List.of(consolidated.get(0) + ": doi=10.1234/first"),
                FUNDER.matcher(header)
                        .results()
                        .filter(match -> DOI.matcher(match.group(3)).find())
                        .map(
                                match -> match.group(2)
                                        + ": doi="
                                        + DOI.matcher(match.group(3))
                                                .results()
                                                .findFirst()
                                                .orElseThrow()
                                                .group(1))
                        .toList());
    }

    private static String headerWithConsolidation(List<Funding> fundings, List<String> consolidated) {
        Consolidation consolidation = mock(Consolidation.class);
        when(consolidation.consolidateFunders(anyList())).thenAnswer(invocation -> {
            List<Funder> funders = invocation.getArgument(0);
            funders.forEach(funder -> consolidated.add(funder.getFullName()));
            Funder first = new Funder(funders.get(0).getFullName());
            first.setDoi("10.1234/first");
            return Map.of(0, first);
        });

        try (MockedStatic<Consolidation> consolidationMock = Mockito.mockStatic(Consolidation.class)) {
            consolidationMock.when(Consolidation::getInstance).thenReturn(consolidation);
            return header(fundings, GrobidAnalysisConfig.builder().consolidateFunders(2).build());
        }
    }

    private static Funder funder(String name, int hash) {
        Funder funder = hashedFunder(hash);
        funder.setFullName(name);
        return funder;
    }

    private static Funder abbreviatedFunder(String abbreviation, int hash) {
        Funder funder = hashedFunder(hash);
        funder.setAbbreviatedName(abbreviation);
        return funder;
    }

    private static Funder hashedFunder(int hash) {
        return new Funder() {
            @Override
            public int hashCode() {
                return hash;
            }
        };
    }

    private static Funding funding(Funder funder, String id) {
        Funding funding = new Funding();
        funding.setFunder(funder);
        funding.setGrantNumber(id);
        funding.setIdentifier(id);
        return funding;
    }

    private static String header(List<Funding> fundings, GrobidAnalysisConfig config) {
        return new TEIFormatter(new Document(), null)
                .toTEIHeader(null, null, null, null, fundings, config)
                .toString();
    }

    private static List<String> references(List<Funding> fundings) {
        return FUNDER.matcher(header(fundings, GrobidAnalysisConfig.defaultInstance()))
                .results()
                .map(match -> match.group(2) + ": " + match.group(1))
                .toList();
    }
}
