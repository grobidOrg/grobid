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
package org.grobid.trainer.evaluation.utilities;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathFactory;

import org.junit.Before;
import org.junit.Test;
import org.w3c.dom.Document;

import org.grobid.trainer.evaluation.LabelStat;
import org.grobid.trainer.evaluation.Stats;

/**
 * The documents are parsed and the XPath is set up as in {@code EndToEndEvaluation}: a parser that is not
 * namespace-aware, and the "tei" prefix bound in the XPath namespace context.
 */
public class LinkedAffiliationEvaluatorTest {

    private static final String LABEL = LinkedAffiliationEvaluator.AFFILIATION_LINKED_LABEL;

    private static final String NLM = "nlm";
    private static final String TEI = "tei";

    private LinkedAffiliationEvaluator target;
    private Stats strictStats;
    private Stats softStats;
    private Stats levenshteinStats;
    private Stats ratcliffObershelpStats;

    @Before
    public void setUp() {
        target = new LinkedAffiliationEvaluator();
        strictStats = new Stats();
        softStats = new Stats();
        levenshteinStats = new Stats();
        ratcliffObershelpStats = new Stats();
    }

    @Test
    public void evaluate_allAuthorsAndAffiliationsMatching_allObservedOnEveryVariant() throws Exception {
        String gold = nlm(
                nlmAuthor("Smith", "John", "aff1")
                        + nlmAuthor("Doe", "Jane", "aff2")
                        + "<aff id=\"aff1\"><label>1</label><institution>University of Somewhere</institution> "
                        + "<addr-line>Paris</addr-line> <country>France</country></aff>"
                        + "<aff id=\"aff2\"><label>2</label><institution>Other Institute</institution> "
                        + "<addr-line>Berlin</addr-line> <country>Germany</country></aff>");
        String grobid = tei(
                teiAuthor(
                        "John",
                        "Smith",
                        "<affiliation key=\"aff0\"><orgName type=\"institution\">University of Somewhere</orgName>"
                                + "<address><settlement>Paris</settlement><country key=\"FR\">France</country></address>"
                                + "</affiliation>")
                        + teiAuthor(
                                "Jane",
                                "Doe",
                                "<affiliation key=\"aff1\"><orgName type=\"institution\">Other Institute</orgName>"
                                        + "<address><settlement>Berlin</settlement><country key=\"DE\">Germany</country>"
                                        + "</address></affiliation>"));

        int scoredAuthors = evaluate(gold, grobid, NLM);

        assertThat(scoredAuthors, is(2));
        assertCounts("strict", strictStats, 2, 2, 0, 0);
        assertCounts("soft", softStats, 2, 2, 0, 0);
        assertCounts("Levenshtein", levenshteinStats, 2, 2, 0, 0);
        assertCounts("Ratcliff/Obershelp", ratcliffObershelpStats, 2, 2, 0, 0);
    }

    @Test
    public void evaluate_goldAffiliationWithPunctuation_matchesOnEveryVariantButStrict() throws Exception {
        String gold = nlm(
                nlmAuthor("Smith", "John", "aff1")
                        + "<aff id=\"aff1\"><label>1</label>"
                        + "Department of Physics, University of Somewhere, Paris, France</aff>");
        String grobid = tei(
                teiAuthor(
                        "John",
                        "Smith",
                        "<affiliation key=\"aff0\"><orgName type=\"department\">Department of Physics</orgName>"
                                + "<orgName type=\"institution\">University of Somewhere</orgName>"
                                + "<address><settlement>Paris</settlement><country key=\"FR\">France</country></address>"
                                + "</affiliation>"));

        int scoredAuthors = evaluate(gold, grobid, NLM);

        assertThat(scoredAuthors, is(1));
        // the commas of the gold affiliation are kept by the strict variant
        assertCounts("strict", strictStats, 1, 0, 1, 1);
        assertCounts("soft", softStats, 1, 1, 0, 0);
        assertCounts("Levenshtein", levenshteinStats, 1, 1, 0, 0);
        assertCounts("Ratcliff/Obershelp", ratcliffObershelpStats, 1, 1, 0, 0);
    }

    @Test
    public void evaluate_grobidOrganisationContainedInGoldAffiliation_matchesOnEveryVariantButStrict()
            throws Exception {
        String gold = nlm(
                nlmAuthor("Smith", "John", "aff1")
                        + "<aff id=\"aff1\">Department of Physics, University of Somewhere, 75005 Paris, France</aff>");
        String grobid = tei(teiAuthor("John", "Smith", teiAffiliation("University of Somewhere")));

        int scoredAuthors = evaluate(gold, grobid, NLM);

        assertThat(scoredAuthors, is(1));
        assertCounts("strict", strictStats, 1, 0, 1, 1);
        assertCounts("soft", softStats, 1, 1, 0, 0);
        assertCounts("Levenshtein", levenshteinStats, 1, 1, 0, 0);
        assertCounts("Ratcliff/Obershelp", ratcliffObershelpStats, 1, 1, 0, 0);
    }

    @Test
    public void evaluate_shortOrganisationNameContainedInGoldAffiliation_noMatch() throws Exception {
        String gold = nlm(nlmAuthor("Smith", "John", "aff1") + "<aff id=\"aff1\">MIT, USA</aff>");
        String grobid = tei(teiAuthor("John", "Smith", teiAffiliation("MIT")));

        int scoredAuthors = evaluate(gold, grobid, NLM);

        assertThat(scoredAuthors, is(1));
        assertCountsOnEveryVariant(1, 0, 1, 1);
    }

    @Test
    public void evaluate_differentAffiliation_falseNegativeAndFalsePositiveOnEveryVariant() throws Exception {
        String gold = nlm(nlmAuthor("Smith", "John", "aff1") + nlmAff("aff1", "University of Somewhere"));
        String grobid = tei(teiAuthor("John", "Smith", teiAffiliation("Other Institute")));

        int scoredAuthors = evaluate(gold, grobid, NLM);

        assertThat(scoredAuthors, is(1));
        assertCountsOnEveryVariant(1, 0, 1, 1);
    }

    @Test
    public void evaluate_grobidAuthorWithoutAffiliation_falseNegative() throws Exception {
        String gold = nlm(
                nlmAuthor("Smith", "John", "aff1")
                        + nlmAuthor("Doe", "Jane", "aff2")
                        + nlmAff("aff1", "University of Somewhere")
                        + nlmAff("aff2", "Other Institute"));
        String grobid = tei(
                teiAuthor("John", "Smith", teiAffiliation("University of Somewhere")) + teiAuthor("Jane", "Doe", ""));

        int scoredAuthors = evaluate(gold, grobid, NLM);

        assertThat(scoredAuthors, is(2));
        assertCountsOnEveryVariant(2, 1, 1, 0);
    }

    @Test
    public void evaluate_goldAuthorMissingInGrobid_falseNegative() throws Exception {
        String gold = nlm(
                nlmAuthor("Smith", "John", "aff1")
                        + nlmAuthor("Doe", "Jane", "aff2")
                        + nlmAff("aff1", "University of Somewhere")
                        + nlmAff("aff2", "Other Institute"));
        String grobid = tei(teiAuthor("John", "Smith", teiAffiliation("University of Somewhere")));

        int scoredAuthors = evaluate(gold, grobid, NLM);

        assertThat(scoredAuthors, is(2));
        assertCountsOnEveryVariant(2, 1, 1, 0);
    }

    @Test
    public void evaluate_extraGrobidAuthorWithAffiliation_falsePositive() throws Exception {
        String gold = nlm(nlmAuthor("Smith", "John", "aff1") + nlmAff("aff1", "University of Somewhere"));
        String grobid = tei(
                teiAuthor("John", "Smith", teiAffiliation("University of Somewhere"))
                        + teiAuthor(
                                "Jane",
                                "Doe",
                                teiAffiliation("Other Institute") + teiAffiliation("Third Institute")));

        int scoredAuthors = evaluate(gold, grobid, NLM);

        assertThat(scoredAuthors, is(1));
        assertCountsOnEveryVariant(1, 1, 0, 2);
    }

    @Test
    public void evaluate_extraGrobidAuthorWithoutAffiliation_isNotCounted() throws Exception {
        String gold = nlm(nlmAuthor("Smith", "John", "aff1") + nlmAff("aff1", "University of Somewhere"));
        String grobid = tei(
                teiAuthor("John", "Smith", teiAffiliation("University of Somewhere")) + teiAuthor("Jane", "Doe", ""));

        int scoredAuthors = evaluate(gold, grobid, NLM);

        assertThat(scoredAuthors, is(1));
        assertCountsOnEveryVariant(1, 1, 0, 0);
    }

    @Test
    public void evaluate_extraGrobidAffiliationOnAMatchedAuthor_falsePositive() throws Exception {
        String gold = nlm(nlmAuthor("Smith", "John", "aff1") + nlmAff("aff1", "University of Somewhere"));
        String grobid = tei(
                teiAuthor(
                        "John",
                        "Smith",
                        teiAffiliation("Other Institute") + teiAffiliation("University of Somewhere")));

        int scoredAuthors = evaluate(gold, grobid, NLM);

        assertThat(scoredAuthors, is(1));
        assertCountsOnEveryVariant(1, 1, 0, 1);
    }

    @Test
    public void evaluate_authorWithSeveralAffiliationsInOneRid_eachAffiliationIsOneUnit() throws Exception {
        String gold = nlm(
                nlmAuthor("Smith", "John", "aff1 aff2")
                        + nlmAff("aff1", "University of Somewhere")
                        + nlmAff("aff2", "Other Institute"));
        String grobid = tei(
                teiAuthor(
                        "John",
                        "Smith",
                        teiAffiliation("Other Institute") + teiAffiliation("University of Somewhere")));

        int scoredAuthors = evaluate(gold, grobid, NLM);

        assertThat(scoredAuthors, is(1));
        assertCountsOnEveryVariant(2, 2, 0, 0);
    }

    @Test
    public void evaluate_authorWithSeveralAffiliationReferences_eachAffiliationIsOneUnit() throws Exception {
        String gold = nlm(
                "<contrib contrib-type=\"author\"><name><surname>Smith</surname><given-names>John</given-names></name>"
                        + "<xref ref-type=\"aff\" rid=\"aff1\">1</xref><xref ref-type=\"aff\" rid=\"aff2\">2</xref>"
                        + "<xref ref-type=\"corresp\" rid=\"cor1\">*</xref></contrib>"
                        + nlmAff("aff1", "University of Somewhere")
                        + nlmAff("aff2", "Other Institute"));
        String grobid = tei(teiAuthor("John", "Smith", teiAffiliation("University of Somewhere")));

        int scoredAuthors = evaluate(gold, grobid, NLM);

        assertThat(scoredAuthors, is(1));
        assertCountsOnEveryVariant(2, 1, 1, 0);
    }

    @Test
    public void evaluate_goldAffiliationNestedInTheContrib_isUsed() throws Exception {
        String gold = nlm(
                "<contrib contrib-type=\"author\"><name><surname>Smith</surname><given-names>John</given-names></name>"
                        + "<aff><label>a</label>University of Somewhere</aff></contrib>");
        String grobid = tei(teiAuthor("John", "Smith", teiAffiliation("University of Somewhere")));

        int scoredAuthors = evaluate(gold, grobid, NLM);

        assertThat(scoredAuthors, is(1));
        assertCountsOnEveryVariant(1, 1, 0, 0);
    }

    @Test
    public void evaluate_goldAffiliationUnderArticleMeta_isUsed() throws Exception {
        String gold = "<article><front><article-meta>"
                + "<contrib-group>"
                + nlmAuthor("Smith", "John", "aff1")
                + "</contrib-group>"
                + nlmAff("aff1", "University of Somewhere")
                + "</article-meta></front></article>";
        String grobid = tei(teiAuthor("John", "Smith", teiAffiliation("University of Somewhere")));

        int scoredAuthors = evaluate(gold, grobid, NLM);

        assertThat(scoredAuthors, is(1));
        assertCountsOnEveryVariant(1, 1, 0, 0);
    }

    @Test
    public void evaluate_goldAuthorWithoutAffiliationLink_isNotScored() throws Exception {
        String gold = nlm(
                nlmAuthor("Smith", "John", "aff1")
                        + "<contrib contrib-type=\"author\"><name><surname>Doe</surname>"
                        + "<given-names>Jane</given-names></name></contrib>"
                        + nlmAff("aff1", "University of Somewhere"));
        String grobid = tei(
                teiAuthor("John", "Smith", teiAffiliation("University of Somewhere")) + teiAuthor("Jane", "Doe", ""));

        int scoredAuthors = evaluate(gold, grobid, NLM);

        assertThat(scoredAuthors, is(1));
        assertCountsOnEveryVariant(1, 1, 0, 0);
    }

    @Test
    public void evaluate_goldAffiliationReferenceWithoutTarget_authorIsNotScored() throws Exception {
        String gold = nlm(nlmAuthor("Smith", "John", "aff9") + nlmAff("aff1", "University of Somewhere"));
        String grobid = tei(teiAuthor("John", "Smith", ""));

        int scoredAuthors = evaluate(gold, grobid, NLM);

        assertThat(scoredAuthors, is(0));
        assertNothingCounted();
    }

    @Test
    public void evaluate_collaborations_areSkippedOnBothSides() throws Exception {
        String gold = nlm(
                "<contrib contrib-type=\"author\"><collab>The GROBID Collaboration</collab>"
                        + "<xref ref-type=\"aff\" rid=\"aff1\">1</xref></contrib>"
                        + nlmAff("aff1", "University of Somewhere"));
        String grobid = tei(
                teiAuthor(
                        "John",
                        "Smith",
                        "<affiliation><orgName type=\"collaboration\">The GROBID Collaboration</orgName></affiliation>"));

        int scoredAuthors = evaluate(gold, grobid, NLM);

        assertThat(scoredAuthors, is(0));
        assertNothingCounted();
    }

    @Test
    public void evaluate_contributorsThatAreNotAuthors_areIgnored() throws Exception {
        String gold = nlm(
                "<contrib contrib-type=\"editor\"><name><surname>Doe</surname><given-names>Jane</given-names></name>"
                        + "<xref ref-type=\"aff\" rid=\"aff1\">1</xref></contrib>"
                        + nlmAff("aff1", "University of Somewhere"));
        String grobid = tei("");

        int scoredAuthors = evaluate(gold, grobid, NLM);

        assertThat(scoredAuthors, is(0));
        assertNothingCounted();
    }

    @Test
    public void evaluate_noAuthorOnEitherSide_nothingCounted() throws Exception {
        int scoredAuthors = evaluate(nlm(""), tei(""), NLM);

        assertThat(scoredAuthors, is(0));
        assertNothingCounted();
    }

    @Test
    public void evaluate_surnameVariantsInCaseSpacingAndPunctuation_authorsArePaired() throws Exception {
        String[][] goldAndGrobidSurnames = {
                {"O'Neil", "O\u2019Neil"},
                {"Smith-Jones", "Smith Jones"},
                {"SMITH", "Smith"},
                {"de la Cruz", "De La Cruz"},
                {" Smith ", "Smith"},
                {"St. John", "St John"}
        };

        for (String[] surnames : goldAndGrobidSurnames) {
            setUp();
            String gold = nlm(nlmAuthor(surnames[0], "John", "aff1") + nlmAff("aff1", "University of Somewhere"));
            String grobid = tei(teiAuthor("John", surnames[1], teiAffiliation("University of Somewhere")));

            int scoredAuthors = evaluate(gold, grobid, NLM);

            assertThat(surnames[0] + " / " + surnames[1], scoredAuthors, is(1));
            assertCountsOnEveryVariant(1, 1, 0, 0);
        }
    }

    @Test
    public void evaluate_differentSurname_authorsAreNotPaired() throws Exception {
        String gold = nlm(nlmAuthor("Smith", "John", "aff1") + nlmAff("aff1", "University of Somewhere"));
        String grobid = tei(teiAuthor("John", "Smyth", teiAffiliation("University of Somewhere")));

        int scoredAuthors = evaluate(gold, grobid, NLM);

        assertThat(scoredAuthors, is(1));
        assertCountsOnEveryVariant(1, 0, 1, 1);
    }

    @Test
    public void evaluate_forenameVariants_authorsArePairedOnTheSurname() throws Exception {
        String[][] goldAndGrobidForenames = {{"John A.", "J."}, {"John", "Jonathan"}, {"John", ""}, {"", "John"},
                {"John", "Peter"}};

        for (String[] forenames : goldAndGrobidForenames) {
            setUp();
            String gold = nlm(nlmAuthor("Smith", forenames[0], "aff1") + nlmAff("aff1", "University of Somewhere"));
            String grobid = tei(teiAuthor(forenames[1], "Smith", teiAffiliation("University of Somewhere")));

            int scoredAuthors = evaluate(gold, grobid, NLM);

            assertThat(forenames[0] + " / " + forenames[1], scoredAuthors, is(1));
            assertCountsOnEveryVariant(1, 1, 0, 0);
        }
    }

    @Test
    public void evaluate_authorsSharingASurname_arePairedOnTheForenameInitial() throws Exception {
        String gold = nlm(
                nlmAuthor("Zhang", "Wei", "aff1")
                        + nlmAuthor("Zhang", "Li", "aff2")
                        + nlmAff("aff1", "University of Somewhere")
                        + nlmAff("aff2", "Other Institute"));
        // the authors are in the other order in the GROBID result
        String grobid = tei(
                teiAuthor("Li", "Zhang", teiAffiliation("Other Institute"))
                        + teiAuthor("Wei", "Zhang", teiAffiliation("University of Somewhere")));

        int scoredAuthors = evaluate(gold, grobid, NLM);

        assertThat(scoredAuthors, is(2));
        assertCountsOnEveryVariant(2, 2, 0, 0);
    }

    @Test
    public void evaluate_goldSurnameInStringName_isUsed() throws Exception {
        String gold = nlm(
                "<contrib contrib-type=\"author\"><string-name><surname>Smith</surname> "
                        + "<given-names>John</given-names></string-name>"
                        + "<xref ref-type=\"aff\" rid=\"aff1\">1</xref></contrib>"
                        + nlmAff("aff1", "University of Somewhere"));
        String grobid = tei(teiAuthor("John", "Smith", teiAffiliation("University of Somewhere")));

        int scoredAuthors = evaluate(gold, grobid, NLM);

        assertThat(scoredAuthors, is(1));
        assertCountsOnEveryVariant(1, 1, 0, 0);
    }

    @Test
    public void evaluate_goldInTei_authorsAndNestedAffiliationsAreRead() throws Exception {
        String gold = tei(
                teiAuthor("John", "Smith", teiAffiliation("University of Somewhere"))
                        + teiAuthor("Jane", "Doe", teiAffiliation("Other Institute"))
                        + teiAuthor("Jim", "Roe", ""));
        String grobid = tei(
                teiAuthor("John", "Smith", teiAffiliation("University of Somewhere"))
                        + teiAuthor("Jane", "Doe", teiAffiliation("Different Laboratory"))
                        + teiAuthor("Jim", "Roe", ""));

        int scoredAuthors = evaluate(gold, grobid, TEI);

        // the third author has no affiliation in the gold: not scored
        assertThat(scoredAuthors, is(2));
        assertCountsOnEveryVariant(2, 1, 1, 1);
    }

    private int evaluate(String gold, String grobid, String inputType) throws Exception {
        XPath xpath = XPathFactory.newInstance().newXPath();
        Map<String, String> mappings = new HashMap<>();
        mappings.put("tei", "http://www.tei-c.org/ns/1.0");
        xpath.setNamespaceContext(new NamespaceContextMap(mappings));

        return target.evaluate(
                parse(gold),
                parse(grobid),
                inputType,
                xpath,
                strictStats,
                softStats,
                levenshteinStats,
                ratcliffObershelpStats);
    }

    private static Document parse(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setValidating(false);
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    /** A gold JATS/NLM document with the given content of its contrib-group. */
    private static String nlm(String contribGroupContent) {
        return "<article><front><article-meta><contrib-group>"
                + contribGroupContent
                + "</contrib-group></article-meta></front></article>";
    }

    private static String nlmAuthor(String surname, String givenNames, String affiliationIds) {
        return "<contrib contrib-type=\"author\"><name><surname>"
                + surname
                + "</surname>"
                + "<given-names>"
                + givenNames
                + "</given-names></name>"
                + "<xref ref-type=\"aff\" rid=\""
                + affiliationIds
                + "\"/></contrib>";
    }

    private static String nlmAff(String id, String text) {
        return "<aff id=\"" + id + "\"><label>" + id.substring(id.length() - 1) + "</label>" + text + "</aff>";
    }

    /** A TEI document, as produced by GROBID, with the given authors. */
    private static String tei(String authors) {
        return "<TEI xmlns=\"http://www.tei-c.org/ns/1.0\"><teiHeader><fileDesc><sourceDesc><biblStruct><analytic>"
                + authors
                + "</analytic></biblStruct></sourceDesc></fileDesc></teiHeader></TEI>";
    }

    private static String teiAuthor(String forename, String surname, String affiliations) {
        return "<author><persName>"
                + (forename.isEmpty() ? "" : "<forename type=\"first\">" + forename + "</forename>")
                + "<surname>"
                + surname
                + "</surname></persName>"
                + affiliations
                + "</author>";
    }

    private static String teiAffiliation(String institution) {
        return "<affiliation><orgName type=\"institution\">" + institution + "</orgName></affiliation>";
    }

    private void assertCountsOnEveryVariant(int expected, int observed, int falseNegative, int falsePositive) {
        assertCounts("strict", strictStats, expected, observed, falseNegative, falsePositive);
        assertCounts("soft", softStats, expected, observed, falseNegative, falsePositive);
        assertCounts("Levenshtein", levenshteinStats, expected, observed, falseNegative, falsePositive);
        assertCounts("Ratcliff/Obershelp", ratcliffObershelpStats, expected, observed, falseNegative, falsePositive);
    }

    private static void assertCounts(
            String variant,
            Stats stats,
            int expected,
            int observed,
            int falseNegative,
            int falsePositive) {
        LabelStat labelStat = stats.getLabelStat(LABEL);
        assertThat(variant + ": expected", labelStat.getExpected(), is(expected));
        assertThat(variant + ": observed", labelStat.getObserved(), is(observed));
        assertThat(variant + ": false negatives", labelStat.getFalseNegative(), is(falseNegative));
        assertThat(variant + ": false positives", labelStat.getFalsePositive(), is(falsePositive));
    }

    private void assertNothingCounted() {
        assertThat(strictStats.getLabels(), is(empty()));
        assertThat(softStats.getLabels(), is(empty()));
        assertThat(levenshteinStats.getLabels(), is(empty()));
        assertThat(ratcliffObershelpStats.getLabels(), is(empty()));
    }
}
