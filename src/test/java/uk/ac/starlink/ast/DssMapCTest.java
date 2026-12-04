package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * A DssMap read from a dump, the only way to make one: a translation of C {@code
 * ast_tester/testdssmap.c}, which Rust {@code tests/test_dssmap.rs} also translates. The dump of
 * the C fixture {@code serialisation/c_dssmap.ast} loads; pixel positions on the plate transform to
 * C's sky positions and back; a sky position on the far side of the sky from the plate centre, which
 * a plate cannot show, and a pixel position too large for the plate solution to evaluate are bad; a
 * dump with a required value missing, with numbers of inputs and outputs other than two, or with a
 * plate centre or pixel offsets too large for the DSS FITS keywords is refused; a pixel size of zero
 * loads but gives bad pixel positions; and a DssMap absorbs a WinMap in front of it only when the
 * new pixel offsets are a whole number of pixels that an integer can hold.
 *
 * <p>Each dump the C test reads is checked, as C checks it, through {@link CHardening}, which also
 * checks that the dump is the one C read and that the messages are C's. The tolerances are C's: 1e-12
 * radians on the sky and 1e-8 pixels, both far above the rounding of the plate solution's few
 * dozen operations.
 */
class DssMapCTest {

    private static final double BAD = AstObject.AST__BAD;

    private static final String T = "testdssmap";

    /** The plate centre of the DssMap in the fixture, in radians. */
    private static final double PLATE_RA = 2.827237465568411;

    private static final double PLATE_DEC = -1.0518122540502668;

    private static final String FIXTURE = Fixtures.read("serialisation/c_dssmap.ast");

    /**
     * C's {@code set_line}: {@link #FIXTURE} with the line holding the item called {@code key}
     * replaced by {@code text}, which may be empty to remove the item.
     */
    private static String setLine(String key, String text) {
        int pos = FIXTURE.indexOf(" " + key + " = ");
        assertTrue(pos >= 0, key);
        int bol = FIXTURE.lastIndexOf('\n', pos) + 1;
        int eol = FIXTURE.indexOf('\n', pos);
        return FIXTURE.substring(0, bol) + text + FIXTURE.substring(eol + 1);
    }

    private static Mapping dss() {
        Mapping map = (Mapping) CHardening.assertAccepted(T, 0, FIXTURE, "DssMap");
        assertEquals(2, map.getNin());
        assertEquals(2, map.getNout());
        return map;
    }

    /**
     * C's {@code check_tran}: transforms (xin, yin) in direction {@code forward}, which must give
     * (xwant, ywant) to within {@code tol}, or bad values on both axes if {@code xwant} is bad.
     */
    private static void checkTran(
            String what, Mapping map, boolean forward, double xin, double yin, double xwant, double ywant, double tol) {
        double[][] out = map.tran2(1, new double[] {xin}, new double[] {yin}, forward);
        double xout = out[0][0];
        double yout = out[1][0];
        String got = what + " gave (" + xout + "," + yout + "), expected (" + xwant + "," + ywant + ")";
        if (xwant == BAD) {
            assertTrue(xout == BAD && yout == BAD, got);
        } else {
            assertTrue(
                    xout != BAD && yout != BAD && Math.abs(xout - xwant) <= tol && Math.abs(yout - ywant) <= tol, got);
        }
    }

    /** Pixel positions on the plate transform to the expected sky positions, and back again. */
    @Test
    void positionsOnThePlateTransformBothWays() {
        Mapping dss = dss();
        checkTran(
                "the sky position of pixel (1,1)", dss, true, 1.0, 1.0, 2.824323657534715, -1.050832220924965, 1.0e-12);
        checkTran(
                "the sky position of pixel (1000,1000)",
                dss,
                true,
                1000.0,
                1000.0,
                2.8080654084049983,
                -1.0425371444459393,
                1.0e-12);
        checkTran(
                "the pixel position of the first sky position",
                dss,
                false,
                2.824323657534715,
                -1.050832220924965,
                1.0,
                1.0,
                1.0e-8);
        checkTran(
                "the pixel position of the second sky position",
                dss,
                false,
                2.8080654084049983,
                -1.0425371444459393,
                1000.0,
                1000.0,
                1.0e-8);
    }

    /**
     * A plate shows only the half of the sky on the same side as its centre: the point opposite the
     * plate centre, the pole in the other hemisphere, and a point on the equator more than 90
     * degrees from the centre have no pixel position. A pixel position so large that the plate
     * solution overflows has no sky position.
     */
    @Test
    void positionsThePlateCannotShowAreBad() {
        Mapping dss = dss();
        checkTran(
                "the pixel position of the point opposite the plate centre",
                dss,
                false,
                PLATE_RA + Math.PI,
                -PLATE_DEC,
                BAD,
                BAD,
                0.0);
        checkTran("the pixel position of the far pole", dss, false, 0.0, Math.PI / 2, BAD, BAD, 0.0);
        checkTran("the pixel position of a point on the far side of the sky", dss, false, 0.0, 0.0, BAD, BAD, 0.0);
        checkTran("the sky position of an enormous pixel position", dss, true, 1.0e300, 1.0e300, BAD, BAD, 0.0);
    }

    /** A copy is equal to the original. */
    @Test
    void aCopyIsEqual() {
        Mapping dss = dss();
        assertTrue(dss.copy().astEqual(dss));
    }

    /**
     * A dump is refused if a required value is missing, if the numbers of inputs and outputs are
     * not two, or if the plate centre or pixel offsets are too large for the DSS FITS keywords, which
     * hold the pixel offsets and the hours and degrees of the plate centre as integers.
     */
    @Test
    void dumpsTheLoaderRefuses() {
        int rdErr = AstException.AST__RDERR;
        int ldErr = AstException.AST__LDERR;
        CHardening.assertRejected(T, 1, setLine("PltRA", ""), rdErr);
        CHardening.assertRejected(T, 2, setLine("XPixSz", ""), rdErr);
        CHardening.assertRejected(T, 3, setLine("AMDY5", ""), rdErr);
        CHardening.assertRejected(T, 4, setLine("Nin", " Nin = 3\n Nout = 2\n"), ldErr);
        CHardening.assertRejected(T, 5, setLine("Nin", " Nin = 2\n Nout = 1\n"), ldErr);
        CHardening.assertRejected(T, 6, setLine("CNPix1", " CNPix1 = 1e300\n"), ldErr);
        CHardening.assertRejected(T, 7, setLine("CNPix2", " CNPix2 = -3e9\n"), ldErr);
        CHardening.assertRejected(T, 8, setLine("PltRA", " PltRA = 1e300\n"), ldErr);
        CHardening.assertRejected(T, 9, setLine("PltDec", " PltDec = -1e300\n"), ldErr);
    }

    /**
     * A pixel size of zero cannot be divided into a distance on the plate, so a DssMap that has
     * one loads but gives bad pixel positions.
     */
    @Test
    void aPixelSizeOfZeroGivesBadPixelPositions() {
        Mapping zero = (Mapping) CHardening.assertAccepted(T, 10, setLine("XPixSz", " XPixSz = 0\n"), "DssMap");
        checkTran(
                "the pixel position given by a DssMap with a pixel size of zero",
                zero,
                false,
                PLATE_RA,
                PLATE_DEC,
                BAD,
                BAD,
                0.0);
    }

    /** C's {@code check_same}: two Mappings give the same sky positions for a set of pixel positions. */
    private static void checkSame(String what, Mapping map1, Mapping map2) {
        double[] xin = {1.0, 250.0, -300.0, 1000.0};
        double[] yin = {1.0, -125.0, 750.0, 1000.0};
        double[][] a = map1.tran2(4, xin, yin, true);
        double[][] b = map2.tran2(4, xin, yin, true);
        for (int i = 0; i < 4; i++) {
            assertTrue(
                    a[0][i] != BAD
                            && a[1][i] != BAD
                            && Math.abs(a[0][i] - b[0][i]) <= 1.0e-9
                            && Math.abs(a[1][i] - b[1][i]) <= 1.0e-9,
                    what + " differ at (" + xin[i] + "," + yin[i] + "): (" + a[0][i] + "," + a[1][i] + ") and ("
                            + b[0][i] + "," + b[1][i] + ")");
        }
    }

    /**
     * C's {@code check_merge}: a WinMap that doubles both pixel axes and then shifts them by {@code
     * shift}, in front of the DssMap, simplifies to a Mapping of class {@code cls} that transforms
     * positions as the combination does.
     */
    private static void checkMerge(String what, Mapping dss, double shift, String cls) {
        WinMap winmap = new WinMap(
                2, new double[] {0.0, 0.0}, new double[] {1.0, 1.0}, new double[] {shift, shift}, new double[] {
                    shift + 2.0, shift + 2.0
                });
        CmpMap cmpmap = new CmpMap(winmap, dss, true);
        Mapping simple = cmpmap.simplify();
        assertNotNull(simple, what);
        assertEquals(cls, simple.astClass(), what);
        // The largest shift moves the positions checkSame uses far off the plate, where the two
        // Mappings need not agree to the same accuracy, so only the others are compared.
        if (Math.abs(shift) < 1.0e6) {
            checkSame(what, cmpmap, simple);
        }
    }

    /**
     * A DssMap absorbs a WinMap in front of it by changing its pixel sizes and offsets, but only if
     * the new offsets are whole numbers of pixels, since the DSS FITS keywords hold them as
     * integers. The offsets in the fixture are 4201 pixels, so doubling the pixel coordinates and
     * adding half a pixel gives new offsets of 2101 pixels; adding three quarters of a pixel instead
     * gives a fraction of a pixel, and adding 2e10 pixels more pixels than an integer can hold.
     */
    @Test
    void aWinMapIsAbsorbedOnlyForWholeOffsetsAnIntegerHolds() {
        Mapping dss = dss();
        checkMerge("a DssMap and a WinMap giving whole pixel offsets", dss, 0.5, "DssMap");
        checkMerge("a DssMap and a WinMap giving fractional pixel offsets", dss, 0.75, "CmpMap");
        checkMerge("a DssMap and a WinMap giving enormous pixel offsets", dss, 2.0e10 + 0.5, "CmpMap");
        assertInstanceOf(DssMap.class, dss);
    }
}
