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
import static org.hamcrest.CoreMatchers.not;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.CoreMatchers.sameInstance;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.lessThan;

import org.junit.Test;

/**
 * Geometry of {@link BoundingBox}. All the coordinates used here are exactly representable as
 * double (and as float for {@link BoundingBox#fromString(String)}), so the values can be compared
 * without tolerance, except where an addition is involved.
 */
public class BoundingBoxTest {

    private static final double DELTA = 1e-9;

    /** A box on page 1 given by its upper left and lower right corners. */
    private static BoundingBox box(double x1, double y1, double x2, double y2) {
        return BoundingBox.fromTwoPoints(1, x1, y1, x2, y2);
    }

    // fromString

    @Test
    public void fromString_validCoordinates_shouldParseAllFields() {
        BoundingBox box = BoundingBox.fromString("3,10.5,20.25,30,40");

        assertThat(box.getPage(), is(3));
        assertThat(box.getX(), is(10.5));
        assertThat(box.getY(), is(20.25));
        assertThat(box.getWidth(), is(30.0));
        assertThat(box.getHeight(), is(40.0));
        assertThat(box.getX2(), is(40.5));
        assertThat(box.getY2(), is(60.25));
    }

    @Test(expected = RuntimeException.class)
    public void fromString_missingFields_shouldThrowRuntimeException() {
        BoundingBox.fromString("1,10,20,30");
    }

    @Test(expected = RuntimeException.class)
    public void fromString_nonNumericField_shouldThrowRuntimeException() {
        BoundingBox.fromString("1,10,abc,30,40");
    }

    /** The page must be an integer: a decimal page number is rejected. */
    @Test(expected = RuntimeException.class)
    public void fromString_decimalPage_shouldThrowRuntimeException() {
        BoundingBox.fromString("1.0,10,20,30,40");
    }

    @Test(expected = RuntimeException.class)
    public void fromString_emptyString_shouldThrowRuntimeException() {
        BoundingBox.fromString("");
    }

    @Test(expected = RuntimeException.class)
    public void fromString_null_shouldThrowRuntimeException() {
        BoundingBox.fromString(null);
    }

    // fromTwoPoints

    @Test
    public void fromTwoPoints_validPoints_shouldComputeDimensions() {
        BoundingBox box = BoundingBox.fromTwoPoints(2, 10, 20, 40, 60);

        assertThat(box.getPage(), is(2));
        assertThat(box.getX(), is(10.0));
        assertThat(box.getY(), is(20.0));
        assertThat(box.getWidth(), is(30.0));
        assertThat(box.getHeight(), is(40.0));
        assertThat(box.getX2(), is(40.0));
        assertThat(box.getY2(), is(60.0));
    }

    /** Two identical points are accepted and give a box without surface. */
    @Test
    public void fromTwoPoints_samePoint_shouldReturnZeroSizeBox() {
        BoundingBox box = BoundingBox.fromTwoPoints(1, 10, 20, 10, 20);

        assertThat(box.getWidth(), is(0.0));
        assertThat(box.getHeight(), is(0.0));
        assertThat(box.area(), is(0.0));
    }

    @Test(expected = IllegalArgumentException.class)
    public void fromTwoPoints_x1GreaterThanX2_shouldThrowIllegalArgumentException() {
        BoundingBox.fromTwoPoints(1, 40, 20, 10, 60);
    }

    @Test(expected = IllegalArgumentException.class)
    public void fromTwoPoints_y1GreaterThanY2_shouldThrowIllegalArgumentException() {
        BoundingBox.fromTwoPoints(1, 10, 60, 40, 20);
    }

    // fromPointAndDimensions

    @Test
    public void fromPointAndDimensions_shouldComputeSecondPoint() {
        BoundingBox box = BoundingBox.fromPointAndDimensions(4, 10, 20, 30, 40);

        assertThat(box.getPage(), is(4));
        assertThat(box.getX(), is(10.0));
        assertThat(box.getY(), is(20.0));
        assertThat(box.getWidth(), is(30.0));
        assertThat(box.getHeight(), is(40.0));
        assertThat(box.getX2(), is(40.0));
        assertThat(box.getY2(), is(60.0));
    }

    @Test
    public void fromPointAndDimensions_sameAreaAsFromTwoPoints_shouldBeEqual() {
        assertThat(
                BoundingBox.fromPointAndDimensions(1, 10, 20, 30, 40),
                is(BoundingBox.fromTwoPoints(1, 10, 20, 40, 60)));
    }

    // fromLayoutToken

    @Test
    public void fromLayoutToken_tokenWithCoordinates_shouldCopyPageAndCoordinates() {
        LayoutToken token = new LayoutToken("word");
        token.setPage(5);
        token.setX(100);
        token.setY(200);
        token.setWidth(25);
        token.setHeight(10);

        BoundingBox box = BoundingBox.fromLayoutToken(token);

        assertThat(box.getPage(), is(5));
        assertThat(box.getX(), is(100.0));
        assertThat(box.getY(), is(200.0));
        assertThat(box.getWidth(), is(25.0));
        assertThat(box.getHeight(), is(10.0));
        assertThat(box.getX2(), is(125.0));
        assertThat(box.getY2(), is(210.0));
    }

    /** A token that never received coordinates keeps the LayoutToken defaults (page -1, x/y -1, no size). */
    @Test
    public void fromLayoutToken_tokenWithoutCoordinates_shouldUseTokenDefaults() {
        BoundingBox box = BoundingBox.fromLayoutToken(new LayoutToken("word"));

        assertThat(box.getPage(), is(-1));
        assertThat(box.getX(), is(-1.0));
        assertThat(box.getY(), is(-1.0));
        assertThat(box.getWidth(), is(0.0));
        assertThat(box.getHeight(), is(0.0));
    }

    // intersect

    @Test
    public void intersect_overlappingBoxes_shouldReturnTrue() {
        BoundingBox a = box(10, 10, 50, 50);
        BoundingBox b = box(30, 30, 80, 80);

        assertThat(a.intersect(b), is(true));
        assertThat(b.intersect(a), is(true));
    }

    @Test
    public void intersect_containedBox_shouldReturnTrue() {
        BoundingBox outer = box(10, 10, 100, 100);
        BoundingBox inner = box(40, 40, 60, 60);

        assertThat(outer.intersect(inner), is(true));
        assertThat(inner.intersect(outer), is(true));
    }

    @Test
    public void intersect_sameBox_shouldReturnTrue() {
        BoundingBox a = box(10, 10, 50, 50);

        assertThat(a.intersect(a), is(true));
    }

    /** Boxes that only share an edge are considered as intersecting (the comparisons are strict). */
    @Test
    public void intersect_touchingEdges_shouldReturnTrue() {
        BoundingBox a = box(10, 10, 50, 50);
        BoundingBox rightNeighbour = box(50, 10, 90, 50);
        BoundingBox bottomNeighbour = box(10, 50, 50, 90);

        assertThat(a.intersect(rightNeighbour), is(true));
        assertThat(rightNeighbour.intersect(a), is(true));
        assertThat(a.intersect(bottomNeighbour), is(true));
        assertThat(bottomNeighbour.intersect(a), is(true));
    }

    @Test
    public void intersect_touchingCorner_shouldReturnTrue() {
        BoundingBox a = box(10, 10, 50, 50);
        BoundingBox diagonalNeighbour = box(50, 50, 90, 90);

        assertThat(a.intersect(diagonalNeighbour), is(true));
    }

    @Test
    public void intersect_separatedHorizontally_shouldReturnFalse() {
        BoundingBox a = box(10, 10, 50, 50);
        BoundingBox b = box(60, 10, 90, 50);

        assertThat(a.intersect(b), is(false));
        assertThat(b.intersect(a), is(false));
    }

    @Test
    public void intersect_separatedVertically_shouldReturnFalse() {
        BoundingBox a = box(10, 10, 50, 50);
        BoundingBox b = box(10, 60, 50, 90);

        assertThat(a.intersect(b), is(false));
        assertThat(b.intersect(a), is(false));
    }

    // contains

    @Test
    public void contains_innerBox_shouldReturnTrue() {
        BoundingBox outer = box(10, 10, 100, 100);
        BoundingBox inner = box(40, 40, 60, 60);

        assertThat(outer.contains(inner), is(true));
        assertThat(inner.contains(outer), is(false));
    }

    /** The containment is inclusive: a box contains itself and a box sharing its borders. */
    @Test
    public void contains_sameBoxOrSharedBorders_shouldReturnTrue() {
        BoundingBox outer = box(10, 10, 100, 100);

        assertThat(outer.contains(outer), is(true));
        assertThat(outer.contains(box(10, 10, 100, 100)), is(true));
        assertThat(outer.contains(box(10, 40, 100, 60)), is(true));
        assertThat(outer.contains(box(40, 10, 60, 100)), is(true));
    }

    @Test
    public void contains_partiallyOverlappingBox_shouldReturnFalse() {
        BoundingBox a = box(10, 10, 50, 50);

        // sticking out on the right, on the bottom, on the left and on the top
        assertThat(a.contains(box(20, 20, 60, 40)), is(false));
        assertThat(a.contains(box(20, 20, 40, 60)), is(false));
        assertThat(a.contains(box(5, 20, 40, 40)), is(false));
        assertThat(a.contains(box(20, 5, 40, 40)), is(false));
    }

    @Test
    public void contains_disjointBox_shouldReturnFalse() {
        assertThat(box(10, 10, 50, 50).contains(box(60, 60, 90, 90)), is(false));
    }

    // boundBox

    @Test
    public void boundBox_overlappingBoxes_shouldReturnSmallestEnclosingBox() {
        BoundingBox a = box(10, 20, 50, 60);
        BoundingBox b = box(30, 10, 80, 40);

        assertThat(a.boundBox(b), is(box(10, 10, 80, 60)));
        assertThat(b.boundBox(a), is(box(10, 10, 80, 60)));
    }

    @Test
    public void boundBox_disjointBoxes_shouldCoverTheGap() {
        BoundingBox a = box(10, 10, 20, 20);
        BoundingBox b = box(80, 90, 100, 110);

        BoundingBox result = a.boundBox(b);

        assertThat(result, is(box(10, 10, 100, 110)));
        assertThat(result.getPage(), is(1));
    }

    @Test
    public void boundBox_containedBox_shouldReturnBoxEqualToOuter() {
        BoundingBox outer = box(10, 10, 100, 100);
        BoundingBox inner = box(40, 40, 60, 60);

        assertThat(outer.boundBox(inner), is(outer));
        assertThat(inner.boundBox(outer), is(outer));
    }

    @Test(expected = IllegalStateException.class)
    public void boundBox_differentPages_shouldThrowIllegalStateException() {
        BoundingBox a = BoundingBox.fromTwoPoints(1, 10, 10, 50, 50);
        BoundingBox b = BoundingBox.fromTwoPoints(2, 10, 10, 50, 50);

        a.boundBox(b);
    }

    // boundBoxExcludingAnotherPage

    @Test
    public void boundBoxExcludingAnotherPage_samePage_shouldReturnSmallestEnclosingBox() {
        BoundingBox a = box(10, 20, 50, 60);
        BoundingBox b = box(30, 10, 80, 40);

        assertThat(a.boundBoxExcludingAnotherPage(b), is(box(10, 10, 80, 60)));
    }

    /** A box of another page is skipped: the current box is returned as it is. */
    @Test
    public void boundBoxExcludingAnotherPage_differentPages_shouldReturnThis() {
        BoundingBox a = BoundingBox.fromTwoPoints(1, 10, 10, 50, 50);
        BoundingBox b = BoundingBox.fromTwoPoints(2, 100, 100, 200, 200);

        assertThat(a.boundBoxExcludingAnotherPage(b), is(sameInstance(a)));
        assertThat(b.boundBoxExcludingAnotherPage(a), is(sameInstance(b)));
    }

    // boundingBoxIntersection

    @Test
    public void boundingBoxIntersection_overlappingBoxes_shouldReturnCommonArea() {
        BoundingBox a = box(10, 10, 50, 50);
        BoundingBox b = box(30, 20, 80, 90);

        assertThat(a.boundingBoxIntersection(b), is(box(30, 20, 50, 50)));
        assertThat(b.boundingBoxIntersection(a), is(box(30, 20, 50, 50)));
    }

    @Test
    public void boundingBoxIntersection_containedBox_shouldReturnBoxEqualToInner() {
        BoundingBox outer = box(10, 10, 100, 100);
        BoundingBox inner = box(40, 40, 60, 60);

        assertThat(outer.boundingBoxIntersection(inner), is(inner));
        assertThat(inner.boundingBoxIntersection(outer), is(inner));
    }

    @Test
    public void boundingBoxIntersection_disjointBoxes_shouldReturnNull() {
        BoundingBox a = box(10, 10, 50, 50);
        BoundingBox b = box(60, 60, 90, 90);

        assertThat(a.boundingBoxIntersection(b), is(nullValue()));
    }

    /** Boxes sharing an edge intersect, so the result is the shared segment: a box without width. */
    @Test
    public void boundingBoxIntersection_touchingEdges_shouldReturnZeroWidthBox() {
        BoundingBox a = box(10, 10, 50, 50);
        BoundingBox b = box(50, 20, 90, 40);

        BoundingBox result = a.boundingBoxIntersection(b);

        assertThat(result, is(box(50, 20, 50, 40)));
        assertThat(result.getWidth(), is(0.0));
        assertThat(result.area(), is(0.0));
    }

    // verticalDistanceTo

    @Test
    public void verticalDistanceTo_otherBoxBelow_shouldReturnGapBetweenBottomAndTop() {
        BoundingBox upper = box(10, 10, 50, 30);
        BoundingBox lower = box(10, 45, 50, 60);

        assertThat(upper.verticalDistanceTo(lower), is(15.0));
    }

    @Test
    public void verticalDistanceTo_otherBoxAbove_shouldReturnGapBetweenBottomAndTop() {
        BoundingBox upper = box(10, 10, 50, 30);
        BoundingBox lower = box(10, 45, 50, 60);

        assertThat(lower.verticalDistanceTo(upper), is(15.0));
    }

    /** Only the vertical gap counts, the horizontal position of the boxes is ignored. */
    @Test
    public void verticalDistanceTo_otherBoxBelowAndFarOnTheRight_shouldOnlyMeasureVerticalGap() {
        BoundingBox upper = box(10, 10, 50, 30);
        BoundingBox lowerRight = box(500, 45, 550, 60);

        assertThat(upper.verticalDistanceTo(lowerRight), is(15.0));
    }

    @Test
    public void verticalDistanceTo_verticallyOverlappingBoxes_shouldReturnZero() {
        BoundingBox a = box(10, 10, 50, 30);

        assertThat(a.verticalDistanceTo(box(100, 20, 150, 40)), is(0.0));
        assertThat(a.verticalDistanceTo(a), is(0.0));
    }

    @Test
    public void verticalDistanceTo_touchingBoxes_shouldReturnZero() {
        BoundingBox upper = box(10, 10, 50, 30);
        BoundingBox lower = box(10, 30, 50, 60);

        assertThat(upper.verticalDistanceTo(lower), is(0.0));
        assertThat(lower.verticalDistanceTo(upper), is(0.0));
    }

    // area

    @Test
    public void area_shouldReturnWidthTimesHeight() {
        assertThat(BoundingBox.fromPointAndDimensions(1, 10, 20, 30, 40).area(), is(1200.0));
        assertThat(BoundingBox.fromPointAndDimensions(1, 10, 20, 2.5, 4).area(), is(10.0));
    }

    @Test
    public void area_zeroWidthOrHeight_shouldReturnZero() {
        assertThat(BoundingBox.fromPointAndDimensions(1, 10, 20, 0, 40).area(), is(0.0));
        assertThat(BoundingBox.fromPointAndDimensions(1, 10, 20, 30, 0).area(), is(0.0));
    }

    // distanceTo: the four diagonal cases are deliberately not covered here

    @Test
    public void distanceTo_differentPages_shouldReturnThousandPerPage() {
        BoundingBox page1 = BoundingBox.fromTwoPoints(1, 10, 10, 50, 50);
        BoundingBox page2 = BoundingBox.fromTwoPoints(2, 10, 10, 50, 50);
        BoundingBox page4 = BoundingBox.fromTwoPoints(4, 300, 300, 350, 350);

        assertThat(page1.distanceTo(page2), is(1000.0));
        assertThat(page2.distanceTo(page1), is(1000.0));
        assertThat(page1.distanceTo(page4), is(3000.0));
        assertThat(page4.distanceTo(page1), is(3000.0));
    }

    @Test
    public void distanceTo_overlappingBoxes_shouldReturnZero() {
        BoundingBox a = box(10, 10, 50, 50);

        assertThat(a.distanceTo(box(30, 30, 80, 80)), is(0.0));
        assertThat(a.distanceTo(box(20, 20, 40, 40)), is(0.0));
        assertThat(a.distanceTo(a), is(0.0));
    }

    @Test
    public void distanceTo_touchingBoxes_shouldReturnZero() {
        BoundingBox a = box(10, 10, 50, 50);

        assertThat(a.distanceTo(box(50, 10, 90, 50)), is(0.0));
        assertThat(a.distanceTo(box(10, 50, 50, 90)), is(0.0));
    }

    /** The current box is entirely on the left of the other one, with a vertical overlap. */
    @Test
    public void distanceTo_otherBoxOnTheRight_shouldReturnHorizontalGap() {
        BoundingBox a = box(10, 10, 50, 50);
        BoundingBox onTheRight = box(75, 20, 120, 40);

        assertThat(a.distanceTo(onTheRight), is(25.0));
    }

    /** The current box is entirely on the right of the other one, with a vertical overlap. */
    @Test
    public void distanceTo_otherBoxOnTheLeft_shouldReturnHorizontalGap() {
        BoundingBox a = box(75, 20, 120, 40);
        BoundingBox onTheLeft = box(10, 10, 50, 50);

        assertThat(a.distanceTo(onTheLeft), is(25.0));
    }

    /** The current box is entirely above the other one, with a horizontal overlap. */
    @Test
    public void distanceTo_otherBoxBelow_shouldReturnVerticalGap() {
        BoundingBox a = box(10, 10, 50, 50);
        BoundingBox below = box(20, 62, 40, 90);

        assertThat(a.distanceTo(below), is(12.0));
    }

    /** The current box is entirely below the other one, with a horizontal overlap. */
    @Test
    public void distanceTo_otherBoxAbove_shouldReturnVerticalGap() {
        BoundingBox a = box(20, 62, 40, 90);
        BoundingBox above = box(10, 10, 50, 50);

        assertThat(a.distanceTo(above), is(12.0));
    }

    // toJson

    @Test
    public void toJson_shouldListPageAndCoordinates() {
        BoundingBox box = BoundingBox.fromPointAndDimensions(3, 10.5, 20.25, 30, 40);

        assertThat(box.toJson(), is("\"p\":3, \"x\":10.5, \"y\":20.25, \"w\":30.0, \"h\":40.0"));
    }

    // equals / hashCode

    @Test
    public void equals_samePageAndCoordinates_shouldBeEqualWithSameHashCode() {
        BoundingBox a = BoundingBox.fromPointAndDimensions(1, 10, 20, 30, 40);
        BoundingBox b = BoundingBox.fromPointAndDimensions(1, 10, 20, 30, 40);

        assertThat(a.equals(b), is(true));
        assertThat(b.equals(a), is(true));
        assertThat(a.equals(a), is(true));
        assertThat(a.hashCode(), is(b.hashCode()));
    }

    @Test
    public void equals_anyDifferentField_shouldNotBeEqual() {
        BoundingBox a = BoundingBox.fromPointAndDimensions(1, 10, 20, 30, 40);

        assertThat(a.equals(BoundingBox.fromPointAndDimensions(2, 10, 20, 30, 40)), is(false));
        assertThat(a.equals(BoundingBox.fromPointAndDimensions(1, 11, 20, 30, 40)), is(false));
        assertThat(a.equals(BoundingBox.fromPointAndDimensions(1, 10, 21, 30, 40)), is(false));
        assertThat(a.equals(BoundingBox.fromPointAndDimensions(1, 10, 20, 31, 40)), is(false));
        assertThat(a.equals(BoundingBox.fromPointAndDimensions(1, 10, 20, 30, 41)), is(false));
    }

    @Test
    public void equals_nullOrOtherType_shouldNotBeEqual() {
        BoundingBox a = BoundingBox.fromPointAndDimensions(1, 10, 20, 30, 40);

        assertThat(a.equals(null), is(false));
        assertThat(a.equals("1,10.00,20.00,30.00,40.00"), is(false));
    }

    @Test
    public void hashCode_differentPage_shouldDiffer() {
        BoundingBox a = BoundingBox.fromPointAndDimensions(1, 10, 20, 30, 40);
        BoundingBox b = BoundingBox.fromPointAndDimensions(2, 10, 20, 30, 40);

        assertThat(a.hashCode(), is(not(b.hashCode())));
    }

    // compareTo

    @Test
    public void compareTo_equalBoxes_shouldReturnZero() {
        BoundingBox a = BoundingBox.fromPointAndDimensions(1, 10, 20, 30, 40);
        BoundingBox b = BoundingBox.fromPointAndDimensions(1, 10, 20, 30, 40);

        assertThat(a.compareTo(b), is(0));
        assertThat(a.compareTo(a), is(0));
    }

    @Test
    public void compareTo_notABoundingBox_shouldReturnMinusOne() {
        BoundingBox a = BoundingBox.fromPointAndDimensions(1, 10, 20, 30, 40);

        assertThat(a.compareTo("not a box"), is(-1));
        assertThat(a.compareTo(null), is(-1));
    }

    /** The vertical position of the centre comes first: the upper box is the smaller one. */
    @Test
    public void compareTo_differentCentreY_shouldOrderFromTopToBottom() {
        BoundingBox upper = box(200, 10, 250, 30);
        BoundingBox lower = box(10, 100, 50, 120);

        assertThat(upper.compareTo(lower), is(lessThan(0)));
        assertThat(lower.compareTo(upper), is(greaterThan(0)));
    }

    /** With the same vertical centre, the boxes are ordered from left to right. */
    @Test
    public void compareTo_sameCentreY_shouldOrderFromLeftToRight() {
        BoundingBox left = box(10, 10, 50, 30);
        // taller box, but centred on the same y = 20
        BoundingBox right = box(100, 0, 150, 40);

        assertThat(left.compareTo(right), is(lessThan(0)));
        assertThat(right.compareTo(left), is(greaterThan(0)));
    }

    // getters on non-integer values

    @Test
    public void getX2AndGetY2_decimalDimensions_shouldBeOriginPlusDimension() {
        BoundingBox box = BoundingBox.fromPointAndDimensions(1, 72.1, 100.3, 12.2, 8.4);

        assertThat(box.getX2(), is(closeTo(84.3, DELTA)));
        assertThat(box.getY2(), is(closeTo(108.7, DELTA)));
    }
}
