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

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * One box returned by a layout detector: a page region with the detector's label
 * (e.g. "image", "table", "figure_title") and score. Page is 1-based, coordinates are
 * in PDF points with the origin at the top-left corner of the page, like layout tokens.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class LayoutRegion {
    private int page;
    private String label;
    private double score;
    private double x;
    private double y;
    private double width;
    private double height;

    public LayoutRegion() {
    }

    public LayoutRegion(int page, String label, double score, double x, double y, double width, double height) {
        this.page = page;
        this.label = label;
        this.score = score;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public int getPage() {
        return page;
    }

    public void setPage(int page) {
        this.page = page;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public double getScore() {
        return score;
    }

    public void setScore(double score) {
        this.score = score;
    }

    public double getX() {
        return x;
    }

    public void setX(double x) {
        this.x = x;
    }

    public double getY() {
        return y;
    }

    public void setY(double y) {
        this.y = y;
    }

    public double getWidth() {
        return width;
    }

    public void setWidth(double width) {
        this.width = width;
    }

    public double getHeight() {
        return height;
    }

    public void setHeight(double height) {
        this.height = height;
    }

    @Override
    public String toString() {
        return label + "@" + page + "[" + x + "," + y + "," + width + "," + height + "] " + score;
    }
}
