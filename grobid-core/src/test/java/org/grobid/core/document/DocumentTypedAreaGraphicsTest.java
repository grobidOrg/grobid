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
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.Before;
import org.junit.Test;

import org.grobid.core.data.Figure;
import org.grobid.core.layout.AreaType;
import org.grobid.core.layout.BoundingBox;
import org.grobid.core.layout.GraphicObject;
import org.grobid.core.layout.GraphicObjectType;
import org.grobid.core.layout.LayoutToken;
import org.grobid.core.layout.Page;
import org.grobid.core.layout.TypedArea;

public class DocumentTypedAreaGraphicsTest {

    private Document doc;

    @Before
    public void setUp() {
        doc = new Document();
        Page page = new Page(1);
        page.setMainArea(BoundingBox.fromPointAndDimensions(1, 0, 0, 600, 800));
        doc.setPages(new ArrayList<>(Collections.singletonList(page)));
    }

    private static Figure figureWithCaptionAt(double x, double y) {
        LayoutToken token = new LayoutToken("Caption");
        token.setPage(1);
        token.setX(x);
        token.setY(y);
        token.setWidth(200);
        token.setHeight(10);
        Figure figure = new Figure();
        figure.setPage(1);
        figure.setLayoutTokens(new ArrayList<>(Collections.singletonList(token)));
        figure.setCaptionLayoutTokens(new ArrayList<>(Collections.singletonList(token)));
        return figure;
    }

    private GraphicObject addBitmap(double x, double y, double width, double height) {
        GraphicObject go = new GraphicObject(
                BoundingBox.fromPointAndDimensions(1, x, y, width, height), GraphicObjectType.BITMAP);
        doc.imagesPerPage.put(1, go);
        return go;
    }

    @Test
    public void attachesTheNearestFreeGraphicWithoutTouchingTheCaption() {
        Figure figure = figureWithCaptionAt(100, 420);
        List<LayoutToken> captionTokens = figure.getCaptionLayoutTokens();
        GraphicObject near = addBitmap(100, 200, 300, 210);
        addBitmap(100, 600, 300, 150);
        doc.setFigures(new ArrayList<>(Collections.singletonList(figure)));

        doc.assignGraphicObjectsToFiguresWithTypedAreas();

        assertEquals(1, figure.getGraphicObjects().size());
        assertSame(near, figure.getGraphicObjects().get(0));
        assertSame(captionTokens, figure.getCaptionLayoutTokens());
        assertEquals(1, doc.getFigures().size());
    }

    @Test
    public void skipsGraphicsInsideTypedAreas() {
        Figure figure = figureWithCaptionAt(100, 420);
        addBitmap(100, 200, 300, 210);
        doc.setFigureAreas(
                new ArrayList<>(Collections.singletonList(
                        new TypedArea(1, 90, 190, 320, 225, AreaType.FIGURE))));
        doc.setFigures(new ArrayList<>(Collections.singletonList(figure)));

        doc.assignGraphicObjectsToFiguresWithTypedAreas();

        assertNull(figure.getGraphicObjects());
    }

    @Test
    public void skipsGraphicsTooFarFromTheCaption() {
        Figure figure = figureWithCaptionAt(100, 700);
        addBitmap(100, 100, 300, 210);
        doc.setFigures(new ArrayList<>(Collections.singletonList(figure)));

        doc.assignGraphicObjectsToFiguresWithTypedAreas();

        assertNull(figure.getGraphicObjects());
    }

    @Test
    public void doesNotGiveTheSameGraphicToTwoFigures() {
        Figure first = figureWithCaptionAt(100, 420);
        Figure second = figureWithCaptionAt(100, 440);
        GraphicObject only = addBitmap(100, 200, 300, 210);
        List<Figure> figures = new ArrayList<>();
        figures.add(first);
        figures.add(second);
        doc.setFigures(figures);

        doc.assignGraphicObjectsToFiguresWithTypedAreas();

        assertSame(only, first.getGraphicObjects().get(0));
        assertNull(second.getGraphicObjects());
    }
}
