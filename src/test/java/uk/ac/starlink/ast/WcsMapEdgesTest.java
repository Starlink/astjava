package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import org.junit.jupiter.api.Test;

/**
 * The tests of Rust {@code tests/test_wcsmap_edges.rs}: WcsMap projections at face centres, poles,
 * longitude edges, non-default projection parameters and native coordinates a little past a
 * limit, the points where the wcslib code AST carries has differed from upstream.
 *
 * <p>C ancestor: {@code reference/starlink-ast/ast_tester/testwcsmap.c}. Every case is that file's,
 * with its wanted values and tolerances, which are upstream wcslib 8.10's output for the same
 * projection and parameters unless a comment says otherwise. As there, cases are written in
 * degrees and a WcsMap works in radians on both sides. A failing case fails the test with its
 * label, where the C records the failure and carries on to the next case.
 */
class WcsMapEdgesTest {

    private static final double BAD = AstObject.AST__BAD;

    /** C's {@code AST__DD2R}: degrees to radians. */
    private static final double DD2R = Math.PI / 180.0;

    /** C's {@code AST__DR2D}: radians to degrees. */
    private static final double DR2D = 180.0 / Math.PI;

    /** A WcsMap of the projection with longitude axis 1 and latitude axis 2, and the settings {@code pv}. */
    private static WcsMap wcsmap(int type, String pv) {
        WcsMap map = new WcsMap(2, type, 1, 2);
        if (!pv.isEmpty()) {
            map.set(pv);
        }
        return map;
    }

    /** Transforms one point, forward when {@code forward} is true. */
    private static double[] tran(WcsMap map, boolean forward, double a, double b) {
        double[][] out = map.tran2(1, new double[] {a}, new double[] {b}, forward);
        return new double[] {out[0][0], out[1][0]};
    }

    /**
     * Compares one output (radians, or {@code AST__BAD}) with a wanted value (degrees, or {@code
     * AST__BAD} to require a bad output). A zero tolerance asks for the converted value to equal the
     * wanted one.
     */
    private static void checkValue(String label, String which, double got, double want, double tol) {
        if (want == BAD) {
            if (got != BAD) {
                fail(label + ": " + which + " is " + got * DR2D + ", wanted bad");
            }
            return;
        }
        if (got == BAD) {
            fail(label + ": " + which + " is bad, wanted " + want);
        }
        double deg = got * DR2D;
        boolean bad = tol == 0.0 ? deg != want : Double.isNaN(deg) || Math.abs(deg - want) > tol;
        if (bad) {
            fail(label + ": " + which + " is " + deg + ", wanted " + want + " (tolerance " + tol + ")");
        }
    }

    /** Native spherical (phi, theta) to projection plane (x, y), with separate tolerances on x and y. */
    private static void checkFwdXy(
            String label,
            int type,
            String pv,
            double phi,
            double theta,
            double xWant,
            double xTol,
            double yWant,
            double yTol) {
        double[] xy = tran(wcsmap(type, pv), true, phi * DD2R, theta * DD2R);
        checkValue(label, "x", xy[0], xWant, xTol);
        checkValue(label, "y", xy[1], yWant, yTol);
    }

    /** Native spherical (phi, theta) to projection plane (x, y). */
    private static void checkFwd(
            String label, int type, String pv, double phi, double theta, double xWant, double yWant, double tol) {
        checkFwdXy(label, type, pv, phi, theta, xWant, tol, yWant, tol);
    }

    /** Projection plane (x, y) to native spherical (phi, theta). */
    private static void checkRev(
            String label, int type, String pv, double x, double y, double phiWant, double thetaWant, double tol) {
        double[] pt = tran(wcsmap(type, pv), false, x * DD2R, y * DD2R);
        checkValue(label, "phi", pt[0], phiWant, tol);
        checkValue(label, "theta", pt[1], thetaWant, tol);
    }

    /** Forward then reverse, passing the forward's radians straight back, and checks the reverse's (phi, theta). */
    private static void checkRoundTrip(
            String label, int type, String pv, double phi, double theta, double phiWant, double thetaWant, double tol) {
        WcsMap map = wcsmap(type, pv);
        double[] xy = tran(map, true, phi * DD2R, theta * DD2R);
        assertTrue(xy[0] != BAD && xy[1] != BAD, label + ": the forward projection was bad");
        double[] pt = tran(map, false, xy[0], xy[1]);
        checkValue(label, "phi", pt[0], phiWant, tol);
        checkValue(label, "theta", pt[1], thetaWant, tol);
    }

    /**
     * Forward then reverse at a pole. The longitude of a pole is arbitrary, so only theta is
     * compared; phi must not be bad or a NaN.
     */
    private static void checkPoleRoundTrip(String label, int type, String pv, double phi, double theta, double tol) {
        WcsMap map = wcsmap(type, pv);
        double[] xy = tran(map, true, phi * DD2R, theta * DD2R);
        assertTrue(xy[0] != BAD && xy[1] != BAD, label + ": the forward projection was bad");
        double[] pt = tran(map, false, xy[0], xy[1]);
        assertNotEquals(BAD, pt[0], label + ": phi at the pole is bad");
        assertFalse(Double.isNaN(pt[0]), label + ": phi at the pole is a NaN");
        checkValue(label, "theta", pt[1], theta, tol);
    }

    /**
     * QSC, face 4. Within about 0.008 degrees of the face centre the forward projection takes a
     * small-angle branch, which squared the longitude offset where it should have taken it once.
     */
    @Test
    void qscNearFace4Centre() {
        int qsc = WcsMap.AST__QSC;
        checkFwd("qsc face 4 centre", qsc, "", -90.005, 0.0, 269.9948691392351, 0.0, 1.0e-10);
        checkRev("qsc face 4 centre reverse", qsc, "", 269.9948691392351, 0.0, -90.005, 0.0, 1.0e-9);
        checkFwd("qsc face 4 near", qsc, "", -89.995, 0.004, 270.00573448754045, 0.004757997190007863, 1.0e-10);
        checkRev("qsc face 4 near reverse", qsc, "", 270.00573448754045, 0.004757997190007863, -89.995, 0.004, 1.0e-9);
    }

    /** HPX polar zone with an odd H, the polar zone's extent for H other than 4, and a point on a facet edge. */
    @Test
    void hpxPolarZoneAndFacetEdges() {
        int hpx = WcsMap.AST__HPX;
        String h3k3 = "PV2_1=3,PV2_2=3";
        String h4k4 = "PV2_1=4,PV2_2=4";
        // The facet centre was computed with floor(... + 1/2), an integer division that added
        // nothing.
        checkFwd("hpx H=3 K=3 south pole", hpx, h3k3, -180.0, -90.0, -120.0, -120.0, 1.0e-10);
        checkFwd("hpx H=4 K=4 south pole", hpx, h4k4, -131.9, -90.0, -90.0, -112.5, 1.0e-10);
        // The polar zone extends to (K+1)/2 facets of 180/H degrees, not to a fixed 90 degrees,
        // which is only right for H = 4.
        checkRev("hpx H=3 K=3 polar zone", hpx, h3k3, -0.4, -119.5, -48.00000000000017, -89.61015084735652, 1.0e-9);
        // A point on a facet edge, where (x - x_c)/sigma reaches 180/H only up to rounding.
        checkFwd("hpx facet edge", hpx, "", 90.0, -89.26, 134.28818979161747, -89.28818979161747, 1.0e-10);
        checkRev("hpx facet edge reverse", hpx, "", 134.28818979161747, -89.28818979161747, 90.0, -89.26, 1.0e-9);
    }

    /**
     * HPX at the pole: the forward projection puts it at the apex of the facet, and the reverse must
     * accept it rather than reject sigma = 0.
     */
    @Test
    void hpxPoleAtFacetApex() {
        int hpx = WcsMap.AST__HPX;
        double[][] cases = {{-180.0, -135.0}, {-45.0, -45.0}, {0.0, 45.0}, {90.0, 135.0}};
        for (double[] c : cases) {
            double phi = c[0];
            double x = c[1];
            String label = "hpx pole phi=" + phi;
            checkFwd(label, hpx, "", phi, -90.0, x, -90.0, 1.0e-10);
            checkRev(label + " reverse", hpx, "", x, -90.0, x, -90.0, 1.0e-10);
        }
    }

    /**
     * HPX pole through a WcsMap, which converts x and y to radians and back: for these H and K that
     * leaves y a few ULP from the pole's, so sigma is about 1e-16 rather than 0, or y is just beyond
     * the polar zone.
     */
    @Test
    void hpxPoleRoundTripNonDefaultHK() {
        int hpx = WcsMap.AST__HPX;
        checkPoleRoundTrip("hpx H=3 K=3 north pole", hpx, "PV2_1=3,PV2_2=3", 60.0, 90.0, 1.0e-10);
        checkPoleRoundTrip("hpx H=3 K=1 south pole", hpx, "PV2_1=3,PV2_2=1", -120.0, -90.0, 1.0e-10);
        checkPoleRoundTrip("hpx H=3 K=6 north pole", hpx, "PV2_1=3,PV2_2=6", 0.0, 90.0, 1.0e-10);
        checkPoleRoundTrip("hpx H=6 K=1 north pole", hpx, "PV2_1=6,PV2_2=1", 30.0, 90.0, 1.0e-10);
    }

    /**
     * HPX polar zone at native longitude +180: the facet arithmetic puts it beyond x = 180, and
     * wcslib folds it back to 360 - x so that it lands on the facet it belongs to.
     */
    @Test
    void hpxPhiPlus180() {
        int hpx = WcsMap.AST__HPX;
        checkFwd("hpx phi=+180 north pole", hpx, "", 180.0, 90.0, 135.0, 90.0, 1.0e-10);
        checkFwd("hpx phi=+180 north", hpx, "", 180.0, 60.0, 163.52885682970026, 61.471143170299726, 1.0e-10);
        checkFwd("hpx phi=+180 south", hpx, "", 180.0, -60.0, 163.52885682970026, -61.471143170299726, 1.0e-10);
        checkFwd("hpx phi=+180 south pole", hpx, "", 180.0, -90.0, 135.0, -90.0, 1.0e-10);
        checkFwd(
                "hpx H=3 K=3 phi=+180",
                hpx,
                "PV2_1=3,PV2_2=3",
                180.0,
                60.0,
                158.03847577293368,
                81.9615242270663,
                1.0e-10);
        checkFwd("hpx H=4 K=4 phi=+180", hpx, "PV2_1=4,PV2_2=4", 180.0, -60.0, 180.0, -79.55771365940052, 1.0e-10);
    }

    /**
     * ZPN with a degree-2 polynomial: beyond the turning point of r(theta) the projection folds back
     * on itself, and the point is on the far side. wcslib reports it as bad at every degree.
     */
    @Test
    void zpnDegree2FarSide() {
        checkFwd(
                "zpn degree 2 far side",
                WcsMap.AST__ZPN,
                "PV2_1=1.27118,PV2_2=-0.210643",
                5.4085552,
                -89.2063216,
                BAD,
                BAD,
                0.0);
    }

    /**
     * PCO within 1e-4 degrees of the equator: cot(theta) is huge and 1 - cos(phi*sin(theta))
     * cancels, so y must come from a series instead.
     */
    @Test
    void pcoNearEquator() {
        int pco = WcsMap.AST__PCO;
        checkFwd("pco near equator", pco, "", 90.0, 1.0e-9, 90.0, 2.23370055013617e-09, 1.0e-15);
        checkFwd(
                "pco near equator, far from the meridian",
                pco,
                "",
                -170.0,
                -5.0e-5,
                -169.99999999993526,
                -0.0002700860857957293,
                1.0e-12);
    }

    /**
     * COP at the poles. The pole on the same side of the equator as the standard parallels is the
     * apex of the cone, r = 0, and is returned exactly; the other pole is on the far side of the
     * projection and is bad.
     */
    @Test
    void copAtThePoles() {
        int cop = WcsMap.AST__COP;
        String north = "PV2_1=60,PV2_2=0";
        String south = "PV2_1=-45,PV2_2=5";
        checkFwd("cop opposite pole, north parallels", cop, north, -180.0, -90.0, BAD, BAD, 0.0);
        checkFwd("cop opposite pole, south parallels", cop, south, 0.0, 90.0, BAD, BAD, 0.0);
        // At the apex r is exactly zero, so x is exactly zero on any platform; y = Y0 depends on
        // libm and is given a margin of a few hundred ULP.
        checkFwdXy("cop apex, north parallels", cop, north, 37.0, 90.0, 0.0, 0.0, 33.079733725307534, 1.0e-12);
        checkRev("cop apex, north parallels, reverse", cop, north, 0.0, 33.079733725307534, 0.0, 90.0, 1.0e-12);
        checkFwdXy("cop apex, south parallels", cop, south, 30.0, -90.0, 0.0, 0.0, -57.07775177396628, 1.0e-12);
    }

    /**
     * MER close to the pole, where y = ln(tan(45 + theta/2)) magnifies any error in theta: wcslib's
     * D2R must be (PI/180.0), so that theta*D2R is theta*(pi/180) rather than (theta*pi)/180.
     * Without the parentheses y is 1.5e-6 larger; the tolerance allows for libm differences between
     * platforms.
     */
    @Test
    void merNearPole() {
        checkFwd("mer near pole", WcsMap.AST__MER, "", 0.0, 89.999999, 0.0, 1063.2311737965763, 1.0e-9);
    }

    /**
     * Native coordinates a little past a limit. wcslib sets a longitude or latitude within a
     * per-projection tolerance of a limit to the limit, and rejects one beyond it; the tolerance is
     * 1e-13 degrees for ARC, 1e-12 for PAR and 1e-11 for MOL. Wanted values are wcslib's prjx2s
     * results with bounds checking on.
     */
    @Test
    void nativeCoordinatesPastALimit() {
        int arc = WcsMap.AST__ARC;
        int par = WcsMap.AST__PAR;
        // ARC beyond the antipode: r = 180 + 6e-14 gives a latitude 4 ULP below -90, which is the
        // pole; r = 180 + 2e-13 is beyond the tolerance.
        checkRev("arc 4 ulp past the antipode", arc, "", -180.00000000000006, 0.0, -90.0, -90.0, 0.0);
        checkRev("arc 2e-13 past the antipode", arc, "", -180.0000000000002, 0.0, BAD, BAD, 0.0);
        // PAR and MOL at phi = -180: the reverse of the forward lands about 9e-14 degrees below
        // -180, three ULP, through rounding alone.
        checkRoundTrip("par round trip at -180", par, "", -180.0, -58.68, -180.0, -58.68, 1.0e-9);
        checkRoundTrip("mol round trip at -180", WcsMap.AST__MOL, "", -180.0, -59.76, -180.0, -59.76, 1.0e-9);
        checkRev("par 5.5e-12 below -180", par, "", -99.29743646562997, -60.26288541919301, BAD, BAD, 0.0);
    }

    /**
     * XPH at the last native longitude below +180: adding 180 to find the facet gives a sum that rounds to
     * 360, but the point is still on the far edge of the last facet. wcslib 8.6 puts it on the near edge, at
     * longitude 90. The wanted values are wcslib's for the previous longitude, 179.99999999999994.
     */
    @Test
    void xphJustBelowLongitude180() {
        int xph = WcsMap.AST__XPH;
        double phi = 179.99999999999997;
        checkFwd("xph phi just below +180, north", xph, "", phi, 60.0, 0.0, 40.34589624756239, 1.0e-10);
        checkFwd("xph phi just below +180, equator", xph, "", phi, 0.0, 31.819805153394675, 95.45941546018386, 1.0e-10);
        checkFwd("xph phi just below +180, south", xph, "", phi, -60.0, 86.93332436601617, 127.27922061357852, 1.0e-10);
    }

    /**
     * XPH reverse next to the centre, which is the north pole. The distance from the pole must not be found by
     * subtracting from 90, since that gives zero and then a NaN for the longitude, as it does in wcslib 8.6.
     * The reference pixel of an image is often this close to the centre because of rounding errors.
     */
    @Test
    void xphNextToTheCentre() {
        int xph = WcsMap.AST__XPH;
        checkRev("xph next to the centre, x=y", xph, "", 1.0e-15, 1.0e-15, 135.0, 90.0, 1.0e-10);
        checkRev("xph next to the centre", xph, "", -3.0e-15, 1.0e-15, -112.5, 90.0, 1.0e-10);
        checkRev("xph centre", xph, "", 0.0, 0.0, 0.0, 90.0, 1.0e-10);
    }

    /**
     * XPH at the south pole, which is at the tip of each facet, and close to it, where the sine of the latitude
     * does not define the latitude accurately. The wanted value 5e-7 degrees from the pole was found using 50
     * digits.
     */
    @Test
    void xphSouthPole() {
        int xph = WcsMap.AST__XPH;
        double edge = 127.27922027349118;
        checkPoleRoundTrip("xph south pole phi=-135", xph, "", -135.0, -90.0, 1.0e-10);
        checkPoleRoundTrip("xph south pole phi=45", xph, "", 45.0, -90.0, 1.0e-10);
        checkFwd("xph near the south pole", xph, "", -135.0, -89.9999995, -edge, edge, 1.0e-12);
        checkRev("xph near the south pole reverse", xph, "", -edge, edge, -135.0, -89.9999995, 1.0e-10);
        double beyond = 127.27922061357866;
        checkRev("xph 1e-13 beyond the south pole", xph, "", beyond, beyond, 135.0, -90.0, 1.0e-10);
    }

    /**
     * CSC: the polynomials which approximate the projection are evaluated in single precision, but the geometry
     * around them needs double precision. In single precision it is wrong by up to 3 arc-seconds close to a
     * pole, where the latitude is the arc-sine of a value close to 1. The tolerance of 0.02 arc-seconds allows
     * for the rounding of the polynomials, which depends on whether multiply-adds are fused.
     */
    @Test
    void cscGeometryIsInDoublePrecision() {
        int csc = WcsMap.AST__CSC;
        double tol = 5.6e-6;
        checkRev("csc reverse near the south pole", csc, "", 0.05, -89.93, 35.537556454941594, -89.92036478348231, tol);
        checkRev("csc reverse near the north pole", csc, "", -0.25, 89.95, -78.68978458387599, 89.76398130437899, tol);
        checkRev("csc reverse past the north pole", csc, "", 0.05, 90.4, 172.87520974630823, 89.6268175335984, tol);
        checkRev("csc reverse face 1", csc, "", 20.0, -30.0, 18.99137529393292, -27.30802411375251, tol);
        checkRev("csc reverse face 2", csc, "", 100.0, 25.0, 99.35592121115529, 23.33935380953926, tol);
        checkFwd("csc near the north pole", csc, "", 40.0, 89.9, 0.06940846040379256, 89.91728067398071, tol);
        checkFwd("csc face 5", csc, "", 200.0, -70.0, -7.628937363624573, -110.13409852981567, tol);
        checkFwd("csc face 2", csc, "", 100.0, 20.0, 100.72489857673645, 21.587959080934525, tol);
    }

    /**
     * Projects a grid of 5 by 5 positions on the plane, from (x0, y0) to (x1, y1) in degrees, to native
     * coordinates and back, one at a time and in one call, and checks that each is recovered.
     */
    private static void checkPlaneGrid(
            String label, String pv, double x0, double x1, double y0, double y1, double tol) {
        WcsMap map = wcsmap(WcsMap.AST__TPN, pv);
        double[] x = new double[25];
        double[] y = new double[25];
        double[] xin = new double[25];
        double[] yin = new double[25];
        for (int i = 0; i < 5; i++) {
            for (int j = 0; j < 5; j++) {
                int k = 5 * i + j;
                x[k] = x0 + 0.25 * i * (x1 - x0);
                y[k] = y0 + 0.25 * j * (y1 - y0);
                xin[k] = x[k] * DD2R;
                yin[k] = y[k] * DD2R;
            }
        }
        double[][] nat = map.tran2(25, xin, yin, false);
        double[][] together = map.tran2(25, nat[0], nat[1], true);
        for (int k = 0; k < 25; k++) {
            double[] alone = tran(map, true, nat[0][k], nat[1][k]);
            checkValue(label, "x", alone[0], x[k], tol);
            checkValue(label, "y", alone[1], y[k], tol);
            checkValue(label + ", in one call", "x", together[0][k], x[k], tol);
            checkValue(label + ", in one call", "y", together[1][k], y[k], tol);
        }
    }

    /**
     * TPN, whose polynomial is inverted by iteration: the polynomial is that of a chip half a degree from the
     * reference point. The correction is at most 0.04 degrees in the chip, but the individual terms are much
     * larger, so the linear part of the polynomial does not describe it there and the iteration must not begin
     * from the solution of the linear part.
     */
    @Test
    void tpnChipFarFromTheReferencePointIsRecovered() {
        checkPlaneGrid(
                "tpn chip far from the reference point",
                "PV1_0=-0.295878504077707,PV1_1=0.866011183676709,"
                        + "PV1_2=2.26750342356808,PV1_4=0.219348000270931,"
                        + "PV1_5=0.580325418698329,PV1_6=-6.12064826098557,"
                        + "PV1_7=-0.400748913633612,PV1_8=0.199777012808791,"
                        + "PV1_9=-0.91899841611033,PV1_10=5.39787916372972,"
                        + "PV2_0=0.248275105477227,PV2_1=-0.966265659677964,"
                        + "PV2_2=-0.0419135875361023,PV2_4=5.40170768186432,"
                        + "PV2_5=-0.00614867079910255,PV2_6=0.161238624870791,"
                        + "PV2_7=-4.83609948306927,PV2_8=0.305525497073842,"
                        + "PV2_9=-0.458337350267591,PV2_10=0.013775093888852",
                0.003,
                0.489,
                0.24,
                0.5,
                1.0e-9);
    }

    /**
     * TPN with cross terms larger than the linear ones, where the iteration must not begin from the uncorrected
     * position. The grid includes positions where one or both of the coordinates are zero, which can only be
     * found to be some rounding error.
     */
    @Test
    void tpnWithLargeCrossTermsIsRecovered() {
        checkPlaneGrid(
                "tpn large cross terms",
                "PV1_1=1,PV1_2=3,PV1_10=0.3,PV2_1=1,PV2_2=-3,PV2_10=0.3",
                -0.5,
                0.5,
                -0.5,
                0.5,
                1.0e-9);
    }

    /**
     * TPN with the scale of a photographic plate in degrees per millimetre. The grid includes positions where one
     * or both of the coordinates are zero.
     */
    @Test
    void tpnWithThePlateScaleIsRecovered() {
        checkPlaneGrid(
                "tpn plate scale",
                "PV1_0=0.05,PV1_1=0.0187,PV1_2=1E-5,PV1_7=1E-8," + "PV2_0=-0.02,PV2_1=0.0187,PV2_2=-2E-5,PV2_7=1E-8",
                -170.0,
                170.0,
                -170.0,
                170.0,
                1.0e-6);
    }
}
