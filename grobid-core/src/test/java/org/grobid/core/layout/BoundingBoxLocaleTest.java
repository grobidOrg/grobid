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
package org.grobid.core.layout;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;

import java.util.Locale;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import org.grobid.core.data.Figure;

/**
 * The coordinates written in the TEI use the comma as field separator, so the decimal separator
 * must be a dot whatever the default locale of the JVM is. With a locale using the decimal comma
 * (German, French, ...) a box would otherwise be serialised as "3,10,50,20,25,..." and could not
 * be read back.
 */
public class BoundingBoxLocaleTest {

    private Locale defaultLocale;

    @Before
    public void setUp() {
        defaultLocale = Locale.getDefault();
        Locale.setDefault(Locale.GERMANY);
    }

    @After
    public void tearDown() {
        Locale.setDefault(defaultLocale);
    }

    @Test
    public void toString_decimalCommaLocale_shouldUseDotAsDecimalSeparator() {
        BoundingBox box = BoundingBox.fromPointAndDimensions(3, 10.5, 20.25, 100.75, 8.0);

        assertThat(box.toString(), is("3,10.50,20.25,100.75,8.00"));
    }

    @Test
    public void toString_decimalCommaLocale_shouldBeReadableByFromString() {
        BoundingBox box = BoundingBox.fromPointAndDimensions(3, 10.5, 20.25, 100.75, 8.0);

        assertThat(BoundingBox.fromString(box.toString()), is(box));
    }

    @Test
    public void getCoordinatesString_decimalCommaLocale_shouldUseDotAsDecimalSeparator() {
        Figure figure = new Figure();
        figure.setPage(3);
        figure.setX(10.5);
        figure.setY(20.25);
        figure.setWidth(100.75);
        figure.setHeight(8.0);

        assertThat(figure.getCoordinatesString(), is("3,10.50,20.25,100.75,8.00"));
    }
}
