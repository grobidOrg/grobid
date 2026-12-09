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

/**
 * Bicubic resize of an 8-bit, 3-channel image, computed the way the layout models were run in
 * Python: OpenCV's {@code cv2.resize(..., INTER_CUBIC)}, which on x86 goes to Intel IPP (Keys
 * cubic with a = -0.75, edge pixels replicated). The arithmetic follows IPP's: weights computed
 * in double and stored as float, a horizontal then a vertical pass, each summing its four
 * float products in order, and rounding half to even. On 52 test pages this gives the same
 * value as OpenCV for all but 3 in a million channel values, which are off by one.
 */
public final class BicubicResizer {

    private static final double A = -0.75;

    private BicubicResizer() {
    }

    /**
     * Resize an interleaved RGB image.
     *
     * @param src    pixels, row by row, 3 bytes (R, G, B) per pixel, as unsigned values
     * @param width  source width
     * @param height source height
     * @param dstWidth  target width
     * @param dstHeight target height
     * @return the resized image, same layout, values 0 to 255
     */
    public static int[] resize(int[] src, int width, int height, int dstWidth, int dstHeight) {
        if (src.length != width * height * 3) {
            throw new IllegalArgumentException("Expected " + width * height * 3 + " values, got " + src.length);
        }
        int[] xIndex = new int[dstWidth * 4];
        float[] xWeight = new float[dstWidth * 4];
        taps(dstWidth, width, xIndex, xWeight);
        int[] yIndex = new int[dstHeight * 4];
        float[] yWeight = new float[dstHeight * 4];
        taps(dstHeight, height, yIndex, yWeight);

        // horizontal pass: height rows of dstWidth pixels
        float[] horizontal = new float[height * dstWidth * 3];
        for (int y = 0; y < height; y++) {
            int srcRow = y * width * 3;
            int dstRow = y * dstWidth * 3;
            for (int x = 0; x < dstWidth; x++) {
                int t = x * 4;
                for (int c = 0; c < 3; c++) {
                    float sum = (float) src[srcRow + xIndex[t] * 3 + c] * xWeight[t];
                    sum += (float) src[srcRow + xIndex[t + 1] * 3 + c] * xWeight[t + 1];
                    sum += (float) src[srcRow + xIndex[t + 2] * 3 + c] * xWeight[t + 2];
                    sum += (float) src[srcRow + xIndex[t + 3] * 3 + c] * xWeight[t + 3];
                    horizontal[dstRow + x * 3 + c] = sum;
                }
            }
        }

        // vertical pass
        int[] dst = new int[dstHeight * dstWidth * 3];
        int rowLength = dstWidth * 3;
        for (int y = 0; y < dstHeight; y++) {
            int t = y * 4;
            int r0 = yIndex[t] * rowLength;
            int r1 = yIndex[t + 1] * rowLength;
            int r2 = yIndex[t + 2] * rowLength;
            int r3 = yIndex[t + 3] * rowLength;
            float w0 = yWeight[t], w1 = yWeight[t + 1], w2 = yWeight[t + 2], w3 = yWeight[t + 3];
            int dstRow = y * rowLength;
            for (int i = 0; i < rowLength; i++) {
                float sum = horizontal[r0 + i] * w0;
                sum += horizontal[r1 + i] * w1;
                sum += horizontal[r2 + i] * w2;
                sum += horizontal[r3 + i] * w3;
                double rounded = Math.rint(sum);
                dst[dstRow + i] = rounded < 0 ? 0 : (rounded > 255 ? 255 : (int) rounded);
            }
        }
        return dst;
    }

    /** Source index and weight of the four taps of every target position, edges replicated. */
    static void taps(int dstSize, int srcSize, int[] index, float[] weight) {
        double scale = (double) srcSize / dstSize;
        for (int d = 0; d < dstSize; d++) {
            double position = (d + 0.5) * scale - 0.5;
            int base = (int) Math.floor(position);
            double fraction = position - base;
            for (int k = 0; k < 4; k++) {
                int tap = base + k - 1;
                index[d * 4 + k] = tap < 0 ? 0 : (tap >= srcSize ? srcSize - 1 : tap);
                weight[d * 4 + k] = (float) keys(fraction - (k - 1));
            }
        }
    }

    /** Keys cubic convolution kernel, a = -0.75. */
    static double keys(double t) {
        double x = Math.abs(t);
        if (x <= 1) {
            return ((A + 2) * x - (A + 3)) * x * x + 1;
        }
        if (x < 2) {
            return ((A * x - 5 * A) * x + 8 * A) * x - 4 * A;
        }
        return 0;
    }
}
