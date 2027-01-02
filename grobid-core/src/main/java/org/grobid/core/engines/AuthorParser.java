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

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringTokenizer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.grobid.core.GrobidModels;
import org.grobid.core.analyzers.GrobidAnalyzer;
import org.grobid.core.data.Person;
import org.grobid.core.engines.config.DebugCaptureContext;
import org.grobid.core.engines.config.DebugLabelingCollector;
import org.grobid.core.engines.config.GrobidAnalysisConfig;
import org.grobid.core.engines.label.TaggingLabel;
import org.grobid.core.engines.label.TaggingLabels;
import org.grobid.core.engines.tagging.GenericTagger;
import org.grobid.core.engines.tagging.TaggerFactory;
import org.grobid.core.exceptions.GrobidException;
import org.grobid.core.features.FeaturesVectorName;
import org.grobid.core.lang.Language;
import org.grobid.core.layout.BoundingBox;
import org.grobid.core.layout.LayoutToken;
import org.grobid.core.layout.PDFAnnotation;
import org.grobid.core.lexicon.Lexicon;
import org.grobid.core.tokenization.TaggingTokenCluster;
import org.grobid.core.tokenization.TaggingTokenClusteror;
import org.grobid.core.utilities.LayoutTokensUtil;
import org.grobid.core.utilities.OffsetPosition;
import org.grobid.core.utilities.TextUtilities;

public class AuthorParser {
    private static Logger LOGGER = LoggerFactory.getLogger(AuthorParser.class);
    private final GenericTagger namesHeaderParser;
    private final GenericTagger namesCitationParser;

    private static final Pattern ET_AL_PATTERN = Pattern.compile("et\\.? al\\.?");

    private static final Pattern PUNCTUATION = Pattern.compile("[\\s,;.]*");

    /**
     * Splits a raw &lt;marker&gt; cluster string (e.g. "1,2,3*", "1, 2", "**")
     * into individual markers. Alphanumeric runs stay grouped (so "11", "ii" and
     * a mixed marker like "1a" each remain a single marker matching an affiliation
     * marker of the same text); the literal "**" stays grouped (it is
     * conventionally a single corresponding-author marker); other symbols
     * (`*`, `†`, etc.) become individual markers.
     */
    // A marker is a run of identical characters, taken whole: an alphanumeric run
    // ("12", "1a"), a repeated symbol ("*", "**", "§§§§"), or a repeated comma (",,").
    // A single comma separates markers; two or more are a marker in their own right.
    // Runs must not be split: turning "§§§§" into four "§" makes it collide with the
    // distinct affiliation marked "§", which then gets assigned once per character.
    private static final Pattern MARKER_SPLIT_PATTERN = Pattern.compile("[0-9a-zA-Z]+|,{2,}|([^0-9a-zA-Z,\\s])\\1*");

    static List<String> splitMarkers(String markerCluster) {
        List<String> result = new ArrayList<>();
        if (StringUtils.isBlank(markerCluster)) {
            return result;
        }
        Matcher m = MARKER_SPLIT_PATTERN.matcher(markerCluster);
        while (m.find()) {
            result.add(m.group());
        }
        return result;
    }

    public AuthorParser() {
        namesHeaderParser = TaggerFactory.getTagger(GrobidModels.NAMES_HEADER);
        namesCitationParser = TaggerFactory.getTagger(GrobidModels.NAMES_CITATION);
    }

    /**
     * Processing of authors in citations
     */
    public List<Person> processingCitation(String input) throws Exception {
        DebugCaptureContext.warnIfActive(GrobidModels.NAMES_CITATION, "AuthorParser.processingCitation(String)");
        return processingCitation(input, null);
    }

    public List<Person> processingCitation(String input, GrobidAnalysisConfig config) throws Exception {
        if (StringUtils.isEmpty(input)) {
            return null;
        }

        input = input.trim();
        Matcher matcher = ET_AL_PATTERN.matcher(input);
        if (matcher.find()) {
            input = input.substring(0, matcher.start()) + " ";
        }

        // set the language to English for the analyser to avoid any bad surprises
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input, new Language("en", 1.0));
        return processing(tokens, null, false, config);
    }

    public List<Person> processingCitationLayoutTokens(List<LayoutToken> tokens) throws Exception {
        DebugCaptureContext.warnIfActive(
                GrobidModels.NAMES_CITATION,
                "AuthorParser.processingCitationLayoutTokens(List<LayoutToken>)");
        return processingCitationLayoutTokens(tokens, null);
    }

    public List<Person> processingCitationLayoutTokens(
            List<LayoutToken> tokens,
            GrobidAnalysisConfig config) throws Exception {
        if (CollectionUtils.isEmpty(tokens)) {
            return null;
        }
        return processing(tokens, null, false, config);
    }

    /**
     * Processing of authors in authors
     */
    public List<Person> processingHeader(String input) throws Exception {
        DebugCaptureContext.warnIfActive(GrobidModels.NAMES_HEADER, "AuthorParser.processingHeader(String)");
        return processingHeader(input, null);
    }

    public List<Person> processingHeader(String input, GrobidAnalysisConfig config) throws Exception {
        if (StringUtils.isEmpty(input)) {
            return null;
        }

        input = input.trim();
        Matcher matcher = ET_AL_PATTERN.matcher(input);
        if (matcher.find()) {
            input = input.substring(0, matcher.start()) + " ";
        }

        // set the language to English for the analyser to avoid any bad surprises
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input, new Language("en", 1.0));
        return processing(tokens, null, true, config);
    }

    public List<Person> processingHeaderWithLayoutTokens(List<LayoutToken> inputs, List<PDFAnnotation> pdfAnnotations) {
        DebugCaptureContext.warnIfActive(
                GrobidModels.NAMES_HEADER,
                "AuthorParser.processingHeaderWithLayoutTokens(List, List)");
        return processing(inputs, pdfAnnotations, true, null);
    }

    public List<Person> processingHeaderWithLayoutTokens(
            List<LayoutToken> inputs,
            List<PDFAnnotation> pdfAnnotations,
            GrobidAnalysisConfig config) {
        return processing(inputs, pdfAnnotations, true, config);
    }

    /**
     * Copy of the token list where every line break is a space and trailing white space is dropped, so that
     * only the last real token gets LINEEND, as in the training data.
     */
    static List<LayoutToken> withoutLineBreaks(List<LayoutToken> tokens) {
        List<LayoutToken> result = new ArrayList<>(tokens.size());
        for (LayoutToken token : tokens) {
            String text = token.getText();
            if (text != null && (text.equals("\n") || text.equals("\r") || text.equals("\r\n"))) {
                result.add(new LayoutToken(" "));
            } else {
                result.add(token);
            }
        }
        int end = result.size();
        while (end > 0 && StringUtils.isBlank(result.get(end - 1).getText())) {
            end--;
        }
        return new ArrayList<>(result.subList(0, end));
    }

    /**
     * Common processing of authors in header or citation
     *
     * @param tokens list of LayoutToken object to process
     * @param head - if true use the model for header's name, otherwise the model for names in citation
     * @return List of identified Person entities as POJO.
     */
    public List<Person> processing(List<LayoutToken> tokens, List<PDFAnnotation> pdfAnnotations, boolean head) {
        DebugCaptureContext.warnIfActive(
                head ? GrobidModels.NAMES_HEADER : GrobidModels.NAMES_CITATION,
                "AuthorParser.processing(List, List, boolean)");
        return processing(tokens, pdfAnnotations, head, null);
    }

    public List<Person> processing(
            List<LayoutToken> tokens,
            List<PDFAnnotation> pdfAnnotations,
            boolean head,
            GrobidAnalysisConfig config) {
        if (CollectionUtils.isEmpty(tokens)) {
            return null;
        }
        List<Person> fullAuthors = null;
        try {
            // The header name model never sees a line break inside a training sequence (the trainer drops
            // <lb/> and createTraining never writes it), so a runtime line break would give the token before
            // it a LINEEND feature the model only knows as "end of the author list". Compute the features
            // without the line breaks; the tagger output is aligned on the non-space tokens, which are the same.
            List<LayoutToken> featureTokens = head ? withoutLineBreaks(tokens) : tokens;
            List<OffsetPosition> titlePositions = Lexicon.getInstance().tokenPositionsPersonTitle(featureTokens);
            List<OffsetPosition> suffixPositions = Lexicon.getInstance().tokenPositionsPersonSuffix(featureTokens);

            String sequence = FeaturesVectorName.addFeaturesName(
                    featureTokens,
                    null,
                    titlePositions,
                    suffixPositions);
            if (StringUtils.isEmpty(sequence))
                return null;
            GenericTagger tagger = head ? namesHeaderParser : namesCitationParser;
            String res = tagger.label(sequence);
            if (config != null && config.getDebugLabelingCollector() != null) {
                DebugLabelingCollector collector = config.getDebugLabelingCollector();
                collector.record(head ? GrobidModels.NAMES_HEADER : GrobidModels.NAMES_CITATION, res);
            }
            //System.out.println(res);
            TaggingTokenClusteror clusteror = new TaggingTokenClusteror(
                    head ? GrobidModels.NAMES_HEADER : GrobidModels.NAMES_CITATION, res, tokens);
            org.grobid.core.data.Person aut = new Person();
            boolean newMarker = false;
            String currentMarker = null;
            Map<LayoutToken, Person> authorOfToken = new IdentityHashMap<>();
            Set<LayoutToken> nameTokens = Collections.newSetFromMap(new IdentityHashMap<>());
            List<TaggingTokenCluster> clusters = clusteror.cluster();
            for (TaggingTokenCluster cluster : clusters) {
                if (cluster == null) {
                    continue;
                }

                removeTextUnderOrcidIcons(cluster.concatTokens(), pdfAnnotations);

                TaggingLabel clusterLabel = cluster.getTaggingLabel();
                Engine.getCntManager().i(clusterLabel);
                //String clusterContent = LayoutTokensUtil.normalizeText(LayoutTokensUtil.toText(cluster.concatTokens()));
                String clusterContent = StringUtils.normalizeSpace(LayoutTokensUtil.toText(cluster.concatTokens()));
                if (StringUtils.isBlank(clusterContent)) {
                    continue;
                }

                // the author of a marker: the current one or, for a second group of markers, the one before
                Person markedAuthor = aut.notNull() || CollectionUtils.isEmpty(fullAuthors)
                        ? aut
                        : fullAuthors.get(fullAuthors.size() - 1);
                if (clusterLabel.equals(TaggingLabels.NAMES_HEADER_MARKER)) {
                    // a marker introduces a new author, and the marker could be attached to the previous (usual)
                    // or following author (rare)
                    currentMarker = clusterContent;
                    newMarker = true;
                    // Marker clusters can carry several distinct markers in one
                    // run (e.g. "1, 2, 3*"); split into individual markers so
                    // each can be matched independently against affiliation
                    // markers downstream.
                    List<String> individualMarkers = splitMarkers(currentMarker);
                    boolean markerAssigned = false;
                    if (aut.notNull()) {
                        if (fullAuthors == null) {
                            fullAuthors = new ArrayList<Person>();
                        }
                        for (String m : individualMarkers) {
                            aut.addMarker(m);
                        }
                        markerAssigned = true;

                        if (!fullAuthors.contains(aut)) {
                            fullAuthors.add(aut);
                            aut = new Person();
                        }
                    }
                    if (!markerAssigned) {
                        for (String m : individualMarkers) {
                            aut.addMarker(m);
                        }
                    }
                } else if (clusterLabel.equals(TaggingLabels.NAMES_HEADER_TITLE) ||
                        clusterLabel.equals(TaggingLabels.NAMES_CITATION_TITLE)) {
                    if (newMarker) {
                        aut.setTitle(clusterContent);
                        newMarker = false;
                    } else if (aut.getTitle() != null) {
                        if (aut.notNull()) {
                            if (fullAuthors == null)
                                fullAuthors = new ArrayList<Person>();
                            fullAuthors.add(aut);
                        }
                        aut = new Person();
                        aut.setTitle(clusterContent);
                    } else {
                        aut.setTitle(clusterContent);
                    }
                    aut.appendLayoutTokens(cluster.concatTokens());
                } else if (clusterLabel.equals(TaggingLabels.NAMES_HEADER_FORENAME) ||
                        clusterLabel.equals(TaggingLabels.NAMES_CITATION_FORENAME)) {
                    if (newMarker) {
                        aut.setFirstName(clusterContent);
                        newMarker = false;
                    } else if (aut.getFirstName() != null) {
                        // new author
                        if (aut.notNull()) {
                            if (fullAuthors == null)
                                fullAuthors = new ArrayList<Person>();
                            fullAuthors.add(aut);
                        }
                        aut = new Person();
                        aut.setFirstName(clusterContent);
                    } else {
                        aut.setFirstName(clusterContent);
                    }
                    aut.appendLayoutTokens(cluster.concatTokens());
                } else if (clusterLabel.equals(TaggingLabels.NAMES_HEADER_MIDDLENAME) ||
                        clusterLabel.equals(TaggingLabels.NAMES_CITATION_MIDDLENAME)) {
                    if (newMarker) {
                        aut.setMiddleName(clusterContent);
                        newMarker = false;
                    } else if (aut.getMiddleName() != null) {
                        aut.setMiddleName(aut.getMiddleName() + " " + clusterContent);
                    } else {
                        aut.setMiddleName(clusterContent);
                    }
                    aut.appendLayoutTokens(cluster.concatTokens());
                } else if (clusterLabel.equals(TaggingLabels.NAMES_HEADER_SURNAME) ||
                        clusterLabel.equals(TaggingLabels.NAMES_CITATION_SURNAME)) {
                    if (newMarker) {
                        aut.setLastName(clusterContent);
                        newMarker = false;
                    } else if (aut.getLastName() != null) {
                        // new author
                        if (aut.notNull()) {
                            if (fullAuthors == null)
                                fullAuthors = new ArrayList<Person>();
                            fullAuthors.add(aut);
                        }
                        aut = new Person();
                        aut.setLastName(clusterContent);
                    } else {
                        aut.setLastName(clusterContent);
                    }
                    aut.appendLayoutTokens(cluster.concatTokens());
                } else if (clusterLabel.equals(TaggingLabels.NAMES_HEADER_SUFFIX) ||
                        clusterLabel.equals(TaggingLabels.NAMES_CITATION_SUFFIX)) {
                    /*if (newMarker) {
                        aut.setSuffix(clusterContent);
                        newMarker = false;
                    } else*/
                    if (aut.getSuffix() != null) {
                        aut.setSuffix(aut.getSuffix() + " " + clusterContent);
                    } else {
                        aut.setSuffix(clusterContent);
                    }
                    aut.appendLayoutTokens(cluster.concatTokens());
                }

                if (clusterLabel.equals(TaggingLabels.NAMES_HEADER_MARKER)) {
                    cluster.concatTokens().forEach(token -> authorOfToken.put(token, markedAuthor));
                } else if (!TaggingLabels.OTHER_LABEL.equals(clusterLabel.getLabel())) {
                    for (LayoutToken token : cluster.concatTokens()) {
                        authorOfToken.put(token, aut);
                        nameTokens.add(token);
                    }
                }
            }
            assignOrcids(tokens, authorOfToken, nameTokens, pdfAnnotations);

            // add last built author
            if (aut.notNull()) {
                if (fullAuthors == null) {
                    fullAuthors = new ArrayList<Person>();
                }
                fullAuthors.add(aut);
            }

            // some more person name normalisation
            if (fullAuthors != null) {
                for (Person author : fullAuthors) {
                    author.normalizeName();
                }
            }

        } catch (Exception e) {
            throw new GrobidException("An exception occurred while running Grobid.", e);
        }
        return fullAuthors;
    }

    /**
     * Remove the end of the tokens that is under an ORCID icon: the icon after a name can be drawn with
     * characters, which are then glued to the name.
     *
     * The link of the icon can be taller than its line and touch the names of the line above or below, and
     * it can touch the beginning of the next name: these tokens are not changed.
     */
    static void removeTextUnderOrcidIcons(List<LayoutToken> tokens, List<PDFAnnotation> pdfAnnotations) {
        if (pdfAnnotations == null || tokens == null) {
            return;
        }
        List<BoundingBox> links = joinedOrcidLinks(pdfAnnotations);
        for (LayoutToken token : tokens) {
            BoundingBox tokenBox = BoundingBox.fromLayoutToken(token);
            int textLength = token.getText().length();
            // the same icon can have several links: the text is cut once
            int charsKept = textLength;
            for (BoundingBox icon : links) {
                if (icon.getPage() != token.getPage()
                        || !onSameLine(icon, tokenBox)
                        || tokenBox.getX() >= icon.getX()) {
                    continue;
                }
                double widthCovered = Math.min(tokenBox.getX2(), icon.getX2()) - icon.getX();
                int charsCovered = (int) (widthCovered * textLength / token.getWidth() + 0.5);
                if (charsCovered > 0 && charsCovered < textLength) {
                    charsKept = Math.min(charsKept, textLength - charsCovered);
                }
            }
            String textKept = token.getText().substring(0, charsKept);
            if (charsKept < textLength && StringUtils.isNotBlank(textKept)) {
                token.setText(textKept);
            }
        }
    }

    /**
     * The boxes of the ORCID links, where the boxes of the same ORCID that touch each other on a line are
     * one box: the link on a name can be made of several pieces, which start in the middle of its words.
     */
    private static List<BoundingBox> joinedOrcidLinks(List<PDFAnnotation> pdfAnnotations) {
        Map<String, List<BoundingBox>> linksOfOrcid = new LinkedHashMap<>();
        for (PDFAnnotation annotation : pdfAnnotations) {
            String orcid = orcidOf(annotation);
            if (orcid == null) {
                continue;
            }
            List<BoundingBox> links = linksOfOrcid.computeIfAbsent(orcid, key -> new ArrayList<>());
            for (BoundingBox box : CollectionUtils.emptyIfNull(annotation.getBoundingBoxes())) {
                BoundingBox joined = BoundingBox
                        .fromPointAndDimensions(
                                annotation.getPageNumber(),
                                box.getX(),
                                box.getY(),
                                box.getWidth(),
                                box.getHeight());
                for (Iterator<BoundingBox> others = links.iterator(); others.hasNext();) {
                    BoundingBox other = others.next();
                    if (other.getPage() == joined.getPage()
                            && onSameLine(other, joined)
                            && other.getX() <= joined.getX2()
                            && joined.getX() <= other.getX2()) {
                        joined = joined.boundBox(other);
                        others.remove();
                    }
                }
                links.add(joined);
            }
        }
        return linksOfOrcid.values().stream().flatMap(List::stream).collect(Collectors.toList());
    }

    /**
     * Give each ORCID icon to the author printed just before it on the same line, when this author has no
     * ORCID yet. Only punctuation can stand between the author and the icon. What the icon touches does not
     * tell its author: it often touches the comma or the name that follows, or nothing at all.
     *
     * Some journals print the icon before the name: the icons go to the author that follows when most of
     * them are closer to it. A link that covers a name is for this name.
     *
     * @param tokens all the tokens of the author block
     * @param authorOfToken the author of each token of a name or of a marker
     * @param nameTokens the tokens of authorOfToken that belong to a name
     */
    static void assignOrcids(
            List<LayoutToken> tokens,
            Map<LayoutToken, Person> authorOfToken,
            Set<LayoutToken> nameTokens,
            List<PDFAnnotation> pdfAnnotations) {
        if (pdfAnnotations == null) {
            return;
        }
        List<OrcidIcon> icons = new ArrayList<>();
        for (PDFAnnotation pdfAnnotation : pdfAnnotations) {
            String orcid = orcidOf(pdfAnnotation);
            if (orcid != null && pdfAnnotation.getBoundingBoxes() != null) {
                for (BoundingBox box : pdfAnnotation.getBoundingBoxes()) {
                    icons.add(new OrcidIcon(orcid, box, pdfAnnotation.getPageNumber(), tokens, nameTokens));
                }
            }
        }
        long closerToNextName = icons.stream().filter(OrcidIcon::isCloserToNextName).count();
        long closerToTokenBefore = icons.stream().filter(OrcidIcon::isCloserToTokenBefore).count();
        boolean iconsBeforeNames = closerToNextName > closerToTokenBefore;

        Set<String> usedOrcids = new HashSet<>();
        for (OrcidIcon icon : icons) {
            LayoutToken token = icon.coveredName != null ? icon.coveredName
                    : iconsBeforeNames ? icon.next
                    : icon.before;
            Person author = authorOfToken.get(token);
            if (author != null && author.getORCID() == null && usedOrcids.add(icon.orcid)) {
                author.setORCID(icon.orcid);
            }
        }
    }

    /**
     * The annotations for one of the author blocks of a header: each ORCID link is only for the block that
     * has the closest token on the line of the link. Authors printed side by side are often separate blocks,
     * and a block does not know that a link further on its line is for the author of another one.
     */
    static List<PDFAnnotation> annotationsOfBlock(
            List<LayoutToken> block,
            List<List<LayoutToken>> allBlocks,
            List<PDFAnnotation> pdfAnnotations) {
        if (pdfAnnotations == null || allBlocks.size() < 2) {
            return pdfAnnotations;
        }
        List<PDFAnnotation> result = new ArrayList<>();
        for (PDFAnnotation annotation : pdfAnnotations) {
            if (orcidOf(annotation) == null || block == closestBlock(annotation, allBlocks)) {
                result.add(annotation);
            }
        }
        return result;
    }

    private static List<LayoutToken> closestBlock(PDFAnnotation annotation, List<List<LayoutToken>> blocks) {
        List<LayoutToken> closest = null;
        double closestDistance = Double.MAX_VALUE;
        for (List<LayoutToken> block : blocks) {
            for (LayoutToken token : block) {
                if (token.getPage() != annotation.getPageNumber() || StringUtils.isBlank(token.getText())) {
                    continue;
                }
                BoundingBox box = BoundingBox.fromLayoutToken(token);
                for (BoundingBox link : CollectionUtils.emptyIfNull(annotation.getBoundingBoxes())) {
                    // negative when they overlap
                    double distance = Math.max(box.getX() - link.getX2(), link.getX() - box.getX2());
                    if (onSameLine(link, box) && distance < closestDistance) {
                        closest = block;
                        closestDistance = distance;
                    }
                }
            }
        }
        return closest;
    }

    /** The link of an ORCID icon and the tokens around it on its line, punctuation and spaces apart. */
    private static class OrcidIcon {
        private final String orcid;
        // first token of a name that is entirely under the link
        private LayoutToken coveredName;
        // the link is on a text, such as the ORCID itself written after the name, and not on an icon, which is
        // about as wide as high. The text is often not in the author block.
        private final boolean onText;
        // the last token that starts before the link, and the first one after
        private LayoutToken before;
        private LayoutToken next;
        private final boolean nextIsName;
        private final double distanceBefore;
        private final double distanceNext;

        OrcidIcon(String orcid, BoundingBox icon, int page, List<LayoutToken> tokens, Set<LayoutToken> nameTokens) {
            this.orcid = orcid;
            for (LayoutToken token : tokens) {
                BoundingBox box = BoundingBox.fromLayoutToken(token);
                if (token.getPage() != page
                        || !onSameLine(icon, box)
                        || PUNCTUATION.matcher(token.getText()).matches()) {
                    continue;
                }
                if (box.getX() < icon.getX()) {
                    if (before == null || box.getX() > before.getX()) {
                        before = token;
                    }
                } else if (box.getX2() > icon.getX2()) {
                    if (next == null || box.getX() < next.getX()) {
                        next = token;
                    }
                } else if (coveredName == null && nameTokens.contains(token)) {
                    coveredName = token;
                }
            }
            onText = coveredName != null || icon.getWidth() > 2 * icon.getHeight();
            nextIsName = next != null && nameTokens.contains(next);
            distanceBefore = before == null ? Double.MAX_VALUE : icon.getX() - before.getX() - before.getWidth();
            distanceNext = next == null ? Double.MAX_VALUE : next.getX() - icon.getX2();
        }

        boolean isCloserToNextName() {
            return !onText && nextIsName && distanceNext < distanceBefore;
        }

        boolean isCloserToTokenBefore() {
            return !onText && before != null && !isCloserToNextName();
        }
    }

    /** True when the middle of the height of one box is between the top and the bottom of the other. */
    private static boolean onSameLine(BoundingBox a, BoundingBox b) {
        double middleA = (a.getY() + a.getY2()) / 2;
        double middleB = (b.getY() + b.getY2()) / 2;
        return (b.getY() <= middleA && middleA <= b.getY2()) || (a.getY() <= middleB && middleB <= a.getY2());
    }

    /** The ORCID of a link to orcid.org, or null. */
    private static String orcidOf(PDFAnnotation annotation) {
        if (StringUtils.isBlank(annotation.getDestination())) {
            return null;
        }
        Matcher matcher = TextUtilities.ORCIDPattern.matcher(annotation.getDestination());
        return matcher.find()
                ? String.join("-", matcher.group(1), matcher.group(2), matcher.group(3), matcher.group(4))
                : null;
    }

    private boolean nameLabel(String label) {
        return label.endsWith("<surname>") || label.endsWith("<forename>") || label.endsWith("<middlename>");
    }

    /**
     * Extract results from a list of name strings in the training format without any string modification.
     *
     * @param input - the sequence of author names to be processed as a string.
     * @param head - if true use the model for header's name, otherwise the model for names in citation
     * @return the pseudo-TEI training data
     */
    public StringBuilder trainingExtraction(
            String input,
            boolean head) {
        if (StringUtils.isEmpty(input))
            return null;
        // force analyser with English, to avoid bad surprise
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input, new Language("en", 1.0));
        StringBuilder buffer = new StringBuilder();
        try {
            if (CollectionUtils.isEmpty(tokens)) {
                return null;
            }

            List<OffsetPosition> titlePositions = Lexicon.getInstance().tokenPositionsPersonTitle(tokens);
            List<OffsetPosition> suffixPositions = Lexicon.getInstance().tokenPositionsPersonSuffix(tokens);

            String sequence = FeaturesVectorName.addFeaturesName(tokens, null, titlePositions, suffixPositions);
            if (StringUtils.isEmpty(sequence))
                return null;
            GenericTagger tagger = head ? namesHeaderParser : namesCitationParser;
            String res = tagger.label(sequence);

            // extract results from the processed file
            StringTokenizer st2 = new StringTokenizer(res, "\n");
            String lastTag = null;
            boolean start = true;
            boolean hasMarker = false;
            boolean hasSurname = false;
            boolean hasForename = false;
            boolean tagClosed;
            int q = 0;
            boolean addSpace;
            String lastTag0;
            String currentTag0;
            while (st2.hasMoreTokens()) {
                String line = st2.nextToken();
                addSpace = false;
                if ((line.trim().length() == 0)) {
                    // new author
                    if (head)
                        buffer.append("/t<author>\n");
                    else {
                        //buffer.append("<author>");
                    }
                    continue;
                } else {
                    String theTok = tokens.get(q).getText();
                    while (theTok.equals(" ") || theTok.equals("\n")) {
                        addSpace = true;
                        q++;
                        theTok = tokens.get(q).getText();
                    }
                    q++;
                }

                StringTokenizer st3 = new StringTokenizer(line, "\t");
                int ll = st3.countTokens();
                int i = 0;
                String s1 = null;
                String s2 = null;
                boolean newLine = false;
                List<String> localFeatures = new ArrayList<String>();
                while (st3.hasMoreTokens()) {
                    String s = st3.nextToken().trim();
                    if (i == 0) {
                        s2 = TextUtilities.HTMLEncode(s); // string
                    } else if (i == ll - 2) {
                    } else if (i == ll - 1) {
                        s1 = s; // label
                    } else {
                        localFeatures.add(s);
                        if (s.equals("LINESTART") && !start) {
                            newLine = true;
                            start = false;
                        } else if (s.equals("LINESTART")) {
                            start = false;
                        }
                    }
                    i++;
                }

                lastTag0 = null;
                if (lastTag != null) {
                    if (lastTag.startsWith("I-")) {
                        lastTag0 = lastTag.substring(2, lastTag.length());
                    } else {
                        lastTag0 = lastTag;
                    }
                }
                currentTag0 = null;
                if (s1 != null) {
                    if (s1.startsWith("I-")) {
                        currentTag0 = s1.substring(2, s1.length());
                    } else {
                        currentTag0 = s1;
                    }
                }

                tagClosed = lastTag0 != null && testClosingTag(buffer, currentTag0, lastTag0, head);

                if (newLine) {
                    if (tagClosed) {
                        buffer.append("\t\t\t\t\t\t\t<lb/>\n");
                    } else {
                        buffer.append("<lb/>");
                    }

                }

                String output = writeField(s1, lastTag0, s2, "<marker>", "<marker>", addSpace, 8, head);
                if (output != null) {
                    if (hasMarker) {
                        if (head) {
                            buffer.append("\t\t\t\t\t\t\t</persName>\n");
                        } else {
                            //buffer.append("</author>\n");
                        }
                        hasForename = false;
                        hasSurname = false;
                        if (head) {
                            buffer.append("\t\t\t\t\t\t\t<persName>\n");
                        } else {
                            //buffer.append("<author>\n");
                        }
                        hasMarker = true;
                    }
                    buffer.append(output);
                    lastTag = s1;
                    continue;
                } else {
                    output = writeField(s1, lastTag0, s2, "<other>", "<other>", addSpace, 8, head);
                }
                if (output == null) {
                    output = writeField(s1, lastTag0, s2, "<forename>", "<forename>", addSpace, 8, head);
                } else {
                    if (buffer.length() > 0) {
                        if (buffer.charAt(buffer.length() - 1) == '\n') {
                            buffer.deleteCharAt(buffer.length() - 1);
                        }
                    }
                    buffer.append(output);
                    lastTag = s1;
                    continue;
                }
                if (output == null) {
                    output = writeField(s1, lastTag0, s2, "<middlename>", "<middlename>", addSpace, 8, head);
                } else {
                    if (hasForename && !currentTag0.equals(lastTag0)) {
                        if (head) {
                            buffer.append("\t\t\t\t\t\t\t</persName>\n");
                        } else {
                            //buffer.append("</author>\n");
                        }
                        hasMarker = false;
                        hasSurname = false;
                        if (head) {
                            buffer.append("\t\t\t\t\t\t\t<persName>\n");
                        } else {
                            //buffer.append("<author>\n");
                        }
                    }
                    hasForename = true;
                    buffer.append(output);
                    lastTag = s1;
                    continue;
                }
                if (output == null) {
                    output = writeField(s1, lastTag0, s2, "<surname>", "<surname>", addSpace, 8, head);
                } else {
                    buffer.append(output);
                    lastTag = s1;
                    continue;
                }
                if (output == null) {
                    output = writeField(s1, lastTag0, s2, "<title>", "<roleName>", addSpace, 8, head);
                } else {
                    if (hasSurname && !currentTag0.equals(lastTag0)) {
                        if (head) {
                            buffer.append("\t\t\t\t\t\t\t</persName>\n");
                        } else {
                            //buffer.append("</author>\n");
                        }
                        hasMarker = false;
                        hasForename = false;
                        if (head) {
                            buffer.append("\t\t\t\t\t\t\t<persName>\n");
                        } else {
                            //buffer.append("<author>\n");
                        }
                    }
                    hasSurname = true;
                    buffer.append(output);
                    lastTag = s1;
                    continue;
                }
                if (output == null) {
                    output = writeField(s1, lastTag0, s2, "<suffix>", "<suffix>", addSpace, 8, head);
                } else {
                    buffer.append(output);
                    lastTag = s1;
                    continue;
                }
                if (output != null) {
                    buffer.append(output);
                    lastTag = s1;
                    continue;
                }

                lastTag = s1;
            }

            if (lastTag != null) {
                if (lastTag.startsWith("I-")) {
                    lastTag0 = lastTag.substring(2, lastTag.length());
                } else {
                    lastTag0 = lastTag;
                }
                currentTag0 = "";
                testClosingTag(buffer, currentTag0, lastTag0, head);
            }
        } catch (Exception e) {
            //			e.printStackTrace();
            throw new GrobidException("An exception occurred while running Grobid.", e);
        }
        return buffer;
    }

    private String writeField(
            String s1,
            String lastTag0,
            String s2,
            String field,
            String outField,
            boolean addSpace,
            int nbIndent,
            boolean head) {
        String result = null;
        if ((s1.equals(field)) || (s1.equals("I-" + field))) {
            if ((s1.equals("<other>") || s1.equals("I-<other>"))) {
                if (addSpace)
                    result = " " + s2;
                else
                    result = s2;
            } else if ((s1.equals(lastTag0) || s1.equals("I-" + lastTag0))) {
                if (addSpace)
                    result = " " + s2;
                else
                    result = s2;
            } else {
                result = "";
                if (head) {
                    for (int i = 0; i < nbIndent; i++) {
                        result += "\t";
                    }
                }
                if (addSpace)
                    result += " " + outField + s2;
                else
                    result += outField + s2;
            }
        }
        return result;
    }

    private boolean testClosingTag(
            StringBuilder buffer,
            String currentTag0,
            String lastTag0,
            boolean head) {
        boolean res = false;
        if (!currentTag0.equals(lastTag0)) {
            res = true;
            // we close the current tag
            if (lastTag0.equals("<other>")) {
                if (head)
                    buffer.append("\n");
            } else if (lastTag0.equals("<forename>")) {
                buffer.append("</forename>");
                if (head)
                    buffer.append("\n");
            } else if (lastTag0.equals("<middlename>")) {
                buffer.append("</middlename>");
                if (head)
                    buffer.append("\n");
            } else if (lastTag0.equals("<surname>")) {
                buffer.append("</surname>");
                if (head)
                    buffer.append("\n");
            } else if (lastTag0.equals("<title>")) {
                buffer.append("</roleName>");
                if (head)
                    buffer.append("\n");
            } else if (lastTag0.equals("<suffix>")) {
                buffer.append("</suffix>");
                if (head)
                    buffer.append("\n");
            } else if (lastTag0.equals("<marker>")) {
                buffer.append("</marker>");
                if (head)
                    buffer.append("\n");
            } else {
                res = false;
            }

        }
        return res;
    }

    public void close() throws IOException {
    }
}
