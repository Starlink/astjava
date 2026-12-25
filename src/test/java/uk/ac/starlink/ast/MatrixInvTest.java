package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * Whether a matrix can be inverted does not depend on the units of its axes: a translation of C's
 * {@code ast_tester/testmatrixinv.c}, one test for each of its functions.
 */
class MatrixInvTest {

    private static final double BAD = AstObject.AST__BAD;

    /** The greatest acceptable error in a recovered pixel position. */
    private static final double PIXTOL = 1.0E-6;

    /** The most axes in any header used here. */
    private static final int MXAX = 4;

    private static double[] d(double... v) {
        return v;
    }

    private static FrameSet read(List<String> cards) {
        FitsChan fc = new FitsChan();
        for (String card : cards) {
            fc.putFits(card, false);
        }
        fc.clear("Card");
        return (FrameSet) fc.read();
    }

    // The annotation the check asks for is Error Prone's own, which is not on the class path.
    @SuppressWarnings("AnnotateFormatMethod")
    private static String card(String format, Object... args) {
        return String.format(Locale.ROOT, format, args);
    }

    private static double[] grid(int k, int n) {
        int second = k / 3 % 3;
        int third = k / 9;
        return Arrays.copyOf(d(1.0 + 19.5 * (k % 3), 1.0 + 9.5 * second, 1.0 + 49.5 * third, 1.0), n);
    }

    /** Checks that a Mapping from pixels has an inverse, and that it recovers a grid of positions. */
    private static void checkInverse(String test, Mapping map) {
        assertTrue(map.getTranInverse(), test + ": there is no inverse transformation");
        int nin = map.getNin();
        assertTrue(nin <= MXAX, test);
        for (int k = 0; k < 27; k++) {
            double[] in = grid(k, nin);
            double[] back = tran(map, tran(map, in, true), false);
            for (int i = 0; i < nin; i++) {
                assertTrue(
                        Math.abs(back[i] - in[i]) <= PIXTOL,
                        test + ": the inverse gives " + back[i] + " for pixel position " + in[i]);
            }
        }
    }

    private static double[] tran(Mapping map, double[] in, boolean forward) {
        return map.tranN(1, in.length, in, forward, forward ? map.getNout() : map.getNin());
    }

    /**
     * Writes a FrameSet as FITS-WCS, reads it back, and checks that the result gives the original world
     * coordinates. Pixel axes that the original does not have are given the value 1.0. The difference on each WCS
     * axis is compared with the range of values on that axis, or with the rounding error in the values if the axis is
     * degenerate. CRPIX is written to the nearest millionth of a pixel, which is less than 1.0E-7 of the range of any
     * axis used here.
     */
    private static void checkWrite(String test, FrameSet fs) {
        FitsChan fc = new FitsChan();
        fc.setEncoding("FITS-WCS");
        assertEquals(1, fc.write(fs), test + ": the FrameSet could not be written");
        fc.clear("Card");
        FrameSet fs2 = FitsHeaders.readFrameSet(fc);
        int nout = fs.getNout();
        assertEquals(nout, fs2.getNin(), test);
        assertEquals(nout, fs2.getNout(), test);
        double[][] want = new double[nout][27];
        double[][] got = new double[nout][27];
        for (int k = 0; k < 27; k++) {
            double[] out = tran(fs, grid(k, fs.getNin()), true);
            double[] pixel = grid(k, nout);
            Arrays.fill(pixel, Math.min(fs.getNin(), nout), nout, 1.0);
            double[] out2 = tran(fs2, pixel, true);
            for (int i = 0; i < nout; i++) {
                want[i][k] = out[i];
                got[i][k] = out2[i];
            }
        }
        for (int i = 0; i < nout; i++) {
            double lo = Arrays.stream(want[i]).min().getAsDouble();
            double hi = Arrays.stream(want[i]).max().getAsDouble();
            assertArrayEquals(want[i], got[i], 1.0E-7 * (hi - lo) + 1.0E-14 * Math.abs(hi), test + ": axis " + (i + 1));
        }
    }

    /**
     * A cube rotated by 30 degrees on the sky, with square pixels of the given size in degrees and the
     * given spectral axis. The spectral axis is FITS axis {@code spec}, and the sky axes are the other
     * two.
     */
    private static FrameSet cube(double pixel, int spec, String ctype, String cunit, double crval, double cdelt) {
        int lon = spec == 1 ? 2 : 1;
        int lat = spec == 3 ? 2 : 3;
        List<String> cards = new ArrayList<>();
        cards.add(card("CTYPE%d  = 'RA---TAN'", lon));
        cards.add(card("CTYPE%d  = 'DEC--TAN'", lat));
        cards.add(card("CTYPE%d  = '%s'", spec, ctype));
        cards.add(card("CUNIT%d  = 'deg'", lon));
        cards.add(card("CUNIT%d  = 'deg'", lat));
        cards.add(card("CUNIT%d  = '%s'", spec, cunit));
        cards.add(card("CRPIX%d  = 20.5", lon));
        cards.add(card("CRPIX%d  = 10.5", lat));
        cards.add(card("CRPIX%d  = 50.0", spec));
        cards.add(card("CRVAL%d  = 150.125", lon));
        cards.add(card("CRVAL%d  = 2.2", lat));
        cards.add(card("CRVAL%d  = %s", spec, crval));
        cards.add(card("CDELT%d  = %s", lon, -pixel));
        cards.add(card("CDELT%d  = %s", lat, pixel));
        cards.add(card("CDELT%d  = %s", spec, cdelt));
        cards.add(card("PC%d_%d   = 0.866025403784439", lon, lon));
        cards.add(card("PC%d_%d   = -0.5", lon, lat));
        cards.add(card("PC%d_%d   = 0.5", lat, lon));
        cards.add(card("PC%d_%d   = 0.866025403784439", lat, lat));
        cards.add("RADESYS = 'ICRS'");
        cards.add("SPECSYS = 'BARYCENT'");
        cards.add("DATE-OBS= '2026-01-15T03:00:00'");
        return read(cards);
    }

    /**
     * The same cube with its spectral axis in different units. The energies in joules are the photon
     * energies of the wavelengths. The header written from each gives the same world coordinates.
     */
    @Test
    void aCubeHasAnInverseWhateverTheUnitOfItsSpectralAxis() {
        String[][] spec = {{"WAVE", "m"}, {"WAVE", "nm"}, {"FREQ", "Hz"}, {"ENER", "J"}};
        double[][] value = {{6.563E-7, 2.5E-10}, {656.3, 0.25}, {4.5679E+14, -1.74E+11}, {3.02675E-19, -1.153E-22}};
        List<Executable> checks = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            for (double pixel : d(2.778E-4, 5.556E-5, 1.111E-6)) {
                for (int axis = 1; axis <= 3; axis++) {
                    FrameSet fs = cube(pixel, axis, spec[i][0], spec[i][1], value[i][0], value[i][1]);
                    String test = String.join(" ", spec[i]) + " cube, axis " + axis + ", pixel " + pixel;
                    checks.add(() -> checkInverse(test, fs));
                    checks.add(() -> checkWrite(test, fs));
                }
            }
        }
        assertAll(checks);
    }

    /** An integral-field image: the wavelength depends on both pixel axes. */
    private static final List<String> IFU = Arrays.asList(
            "WCSAXES = 3",
            "CTYPE1  = 'RA---TAN'",
            "CTYPE2  = 'DEC--TAN'",
            "CTYPE3  = 'WAVE'",
            "CUNIT3  = 'm'",
            "CRPIX1  = 20.5",
            "CRPIX2  = 10.5",
            "CRVAL1  = 150.125",
            "CRVAL2  = 2.2",
            "CRVAL3  = 6.563E-7",
            "CDELT1  = -5.556E-5",
            "CDELT2  = 5.556E-5",
            "CDELT3  = 2.5E-10",
            "PC3_1   = 1.0",
            "PC3_2   = 0.2",
            "RADESYS = 'ICRS'",
            "SPECSYS = 'BARYCENT'");

    /**
     * A cube with a fourth WCS axis that depends on the third pixel axis, so that the missing column of
     * the matrix has to be found from the other three.
     */
    private static final List<String> FOUR = Arrays.asList(
            "WCSAXES = 4",
            "CTYPE1  = 'RA---TAN'",
            "CTYPE2  = 'DEC--TAN'",
            "CTYPE3  = 'WAVE'",
            "CTYPE4  = 'OFFSET'",
            "CUNIT3  = 'm'",
            "CUNIT4  = 'm'",
            "CRPIX1  = 20.5",
            "CRPIX2  = 10.5",
            "CRPIX3  = 50.0",
            "CRVAL1  = 150.125",
            "CRVAL2  = 2.2",
            "CRVAL3  = 6.563E-7",
            "CRVAL4  = 0.0",
            "CDELT1  = -1.111E-6",
            "CDELT2  = 1.111E-6",
            "CDELT3  = 2.5E-10",
            "CDELT4  = 1.0E-10",
            "PC4_3   = 1.0",
            "RADESYS = 'ICRS'",
            "SPECSYS = 'BARYCENT'");

    @Test
    void aHeaderWithMoreWcsAxesThanPixelAxesHasAnInverse() {
        checkInverse("integral-field image", read(IFU));
        checkInverse("cube with four WCS axes", read(FOUR));
    }

    @Test
    void aHeaderWithMoreWcsAxesThanPixelAxesIsWrittenBack() throws IOException {
        checkWrite("integral-field image", read(IFU));
        checkWrite("cube with four WCS axes", read(FOUR));
        checkWrite("ifu.head", FitsHeaders.readFrameSet(FitsHeaders.fixture("ifu.head")));
        byte[] degen = Fixtures.read("wcsconv/inputs/degen1.ast").getBytes(StandardCharsets.UTF_8);
        AstObject obj = new Channel(new ByteArrayInputStream(degen), null).read();
        checkWrite("degen1.ast", assertInstanceOf(FrameSet.class, obj));
    }

    /**
     * An integral-field image in which the spectral axis varies across the image at an angle to the pixel axes, with
     * and without a rotation on the sky. The header written has a third pixel axis, and the matrix elements for that
     * must not be so large that the others on the same row are lost.
     */
    @Test
    void aTiltedSpectralAxisIsWrittenBack() {
        String[][] spec = {{"WAVE", "m"}, {"WAVE", "nm"}, {"FREQ", "Hz"}, {"FREQ", "Hz"}, {"ENER", "J"}};
        double[][] value = {
            {6.563E-7, 2.5E-10}, {656.3, 0.25}, {4.5679E+14, -1.74E+11}, {1.4E+9, 1.0E+4}, {3.02675E-19, -1.153E-22}
        };
        double[][] tilt = {{1.0, 0.2}, {0.23, -0.028}, {-0.6, 1.3}, {0.0, 1.0}};
        List<Executable> checks = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            for (double pixel : d(2.778E-4, 5.556E-5, 1.111E-6)) {
                for (int k = 0; k < 8; k++) {
                    double c = k < 4 ? 1.0 : 0.8;
                    double s = k < 4 ? 0.0 : 0.6;
                    FrameSet fs = read(Arrays.asList(
                            "NAXIS   = 2",
                            "NAXIS1  = 40",
                            "NAXIS2  = 20",
                            "WCSAXES = 3",
                            "CTYPE1  = 'RA---TAN'",
                            "CTYPE2  = 'DEC--TAN'",
                            card("CTYPE3  = '%s'", spec[i][0]),
                            card("CUNIT3  = '%s'", spec[i][1]),
                            "CRPIX1  = 20.5",
                            "CRPIX2  = 10.5",
                            "CRVAL1  = 150.125",
                            "CRVAL2  = 2.2",
                            card("CRVAL3  = %s", value[i][0]),
                            card("CDELT1  = %s", -pixel),
                            card("CDELT2  = %s", pixel),
                            card("CDELT3  = %s", value[i][1]),
                            card("PC1_1   = %s", c),
                            card("PC1_2   = %s", -s),
                            card("PC2_1   = %s", s),
                            card("PC2_2   = %s", c),
                            card("PC3_1   = %s", tilt[k % 4][0]),
                            card("PC3_2   = %s", tilt[k % 4][1]),
                            "RADESYS = 'ICRS'",
                            "SPECSYS = 'BARYCENT'"));
                    String test = String.join(" ", spec[i]) + " image, pixel " + pixel + ", case " + k;
                    checks.add(() -> checkWrite(test, fs));
                }
            }
        }
        assertAll(checks);
    }

    /**
     * A rotation followed by a scaling into radians and metres. Both have an inverse, so the CmpMap
     * does, and so must its simplification.
     */
    @Test
    void simplifyingTwoMatrixMapsKeepsTheirInverse() {
        MatrixMap m1 = new MatrixMap(3, 3, 0, d(0.8, -0.6, 0.0, 0.6, 0.8, 0.0, 0.0, 0.0, 1.0));
        MatrixMap m2 = new MatrixMap(3, 3, 1, d(-9.7E-7, 9.7E-7, 2.5E-10));
        Mapping map = new CmpMap(m1, m2, true);
        checkInverse("rotation and scaling", map);
        Mapping simp = map.simplify();
        assertInstanceOf(MatrixMap.class, simp);
        checkInverse("simplified rotation and scaling", simp);
    }

    /**
     * Multiplying a matrix by its inverse gives a unit matrix. The rounding error in an element of the
     * product is a small fraction of the terms that are added to form it, and these may be many orders of
     * magnitude larger than the diagonal elements if the axes have different units. The two matrices
     * belong to different MatrixMaps, as they do when two arrays are aligned, and the elements of the
     * second one may have been rounded, as in a FITS header.
     */
    @Test
    void aMatrixCancelsWithItsInverseWhateverItsUnits() {
        double[] unit = {1.0, 1.0E-3, 1.0E-6, 1.0E-9, 1.0E-12};
        List<Executable> checks = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            int tens = i / 10;
            double a = 0.1 + 0.37 * tens;
            double b = 0.2 + 0.41 * tens;
            double[] m1 = {
                Math.cos(a),
                -Math.sin(a),
                0.0,
                Math.sin(a) * Math.cos(b),
                Math.cos(a) * Math.cos(b),
                -Math.sin(b),
                Math.sin(a) * Math.sin(b),
                Math.cos(a) * Math.sin(b),
                Math.cos(b)
            };
            double u = unit[i % 10 / 2];
            double[] m2 = new double[9];
            for (int j = 0; j < 9; j++) {
                if (j > 5) {
                    m1[j] *= u;
                }
                m2[j] = i % 2 == 0 ? m1[j] : Double.parseDouble(String.format(Locale.ROOT, "%.13e", m1[j]));
            }
            MatrixMap map1 = new MatrixMap(3, 3, 0, m1);
            MatrixMap map2 = new MatrixMap(3, 3, 0, m2);
            map2.invert();
            String test = (i % 2 == 0 ? "" : "rounded ") + "matrix " + tens + " with a unit of " + u;
            checks.add(() -> assertInstanceOf(
                    UnitMap.class, new CmpMap(map1, map2, true).simplify(), test + ", then its inverse"));
            checks.add(() -> assertInstanceOf(
                    UnitMap.class, new CmpMap(map2, map1, true).simplify(), test + ", after its inverse"));
        }
        assertAll(checks);
    }

    /**
     * A rotation of the sky by a few milliarcseconds may be a large part of a pixel, or many pixels,
     * although it is only about 1.0E-8 radians.
     */
    @Test
    void aVerySmallRotationIsKept() {
        List<Executable> checks = new ArrayList<>();
        for (double t : d(1.0E-6, 1.0E-8, 1.0E-10, 1.0E-12)) {
            double a = 0.7;
            Mapping created = rotation(t);
            Mapping merged = new CmpMap(rotation(a + t), rotation(-a), true).simplify();
            for (Mapping map : new Mapping[] {created, created.simplify(), merged}) {
                double x = tran(map, d(0.0, 1.0), true)[0];
                checks.add(() -> assertEquals(-Math.sin(t), x, 1.0E-15, "rotation by " + t + " radians"));
            }
        }
        assertAll(checks);
    }

    private static MatrixMap rotation(double a) {
        return new MatrixMap(2, 2, 0, d(Math.cos(a), -Math.sin(a), Math.sin(a), Math.cos(a)));
    }

    /**
     * A MatrixMap in which one axis is fed with a constant, and in which that axis contributes to another
     * axis that has small units. Swapping the PermMap that supplies the constant with the MatrixMap would
     * lose that contribution. The PermMap is used both before the MatrixMap and, when inverted, after it.
     */
    @Test
    void simplifyingAMatrixMapFedWithAConstantKeepsItsContribution() {
        List<Executable> checks = new ArrayList<>();
        for (double s : d(1.0, 1.0E-9, 1.0E-17, 1.0E-23, 1.0E-30)) {
            for (boolean inverse : new boolean[] {false, true}) {
                PermMap perm = new PermMap(2, new int[] {1, 2}, 3, new int[] {1, 2, -1}, d(4.7));
                MatrixMap mm = new MatrixMap(3, 3, 0, d(1.0, 0.0, 0.0, 0.0, -3.9 * s, 1.7 * s, 0.0, 0.0, 0.6));
                CmpMap map = new CmpMap(perm, mm, true);
                if (inverse) {
                    perm.invert();
                    mm.invert();
                    map = new CmpMap(mm, perm, true);
                    map.invert();
                }
                double[] out = tran(map, d(12.0, 3.0), true);
                double[] out2 = tran(map.simplify(), d(12.0, 3.0), true);
                String test = "constant fed to a matrix scaled by " + s + (inverse ? ", inverted" : "");
                for (int i = 0; i < 3; i++) {
                    double want = out[i];
                    double got = out2[i];
                    checks.add(() -> assertEquals(want, got, 1.0E-12 * Math.abs(want), test));
                }
            }
        }
        assertAll(checks);
    }

    /**
     * Two axes of a PermMap that use one constant can be followed by a Mapping that changes each by a
     * different amount, so that they no longer have the same value. Translated from a test in Rust's
     * {@code mappings/perm.rs}, with a MatrixMap added.
     */
    @Test
    void twoAxesOfAPermMapSharingAConstantKeepTheirOwnValues() {
        PermMap perm = new PermMap(1, new int[] {1}, 3, new int[] {1, -1, -1}, d(1.0));
        Mapping[] linear = {
            new ShiftMap(d(0.0, 10.0, 100.0)),
            new WinMap(3, d(0.0, 0.0, 0.0), d(1.0, 1.0, 1.0), d(0.0, 10.0, 100.0), d(1.0, 12.0, 103.0)),
            new MatrixMap(3, 3, 1, d(1.0, 5.0, 7.0)),
            new MatrixMap(3, 3, 0, d(1.0, 0.0, 0.0, 0.0, 2.0, 3.0, 0.0, 4.0, 5.0))
        };
        double[][] want = {{3.0, 11.0, 101.0}, {3.0, 12.0, 103.0}, {3.0, 5.0, 7.0}, {3.0, 5.0, 9.0}};
        for (int i = 0; i < linear.length; i++) {
            Mapping map = new CmpMap(perm, linear[i], true);
            assertArrayEquals(want[i], tran(map, d(3.0), true), 1.0E-12, "Mapping " + i);
            assertArrayEquals(want[i], tran(map.simplify(), d(3.0), true), 1.0E-12, "Mapping " + i + " simplified");

            // The same for the inputs, with the linear Mapping first.
            Mapping back = (Mapping) map.copy();
            back.invert();
            assertArrayEquals(want[i], tran(back.simplify(), d(3.0), false), 1.0E-12, "Mapping " + i + " inverted");
        }
    }

    /**
     * Matrices from world coordinates to pixels, in which the columns carry the units. In the first, the
     * first row couples a sky axis in radians to an energy in joules. The others describe an image with
     * pixels of 0.2 arcseconds and 1 meV, in which the energy in joules is mixed with one sky axis, and
     * the same image with the axes in another order. They contain zeros, so scaling each row and then
     * each column by its largest element does not remove the units.
     */
    @Test
    void aMatrixWhoseInputsHaveVeryDifferentUnitsHasAnInverse() {
        double[][] matrix = {
            {1.0E+6, 0.0, 8.7E+21, 0.0, -1.0E+6, 0.0, 2.0E+5, 0.0, 8.7E+21},
            {6.2E+21, 1.0E+6, 0.0, 6.2E+21, -1.0E+6, 0.0, 0.0, 1.0E+6, 1.0E+6},
            {1.0E+6, 1.0E+6, 0.0, 0.0, -1.0E+6, 6.2E+21, 0.0, 1.0E+6, 6.2E+21}
        };
        double[][] in = {{3.0E-6, 2.0E-6, 1.0E-21}, {1.0E-21, 3.0E-6, 2.0E-6}, {3.0E-6, 2.0E-6, 1.0E-21}};
        for (int k = 0; k < 3; k++) {
            MatrixMap mm = new MatrixMap(3, 3, 0, matrix[k]);
            assertTrue(mm.getTranInverse(), "world to pixel matrix " + (k + 1));
            double[] back = tran(mm, tran(mm, in[k], true), false);
            for (int i = 0; i < 3; i++) {
                assertEquals(in[k][i], back[i], 1.0E-9 * in[k][i], "world to pixel matrix " + (k + 1));
            }
        }
    }

    /**
     * A matrix in which the first world axis depends only on the first pixel axis, so the position on
     * that pixel axis must not depend on the second world axis. The values on the second world axis are
     * 1.0E+15 times larger than its pixels, so a rounding error in the inverse matrix could be
     * significant.
     */
    @Test
    void anInverseDoesNotConnectUnrelatedAxes() {
        MatrixMap mm =
                new MatrixMap(2, 2, 0, d(0.0011434105703382626, 0.0, -5.744333940281236E-15, 5.744333940281236E-15));
        assertEquals(0.0, Math.abs(tran(mm, d(0.0, 4.4), false)[0]));
    }

    /** Matrices that are singular, some only in exact arithmetic, at several scales. */
    @Test
    void aSingularMatrixHasNoInverseAtAnyScale() {
        double[][] matrix = {
            {1.0, 2.0, 3.0, 2.0, 4.0, 6.0, 1.0, 0.0, 1.0},
            {1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 7.0, 8.0, 9.0},
            {0.1, 0.2, 0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 0.9},
            {1.0, 2.0, 3.0, 0.0, 0.0, 0.0, 4.0, 5.0, 7.0},
            {1.0, 0.0, 3.0, 2.0, 0.0, 5.0, 4.0, 0.0, 7.0},
            {1.0, 3.0, 0.0, 1.0 / 3.0, 1.0, 0.0, 0.0, 1.0, 1.0},
            {0.1, 0.0, 0.0, 0.3, 0.0, 0.0, 0.7, 0.1, 0.3}
        };
        List<Executable> checks = new ArrayList<>();
        for (int i = 0; i < matrix.length; i++) {
            for (double scale : d(1.0, 1.0E-3, 1.0E-6, 1.0E-20, 1.0E+20)) {
                double[] scaled = Arrays.stream(matrix[i]).map(v -> v * scale).toArray();
                String test = "singular matrix " + (i + 1) + ", scale " + scale;
                checks.add(() -> assertFalse(new MatrixMap(3, 3, 0, scaled).getTranInverse(), test));
            }
        }
        assertAll(checks);
    }

    private static PolyMap polyMap(int n, double[] coeffs, String options) {
        PolyMap map = new PolyMap(n, n, coeffs.length / (n + 2), coeffs, 0, null);
        map.set(options);
        return map;
    }

    private static final String ITERATE = "IterInverse=1,NiterInverse=20,TolInverse=1.0E-10";

    private static double[] scaledPolyMap(double s) {
        return new double[] {
            s,
            1.0,
            1.0,
            0.0,
            0.3 * s,
            1.0,
            0.0,
            1.0,
            1.0E-4 * s,
            1.0,
            2.0,
            0.0,
            -0.3 * s,
            2.0,
            1.0,
            0.0,
            s,
            2.0,
            0.0,
            1.0,
            2.0E-4 * s,
            2.0,
            1.0,
            1.0
        };
    }

    private static final double[] SCALES = {1.0, 1.0E-6, 1.0E-11, 1.0E-20, 1.0E-120, 1.0E6, 1.0E120};

    /** A distorted cube with sky axes in radians and wavelength in metres. */
    @Test
    void theIterativeInverseOfAPolyMapDoesNotDependOnItsUnits() {
        double[] cube = {
            5.0E-6, 1.0, 1.0, 0.0, 0.0, 2.0E-6, 1.0, 0.0, 1.0, 0.0, 1.0E-9, 1.0, 2.0, 0.0, 0.0, -2.0E-6, 2.0, 1.0, 0.0,
            0.0, 5.0E-6, 2.0, 0.0, 1.0, 0.0, 6.0E-7, 3.0, 0.0, 0.0, 0.0, 1.0E-12, 3.0, 1.0, 0.0, 0.0, 5.0E-11, 3.0, 0.0,
            0.0, 1.0
        };
        List<Executable> checks = new ArrayList<>();
        checks.add(() -> checkInverse("PolyMap in radians and metres", polyMap(3, cube, ITERATE)));
        for (double s : SCALES) {
            checks.add(() -> checkInverse("PolyMap scaled by " + s, polyMap(2, scaledPolyMap(s), ITERATE)));
        }
        assertAll(checks);
    }

    /** A bad output position has no input position, and does not disturb the good ones beside it. */
    @Test
    void aPositionBadOnOneAxisIsBadOnEveryAxisOfTheIterativeInverse() {
        List<Executable> checks = new ArrayList<>();
        for (double s : SCALES) {
            PolyMap poly = polyMap(2, scaledPolyMap(s), ITERATE);
            double[][] want = poly.tranP(2, 2, new double[][] {{3.0, 30.0}, {7.0, 11.0}}, true, 2);
            double[][] back = poly.tranP(
                    4,
                    2,
                    new double[][] {{want[0][0], BAD, 5.0 * s, want[0][1]}, {want[1][0], 5.0 * s, BAD, want[1][1]}},
                    false,
                    2);
            checks.add(() -> assertAll(
                    "PolyMap scaled by " + s,
                    () -> assertEquals(3.0, back[0][0], PIXTOL),
                    () -> assertEquals(7.0, back[1][0], PIXTOL),
                    () -> assertEquals(BAD, back[0][1]),
                    () -> assertEquals(BAD, back[1][1]),
                    () -> assertEquals(BAD, back[0][2]),
                    () -> assertEquals(BAD, back[1][2]),
                    () -> assertEquals(30.0, back[0][3], PIXTOL),
                    () -> assertEquals(11.0, back[1][3], PIXTOL)));
        }
        assertAll(checks);
    }

    @Test
    void theIterativeInverseOfASplineMapDoesNotDependOnItsUnits() {
        double[] knotx = {0.0, 0.0, 0.0, 0.0, 40.0, 40.0, 40.0, 40.0};
        double[] knoty = {0.0, 0.0, 0.0, 0.0, 20.0, 20.0, 20.0, 20.0};
        List<Executable> checks = new ArrayList<>();
        for (double s : SCALES) {
            double[] cu = new double[16];
            double[] cv = new double[16];
            // The first coefficients of each pair are those of a linear function.
            for (int i = 0; i < 4; i++) {
                for (int j = 0; j < 4; j++) {
                    double x = 40.0 * i / 3.0;
                    double y = 20.0 * j / 3.0;
                    cu[i * 4 + j] = s * (x + 0.3 * y + 1.0E-3 * i * i);
                    cv[i * 4 + j] = s * (y - 0.3 * x + 2.0E-3 * i * j);
                }
            }
            SplineMap map = new SplineMap(4, 4, 4, 4, knotx, knoty, cu, cv);
            map.set("InvNiter=20,InvTol=1.0E-10");
            checks.add(() -> checkInverse("SplineMap scaled by " + s, map));
        }
        assertAll(checks);
    }

    /**
     * If the outputs of a PolyMap are not independent, its Jacobian is singular everywhere, and no
     * position has an inverse. The last output is the sum of the others.
     */
    @Test
    void aPolyMapWhoseOutputsAreDependentHasNoInversePositions() {
        List<Executable> checks = new ArrayList<>();
        for (int n = 2; n <= 4; n++) {
            for (double scale : d(1.0, 1.0E-6, 1.0E-20, 1.0E-120, 1.0E120)) {
                double[] coeffs = new double[n * n * (n + 2)];
                double[] in = new double[n];
                int c = 0;
                for (int i = 0; i < n; i++) {
                    for (int j = 0; j < n; j++) {
                        double v = j == i ? 0.7 : 0.1 * (j + 1);
                        if (i == n - 1) {
                            v = 0.0;
                            for (int k = 0; k < n - 1; k++) {
                                v += j == k ? 0.7 : 0.1 * (j + 1);
                            }
                        }
                        coeffs[c++] = v * scale;
                        coeffs[c++] = i + 1;
                        for (int k = 0; k < n; k++) {
                            coeffs[c++] = k == j ? 1.0 : 0.0;
                        }
                    }
                    in[i] = 3.0 + i;
                }
                PolyMap map = polyMap(n, coeffs, "IterInverse=1");
                double[] back = tran(map, tran(map, in, true), false);
                String test = "Dependent " + n + "-D PolyMap scaled by " + scale;
                checks.add(() -> assertTrue(Arrays.stream(back).allMatch(v -> v == BAD), test));
            }
        }
        assertAll(checks);
    }

    /**
     * The Jacobian of this ChebyMap is singular at the middle of its box, where the iterative inverse
     * starts. That must be recognised whatever the ratio between the units of the two outputs.
     */
    @Test
    void aChebyMapLeavesASingularStartingPointWhateverItsUnits() {
        double[] in = {33.0, 17.0};
        List<Executable> checks = new ArrayList<>();
        for (int k = 1; k <= 12; k++) {
            double[] coeffs = {
                0.3, 1.0, 1.0, 0.0, 0.7, 1.0, 0.0, 1.0, -0.1, 1.0, 2.0, 0.0, 0.3 * k, 2.0, 1.0, 0.0, 0.7 * k, 2.0, 0.0,
                1.0, -0.1 * k, 2.0, 0.0, 2.0
            };
            ChebyMap map = new ChebyMap(2, 2, 6, coeffs, 0, null, d(0.0, 0.0), d(40.0, 20.0), null, null);
            map.set("IterInverse=1,NiterInverse=50,TolInverse=1.0E-10");
            double[] out = tran(map, in, true);
            double[] back = tran(map, out, false);
            double[] out2 = tran(map, back, true);
            String test = "ChebyMap with output 2 scaled by " + k;
            double tol = 1.0E-8 * k;
            checks.add(() -> {
                assertNotEquals(BAD, back[0], test);
                assertNotEquals(BAD, back[1], test);
                assertEquals(out[0], out2[0], 1.0E-8, test);
                assertEquals(out[1], out2[1], tol, test);
            });
        }
        assertAll(checks);
    }

    /** The quadratic fit to a Mapping does not depend on the size of the region or on its distance from the origin. */
    @Test
    void aQuadraticFitDoesNotDependOnTheSizeOrOriginOfTheRegion() {
        for (double h : d(10.0, 1.0E-3, 1.0E-6, 1.0E6)) {
            for (double offset : d(0.0, 10.0, 1.0E3, 1.0E4)) {
                checkQuadraticFit(h, h * offset);
            }
        }
    }

    private static void checkQuadraticFit(double h, double x0) {
        String test = "a region of " + h + " at " + x0;
        double y0 = -0.5 * x0;
        double[] rows = {
            1.0 / h, 1.0, 1.0, 0.0,
            0.2 / h, 1.0, 0.0, 1.0,
            0.1 / (h * h), 1.0, 2.0, 0.0,
            1.0 / h, 2.0, 0.0, 1.0,
            0.1 / (h * h), 2.0, 1.0, 1.0,
            0.3 / (h * h), 2.0, 0.0, 2.0
        };
        Mapping map = new CmpMap(new ShiftMap(d(-x0, -y0)), new PolyMap(2, 2, 6, rows, 0, null), true);
        double[][] fit = map.quadApprox(d(x0 - h, y0 - h), d(x0 + h, y0 + h), 10, 10);
        assertNotNull(fit, test + ": there is no fit");
        assertTrue(fit[1][0] <= 1.0E-6, test + ": RMS residual " + fit[1][0]);
        for (int ix = -2; ix <= 2; ix++) {
            for (int iy = -2; iy <= 2; iy++) {
                double x = x0 + 0.5 * h * ix;
                double y = y0 + 0.5 * h * iy;
                double[] want = tran(map, d(x, y), true);
                for (int k = 0; k < 2; k++) {
                    double[] f = Arrays.copyOfRange(fit[0], 6 * k, 6 * k + 6);
                    double got = f[0] + f[1] * x + f[2] * y + f[3] * x * y + f[4] * x * x + f[5] * y * y;
                    assertEquals(want[k], got, 1.0E-6, test);
                }
            }
        }
    }

    /**
     * Flux is conserved by multiplying by the determinant of the matrix that relates the two grids, which
     * is tiny if one is much finer than the other: a fine pixel has {@code s} cubed of the value of the
     * coarse pixel that it falls in. The shift puts the fine pixels on both sides of a boundary between
     * two coarse pixels.
     */
    @Test
    void fluxIsConservedWhateverTheSizesOfThePixels() {
        int[] lfine = {1, 1, 1};
        int[] ufine = {8, 8, 8};
        int[] lcoarse = {-20, -20, -20};
        int[] ucoarse = {20, 20, 20};
        double[] coarse = new double[41 * 41 * 41];
        Arrays.fill(coarse, 1.0);
        ResampleFlags flags = new ResampleFlags();
        flags.setConserveFlux(true);
        RebinFlags seqFlags = new RebinFlags();
        seqFlags.setRebinInit(true);
        seqFlags.setRebinEnd(true);
        seqFlags.setConserveFlux(true);
        for (double s : d(1.0, 1.0E-3, 1.0E-7, 1.0E-9)) {
            double[] matrix = {0.8 * s, 0.6 * s, 0.0, -0.6 * s, 0.8 * s, 0.0, 0.0, 0.0, s};
            Mapping map = new CmpMap(new MatrixMap(3, 3, 0, matrix), new ShiftMap(d(0.5, 0.5, 0.0)), true);
            // A coarse pixel has the volume of 1/s**3 fine pixels, so has that many times the value of each.
            double[] ones = new double[8 * 8 * 8];
            Arrays.fill(ones, 1.0);
            double[] sum = new double[41 * 41 * 41];
            map.rebinSeqD(
                    0.0,
                    3,
                    lfine,
                    ufine,
                    ones,
                    null,
                    Mapping.Spreader.nearest(),
                    seqFlags,
                    0.1,
                    100,
                    BAD,
                    3,
                    lcoarse,
                    ucoarse,
                    lfine,
                    ufine,
                    sum,
                    null,
                    new double[41 * 41 * 41],
                    new long[1]);
            int ngood = 0;
            for (double v : sum) {
                if (v != BAD) {
                    assertEquals(1.0, v * s * s * s, 1.0E-6, "rebinSeq, scale " + s);
                    ngood++;
                }
            }
            assertTrue(ngood > 0, "rebinSeq, scale " + s);

            map.invert();
            double[] fine = new double[8 * 8 * 8];
            map.resampleD(
                    3,
                    lcoarse,
                    ucoarse,
                    coarse,
                    null,
                    Mapping.Interpolator.nearest(),
                    flags,
                    0.1,
                    100,
                    BAD,
                    3,
                    lfine,
                    ufine,
                    lfine,
                    ufine,
                    fine,
                    null);
            for (double v : fine) {
                assertEquals(1.0, v / (s * s * s), 1.0E-6, "scale " + s);
            }
        }
    }
}
