package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;

/**
 * Checks that a FITS-WCS header gives the right world coordinates, whatever the number, order and units of
 * its axes: a translation of the functions that the tests of C's {@code ast_tester/testfitsaxes.c} share.
 * The failures are collected, so that a test reports all of them.
 */
final class FitsAxesChecks {

    private static final double BAD = AstObject.AST__BAD;

    /** The number of positions at which each FrameSet is checked. */
    private static final int NPOS = 24;

    /**
     * The largest acceptable error in a world coordinate value, as a fraction of the range of values in the
     * array. A CRPIX value is written to the nearest millionth of a pixel, and most arrays have at least 30
     * pixels on an axis.
     */
    static final double TOL = 1.0E-7;

    /** The same for a look-up table, which is accurate to about a tenth of a pixel. */
    static final double TABTOL = 4.0E-3;

    /** The largest acceptable error in a pixel position found from the world coordinates, in pixels. */
    static final double PIXTOL = 1.0E-4;

    /** The same for a look-up table. */
    static final double TABPIXTOL = 1.0;

    /** The rounding error allowed in a celestial position, in radians. */
    private static final double SKYERR = 1.0E-12;

    /** The rounding error allowed in any other value, as a fraction of the value. */
    private static final double ROUNDERR = 1.0E-14;

    private static final int[] PRIMES = {2, 3, 5, 7};

    private final List<String> failures = new ArrayList<>();

    /** Asserts that no check failed. */
    void assertPassed() {
        assertEquals("", String.join("\n", failures));
    }

    // The annotation the check asks for is Error Prone's own, which is not on the class path.
    @SuppressWarnings("AnnotateFormatMethod")
    void fail(String test, String format, Object... args) {
        failures.add(test + ": " + String.format(java.util.Locale.ROOT, format, args));
    }

    /** Whether an error is larger than a limit, or is not a number. */
    private static boolean isOver(double error, double limit) {
        return Double.isNaN(error) || error > limit;
    }

    /** The pixel to world Mapping. */
    static Mapping mapping(FrameSet fs) {
        return fs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
    }

    /** A FrameSet in which {@code map} goes from pixel coordinates to {@code frame}. */
    static FrameSet frameSet(Mapping map, Frame frame) {
        Frame grid = new Frame(map.getNin());
        grid.setDomain("GRID");
        FrameSet fs = new FrameSet(grid);
        fs.addFrame(FrameSet.AST__BASE, map, frame);
        return fs;
    }

    /**
     * An array with {@code nax} axes made from one that has more. Axis {@code source[j]} of the new array
     * (from 1) is used as axis {@code j} of the original array (from 0). If that is zero, the original array
     * is at position {@code pixel[j]} on the axis. An axis of the new array that is not used has no effect on
     * the world coordinates.
     */
    static FrameSet slice(FrameSet fs, int nax, int[] source, double[] pixel) {
        int nin = fs.getNin();
        int[] inperm = new int[nax];
        int[] outperm = new int[nin];
        for (int i = 0; i < nax; i++) {
            inperm[i] = -1;
        }
        for (int j = nin - 1; j >= 0; j--) {
            outperm[j] = source[j] != 0 ? source[j] : -(j + 1);
            if (source[j] != 0) {
                inperm[source[j] - 1] = j + 1;
            }
        }
        PermMap pm = new PermMap(nax, inperm, nin, outperm, pixel);
        return frameSet(new CmpMap(pm, mapping(fs), true), fs.getFrame(FrameSet.AST__CURRENT));
    }

    /**
     * The dimensions of an array that {@link #slice} makes from one with dimensions {@code full}. An axis
     * that is not used has a single pixel.
     */
    static int[] sliceDim(int nax, int nin, int[] source, int[] full) {
        int[] dim = new int[nax];
        java.util.Arrays.fill(dim, 1);
        for (int j = 0; j < nin; j++) {
            if (source[j] != 0) {
                dim[source[j] - 1] = full[j];
            }
        }
        return dim;
    }

    /**
     * The rounding error to allow in the values on an axis, none of which are larger than {@code value}. A
     * velocity is found from the ratio of two frequencies, so its error depends on the speed of light.
     */
    private static double rounding(Frame frame, int axis, double value) {
        String domain = frame.getC("Domain(" + axis + ")");
        double size = value;
        if ("SKY".equals(domain)) {
            return SKYERR;
        }
        if ("SPECTRUM".equals(domain)) {
            String unit = frame.getC("Unit(" + axis + ")");
            if (unit.isEmpty()) {
                size += 1.0;
            } else if ("m/s".equals(unit)) {
                size += 3.0E8;
            } else if ("km/s".equals(unit)) {
                size += 3.0E5;
            }
        }
        return ROUNDERR * size;
    }

    /**
     * Writes a FrameSet that describes an array with the given dimensions to a FITS-WCS header. A negative
     * dimension is not included in the header, so that the length of the axis is not known. If a dimension is
     * zero, the array has only the axes before that one: the header gives the number of them as the value of
     * NAXIS, and has no NAXISi keywords for the others.
     *
     * @return the header, or null if the FrameSet is not written
     */
    FitsChan writeHeader(String test, FrameSet fs, int[] dim, boolean table) {
        FitsChan fc = new FitsChan();
        fc.setEncoding("FITS-WCS");
        fc.setI("TabOK", table ? 1 : 0);
        int nin = fs.getNin();
        int naxis = 0;
        while (naxis < nin && dim[naxis] != 0) {
            naxis++;
        }
        if (naxis < nin) {
            fc.putFits("NAXIS   = " + naxis, false);
        }
        for (int i = 0; i < naxis; i++) {
            if (dim[i] > 0) {
                fc.putFits("NAXIS" + (i + 1) + "  = " + dim[i], false);
            }
        }
        int before = fc.getNcard();
        try {
            if (fc.write(fs) != 0) {
                return fc;
            }
        } catch (AstException e) {
            fail(test, "the write reported an error: %s", e.getMessage());
            return null;
        }
        if (fc.getNcard() != before) {
            fail(test, "nothing was written, but the FitsChan has %d cards, not %d", fc.getNcard(), before);
        }
        return null;
    }

    /**
     * Checks that the algorithm code in every CTYPE keyword is one that the FITS-WCS standard defines. In a
     * code such as "-F2W", the two letters must be different.
     */
    private void checkCodes(String test, FitsChan fc, int nax) {
        for (int i = 1; i <= nax; i++) {
            fc.clear("Card");
            String value = fc.getFitsS("CTYPE" + i);
            if (value == null) {
                fail(test, "there is no CTYPE%d keyword", i);
            } else if (value.length() == 8 && value.charAt(6) == '2' && value.charAt(5) == value.charAt(7)) {
                fail(test, "CTYPE%d has the value '%s'", i, value);
            }
        }
    }

    /**
     * Positions spread over a box, as C's {@code oracle_sample_points} gives them: the two corners, the
     * position nearest to zero, the centre, and a Halton sequence.
     */
    private static double[][] samplePoints(double[] lo, double[] hi) {
        double[][] out = new double[lo.length][NPOS];
        for (int a = 0; a < lo.length; a++) {
            out[a][0] = lo[a];
            out[a][1] = hi[a];
            out[a][2] = Math.min(Math.max(0.0, lo[a]), hi[a]);
            out[a][3] = 0.5 * (lo[a] + hi[a]);
            for (int i = 4; i < NPOS; i++) {
                double f = 1.0;
                double r = 0.0;
                for (int index = i - 3; index > 0; index /= PRIMES[a]) {
                    f /= PRIMES[a];
                    r += f * (index % PRIMES[a]);
                }
                out[a][i] = lo[a] + r * (hi[a] - lo[a]);
            }
        }
        return out;
    }

    /**
     * Writes a FrameSet that describes an array with the given dimensions to a FITS-WCS header, reads it back,
     * and checks that it gives the original world coordinates, and that they give the original pixel
     * positions. The header may have the axes in a different order. Any pixel axis that the FrameSet does not
     * have is given the value one.
     *
     * @param table whether a look-up table may be used
     * @param tol the largest acceptable error in a world coordinate, as a fraction of the range of values on
     *     the axis
     * @param pixtol the largest acceptable error in a pixel position
     */
    void checkWrite(String test, FrameSet fs, int[] dim, boolean table, double tol, double pixtol) {
        int nin = fs.getNin();
        int nout = fs.getNout();
        int nfail = failures.size();
        FitsChan fc = writeHeader(test, fs, dim, table);
        if (fc == null) {
            if (failures.size() == nfail) {
                fail(test, "the FrameSet was not written");
            }
            return;
        }
        checkCodes(test, fc, nout);
        KeyMap tables = table ? fc.getTables() : null;
        if (tables != null) {
            fc.putTables(tables);
        }
        fc.clear("Card");
        FrameSet fs2;
        try {
            fs2 = (FrameSet) fc.read();
        } catch (AstException e) {
            fail(test, "the header written cannot be read back: %s", e.getMessage());
            return;
        }
        if (fs2 == null || fs2.getNin() != nout || fs2.getNout() != nout) {
            fail(test, "the header written cannot be read back");
            return;
        }

        // The original world coordinates at a set of positions, in the coordinate system and axis order that
        // the header describes.
        double[] lo = new double[nout];
        double[] hi = new double[nout];
        for (int i = 0; i < nout; i++) {
            lo[i] = 1.0;
            hi[i] = i < nin && dim[i] != 0 ? Math.abs(dim[i]) : 1.0;
        }
        double[][] in = samplePoints(lo, hi);
        double[][] world = fs.tranP(NPOS, nin, java.util.Arrays.copyOf(in, nin), true, nout);
        Frame frame = fs2.getFrame(FrameSet.AST__CURRENT);
        FrameSet cvt = fs.getFrame(FrameSet.AST__CURRENT).convert(frame, " ");
        if (cvt == null) {
            fail(test, "the header describes a different coordinate system");
            return;
        }
        double[][] want = cvt.tranP(NPOS, nout, world, true, nout);

        // The world coordinates found from the header, using the Mapping as it was read and then after it has
        // been simplified.
        for (Mapping map : new Mapping[] {mapping(fs2), mapping(fs2).simplify()}) {
            compare(test, frame, map, in, want, tol, pixtol);
        }
    }

    private void compare(
            String test, Frame frame, Mapping map, double[][] in, double[][] want, double tol, double pixtol) {
        int nout = want.length;
        double[][] got = map.tranP(NPOS, nout, in, true, nout);
        for (int i = 0; i < nout; i++) {
            double worst = 0.0;
            double big = 0.0;
            double lo = Double.MAX_VALUE;
            double hi = -Double.MAX_VALUE;
            for (int k = 0; k < NPOS; k++) {
                // A position that is undefined in the FrameSet, such as one in the corner of a map of the
                // whole sky, must also be undefined in the header.
                if (want[i][k] != BAD || got[i][k] != BAD) {
                    worst = Math.max(worst, Math.abs(frame.axDistance(i + 1, want[i][k], got[i][k])));
                    lo = Math.min(lo, want[i][k]);
                    hi = Math.max(hi, want[i][k]);
                    big = Math.max(big, Math.abs(want[i][k]));
                }
            }
            if (isOver(worst, tol * (hi - lo) + rounding(frame, i + 1, big))) {
                fail(test, "the header is wrong by %.2g on axis %d, which has a range of %.2g", worst, i + 1, hi - lo);
            }
        }

        // The original world coordinates should give the original pixel positions.
        if (!map.getTranInverse()) {
            fail(test, "the header has no inverse");
            return;
        }
        double[][] pixel = map.tranP(NPOS, nout, want, false, nout);
        for (int i = 0; i < nout; i++) {
            double worst = 0.0;
            for (int k = 0; k < NPOS; k++) {
                if (want[0][k] != BAD) {
                    worst = Math.max(worst, Math.abs(pixel[i][k] - in[i][k]));
                }
            }
            if (isOver(worst, pixtol)) {
                fail(test, "the inverse of the header is wrong by %.2g pixels on axis %d", worst, i + 1);
            }
        }
    }

    /** Checks that a FrameSet is not written, and that the FitsChan is left as it was, with no error. */
    void checkRefused(String test, FrameSet fs, int... dim) {
        if (writeHeader(test, fs, dim, false) != null) {
            fail(test, "a header was written, which must be wrong");
        }
    }

    /**
     * Checks that a header has the values given by a list of cards. An element of the PC matrix may be missing
     * if it has the default value.
     */
    void checkCards(String test, FitsChan fc, String... want) {
        if (fc == null) {
            fail(test, "the FrameSet was not written");
            return;
        }
        for (String card : want) {
            String name = card.substring(0, 8).trim();
            String text = card.substring(9).trim();
            fc.clear("Card");
            if (text.startsWith("'")) {
                String value = fc.getFitsS(name);
                if (value == null
                        || !value.trim()
                                .equals(text.substring(1, text.length() - 1).trim())) {
                    fail(test, "%s is '%s', but should be: %s", name, value, card);
                }
            } else {
                double target = Double.parseDouble(text);
                Double value = fc.getFitsF(name);
                if (value == null) {
                    value = name.startsWith("PC") ? (name.charAt(2) == name.charAt(4) ? 1.0 : 0.0) : BAD;
                }
                if (isOver(Math.abs(value - target), 1.0E-6 * Math.abs(target) + 1.0E-12)) {
                    fail(test, "%s is %.10g, but should be: %s", name, value, card);
                }
            }
        }
    }

    /**
     * A cube with celestial axes, a spectral axis and (if {@code nax} is 4) an axis for the Stokes parameters.
     *
     * @param tilted whether the celestial axes are rotated and the spectral axis also varies along the first
     *     two pixel axes
     */
    static FrameSet cube(int nax, boolean tilted, String ctype, String cunit, double crval, double cdelt) {
        List<String> cards = new ArrayList<>();
        cards.add("CTYPE1  = 'RA---TAN'");
        cards.add("CTYPE2  = 'DEC--TAN'");
        cards.add("CTYPE3  = '" + ctype + "'");
        cards.add("CUNIT3  = '" + cunit + "'");
        cards.add("CRPIX1  = 20.5");
        cards.add("CRPIX2  = 15.5");
        cards.add("CRPIX3  = 5.0");
        cards.add("CRVAL1  = 150.125");
        cards.add("CRVAL2  = 32.25");
        cards.add("CRVAL3  = " + CFormat.format("%.15G", crval));
        cards.add("CDELT1  = -5.0E-5");
        cards.add("CDELT2  = 5.0E-5");
        cards.add("CDELT3  = " + CFormat.format("%.15G", cdelt));
        if (tilted) {
            cards.add("PC1_1   = 0.8");
            cards.add("PC1_2   = -0.6");
            cards.add("PC2_1   = 0.6");
            cards.add("PC2_2   = 0.8");
            cards.add("PC3_1   = 0.5");
            cards.add("PC3_2   = 0.25");
        }
        if (nax == 4) {
            cards.add("CTYPE4  = 'STOKES'");
            cards.add("CRPIX4  = 1.0");
            cards.add("CRVAL4  = 1.0");
            cards.add("CDELT4  = 1.0");
        }
        cards.add("RADESYS = 'ICRS'");
        cards.add("SPECSYS = 'BARYCENT'");
        cards.add("RESTFRQ = 1.420405752E+09");
        return FitsHeaders.readFrameSet(FitsHeaders.chan(cards.toArray(new String[0])));
    }
}
