package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * A FITS header with a SIP distortion gives the right positions, whichever {@code A} and {@code B}
 * coefficients it has: a translation of C {@code ast_tester/testfitssip.c}, each of whose functions
 * is a test here.
 *
 * <p>The SIP convention describes a distortion as a correction. If {@code (u,v)} is the offset of a
 * pixel from the reference pixel, the distorted offset is
 *
 * <pre>
 * U = u + sum( A_p_q * u^p * v^q )
 * V = v + sum( B_p_q * u^p * v^q )
 * </pre>
 *
 * <p>and the header may also describe the opposite direction:
 *
 * <pre>
 * u = U + sum( AP_p_q * U^p * V^q )
 * v = V + sum( BP_p_q * U^p * V^q )
 * </pre>
 *
 * <p>A coefficient that is not in the header is zero. The first term of each expression is not a
 * coefficient, so it does not depend on what is in the header. The tests read headers with various
 * sets of coefficients and compare the positions with those that they find themselves, from these
 * expressions and the definition of the TAN projection. They also check the {@code A_ORDER}, {@code
 * B_ORDER}, {@code AP_ORDER} and {@code BP_ORDER} keywords in the headers that a write creates: the
 * convention gives each a value of at least 2, and other software may need both keywords of a pair
 * even if one of the two axes has no coefficients.
 *
 * <p>The names of the cases and the tolerances are those of the C. The failures are collected, so
 * that a test reports all of them.
 */
class FitsSipTest {

    private static final double BAD = AstObject.AST__BAD;
    private static final double DD2R = 0.017453292519943295;

    /** The number of pixels on each axis. */
    private static final int NPIX = 100;

    /** The reference pixel, which is not at the centre of the image and is different on the two axes. */
    private static final double CRPIX1 = 40.5;

    private static final double CRPIX2 = 55.0;

    /** The pixel size in degrees. */
    private static final double CDELT1 = -0.01;

    private static final double CDELT2 = 0.01;

    /** The celestial coordinates of the reference point in degrees. */
    private static final double CRVAL1 = 10.0;

    private static final double CRVAL2 = 20.0;

    /** The number of positions checked on each axis of the image. */
    private static final int NPOS = 5;

    /** The largest acceptable error, in pixels, for a position that is given exactly by the header. */
    private static final double TOL = 1.0E-8;

    /** The same for a position that involves a transformation which AST finds itself, by iteration. */
    private static final double ITERTOL = 1.0E-7;

    /** The same for a header that has been written, in which the matrix includes some of the distortion. */
    private static final double MATTOL = 1.0E-6;

    /** The same for an inverse that AST finds by fitting a polynomial, inside the image. */
    private static final double FITTOL = 1.0E-3;

    /** The same within a tenth of the width of the image from its edge. */
    private static final double EDGETOL = 1.0E-2;

    /** The four sets of coefficients. */
    private static final int A = 0;

    private static final int B = 1;
    private static final int AP = 2;
    private static final int BP = 3;

    private static final String[] SET_NAME = {"A", "B", "AP", "BP"};

    /** A coefficient of a SIP polynomial: its set, the powers of u and v (or U and V), and its value. */
    private static final class Coeff {
        final int set;
        final int p;
        final int q;
        final double value;

        Coeff(int set, int p, int q, double value) {
            this.set = set;
            this.p = p;
            this.q = q;
            this.value = value;
        }
    }

    private static final List<Coeff> NOSIP = Collections.emptyList();

    private final List<String> failures = new ArrayList<>();

    @AfterEach
    void everyCheckPassed() {
        assertEquals("", String.join("\n", failures));
    }

    // The annotation the check asks for is Error Prone's own, which is not on the class path.
    @SuppressWarnings("AnnotateFormatMethod")
    private void fail(String test, String format, Object... args) {
        failures.add(test + ": " + String.format(Locale.ROOT, format, args));
    }

    private static Coeff c(int set, int p, int q, double value) {
        return new Coeff(set, p, q, value);
    }

    private static List<Coeff> sip(Coeff... coeffs) {
        return Arrays.asList(coeffs);
    }

    /**
     * The quadratic coefficients selected by the bits of {@code mask}. {@code first} is A for the
     * forward polynomials and AP for the inverse ones. Every coefficient is different, so none can be
     * mistaken for another.
     */
    private static List<Coeff> quadratics(int first, int mask) {
        List<Coeff> out = new ArrayList<>();
        Coeff[] all = {
            c(first, 2, 0, 1.0E-4), c(first, 0, 2, -0.7E-4), c(first + 1, 2, 0, 0.5E-4), c(first + 1, 0, 2, -1.3E-4)
        };
        for (int bit = 0; bit < all.length; bit++) {
            if ((mask >> bit & 1) == 1) {
                out.add(all[bit]);
            }
        }
        return out;
    }

    /** The names of the coefficients in a list. */
    private static String describe(List<Coeff> sip) {
        if (sip.isEmpty()) {
            return "no coefficients";
        }
        List<String> names = new ArrayList<>();
        for (Coeff c : sip) {
            names.add(SET_NAME[c.set] + "_" + c.p + "_" + c.q);
        }
        return String.join(" ", names);
    }

    private static int count(List<Coeff> sip, int set) {
        int n = 0;
        for (Coeff c : sip) {
            if (c.set == set) {
                n++;
            }
        }
        return n;
    }

    /** Puts a card in front of the current one, its value given as text. */
    private static void put(FitsChan fc, String keyword, String value) {
        fc.putFits(String.format(Locale.ROOT, "%-8s= %s", keyword, value), false);
    }

    private static void put(FitsChan fc, String keyword, int value) {
        put(fc, keyword, Integer.toString(value));
    }

    private static void put(FitsChan fc, String keyword, double value) {
        put(fc, keyword, CFormat.format("%.17g", value));
    }

    /**
     * Appends the cards of one axis description. {@code s} is the letter of an alternate description, or
     * an empty string for the primary one.
     */
    private static void putAxes(FitsChan fc, String s, List<Coeff> sip) {
        put(fc, "CTYPE1" + s, "'RA---TAN-SIP'");
        put(fc, "CTYPE2" + s, "'DEC--TAN-SIP'");
        put(fc, "CRPIX1" + s, CRPIX1);
        put(fc, "CRPIX2" + s, CRPIX2);
        put(fc, "CDELT1" + s, CDELT1);
        put(fc, "CDELT2" + s, CDELT2);
        put(fc, "CRVAL1" + s, CRVAL1);
        put(fc, "CRVAL2" + s, CRVAL2);
        put(fc, "RADESYS" + s, "'ICRS'");
        for (int set = A; set <= BP; set++) {
            int order = 0;
            for (Coeff c : sip) {
                if (c.set == set) {
                    put(fc, SET_NAME[set] + "_" + c.p + "_" + c.q + s, c.value);
                    order = Math.max(order, c.p + c.q);
                }
            }
            if (order != 0) {
                put(fc, SET_NAME[set] + "_ORDER" + s, order);
            }
        }
    }

    /**
     * A FitsChan that holds a header with the given coefficients. If {@code alt} is not null, the header
     * also has an alternate axis description "A" with those coefficients.
     */
    private static FitsChan header(List<Coeff> sip, List<Coeff> alt) {
        FitsChan fc = new FitsChan();
        put(fc, "NAXIS", 2);
        put(fc, "NAXIS1", NPIX);
        put(fc, "NAXIS2", NPIX);
        putAxes(fc, "", sip);
        if (alt != null) {
            putAxes(fc, "A", alt);
        }
        fc.clear("Card");
        return fc;
    }

    /** A FitsChan to write to, with the given settings and image size. */
    private static FitsChan target(String settings, int npix) {
        FitsChan fc = new FitsChan();
        fc.set(settings);
        put(fc, "NAXIS1", npix);
        put(fc, "NAXIS2", npix);
        return fc;
    }

    /** The value of the polynomial for one of the four sets of coefficients. */
    private static double poly(List<Coeff> sip, int set, double x, double y) {
        double sum = 0.0;
        for (Coeff c : sip) {
            if (c.set == set) {
                sum += c.value * Math.pow(x, c.p) * Math.pow(y, c.q);
            }
        }
        return sum;
    }

    /**
     * The celestial coordinates, in radians, at a distorted offset from the reference pixel: the
     * equations that define a gnomonic projection.
     */
    private static double[] sky(double udist, double vdist) {
        double xi = CDELT1 * udist * DD2R;
        double eta = CDELT2 * vdist * DD2R;
        double lat0 = CRVAL2 * DD2R;
        double den = Math.cos(lat0) - eta * Math.sin(lat0);
        return new double[] {
            CRVAL1 * DD2R + Math.atan2(xi, den),
            Math.atan2(Math.sin(lat0) + eta * Math.cos(lat0), Math.sqrt(xi * xi + den * den))
        };
    }

    /**
     * The distance in pixels between two positions on the sky that are close to each other. A bad
     * position is a long way from anywhere.
     */
    private static double skyDistance(double lon1, double lat1, double lon2, double lat2) {
        if (lon1 == BAD || lat1 == BAD) {
            return Double.POSITIVE_INFINITY;
        }
        return Math.hypot(Math.IEEEremainder(lon1 - lon2, 360.0 * DD2R) * Math.cos(lat2), lat1 - lat2)
                / (CDELT2 * DD2R);
    }

    /** The distance between two pixel positions, the first of which may be bad. */
    private static double pixelDistance(double x1, double y1, double x2, double y2) {
        return x1 == BAD || y1 == BAD ? Double.POSITIVE_INFINITY : Math.hypot(x1 - x2, y1 - y2);
    }

    /**
     * Checks that a Mapping from pixel to celestial coordinates applies the A and B polynomials of a
     * header. If {@code invtol} is not zero, the Mapping must also recover the pixel positions, to within
     * that many pixels.
     */
    private void checkForward(String test, Mapping map, List<Coeff> sip, double tol, double invtol) {
        int n = NPOS * NPOS;
        double[] x = new double[n];
        double[] y = new double[n];
        for (int i = 0; i < n; i++) {
            x[i] = 1.0 + (i % NPOS) * (NPIX - 1.0) / (NPOS - 1.0);
            int row = i / NPOS;
            y[i] = 1.0 + row * (NPIX - 1.0) / (NPOS - 1.0);
        }
        double[][] out = map.tran2(n, x, y, true);
        double maxdist = 0.0;
        for (int i = 0; i < n; i++) {
            double u = x[i] - CRPIX1;
            double v = y[i] - CRPIX2;
            double[] want = sky(u + poly(sip, A, u, v), v + poly(sip, B, u, v));
            maxdist = Math.max(maxdist, skyDistance(out[0][i], out[1][i], want[0], want[1]));
        }
        if (isOver(maxdist, tol)) {
            fail(test, "sky positions are wrong by up to %g pixels", maxdist);
        }
        if (invtol > 0.0) {
            double[][] back = map.tran2(n, out[0], out[1], false);
            double maxinv = 0.0;
            for (int i = 0; i < n; i++) {
                maxinv = Math.max(maxinv, pixelDistance(back[0][i], back[1][i], x[i], y[i]));
            }
            if (isOver(maxinv, invtol)) {
                fail(test, "pixel positions are not recovered: they are wrong by up to %g pixels", maxinv);
            }
        }
    }

    /** Whether an error is larger than a limit, or is not a number. */
    private static boolean isOver(double error, double limit) {
        return Double.isNaN(error) || error > limit;
    }

    /**
     * Checks that the inverse of a Mapping from pixel to celestial coordinates applies the AP and BP
     * polynomials of a header, to within {@code tol} pixels. If {@code fwdtol} is not zero, the forward
     * transformation must also give the original sky positions for the pixel positions that the
     * polynomials give, to within that many pixels.
     */
    private void checkInverse(String test, Mapping map, List<Coeff> sip, double tol, double fwdtol) {
        int n = NPOS * NPOS;
        double[] lon = new double[n];
        double[] lat = new double[n];
        double[] x = new double[n];
        double[] y = new double[n];
        for (int i = 0; i < n; i++) {
            double udist = ((i % NPOS) / (NPOS - 1.0) - 0.4) * NPIX;
            int row = i / NPOS;
            double vdist = (row / (NPOS - 1.0) - 0.55) * NPIX;
            double[] pos = sky(udist, vdist);
            lon[i] = pos[0];
            lat[i] = pos[1];
            x[i] = CRPIX1 + udist + poly(sip, AP, udist, vdist);
            y[i] = CRPIX2 + vdist + poly(sip, BP, udist, vdist);
        }
        double[][] out = map.tran2(n, lon, lat, false);
        double maxdist = 0.0;
        for (int i = 0; i < n; i++) {
            maxdist = Math.max(maxdist, pixelDistance(out[0][i], out[1][i], x[i], y[i]));
        }
        if (isOver(maxdist, tol)) {
            fail(test, "pixel positions are wrong by up to %g pixels", maxdist);
        }
        if (fwdtol > 0.0) {
            double[][] fwd = map.tran2(n, x, y, true);
            double maxfwd = 0.0;
            for (int i = 0; i < n; i++) {
                maxfwd = Math.max(maxfwd, skyDistance(fwd[0][i], fwd[1][i], lon[i], lat[i]));
            }
            if (isOver(maxfwd, fwdtol)) {
                fail(test, "sky positions are not recovered: they are wrong by up to %g pixels", maxfwd);
            }
        }
    }

    /** The FrameSet read from a header, or null, with a failure reported, if there is none. */
    private FrameSet readHeader(String test, FitsChan fc) {
        AstObject obj;
        try {
            obj = fc.read();
        } catch (AstException e) {
            fail(test, "error %d was reported when the header was read", e.getStatus());
            return null;
        }
        if (!(obj instanceof FrameSet)) {
            fail(test, "the header was not read");
            return null;
        }
        return (FrameSet) obj;
    }

    /** A case of a test, in which an error that is reported is a failure. */
    private void guard(String test, Runnable body) {
        try {
            body.run();
        } catch (AstException e) {
            fail(test, "error %d was reported: %s", e.getStatus(), e.getMsgText());
        }
    }

    /** Whether the write put the FrameSet in the header; it is a failure if not. */
    private boolean write(String test, FitsChan fc, FrameSet fs) {
        if (fc.write(fs) != 1) {
            fail(test, "the header was not written");
            return false;
        }
        fc.clear("Card");
        return true;
    }

    /** Whether a header has a card with the given keyword. */
    private static boolean hasCard(FitsChan fc, String keyword) {
        fc.clear("Card");
        boolean found = fc.findFits(keyword, false) != null;
        fc.clear("Card");
        return found;
    }

    /** The Mapping from pixel coordinates to the Frame that has a given Ident, or null. */
    private static Mapping identMapping(FrameSet fs, String ident) {
        for (int i = 1; i <= fs.getNframe(); i++) {
            if (ident.equals(fs.getFrame(i).getIdent())) {
                return fs.getMapping(FrameSet.AST__BASE, i);
            }
        }
        return null;
    }

    /**
     * Checks the keywords that give the orders of the polynomials in a header that was written. If the
     * header has coefficients for either axis in some direction, both orders must be there. Each must be
     * that of the highest order coefficient for the axis, or 2 if that is larger. If the header has no
     * such coefficients, neither may be there. The keywords have no alternate form, so they must allow
     * for the coefficients of every axis description. {@code sip} and {@code alt} hold the A and B
     * coefficients that the primary description and alternate description "A" should have.
     */
    private void checkOrders(String test, FitsChan fc, List<Coeff> sip, List<Coeff> alt) {
        int[][] ncoeff = new int[4][2];
        int[] maxpow = new int[4];
        Integer[] order = new Integer[4];
        for (int set = A; set <= BP; set++) {
            maxpow[set] = 2;
            for (int ialt = 0; ialt < 2; ialt++) {
                for (int p = 0; p <= 9; p++) {
                    for (int q = 0; q <= 9; q++) {
                        if (hasCard(fc, SET_NAME[set] + "_" + p + "_" + q + (ialt == 1 ? "A" : ""))) {
                            ncoeff[set][ialt]++;
                            maxpow[set] = Math.max(maxpow[set], p + q);
                        }
                    }
                }
            }
            fc.clear("Card");
            order[set] = fc.getFitsI(SET_NAME[set] + "_ORDER");
        }

        for (int set = A; set <= BP; set++) {
            int first = set - set % 2;
            if (ncoeff[first][0] + ncoeff[first][1] + ncoeff[first + 1][0] + ncoeff[first + 1][1] == 0) {
                if (order[set] != null) {
                    fail(test, "%s_ORDER is in a header with no such coefficients", SET_NAME[set]);
                }
            } else if (order[set] == null) {
                fail(test, "there is no %s_ORDER", SET_NAME[set]);
            } else if (order[set] != maxpow[set]) {
                fail(test, "%s_ORDER is %d, not %d", SET_NAME[set], order[set], maxpow[set]);
            }
        }

        for (int set = A; set <= B; set++) {
            if (ncoeff[set][0] != count(sip, set) || ncoeff[set][1] != count(alt, set)) {
                fail(
                        test,
                        "there are %d and %d %s coefficients in the primary and alternate descriptions, not %d and %d",
                        ncoeff[set][0],
                        ncoeff[set][1],
                        SET_NAME[set],
                        count(sip, set),
                        count(alt, set));
            }
        }
    }

    /**
     * Every combination of the quadratic terms that depend on one axis, in the primary description. The
     * alternate description has the terms that the primary one does not.
     */
    @Test
    void forward() {
        for (int mask = 0; mask < 16; mask++) {
            List<Coeff> sip = quadratics(A, mask);
            List<Coeff> alt = quadratics(A, 15 - mask);
            String test = describe(sip);
            guard(test, () -> {
                FrameSet fs = readHeader(test, header(sip, alt));
                if (fs != null) {
                    checkForward(test, fs, sip, TOL, FITTOL);
                    String alttest = describe(alt) + " in an alternate description";
                    Mapping map = identMapping(fs, "A");
                    if (map != null) {
                        checkForward(alttest, map, alt, TOL, FITTOL);
                    } else {
                        fail(alttest, "there is no Frame for it");
                    }
                }
            });

            // Write the primary description to another header, and read it back.
            String written = describe(sip) + ", written by astWrite";
            guard(written, () -> {
                FrameSet fs = readHeader(written, header(sip, null));
                FitsChan fc = target("Encoding=FITS-WCS,SipOK=1", NPIX);
                if (fs != null && write(written, fc, fs)) {
                    checkOrders(written, fc, sip, NOSIP);
                    fc.clear("Card");
                    FrameSet fs2 = readHeader(written, fc);
                    if (fs2 != null) {
                        checkForward(written, fs2, sip, ITERTOL, FITTOL);
                    }
                }
            });
        }
    }

    /** Terms that involve the other axis, or both. */
    @Test
    void cross() {
        List<List<Coeff>> sips = Arrays.asList(
                sip(c(A, 1, 1, 1.0E-4)),
                sip(c(B, 1, 1, 1.0E-4)),
                sip(c(A, 1, 1, 1.0E-4), c(B, 1, 1, -0.7E-4)),
                sip(c(A, 0, 1, 1.0E-2)),
                sip(c(B, 1, 0, 1.0E-2)),
                sip(c(A, 0, 1, 1.0E-2), c(B, 1, 0, -0.7E-2)),
                sip(c(A, 1, 0, 1.0E-2), c(B, 0, 1, -0.7E-2)));
        for (List<Coeff> sip : sips) {
            String test = describe(sip);
            guard(test, () -> {
                FrameSet fs = readHeader(test, header(sip, null));
                if (fs != null) {
                    checkForward(test, fs, sip, TOL, FITTOL);
                }
            });
        }
    }

    /** The polynomials for the inverse direction. */
    @Test
    void inverse() {
        // Used as they are supplied, with and without polynomials for the forward direction.
        for (boolean fwd : new boolean[] {false, true}) {
            for (int mask = 1; mask < 16; mask++) {
                List<Coeff> sip = new ArrayList<>();
                if (fwd) {
                    sip.add(c(A, 1, 1, 1.0E-4));
                    sip.add(c(B, 1, 1, -0.7E-4));
                }
                sip.addAll(quadratics(AP, mask));
                String test = describe(sip);
                guard(test, () -> {
                    FitsChan fc = header(sip, null);
                    fc.set("SipReplace=0");
                    FrameSet fs = readHeader(test, fc);
                    if (fs != null) {
                        checkInverse(test, fs, sip, TOL, 0.0);
                        if (fwd) {
                            checkForward(test, fs, sip, TOL, 0.0);
                        } else if (fs.getI("TranForward") != 0) {
                            fail(
                                    test,
                                    "the forward transformation is defined, but the header has no coefficients for it");
                        }
                    }
                });
            }
        }

        // By default, a header that has polynomials only for the inverse direction is given a forward
        // transformation that is found from them by iteration. The last two cases have a cross term for
        // one axis and nothing for the other.
        for (int mask = 1; mask < 18; mask++) {
            List<Coeff> sip = mask < 16 ? quadratics(AP, mask) : sip(c(mask == 16 ? AP : BP, 1, 1, 1.0E-4));
            String test = describe(sip) + " with a forward transformation found by iteration";
            guard(test, () -> {
                FrameSet fs = readHeader(test, header(sip, null));
                if (fs != null) {
                    checkInverse(test, fs, sip, TOL, ITERTOL);
                }
            });
        }

        // The inverse of a header that has none is found by iteration.
        for (int mask = 1; mask < 16; mask++) {
            List<Coeff> sip = quadratics(A, mask);
            String test = describe(sip) + " and no inverse";
            guard(test, () -> {
                FitsChan fc = header(sip, null);
                fc.set("SipReplace=0");
                FrameSet fs = readHeader(test, fc);
                if (fs != null) {
                    checkForward(test, fs, sip, TOL, ITERTOL);
                }
            });
        }
    }

    /**
     * The largest error in pixels when a Mapping transforms the pixel positions of an image of the given
     * size, and of the given margin around it, to the sky and back.
     */
    private static double roundTrip(Mapping map, int npix, double margin) {
        double[] x = new double[121];
        double[] y = new double[121];
        for (int i = 0; i < 121; i++) {
            x[i] = 0.5 - margin + (i % 11) * (npix + 2.0 * margin) / 10.0;
            int row = i / 11;
            y[i] = 0.5 - margin + row * (npix + 2.0 * margin) / 10.0;
        }
        double[][] out = map.tran2(121, x, y, true);
        double[][] back = map.tran2(121, out[0], out[1], false);
        double maxdist = 0.0;
        for (int i = 0; i < 121; i++) {
            maxdist = Math.max(maxdist, pixelDistance(back[0][i], back[1][i], x[i], y[i]));
        }
        return maxdist;
    }

    private static final String[] CUBIC_NAME = {"0_2", "0_3", "1_1", "1_2", "2_0", "2_1", "3_0"};
    private static final double[] CUBIC_VALUE = {
        2.9656E-06, 3.7746E-09, 2.1886E-05, -1.6847E-07, -2.3863E-05, -8.561E-09, -1.4172E-07
    };

    /**
     * A FitsChan that holds a header with a strong cubic distortion. If {@code poor} is set it also has AP
     * and BP coefficients that just reverse the signs of A and B, which is only a rough inverse. The
     * coefficients are multiplied by {@code scale}. There are no NAXIS keywords if {@code naxis1} is zero.
     */
    private static FitsChan cubicHeader(
            double crpix1, double crpix2, boolean poor, double scale, int naxis1, int naxis2) {
        FitsChan fc = new FitsChan();
        if (naxis1 != 0) {
            put(fc, "NAXIS", 2);
            put(fc, "NAXIS1", naxis1);
            put(fc, "NAXIS2", naxis2);
        }
        put(fc, "CTYPE1", "'RA---TAN-SIP'");
        put(fc, "CTYPE2", "'DEC--TAN-SIP'");
        put(fc, "CRPIX1", crpix1);
        put(fc, "CRPIX2", crpix2);
        put(fc, "CD1_1", -0.0003);
        put(fc, "CD1_2", 0.0001);
        put(fc, "CD2_1", 0.0001);
        put(fc, "CD2_2", 0.0003);
        put(fc, "CRVAL1", 202.5);
        put(fc, "CRVAL2", 47.2);
        put(fc, "RADESYS", "'ICRS'");
        for (int axis = 0; axis < 2; axis++) {
            String ab = axis == 0 ? "A" : "B";
            put(fc, ab + "_ORDER", 3);
            if (poor) {
                put(fc, ab + "P_ORDER", 3);
            }
            for (int i = 0; i < CUBIC_NAME.length; i++) {
                double value = scale * (axis == 0 ? 1.0 : 0.7) * CUBIC_VALUE[i];
                put(fc, ab + "_" + CUBIC_NAME[i], value);
                if (poor) {
                    put(fc, ab + "P_" + CUBIC_NAME[i], -value);
                }
            }
        }
        fc.clear("Card");
        return fc;
    }

    /**
     * The inverse of a distortion that a low order polynomial cannot describe exactly, and the header
     * that a write creates for it.
     */
    @Test
    void accuracy() {
        double[][] crpix = {{128.0, 128.0}, {1.0, 256.0}, {600.0, 128.0}, {-400.0, 700.0}};
        for (double[] ref : crpix) {
            for (boolean poor : new boolean[] {false, true}) {
                for (int replace = 1; replace >= -1; replace--) {
                    String test = "a cubic distortion with CRPIX = (" + ref[0] + "," + ref[1] + ")"
                            + (poor ? ", a poor AP and BP" : "") + ", SipReplace = " + replace;
                    int rep = replace;
                    guard(test, () -> checkAccuracy(test, ref, poor, rep));
                }
            }
        }
    }

    private void checkAccuracy(String test, double[] ref, boolean poor, int replace) {
        FitsChan fc = cubicHeader(ref[0], ref[1], poor, 1.0, 256, 256);
        if (replace != 1) {
            fc.set("SipReplace=" + replace);
        }
        FrameSet fs = readHeader(test, fc);
        if (fs == null) {
            return;
        }

        // The inverse is exact unless it is a polynomial.
        if (replace != 0 || !poor) {
            double dist = roundTrip(fs, 256, 0.0);
            if (isOver(dist, replace == 1 ? FITTOL : ITERTOL)) {
                fail(test, "pixel positions are not recovered: they are wrong by up to %g pixels", dist);
            }
        }

        // Write it to another header. The reference pixel must not change.
        FitsChan out = target("Encoding=FITS-WCS,SipOK=1,FitsDigits=17", 256);
        if (!write(test, out, fs)) {
            return;
        }
        double crpix1 = out.getFitsF("CRPIX1");
        out.clear("Card");
        double crpix2 = out.getFitsF("CRPIX2");
        if (isOver(Math.abs(crpix1 - ref[0]), ITERTOL) || isOver(Math.abs(crpix2 - ref[1]), ITERTOL)) {
            fail(test, "the reference pixel in the header written by astWrite is (%.9g,%.9g)", crpix1, crpix2);
        }

        // Read the new header using its AP and BP coefficients. The sky positions must be the original ones.
        // The coefficients must be accurate, unless they are those of the original header.
        out.set("SipReplace=0");
        if (!hasCard(out, "AP_ORDER")) {
            fail(test, "astWrite put no AP coefficients in the header");
        }
        FrameSet fs2 = readHeader(test, out);
        if (fs2 == null) {
            return;
        }
        double[] x = new double[121];
        double[] y = new double[121];
        for (int j = 0; j < 121; j++) {
            x[j] = 0.5 + (j % 11) * 25.6;
            int row = j / 11;
            y[j] = 0.5 + row * 25.6;
        }
        double[][] pos1 = fs.tran2(121, x, y, true);
        double[][] pos2 = fs2.tran2(121, x, y, true);
        double maxdist = 0.0;
        for (int j = 0; j < 121; j++) {
            maxdist = Math.max(maxdist, skyDistance(pos1[0][j], pos1[1][j], pos2[0][j], pos2[1][j]));
        }
        if (isOver(maxdist, ITERTOL)) {
            fail(
                    test,
                    "sky positions given by the header written by astWrite are wrong by up to %g pixels",
                    maxdist * CDELT2 / 3.0E-4);
        }
        if (replace != 0 || !poor) {
            double dist = roundTrip(fs2, 256, 0.0);
            if (isOver(dist, FITTOL)) {
                fail(test, "the AP and BP coefficients written by astWrite are wrong by up to %g pixels", dist);
            }
        }
    }

    /**
     * The AP and BP coefficients that a write fits to a distortion must be accurate over the whole image,
     * however strong the distortion is, or be left out.
     */
    @Test
    void strong() {
        int[] nfound = {0};
        int[] nscale = {0};
        for (int scale = 2; scale <= 30; scale++) {
            String test = "a distortion " + scale + " times larger, written by astWrite";
            FitsChan in = cubicHeader(128.0, 128.0, false, scale, 256, 256);
            guard(test, () -> {
                in.set("SipReplace=-1");
                FrameSet fs = readHeader(test, in);
                FitsChan fc = target("Encoding=FITS-WCS,SipOK=1,SipReplace=0,FitsDigits=17", 256);
                if (fs != null && write(test, fc, fs)) {
                    nscale[0]++;
                    boolean found = hasCard(fc, "AP_ORDER");
                    FrameSet fs2 = readHeader(test, fc);
                    if (found) {
                        nfound[0]++;
                        if (fs2 != null) {
                            double dist = roundTrip(fs2, 256, 0.0);
                            if (isOver(dist, EDGETOL)) {
                                fail(test, "AP and BP are wrong by up to %g pixels", dist);
                            }
                        }
                    }
                }
            });
        }
        if (nfound[0] == 0 || nfound[0] == nscale[0]) {
            fail(
                    "strong distortions",
                    "%d of %d headers have AP and BP, but only some of them should",
                    nfound[0],
                    nscale[0]);
        }
    }

    /**
     * The number of coefficients that the PolyMap in a Mapping has for the inverse transformation, or -1
     * if there is no PolyMap.
     */
    private static int inverseTerms(Mapping map) {
        if (map instanceof PolyMap) {
            return ((PolyMap) map).polyCoeffs(false).length / 4;
        }
        if (map instanceof FrameSet) {
            return inverseTerms(((FrameSet) map).getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT));
        }
        if (map instanceof CmpMap) {
            Mapping[] parts = map.decompose(new boolean[1], new boolean[2]);
            int result = inverseTerms(parts[0]);
            return result < 0 ? inverseTerms(parts[1]) : result;
        }
        return -1;
    }

    /**
     * How the inverse transformation is found. A polynomial is fitted if SipReplace is positive, the image
     * is large enough and the fit is good. Otherwise, the inverse is found by iteration, and must then be
     * exact for any position, since nothing is known about which positions will be used.
     */
    @Test
    void method() {
        // SipReplace, NAXIS1 (zero if the header has no image size), NAXIS2, ZNAXIS1 (zero if the image is not
        // compressed), the factor by which to multiply the distortion, and whether a polynomial is fitted.
        int[][] cases = {
            {1, 256, 256, 0, 1, 1},
            {5, 256, 256, 0, 1, 1},
            {-1, 256, 256, 0, 1, 0},
            {-5, 256, 256, 0, 1, 0},
            {0, 256, 256, 0, 1, 0},
            {1, 0, 0, 0, 1, 0},
            {1, 1, 1, 0, 1, 0},
            {1, 256, 1, 0, 1, 0},
            {1, 24, 256, 0, 1, 0},

            // NAXIS1 and NAXIS2 are the size of the table that holds a compressed image.
            {1, 120, 256, 256, 1, 1},
            {1, 8, 256, 256, 1, 1},

            // No polynomial is accurate enough for a distortion as strong as this.
            {1, 256, 256, 0, 10, 0}
        };
        for (int[] k : cases) {
            boolean fitted = k[5] == 1;
            String test = "SipReplace = " + k[0] + " for an image of " + (k[3] != 0 ? k[3] : k[1]) + " by " + k[2]
                    + " with a distortion " + k[4] + " times larger";
            guard(test, () -> {
                FitsChan fc = cubicHeader(128.0, 128.0, false, k[4], k[1], k[2]);
                if (k[3] != 0) {
                    put(fc, "ZIMAGE", "T");
                    put(fc, "ZNAXIS", 2);
                    put(fc, "ZNAXIS1", k[3]);
                    put(fc, "ZNAXIS2", k[2]);
                    fc.clear("Card");
                }
                fc.set("SipReplace=" + k[0]);
                FrameSet fs = readHeader(test, fc);
                if (fs == null) {
                    return;
                }
                int nterm = inverseTerms(fs);
                if ((nterm > 0) != fitted) {
                    fail(test, "the PolyMap has %d coefficients for its inverse", nterm);
                }
                double dist = roundTrip(fs, 256, 0.0);
                if (isOver(dist, fitted ? FITTOL : ITERTOL)) {
                    fail(test, "pixel positions are wrong by up to %g pixels", dist);
                }
                dist = roundTrip(fs, 256, 25.6);
                if (isOver(dist, fitted ? EDGETOL : ITERTOL)) {
                    fail(test, "pixel positions near the edge of the image are wrong by up to %g pixels", dist);
                }
            });
        }
    }

    /**
     * The header that a write creates must give the original positions if the polynomials are unusual. A
     * constant term moves the position that has the CRVAL coordinates away from the reference pixel, and a
     * coefficient of -1 for the main term of a polynomial removes the linear term, so that the inverse is
     * undefined at the reference pixel.
     */
    @Test
    void written() {
        checkWritten(sip(c(A, 0, 0, 5.0), c(A, 2, 0, 1.0E-4), c(B, 0, 0, -3.0)), " ", FITTOL);

        // The same, with an inverse that is used as supplied.
        checkWritten(
                sip(c(A, 0, 0, 5.0), c(A, 2, 0, 1.0E-4), c(B, 0, 0, -3.0), c(AP, 0, 0, -4.9975), c(BP, 0, 0, 3.0)),
                "SipReplace=0",
                0.0);
        checkWritten(sip(c(A, 1, 0, -1.0), c(A, 0, 2, 1.0E-4), c(B, 0, 1, -1.0), c(B, 2, 0, 1.0E-4)), " ", 0.0);
    }

    private void checkWritten(List<Coeff> sip, String attrs, double invtol) {
        String test = describe(sip);
        guard(test, () -> {
            FitsChan fc = header(sip, null);
            fc.set(attrs);
            FrameSet fs = readHeader(test, fc);
            if (fs == null) {
                return;
            }
            checkForward(test, fs, sip, TOL, invtol);
            String written = test + ", written by astWrite";
            FitsChan out = target("Encoding=FITS-WCS,SipOK=1,FitsDigits=17", NPIX);
            if (write(written, out, fs)) {
                FrameSet fs2 = readHeader(written, out);
                if (fs2 != null) {
                    checkForward(written, fs2, sip, MATTOL, invtol);
                }
            }
        });
    }

    /**
     * The coefficients that are of second order or higher. The others change the reference pixel and the
     * matrix in a header that is written, so there are no SIP keywords for them.
     */
    private static List<Coeff> highOrder(List<Coeff> sip) {
        List<Coeff> high = new ArrayList<>();
        for (Coeff c : sip) {
            if (c.p + c.q > 1) {
                high.add(c);
            }
        }
        return high;
    }

    /**
     * The constant and linear terms of A and B are not allowed in a SIP header, so a write must move them
     * into CRPIX and the matrix. If the header has its own inverse, and it is used, AP and BP must change
     * to match. The inverses here are not close to the inverse of A and B, so that the test fails if the
     * header has anything other than an equivalent of the original polynomial.
     */
    @Test
    void linear() {
        List<List<Coeff>> sips = Arrays.asList(
                sip(c(A, 0, 0, 5.0), c(A, 2, 0, 1.0E-4), c(B, 0, 0, -3.0), c(AP, 0, 0, -4.0), c(BP, 1, 2, 2.0E-6)),
                sip(
                        c(A, 1, 0, 1.0E-2),
                        c(A, 0, 1, -2.0E-2),
                        c(B, 1, 0, 3.0E-2),
                        c(B, 0, 2, 1.0E-4),
                        c(AP, 3, 1, 1.0E-8),
                        c(BP, 0, 2, -1.0E-4)),
                sip(
                        c(A, 0, 0, 2.0),
                        c(A, 0, 1, 1.0E-2),
                        c(A, 1, 2, 1.0E-6),
                        c(B, 0, 1, -3.0E-2),
                        c(B, 1, 1, 1.0E-4),
                        c(AP, 1, 0, 1.0E-2),
                        c(AP, 2, 2, -1.0E-8),
                        c(BP, 1, 1, -2.0E-4)));
        for (List<Coeff> sip : sips) {
            String test = describe(sip) + ", written by astWrite";
            guard(test, () -> {
                FitsChan in = header(sip, null);
                in.set("SipReplace=0");
                FrameSet fs = readHeader(test, in);
                FitsChan fc = target("Encoding=FITS-WCS,SipOK=1,SipReplace=0,FitsDigits=17", NPIX);
                if (fs == null || !write(test, fc, fs)) {
                    return;
                }
                for (String banned : new String[] {"A_0_0", "A_1_0", "A_0_1", "B_0_0", "B_1_0", "B_0_1"}) {
                    if (hasCard(fc, banned)) {
                        fail(test, "the header has an %s", banned);
                    }
                }
                FrameSet fs2 = readHeader(test, fc);
                if (fs2 != null) {
                    checkForward(test, fs2, sip, MATTOL, 0.0);
                    checkInverse(test, fs2, sip, MATTOL, 0.0);
                }
            });
        }
    }

    /**
     * The keywords that give the orders of the polynomials, in other headers that are written: the
     * coefficients in the primary description and in alternate description "A", and the orders in an old
     * header that is written over (zero if there is none).
     */
    @Test
    void orders() {
        checkOldOrders(sip(c(A, 1, 0, 1.0E-2), c(B, 0, 2, 1.0E-4)), NOSIP, 0);
        checkOldOrders(sip(c(A, 0, 2, 1.0E-4), c(B, 0, 1, 1.0E-2)), NOSIP, 0);
        checkOldOrders(sip(c(A, 1, 0, 1.0E-2), c(B, 0, 1, -0.7E-2)), NOSIP, 0);
        checkOldOrders(sip(c(A, 0, 0, 1.0E-4), c(B, 0, 2, 1.0E-4)), NOSIP, 0);
        checkOldOrders(sip(c(A, 0, 0, 1.0E-4)), NOSIP, 0);
        checkOldOrders(sip(c(A, 3, 0, 1.0E-6)), NOSIP, 0);
        checkOldOrders(sip(c(A, 3, 0, 1.0E-6), c(B, 0, 2, 1.0E-4)), NOSIP, 0);
        checkOldOrders(sip(c(A, 2, 0, 1.0E-4)), NOSIP, 5);
        checkOldOrders(NOSIP, sip(c(A, 2, 0, 1.0E-4)), 0);
        checkOldOrders(sip(c(A, 3, 0, 1.0E-6), c(B, 0, 3, 1.0E-6)), sip(c(A, 2, 0, 1.0E-4)), 0);
        checkOldOrders(sip(c(A, 2, 0, 1.0E-4), c(B, 0, 3, 1.0E-6)), sip(c(A, 3, 0, 1.0E-6), c(B, 0, 2, 1.0E-4)), 0);
    }

    private void checkOldOrders(List<Coeff> sip, List<Coeff> alt, int old) {
        String test = describe(sip) + ", written by astWrite" + (old != 0 ? " over an old header" : "")
                + (alt.isEmpty() ? "" : ", with an alternate description that has " + describe(alt));
        guard(test, () -> {
            FrameSet fs = readHeader(test, header(sip, alt.isEmpty() ? null : alt));
            FitsChan fc = target("Encoding=FITS-WCS,SipOK=1", NPIX);
            if (old != 0) {
                put(fc, "A_ORDER", old);
                put(fc, "B_ORDER", old);
            }
            if (fs == null || !write(test, fc, fs)) {
                return;
            }
            checkOrders(test, fc, highOrder(sip), highOrder(alt));
            fc.clear("Card");
            FrameSet fs2 = readHeader(test, fc);
            if (fs2 == null) {
                return;
            }
            checkForward(test, fs2, sip, ITERTOL, FITTOL);
            if (!alt.isEmpty()) {
                Mapping map = identMapping(fs2, "A");
                if (map != null) {
                    checkForward(test, map, alt, ITERTOL, FITTOL);
                } else {
                    fail(test, "there is no Frame for the alternate description");
                }
            }
        });
    }
}
