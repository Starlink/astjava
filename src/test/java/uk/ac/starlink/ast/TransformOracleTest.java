package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.Deferred;
import uk.ac.starlink.ast.testsupport.Fixtures;
import uk.ac.starlink.ast.testsupport.NativeClasses;
import uk.ac.starlink.ast.testsupport.OracleFile;
import uk.ac.starlink.ast.testsupport.OracleSection;

/**
 * Translation of Rust {@code tests/test_transform_oracle.rs}, a port of C's {@code
 * check_transform_oracle} ({@code ast_tester/check_transform_oracle.c}): each fixture named by the
 * C transform oracles ({@code fixtures/oracle/{simplify_fixtures,headers,framesets}.oracle}) is
 * loaded, the recorded inputs are transformed again, and the outputs are compared with C's, with
 * the tolerances the oracle header states and the per-fixture overrides of {@code
 * fixtures/oracle/transform_oracle_overrides.txt}. The absolute tolerance of every comparison is
 * scaled to the recorded values of its axis ({@link #axisAtol}), and on an angular output axis a
 * difference of a whole turn is accepted. An inverse section of a FITS header or a FrameSet dump is
 * also checked to recover the inputs of the forward section before it. The forward section of a
 * {@code .simp} fixture (C's simplification of the {@code .map} of the same stem) must agree with
 * the {@code .map}'s at every sampled row, both as C recorded them and as computed here, since
 * simplification leaves transform values alone; a pair that cannot be compared row by row fails,
 * and so does a pair, or a {@code .map} with no {@code .simp}, that gives a value at fewer than
 * {@link #MIN_CHECKED_INPUTS} distinct inputs, unless the overrides file accepts it. Every fixture
 * C's generator scans has a section or a reason for having none ({@link #NO_SECTION}).
 *
 * <p>The three gates, {@code head_sections_match_oracle}, {@code slamap_sections_match_oracle}
 * and {@code simplify_sections_match_oracle}, divide the sections as Rust's do. Every section
 * either matches C or belongs to a fixture in the deferred list of its oracle ({@code
 * deferred/{simplify,headers,framesets}.txt}), and a deferred fixture must fail. With {@code
 * -Dast.writeDeferred=true} each gate rewrites those lists instead; see {@link Deferred}. Here a
 * Frame is a Mapping, as in C, so Rust's list of untransformable fixtures has no counterpart: a
 * bare Frame's sections are compared like any other.
 *
 * <p>{@code bare_frame_is_untransformable_and_says_why} becomes {@code
 * bareFrameTransformsAsTheIdentity}, a check that a bare Frame transforms as the identity, as in
 * C.
 *
 * <p>A {@code .head} fixture is read as C's {@code oracle_load_mapping} ({@code
 * ast_tester/transform_oracle_util.c}) reads it: each line is stored with {@code putFits}, the
 * first card is made current, and the FitsChan is read; the sections are then transformed by the
 * FrameSet's base-to-current Mapping, and its base and current Frames say which axes are angular.
 * Why a {@code .head} fixture cannot be read is measured, not listed by hand: when the read throws
 * {@code UnsupportedOperationException}, the reason is the text of its message from {@code needs}
 * on (such as {@code needs Plot3D}), or {@code encoding <name>} for an encoding whose read is not
 * available; a failed read of the NATIVE encoding needs the classes its {@code BEGAST} cards name
 * that are not ported. Any other read that gives no FrameSet, or throws {@code AstException}, is a
 * failure the gate reports unless a measured cause is written for it by hand.
 *
 * <p>Single rows may be excused by {@code deferred/oracle-rows.txt}, one line per section, {@code
 * <fixture> <forward|inverse> <rows> | <measured cause>}, for rows that differ from C only because
 * C's oracle was computed with a multiply and an add fused (BAD on one side and finite on the
 * other, beside a singularity). A listed row that matches C, or an entry naming no section or a
 * row beyond the section, fails the gate.
 */
class TransformOracleTest {

    /** The oracle files, by their name without {@code .oracle}. */
    private static final List<String> ORACLES = Arrays.asList("simplify_fixtures", "headers", "framesets");

    private static final double TWO_PI = Math.PI * 2.0;

    /**
     * Rows where C's own recorded inverse does not recover the recorded forward input, keyed by
     * fixture; {@link #compareRtrip} excuses exactly these, and only after the live result has
     * failed both the direct and the aliased comparison. {@code
     * referenceRtripGapsAreExactlyTheRecordedSet} checks this against the oracle files alone.
     *
     * <p>tnx-cheb holds no ChebyMap: C turns the TNX Chebyshev distortion into the polynomial of a
     * TPN WcsMap. The distortion folds the image, so that several pixels can have the same sky
     * position, and C's own recorded sky to pixel values recover the recorded pixel in three rows
     * alone (both relpaths name the same object). tsc row 10 is a 360-degree alias: the image
     * is wider than the quad-cube period. The six quad-cube sweep headers under {@code plot/proj/}
     * are the same alias three times over: 800 pixels at 0.45 degrees a pixel span 360 degrees,
     * wider than the quad-cube's canonical plane, so for the pixels in the duplicated part (rows
     * 10, 16 and 22 of the sample) the recorded inverse is the canonical preimage 800 pixels away;
     * for CSC the round trip is also off in the overrides file, since its single-precision
     * polynomials put that preimage 3e-4 degrees from the original sky. total_hi row 3 is an
     * all-sky CAR header whose corner pixel does not recover.
     */
    private static final Map<String, List<Integer>> RTRIP_REFERENCE_GAPS_LICENSED = rtripGaps();

    private static Map<String, List<Integer>> rtripGaps() {
        List<Integer> tnx = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            if (i != 1 && i != 10 && i != 14) {
                tnx.add(i);
            }
        }
        Map<String, List<Integer>> m = new TreeMap<>();
        m.put("wcsconv/inputs/tnx-cheb.head", tnx);
        m.put("wcsconv/framesets/tnx-cheb-head.ast", tnx);
        m.put("wcsconv/inputs/tsc.head", Collections.singletonList(10));
        m.put("wcsconv/framesets/tsc-head.ast", Collections.singletonList(10));
        for (String h : Arrays.asList("csc", "csc-oblique", "qsc", "qsc-oblique", "tsc", "tsc-oblique")) {
            m.put("plot/proj/" + h + ".head", Arrays.asList(10, 16, 22));
        }
        m.put("programs/joye_car_headers/total_hi.head", Collections.singletonList(3));
        return Collections.unmodifiableMap(m);
    }

    // ------------------------------------------------------------------
    // Comparison primitives
    // ------------------------------------------------------------------

    /**
     * C's {@code oracle_within_tol}: {@code |got-ref| <= atol + rtol*|ref|}. BAD matches only BAD;
     * NaN never matches; an infinity matches only the same infinity.
     */
    static boolean withinTol(double got, double reference, double rtol, double atol) {
        boolean gotBad = got == CValues.BAD;
        boolean refBad = reference == CValues.BAD;
        if (gotBad || refBad) {
            return gotBad && refBad;
        }
        if (Double.isNaN(got) || Double.isNaN(reference)) {
            return false;
        }
        if (Double.isInfinite(got) || Double.isInfinite(reference)) {
            return got == reference;
        }
        return Math.abs(got - reference) <= atol + rtol * Math.abs(reference);
    }

    /**
     * C's {@code oracle_within_tol_wrap}: as {@link #withinTol}, but also accepting a difference of
     * one whole turn, as a longitude may come out as 0 or 2&pi;, or as &pi; or -&pi;.
     */
    static boolean withinTolWrap(double got, double reference, double rtol, double atol) {
        if (withinTol(got, reference, rtol, atol)) {
            return true;
        }
        if (got == CValues.BAD || reference == CValues.BAD || Double.isNaN(got) || Double.isNaN(reference)) {
            return false;
        }
        return Math.abs(Math.abs(got - reference) - TWO_PI) <= atol + rtol * Math.abs(reference);
    }

    /**
     * C's {@code oracle_axis_scale}: the largest {@code |value|} of one axis, ignoring BAD and values
     * that are not finite; 0 if there is none. Callers pass recorded values, so that the tolerance
     * does not depend on the output being checked.
     */
    static double axisScale(double[] values) {
        double scale = 0.0;
        for (double v : values) {
            if (v == CValues.BAD || Double.isNaN(v) || Double.isInfinite(v)) {
                continue;
            }
            if (Math.abs(v) > scale) {
                scale = Math.abs(v);
            }
        }
        return scale;
    }

    /**
     * C's {@code oracle_axis_atol}: the absolute tolerance for an axis of the given scale, {@code
     * atol*scale} when the scale is below 1, so that the tolerance is relative to the axis's own
     * magnitude, and {@code atol} otherwise. An axis whose recorded values are all zero has no
     * magnitude to measure against and also gets {@code atol}.
     */
    static double axisAtol(double atol, double scale) {
        return scale > 0.0 && scale < 1.0 ? atol * scale : atol;
    }

    /** {@link #axisAtol} of each axis of {@code recorded}, scaled by {@link #axisScale}. */
    private static double[] axisAtols(double atol, double[][] recorded) {
        double[] out = new double[recorded.length];
        for (int a = 0; a < recorded.length; a++) {
            out[a] = axisAtol(atol, axisScale(recorded[a]));
        }
        return out;
    }

    /** C's {@code axis_match}: wrap-aware on angular axes, plain otherwise. */
    static boolean axisMatch(double got, double reference, double rtol, double atol, boolean angular) {
        return angular ? withinTolWrap(got, reference, rtol, atol) : withinTol(got, reference, rtol, atol);
    }

    private static double relDiff(double got, double reference) {
        double d = Math.abs(got - reference);
        return reference != 0.0 ? d / Math.abs(reference) : d;
    }

    // ------------------------------------------------------------------
    // Fixtures
    // ------------------------------------------------------------------

    /**
     * A fixture loaded as a Mapping, with the base and current Frames of the FrameSet it came from
     * (both null for a bare Mapping), or why it could not be.
     */
    static final class Loaded {
        final Mapping map;
        final Frame base;
        final Frame current;
        final String failure;

        Loaded(Mapping map, String failure) {
            this(map, null, null, failure);
        }

        Loaded(Mapping map, Frame base, Frame current, String failure) {
            this.map = map;
            this.base = base;
            this.current = current;
            this.failure = failure;
        }
    }

    /**
     * The fixture an oracle relpath names, as C's {@code oracle_load_mapping} loads it: a {@code
     * .head} read through a FitsChan, giving its FrameSet's base-to-current Mapping; anything else
     * read through a Channel, a FrameSet being used whole. The relpath names exactly one file under
     * the fixture root.
     */
    static Loaded loadFixture(String relpath) {
        Path path = resolveFixture(relpath);
        if (path == null) {
            return new Loaded(null, "fixture not found: " + relpath);
        }
        if (relpath.endsWith(".head")) {
            HeadRead h = readHead(relpath);
            if (h.frameSet == null) {
                return new Loaded(null, h.failure);
            }
            FrameSet fs = h.frameSet;
            return new Loaded(
                    fs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT),
                    fs.getFrame(FrameSet.AST__BASE),
                    fs.getFrame(FrameSet.AST__CURRENT),
                    null);
        }
        AstObject obj;
        try {
            obj = ChannelText.read(Fixtures.read(relpath));
        } catch (AstException e) {
            return new Loaded(null, "read " + relpath + ": " + e.getMessage());
        }
        if (obj instanceof FrameSet) {
            FrameSet fs = (FrameSet) obj;
            return new Loaded(fs, fs.getFrame(FrameSet.AST__BASE), fs.getFrame(FrameSet.AST__CURRENT), null);
        }
        if (!(obj instanceof Mapping)) {
            return new Loaded(null, "not a Mapping: " + obj.astClass());
        }
        return new Loaded((Mapping) obj, null);
    }

    /**
     * What reading a {@code .head} fixture gave: a FrameSet, or why there is none and, when the
     * read stopped at something not available, the measured reason.
     */
    static final class HeadRead {
        final FrameSet frameSet;
        final String needs;
        final String failure;

        HeadRead(FrameSet frameSet, String needs, String failure) {
            this.frameSet = frameSet;
            this.needs = needs;
            this.failure = failure;
        }
    }

    /**
     * Reads a {@code .head} fixture as {@code oracle_load_mapping} does: each line, without its
     * line ending, is stored with {@code astPutFits} without overwriting, the first card is made
     * current, and the FitsChan is read. The measured reason is {@link Deferred#unavailableReason}
     * of an {@code UnsupportedOperationException} the read throws, or, when a read of the NATIVE
     * encoding fails, the classes its {@code BEGAST} cards name that are not ported. Every line of the fixtures is shorter than the 256-byte
     * buffer C reads them with, so each is one card.
     */
    static HeadRead readHead(String relpath) {
        FitsChan fc = new FitsChan();
        AstObject obj;
        try {
            for (String line : CValues.lines(Fixtures.read(relpath))) {
                int n = line.length();
                while (n > 0 && (line.charAt(n - 1) == '\n' || line.charAt(n - 1) == '\r')) {
                    n--;
                }
                fc.putFits(line.substring(0, n), false);
            }
            fc.clear("Card");
            obj = fc.read();
        } catch (UnsupportedOperationException e) {
            return new HeadRead(
                    null, Deferred.unavailableReason(e.getMessage()), "read " + relpath + ": " + e.getMessage());
        } catch (AstException e) {
            // A header of the NATIVE encoding fails to read when it holds a class the library has
            // no loading constructor for.
            String needs =
                    "NATIVE".equals(fc.getEncoding()) ? NativeClasses.needsInFitsHeader(Fixtures.read(relpath)) : null;
            return new HeadRead(null, needs, "read " + relpath + ": " + e.getMessage());
        }
        if (obj == null) {
            return new HeadRead(null, null, "FitsChan read returned null: " + relpath);
        }
        if (!(obj instanceof FrameSet)) {
            return new HeadRead(null, null, "FitsChan read gave a " + obj.astClass() + ", not a FrameSet: " + relpath);
        }
        return new HeadRead((FrameSet) obj, null, null);
    }

    /** The file a relpath names, or null if there is none. */
    static Path resolveFixture(String relpath) {
        Path p = Fixtures.root().resolve(relpath);
        return Files.isRegularFile(p) ? p : null;
    }

    /**
     * The reason a fixture cannot be loaded for want of classes, or null if it uses none: for a
     * {@code .head} the reason its read measures (see {@link #readHead}), for a native dump the
     * classes it names that are not ported.
     */
    static String needs(String relpath) {
        if (relpath.endsWith(".head")) {
            return readHead(relpath).needs;
        }
        return NativeClasses.needs(Fixtures.read(relpath));
    }

    /**
     * Which output axes of a section are angular: the cyclic axes of the Frame the section's output
     * is in, the current Frame for a forward section and the base Frame for an inverse one. A bare
     * Mapping has no Frame to ask, so every axis is, as in C.
     */
    static boolean[] angularFlags(Loaded loaded, OracleSection s) {
        return angularFlags(s.forward ? loaded.current : loaded.base, s.nout);
    }

    /** {@link #angularFlags(Loaded, OracleSection)} for a Mapping loaded from a native dump. */
    static boolean[] angularFlags(Mapping map, OracleSection s) {
        if (map instanceof FrameSet) {
            FrameSet fs = (FrameSet) map;
            return angularFlags(fs.getFrame(s.forward ? FrameSet.AST__CURRENT : FrameSet.AST__BASE), s.nout);
        }
        return angularFlags((Frame) null, s.nout);
    }

    private static boolean[] angularFlags(Frame frame, int nout) {
        boolean[] flags = new boolean[nout];
        if (frame == null) {
            Arrays.fill(flags, true);
            return flags;
        }
        for (int axis = 0; axis < nout; axis++) {
            flags[axis] = axisIsCyclic(frame, axis);
        }
        return flags;
    }

    /**
     * Whether an axis of a Frame, numbered from 0, is cyclic: whether the Frame normalises a value
     * and the value one turn on from it to the same value.
     */
    static boolean axisIsCyclic(Frame frame, int axis) {
        int naxes = frame.getNaxes();
        if (axis >= naxes) {
            return false;
        }
        double[] p = new double[naxes];
        double[] q = new double[naxes];
        Arrays.fill(p, 0.1);
        Arrays.fill(q, 0.1);
        q[axis] += TWO_PI;
        try {
            frame.norm(p);
            frame.norm(q);
        } catch (AstException e) {
            return false;
        }
        return Math.abs(p[axis] - q[axis]) < 1e-6;
    }

    /** A transform that could not be made: a changed arity or an error. */
    static final class TransformFailure extends Exception {
        private static final long serialVersionUID = 1L;

        TransformFailure(String message) {
            super(message);
        }

        TransformFailure(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** The recorded inputs {@code inputs} of section {@code s} transformed by {@code map}. */
    static double[][] transformSection(Mapping map, OracleSection s, double[][] inputs) throws TransformFailure {
        int needNin = s.forward ? s.nin : s.nout;
        int needNout = s.forward ? s.nout : s.nin;
        if (map.getNin() != needNin || map.getNout() != needNout) {
            throw new TransformFailure("arity: fixture nin/nout " + needNin + "/" + needNout + " != mapping "
                    + map.getNin() + "/" + map.getNout());
        }
        try {
            return map.tranP(inputs[0].length, s.nin, inputs, s.forward, s.nout);
        } catch (AstException e) {
            throw new TransformFailure("transform: " + e.getMessage(), e);
        }
    }

    // ------------------------------------------------------------------
    // Overrides
    // ------------------------------------------------------------------

    /** A round-trip override: off, or tolerances (null for the oracle's default). */
    static final class RtripRule {
        final boolean off;
        final Double rtol;
        final Double atol;

        RtripRule(boolean off, Double rtol, Double atol) {
            this.off = off;
            this.rtol = rtol;
            this.atol = atol;
        }
    }

    /** A golden override: directions switched off and rows left uncompared. */
    static final class GoldenRule {
        boolean fwdOff;
        boolean invOff;
        long fwdRows;
        long invRows;
    }

    /**
     * The parsed {@code transform_oracle_overrides.txt}. Round-trip, golden, equivalence and value
     * rules are looked up independently, as in C's {@code check_transform_oracle}.
     *
     * <p>Equivalence lines are keyed on a {@code .map} relpath: {@code equiv off} accepts a {@code
     * .map}/{@code .simp} pair whose recorded outputs agree, with a value, at fewer than {@link
     * #MIN_CHECKED_INPUTS} sampled inputs; {@code equiv-rows <list>} accepts a recorded disagreement
     * between the two at only the listed rows, which are then not compared; and {@code equiv-tol
     * <rtol> <atol>} compares the pair to a looser tolerance. {@code values off} accepts a {@code
     * .map} with no {@code .simp} partner whose recorded outputs have a value at fewer than {@link
     * #MIN_CHECKED_INPUTS} sampled inputs.
     */
    static final class Overrides {
        final Map<String, RtripRule> rtripRules = new LinkedHashMap<>();
        final Map<String, GoldenRule> goldenRules = new LinkedHashMap<>();
        final Set<String> equivOffRules = new LinkedHashSet<>();
        final Map<String, Long> equivRowRules = new LinkedHashMap<>();
        final Map<String, double[]> equivTolRules = new LinkedHashMap<>();
        final Set<String> valuesOffRules = new LinkedHashSet<>();

        /**
         * Lines that could not be read, each reported rather than applied, so that a line with a
         * typo does not silently waive or tighten a check.
         */
        final List<String> badLines = new ArrayList<>();

        /** The round-trip tolerances {@code {rtol, atol}}, or null if the check is off. */
        double[] rtrip(String relpath, double defRtol, double defAtol) {
            RtripRule r = rtripRules.get(relpath);
            if (r == null) {
                return new double[] {defRtol, defAtol};
            }
            if (r.off) {
                return null;
            }
            return new double[] {r.rtol == null ? defRtol : r.rtol, r.atol == null ? defAtol : r.atol};
        }

        boolean goldenOff(String relpath, boolean forward) {
            GoldenRule g = goldenRules.get(relpath);
            return g != null && (forward ? g.fwdOff : g.invOff);
        }

        long goldenSkipRows(String relpath, boolean forward) {
            GoldenRule g = goldenRules.get(relpath);
            if (g == null) {
                return 0L;
            }
            return forward ? g.fwdRows : g.invRows;
        }

        /**
         * Whether a {@code .map} fixture is accepted although its recorded {@code .map} and {@code
         * .simp} outputs agree, with a value, at fewer than {@link #MIN_CHECKED_INPUTS} inputs.
         */
        boolean equivOff(String relpath) {
            return equivOffRules.contains(relpath);
        }

        /** The rows at which a {@code .map} fixture's recorded outputs may disagree with its {@code .simp}. */
        long equivAcceptRows(String relpath) {
            Long rows = equivRowRules.get(relpath);
            return rows == null ? 0L : rows;
        }

        /** The equivalence tolerances {@code {rtol, atol}} of a {@code .map} fixture. */
        double[] equivTol(String relpath, double defRtol, double defAtol) {
            double[] t = equivTolRules.get(relpath);
            return t == null ? new double[] {defRtol, defAtol} : t.clone();
        }

        /**
         * Whether a {@code .map} fixture with no {@code .simp} partner is accepted although its
         * recorded outputs have a value at fewer than {@link #MIN_CHECKED_INPUTS} inputs.
         */
        boolean valuesOff(String relpath) {
            return valuesOffRules.contains(relpath);
        }
    }

    /**
     * A comma-separated list of 0-based row indices as a bitmap. Rows at or beyond 64 are ignored;
     * a token that is not a number ends the list.
     */
    static long parseRowList(String list) {
        long rows = 0L;
        int i = 0;
        while (i < list.length()) {
            int j = i;
            while (j < list.length() && list.charAt(j) != ',' && list.charAt(j) != ' ') {
                j++;
            }
            String tok = list.substring(i, j).trim();
            i = j + 1;
            if (tok.isEmpty()) {
                continue;
            }
            long v;
            try {
                v = Long.parseLong(tok);
            } catch (NumberFormatException e) {
                break;
            }
            if (v < 0) {
                break;
            }
            if (v < 64) {
                rows |= 1L << v;
            }
        }
        return rows;
    }

    private static Double parseOrNull(String s) {
        if (s == null) {
            return null;
        }
        return CValues.parseRustFloat(s);
    }

    static Overrides parseOverrides(String text) {
        Overrides o = new Overrides();
        for (String line : CValues.lines(text)) {
            if (line.startsWith("#") || CValues.isBlank(line)) {
                continue;
            }
            String[] toks = CValues.splitWhitespace(line);
            if (toks.length < 2) {
                continue;
            }
            String rel = toks[0];
            String what = toks[1];
            String third = toks.length > 2 ? toks[2] : null;
            if ("equiv-tol".equals(what)) {
                Double rtol = parseOrNull(third);
                Double atol = parseOrNull(toks.length > 3 ? toks[3] : null);
                // C accepts only two tolerances greater than zero, which a NaN is not.
                if (rtol == null || atol == null || rtol.isNaN() || atol.isNaN() || rtol <= 0.0 || atol <= 0.0) {
                    o.badLines.add("bad overrides line (equiv-tol needs two positive tolerances): " + line);
                } else {
                    o.equivTolRules.put(rel, new double[] {rtol, atol});
                }
            } else if ("equiv-rows".equals(what)) {
                long rows = parseRowList(third == null ? "" : third);
                o.equivRowRules.merge(rel, rows, (a, b) -> a | b);
            } else if ("equiv".equals(what)) {
                if ("off".equals(third)) {
                    o.equivOffRules.add(rel);
                }
            } else if ("values".equals(what)) {
                if ("off".equals(third)) {
                    o.valuesOffRules.add(rel);
                }
            } else if (what.startsWith("golden")) {
                GoldenRule entry = o.goldenRules.computeIfAbsent(rel, k -> new GoldenRule());
                String kind = what.substring("golden".length());
                if ("-fwd-rows".equals(kind)) {
                    entry.fwdRows |= parseRowList(third == null ? "" : third);
                } else if ("-inv-rows".equals(kind)) {
                    entry.invRows |= parseRowList(third == null ? "" : third);
                } else {
                    entry.fwdOff |= kind.isEmpty() || "-fwd".equals(kind);
                    entry.invOff |= kind.isEmpty() || "-inv".equals(kind);
                }
            } else if ("off".equals(what)) {
                o.rtripRules.put(rel, new RtripRule(true, null, null));
            } else {
                o.rtripRules.put(rel, new RtripRule(false, parseOrNull(what), parseOrNull(third)));
            }
        }
        return o;
    }

    /**
     * The committed overrides file, which must read without a bad line: C's checker stops on one,
     * so that a typo waives or tightens nothing.
     */
    static Overrides committedOverrides() {
        Overrides o = parseOverrides(Fixtures.read("oracle/transform_oracle_overrides.txt"));
        if (!o.badLines.isEmpty()) {
            throw new IllegalStateException("transform_oracle_overrides.txt has lines the checker cannot read:\n"
                    + String.join("\n", o.badLines));
        }
        return o;
    }

    // ------------------------------------------------------------------
    // Excused rows
    // ------------------------------------------------------------------

    /** The name of the row-level exclusion list in {@code deferred/}. */
    static final String ORACLE_ROWS = "oracle-rows";

    /**
     * The start of the cause of an entry whose rows may match C on some runtimes: their outcome
     * hangs on the last bit of an elementary function of {@link Math}, which is not C's libm and
     * differs between platforms, so the gate does not report such a row for matching C.
     */
    static final String MAY_MATCH = "runtime Math:";

    /** The rows of one section that {@code deferred/oracle-rows.txt} excuses, and why. */
    static final class ExcusedRows {
        final String relpath;
        final boolean forward;

        /**
         * What the rows count: {@code forward} or {@code inverse}, or, for a probe's rows, {@code
         * other}, the case's lines that are not transformed points.
         */
        final String kind;

        final SortedSet<Integer> rows;
        final String cause;

        /** Whether the rows may match C on some runtimes (a cause starting {@link #MAY_MATCH}). */
        final boolean mayMatch;

        ExcusedRows(String relpath, String kind, SortedSet<Integer> rows, String cause) {
            this.relpath = relpath;
            this.forward = "forward".equals(kind);
            this.kind = kind;
            this.rows = Collections.unmodifiableSortedSet(rows);
            this.cause = cause;
            this.mayMatch = cause.startsWith(MAY_MATCH);
        }
    }

    /** The key of a section in a map of {@link ExcusedRows}. */
    static String sectionKey(String relpath, boolean forward) {
        return relpath + (forward ? " forward" : " inverse");
    }

    /**
     * Parses the text of {@code deferred/oracle-rows.txt}: lines {@code <fixture> <forward|inverse>
     * <rows> | <cause>}, the rows numbered from 0 and separated by commas, with {@code #} comments
     * and blank lines ignored; a cause starting {@link #MAY_MATCH} marks rows that may match C on
     * some runtimes. An entry of a probe's rows ({@link #isProbeRows}) may instead give {@code
     * other} for the direction, counting the case's lines that are not transformed points. The
     * result is keyed by {@link #sectionKey}, or the probe entry and {@code other}.
     *
     * @throws IllegalArgumentException for a malformed line, or a section listed twice
     */
    static Map<String, ExcusedRows> parseOracleRows(String text, String what) {
        return oracleRowsFrom(Deferred.parse(text, what), what);
    }

    /** The committed {@code deferred/oracle-rows.txt}. */
    static Map<String, ExcusedRows> committedOracleRows() {
        return oracleRowsFrom(Deferred.load(ORACLE_ROWS), "deferred/" + ORACLE_ROWS + ".txt");
    }

    private static Map<String, ExcusedRows> oracleRowsFrom(Map<String, String> entries, String what) {
        Map<String, ExcusedRows> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : entries.entrySet()) {
            String[] toks = CValues.splitWhitespace(e.getKey());
            if (toks.length != 3) {
                throw new IllegalArgumentException(
                        what + ": expected \"<fixture> <forward|inverse> <rows> | <cause>\": " + e.getKey());
            }
            String kind = toks[1];
            if (!"forward".equals(kind) && !"inverse".equals(kind) && !("other".equals(kind) && isProbeRows(toks[0]))) {
                throw new IllegalArgumentException(
                        what + ": direction must be forward or inverse, or other for a probe: " + e.getKey());
            }
            SortedSet<Integer> rows = new TreeSet<>();
            String list = toks[2];
            int i = 0;
            while (i <= list.length()) {
                int j = list.indexOf(',', i);
                if (j < 0) {
                    j = list.length();
                }
                String tok = list.substring(i, j);
                int row;
                try {
                    row = Integer.parseInt(tok);
                } catch (NumberFormatException ex) {
                    throw (IllegalArgumentException) new IllegalArgumentException(
                                    what + ": rows must be numbers from 0, separated by commas: " + e.getKey())
                            .initCause(ex);
                }
                if (row < 0 || tok.startsWith("+") || !rows.add(row)) {
                    throw new IllegalArgumentException(
                            what + ": rows must be distinct numbers from 0, separated by commas: " + e.getKey());
                }
                i = j + 1;
            }
            String key = toks[0] + " " + kind;
            if (out.put(key, new ExcusedRows(toks[0], kind, rows, e.getValue())) != null) {
                throw new IllegalArgumentException(what + ": " + key + " listed twice");
            }
        }
        return out;
    }

    /** The misses of a section left once listed rows are excused, and the listed rows that match C. */
    static final class Excusal {
        final List<AxisMiss> misses;
        final SortedSet<Integer> matching;

        Excusal(List<AxisMiss> misses, SortedSet<Integer> matching) {
            this.misses = misses;
            this.matching = matching;
        }
    }

    /**
     * Excuses every miss on a listed row, whichever check found it; a listed row with no miss
     * matches C.
     */
    static Excusal excuseRows(List<AxisMiss> misses, Set<Integer> listed) {
        List<AxisMiss> kept = new ArrayList<>();
        Set<Integer> missed = new HashSet<>();
        for (AxisMiss m : misses) {
            if (listed.contains(m.row)) {
                missed.add(m.row);
            } else {
                kept.add(m);
            }
        }
        SortedSet<Integer> matching = new TreeSet<>(listed);
        matching.removeAll(missed);
        return new Excusal(kept, matching);
    }

    /**
     * What is wrong with the entries of {@code listed} that {@code inGate} covers, given the
     * number of rows of each section the gate compared (keyed by {@link #sectionKey}): an entry
     * naming no such section, or a row beyond its last.
     */
    static List<String> excusedRowEntryProblems(
            Map<String, ExcusedRows> listed, Map<String, Integer> npoints, Predicate<String> inGate) {
        List<String> problems = new ArrayList<>();
        for (Map.Entry<String, ExcusedRows> e : listed.entrySet()) {
            ExcusedRows x = e.getValue();
            if (!inGate.test(x.relpath)) {
                continue;
            }
            Integer npoint = npoints.get(e.getKey());
            if (npoint == null) {
                problems.add(ORACLE_ROWS + ".txt names " + e.getKey() + ", which is not an oracle section");
            } else if (x.rows.last() >= npoint) {
                problems.add(ORACLE_ROWS + ".txt names row " + x.rows.last() + " of " + e.getKey() + ", which has "
                        + npoint + " rows");
            }
        }
        return problems;
    }

    /** The problem a section with listed rows that match C gives, or null if it has none. */
    static String matchingRowsProblem(SectionReport r) {
        if (r.matchingListedRows == null || r.matchingListedRows.isEmpty()) {
            return null;
        }
        return sectionKey(r.relpath(), r.section.forward) + " rows " + r.matchingListedRows + " are listed in "
                + ORACLE_ROWS + ".txt but match C; remove them";
    }

    // ------------------------------------------------------------------
    // Checks
    // ------------------------------------------------------------------

    /** The checks of C's {@code check_transform_oracle}, each with the label C reports it by. */
    enum CheckKind {
        GOLDEN_FWD("golden-fwd"),
        GOLDEN_INV("golden-inv"),
        /** Live {@code .map} and {@code .simp} outputs differ where the recorded ones agree. */
        EQUIVALENCE("equiv"),
        /**
         * The recorded {@code .map} and {@code .simp} outputs differ at a row no override accepts:
         * the simplification changes the transform.
         */
        EQUIV_RECORDED("equiv-recorded"),
        /** An {@code equiv-rows} override names a row whose recorded outputs agree. */
        EQUIV_STALE("equiv-rows"),
        /**
         * The recorded {@code .map} and {@code .simp} outputs agree, with a value, at fewer than
         * {@link #MIN_CHECKED_INPUTS} inputs and no override accepts the pair.
         */
        EQUIV_NEVER("equiv-never"),
        /** An {@code equiv off} override for a pair that is compared. */
        EQUIV_OVERRIDE("equiv-override"),
        /** The {@code .map} and {@code .simp} sections have different numbers of outputs. */
        EQUIV_SHAPE("equiv-shape"),
        /** The {@code .map} and {@code .simp} sections were sampled at different inputs. */
        EQUIV_INPUTS("equiv-inputs"),
        /**
         * A {@code .map} with no {@code .simp} partner whose recorded outputs have a value at fewer
         * than {@link #MIN_CHECKED_INPUTS} inputs, which no override accepts.
         */
        VALUES_NEVER("values-never"),
        /** A {@code values off} override for a {@code .map} that has values. */
        VALUES_OVERRIDE("values-override"),
        ROUND_TRIP("round-trip");

        final String label;

        CheckKind(String label) {
            this.label = label;
        }
    }

    /** One output value that does not match. */
    static final class AxisMiss {
        final CheckKind check;
        final int row;
        final int axis;
        final double reference;
        final double got;
        final double rel;

        AxisMiss(CheckKind check, int row, int axis, double reference, double got) {
            this.check = check;
            this.row = row;
            this.axis = axis;
            this.reference = reference;
            this.got = got;
            this.rel = relDiff(got, reference);
        }

        /**
         * A failure of a section as a whole, not of one value: {@code n} is what was counted
         * against {@link #MIN_CHECKED_INPUTS}, or the {@code .map}'s output count against the
         * {@code .simp}'s. Its row is -1, so that no row of {@code deferred/oracle-rows.txt}
         * excuses it.
         */
        static AxisMiss section(CheckKind check, int n, int against) {
            return new AxisMiss(check, -1, 0, against, n);
        }

        boolean bad() {
            return got == CValues.BAD || reference == CValues.BAD;
        }
    }

    /**
     * Golden check: live outputs against the recorded ones, axis by axis, the absolute tolerance on
     * each axis scaled to that axis's recorded values ({@link #axisAtol}).
     */
    static List<AxisMiss> compareGolden(
            CheckKind check,
            double[][] live,
            double[][] recorded,
            boolean[] angular,
            long skipRows,
            double rtol,
            double atol) {
        List<AxisMiss> misses = new ArrayList<>();
        int npoint = recorded.length == 0 ? 0 : recorded[0].length;
        double[] atols = axisAtols(atol, recorded);
        for (int row = 0; row < npoint; row++) {
            if (row < 64 && ((skipRows >>> row) & 1L) == 1L) {
                continue;
            }
            for (int axis = 0; axis < recorded.length; axis++) {
                double got = live[axis][row];
                double reference = recorded[axis][row];
                if (!axisMatch(got, reference, rtol, atols[axis], angular[axis])) {
                    misses.add(new AxisMiss(check, row, axis, reference, got));
                }
            }
        }
        return misses;
    }

    /**
     * C's {@code MIN_CHECKED_INPUTS}: a Mapping and its simplification nearly always agree at one
     * point, the origin, whatever the simplification did (a Mapping that sends every input to zero
     * agrees there with a UnitMap), so a fixture counts as checked only if it gives a value at this
     * many distinct sampled inputs.
     */
    static final int MIN_CHECKED_INPUTS = 2;

    /**
     * C's {@code distinct_inputs}: the number of distinct input points among the rows {@code p} of
     * {@code inputs} ({@code [nin][npoint]}) for which {@code keep[p]} holds.
     */
    static int distinctInputs(double[][] inputs, boolean[] keep) {
        int n = 0;
        for (int p = 0; p < keep.length; p++) {
            if (!keep[p]) {
                continue;
            }
            boolean seen = false;
            for (int q = 0; q < p && !seen; q++) {
                if (!keep[q]) {
                    continue;
                }
                boolean same = true;
                for (int a = 0; a < inputs.length && same; a++) {
                    // Exact comparison, as C's: the rows are the same sampled point or not.
                    same = inputs[a][q] == inputs[a][p];
                }
                seen = same;
            }
            if (!seen) {
                n++;
            }
        }
        return n;
    }

    /**
     * C's {@code valued_inputs}: the number of distinct sampled inputs at which a section's
     * recorded outputs include at least one value that is not BAD.
     */
    static int valuedInputs(OracleSection s) {
        double[][] out = s.outputs();
        boolean[] keep = new boolean[s.npoint()];
        for (int p = 0; p < keep.length; p++) {
            for (double[] col : out) {
                if (col[p] != CValues.BAD) {
                    keep[p] = true;
                    break;
                }
            }
        }
        return distinctInputs(s.inputs(), keep);
    }

    /** What {@link #compareEquiv} found. */
    static final class EquivResult {
        final List<AxisMiss> misses;

        /**
         * Distinct inputs at which the recorded outputs agree on every axis and include a value
         * that is not BAD: zero when the recorded values agree nowhere, or only where both forms
         * are BAD.
         */
        final int nagree;

        /** Accepted rows whose recorded outputs agree, so whose {@code equiv-rows} override is stale. */
        final int nstale;

        EquivResult(List<AxisMiss> misses, int nagree, int nstale) {
            this.misses = misses;
            this.nagree = nagree;
            this.nstale = nstale;
        }
    }

    /**
     * C's {@code compare_equiv}. Simplification must not change a Mapping's values, so the {@code
     * .map} and {@code .simp} forward outputs must agree at every sampled point, both as recorded
     * and as computed now. Values that are both BAD agree, since a Region must stay BAD outside
     * itself.
     *
     * <p>A row whose recorded outputs disagree is reported as a simplification that changes the
     * transform, unless it is one of {@code acceptRows} (a bitmap of 0-based rows from the
     * overrides file), in which case the row is not compared at all; a listed row whose recorded
     * outputs agree is stale and reported too. {@code inputs} holds the sampled inputs, which the
     * two sections share. The absolute tolerance on each axis is scaled to the larger of the two
     * forms' recorded values.
     */
    static EquivResult compareEquiv(
            double[][] inputs,
            double[][] mapLive,
            double[][] simpLive,
            double[][] mapRef,
            double[][] simpRef,
            boolean[] angular,
            double rtol,
            double atol,
            long acceptRows) {
        List<AxisMiss> misses = new ArrayList<>();
        int npoint = mapRef.length == 0 ? 0 : mapRef[0].length;
        boolean[] agree = new boolean[npoint];
        int nstale = 0;
        double[] atols = new double[mapRef.length];
        for (int a = 0; a < mapRef.length; a++) {
            atols[a] = axisAtol(atol, Math.max(axisScale(mapRef[a]), axisScale(simpRef[a])));
        }
        for (int row = 0; row < npoint; row++) {
            int badAxis = -1;
            boolean rowValued = false;
            for (int axis = 0; axis < mapRef.length && badAxis < 0; axis++) {
                if (!axisMatch(mapRef[axis][row], simpRef[axis][row], rtol, atols[axis], angular[axis])) {
                    badAxis = axis;
                } else if (mapRef[axis][row] != CValues.BAD) {
                    rowValued = true;
                }
            }
            boolean accepted = row < 64 && ((acceptRows >>> row) & 1L) == 1L;
            if (accepted) {
                if (badAxis < 0) {
                    misses.add(new AxisMiss(CheckKind.EQUIV_STALE, row, 0, simpRef[0][row], mapRef[0][row]));
                    nstale++;
                }
                continue;
            }
            if (badAxis >= 0) {
                misses.add(new AxisMiss(
                        CheckKind.EQUIV_RECORDED, row, badAxis, simpRef[badAxis][row], mapRef[badAxis][row]));
                continue;
            }
            agree[row] = rowValued;
            for (int axis = 0; axis < mapRef.length; axis++) {
                double a = mapLive[axis][row];
                double b = simpLive[axis][row];
                if (!axisMatch(a, b, rtol, atols[axis], angular[axis])) {
                    misses.add(new AxisMiss(CheckKind.EQUIVALENCE, row, axis, b, a));
                }
            }
        }
        return new EquivResult(misses, distinctInputs(inputs, agree), nstale);
    }

    /**
     * The failure, if any, of a pair or a lone {@code .map} that gives a value at {@code n}
     * distinct inputs, as C decides it: too few and not {@code waived} is barely checked ({@code
     * never}), and {@code waived} with enough is a stale override ({@code stale}).
     */
    static List<AxisMiss> checkedInputsMisses(CheckKind never, CheckKind stale, int n, boolean waived) {
        if (n < MIN_CHECKED_INPUTS && !waived) {
            return Collections.singletonList(AxisMiss.section(never, n, MIN_CHECKED_INPUTS));
        }
        if (n >= MIN_CHECKED_INPUTS && waived) {
            return Collections.singletonList(AxisMiss.section(stale, n, MIN_CHECKED_INPUTS));
        }
        return Collections.emptyList();
    }

    /**
     * How a {@code .simp} forward section relates to the {@code .map} forward section before it
     * (C's {@code pair_state}).
     */
    enum PairState {
        /** Not the two forms of one fixture. */
        NONE,
        /** A pair with different numbers of outputs, so their outputs cannot be compared. */
        SHAPE,
        /** A pair not sampled at the same inputs, so their rows cannot be paired. */
        INPUTS,
        /** A pair that can be compared. */
        OK
    }

    static PairState pairState(OracleSection map, OracleSection simp) {
        if (map == null || !pathStem(map.path).equals(pathStem(simp.path))) {
            return PairState.NONE;
        }
        if (map.nout != simp.nout) {
            return PairState.SHAPE;
        }
        if (map.nin != simp.nin || map.npoint() != simp.npoint()) {
            return PairState.INPUTS;
        }
        for (int p = 0; p < map.npoint(); p++) {
            for (int a = 0; a < map.nin; a++) {
                // C's same_inputs compares the sampled points exactly.
                if (map.rows[p][a] != simp.rows[p][a]) {
                    return PairState.INPUTS;
                }
            }
        }
        return PairState.OK;
    }

    /**
     * Whether C's own recorded inverse recovers the recorded forward input at {@code row}, decided
     * from the recorded data alone.
     */
    static boolean referenceRoundTrips(OracleSection fwd, double[][] invRef, int row, double rtol, double atol) {
        double[][] in = fwd.inputs();
        for (int a = 0; a < fwd.nin; a++) {
            if (!withinTol(invRef[a][row], in[a][row], rtol, atol)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Round-trip check: the inverse of the forward outputs recovers the forward inputs, skipping
     * points whose forward output was BAD, accepting a different point that the forward
     * transformation takes to the same output (an alias), and excusing, last, a row C's own
     * recorded inverse does not recover either. The alias comparison is the golden one, its absolute
     * tolerance scaled to each axis of the recorded forward outputs ({@link #axisAtol}).
     */
    static List<AxisMiss> compareRtrip(
            Mapping map, OracleSection fwd, double[][] invLive, double[][] invRef, double rtol, double atol) {
        List<AxisMiss> misses = new ArrayList<>();
        int npoint = fwd.npoint();
        double[][] fwdIn = fwd.inputs();
        double[][] fwdOut = fwd.outputs();
        double[][] sky2;
        try {
            sky2 = map.tranP(npoint, fwd.nin, invLive, true, fwd.nout);
        } catch (AstException e) {
            sky2 = null;
        }
        double[] skyAtols = axisAtols(fwd.atol, fwdOut);
        for (int row = 0; row < npoint; row++) {
            boolean fbad = false;
            for (int b = 0; b < fwd.nout; b++) {
                fbad |= fwdOut[b][row] == CValues.BAD;
            }
            if (fbad) {
                continue;
            }
            boolean pixelOk = true;
            for (int a = 0; a < fwd.nin; a++) {
                pixelOk &= withinTol(invLive[a][row], fwdIn[a][row], rtol, atol);
            }
            if (pixelOk) {
                continue;
            }
            if (sky2 != null) {
                boolean alias = true;
                for (int b = 0; b < fwd.nout; b++) {
                    alias &= withinTolWrap(sky2[b][row], fwdOut[b][row], fwd.rtol, skyAtols[b]);
                }
                if (alias) {
                    continue;
                }
            }
            if (!referenceRoundTrips(fwd, invRef, row, rtol, atol)) {
                continue;
            }
            for (int a = 0; a < fwd.nin; a++) {
                if (!withinTol(invLive[a][row], fwdIn[a][row], rtol, atol)) {
                    misses.add(new AxisMiss(CheckKind.ROUND_TRIP, row, a, fwdIn[a][row], invLive[a][row]));
                }
            }
        }
        return misses;
    }

    // ------------------------------------------------------------------
    // Driver
    // ------------------------------------------------------------------

    enum Outcome {
        PASS,
        SKIPPED_BY_OVERRIDE,
        LOAD_FAIL,
        ARITY,
        MISMATCH;

        boolean fails() {
            return this == LOAD_FAIL || this == ARITY || this == MISMATCH;
        }
    }

    /** What happened to one section. */
    static final class SectionReport {
        final String oracle;
        final OracleSection section;
        Outcome outcome;
        String detail = "";
        List<AxisMiss> misses = Collections.emptyList();

        /** The round-trip check has a forward section to pair with, and is not switched off. */
        boolean rtripPaired;

        /** The round-trip check ran. */
        boolean rtrip;

        /** The {@code .map} section the equivalence check pairs with, or null. */
        String equivPartner;

        /** The equivalence check ran. */
        boolean equiv;

        /**
         * The rows {@code deferred/oracle-rows.txt} lists for this section that match C, or null if
         * it lists none or the section was not compared.
         */
        SortedSet<Integer> matchingListedRows;

        SectionReport(String oracle, OracleSection section) {
            this.oracle = oracle;
            this.section = section;
        }

        String relpath() {
            return section.path;
        }

        String describe() {
            String dir = section.forward ? "fwd" : "inv";
            if (outcome != Outcome.MISMATCH) {
                return relpath() + " " + dir + ": " + outcome + " " + detail;
            }
            AxisMiss worst = misses.get(0);
            for (AxisMiss m : misses) {
                if (m.rel > worst.rel) {
                    worst = m;
                }
            }
            return relpath() + " " + dir + ": mismatch:" + worst.check.label + " nmiss=" + misses.size() + " row="
                    + worst.row + " axis=" + worst.axis + " ref=" + worst.reference + " got=" + worst.got + " rel="
                    + worst.rel + (worst.bad() ? " (BAD)" : "");
        }
    }

    private static boolean hasExt(String relpath, String ext) {
        int dot = relpath.lastIndexOf('.');
        return dot >= 0 && relpath.substring(dot).equals(ext);
    }

    private static String pathStem(String relpath) {
        int dot = relpath.lastIndexOf('.');
        return dot < 0 ? relpath : relpath.substring(0, dot);
    }

    static List<OracleSection> parseOracle(String oracle) {
        return OracleFile.parse(Fixtures.root().resolve("oracle/" + oracle + ".oracle"));
    }

    /**
     * Runs every section of one oracle file, recording an outcome for each. The pairing of sections
     * follows the order C's generator writes them in.
     */
    static List<SectionReport> runOracle(String oracle, Overrides overrides, Map<String, ExcusedRows> excused) {
        List<SectionReport> reports = new ArrayList<>();
        List<OracleSection> sections = parseOracle(oracle);
        // The forward .simp sections, for finding a .map's partner (C's has_simp_partner).
        Set<String> simpFwd = new HashSet<>();
        for (OracleSection s : sections) {
            if (s.forward && hasExt(s.path, ".simp")) {
                simpFwd.add(s.path);
            }
        }
        OracleSection prevFwdAny = null;
        OracleSection prevMapAny = null;
        OracleSection prevFwd = null;
        OracleSection prevMap = null;
        double[][] prevMapLive = null;
        for (OracleSection s : sections) {
            SectionReport r = new SectionReport(oracle, s);
            reports.add(r);
            boolean grid = hasExt(s.path, ".head") || hasExt(s.path, ".ast");
            double[] rtripTol = overrides.rtrip(s.path, s.rtripRtol, s.rtripAtol);
            r.rtripPaired = !s.forward && grid && rtripTol != null && pairsAsRtrip(prevFwdAny, s);
            if (s.forward && hasExt(s.path, ".simp") && pairState(prevMapAny, s) == PairState.OK) {
                r.equivPartner = prevMapAny.path;
            }
            if (s.forward) {
                prevFwdAny = s;
                if (hasExt(s.path, ".map")) {
                    prevMapAny = s;
                }
            }

            Loaded loaded = loadFixture(s.path);
            if (loaded.map == null) {
                r.outcome = Outcome.LOAD_FAIL;
                r.detail = loaded.failure;
                continue;
            }
            Mapping map = loaded.map;
            double[][] live;
            try {
                live = transformSection(map, s, s.inputs());
            } catch (TransformFailure e) {
                r.outcome = Outcome.ARITY;
                r.detail = e.getMessage();
                continue;
            }
            boolean[] angular = angularFlags(loaded, s);
            List<AxisMiss> misses = new ArrayList<>();
            boolean skippedByOverride = false;
            if (overrides.goldenOff(s.path, s.forward)) {
                skippedByOverride = true;
            } else {
                misses.addAll(compareGolden(
                        s.forward ? CheckKind.GOLDEN_FWD : CheckKind.GOLDEN_INV,
                        live,
                        s.outputs(),
                        angular,
                        overrides.goldenSkipRows(s.path, s.forward),
                        s.rtol,
                        s.atol));
            }
            if (!s.forward && grid && rtripTol != null && prevFwd != null && pairsAsRtrip(prevFwd, s)) {
                misses.addAll(compareRtrip(map, prevFwd, live, s.outputs(), rtripTol[0], rtripTol[1]));
                r.rtrip = true;
            }
            // A pair that cannot be compared fails, since it would otherwise pass whatever its
            // simplification did.
            if (s.forward && hasExt(s.path, ".simp")) {
                PairState pair = pairState(prevMap, s);
                if (pair == PairState.SHAPE) {
                    misses.add(AxisMiss.section(CheckKind.EQUIV_SHAPE, prevMap.nout, s.nout));
                } else if (pair == PairState.INPUTS) {
                    misses.add(AxisMiss.section(CheckKind.EQUIV_INPUTS, 0, 0));
                } else if (pair == PairState.OK) {
                    double[] tol = overrides.equivTol(prevMap.path, s.equivRtol, s.equivAtol);
                    EquivResult e = compareEquiv(
                            s.inputs(),
                            prevMapLive,
                            live,
                            prevMap.outputs(),
                            s.outputs(),
                            angular,
                            tol[0],
                            tol[1],
                            overrides.equivAcceptRows(prevMap.path));
                    misses.addAll(e.misses);
                    // A pair whose recorded outputs agree, with a value, at too few inputs is
                    // barely compared, and an override for a pair that is compared is stale; both
                    // depend only on the recorded values.
                    misses.addAll(checkedInputsMisses(
                            CheckKind.EQUIV_NEVER,
                            CheckKind.EQUIV_OVERRIDE,
                            e.nagree,
                            overrides.equivOff(prevMap.path)));
                    r.equiv = true;
                } else if (pair != PairState.NONE) {
                    throw new IllegalStateException("unexpected pair state " + pair);
                }
            }
            // A .map with no .simp partner is checked only against its recorded outputs, so those
            // must give a value at enough inputs to pin something.
            if (s.forward && hasExt(s.path, ".map") && !simpFwd.contains(pathStem(s.path) + ".simp")) {
                misses.addAll(checkedInputsMisses(
                        CheckKind.VALUES_NEVER,
                        CheckKind.VALUES_OVERRIDE,
                        valuedInputs(s),
                        overrides.valuesOff(s.path)));
            }
            if (s.forward) {
                prevFwd = s;
                if (hasExt(s.path, ".map")) {
                    prevMap = s;
                    prevMapLive = live;
                }
            }
            ExcusedRows listed = excused.get(sectionKey(s.path, s.forward));
            if (listed != null) {
                Excusal x = excuseRows(misses, listed.rows);
                misses = x.misses;
                // A row whose outcome depends on the runtime's Math may match C here and differ
                // elsewhere; only a row whose outcome is fixed is reported for matching.
                r.matchingListedRows = listed.mayMatch ? null : x.matching;
            }
            if (!misses.isEmpty()) {
                r.outcome = Outcome.MISMATCH;
                r.misses = misses;
            } else if (skippedByOverride) {
                r.outcome = Outcome.SKIPPED_BY_OVERRIDE;
                r.detail = s.forward ? "golden-fwd" : "golden-inv";
            } else {
                r.outcome = Outcome.PASS;
            }
        }
        return reports;
    }

    private static boolean pairsAsRtrip(OracleSection fwd, OracleSection inv) {
        return fwd != null && fwd.path.equals(inv.path) && fwd.nin == inv.nout && fwd.npoint() == inv.npoint();
    }

    /** The deferred list of an oracle file. */
    static String deferredName(String oracle) {
        return "simplify_fixtures".equals(oracle) ? "simplify" : oracle;
    }

    static boolean isHeadSection(String relpath) {
        return relpath.endsWith(".head");
    }

    static boolean isSlamapSection(String relpath) {
        int slash = relpath.lastIndexOf('/');
        return relpath.substring(slash + 1).contains("sla");
    }

    static boolean isSimplifySection(String relpath) {
        return !isHeadSection(relpath) && !isSlamapSection(relpath) && !isProbeRows(relpath);
    }

    /**
     * Whether an entry of {@code deferred/oracle-rows.txt} names rows of a C probe's output ({@code
     * probes/<probe>/<case>}), which the probe's own test reads, rather than an oracle section.
     */
    static boolean isProbeRows(String relpath) {
        return relpath.startsWith("probes/");
    }

    /**
     * The probes whose rows {@code deferred/oracle-rows.txt} may list, each with the prefix of its
     * entries ({@code probes/<probe>/}) that the test reading and checking them declares as its
     * {@code ROWS_PREFIX}.
     */
    static final Map<String, String> PROBE_ROW_TESTS = probeRowTests();

    private static Map<String, String> probeRowTests() {
        Map<String, String> m = new TreeMap<>();
        m.put("chebymap_probe", ChebyMapProbeTest.ROWS_PREFIX);
        m.put("normmap_probe", NormMapProbeTest.ROWS_PREFIX);
        m.put("splinemap_probe", SplineMapProbeTest.ROWS_PREFIX);
        return Collections.unmodifiableMap(m);
    }

    /**
     * What is wrong with the probe entries of {@code listed}: an entry naming a probe that no test
     * in {@code owners} reads, or a registered prefix that is not its probe's.
     */
    static List<String> unclaimedProbeRows(Map<String, ExcusedRows> listed, Map<String, String> owners) {
        List<String> problems = new ArrayList<>();
        for (ExcusedRows x : listed.values()) {
            if (!isProbeRows(x.relpath)) {
                continue;
            }
            String rest = x.relpath.substring("probes/".length());
            int slash = rest.indexOf('/');
            String probe = slash < 0 ? rest : rest.substring(0, slash);
            if (!owners.containsKey(probe)) {
                problems.add(ORACLE_ROWS + ".txt names " + x.relpath + ", of probe " + probe
                        + ", which no test in PROBE_ROW_TESTS reads");
            }
        }
        for (Map.Entry<String, String> e : owners.entrySet()) {
            if (!("probes/" + e.getKey() + "/").equals(e.getValue())) {
                problems.add("PROBE_ROW_TESTS gives " + e.getValue() + " for " + e.getKey() + ", not probes/"
                        + e.getKey() + "/");
            }
        }
        return problems;
    }

    /** The fixtures of an oracle's reports, each with its sections, in oracle order. */
    private static Map<String, List<SectionReport>> byFixture(List<SectionReport> reports) {
        Map<String, List<SectionReport>> out = new LinkedHashMap<>();
        for (SectionReport r : reports) {
            out.computeIfAbsent(r.relpath(), k -> new ArrayList<>()).add(r);
        }
        return out;
    }

    private static boolean anyFails(List<SectionReport> sections) {
        for (SectionReport r : sections) {
            if (r.outcome.fails()) {
                return true;
            }
        }
        return false;
    }

    /** Rewrites the deferred list of one oracle from its reports, and gives the unexplained failures. */
    private static List<String> writeDeferred(String oracle, List<SectionReport> reports) {
        Map<String, String> old = Deferred.load(deferredName(oracle));
        Map<String, String> entries = new LinkedHashMap<>();
        for (Map.Entry<String, List<SectionReport>> e : byFixture(reports).entrySet()) {
            if (anyFails(e.getValue())) {
                entries.put(e.getKey(), Deferred.newReason(needs(e.getKey()), old.get(e.getKey())));
            }
        }
        Deferred.write(
                deferredName(oracle),
                Arrays.asList(
                        "Fixtures of fixtures/oracle/" + oracle + ".oracle whose sections do not all match C:",
                        "<path relative to ast_tester/fixtures> | <reason>",
                        "Rewritten by TransformOracleTest with -D" + Deferred.WRITE_PROPERTY + "=true."),
                entries);
        List<String> unexplained = new ArrayList<>();
        for (Map.Entry<String, String> e : entries.entrySet()) {
            if (Deferred.UNEXPLAINED.equals(e.getValue())) {
                unexplained.add(
                        e.getKey() + ": " + firstFailure(byFixture(reports).get(e.getKey())));
            }
        }
        return unexplained;
    }

    private static String firstFailure(List<SectionReport> sections) {
        for (SectionReport r : sections) {
            if (r.outcome.fails()) {
                return r.describe();
            }
        }
        return "passes";
    }

    /**
     * One gate: the sections of the named oracles for which {@code inGate} holds either match C,
     * apart from the rows {@code deferred/oracle-rows.txt} excuses (each of which must still differ),
     * or belong to a deferred fixture, which must fail and give a current reason; the gate covers
     * {@code nsections} sections, and the round-trip and equivalence checks pair {@code nrtrip}
     * and {@code nequiv} of them. Gives what is wrong, or with {@code -Dast.writeDeferred=true}
     * rewrites the deferred lists and gives the failures it could not explain.
     */
    private static List<String> gate(
            List<String> oracles, Predicate<String> inGate, int nsections, int nrtrip, int nequiv) {
        Overrides ov = committedOverrides();
        Map<String, ExcusedRows> excused = committedOracleRows();
        List<String> problems = new ArrayList<>();
        Map<String, Integer> npoints = new LinkedHashMap<>();
        int sections = 0;
        int rtripPaired = 0;
        int equivPaired = 0;
        for (String oracle : oracles) {
            List<SectionReport> all = runOracle(oracle, ov, excused);
            for (SectionReport r : all) {
                if (inGate.test(r.relpath())) {
                    npoints.put(sectionKey(r.relpath(), r.section.forward), r.section.npoint());
                    String p = matchingRowsProblem(r);
                    if (p != null) {
                        problems.add(p);
                    }
                }
            }
            if (Deferred.writeRequested()) {
                problems.addAll(writeDeferred(oracle, all));
                continue;
            }
            Map<String, String> deferred = Deferred.load(deferredName(oracle));
            for (Map.Entry<String, List<SectionReport>> e : byFixture(all).entrySet()) {
                String relpath = e.getKey();
                if (!inGate.test(relpath)) {
                    continue;
                }
                List<SectionReport> secs = e.getValue();
                String reason = deferred.get(relpath);
                boolean fails = anyFails(secs);
                for (SectionReport r : secs) {
                    sections++;
                    rtripPaired += r.rtripPaired ? 1 : 0;
                    equivPaired += r.equivPartner != null ? 1 : 0;
                    if (reason == null && r.outcome.fails()) {
                        problems.add(r.describe());
                    }
                    if (reason == null && r.rtripPaired && !r.rtrip) {
                        problems.add(relpath + ": round-trip check did not run");
                    }
                    if (reason == null && r.equivPartner != null && !r.equiv && !deferred.containsKey(r.equivPartner)) {
                        problems.add(relpath + ": equivalence check against " + r.equivPartner + " did not run");
                    }
                }
                if (reason != null) {
                    if (!fails) {
                        problems.add(relpath + " is deferred (" + reason + ") but matches C; remove it from "
                                + deferredName(oracle) + ".txt");
                    } else {
                        String p = Deferred.reasonProblem(reason, needs(relpath));
                        if (p != null) {
                            problems.add(relpath + " " + p + " (" + firstFailure(secs) + ")");
                        }
                    }
                }
            }
        }
        problems.addAll(excusedRowEntryProblems(excused, npoints, inGate));
        if (Deferred.writeRequested()) {
            return problems;
        }
        if (sections != nsections) {
            problems.add("the gate compared " + sections + " sections, not " + nsections
                    + "; fixtures may have been renamed, removed or added");
        }
        if (rtripPaired != nrtrip || equivPaired != nequiv) {
            problems.add("the gate paired " + rtripPaired + " sections for the round trip and " + equivPaired
                    + " for equivalence, not " + nrtrip + " and " + nequiv
                    + "; a regenerated oracle that reorders sections stops the checks silently");
        }
        return problems;
    }

    // ------------------------------------------------------------------
    // resolve_tests
    // ------------------------------------------------------------------

    @Test
    void resolvesEveryOracleRelpath() {
        List<String> missing = new ArrayList<>();
        for (String oracle : ORACLES) {
            for (OracleSection s : parseOracle(oracle)) {
                if (resolveFixture(s.path) == null && !missing.contains(s.path)) {
                    missing.add(s.path);
                }
            }
        }
        assertTrue(missing.isEmpty(), "unresolved fixtures: " + missing);
    }

    /** {@code serialisation/degen1.ast} is the round-tripped form of {@code wcsconv/inputs/degen1.ast}. */
    @Test
    void duplicateBasenamesResolveToTheirOwnFiles() {
        Path a = resolveFixture("wcsconv/inputs/degen1.ast");
        Path b = resolveFixture("serialisation/degen1.ast");
        assertNotNull(a);
        assertNotNull(b);
        assertNotEquals(a, b);
        assertNotEquals(Fixtures.read("wcsconv/inputs/degen1.ast"), Fixtures.read("serialisation/degen1.ast"));
    }

    @Test
    void bareBasenameDoesNotResolve() {
        assertNull(resolveFixture("degen1.ast"));
        assertNull(resolveFixture("brad.map"));
    }

    // ------------------------------------------------------------------
    // parse_tests
    // ------------------------------------------------------------------

    private static final String TOL_LINE =
            "# tol: rtol=1e-07 atol=1e-07  equiv_rtol=1e-09 equiv_atol=1e-09  rtrip_rtol=1e-06 rtrip_atol=0.05\n";

    @Test
    void parsesHeaderBadTokenAndDirection() {
        String text = "# header\n" + TOL_LINE + "\n[foo.map  nin=2 nout=1 dir=forward]\n 1 2  3\n 4 5  BAD\n\n"
                + "[bar.head  nin=1 nout=1 dir=inverse]\n 7  8\n";
        List<OracleSection> secs = OracleFile.parseText(text, "test");
        assertEquals(2, secs.size());
        OracleSection s0 = secs.get(0);
        assertEquals("foo.map", s0.path);
        assertEquals(2, s0.nin);
        assertEquals(1, s0.nout);
        assertTrue(s0.forward);
        assertEquals(2, s0.npoint());
        assertEquals(1.0, s0.inputs()[0][0]);
        assertEquals(5.0, s0.inputs()[1][1]);
        assertEquals(3.0, s0.outputs()[0][0]);
        assertEquals(CValues.BAD, s0.outputs()[0][1]);
        assertFalse(secs.get(1).forward);
    }

    @Test
    void malformedRowIsHardError() {
        String text = TOL_LINE + "[foo.map  nin=2 nout=1 dir=forward]\n  1 2\n";
        assertThrows(IllegalArgumentException.class, () -> OracleFile.parseText(text, "test"));
    }

    @Test
    void parsesAllThreeCommittedOracles() {
        int total = 0;
        for (String oracle : ORACLES) {
            total += parseOracle(oracle).size();
        }
        assertEquals(2648, total);
    }

    // ------------------------------------------------------------------
    // primitive_tests
    // ------------------------------------------------------------------

    /** The golden tolerances every committed oracle states. */
    private static final double GOLDEN_RTOL = 1e-7;

    private static final double GOLDEN_ATOL = 1e-7;

    /** The equivalence tolerances every committed oracle states. */
    private static final double EQUIV_RTOL = 1e-9;

    private static final double EQUIV_ATOL = 1e-9;

    @Test
    void committedOraclesStateTheGoldenTolerances() {
        for (String oracle : ORACLES) {
            OracleSection s = parseOracle(oracle).get(0);
            assertEquals(GOLDEN_RTOL, s.rtol, oracle);
            assertEquals(GOLDEN_ATOL, s.atol, oracle);
            assertEquals(EQUIV_RTOL, s.equivRtol, oracle);
            assertEquals(EQUIV_ATOL, s.equivAtol, oracle);
        }
    }

    @Test
    void withinTolMatchesCSemantics() {
        assertTrue(withinTol(1.0, 1.0, 0.0, 0.0));
        assertTrue(withinTol(1.0 + 4e-16, 1.0, GOLDEN_RTOL, GOLDEN_ATOL));
        assertFalse(withinTol(1.0001, 1.0, GOLDEN_RTOL, GOLDEN_ATOL));
        assertTrue(withinTol(5e-13, 0.0, GOLDEN_RTOL, GOLDEN_ATOL));
        assertTrue(withinTol(CValues.BAD, CValues.BAD, GOLDEN_RTOL, GOLDEN_ATOL));
        assertFalse(withinTol(CValues.BAD, 1.0, GOLDEN_RTOL, GOLDEN_ATOL));
        assertFalse(withinTol(1.0, CValues.BAD, GOLDEN_RTOL, GOLDEN_ATOL));
        assertFalse(withinTol(Double.NaN, 1.0, 1e9, 1e9));
        // Two infinities of the same sign are an exact match; anything else is not.
        assertTrue(withinTol(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, 0.0, 0.0));
        assertFalse(withinTol(Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 1e9, 1e9));
        assertFalse(withinTol(Double.POSITIVE_INFINITY, 1.0, 1e9, Double.POSITIVE_INFINITY));
    }

    @Test
    void withinTolWrapAcceptsFullTurnAndCiPairs() {
        assertTrue(withinTolWrap(1.0, 1.0, GOLDEN_RTOL, GOLDEN_ATOL));
        assertTrue(withinTolWrap(TWO_PI, 0.0, GOLDEN_RTOL, GOLDEN_ATOL));
        assertTrue(withinTolWrap(0.0, TWO_PI, GOLDEN_RTOL, GOLDEN_ATOL));
        assertTrue(withinTolWrap(Math.PI, -Math.PI, GOLDEN_RTOL, GOLDEN_ATOL));
        assertFalse(withinTolWrap(1.0, 2.0, GOLDEN_RTOL, GOLDEN_ATOL));
        assertFalse(withinTolWrap(CValues.BAD, 0.0, GOLDEN_RTOL, GOLDEN_ATOL));
        // Pairs of an arm64 reference and an x86-64 result seen in C's CI.
        assertTrue(withinTolWrap(5.0999352672935785e-17, 6.283185307179586, GOLDEN_RTOL, GOLDEN_ATOL));
        assertTrue(withinTolWrap(1.9478449064398693e-20, 6.283185307179586, GOLDEN_RTOL, GOLDEN_ATOL));
        assertTrue(withinTolWrap(3.141592653589793, -3.141592653589793, GOLDEN_RTOL, GOLDEN_ATOL));
        assertTrue(withinTolWrap(1.0, 1.0000000047018207, GOLDEN_RTOL, GOLDEN_ATOL));
    }

    // ------------------------------------------------------------------
    // loader_tests
    // ------------------------------------------------------------------

    @Test
    void loadsNativeMapping() {
        Loaded l = loadFixture("simplify/matrix_diagonal_to_zoom.map");
        assertNull(l.failure);
        assertEquals(2, l.map.getNin());
        assertNotEquals("FrameSet", l.map.astClass(), "a bare Mapping has no Frame");
    }

    /** A celestial header, which the FitsChan guesses to be FITS-AIPS. */
    private static final String CELESTIAL_HEAD = "wcsconv/inputs/cobe.head";

    /**
     * A {@code .head} fixture reads as a FrameSet, whose base-to-current Mapping is transformed and
     * whose base and current Frames are kept for the angular axes.
     */
    @Test
    void loadsHeadFramesetWithFrames() {
        Loaded l = loadFixture(CELESTIAL_HEAD);
        assertNull(l.failure);
        assertEquals(2, l.map.getNin());
        assertNotNull(l.current, "forward -> current frame");
        assertNotNull(l.base, "inverse -> base frame");
    }

    /**
     * Translation of Rust {@code bare_frame_is_untransformable_and_says_why}. A bare Frame is a
     * Mapping that transforms as the identity in both directions (frame.c {@code Transform}), so
     * C's oracle sections for one record each output equal to its input and a loaded bare Frame
     * reproduces them. Rust's fixture, {@code wcsconv/inputs/specflux.ast}, holds a SpecFrame; this
     * uses the bare CmpFrame {@code wcsconv/framesets/timeplot-head.ast}, of a TimeFrame and a
     * Frame, whose sections C writes the same way.
     */
    @Test
    void bareFrameTransformsAsTheIdentity() throws TransformFailure {
        String relpath = "wcsconv/framesets/timeplot-head.ast";
        Loaded l = loadFixture(relpath);
        assertNull(l.failure);
        assertEquals("CmpFrame", l.map.astClass());
        int nsections = 0;
        for (OracleSection s : parseOracle("framesets")) {
            if (!s.path.equals(relpath)) {
                continue;
            }
            nsections++;
            assertEquals(2, s.nin);
            assertEquals(2, s.nout);
            double[][] in = s.inputs();
            double[][] out = s.outputs();
            assertTrue(Arrays.deepEquals(in, out), s + ": C records the identity");
            assertTrue(Arrays.deepEquals(in, transformSection(l.map, s, in)), s.toString());
        }
        assertEquals(2, nsections, "a forward and an inverse section");
    }

    // ------------------------------------------------------------------
    // override_tests
    // ------------------------------------------------------------------

    @Test
    void parsesIndependentRtripAndGoldenLines() {
        String text = "# comment\n"
                + "rtoff.head off\n"
                + "loose.head 2e-3 4e-2\n"
                + "noisy.map golden-inv off\n"
                + "both.map golden off\n"
                + "fwdonly.map golden-fwd off\n"
                + "rows.map golden-inv-rows 2,3\n"
                + "rows.map golden-fwd-rows 0\n";
        Overrides o = parseOverrides(text);
        assertNull(o.rtrip("rtoff.head", 1e-6, 0.05));
        assertTrue(Arrays.equals(new double[] {2e-3, 4e-2}, o.rtrip("loose.head", 1e-6, 0.05)));
        // A fixture with only a golden line keeps the default round trip.
        assertTrue(Arrays.equals(new double[] {1e-6, 0.05}, o.rtrip("noisy.map", 1e-6, 0.05)));
        assertTrue(!o.goldenOff("rtoff.head", true) && !o.goldenOff("rtoff.head", false));
        assertTrue(!o.goldenOff("noisy.map", true) && o.goldenOff("noisy.map", false));
        assertTrue(o.goldenOff("both.map", true) && o.goldenOff("both.map", false));
        assertTrue(o.goldenOff("fwdonly.map", true) && !o.goldenOff("fwdonly.map", false));
        // A row list narrows the skip instead of switching off the direction.
        assertTrue(!o.goldenOff("rows.map", true) && !o.goldenOff("rows.map", false));
        assertEquals(0b1100L, o.goldenSkipRows("rows.map", false));
        assertEquals(0b1L, o.goldenSkipRows("rows.map", true));
        assertEquals(0L, o.goldenSkipRows("noisy.map", true));
    }

    @Test
    void parsesCommittedOverridesFile() {
        Overrides o = committedOverrides();
        // An allowlist, so that a new override cannot appear unnoticed.
        List<String> rtripOff = new ArrayList<>();
        for (Map.Entry<String, RtripRule> e : o.rtripRules.entrySet()) {
            assertTrue(e.getValue().off, "only disabled round trips, no loosened tolerance: " + e.getKey());
            rtripOff.add(e.getKey());
        }
        Collections.sort(rtripOff);
        // The CSC sweep headers span 360 degrees in x, wider than the quad-cube's plane, and CSC's
        // single-precision polynomials put the inverse of a duplicated pixel 3e-4 degrees from the
        // sky position, so their round trips are off. tnx-cheb: FitsChan converts the TNX Chebyshev
        // distortion to the ordinary polynomial of a TPN WcsMap, and several pixels of that image can
        // have the same sky position; the header and its dump are both listed, since an
        // override is keyed on the relpath.
        assertEquals(
                Arrays.asList(
                        "plot/proj/csc-oblique.head",
                        "plot/proj/csc.head",
                        "wcsconv/framesets/tnx-cheb-head.ast",
                        "wcsconv/inputs/tnx-cheb.head"),
                rtripOff);

        // neg_unitnormmap_inv_fwd_diffcentre's inverse at the all-zero sample (row 2) is BAD or a
        // direction made of rounding noise, depending on whether a multiply and an add are fused,
        // so only that row is skipped; so are inverse row 19 of each CSC sweep header, which moves by
        // 2.4e-5 pixels with the same contraction, and inverse row 11 of csc-pole and its dump.
        String unm = "simplify/neg_unitnormmap_inv_fwd_diffcentre.map";
        assertEquals(
                Arrays.asList(
                        unm,
                        "plot/proj/csc.head",
                        "plot/proj/csc-oblique.head",
                        "wcsconv/inputs/csc-pole.head",
                        "wcsconv/framesets/csc-pole-head.ast"),
                new ArrayList<>(o.goldenRules.keySet()));
        assertTrue(!o.goldenOff(unm, false) && !o.goldenOff(unm, true));
        assertEquals(0b100L, o.goldenSkipRows(unm, false));
        assertEquals(0L, o.goldenSkipRows(unm, true));
        for (String csc : Arrays.asList("plot/proj/csc.head", "plot/proj/csc-oblique.head")) {
            assertTrue(!o.goldenOff(csc, false) && !o.goldenOff(csc, true));
            assertEquals(1L << 19, o.goldenSkipRows(csc, false));
            assertEquals(0L, o.goldenSkipRows(csc, true));
        }
        for (String csc : Arrays.asList("wcsconv/inputs/csc-pole.head", "wcsconv/framesets/csc-pole-head.ast")) {
            assertTrue(!o.goldenOff(csc, false) && !o.goldenOff(csc, true));
            assertEquals(1L << 11, o.goldenSkipRows(csc, false));
            assertEquals(0L, o.goldenSkipRows(csc, true));
        }

        assertTrue(o.badLines.isEmpty(), o.badLines.toString());

        // Pairs whose recorded outputs agree, with a value, at fewer than MIN_CHECKED_INPUTS
        // sampled inputs: Regions that contain a single point or none, which are BAD at almost
        // every sample, and the SphMap cancellation whose rows all disagree as recorded (below).
        List<String> equivOff = new ArrayList<>(o.equivOffRules);
        Collections.sort(equivOff);
        assertEquals(
                Arrays.asList(
                        "simplify/box_pointlist_merge.map",
                        "simplify/cap_box_permmap_null.map",
                        "simplify/cap_box_permmap_null_first.map",
                        "simplify/cap_pointlist_01.map",
                        "simplify/cap_pointlist_02.map",
                        "simplify/defunc_nullregion_2d.map",
                        "simplify/interval_pointlist_merge.map",
                        "simplify/nullregion_merge_tail.map",
                        "simplify/nullregion_parallel_merge_pair.map",
                        "simplify/nullregion_self_simplify.map",
                        "simplify/nullregion_unc_fillfactor_merge.map",
                        "simplify/pointlist_parallel_merge_pair.map",
                        "simplify/pointlist_unc_fillfactor_merge.map",
                        "simplify/sph_fwd_inv_unitradius_cancel.map"),
                equivOff);

        // Rows at which the recorded .map and .simp outputs disagree: Region merges in parallel,
        // which make a point AST__BAD that was BAD on one axis only, and those whose uncertainty
        // or mesh differs at the boundary samples; a Polygon whose curved edges become chords; and
        // the SphMap with UnitRadius set and its inverse, the identity only on the unit sphere, at
        // every row.
        Map<String, Long> equivRows = new TreeMap<>(o.equivRowRules);
        Map<String, Long> expectRows = new TreeMap<>();
        expectRows.put("simplify/box_nullregion_merge.map", parseRowList("0,1,7,10,11,14,15,18,19,22,23"));
        expectRows.put("simplify/box_parallel_merge.map", parseRowList("5,6,7,9,10,12,13,18,19,20,23"));
        expectRows.put("simplify/box_pointlist_merge.map", parseRowList("3,6,8"));
        expectRows.put("simplify/box_unc_fillfactor_merge.map", parseRowList("6,7,8,9,10,12,14,17,18,19,20,21,22,23"));
        expectRows.put("simplify/cap_poly_bend_allowed.map", parseRowList("8"));
        expectRows.put("simplify/interval_nullregion_merge.map", parseRowList("0,5,7,9,11,13,15,17,19,21,23"));
        expectRows.put("simplify/interval_parallel_merge.map", parseRowList("5,6,7,9,10,12,13,18,19,20,23"));
        expectRows.put("simplify/interval_pointlist_merge.map", parseRowList("3,6"));
        expectRows.put("simplify/interval_unc_fillfactor_merge.map", parseRowList("4,5,6,11,12,16,17,18,19,22,23"));
        expectRows.put("simplify/merge_box_fillfactor_product.map", parseRowList("5,6,7,9,10,12,13,18,19,20,23"));
        expectRows.put("simplify/merge_box_meshsize_scaled.map", parseRowList("5,6,7,9,10,12,13,18,19,20,23"));
        expectRows.put("simplify/merge_interval_meshsize_scaled.map", parseRowList("5,6,7,9,11,12,13,17,19,23"));
        expectRows.put("simplify/pointlist_parallel_merge_pair.map", parseRowList("6"));
        expectRows.put("simplify/pointlist_unc_fillfactor_merge.map", parseRowList("6"));
        expectRows.put("simplify/sph_fwd_inv_unitradius_cancel.map", (1L << 24) - 1);
        assertEquals(expectRows, equivRows);

        // y = x^2 followed by an inverse fitted with astPolyTran: the identity only to the fit's
        // accuracy, 4.6e-8, so compared to that rather than to 1e-9.
        assertEquals(Collections.singleton("simplify/poly_fitted_inverse_cancel.map"), o.equivTolRules.keySet());
        assertArrayEquals(
                new double[] {1e-7, 1e-7},
                o.equivTol("simplify/poly_fitted_inverse_cancel.map", EQUIV_RTOL, EQUIV_ATOL),
                0.0);

        // Lone .maps with a value at one sampled input at most: two NullRegions in series, two
        // PointLists of one point in series, and a WcsMap that never receives a usable coordinate.
        List<String> valuesOff = new ArrayList<>(o.valuesOffRules);
        Collections.sort(valuesOff);
        assertEquals(
                Arrays.asList(
                        "simplify/neg_nullregion_series.map",
                        "simplify/neg_pointlist_series.map",
                        "simplify/neg_wcsmap_perm_disconnect_lower.map"),
                valuesOff);

        // The parser still works, so a future entry would take effect.
        Overrides probe = parseOverrides("a.head off\nb.map golden-inv off\nc.map golden-fwd-rows 0,5,63\n"
                + "waived.map equiv off\nnotoff.map equiv on\nallbad.map values off\n"
                + "differs.map equiv-rows 1,2\nloose.map equiv-tol 1e-7 2e-7\n");
        assertNull(probe.rtrip("a.head", 1e-6, 0.05));
        assertTrue(probe.goldenOff("b.map", false));
        assertFalse(probe.goldenOff("c.map", true));
        assertEquals(1L | 1L << 5 | 1L << 63, probe.goldenSkipRows("c.map", true));
        assertEquals(0L, probe.goldenSkipRows("c.map", false));
        // An equivalence line affects neither round-trip nor golden lookups, and only "off" waives
        // the check.
        assertTrue(probe.equivOff("waived.map") && !probe.equivOff("noisy.map"));
        assertFalse(probe.equivOff("notoff.map"));
        assertArrayEquals(new double[] {1e-6, 0.05}, probe.rtrip("waived.map", 1e-6, 0.05), 0.0);
        assertTrue(!probe.goldenOff("waived.map", true) && !probe.goldenOff("waived.map", false));
        // A value line is looked up independently of an equivalence line, and a row list for
        // disagreements independently of both.
        assertTrue(probe.valuesOff("allbad.map") && !probe.equivOff("allbad.map"));
        assertFalse(probe.valuesOff("waived.map"));
        assertEquals(0x6L, probe.equivAcceptRows("differs.map"));
        assertFalse(probe.equivOff("differs.map"));
        assertEquals(0L, probe.equivAcceptRows("waived.map"));
        assertArrayEquals(new double[] {1e-6, 0.05}, probe.rtrip("differs.map", 1e-6, 0.05), 0.0);
        assertArrayEquals(new double[] {1e-7, 2e-7}, probe.equivTol("loose.map", EQUIV_RTOL, EQUIV_ATOL), 0.0);
        assertArrayEquals(
                new double[] {EQUIV_RTOL, EQUIV_ATOL}, probe.equivTol("differs.map", EQUIV_RTOL, EQUIV_ATOL), 0.0);
        assertArrayEquals(new double[] {1e-6, 0.05}, probe.rtrip("loose.map", 1e-6, 0.05), 0.0);
        assertTrue(probe.badLines.isEmpty());
        // An equiv-tol line with a tolerance missing, or not positive, is reported and ignored
        // rather than applied with a zero tolerance.
        probe = parseOverrides("short.map equiv-tol 1e-7\nzero.map equiv-tol 0 0\nfine.map equiv-tol 1e-5 1e-6\n");
        assertEquals(2, probe.badLines.size(), probe.badLines.toString());
        assertArrayEquals(
                new double[] {EQUIV_RTOL, EQUIV_ATOL}, probe.equivTol("short.map", EQUIV_RTOL, EQUIV_ATOL), 0.0);
        assertArrayEquals(
                new double[] {EQUIV_RTOL, EQUIV_ATOL}, probe.equivTol("zero.map", EQUIV_RTOL, EQUIV_ATOL), 0.0);
        assertArrayEquals(new double[] {1e-5, 1e-6}, probe.equivTol("fine.map", EQUIV_RTOL, EQUIV_ATOL), 0.0);
    }

    @Test
    void parsesRowListsAsC() {
        assertEquals(0L, parseRowList(""));
        assertEquals(1L | 1L << 63, parseRowList("0,63"));
        assertEquals(0L, parseRowList("64,-1"));
    }

    // ------------------------------------------------------------------
    // Excused rows
    // ------------------------------------------------------------------

    @Test
    void parsesOracleRowLines() {
        String text = "# comment\n\n"
                + "wcsconv/inputs/a.head inverse 3,0,12 | BAD in C, finite here, beside the pole\n"
                + "simplify/b.map  forward  5 | finite in C, BAD here\n";
        Map<String, ExcusedRows> rows = parseOracleRows(text, "test");
        assertEquals(
                Arrays.asList("wcsconv/inputs/a.head inverse", "simplify/b.map forward"),
                new ArrayList<>(rows.keySet()));
        ExcusedRows a = rows.get(sectionKey("wcsconv/inputs/a.head", false));
        assertEquals("wcsconv/inputs/a.head", a.relpath);
        assertFalse(a.forward);
        assertEquals(Arrays.asList(0, 3, 12), new ArrayList<>(a.rows));
        assertEquals("BAD in C, finite here, beside the pole", a.cause);
        ExcusedRows b = rows.get(sectionKey("simplify/b.map", true));
        assertTrue(b.forward);
        assertEquals(Collections.singletonList(5), new ArrayList<>(b.rows));
        assertTrue(parseOracleRows("# only a comment\n", "test").isEmpty());
    }

    @Test
    void malformedOracleRowLinesAreHardErrors() {
        List<String> bad = Arrays.asList(
                "a.head inverse 3",
                "a.head inverse 3 |",
                "a.head 3 | cause",
                "a.head backward 3 | cause",
                "a.head inverse 3 4 | cause",
                "a.head inverse -1 | cause",
                "a.head inverse +1 | cause",
                "a.head inverse 1,,2 | cause",
                "a.head inverse 1, | cause",
                "a.head inverse x | cause",
                "a.head inverse 1,1 | cause",
                "a.head inverse 1 | cause\na.head inverse 2 | cause",
                "a.head other 1 | cause");
        for (String line : bad) {
            assertThrows(IllegalArgumentException.class, () -> parseOracleRows(line + "\n", "test"), line);
        }
        // A probe's lines that are not transformed points are a third kind of rows.
        ExcusedRows other =
                parseOracleRows("probes/p/case other 2 | c\n", "test").get("probes/p/case other");
        assertEquals("other", other.kind);
        assertFalse(other.forward);
        // The two directions of one fixture are two sections.
        assertEquals(
                2,
                parseOracleRows("a.head forward 1 | c\na.head inverse 1 | c\n", "test")
                        .size());
    }

    @Test
    void everyProbeRowEntryIsReadByItsProbeTest() {
        List<String> problems = unclaimedProbeRows(committedOracleRows(), PROBE_ROW_TESTS);
        assertTrue(problems.isEmpty(), String.join("\n", problems));
        Map<String, ExcusedRows> other = parseOracleRows("probes/other_probe/case forward 0 | c\n", "test");
        assertEquals(1, unclaimedProbeRows(other, PROBE_ROW_TESTS).size());
        assertEquals(
                1,
                unclaimedProbeRows(
                                Collections.<String, ExcusedRows>emptyMap(),
                                Collections.singletonMap("other_probe", NormMapProbeTest.ROWS_PREFIX))
                        .size());
    }

    @Test
    void parsesCommittedOracleRows() {
        for (ExcusedRows x : committedOracleRows().values()) {
            assertFalse(x.rows.isEmpty(), x.relpath);
        }
    }

    @Test
    void listedRowsAreExcusedAndThoseMatchingCReported() {
        List<AxisMiss> misses = Arrays.asList(
                new AxisMiss(CheckKind.GOLDEN_INV, 1, 0, 1.0, 2.0),
                new AxisMiss(CheckKind.GOLDEN_INV, 2, 0, CValues.BAD, 2.0),
                new AxisMiss(CheckKind.ROUND_TRIP, 2, 1, 1.0, 3.0));
        Excusal x = excuseRows(misses, new TreeSet<>(Arrays.asList(2, 5)));
        assertEquals(1, x.misses.size());
        assertEquals(1, x.misses.get(0).row);
        assertEquals(Collections.singletonList(5), new ArrayList<>(x.matching));

        Excusal all = excuseRows(misses, new TreeSet<>(Arrays.asList(1, 2)));
        assertTrue(all.misses.isEmpty());
        assertTrue(all.matching.isEmpty());

        OracleSection s = OracleFile.parseText(TOL_LINE + "[x.head nin=1 nout=1 dir=inverse]\n 1 1\n", "test")
                .get(0);
        SectionReport r = new SectionReport("headers", s);
        assertNull(matchingRowsProblem(r), "no rows listed");
        r.matchingListedRows = all.matching;
        assertNull(matchingRowsProblem(r), "every listed row still differs");
        r.matchingListedRows = x.matching;
        String p = matchingRowsProblem(r);
        assertNotNull(p);
        assertTrue(p.contains("x.head inverse") && p.contains("[5]"), p);
    }

    @Test
    void aRowWhoseOutcomeDependsOnTheRuntimeMayMatchC() {
        Map<String, ExcusedRows> listed = parseOracleRows(
                "a.head inverse 0 | runtime Math: the sign of a rounding residue\nb.head forward 1 | IEEE arithmetic\n",
                "test");
        assertTrue(listed.get(sectionKey("a.head", false)).mayMatch);
        assertFalse(listed.get(sectionKey("b.head", true)).mayMatch);
    }

    @Test
    void oracleRowEntriesMustNameComparedSections() {
        Map<String, ExcusedRows> listed = parseOracleRows(
                "a.head inverse 0,3 | c\nb.head forward 1 | c\nc.head forward 4 | c\nd.map forward 9 | c\n", "test");
        Map<String, Integer> npoints = new LinkedHashMap<>();
        npoints.put(sectionKey("a.head", false), 4);
        npoints.put(sectionKey("b.head", true), 2);
        npoints.put(sectionKey("c.head", true), 4);
        npoints.put(sectionKey("c.head", false), 8);
        List<String> problems = excusedRowEntryProblems(listed, npoints, TransformOracleTest::isHeadSection);
        assertEquals(1, problems.size(), problems.toString());
        assertTrue(problems.get(0).contains("row 4 of c.head forward"), problems.get(0));
        npoints.remove(sectionKey("b.head", true));
        problems = excusedRowEntryProblems(listed, npoints, TransformOracleTest::isHeadSection);
        assertEquals(2, problems.size(), problems.toString());
        assertTrue(problems.get(0).contains("b.head forward, which is not an oracle section"), problems.get(0));
        // d.map belongs to another gate.
        assertEquals(
                1,
                excusedRowEntryProblems(listed, npoints, TransformOracleTest::isSimplifySection)
                        .size());
        // Rows of a probe's output belong to no gate.
        Map<String, ExcusedRows> probeRows = parseOracleRows("probes/p/case forward 0 | c\n", "test");
        for (Predicate<String> gate : Arrays.<Predicate<String>>asList(
                TransformOracleTest::isHeadSection,
                TransformOracleTest::isSlamapSection,
                TransformOracleTest::isSimplifySection)) {
            assertTrue(excusedRowEntryProblems(probeRows, npoints, gate).isEmpty());
        }
    }

    // ------------------------------------------------------------------
    // transform_tests
    // ------------------------------------------------------------------

    @Test
    void bareMappingAllAxesAngular() {
        Loaded l = loadFixture("simplify/matrix_diagonal_to_zoom.map");
        OracleSection s = OracleFile.parseText(TOL_LINE + "[x.map nin=2 nout=2 dir=forward]\n", "test")
                .get(0);
        boolean[] flags = angularFlags(l.map, s);
        assertTrue(flags[0] && flags[1]);
        assertEquals(2, flags.length);
    }

    /** A FrameSet's plain Frames do not wrap their axes, so none of its output axes is angular. */
    @Test
    void framesetOfPlainFramesHasNoAngularAxes() {
        FrameSet fs = new FrameSet(new Frame(2));
        fs.addFrame(FrameSet.AST__BASE, new ZoomMap(2, 2.0), new Frame(2));
        for (String dir : new String[] {"forward", "inverse"}) {
            OracleSection s = OracleFile.parseText(TOL_LINE + "[x.ast nin=2 nout=2 dir=" + dir + "]\n", "test")
                    .get(0);
            boolean[] flags = angularFlags(fs, s);
            assertEquals(2, flags.length);
            assertFalse(flags[0] || flags[1], dir);
        }
    }

    /**
     * The longitude axis of a {@code .head} fixture's celestial current Frame is angular; the GRID
     * axes of its base Frame, a plain Frame that normalises nothing, are not.
     */
    @Test
    void skyframeLongitudeIsCyclicPixelIsNot() {
        Loaded l = loadFixture(CELESTIAL_HEAD);
        assertNull(l.failure);
        boolean[] fwd = angularFlags(
                l,
                OracleFile.parseText(TOL_LINE + "[cobe.head nin=2 nout=2 dir=forward]\n", "test")
                        .get(0));
        assertTrue(fwd[0] || fwd[1], "at least one axis cyclic (sky longitude)");
        boolean[] inv = angularFlags(
                l,
                OracleFile.parseText(TOL_LINE + "[cobe.head nin=2 nout=2 dir=inverse]\n", "test")
                        .get(0));
        assertFalse(inv[0] || inv[1], "pixel axes are not cyclic");
    }

    @Test
    void transformReproducesOracleShape() throws TransformFailure {
        Loaded l = loadFixture("simplify/matrix_diagonal_to_zoom.map");
        OracleSection s = OracleFile.parseText(
                        TOL_LINE + "[x.map nin=2 nout=2 dir=forward]\n 1 3 0 0\n 2 4 0 0\n", "test")
                .get(0);
        double[][] out = transformSection(l.map, s, s.inputs());
        assertEquals(2, out.length);
        assertEquals(2, out[0].length);
    }

    // ------------------------------------------------------------------
    // check_tests
    // ------------------------------------------------------------------

    @Test
    void goldenFlagsOutOfToleranceAxis() {
        double[][] live = {{1.0, 2.0}};
        double[][] recorded = {{1.0, 2.5}};
        List<AxisMiss> misses = compareGolden(
                CheckKind.GOLDEN_FWD, live, recorded, new boolean[] {false}, 0L, GOLDEN_RTOL, GOLDEN_ATOL);
        assertEquals(1, misses.size());
        assertEquals(1, misses.get(0).row);
        assertEquals(0, misses.get(0).axis);
    }

    /**
     * The absolute tolerance is scaled per axis. Each axis here is out by 1e-9: a mismatch on the
     * axis in metres, where it is 0.2% of the value, but not on the axis in radians (C's {@code
     * selftest} of {@code compare_outputs}).
     */
    @Test
    void goldenScalesTheAbsoluteToleranceToEachAxis() {
        double[][] recorded = {{0.0, 1.5}, {5.0e-7, 5.05e-7}};
        double[][] live = {{1e-9, 1.5}, {5.01e-7, 5.05e-7}};
        List<AxisMiss> misses = compareGolden(
                CheckKind.GOLDEN_FWD, live, recorded, new boolean[] {true, false}, 0L, GOLDEN_RTOL, GOLDEN_ATOL);
        assertEquals(1, misses.size());
        assertEquals(0, misses.get(0).row);
        assertEquals(1, misses.get(0).axis);
    }

    @Test
    void axisToleranceIsScaledOnlyBelowOne() {
        assertEquals(1e-7, axisAtol(1e-7, 0.0));
        assertEquals(1e-7 * 0.5, axisAtol(1e-7, 0.5));
        assertEquals(1e-7, axisAtol(1e-7, 1.0));
        assertEquals(1e-7, axisAtol(1e-7, 300.0));
        assertEquals(0.25, axisScale(new double[] {CValues.BAD, -0.25, Double.NaN, Double.NEGATIVE_INFINITY, 0.125}));
        assertEquals(0.0, axisScale(new double[] {CValues.BAD, Double.POSITIVE_INFINITY}));
    }

    /** Live {@code .map} and {@code .simp} outputs that differ where the record agrees are a mismatch. */
    @Test
    void equivFlagsLiveDivergenceWhereTheRecordAgrees() {
        double[][] inputs = {{0.0, 1.0}};
        double[][] mapRef = {{10.0, 1.0}};
        double[][] mapLive = {{10.0, 1.0}};
        double[][] simpLive = {{10.0, 9.0}};
        EquivResult r = compareEquiv(
                inputs, mapLive, simpLive, mapRef, mapRef, new boolean[] {false}, EQUIV_RTOL, EQUIV_ATOL, 0L);
        assertEquals(1, r.misses.size());
        assertEquals(1, r.misses.get(0).row);
        assertEquals(CheckKind.EQUIVALENCE, r.misses.get(0).check);
        assertEquals(2, r.nagree);
        assertEquals(0, r.nstale);
    }

    private static EquivResult equiv(
            double[][] inputs,
            double[][] mapLive,
            double[][] simpLive,
            double[][] mapRef,
            double[][] simpRef,
            long acc) {
        return compareEquiv(
                inputs, mapLive, simpLive, mapRef, simpRef, new boolean[] {false}, EQUIV_RTOL, EQUIV_ATOL, acc);
    }

    /**
     * A row whose recorded {@code .map} and {@code .simp} outputs disagree fails unless the row is
     * accepted, and the distinct inputs at which they agree with a value are counted: not rows that
     * disagree, not rows that are BAD in both, and not a repeated input twice. An accepted row that
     * agrees is stale.
     */
    @Test
    void equivFailsRowsWhereRecordedDisagreeUnlessAccepted() {
        double[][] inputs = {{0.0, 1.0, 2.0}};
        double[][] r0 = {{1.0, 2.0, 3.0}};
        double[][] r1 = {{1.0, 9.0, CValues.BAD}};
        EquivResult r = equiv(inputs, r0, r0, r0, r1, 0L);
        assertEquals(2, r.misses.size());
        for (AxisMiss m : r.misses) {
            assertEquals(CheckKind.EQUIV_RECORDED, m.check);
        }
        assertEquals(1, r.misses.get(0).row);
        assertEquals(2, r.misses.get(1).row);
        assertEquals(1, r.nagree);
        assertEquals(0, r.nstale);

        r = equiv(inputs, r0, r0, r0, r1, 0x6L);
        assertTrue(r.misses.isEmpty());
        assertEquals(1, r.nagree);
        assertEquals(0, r.nstale);

        double[][] none = {{5.0, 9.0, CValues.BAD}};
        r = equiv(inputs, r0, r0, r0, none, 0x7L);
        assertTrue(r.misses.isEmpty());
        assertEquals(0, r.nagree);

        double[][] bad2 = {{CValues.BAD, CValues.BAD, 3.0}};
        r = equiv(inputs, bad2, bad2, bad2, bad2, 0L);
        assertTrue(r.misses.isEmpty());
        assertEquals(1, r.nagree);

        r = equiv(inputs, bad2, bad2, bad2, bad2, 0x1L);
        assertEquals(1, r.nstale);
        assertEquals(1, r.misses.size());
        assertEquals(CheckKind.EQUIV_STALE, r.misses.get(0).check);
        assertEquals(0, r.misses.get(0).row);

        double[][] repIn = {{0.0, 0.0, 1.0}};
        r = equiv(repIn, r0, r0, r0, r0, 0L);
        assertTrue(r.misses.isEmpty());
        assertEquals(2, r.nagree);
    }

    /** A row counts as valued if any of its outputs is not BAD, and a repeated input once. */
    @Test
    void valuedInputsCountDistinctRowsWithAValue() {
        OracleSection s = OracleFile.parseText(
                        TOL_LINE + "[synthetic.map nin=1 nout=2 dir=forward]\n 0 BAD BAD\n 1 1 BAD\n 2 BAD 2\n 1 4 5\n",
                        "test")
                .get(0);
        assertEquals(2, valuedInputs(s));
    }

    /**
     * The {@code .simp} of a {@code .map} is found by its name, and a pair that cannot be compared is
     * told apart from two sections that are not a pair, since the first is a failure and the
     * second is not.
     */
    @Test
    void pairStateTellsAnUncomparablePairFromNoPair() {
        List<OracleSection> secs = OracleFile.parseText(
                TOL_LINE
                        + "[same.map  nin=1 nout=1 dir=forward]\n 1  3\n 2  4\n"
                        + "[same.simp  nin=1 nout=1 dir=forward]\n 1  3\n 2  4\n"
                        + "[nout.simp  nin=1 nout=2 dir=forward]\n 1  3 0\n 2  4 0\n"
                        + "[same.simp  nin=1 nout=2 dir=forward]\n 1  3 0\n 2  4 0\n"
                        + "[same.simp  nin=1 nout=1 dir=forward]\n 1  3\n"
                        + "[same.simp  nin=1 nout=1 dir=forward]\n 1  3\n 5  4\n"
                        + "[same.simp  nin=2 nout=1 dir=forward]\n 1 0  3\n 2 0  4\n",
                "test");
        OracleSection map = secs.get(0);
        assertEquals(PairState.OK, pairState(map, secs.get(1)));
        assertEquals(PairState.NONE, pairState(null, secs.get(1)));
        assertEquals(PairState.NONE, pairState(map, secs.get(2)));
        assertEquals(PairState.SHAPE, pairState(map, secs.get(3)));
        assertEquals(PairState.INPUTS, pairState(map, secs.get(4)));
        assertEquals(PairState.INPUTS, pairState(map, secs.get(5)));
        assertEquals(PairState.INPUTS, pairState(map, secs.get(6)));
    }

    /**
     * A pair, or a lone {@code .map}, with a value at fewer than {@link #MIN_CHECKED_INPUTS}
     * distinct inputs fails unless its override accepts it, and an override for one with enough
     * values is stale.
     */
    @Test
    void fewerThanTwoValuedInputsNeedAnOverride() {
        List<AxisMiss> m = checkedInputsMisses(CheckKind.EQUIV_NEVER, CheckKind.EQUIV_OVERRIDE, 1, false);
        assertEquals(1, m.size());
        assertEquals(CheckKind.EQUIV_NEVER, m.get(0).check);
        assertEquals(-1, m.get(0).row, "a section's failure names no row");
        assertTrue(checkedInputsMisses(CheckKind.EQUIV_NEVER, CheckKind.EQUIV_OVERRIDE, 1, true)
                .isEmpty());
        assertTrue(checkedInputsMisses(CheckKind.EQUIV_NEVER, CheckKind.EQUIV_OVERRIDE, 0, true)
                .isEmpty());
        assertTrue(checkedInputsMisses(CheckKind.EQUIV_NEVER, CheckKind.EQUIV_OVERRIDE, 2, false)
                .isEmpty());
        m = checkedInputsMisses(CheckKind.EQUIV_NEVER, CheckKind.EQUIV_OVERRIDE, 2, true);
        assertEquals(1, m.size());
        assertEquals(CheckKind.EQUIV_OVERRIDE, m.get(0).check);
        m = checkedInputsMisses(CheckKind.VALUES_NEVER, CheckKind.VALUES_OVERRIDE, 0, false);
        assertEquals(CheckKind.VALUES_NEVER, m.get(0).check);
        // A failure of a whole section is not excused by a listed row.
        assertEquals(1, excuseRows(m, new TreeSet<>(Arrays.asList(0, 1))).misses.size());
    }

    @Test
    void rtripExcusesOnlyRowsTheReferenceAlsoFails() {
        // A 1-axis identity, so a recovered point forward-maps to itself.
        UnitMap map = new UnitMap(1);
        OracleSection fwd = OracleFile.parseText(
                        TOL_LINE + "[synthetic.head nin=1 nout=1 dir=forward]\n 10 10\n 20 20\n 30 30\n 40 40\n",
                        "test")
                .get(0);
        // Row 0: live recovers (pass). Row 1: live wrong, reference recovers (miss). Row 2: live
        // wrong, reference wrong too (excused). Row 3: live recovers, reference wrong (pass).
        double[][] invLive = {{10.0, 99.0, 99.0, 40.0}};
        double[][] invRef = {{10.0, 20.0, 77.0, 55.0}};
        List<AxisMiss> misses = compareRtrip(map, fwd, invLive, invRef, fwd.rtripRtol, fwd.rtripAtol);
        assertEquals(1, misses.size(), "only row 1 may be reported");
        assertEquals(1, misses.get(0).row);
    }

    // ------------------------------------------------------------------
    // driver_tests
    // ------------------------------------------------------------------

    @Test
    void runsFramesetsOracleWithoutPanicking() {
        assertEquals(
                436,
                runOracle("framesets", committedOverrides(), committedOracleRows())
                        .size());
    }

    // ------------------------------------------------------------------
    // Gates
    // ------------------------------------------------------------------

    /**
     * SlaMap sections: those of the simplify corpus whose file name contains {@code sla}. C pairs
     * none of them for the round trip and 31 for equivalence.
     */
    @Test
    void slamapSectionsMatchOracle() {
        List<String> problems =
                gate(Collections.singletonList("simplify_fixtures"), TransformOracleTest::isSlamapSection, 136, 0, 31);
        assertTrue(problems.isEmpty(), "SlaMap gate:\n" + String.join("\n", problems));
    }

    /** {@code .head} sections, all in {@code headers.oracle}. */
    @Test
    void headSectionsMatchOracle() {
        List<String> problems =
                gate(Collections.singletonList("headers"), TransformOracleTest::isHeadSection, 486, 240, 0);
        assertTrue(problems.isEmpty(), "head gate:\n" + String.join("\n", problems));
    }

    /**
     * Every other section: the rest of the simplify corpus and every native dump. Rust's gate
     * leaves out the sections of the fixtures its port cannot transform (bare Frames, and a
     * FrameSet with a Frame in a Mapping slot); here a Frame is a Mapping, as in C, so the gate
     * covers those sections too.
     */
    @Test
    void simplifySectionsMatchOracle() {
        List<String> problems = gate(
                Arrays.asList("simplify_fixtures", "framesets"),
                TransformOracleTest::isSimplifySection,
                2026,
                RTRIP_SIMPLIFY,
                324);
        assertTrue(problems.isEmpty(), "simplify gate:\n" + String.join("\n", problems));
    }

    private static final int RTRIP_SIMPLIFY = 216;

    @Test
    void everyOracleSectionIsGated() {
        List<String> ungated = new ArrayList<>();
        int total = 0;
        for (String oracle : ORACLES) {
            for (OracleSection s : parseOracle(oracle)) {
                total++;
                if (!isHeadSection(s.path) && !isSlamapSection(s.path) && !isSimplifySection(s.path)) {
                    ungated.add(s.path);
                }
            }
        }
        assertTrue(ungated.isEmpty(), "sections no gate covers: " + ungated);
        assertEquals(2648, total);
    }

    /**
     * Fixtures the generator scans that have no oracle section, each with its reason, as {@code
     * fixtures/oracle/README.md} accounts for them: the simplify fixtures with no transform in
     * either direction, the two headers that read as a bare CmpFrame carrying no Mapping, and the
     * dumps that are not Mappings at all. An allowlist rather than a count, so that a fixture that
     * gains or loses its section is named.
     */
    static final Map<String, String> NO_SECTION = noSection();

    private static Map<String, String> noSection() {
        Map<String, String> m = new TreeMap<>();
        for (String f : Arrays.asList(
                "cap_matrixmap_04.map",
                "cap_specmap_02.map",
                "cap_specmap_02.simp",
                "neg_ratemap_different_inner.map",
                "neg_ratemap_diff_indices.map",
                "neg_ratemap_diff_inner.map",
                "ratemap_inverse_cancel.map",
                "selectormap_inverse_cancel.map",
                "selectormap_inverse_cancel_tail.map")) {
            m.put("simplify/" + f, "no transform in either direction");
        }
        for (String f : Arrays.asList("specflux", "timeplot")) {
            m.put(
                    "wcsconv/inputs/" + f + ".head",
                    "reads as a bare CmpFrame, which C's loader takes from a header only as a FrameSet");
        }
        m.put("programs/teststcschan/stcschan-test1-doc3-props.ast", "a KeyMap");
        m.put("programs/testmocchan/backcompat_json.ast", "a MocChan, not a Mapping");
        m.put("programs/testmocchan/backcompat_string.ast", "a MocChan, not a Mapping");
        return Collections.unmodifiableMap(m);
    }

    /**
     * Whether a fixture the generator scans belongs to its scan: {@code simplify/} for {@code .map}
     * and {@code .simp}, and the whole tree for {@code .head} and {@code .ast} (the {@code --corpus}
     * options of the {@code transform_oracle_*} tests in {@code ast_tester/CMakeLists.txt}).
     */
    static boolean inOracleScan(String relpath) {
        return (relpath.startsWith("simplify/") && (relpath.endsWith(".map") || relpath.endsWith(".simp")))
                || relpath.endsWith(".head")
                || relpath.endsWith(".ast");
    }

    /**
     * C's test in {@code check_coverage}: the fixture loads as {@code oracle_load_mapping} loads
     * it (a header only as a FrameSet) and has a forward or an inverse transformation.
     */
    static boolean hasTransform(String relpath) {
        Loaded l = loadFixture(relpath);
        return l.map != null && (l.map.getTranForward() || l.map.getTranInverse());
    }

    /**
     * Every fixture the generator scans has a section unless {@link #NO_SECTION} accounts for it:
     * the port of {@code check_transform_oracle.c}'s {@code --corpus} scan ({@code check_coverage}),
     * which loads each uncovered fixture and fails with {@code NOSECTION} when it has a forward or
     * inverse transformation, since {@code gen_transform_oracle} writes a section for every such
     * fixture and one with none means the oracle predates it. C passes over a fixture that does
     * not load or has no transformation; this also requires each such absence to be listed, as
     * Rust's {@code every_transformable_fixture_has_a_section} does, so the README's accounting is
     * checked.
     */
    @Test
    void everyTransformableFixtureHasASection() throws IOException {
        Set<String> covered = new HashSet<>();
        for (String oracle : ORACLES) {
            for (OracleSection s : parseOracle(oracle)) {
                covered.add(s.path);
            }
        }
        Path root = Fixtures.root();
        List<String> files = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(root)) {
            walk.filter(Files::isRegularFile)
                    .forEach(p -> files.add(root.relativize(p).toString().replace(File.separatorChar, '/')));
        }
        Collections.sort(files);
        int scanned = 0;
        List<String> unaccounted = new ArrayList<>();
        for (String rel : files) {
            if (!inOracleScan(rel)) {
                continue;
            }
            scanned++;
            if (covered.contains(rel) || NO_SECTION.containsKey(rel)) {
                continue;
            }
            unaccounted.add(
                    hasTransform(rel)
                            ? "NOSECTION " + rel + " (fixture has a transform but no section)"
                            : rel + " has no section and is not accounted for in NO_SECTION");
        }
        assertTrue(unaccounted.isEmpty(), "fixtures outside the oracle:\n" + String.join("\n", unaccounted));
        int coveredInScan = 0;
        for (String rel : covered) {
            coveredInScan += inOracleScan(rel) ? 1 : 0;
        }
        assertEquals(coveredInScan + NO_SECTION.size(), scanned, "fixtures scanned");

        List<String> stale = new ArrayList<>();
        for (Map.Entry<String, String> e : NO_SECTION.entrySet()) {
            String rel = e.getKey();
            if (resolveFixture(rel) == null) {
                stale.add(rel + ": no such fixture (" + e.getValue() + ")");
            } else if (covered.contains(rel)) {
                stale.add(rel + ": now has a section (" + e.getValue() + ")");
            } else if (hasTransform(rel)) {
                stale.add(rel + ": has a transform here, so C should record a section (" + e.getValue() + ")");
            }
        }
        assertTrue(stale.isEmpty(), "NO_SECTION entries to remove or revisit:\n" + String.join("\n", stale));
    }

    /** A fixture with a transformation and no section is what the scan reports. */
    @Test
    void aFixtureWithATransformIsOneTheScanReports() {
        assertTrue(inOracleScan("simplify/matrix_diagonal_to_zoom.map"));
        assertTrue(hasTransform("simplify/matrix_diagonal_to_zoom.map"));
        assertTrue(hasTransform(CELESTIAL_HEAD));
        assertFalse(inOracleScan("simplify/cases.txt"));
        assertFalse(inOracleScan("wcsconv/inputs/a.map"), "a .map outside simplify/ is not scanned");
        for (String rel : NO_SECTION.keySet()) {
            assertTrue(inOracleScan(rel), rel);
        }
    }

    /**
     * A fixture deferred for want of classes still cannot be loaded, so that it is noticed when
     * its classes are ported.
     */
    @Test
    void deferredFixturesStillFailToLoad() {
        List<String> nowLoading = new ArrayList<>();
        for (String oracle : ORACLES) {
            for (Map.Entry<String, String> e :
                    Deferred.load(deferredName(oracle)).entrySet()) {
                boolean measured =
                        e.getValue().startsWith("needs ") || e.getValue().startsWith("encoding ");
                if (measured && loadFixture(e.getKey()).map != null) {
                    nowLoading.add(e.getKey() + " (" + e.getValue() + ")");
                }
            }
        }
        assertTrue(nowLoading.isEmpty(), "these now load; rerun with -Dast.writeDeferred=true: " + nowLoading);
    }

    /** Every deferred list names fixtures of its own oracle, so a stale entry cannot sit unnoticed. */
    @Test
    void deferredListsNameOracleFixtures() {
        for (String oracle : ORACLES) {
            List<String> present = new ArrayList<>();
            for (OracleSection s : parseOracle(oracle)) {
                present.add(s.path);
            }
            for (String key : Deferred.load(deferredName(oracle)).keySet()) {
                assertTrue(present.contains(key), deferredName(oracle) + ".txt names " + key + ", not in " + oracle);
            }
        }
    }

    /**
     * The rows where C's own recorded inverse does not recover the forward input are exactly
     * {@link #RTRIP_REFERENCE_GAPS_LICENSED}, from the oracle files alone.
     */
    @Test
    void referenceRtripGapsAreExactlyTheRecordedSet() {
        Map<String, List<Integer>> found = new TreeMap<>();
        for (String oracle : ORACLES) {
            OracleSection prevFwd = null;
            for (OracleSection s : parseOracle(oracle)) {
                boolean grid = hasExt(s.path, ".head") || hasExt(s.path, ".ast");
                if (!s.forward && grid && pairsAsRtrip(prevFwd, s)) {
                    double[][] fwdOut = prevFwd.outputs();
                    double[][] invRef = s.outputs();
                    for (int row = 0; row < prevFwd.npoint(); row++) {
                        boolean fbad = false;
                        for (double[] col : fwdOut) {
                            fbad |= col[row] == CValues.BAD;
                        }
                        if (!fbad && !referenceRoundTrips(prevFwd, invRef, row, s.rtripRtol, s.rtripAtol)) {
                            found.computeIfAbsent(s.path, k -> new ArrayList<>())
                                    .add(row);
                        }
                    }
                }
                if (s.forward) {
                    prevFwd = s;
                }
            }
        }
        assertEquals(new TreeMap<>(RTRIP_REFERENCE_GAPS_LICENSED), found);
    }
}
