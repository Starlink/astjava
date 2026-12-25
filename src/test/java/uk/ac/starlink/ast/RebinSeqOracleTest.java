package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * Translation of Rust {@code tests/test_rebinseq_oracle.rs}: sequences of calls against C's {@code
 * astRebinSeq<X>}, from {@code oracle/rebinseq.json}, which C's {@code rebinseq_probe.c} made. Each
 * case gives the status of each call, the count of input pixels used, an FNV-1a hash of the bit
 * patterns of every output value, variance and weight (as doubles) and every 61st output value.
 *
 * <p>The cases of C's {@code UB} type are not run: Java has no unsigned byte. In a case with {@code
 * AST__PARWGT} the first of the probe's spreading parameters is the weight of the input pixels, which
 * Java takes from the flags, and the rest are the scheme's.
 *
 * <p>The weights of five of the cases call {@code sin}, {@code exp} or {@code pow}, whose last bits
 * differ between C's mathematical library and Java runtimes. A case of these whose hash differs is
 * compared with every value of C's, in {@code probes/rebinseq_kernel_probe.out}, within the limits
 * that {@link Limits} works out.
 */
class RebinSeqOracleTest {

    private static Mapping mapping(String name) {
        switch (name) {
            case "shift_whole":
                return new ShiftMap(new double[] {1.0, -2.0});
            case "far":
                return new ShiftMap(new double[] {1000.0, 1000.0});
            default:
                return RebinOracleTest.mapping(name);
        }
    }

    private static int[] ints(JsonNode n) {
        int[] v = new int[n.size()];
        for (int i = 0; i < v.length; i++) {
            v[i] = n.get(i).asInt();
        }
        return v;
    }

    /** An array of the type of the case {@code type} holding {@code v}. */
    static Object pixels(String type, double[] v) {
        Object a;
        switch (type) {
            case "D":
                return v.clone();
            case "F":
                a = new float[v.length];
                break;
            case "I":
                a = new int[v.length];
                break;
            case "B":
                a = new byte[v.length];
                break;
            default:
                throw new IllegalArgumentException("no type " + type);
        }
        for (int k = 0; k < v.length; k++) {
            Array.set(a, k, number(type, v[k]));
        }
        return a;
    }

    /** The value {@code v} as the type of the case {@code type}. */
    static Number number(String type, double v) {
        switch (type) {
            case "D":
                return v;
            case "F":
                return (float) v;
            case "I":
                return (int) v;
            case "B":
                return (byte) v;
            default:
                throw new IllegalArgumentException("no type " + type);
        }
    }

    private static long fnv(long hash, double v) {
        return (hash ^ Double.doubleToLongBits(v)) * 0x100000001b3L;
    }

    /** What a sequence of calls gives. */
    private static final class Result {
        final int[] status;
        final long nused;
        final double[] out;
        final double[] outVar;
        final double[] weights;

        Result(int[] status, long nused, double[] out, double[] outVar, double[] weights) {
            this.status = status;
            this.nused = nused;
            this.out = out;
            this.outVar = outVar;
            this.weights = weights;
        }

        long hash() {
            long h = 0xcbf29ce484222325L;
            for (int k = 0; k < out.length; k++) {
                h = fnv(h, out[k]);
                if (outVar != null) {
                    h = fnv(h, outVar[k]);
                }
            }
            if (weights != null) {
                for (double w : weights) {
                    h = fnv(h, w);
                }
            }
            return h;
        }
    }

    private static double[] doubles(Object a) {
        double[] v = new double[Array.getLength(a)];
        for (int k = 0; k < v.length; k++) {
            v[k] = Array.getDouble(a, k);
        }
        return v;
    }

    private static RebinFlags flags(JsonNode f) {
        RebinFlags flags = new RebinFlags();
        flags.setUseBad(f.get(0).asBoolean());
        flags.setUseVar(f.get(1).asBoolean());
        flags.setGenVar(f.get(2).asBoolean());
        flags.setVarWgt(f.get(3).asBoolean());
        flags.setDisVar(f.get(4).asBoolean());
        flags.setNoNorm(f.get(5).asBoolean());
        flags.setParWgt(f.get(6).asBoolean());
        flags.setConserveFlux(f.get(7).asBoolean());
        return flags;
    }

    /** The input values and variances of call {@code call} as the probe makes them. */
    private static double[][] input(boolean floating, boolean usebad, int n, int call) {
        double[] data = new double[n];
        double[] var = new double[n];
        for (int k = 0; k < n; k++) {
            int j = k + 13 * call;
            data[k] = floating ? (7 * j) % 97 * 0.37 - 10.0 : (7 * j) % 23 - 11;
            var[k] = floating ? (3 * j) % 11 * 0.5 + 0.25 : (3 * j) % 11 + 1;
            if (usebad && j % 17 == 3) {
                data[k] = 120.0;
            }
            if (usebad && j % 19 == 5) {
                var[k] = 120.0;
            }
        }
        return new double[][] {data, var};
    }

    private static Result run(JsonNode c) {
        String type = c.get(1).asText();
        JsonNode maps = c.get(2);
        int ncall = maps.size() + (c.get(3).asBoolean() ? 1 : 0);
        int ndim = c.get(4).asInt();
        int[] lbndIn = ints(c.get(5));
        int[] ubndIn = ints(c.get(6));
        int[] lbndOut = ints(c.get(7));
        int[] ubndOut = ints(c.get(8));
        RebinFlags flags = flags(c.get(12));
        double[] params = new double[3];
        for (int i = 0; i < 3; i++) {
            params[i] = ProbeData.toDouble(c.get(16).get(i));
        }
        int first = 0;
        if (flags.getParWgt()) {
            flags.setInputWeight(params[0]);
            first = 1;
        }
        Mapping.Spreader spread = RebinOracleTest.spreader(c.get(11).asText(), params[first], params[first + 1]);
        boolean varGiven = c.get(14).asBoolean();
        boolean weightsGiven = c.get(15).asBoolean();

        int nin = RebinOracleTest.npix(lbndIn, ubndIn);
        int nout = RebinOracleTest.npix(lbndOut, ubndOut);
        double[] start = new double[nout];
        Arrays.fill(start, 77.0);
        Object out = pixels(type, start);
        Object outVar = varGiven ? pixels(type, start) : null;
        double[] weights = weightsGiven ? new double[flags.getGenVar() ? 2 * nout : nout] : null;
        if (weights != null) {
            Arrays.fill(weights, 5.0);
        }
        long[] nused = {9};
        int[] status = new int[ncall];
        for (int call = 0; call < ncall; call++) {
            boolean floating = "D".equals(type) || "F".equals(type);
            double[][] input = input(floating, flags.getUseBad(), nin, call);
            boolean given = call < maps.size();
            flags.setRebinInit(call == 0);
            flags.setRebinEnd(call == ncall - 1);
            try {
                mapping(maps.get(given ? call : 0).asText())
                        .rebinSeq(
                                ProbeData.toDouble(c.get(19)),
                                ndim,
                                given ? lbndIn : null,
                                given ? ubndIn : null,
                                given ? pixels(type, input[0]) : null,
                                given && c.get(13).asBoolean() ? pixels(type, input[1]) : null,
                                given ? spread : null,
                                flags,
                                ProbeData.toDouble(c.get(17)),
                                c.get(18).asInt(),
                                number(type, 120.0),
                                ndim,
                                lbndOut,
                                ubndOut,
                                given ? ints(c.get(9)) : null,
                                given ? ints(c.get(10)) : null,
                                out,
                                outVar,
                                weights,
                                weightsGiven ? nused : null);
            } catch (AstException e) {
                status[call] = e.getStatus();
            }
        }
        return new Result(status, nused[0], doubles(out), varGiven ? doubles(outVar) : null, weights);
    }

    /** Every value of the cases whose weights call an elementary function, keyed by name and type. */
    private static final Map<String, String> KERNEL_VALUES = ProbeOutput.load("rebinseq_kernel_probe");

    /**
     * The least and greatest value a quantity may have, in Java or in C, given that each weight that
     * calls an elementary function lies within the difference from the other's that {@link
     * RebinOracleTest#forEachWeight} works out. Every operation that follows (sums, products and
     * quotients, rounding to a float or an integer, and truncation to one) is the same in both and
     * never decreases when its exact result increases, so working it out for the ends of its operands'
     * ranges, with the same rounding, gives the ends of the result's: no other allowance is made.
     */
    private static final class Range {
        final double lo;
        final double hi;

        Range(double lo, double hi) {
            this.lo = lo;
            this.hi = hi;
        }

        static Range of(double v) {
            return new Range(v, v);
        }

        Range plus(Range r) {
            return new Range(lo + r.lo, hi + r.hi);
        }

        Range minus(Range r) {
            return new Range(lo - r.hi, hi - r.lo);
        }

        Range times(Range r) {
            return hull(lo * r.lo, lo * r.hi, hi * r.lo, hi * r.hi);
        }

        /** The quotient by {@code r}, which does not include zero. */
        Range over(Range r) {
            return hull(lo / r.lo, lo / r.hi, hi / r.lo, hi / r.hi);
        }

        Range square() {
            Range r = times(this);
            return lo < 0.0 && hi > 0.0 ? new Range(0.0, r.hi) : r;
        }

        private static Range hull(double... v) {
            Arrays.sort(v);
            return new Range(v[0], v[v.length - 1]);
        }

        boolean contains(double v) {
            return v >= lo && v <= hi;
        }

        @Override
        public String toString() {
            return "[" + lo + ", " + hi + "]";
        }
    }

    /**
     * The ranges of the output values, variances and weights of a sequence, from the weights each input
     * pixel gives, without conserving flux. A null element has no range: it depends on whether a sum of
     * weights, or a number of input pixels less one, that cancels to nearly zero is above zero, or its
     * value is beyond the range of its integer type.
     */
    private static final class Limits {
        private final String type;
        private final RebinFlags flags;
        private final double wlim;
        final Range[] out;
        final Range[] outVar;
        final Range[] weights;
        private final int nout;

        /** The number of weights other than zero given to each output pixel. */
        private final int[] n;

        Limits(String type, RebinFlags flags, double wlim, int nout) {
            this.type = type;
            this.flags = flags;
            this.wlim = wlim;
            this.nout = nout;
            out = zeros(nout);
            outVar = zeros(nout);
            weights = zeros(flags.getGenVar() ? 2 * nout : nout);
            n = new int[nout];
        }

        private static Range[] zeros(int n) {
            Range[] r = new Range[n];
            Arrays.fill(r, Range.of(0.0));
            return r;
        }

        /** A double assigned to an element of the arrays, or null if it may be beyond their type's range. */
        private Range store(Range r) {
            double limit;
            switch (type) {
                case "D":
                    return r;
                case "F":
                    return new Range((float) r.lo, (float) r.hi);
                case "I":
                    limit = Integer.MAX_VALUE;
                    break;
                case "B":
                    limit = Byte.MAX_VALUE;
                    break;
                default:
                    throw new IllegalArgumentException("no type " + type);
            }
            Range t = new Range(trunc(r.lo), trunc(r.hi));
            return Math.abs(t.lo) <= limit && Math.abs(t.hi) <= limit ? t : null;
        }

        private static double trunc(double v) {
            return v < 0.0 ? Math.ceil(v) : Math.floor(v);
        }

        /**
         * A double converted as C's {@code CONV} does: rounded to the nearest integer for an integer type
         * and unchanged for a floating one.
         */
        private Range conv(Range r) {
            if ("D".equals(type) || "F".equals(type)) {
                return r;
            }
            return store(new Range(r.lo > 0.0 ? r.lo + 0.5 : r.lo - 0.5, r.hi > 0.0 ? r.hi + 0.5 : r.hi - 0.5));
        }

        private Range add(Range sum, Range term) {
            return sum == null || term == null ? null : store(sum.plus(term));
        }

        /** Adds an input pixel with value {@code v} and variance {@code var} to output pixel {@code o}. */
        void deposit(int o, Range w, double v, double var) {
            Range c = conv(w.times(Range.of(v)));
            c = c == null ? null : store(c);
            out[o] = add(out[o], c);
            weights[o] = weights[o].plus(w);
            if (w.lo != 0.0 || w.hi != 0.0) {
                n[o]++;
            }
            if (flags.getUseVar()) {
                // The variance is multiplied by the weight twice, one product at a time.
                Range a = Range.of(var).times(w);
                Range t = w.lo > 0.0 || w.hi < 0.0 ? a.times(w) : new Range(0.0, var * w.square().hi);
                outVar[o] = add(outVar[o], conv(t));
            } else if (w.lo > 0.0 || w.hi < 0.0) {
                outVar[o] = c == null ? null : add(outVar[o], square(c).over(w));
                weights[o + nout] = weights[o + nout].plus(w.square());
            } else if (w.lo != w.hi) {
                outVar[o] = null;
                weights[o + nout] = weights[o + nout].plus(w.square());
            }
        }

        /** Normalises the sums at the end of the sequence; the mean weight of an input pixel is {@code mwpip}. */
        void normalise(double mwpip) {
            for (int o = 0; o < nout; o++) {
                Range w = weights[o];
                // The mean weight does not cancel, so a part in a million covers its uncertainty.
                double least = flags.getGenVar() ? 0.0 : mwpip * Math.max(wlim, 1.0E-10);
                if (w.hi <= 0.0 || w.hi < least * (1.0 - 1.0E-6)) {
                    out[o] = Range.of(120.0);
                    outVar[o] = Range.of(120.0);
                } else if (w.lo <= least * (1.0 + 1.0E-6)) {
                    out[o] = null;
                    outVar[o] = null;
                } else {
                    out[o] = out[o] == null ? null : store(out[o].over(w));
                    outVar[o] = variance(o, w);
                }
            }
        }

        /** The square of a value of the type, in the type's arithmetic. */
        private Range square(Range r) {
            return "F".equals(type) ? store(r.square()) : r.square();
        }

        private Range variance(int o, Range w) {
            if (flags.getUseVar()) {
                return outVar[o] == null ? null : store(outVar[o].over(w.square()));
            }
            Range spread = w.square().over(weights[o + nout]).minus(Range.of(1.0));
            if (n[o] == 1 || spread.hi <= 0.0) {
                // A single input pixel has no spread.
                return Range.of(120.0);
            }
            if (spread.lo <= 0.0 || outVar[o] == null || out[o] == null) {
                return null;
            }
            Range mean = store(outVar[o].over(w));
            if (mean == null) {
                return null;
            }
            Range v = store(mean.minus(square(out[o])));
            if (v == null) {
                return null;
            }
            v = new Range(Math.max(v.lo, 0.0), Math.max(v.hi, 0.0));
            return store(v.times(Range.of(1.0).over(spread)));
        }
    }

    /** The limits of the case {@code c}, none of whose Mappings is simplified. */
    private static Limits limits(JsonNode c, Mapping.Spreader spread, RebinFlags flags) {
        String type = c.get(1).asText();
        int[] lbndIn = ints(c.get(5));
        int[] ubndIn = ints(c.get(6));
        int[] lbndOut = ints(c.get(7));
        int[] ubndOut = ints(c.get(8));
        Limits limits = new Limits(type, flags, ProbeData.toDouble(c.get(19)), RebinOracleTest.npix(lbndOut, ubndOut));
        double conwgt = flags.getParWgt() ? flags.getInputWeight() : 1.0;
        boolean floating = "D".equals(type) || "F".equals(type);
        for (int call = 0; call < c.get(2).size(); call++) {
            double[][] input = input(floating, flags.getUseBad(), RebinOracleTest.npix(lbndIn, ubndIn), call);
            double[] data = doubles(pixels(type, input[0]));
            double[] var = doubles(pixels(type, input[1]));
            for (RebinOracleTest.Block b : RebinOracleTest.blocks(
                    mapping(c.get(2).get(call).asText()),
                    lbndIn,
                    ubndIn,
                    lbndOut,
                    ubndOut,
                    lbndIn,
                    ubndIn,
                    spread,
                    ProbeData.toDouble(c.get(17)),
                    c.get(18).asInt())) {
                for (int pt = 0; pt < b.npoint; pt++) {
                    double v = data[b.offset[pt]];
                    double vv = var[b.offset[pt]];
                    boolean varUsed = flags.getUseVar() || flags.getVarWgt();
                    if (flags.getUseBad() && (v == 120.0 || (varUsed && vv == 120.0))) {
                        continue;
                    }
                    double factor = flags.getVarWgt() ? conwgt / vv : conwgt;
                    // Twice the difference, for the terms of second order, and two roundings for the factor.
                    RebinOracleTest.WeightUse use = (o, wt, dwt) -> {
                        double w = wt * factor;
                        double dw = 2 * (dwt * factor + 4 * RebinOracleTest.U * Math.abs(w));
                        limits.deposit(o, w == 0.0 && dw == 0.0 ? Range.of(0.0) : new Range(w - dw, w + dw), v, vv);
                    };
                    if (spread.scheme == Mapping.AST__LINEAR) {
                        forEachLinearWeight(b, pt, lbndOut, ubndOut, use);
                    } else {
                        RebinOracleTest.forEachWeight(b, pt, lbndOut, ubndOut, spread, use);
                    }
                }
            }
        }
        return limits;
    }

    /**
     * Gives {@code use} the weight that a point gives each of the pixels linear spreading shares it
     * between. With the VarWgt flag the fraction on each of the {@code n} axes is multiplied by {@code
     * pow(var, -1/n)}, so the weight has {@code n} values of {@code pow}, each within an ulp of the true
     * one in Java and in C and so within 4u of the other's (u = 2^-53), and about {@code 2 n} roundings
     * of u in each, and those that make it from the exact value.
     */
    private static void forEachLinearWeight(
            RebinOracleTest.Block b, int pt, int[] lbndOut, int[] ubndOut, RebinOracleTest.WeightUse use) {
        int ndim = lbndOut.length;
        for (int i = 0; i < ndim; i++) {
            double x = b.coords[i][pt];
            if (x < lbndOut[i] - 0.5 || x >= ubndOut[i] + 0.5 || x == AstObject.AST__BAD) {
                return;
            }
        }
        for (int corner = 0; corner < 1 << ndim; corner++) {
            double w = 1.0;
            int offset = 0;
            int stride = 1;
            boolean same = false;
            for (int i = 0; i < ndim; i++) {
                double x = b.coords[i][pt];
                int ix = (int) Math.floor(x);
                int lo = Math.max(ix, lbndOut[i]);
                int hi = Math.min(ix + 1, ubndOut[i]);
                boolean high = (corner >> i & 1) != 0;
                // At an edge of the grid the two pixels may be one.
                same |= high && hi == lo;
                int pixel = high ? hi : lo;
                w *= 1.0 - Math.abs(x - pixel);
                offset += stride * (pixel - lbndOut[i]);
                stride *= ubndOut[i] - lbndOut[i] + 1;
            }
            if (!same) {
                use.accept(offset, w, 12 * ndim * RebinOracleTest.U * w);
            }
        }
    }

    /** How the values of {@code got} and C's {@code want} fall outside their limits, or null if none does. */
    private static String outside(String what, double[] got, double[] want, Range[] limits) {
        assertEquals(limits.length, got.length, what);
        int free = 0;
        for (int k = 0; k < got.length; k++) {
            if (limits[k] == null) {
                free++;
            } else if (!limits[k].contains(got[k]) || (want != null && !limits[k].contains(want[k]))) {
                return what + " " + k + " is " + got[k] + ", C's " + (want == null ? "not known" : want[k])
                        + ", limits " + limits[k];
            }
        }
        return free > got.length / 4 ? free + " of the " + what + " have no limits" : null;
    }

    /** How the result {@code r} of the case {@code c} differs from the probe's by more than its limits, or null. */
    private static String valueDifference(JsonNode c, Result r) {
        String type = c.get(1).asText();
        String probe = KERNEL_VALUES.get(c.get(0).asText() + " " + type);
        double[] params = new double[3];
        for (int i = 0; i < 3; i++) {
            params[i] = ProbeData.toDouble(c.get(16).get(i));
        }
        RebinFlags flags = flags(c.get(12));
        int first = flags.getParWgt() ? 1 : 0;
        if (flags.getParWgt()) {
            flags.setInputWeight(params[0]);
        }
        Limits limits =
                limits(c, RebinOracleTest.spreader(c.get(11).asText(), params[first], params[first + 1]), flags);
        double[] want = RebinOracleTest.probeValues(probe, "weights", type);
        String diff = outside("weights", r.weights, want.length == 0 ? null : want, limits.weights);
        if (diff != null) {
            return diff;
        }
        limits.normalise(Arrays.stream(r.weights).filter(w -> w > 0.0).sum() / r.nused);
        diff = outside("values", r.out, RebinOracleTest.probeValues(probe, "out", type), limits.out);
        return diff != null
                ? diff
                : outside("variances", r.outVar, RebinOracleTest.probeValues(probe, "var", type), limits.outVar);
    }

    /** The cases of the kernel probe are within their limits, whether or not their hashes match. */
    @Test
    void kernelCasesAreWithinTheirLimits() {
        List<String> failures = new ArrayList<>();
        int ran = 0;
        for (JsonNode c : ProbeData.load("rebinseq").get("CASES")) {
            String name = c.get(0).asText() + " " + c.get(1).asText();
            if (KERNEL_VALUES.containsKey(name)) {
                String diff = valueDifference(c, run(c));
                if (diff != null) {
                    failures.add(name + ": " + diff);
                }
                ran++;
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
        assertEquals(KERNEL_VALUES.size(), ran, "cases run");
        assertEquals(20, ran, "cases run");
    }

    @Test
    void sequencesMatchC() {
        List<String> failures = new ArrayList<>();
        int ran = 0;
        for (JsonNode c : ProbeData.load("rebinseq").get("CASES")) {
            String type = c.get(1).asText();
            if ("UB".equals(type)) {
                continue;
            }
            ran++;
            Result r = run(c);
            JsonNode samples = c.get(23);
            boolean same = samples.size() == (r.out.length + 60) / 61;
            for (int k = 0; same && k < samples.size(); k++) {
                same = Double.doubleToLongBits(ProbeData.toDouble(samples.get(k)))
                        == Double.doubleToLongBits(r.out[61 * k]);
            }
            boolean sameHash = r.hash() == c.get(22).bigIntegerValue().longValue();
            if (KERNEL_VALUES.containsKey(c.get(0).asText() + " " + type) && (!same || !sameHash)) {
                String diff = valueDifference(c, r);
                same = diff == null;
                sameHash = same;
            }
            if (!Arrays.equals(ints(c.get(20)), r.status)
                    || r.nused != c.get(21).asLong()
                    || !same
                    || !sameHash) {
                failures.add(c.get(0).asText() + " " + c.get(1).asText() + ": status " + Arrays.toString(r.status)
                        + " want " + c.get(20) + "; count " + r.nused + " want " + c.get(21) + "; hash "
                        + (sameHash ? "same" : "differs") + "; samples " + (same ? "same" : "differ"));
            }
        }
        assertTrue(failures.isEmpty(), failures.size() + " cases differ:\n" + String.join("\n", failures));
        assertEquals(72, ran, "cases run");
    }

    /** One error case of the probe: its status, out[0], out[1], outVar[0], weights[0] and count. */
    private static double[] errorCase(
            int ndimIn,
            int[] lbndIn,
            boolean inVar,
            boolean outVar,
            boolean weights,
            boolean nused,
            boolean seq,
            RebinFlags flags) {
        int[] l = {1, 1};
        int[] u = {10, 10};
        double[] in = new double[100];
        for (int i = 0; i < 100; i++) {
            in[i] = i % 7;
        }
        double[] var = new double[100];
        Arrays.fill(var, 1.0);
        double[] out = new double[100];
        Arrays.fill(out, 7.0);
        double[] outVars = out.clone();
        double[] wgt = new double[flags.getGenVar() ? 200 : 100];
        Arrays.fill(wgt, 5.0);
        long[] n = {9};
        flags.setRebinInit(seq);
        flags.setRebinEnd(seq);
        int status = 0;
        try {
            new UnitMap(2)
                    .rebinSeqD(
                            0.0,
                            ndimIn,
                            lbndIn,
                            u,
                            in,
                            inVar ? var : null,
                            Mapping.LINEAR_SPREADER,
                            flags,
                            0.0,
                            50,
                            -1.0,
                            2,
                            l,
                            u,
                            l,
                            u,
                            out,
                            outVar ? outVars : null,
                            weights ? wgt : null,
                            nused ? n : null);
        } catch (AstException e) {
            status = e.getStatus();
        }
        return new double[] {status, out[0], out[1], outVars[0], wgt[0], n[0]};
    }

    @Test
    void errorsMatchC() {
        int[] l = {1, 1};
        RebinFlags none = new RebinFlags();
        RebinFlags both = new RebinFlags();
        both.setUseVar(true);
        both.setGenVar(true);
        RebinFlags usevar = new RebinFlags();
        usevar.setUseVar(true);
        RebinFlags varwgt = new RebinFlags();
        varwgt.setVarWgt(true);
        RebinFlags genvar = new RebinFlags();
        genvar.setGenVar(true);
        RebinFlags nonorm = new RebinFlags();
        nonorm.setNoNorm(true);
        nonorm.setGenVar(true);
        double[][] got = {
            errorCase(2, l, true, true, true, true, true, both),
            errorCase(2, l, false, true, true, true, true, usevar),
            errorCase(2, l, false, true, true, true, true, varwgt),
            errorCase(2, l, true, false, true, true, true, usevar),
            errorCase(2, l, true, false, true, true, true, genvar),
            errorCase(2, l, true, true, true, true, true, nonorm),
            errorCase(2, l, true, true, false, true, true, none),
            errorCase(2, l, true, true, true, false, true, none),
            errorCase(1, l, true, true, true, true, true, none),
            errorCase(1, l, true, true, false, true, true, none),
            errorCase(2, new int[] {11, 1}, true, true, true, true, true, usevar),
            errorCase(2, l, true, true, true, true, false, usevar),
        };
        JsonNode want = ProbeData.load("rebinseq").get("ERRORS");
        assertEquals(want.size(), got.length, "cases");
        for (int i = 0; i < got.length; i++) {
            JsonNode w = want.get(i);
            double[] v = new double[6];
            v[0] = w.get(0).asInt();
            for (int k = 0; k < 4; k++) {
                v[k + 1] = ProbeData.toDouble(w.get(1).get(k));
            }
            v[5] = w.get(2).asInt();
            assertArrayEquals(v, got[i], "case " + (i + 1));
        }
    }
}
