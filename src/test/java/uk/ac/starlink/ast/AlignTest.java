package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * The Mapping that aligns the pixels of two images: a translation of C's {@code
 * ast_tester/testalign.c}, one test for each of its functions.
 *
 * <p>The Mapping has to be accurate. It should also be simple if the images have the same projection and
 * reference point, since it may be used to transform millions of positions, and a projection takes far
 * longer than a linear Mapping.
 */
class AlignTest {

    /** The number of milliarcseconds in a degree. */
    private static final double MAS = 3.6E6;

    private static void put(FitsChan fc, String keyword, double value, int digits) {
        fc.putFits(pad(keyword) + "= " + CFormat.format("%." + digits + "G", value), false);
    }

    private static String pad(String keyword) {
        return (keyword + "        ").substring(0, 8);
    }

    /**
     * The header of an image with the given projection, reference point, pixel size and orientation, all
     * in degrees. The numbers are written with {@code digits} significant digits.
     */
    private static FitsChan header(String proj, double ra, double dec, double pixel, double angle, int digits) {
        FitsChan fc = new FitsChan();
        double c = pixel * Math.cos(angle * Math.PI / 180.0);
        double s = pixel * Math.sin(angle * Math.PI / 180.0);
        fc.putFits("CTYPE1  = 'RA---" + proj + "'", false);
        fc.putFits("CTYPE2  = 'DEC--" + proj + "'", false);
        put(fc, "CRPIX1", 100.12345678901235, digits);
        put(fc, "CRPIX2", 100.0, digits);
        put(fc, "CRVAL1", ra, digits);
        put(fc, "CRVAL2", dec, digits);
        put(fc, "CD1_1", -c, digits);
        put(fc, "CD1_2", s, digits);
        put(fc, "CD2_1", s, digits);
        put(fc, "CD2_2", c, digits);
        fc.putFits("RADESYS = 'ICRS'", false);
        return fc;
    }

    /** The simplified Mapping from the pixels of one image to the pixels of another. */
    private static Mapping align(String test, FitsChan fc1, FitsChan fc2) {
        FrameSet fs1 = FitsHeaders.readFrameSet(rewound(fc1));
        FrameSet fs2 = FitsHeaders.readFrameSet(rewound(fc2));
        fs1.invert();
        fs2.invert();
        FrameSet cvt = fs1.convert(fs2, "");
        assertNotNull(cvt, test + ": the images cannot be aligned");
        return cvt.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT).simplify();
    }

    private static FitsChan rewound(FitsChan fc) {
        fc.clear("Card");
        return fc;
    }

    private static boolean projects(Mapping map) {
        return map.toString().contains("Begin WcsMap");
    }

    private static double[] tran(Mapping map, double x, double y) {
        double[][] out = map.tran2(1, new double[] {x}, new double[] {y}, true);
        return new double[] {out[0][0], out[1][0]};
    }

    /**
     * Two images that differ only in the position of the reference point. The first is moved by a known
     * distance along one axis.
     */
    @Test
    void aSmallShiftOfTheReferencePointIsNotLost() {
        double[][] image = {
            {200.0, 1.0},
            {200.0, 3.0},
            {200.0, 10.0},
            {14.0, 3.0},
            {0.1, 3.0},
            {0.1, 0.01},
            {1.0E-3, 1.0E-2},
            {1.0E-3, 1.0E-3}
        };
        double ra = 150.0;
        double dec = 32.0;
        List<Executable> checks = new ArrayList<>();
        for (double[] im : image) {
            double pixel = im[0];
            double shift = im[1];
            for (boolean inDec : new boolean[] {false, true}) {
                String test = "shift of " + shift + " mas in " + (inDec ? "Dec" : "RA") + " with pixels of " + pixel;
                double dra = inDec ? 0.0 : shift / MAS / Math.cos(dec * Math.PI / 180.0);
                double ddec = inDec ? shift / MAS : 0.0;
                double dx = inDec ? 0.0 : shift / pixel;
                double dy = inDec ? -shift / pixel : 0.0;
                FitsChan fc1 = header("TAN", ra, dec, pixel / MAS, 0.0, 17);
                FitsChan fc2 = header("TAN", ra + dra, dec + ddec, pixel / MAS, 0.0, 17);
                double[] out = tran(align(test, fc1, fc2), 90.0, 120.0);
                // The values in the header are accurate to about 1.0E-7 milliarcseconds.
                double tol = 1.0E-4 * shift / pixel + 1.0E-6 / pixel;
                checks.add(() -> assertTrue(
                        Math.abs(out[0] - 90.0 - dx) < tol && Math.abs(out[1] - 120.0 - dy) < tol,
                        test + ": the shift is (" + (out[0] - 90.0) + "," + (out[1] - 120.0) + ") pixels, not (" + dx
                                + "," + dy + ")"));
            }
        }
        assertAll(checks);
    }

    /**
     * Two headers for the same image. The second has additional cards that do not change the meaning of
     * the header.
     */
    @Test
    void cardsThatChangeNothingLeaveAUnitMap() {
        Object[][] image = {
            {"TAN", 2.0, "LONPOLE = 180.0"},
            {"TAN", 2.0, "LONPOLE = 180.0", "LATPOLE = 2.0"},
            {"TAN", -40.0, "LONPOLE = 180.0", "LATPOLE = -40.0"},
            {"SIN", 32.0, "PV2_1   = 0.0", "PV2_2   = 0.0"},
            {"SIN", 32.0, "PV2_1   = 0.0", "PV2_2   = 0.0", "LONPOLE = 180.0", "LATPOLE = 32.0"},
            {"ARC", 32.0, "PV1_1   = 0.0", "PV1_2   = 90.0", "PV1_3   = 180.0", "PV1_4   = 32.0"},
            {"CAR", 32.0, "LONPOLE = 0.0", "LATPOLE = 58.0"},
            {"AIT", -32.0, "LONPOLE = 180.0", "LATPOLE = 58.0"},
            {"HPX", 32.0, "LONPOLE = 0.0", "LATPOLE = 58.0", "PV2_1   = 4.0", "PV2_2   = 3.0"},
            {"TSC", 32.0, "LONPOLE = 0.0", "LATPOLE = 58.0"}
        };
        List<Executable> checks = new ArrayList<>();
        for (Object[] im : image) {
            String proj = (String) im[0];
            double dec = (Double) im[1];
            FitsChan fc1 = header(proj, 150.0, dec, 1.0E-4, 20.0, 17);
            FitsChan fc2 = header(proj, 150.0, dec, 1.0E-4, 20.0, 17);
            for (int i = 2; i < im.length; i++) {
                fc2.putFits((String) im[i], false);
            }
            String test = proj + " image with " + im[2] + " and " + (im.length - 3) + " other cards";
            Mapping map = align(test, fc1, fc2);
            checks.add(() -> assertInstanceOf(UnitMap.class, map, test));
        }
        assertAll(checks);
    }

    /**
     * Two headers for the same image, of which the second is like one written by astropy: the values are
     * rounded, and the LONPOLE and LATPOLE keywords are included.
     */
    @Test
    void aHeaderWithRoundedValuesStillGivesALinearMapping() {
        List<Executable> checks = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            String proj = i % 2 == 0 ? "TAN" : "SIN";
            double ra = 359.8765432109877 - 9.123456789012344 * i;
            double dec = -88.76543210987654 + 4.543210987654321 * i;
            double pixel = Math.pow(10.0, -2 - i % 5);
            String test = proj + " image " + i + " at Dec " + dec + " with rounded values";
            FitsChan fc1 = header(proj, ra, dec, pixel, 17.0 * i, 17);
            FitsChan fc2 = header(proj, ra, dec, pixel, 17.0 * i, 14);
            fc2.putFits("LONPOLE = 180.0", false);
            put(fc2, "LATPOLE", dec, 14);
            Mapping map = align(test, fc1, fc2);
            double[] out = tran(map, 1000.0, -500.0);
            checks.add(() -> assertFalse(projects(map), test + ": the Mapping between the pixels is not linear"));
            checks.add(() -> assertTrue(
                    Math.hypot(out[0] - 1000.0, out[1] + 500.0) < 1.0E-5,
                    test + ": the position is (" + out[0] + "," + out[1] + ")"));
        }
        assertAll(checks);
    }

    /** Images whose headers are the same apart from the projection or its parameters. */
    @Test
    void differentProjectionsAreNotCancelled() {
        FitsChan sin = header("SIN", 150.0, 32.0, 1.0E-4, 20.0, 17);
        assertTrue(projects(align("TAN and SIN", header("TAN", 150.0, 32.0, 1.0E-4, 20.0, 17), sin)));
        for (String card : new String[] {"PV2_1   = 0.1", "PV2_2   = 0.1"}) {
            FitsChan slant = header("SIN", 150.0, 32.0, 1.0E-4, 20.0, 17);
            slant.putFits(card, false);
            assertTrue(projects(align(card, header("SIN", 150.0, 32.0, 1.0E-4, 20.0, 17), slant)), card);
        }
    }
}
