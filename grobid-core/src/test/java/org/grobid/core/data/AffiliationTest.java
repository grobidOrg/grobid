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

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import org.grobid.core.engines.config.GrobidAnalysisConfig;
import org.grobid.core.engines.label.TaggingLabels;
import org.grobid.core.layout.LayoutToken;
import org.grobid.core.utilities.GrobidProperties;

/**
 * Content handling and TEI serialisation of {@link Affiliation}. The configuration is loaded
 * for the labels of the affiliation model and for the country codes of the lexicon, which
 * {@link Affiliation#toTEI(Affiliation, int)} looks up; no model is involved.
 */
public class AffiliationTest {

    private static Locale defaultLocale;

    @BeforeClass
    public static void setUpClass() {
        GrobidProperties.getInstance();
        // coordinates are formatted with the default locale
        defaultLocale = Locale.getDefault();
        Locale.setDefault(Locale.US);
    }

    @AfterClass
    public static void tearDownClass() {
        Locale.setDefault(defaultLocale);
    }

    // ---------- addInstitution / addDepartment / addLaboratory ----------

    @Test
    public void newAffiliation_shouldHaveNoStructure() {
        Affiliation affiliation = new Affiliation();

        assertThat(affiliation.getInstitutions(), is(nullValue()));
        assertThat(affiliation.getDepartments(), is(nullValue()));
        assertThat(affiliation.getLaboratories(), is(nullValue()));
        assertThat(affiliation.getLayoutTokens(), is(nullValue()));
    }

    @Test
    public void addInstitution_shouldAppendInOrder() {
        Affiliation affiliation = new Affiliation();

        affiliation.addInstitution("University of California");
        affiliation.addInstitution("CNRS");

        assertThat(affiliation.getInstitutions(), contains("University of California", "CNRS"));
        assertThat(affiliation.getDepartments(), is(nullValue()));
        assertThat(affiliation.getLaboratories(), is(nullValue()));
    }

    @Test
    public void addDepartment_shouldAppendInOrder() {
        Affiliation affiliation = new Affiliation();

        affiliation.addDepartment("Department of Physics");
        affiliation.addDepartment("Department of Chemistry");

        assertThat(affiliation.getDepartments(), contains("Department of Physics", "Department of Chemistry"));
        assertThat(affiliation.getInstitutions(), is(nullValue()));
        assertThat(affiliation.getLaboratories(), is(nullValue()));
    }

    @Test
    public void addLaboratory_shouldAppendInOrder() {
        Affiliation affiliation = new Affiliation();

        affiliation.addLaboratory("Laboratoire de Physique Théorique");
        affiliation.addLaboratory("Cavendish Laboratory");

        assertThat(
                affiliation.getLaboratories(),
                contains("Laboratoire de Physique Théorique", "Cavendish Laboratory"));
        assertThat(affiliation.getInstitutions(), is(nullValue()));
        assertThat(affiliation.getDepartments(), is(nullValue()));
    }

    @Test
    public void addInstitution_trailingPunctuation_shouldBeRemoved() {
        Affiliation affiliation = new Affiliation();

        affiliation.addInstitution("University of California, ");
        affiliation.addInstitution("CNRS.");
        affiliation.addInstitution("INRIA -");

        assertThat(affiliation.getInstitutions(), contains("University of California", "CNRS", "INRIA"));
    }

    @Test
    public void addDepartment_trailingPunctuation_shouldBeRemoved() {
        Affiliation affiliation = new Affiliation();

        affiliation.addDepartment("Department of Physics, ");

        assertThat(affiliation.getDepartments(), contains("Department of Physics"));
    }

    @Test
    public void addLaboratory_trailingPunctuation_shouldBeRemoved() {
        Affiliation affiliation = new Affiliation();

        affiliation.addLaboratory("Cavendish Laboratory; ");

        assertThat(affiliation.getLaboratories(), contains("Cavendish Laboratory"));
    }

    @Test
    public void addStructure_danglingStopword_shouldBeRemoved() {
        Affiliation affiliation = new Affiliation();

        affiliation.addInstitution("University of the");
        affiliation.addDepartment("Department of");
        affiliation.addLaboratory("Laboratoire de Physique des");

        assertThat(affiliation.getInstitutions(), contains("University"));
        assertThat(affiliation.getDepartments(), contains("Department"));
        assertThat(affiliation.getLaboratories(), contains("Laboratoire de Physique"));
    }

    @Test
    public void addInstitution_surroundingParentheses_shouldBeRemoved() {
        Affiliation affiliation = new Affiliation();

        affiliation.addInstitution("(CNRS)");

        assertThat(affiliation.getInstitutions(), contains("CNRS"));
    }

    // ---------- extendLastInstitution / extendLastDepartment / extendLastLaboratory ----------

    @Test
    public void extendLastInstitution_noInstitution_shouldAddACleanedOne() {
        Affiliation affiliation = new Affiliation();

        affiliation.extendLastInstitution("University of California, ");

        assertThat(affiliation.getInstitutions(), contains("University of California"));
    }

    @Test
    public void extendLastInstitution_severalInstitutions_shouldAppendToTheLastOneOnly() {
        Affiliation affiliation = new Affiliation();
        affiliation.addInstitution("CNRS");
        affiliation.addInstitution("University of California");

        affiliation.extendLastInstitution(" Berkeley");

        assertThat(affiliation.getInstitutions(), contains("CNRS", "University of California Berkeley"));
    }

    @Test
    public void extendLastInstitution_shouldAppendTheTextAsGiven() {
        Affiliation affiliation = new Affiliation();
        affiliation.addInstitution("Massachusetts Institute");

        affiliation.extendLastInstitution(" of");
        affiliation.extendLastInstitution(" Technology");

        assertThat(affiliation.getInstitutions(), contains("Massachusetts Institute of Technology"));
    }

    @Test
    public void extendLastDepartment_noDepartment_shouldAddACleanedOne() {
        Affiliation affiliation = new Affiliation();

        affiliation.extendLastDepartment("Department of Physics, ");

        assertThat(affiliation.getDepartments(), contains("Department of Physics"));
    }

    @Test
    public void extendLastDepartment_severalDepartments_shouldAppendToTheLastOneOnly() {
        Affiliation affiliation = new Affiliation();
        affiliation.addDepartment("Department of Physics");
        affiliation.addDepartment("Department of Computer");

        affiliation.extendLastDepartment(" Science");

        assertThat(affiliation.getDepartments(), contains("Department of Physics", "Department of Computer Science"));
    }

    @Test
    public void extendLastLaboratory_noLaboratory_shouldAddACleanedOne() {
        Affiliation affiliation = new Affiliation();

        affiliation.extendLastLaboratory("Cavendish Laboratory, ");

        assertThat(affiliation.getLaboratories(), contains("Cavendish Laboratory"));
    }

    @Test
    public void extendLastLaboratory_severalLaboratories_shouldAppendToTheLastOneOnly() {
        Affiliation affiliation = new Affiliation();
        affiliation.addLaboratory("Cavendish Laboratory");
        affiliation.addLaboratory("Laboratoire de Physique");

        affiliation.extendLastLaboratory(" Théorique");

        assertThat(
                affiliation.getLaboratories(),
                contains("Cavendish Laboratory", "Laboratoire de Physique Théorique"));
    }

    // ---------- isNotNull / hasAddress ----------

    @Test
    public void isNotNull_newAffiliation_shouldBeFalse() {
        assertThat(new Affiliation().isNotNull(), is(false));
    }

    @Test
    public void isNotNull_markerOrKeyOnly_shouldBeFalse() {
        Affiliation affiliation = new Affiliation();
        affiliation.setMarker("1");
        affiliation.setKey("aff0");

        assertThat(affiliation.isNotNull(), is(false));
    }

    @Test
    public void isNotNull_anyStructureAddressOrRawString_shouldBeTrue() {
        Affiliation withInstitution = new Affiliation();
        withInstitution.addInstitution("CNRS");
        assertThat(withInstitution.isNotNull(), is(true));

        Affiliation withDepartment = new Affiliation();
        withDepartment.addDepartment("Department of Physics");
        assertThat(withDepartment.isNotNull(), is(true));

        Affiliation withLaboratory = new Affiliation();
        withLaboratory.addLaboratory("Cavendish Laboratory");
        assertThat(withLaboratory.isNotNull(), is(true));

        Affiliation withCountry = new Affiliation();
        withCountry.setCountry("France");
        assertThat(withCountry.isNotNull(), is(true));

        Affiliation withPostCode = new Affiliation();
        withPostCode.setPostCode("75005");
        assertThat(withPostCode.isNotNull(), is(true));

        Affiliation withPostBox = new Affiliation();
        withPostBox.setPostBox("PO Box 12");
        assertThat(withPostBox.isNotNull(), is(true));

        Affiliation withRegion = new Affiliation();
        withRegion.setRegion("CA");
        assertThat(withRegion.isNotNull(), is(true));

        Affiliation withSettlement = new Affiliation();
        withSettlement.setSettlement("Paris");
        assertThat(withSettlement.isNotNull(), is(true));

        Affiliation withAddrLine = new Affiliation();
        withAddrLine.setAddrLine("1 Main Street");
        assertThat(withAddrLine.isNotNull(), is(true));

        Affiliation withAffiliationString = new Affiliation();
        withAffiliationString.setAffiliationString("CNRS");
        assertThat(withAffiliationString.isNotNull(), is(true));

        Affiliation withRawAffiliationString = new Affiliation();
        withRawAffiliationString.setRawAffiliationString("CNRS, Paris");
        assertThat(withRawAffiliationString.isNotNull(), is(true));

        Affiliation withAddressString = new Affiliation();
        withAddressString.setAddressString("Paris, France");
        assertThat(withAddressString.isNotNull(), is(true));
    }

    @Test
    public void hasAddress_noAddressPart_shouldBeFalse() {
        Affiliation affiliation = new Affiliation();
        affiliation.addInstitution("CNRS");
        affiliation.addDepartment("Department of Physics");
        affiliation.setMarker("1");

        assertThat(affiliation.hasAddress(), is(false));
    }

    @Test
    public void hasAddress_anyAddressPart_shouldBeTrue() {
        Affiliation withCountry = new Affiliation();
        withCountry.setCountry("France");
        assertThat(withCountry.hasAddress(), is(true));

        Affiliation withPostCode = new Affiliation();
        withPostCode.setPostCode("75005");
        assertThat(withPostCode.hasAddress(), is(true));

        Affiliation withPostBox = new Affiliation();
        withPostBox.setPostBox("PO Box 12");
        assertThat(withPostBox.hasAddress(), is(true));

        Affiliation withSettlement = new Affiliation();
        withSettlement.setSettlement("Paris");
        assertThat(withSettlement.hasAddress(), is(true));

        Affiliation withAddrLine = new Affiliation();
        withAddrLine.setAddrLine("1 Main Street");
        assertThat(withAddrLine.hasAddress(), is(true));

        Affiliation withRegion = new Affiliation();
        withRegion.setRegion("CA");
        assertThat(withRegion.hasAddress(), is(true));

        Affiliation withAddressString = new Affiliation();
        withAddressString.setAddressString("Paris, France");
        assertThat(withAddressString.hasAddress(), is(true));
    }

    // ---------- setters with cleaning ----------

    @Test
    public void setCountrySettlementRegion_surroundingPunctuation_shouldBeRemoved() {
        Affiliation affiliation = new Affiliation();

        affiliation.setCountry(" (France). ");
        affiliation.setSettlement(", Paris,");
        affiliation.setRegion("[CA]:\n");

        assertThat(affiliation.getCountry(), is("France"));
        assertThat(affiliation.getSettlement(), is("Paris"));
        assertThat(affiliation.getRegion(), is("CA"));
    }

    @Test
    public void setRawAffiliationString_repeatedSpaces_shouldBeMerged() {
        Affiliation affiliation = new Affiliation();

        affiliation.setRawAffiliationString("CNRS,   Paris,  France");

        assertThat(affiliation.getRawAffiliationString(), is("CNRS, Paris, France"));
    }

    // ---------- clean ----------

    @Test
    public void clean_tooShortStructures_shouldBeDropped() {
        Affiliation affiliation = new Affiliation();
        affiliation.setDepartments(new ArrayList<>(Arrays.asList("Department of Physics, ", "ab", "")));
        affiliation.setLaboratories(new ArrayList<>(Arrays.asList("xy", "Cavendish Laboratory.")));
        affiliation.setInstitutions(new ArrayList<>(Arrays.asList("C", "MIT", "University of")));

        affiliation.clean();

        assertThat(affiliation.getDepartments(), contains("Department of Physics"));
        assertThat(affiliation.getLaboratories(), contains("Cavendish Laboratory"));
        assertThat(affiliation.getInstitutions(), contains("MIT", "University"));
    }

    @Test
    public void clean_addressParts_shouldBeCleanedAndTooShortOnesDropped() {
        Affiliation affiliation = new Affiliation();
        affiliation.setCountry("France)");
        affiliation.setPostCode("75005, ");
        affiliation.setPostBox("PO Box 12.");
        affiliation.setRegion("C");
        affiliation.setSettlement("Paris -");
        affiliation.setAddrLine("1 Main Street, ");
        affiliation.setAddressString("x");
        affiliation.setAffiliationString("CNRS, ");

        affiliation.clean();

        assertThat(affiliation.getCountry(), is("France"));
        assertThat(affiliation.getPostCode(), is("75005"));
        assertThat(affiliation.getPostBox(), is("PO Box 12"));
        assertThat(affiliation.getRegion(), is(nullValue()));
        assertThat(affiliation.getSettlement(), is("Paris"));
        assertThat(affiliation.getAddrLine(), is("1 Main Street"));
        assertThat(affiliation.getAddressString(), is(nullValue()));
        assertThat(affiliation.getAffiliationString(), is("CNRS"));
    }

    @Test
    public void clean_marker_shouldLoseItsSpaces() {
        Affiliation affiliation = new Affiliation();
        affiliation.setMarker("a b,");

        affiliation.clean();

        assertThat(affiliation.getMarker(), is("ab"));
    }

    @Test
    public void clean_emptyAffiliation_shouldStayEmpty() {
        Affiliation affiliation = new Affiliation();

        affiliation.clean();

        assertThat(affiliation.isNotNull(), is(false));
        assertThat(affiliation.getMarker(), is(nullValue()));
    }

    // ---------- copy constructor ----------

    @Test
    public void copyConstructor_shouldCopyTheContent() {
        Affiliation affiliation = fullAffiliation();
        affiliation.setAcronym("UN");
        affiliation.setName("University of Nowhere");
        affiliation.setURL("https://www.example.org");
        affiliation.setMarker("1");
        affiliation.setAddressString("1 Main Street, Paris");
        affiliation.setAffiliationString("Department of Physics, University of Nowhere");
        affiliation.setRawAffiliationString("Department of Physics, University of Nowhere, Paris");
        affiliation.setInfrastructure(true);
        affiliation.setLayoutTokens(tokens(10, 20, "CNRS"));

        Affiliation copy = new Affiliation(affiliation);

        assertThat(copy.getAcronym(), is("UN"));
        assertThat(copy.getName(), is("University of Nowhere"));
        assertThat(copy.getURL(), is("https://www.example.org"));
        assertThat(copy.getMarker(), is("1"));
        assertThat(copy.getDepartments(), contains("Department of Physics"));
        assertThat(copy.getLaboratories(), contains("Cavendish Laboratory", "R&D Lab"));
        assertThat(copy.getInstitutions(), contains("University of Nowhere"));
        assertThat(copy.getAddrLine(), is("1 Main Street"));
        assertThat(copy.getPostBox(), is("PO Box 12"));
        assertThat(copy.getPostCode(), is("75005"));
        assertThat(copy.getSettlement(), is("Paris"));
        assertThat(copy.getRegion(), is("Île-de-France"));
        assertThat(copy.getCountry(), is("France"));
        assertThat(copy.getAddressString(), is("1 Main Street, Paris"));
        assertThat(copy.getAffiliationString(), is("Department of Physics, University of Nowhere"));
        assertThat(copy.getRawAffiliationString(), is("Department of Physics, University of Nowhere, Paris"));
        assertThat(copy.isInfrastructure(), is(true));
        assertThat(texts(copy.getLayoutTokens()), contains("CNRS"));
    }

    // ---------- appendLayoutTokens ----------

    @Test
    public void appendLayoutTokens_noTokenYet_shouldStoreTheTokens() {
        Affiliation affiliation = new Affiliation();

        affiliation.appendLayoutTokens(tokens(10, 20, "University", "of", "Nowhere"));

        assertThat(texts(affiliation.getLayoutTokens()), contains("University", "of", "Nowhere"));
    }

    @Test
    public void appendLayoutTokens_severalCalls_shouldKeepTheOrder() {
        Affiliation affiliation = new Affiliation();

        affiliation.appendLayoutTokens(tokens(10, 20, "University", "of"));
        affiliation.appendLayoutTokens(new ArrayList<>());
        affiliation.appendLayoutTokens(tokens(60, 20, "Nowhere"));

        assertThat(texts(affiliation.getLayoutTokens()), contains("University", "of", "Nowhere"));
    }

    @Test
    public void appendLayoutTokens_afterSetLayoutTokens_shouldAppendToThem() {
        Affiliation affiliation = new Affiliation();
        affiliation.setLayoutTokens(tokens(10, 20, "University"));

        affiliation.appendLayoutTokens(tokens(60, 20, "of", "Nowhere"));

        assertThat(texts(affiliation.getLayoutTokens()), contains("University", "of", "Nowhere"));
    }

    // ---------- addLabeledResult ----------

    @Test
    public void addLabeledResult_shouldStoreTheTokensUnderTheLabel() {
        Affiliation affiliation = new Affiliation();

        affiliation
                .addLabeledResult(TaggingLabels.AFFILIATION_INSTITUTION, tokens(10, 20, "University", "of", "Nowhere"));
        affiliation.addLabeledResult(TaggingLabels.AFFILIATION_COUNTRY, tokens(10, 40, "France"));

        assertThat(
                texts(affiliation.getLabeledResult(TaggingLabels.AFFILIATION_INSTITUTION)),
                contains("University", "of", "Nowhere"));
        assertThat(texts(affiliation.getLabeledResult(TaggingLabels.AFFILIATION_COUNTRY)), contains("France"));
        assertThat(affiliation.getLabeledResult(TaggingLabels.AFFILIATION_DEPARTMENT), is(nullValue()));
    }

    @Test
    public void addLabeledResult_sameLabelTwice_shouldAppendTheTokens() {
        Affiliation affiliation = new Affiliation();

        affiliation.addLabeledResult(TaggingLabels.AFFILIATION_INSTITUTION, tokens(10, 20, "University", "of"));
        affiliation.addLabeledResult(TaggingLabels.AFFILIATION_INSTITUTION, tokens(60, 20, "Nowhere"));

        assertThat(
                texts(affiliation.getLabeledResult(TaggingLabels.AFFILIATION_INSTITUTION)),
                contains("University", "of", "Nowhere"));
    }

    @Test
    public void addLabeledResult_noToken_shouldStoreAnEmptyList() {
        Affiliation affiliation = new Affiliation();

        affiliation.addLabeledResult(TaggingLabels.AFFILIATION_MARKER, null);

        assertThat(affiliation.getLabeledResult(TaggingLabels.AFFILIATION_MARKER), is(empty()));
    }

    @Test
    public void addLabeledResult_noTokenThenTokens_shouldStoreTheTokens() {
        Affiliation affiliation = new Affiliation();

        affiliation.addLabeledResult(TaggingLabels.AFFILIATION_MARKER, null);
        affiliation.addLabeledResult(TaggingLabels.AFFILIATION_MARKER, tokens(10, 20, "1"));
        affiliation.addLabeledResult(TaggingLabels.AFFILIATION_MARKER, null);

        assertThat(texts(affiliation.getLabeledResult(TaggingLabels.AFFILIATION_MARKER)), contains("1"));
    }

    // ---------- toTEI ----------

    @Test
    public void toTEI_emptyAffiliation_shouldGiveAnEmptyElement() {
        assertThat(Affiliation.toTEI(new Affiliation(), 0), is("\t<affiliation>\n\t</affiliation>\n"));
    }

    @Test
    public void toTEI_fullAffiliation_shouldSerialiseStructuresThenAddress() {
        String expected = "\t<affiliation key=\"aff0\">\n"
                + "\t\t<orgName type=\"department\">Department of Physics</orgName>\n"
                + "\t\t<orgName type=\"laboratory\" key=\"lab1\">Cavendish Laboratory</orgName>\n"
                + "\t\t<orgName type=\"laboratory\" key=\"lab2\">R&amp;D Lab</orgName>\n"
                + "\t\t<orgName type=\"institution\">University of Nowhere</orgName>\n"
                + "\t\t<address>\n"
                + "\t\t\t<addrLine>1 Main Street</addrLine>\n"
                + "\t\t\t<postBox>PO Box 12</postBox>\n"
                + "\t\t\t<postCode>75005</postCode>\n"
                + "\t\t\t<settlement>Paris</settlement>\n"
                + "\t\t\t<region>Île-de-France</region>\n"
                + "\t\t\t<country key=\"FR\">France</country>\n"
                + "\t\t</address>\n"
                + "\t</affiliation>\n";

        assertThat(Affiliation.toTEI(fullAffiliation(), 0), is(expected));
    }

    @Test
    public void toTEI_indentation_shouldShiftEveryLine() {
        String expected = "\t\t\t<affiliation key=\"aff0\">\n"
                + "\t\t\t\t<orgName type=\"department\">Department of Physics</orgName>\n"
                + "\t\t\t\t<orgName type=\"laboratory\" key=\"lab1\">Cavendish Laboratory</orgName>\n"
                + "\t\t\t\t<orgName type=\"laboratory\" key=\"lab2\">R&amp;D Lab</orgName>\n"
                + "\t\t\t\t<orgName type=\"institution\">University of Nowhere</orgName>\n"
                + "\t\t\t\t<address>\n"
                + "\t\t\t\t\t<addrLine>1 Main Street</addrLine>\n"
                + "\t\t\t\t\t<postBox>PO Box 12</postBox>\n"
                + "\t\t\t\t\t<postCode>75005</postCode>\n"
                + "\t\t\t\t\t<settlement>Paris</settlement>\n"
                + "\t\t\t\t\t<region>Île-de-France</region>\n"
                + "\t\t\t\t\t<country key=\"FR\">France</country>\n"
                + "\t\t\t\t</address>\n"
                + "\t\t\t</affiliation>\n";

        assertThat(Affiliation.toTEI(fullAffiliation(), 2), is(expected));
    }

    @Test
    public void toTEI_severalDepartmentsAndInstitutions_shouldBeNumbered() {
        Affiliation affiliation = new Affiliation();
        affiliation.addDepartment("Department of Physics");
        affiliation.addDepartment("Department of Chemistry");
        affiliation.addLaboratory("Cavendish Laboratory");
        affiliation.addInstitution("University of Nowhere");
        affiliation.addInstitution("CNRS");

        String expected = "\t<affiliation>\n"
                + "\t\t<orgName type=\"department\" key=\"dep1\">Department of Physics</orgName>\n"
                + "\t\t<orgName type=\"department\" key=\"dep2\">Department of Chemistry</orgName>\n"
                + "\t\t<orgName type=\"laboratory\">Cavendish Laboratory</orgName>\n"
                + "\t\t<orgName type=\"institution\" key=\"instit1\">University of Nowhere</orgName>\n"
                + "\t\t<orgName type=\"institution\" key=\"instit2\">CNRS</orgName>\n"
                + "\t</affiliation>\n";

        assertThat(Affiliation.toTEI(affiliation, 0), is(expected));
    }

    @Test
    public void toTEI_countryNotInLexicon_shouldHaveNoKey() {
        Affiliation affiliation = new Affiliation();
        affiliation.setCountry("Wakanda");

        String expected = "\t<affiliation>\n"
                + "\t\t<address>\n"
                + "\t\t\t<country>Wakanda</country>\n"
                + "\t\t</address>\n"
                + "\t</affiliation>\n";

        assertThat(Affiliation.toTEI(affiliation, 0), is(expected));
    }

    @Test
    public void toTEI_markerAndRawStrings_shouldNotBeSerialised() {
        Affiliation affiliation = new Affiliation();
        affiliation.setMarker("1");
        affiliation.setRawAffiliationString("CNRS, Paris");
        affiliation.setAffiliationString("CNRS");
        affiliation.setAddressString("Paris");
        affiliation.addInstitution("CNRS");

        String expected = "\t<affiliation>\n"
                + "\t\t<orgName type=\"institution\">CNRS</orgName>\n"
                + "\t</affiliation>\n";

        assertThat(Affiliation.toTEI(affiliation, 0), is(expected));
    }

    @Test
    public void toTEI_configWithoutCoordinates_shouldGiveTheSameAsNoConfig() {
        Affiliation affiliation = fullAffiliation();
        affiliation.setLayoutTokens(tokens(10, 20, "University", "of", "Nowhere"));

        assertThat(
                Affiliation.toTEI(affiliation, 0, GrobidAnalysisConfig.defaultInstance()),
                is(Affiliation.toTEI(affiliation, 0)));
        assertThat(Affiliation.toTEI(affiliation, 0, null), is(Affiliation.toTEI(affiliation, 0)));
    }

    @Test
    public void toTEI_affiliationCoordinatesRequested_shouldAddTheCoordinatesOfTheTokens() {
        Affiliation affiliation = new Affiliation();
        affiliation.setKey("aff0");
        affiliation.addInstitution("University of Nowhere");
        affiliation.setLayoutTokens(tokens(10, 20, "University", "of", "Nowhere"));
        GrobidAnalysisConfig config = GrobidAnalysisConfig.builder()
                .generateTeiCoordinates(Arrays.asList("affiliation"))
                .build();

        String expected = "\t<affiliation key=\"aff0\" coords=\"1,10.00,20.00,140.00,10.00\">\n"
                + "\t\t<orgName type=\"institution\">University of Nowhere</orgName>\n"
                + "\t</affiliation>\n";

        assertThat(Affiliation.toTEI(affiliation, 0, config), is(expected));
    }

    @Test
    public void toTEI_affiliationCoordinatesRequestedWithoutTokens_shouldHaveNoCoordinates() {
        Affiliation affiliation = new Affiliation();
        affiliation.addInstitution("University of Nowhere");
        GrobidAnalysisConfig config = GrobidAnalysisConfig.builder()
                .generateTeiCoordinates(Arrays.asList("affiliation"))
                .build();

        String expected = "\t<affiliation>\n"
                + "\t\t<orgName type=\"institution\">University of Nowhere</orgName>\n"
                + "\t</affiliation>\n";

        assertThat(Affiliation.toTEI(affiliation, 0, config), is(expected));
    }

    // ---------- toString ----------

    @Test
    public void toString_shouldListTheFields() {
        Affiliation affiliation = new Affiliation();
        affiliation.setKey("aff0");
        affiliation.setMarker("1");
        affiliation.addInstitution("CNRS");
        affiliation.setCountry("France");
        affiliation.setFailAffiliation(false);

        assertThat(
                affiliation.toString(),
                is(
                        "Affiliation[name=<null>,url=<null>,key=aff0,institutions=[CNRS],departments=<null>,"
                                + "laboratories=<null>,country=France,postCode=<null>,postBox=<null>,region=<null>,"
                                + "settlement=<null>,addrLine=<null>,marker=1,addressString=<null>,"
                                + "affiliationString=<null>,rawAffiliationString=<null>,failAffiliation=false,"
                                + "isInfrastructure=false]"));
    }

    // ---------- helpers ----------

    private static Affiliation fullAffiliation() {
        Affiliation affiliation = new Affiliation();
        affiliation.setKey("aff0");
        affiliation.addDepartment("Department of Physics");
        affiliation.addLaboratory("Cavendish Laboratory");
        affiliation.addLaboratory("R&D Lab");
        affiliation.addInstitution("University of Nowhere");
        affiliation.setAddrLine("1 Main Street");
        affiliation.setPostBox("PO Box 12");
        affiliation.setPostCode("75005");
        affiliation.setSettlement("Paris");
        affiliation.setRegion("Île-de-France");
        affiliation.setCountry("France");
        return affiliation;
    }

    /**
     * Build tokens on page 1 and on the same line, each 40 wide and 10 high, with a gap of 10
     * between them, starting at the given position.
     */
    private static List<LayoutToken> tokens(double x, double y, String... words) {
        List<LayoutToken> tokens = new ArrayList<>();
        double currentX = x;
        for (String word : words) {
            LayoutToken token = new LayoutToken(word);
            token.setPage(1);
            token.setX(currentX);
            token.setY(y);
            token.setWidth(40);
            token.setHeight(10);
            tokens.add(token);
            currentX += 50;
        }
        return tokens;
    }

    private static List<String> texts(List<LayoutToken> tokens) {
        return tokens.stream().map(LayoutToken::getText).collect(Collectors.toList());
    }
}
