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
package org.grobid.core.engines;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.notNullValue;
import static org.hamcrest.CoreMatchers.startsWith;
import static org.hamcrest.MatcherAssert.assertThat;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.SortedSet;

import com.google.common.collect.SortedSetMultimap;
import com.google.common.collect.TreeMultimap;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;
import org.junit.BeforeClass;
import org.junit.Test;

import org.grobid.core.GrobidModels;
import org.grobid.core.analyzers.GrobidAnalyzer;
import org.grobid.core.document.Document;
import org.grobid.core.document.DocumentPiece;
import org.grobid.core.document.DocumentPointer;
import org.grobid.core.document.DocumentSource;
import org.grobid.core.engines.config.GrobidAnalysisConfig;
import org.grobid.core.engines.label.SegmentationLabels;
import org.grobid.core.engines.label.TaggingLabel;
import org.grobid.core.factory.AbstractEngineFactory;
import org.grobid.core.features.FeaturesVectorAffiliationAddress;
import org.grobid.core.features.FeaturesVectorCitation;
import org.grobid.core.features.FeaturesVectorDate;
import org.grobid.core.features.FeaturesVectorFunding;
import org.grobid.core.features.FeaturesVectorName;
import org.grobid.core.features.FeaturesVectorReference;
import org.grobid.core.layout.LayoutToken;
import org.grobid.core.lexicon.Lexicon;
import org.grobid.core.utilities.OffsetPosition;

/**
 * Pins the exact feature strings sent to the sequence labelling models. The models are trained
 * on these strings: a refactoring of the feature generation that changes a single column
 * silently degrades every model that was trained before it.
 *
 * <p>Each test computes the features of a fixed input the way the corresponding parser does and
 * compares them with a file under {@code src/test/resources/org/grobid/core/engines/golden/features}.
 * A file must only change together with a deliberate change of the features (or, for the four
 * layout-based ones, of the pdfalto output or of the lexicons). To rewrite the files after such
 * a change, run this test with the environment variable {@code GROBID_UPDATE_GOLDEN} set and
 * review the diff.
 */
public class FeatureGenerationGoldenTest {

    private static final String GOLDEN_RESOURCES = "golden/features/";
    private static final String GOLDEN_SOURCES = "src/test/resources/org/grobid/core/engines/" + GOLDEN_RESOURCES;

    private static final GrobidAnalyzer analyzer = GrobidAnalyzer.getInstance();
    private static Lexicon lexicon;

    @BeforeClass
    public static void setInitialContext() {
        AbstractEngineFactory.init();
        lexicon = Lexicon.getInstance();
    }

    @Test
    public void addFeaturesName_headerAndCitationAuthorSequences_shouldMatchGolden() throws Exception {
        StringBuilder features = new StringBuilder();
        for (String input : new String[]{
                "John A. Smith 1,* , Maria García-López 2 and Prof. Wei Zhang Jr.",
                "Smith, J. A., García-López, M., van der Berg, P. & O'Neil, K.",
                "DR. ANNA MÜLLER, PhD"
        }) {
            List<LayoutToken> tokens = analyzer.tokenizeWithLayoutToken(input);
            List<OffsetPosition> titlePositions = lexicon.tokenPositionsPersonTitle(tokens);
            List<OffsetPosition> suffixPositions = lexicon.tokenPositionsPersonSuffix(tokens);
            features.append(FeaturesVectorName.addFeaturesName(tokens, null, titlePositions, suffixPositions));
            features.append("\n");
        }
        assertGolden("name.txt", features.toString());
    }

    @Test
    public void addFeaturesDate_severalDateFormats_shouldMatchGolden() throws Exception {
        StringBuilder features = new StringBuilder();
        for (String input : new String[]{
                "10 January 2001",
                "Received: 3rd of March 1999; accepted 12/05/2000",
                "2015-06-30",
                "Sept. 1998"
        }) {
            // same preparation as DateParser.process(List<LayoutToken>)
            List<String> dateBlocks = new ArrayList<>();
            for (LayoutToken token : analyzer.tokenizeWithLayoutToken(input)) {
                if (!" ".equals(token.getText()) && !"\n".equals(token.getText())) {
                    dateBlocks.add(token.getText().replaceAll("[ \n]", "") + " <date>");
                }
            }
            features.append(FeaturesVectorDate.addFeaturesDate(dateBlocks));
            features.append("\n");
        }
        assertGolden("date.txt", features.toString());
    }

    @Test
    public void addFeaturesCitation_references_shouldMatchGolden() throws Exception {
        StringBuilder features = new StringBuilder();
        for (String input : new String[]{
                "Smith J, Doe A. Deep learning for citation parsing. Journal of Machine Learning Research "
                        + "2019;12(3):123-145. doi:10.1000/xyz123",
                "Vaswani, A. et al. (2017). Attention is all you need. In Advances in Neural Information "
                        + "Processing Systems, pp. 5998–6008. Curran Associates, Long Beach, CA. "
                        + "https://arxiv.org/abs/1706.03762",
                "[12] ATLAS Collaboration, Phys. Rev. Lett. 108, 111803 (2012), arXiv:1202.1414."
        }) {
            // same preparation as CitationParser.processingLayoutTokenMultiple
            List<LayoutToken> tokens = analyzer
                    .retokenizeSubdigitsFromLayoutToken(analyzer.tokenizeWithLayoutToken(input));
            features.append(
                    FeaturesVectorCitation.addFeaturesCitation(
                            tokens,
                            null,
                            lexicon.tokenPositionsJournalNames(tokens),
                            lexicon.tokenPositionsAbbrevJournalNames(tokens),
                            lexicon.tokenPositionsConferenceNames(tokens),
                            lexicon.tokenPositionsPublisherNames(tokens),
                            lexicon.tokenPositionsLocationNames(tokens),
                            lexicon.tokenPositionsCollaborationNames(tokens),
                            lexicon.tokenPositionsIdentifierPattern(tokens),
                            lexicon.tokenPositionsUrlPattern(tokens)));
            features.append("\n");
        }
        assertGolden("citation.txt", features.toString());
    }

    @Test
    public void addFeaturesAffiliationAddress_affiliations_shouldMatchGolden() throws Exception {
        StringBuilder features = new StringBuilder();
        for (String input : new String[]{
                "1 Department of Physics, University of Cambridge, JJ Thomson Avenue, Cambridge CB3 0HE, UK",
                "Laboratoire d'Informatique de Paris 6, Sorbonne Université, CNRS, 4 place Jussieu,\n75005 Paris, France",
                "b IBM Research, Yorktown Heights, NY 10598, USA; c Max-Planck-Institut für Physik, München, Germany"
        }) {
            // same preparation as AffiliationAddressParser.processing(String)
            List<LayoutToken> tokens = analyzer.tokenizeWithLayoutToken(input);
            List<String> affiliationBlocks = AffiliationAddressParser.getAffiliationBlocks(tokens);
            List<List<OffsetPosition>> placesPositions = new ArrayList<>();
            List<List<OffsetPosition>> countriesPositions = new ArrayList<>();
            placesPositions.add(lexicon.tokenPositionsLocationNames(tokens));
            countriesPositions.add(lexicon.tokenPositionsCountryNames(tokens));
            List<List<LayoutToken>> allTokens = new ArrayList<>();
            allTokens.add(tokens);
            features.append(
                    FeaturesVectorAffiliationAddress.addFeaturesAffiliationAddress(
                            affiliationBlocks,
                            allTokens,
                            placesPositions,
                            countriesPositions));
            features.append("\n");
        }
        assertGolden("affiliation-address.txt", features.toString());
    }

    @Test
    public void addFeaturesFunding_acknowledgement_shouldMatchGolden() throws Exception {
        List<LayoutToken> tokens = analyzer.tokenizeWithLayoutToken(
                "This work was supported by the National Science Foundation (grant no. 1234567) and the "
                        + "European Research Council under the Horizon 2020 programme (ERC-2015-STG 679345).\n"
                        + "We thank Dr. J. Doe and the CERN computing centre for their help.");
        assertGolden("funding-acknowledgement.txt", FeaturesVectorFunding.addFeatures(tokens, null));
    }

    @Test
    public void addFeaturesPatentReferences_patentText_shouldMatchGolden() throws Exception {
        List<LayoutToken> tokens = analyzer.tokenizeWithLayoutToken(
                "as described in US 5,123,456 A and EP 0 123 456 B1, and in Smith et al., "
                        + "Nature 401 (1999) 123-126, filed on 12 March 2001.");
        // same loop as ReferenceExtractor, without the gazetteer flags
        StringBuilder features = new StringBuilder();
        int position = 0;
        for (LayoutToken token : tokens) {
            String text = token.getText();
            if (text.trim().length() > 0) {
                features.append(
                        FeaturesVectorReference.addFeaturesPatentReferences(
                                new LayoutToken(text),
                                null,
                                tokens.size(),
                                position,
                                false,
                                false,
                                false,
                                false)
                                .printVector());
                features.append("\n");
            }
            position++;
        }
        // one token with every gazetteer flag set
        features.append(
                FeaturesVectorReference.addFeaturesPatentReferences(
                        new LayoutToken("Nature"),
                        null,
                        tokens.size(),
                        0,
                        true,
                        true,
                        true,
                        true)
                        .printVector());
        features.append("\n");
        assertGolden("patent-reference.txt", features.toString());
    }

    @Test
    public void getAllLinesFeatured_samplePdf_shouldMatchGolden() throws Exception {
        DocumentSource source = samplePdf();
        try {
            Document document = tokenizedDocument(source);
            assertGolden("segmentation.txt", new Segmentation().getAllLinesFeatured(document));
        } finally {
            source.close(true, true, true);
        }
    }

    @Test
    public void getAllLinesFeatured_footnotesRefsFlavor_appendsItsFeaturesToTheStandardOnes() throws Exception {
        DocumentSource source = samplePdf();
        try {
            String[] standard = new Segmentation().getAllLinesFeatured(tokenizedDocument(source)).split("\n");
            String[] flavored = new Segmentation(GrobidModels.Flavor.ARTICLE_FOOTNOTES_REFS)
                    .getAllLinesFeatured(tokenizedDocument(source))
                    .split("\n");

            assertThat(flavored.length, is(standard.length));
            for (int i = 0; i < standard.length; i++) {
                // the flavor keeps the standard features and adds nine of its own
                assertThat(flavored[i], startsWith(standard[i] + " "));
                assertThat(flavored[i].split(" ").length, is(standard[i].split(" ").length + 9));
            }
        } finally {
            source.close(true, true, true);
        }
    }

    @Test
    public void getSectionHeaderFeatured_samplePdfAsHeader_shouldMatchGolden() throws Exception {
        DocumentSource source = samplePdf();
        try {
            Document document = tokenizedDocument(source);
            SortedSet<DocumentPiece> parts = wholeDocumentAs(document, SegmentationLabels.HEADER);
            String features = new HeaderParser(GrobidModels.DUMMY)
                    .getSectionHeaderFeatured(document, parts)
                    .getLeft();
            assertGolden("header.txt", features);
        } finally {
            source.close(true, true, true);
        }
    }

    @Test
    public void getBodyTextFeatured_samplePdfAsBody_shouldMatchGolden() throws Exception {
        DocumentSource source = samplePdf();
        try {
            Document document = tokenizedDocument(source);
            SortedSet<DocumentPiece> parts = wholeDocumentAs(document, SegmentationLabels.BODY);
            assertGolden(
                    "fulltext.txt",
                    FullTextParser.getBodyTextFeatured(document, parts).getLeft());
        } finally {
            source.close(true, true, true);
        }
    }

    @Test
    public void getReferencesSectionFeatured_samplePdfAsReferences_shouldMatchGolden() throws Exception {
        DocumentSource source = samplePdf();
        try {
            Document document = tokenizedDocument(source);
            SortedSet<DocumentPiece> parts = wholeDocumentAs(document, SegmentationLabels.REFERENCES);
            assertGolden(
                    "reference-segmenter.txt",
                    ReferenceSegmenterParser.getReferencesSectionFeatured(document, parts)
                            .getLeft());
        } finally {
            source.close(true, true, true);
        }
    }

    private DocumentSource samplePdf() throws Exception {
        return DocumentSource.fromPdf(
                new File(this.getClass().getResource("samplePdf.segmentation.pdf").toURI()));
    }

    private static Document tokenizedDocument(DocumentSource source) {
        Document document = new Document(source);
        document.addTokenizedDocument(GrobidAnalysisConfig.defaultInstance());
        return document;
    }

    /** Labels all the blocks of the document as one zone, without calling the segmentation model. */
    private static SortedSet<DocumentPiece> wholeDocumentAs(Document document, TaggingLabel label) {
        SortedSetMultimap<String, DocumentPiece> labeledBlocks = TreeMultimap.create();
        labeledBlocks.put(
                label.getLabel(),
                new DocumentPiece(
                        new DocumentPointer(document, 0, 0),
                        new DocumentPointer(
                                document,
                                document.getBlocks().size() - 1,
                                document.getTokenizations().size() - 1)));
        document.setLabeledBlocks(labeledBlocks);
        return document.getDocumentPart(label);
    }

    private static void assertGolden(String name, String actual) throws IOException {
        assertThat("no features were produced for " + name, actual, notNullValue());
        if (System.getenv("GROBID_UPDATE_GOLDEN") != null) {
            FileUtils.writeStringToFile(new File(GOLDEN_SOURCES + name), actual, StandardCharsets.UTF_8);
            return;
        }
        try (InputStream stream = FeatureGenerationGoldenTest.class.getResourceAsStream(GOLDEN_RESOURCES + name)) {
            assertThat("missing golden file " + GOLDEN_SOURCES + name, stream, notNullValue());
            assertThat(
                    "features differ from " + GOLDEN_SOURCES + name,
                    actual,
                    is(IOUtils.toString(stream, StandardCharsets.UTF_8)));
        }
    }
}
