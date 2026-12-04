package uk.ac.starlink.ast;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

/**
 * The mutations of {@link FuzzDriverTest}: a translation of the Rust port's {@code fuzz/src/lib.rs}
 * (line-level mutations of Native dumps and FITS headers, after {@code fuzzlib.py} of the C fuzz
 * campaign against the C library's loaders), with byte-level mutations and dictionary tokens in
 * place of the libFuzzer mutations the Rust port leaves half of its mutations to.
 *
 * <p>The byte-level mutations are those of libFuzzer's {@code MutationDispatcher}: erase bytes,
 * insert a byte or a run of one byte, change a byte or a bit, shuffle bytes, change an ASCII
 * integer, copy part of the input over or into itself, cross over with another input of the
 * corpus, and insert or overwrite a token of the target's dictionary (the Rust port's {@code
 * fuzz/dict/}).
 */
final class FuzzMutator {

    /** The kind of input a target reads. */
    enum Kind {
        /** A Native dump. */
        NATIVE,
        /** A FITS header, one card per line. */
        FITS
    }

    /** Values put in place of a Native item value. */
    private static final String[] NATIVE_VALUES = {
        "\"abc\"",
        "-1",
        "0",
        "1",
        "2",
        "3",
        "99999999999",
        "2147483647",
        "-2147483648",
        "2147483648",
        "-2147483649",
        "1e999",
        "-1e308",
        "1e308",
        "nan",
        "inf",
        "-inf",
        "<bad>",
        "",
        "0x7fffffff",
        "1e-320",
        "100000",
        "65536",
        "-0",
        "1.5",
    };

    /** Class names put in place of the class on a {@code Begin} line. */
    private static final String[] CLASSES = {
        "FrameSet",
        "Frame",
        "SkyFrame",
        "SpecFrame",
        "TimeFrame",
        "CmpFrame",
        "CmpMap",
        "ZoomMap",
        "WinMap",
        "MatrixMap",
        "PermMap",
        "UnitMap",
        "ShiftMap",
        "PolyMap",
        "ChebyMap",
        "LutMap",
        "WcsMap",
        "SphMap",
        "MathMap",
        "SpecMap",
        "TimeMap",
        "SkyAxis",
        "Axis",
        "TranMap",
        "SlaMap",
        "FluxFrame",
        "SpecFluxFrame",
        "Region",
        "Box",
        "Circle",
        "Polygon",
        "Interval",
        "NullRegion",
        "CmpRegion",
        "KeyMap",
        "Plot",
        "Plot3D",
        "SplineMap",
        "SelectorMap",
        "SwitchMap",
        "UnitNormMap",
        "RateMap",
        "NormMap",
        "PcdMap",
        "GrismMap",
        "IntraMap",
        "Moc",
        "DSBSpecFrame",
        "Stc",
        "XphMap",
        "DssMap",
        "Ellipse",
        "PointList",
        "Prism",
        "FitsTable",
        "Table",
        "MocChan",
        "Channel",
        "FitsChan",
        "NoSuchClass",
    };

    /** Values put in place of a FITS card value. */
    private static final String[] FITS_VALUES = {
        "'abc'",
        "1.0E99999",
        "   ",
        "-0",
        "NaN",
        "Inf",
        "-Inf",
        "1e-320",
        "-1",
        "0",
        "1",
        "3",
        "99",
        "100000",
        "2147483647",
        "-2147483648",
        "2147483648",
        "1e300",
        "-1e300",
        "T",
        "'",
        "''",
        "1.5",
    };

    /** Values put in place of an axis count. */
    private static final String[] AXIS_COUNTS = {
        "2147483647", "100000", "99", "100", "-1", "0", "1", "1000", "-2147483648", "2147483648",
    };

    /** Values put in place of a WCS parameter value. */
    private static final String[] WCS_VALUES = {"'abc'", "NaN", "T", "'1.0'", "1.0E99999", "   ", "1e300"};

    /** Cards inserted into a FITS header. */
    private static final String[] EXTRA_CARDS = {
        "WCSAXES =                    9",
        "A_ORDER =                    9",
        "B_ORDER =                    9",
        "A_ORDER =               100000",
        "A_2_0   =                 1e-5",
        "PV2_99  =                    1",
        "PV1_3   =                  400",
        "LONPOLE =                1e300",
        "LATPOLE =                  999",
        "CTYPE1  = 'RA---TPV'",
        "CTYPE1  = 'RA---TAN-SIP'",
        "CTYPE2  = 'DEC--TAN-SIP'",
        "WCSAXES =                    0",
        "NAXIS   =                    0",
        "CTYPE3  = 'RA---TAN'",
        "CD1_1   =                    0",
        "CDELT1  =                    0",
        "PC1_1   =                    0",
        "PC2_2   =                    0",
        "CROTA2  =                1e300",
        "EQUINOX =                   -1",
        "MJD-OBS =                1e300",
        "DATE-OBS= 'garbage'",
        "RADESYS = 'XYZ'",
        "PROJP1  =                    1",
        "CUNIT1  = 'furlong'",
        "WCSAXES =           2147483647",
        "NAXIS   =           2147483647",
        "WCSAXES =                  100",
        "NAXIS1  =           2147483647",
        "NAXIS   =                  999",
        "CTYPE1  = 'RA---TAB'",
        "PS1_0   = 'WCS-TAB'",
        "PV1_0   =           2147483647",
        "CTYPE1  = 'RA---ZPN'",
        "PV2_1   =                 1e10",
        "CTYPE1  = 'RA---HPX'",
        "CTYPE1  = 'RA---XPH'",
        "CTYPE3  = 'FREQ-F2W'",
        "SPECSYS = 'BADSYS'",
        "TIMESYS = 'XXX'",
        "MJDREF  =                  nan",
        "CTYPE1  = 'GLON-TAN'",
        "CTYPE2  = 'DEC--XXX'",
        "CDELT1A =                    1",
        "CTYPE1A = 'RA---TAN'",
        "NAXIS3  =                   -1",
        "WCSNAME = 'x'",
        "CTYPE1  = 'RA---CAR'",
        "CTYPE1  = ''",
        "CTYPE2  = 'RA---TAN'",
    };

    /** CTYPE values, mostly malformed. */
    private static final String[] BAD_CTYPES = {
        "'RA---XXX'",
        "'RA--TAN'",
        "''",
        "'GLON-TAN-SIP'",
        "'FREQ-F2W'",
        "'RA---TAN-TAB'",
        "'DEC--RA'",
        "'RA---TPN'",
        "'VELO-XXX'",
        "'RA---TAN-SIP-X'",
        "'X'",
        "'RA---ZPN'",
        "'RA---HPX'",
        "'RA---XPH'",
        "'DEC--TAN'",
        "'RA---TAN'",
        "'UTC'",
        "'STOKES'",
        "'COMPLEX'",
        "'RA---AZP'",
        "'RA---SZP'",
    };

    /** The keyword prefixes of the WCS parameters given values of the wrong type. */
    private static final String[] WCS_KEYWORDS = {
        "CRVAL", "CDELT", "PC", "CD", "CRPIX", "PV", "PS", "LONPOLE", "LATPOLE",
    };

    /** The most mutations stacked on one input, libFuzzer's default {@code MutateDepth}. */
    static final int MUTATE_DEPTH = 5;

    /** The kind of input mutated. */
    private final Kind kind;

    /** The dictionary tokens. */
    private final List<byte[]> dict;

    /** The inputs mutations start from, and cross over with. */
    private final List<byte[]> corpus;

    /** The longest input made, the longest in the corpus, as libFuzzer's {@code -max_len} defaults to. */
    private final int maxSize;

    FuzzMutator(Kind kind, List<byte[]> dict, List<byte[]> corpus) {
        this.kind = kind;
        this.dict = dict;
        this.corpus = corpus;
        int max = 1;
        for (byte[] c : corpus) {
            max = Math.max(max, c.length);
        }
        this.maxSize = max;
    }

    /** SplitMix64, as the Rust port uses, so that an input can be made again from its seed. */
    static final class Rng {
        private long state;

        Rng(long seed) {
            state = seed;
        }

        /** The golden-ratio increment of SplitMix64's state. */
        static final long GAMMA = 0x9e3779b97f4a7c15L;

        long next() {
            state += GAMMA;
            long z = state;
            z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
            z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
            return z ^ (z >>> 31);
        }

        /** Uniform in [0, 1). */
        double unit() {
            return (next() >>> 11) / (double) (1L << 53);
        }

        /** Uniform in [0, n), or 0 when {@code n} is 0. */
        int below(int n) {
            if (n <= 0) {
                return 0;
            }
            return (int) Long.remainderUnsigned(next(), n);
        }

        <T> T pick(List<T> items) {
            return items.get(below(items.size()));
        }

        String pick(String[] items) {
            return items[below(items.length)];
        }
    }

    /**
     * Input {@code seed}: an input of the corpus with one to {@link #MUTATE_DEPTH} mutations, each
     * chosen by {@code seed} alone.
     */
    byte[] input(long seed) {
        Rng r = new Rng(seed);
        byte[] data = corpus.get(r.below(corpus.size()));
        int depth = 1 + r.below(MUTATE_DEPTH);
        for (int i = 0; i < depth; i++) {
            data = mutate(data, r.next());
        }
        return data;
    }

    /**
     * {@code data} with one mutation, as the Rust port's {@code mutate} makes it: half of the time a
     * line-level mutation, and otherwise, or when there are no lines, a byte-level one.
     */
    byte[] mutate(byte[] data, long seed) {
        Rng r = new Rng(seed);
        if (r.unit() < 0.5) {
            return byteMutation(data, r);
        }
        List<byte[]> lines = splitLines(data);
        if (lines.isEmpty()) {
            return byteMutation(data, r);
        }
        switch (kind) {
            case NATIVE:
                mutateNative(lines, r);
                break;
            case FITS:
                mutateFits(lines, r);
                break;
            default:
                throw new AstException("unexpected fuzz input kind " + kind, AstException.AST__INTER);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(data.length + 64);
        for (byte[] line : lines) {
            out.write(line, 0, line.length);
            out.write('\n');
        }
        byte[] result = out.toByteArray();
        return result.length > maxSize ? Arrays.copyOf(result, maxSize) : result;
    }

    /** The lines of {@code data}, split at each line feed, without an empty last line. */
    private static List<byte[]> splitLines(byte[] data) {
        List<byte[]> lines = new ArrayList<>();
        int start = 0;
        for (int i = 0; i <= data.length; i++) {
            if (i == data.length || data[i] == '\n') {
                lines.add(Arrays.copyOfRange(data, start, i));
                start = i + 1;
            }
        }
        if (!lines.isEmpty() && lines.get(lines.size() - 1).length == 0) {
            lines.remove(lines.size() - 1);
        }
        return lines;
    }

    private static boolean isAsciiWhitespace(byte b) {
        return b == ' ' || b == '\t' || b == '\n' || b == '\f' || b == '\r';
    }

    /** {@code line} without its leading ASCII white space. */
    private static byte[] trimmed(byte[] line, int from) {
        int start = from;
        while (start < line.length && isAsciiWhitespace(line[start])) {
            start++;
        }
        return Arrays.copyOfRange(line, Math.min(start, line.length), line.length);
    }

    private static boolean startsWith(byte[] line, String word) {
        byte[] w = word.getBytes(StandardCharsets.US_ASCII);
        if (line.length < w.length) {
            return false;
        }
        for (int i = 0; i < w.length; i++) {
            if (line[i] != w[i]) {
                return false;
            }
        }
        return true;
    }

    /** Whether {@code line}, without its leading white space, starts with {@code word}. */
    private static boolean starts(byte[] line, String word) {
        return startsWith(trimmed(line, 0), word);
    }

    private static int indexOf(byte[] line, byte b) {
        for (int i = 0; i < line.length; i++) {
            if (line[i] == b) {
                return i;
            }
        }
        return -1;
    }

    private static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] p : parts) {
            out.write(p, 0, p.length);
        }
        return out.toByteArray();
    }

    private static byte[] ascii(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    /** {@code line} with everything after its {@code =} replaced by a space and {@code value}. */
    private static byte[] withValue(byte[] line, String value) {
        int eq = indexOf(line, (byte) '=');
        if (eq < 0) {
            return line.clone();
        }
        return concat(Arrays.copyOf(line, eq + 1), ascii(" " + value));
    }

    /** The integer after the {@code =} of {@code line}, if its first word is one, or null. */
    private static Long integerValue(byte[] line) {
        int eq = indexOf(line, (byte) '=');
        if (eq < 0) {
            return null;
        }
        byte[] rest = Arrays.copyOfRange(line, eq + 1, line.length);
        String text;
        try {
            text = StandardCharsets.UTF_8
                    .newDecoder()
                    .decode(ByteBuffer.wrap(rest))
                    .toString();
        } catch (CharacterCodingException e) {
            return null;
        }
        String[] words = text.trim().split("\\s+", -1);
        if (words[0].isEmpty()) {
            return null;
        }
        try {
            return Long.parseLong(words[0]);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Deletes, duplicates or truncates at a line: the mutations both kinds share. */
    private static void structural(List<byte[]> lines, Rng r, double k) {
        int n = lines.size();
        int i = r.below(n);
        if (k < 0.5) {
            lines.remove(i);
        } else if (k < 0.8) {
            byte[] copy = lines.get(r.below(n)).clone();
            lines.add(i, copy);
        } else {
            lines.subList(i, n).clear();
        }
    }

    private static List<Integer> indices(List<byte[]> lines, Predicate<byte[]> keep) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            if (keep.test(lines.get(i))) {
                out.add(i);
            }
        }
        return out;
    }

    private static void mutateNative(List<byte[]> lines, Rng r) {
        List<Integer> values = indices(
                lines,
                l -> indexOf(l, (byte) '=') >= 0
                        && !starts(l, "#")
                        && !starts(l, "Begin")
                        && !starts(l, "End")
                        && !starts(l, "IsA"));
        List<Integer> begins = indices(lines, l -> starts(l, "Begin "));
        List<Integer> ends = indices(lines, l -> starts(l, "End "));
        double k = r.unit();
        if (k < 0.45 && !values.isEmpty()) {
            int i = r.pick(values);
            lines.set(i, withValue(lines.get(i), r.pick(NATIVE_VALUES)));
        } else if (k < 0.60 && !values.isEmpty()) {
            int i = r.pick(values);
            Long v = integerValue(lines.get(i));
            String value;
            if (v != null) {
                long x = v;
                long[] options = {x - 1, x + 1, x * 2, -x, x + 100, 0};
                value = Long.toString(options[r.below(options.length)]);
            } else {
                value = r.pick(NATIVE_VALUES);
            }
            lines.set(i, withValue(lines.get(i), value));
        } else if (k < 0.84) {
            structural(lines, r, (k - 0.60) / 0.24);
        } else if (k < 0.90 && !begins.isEmpty() && !ends.isEmpty()) {
            int i = r.pick(begins);
            int j = r.pick(ends);
            byte[] t = lines.get(i);
            lines.set(i, lines.get(j));
            lines.set(j, t);
        } else if (!begins.isEmpty()) {
            int i = r.pick(begins);
            byte[] line = lines.get(i);
            int at = beginEnd(line);
            int end = at;
            while (end < line.length && !isAsciiWhitespace(line[end])) {
                end++;
            }
            lines.set(
                    i,
                    concat(
                            Arrays.copyOf(line, at),
                            ascii(r.pick(CLASSES)),
                            Arrays.copyOfRange(line, end, line.length)));
        } else {
            structural(lines, r, 0.0);
        }
    }

    /** The position just after the first {@code "Begin "} in {@code line}, which holds one. */
    private static int beginEnd(byte[] line) {
        byte[] w = ascii("Begin ");
        for (int i = 0; i + w.length <= line.length; i++) {
            if (startsWith(Arrays.copyOfRange(line, i, i + w.length), "Begin ")) {
                return i + w.length;
            }
        }
        throw new AstException("no Begin in a Begin line", AstException.AST__INTER);
    }

    /**
     * {@code line} with its value, from column 11, replaced by {@code value}: a string value starts
     * there, any other is right-justified to column 30.
     */
    private static byte[] withCardValue(byte[] line, String value) {
        byte[] head = Arrays.copyOf(line, Math.min(10, line.length));
        if (value.startsWith("'")) {
            return concat(head, ascii(value));
        }
        return concat(head, ascii(String.format("%20s", value)));
    }

    private static void mutateFits(List<byte[]> lines, Rng r) {
        List<Integer> valued = indices(lines, l -> l.length > 10 && l[8] == '=' && l[9] == ' ');
        List<Integer> numeric = new ArrayList<>();
        for (int i : valued) {
            byte[] v = trimmed(lines.get(i), 10);
            if (v.length > 0 && "-+0123456789.".indexOf((char) (v[0] & 0xff)) >= 0) {
                numeric.add(i);
            }
        }
        double k = r.unit();
        List<Integer> targets;
        String[] values;
        if (k < 0.35) {
            targets = numeric;
            values = FITS_VALUES;
        } else if (k < 0.45) {
            targets = valued;
            values = FITS_VALUES;
        } else if (k < 0.55) {
            targets = keyed(lines, valued, "NAXIS", "WCSAXES");
            values = AXIS_COUNTS;
        } else if (k < 0.62) {
            targets = keyed(lines, valued, "CTYPE");
            values = BAD_CTYPES;
        } else if (k < 0.70) {
            targets = keyed(lines, valued, WCS_KEYWORDS);
            values = WCS_VALUES;
        } else {
            targets = new ArrayList<>();
            values = new String[0];
        }
        if (!targets.isEmpty()) {
            int i = r.pick(targets);
            lines.set(i, withCardValue(lines.get(i), r.pick(values)));
            return;
        }
        int n = lines.size();
        int i = r.below(n);
        if (k < 0.82) {
            structural(lines, r, k < 0.76 ? 0.6 : 0.0);
        } else if (k < 0.90) {
            lines.add(i, ascii(r.pick(EXTRA_CARDS)));
        } else if (k < 0.93) {
            for (int j = 0; j < lines.size(); j++) {
                if (startsWith(lines.get(j), "END")) {
                    lines.remove(j);
                    break;
                }
            }
        } else if (k < 0.97) {
            int cut = r.below(Math.max(lines.get(i).length, 1));
            lines.set(i, Arrays.copyOf(lines.get(i), cut));
        } else {
            byte[] line = lines.get(i);
            int at = r.below(Math.max(line.length, 1));
            if (at < line.length) {
                line[at] = (byte) (32 + r.below(95));
            }
        }
    }

    private static List<Integer> keyed(List<byte[]> lines, List<Integer> valued, String... prefixes) {
        List<Integer> out = new ArrayList<>();
        for (int i : valued) {
            for (String p : prefixes) {
                if (startsWith(lines.get(i), p)) {
                    out.add(i);
                    break;
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------
    // Byte-level mutations
    // ------------------------------------------------------------------

    /** The number of byte-level mutations {@link #byteMutation} chooses from. */
    private static final int BYTE_MUTATIONS = 11;

    /**
     * {@code data} with one byte-level mutation; one that cannot apply to {@code data} (erasing
     * from an empty input, say) is replaced by inserting a byte.
     */
    private byte[] byteMutation(byte[] data, Rng r) {
        byte[] out = null;
        for (int attempt = 0; attempt < BYTE_MUTATIONS && out == null; attempt++) {
            out = byteMutation(data, r, r.below(BYTE_MUTATIONS));
        }
        if (out == null) {
            out = insertBytes(data, r.below(data.length + 1), new byte[] {(byte) r.below(256)});
        }
        return out.length > maxSize ? Arrays.copyOf(out, maxSize) : out;
    }

    private static byte[] insertBytes(byte[] data, int at, byte[] bytes) {
        byte[] out = new byte[data.length + bytes.length];
        System.arraycopy(data, 0, out, 0, at);
        System.arraycopy(bytes, 0, out, at, bytes.length);
        System.arraycopy(data, at, out, at + bytes.length, data.length - at);
        return out;
    }

    private static byte[] overwriteBytes(byte[] data, int at, byte[] bytes) {
        byte[] out = data.clone();
        System.arraycopy(bytes, 0, out, at, Math.min(bytes.length, data.length - at));
        return out;
    }

    /** Mutation {@code which} of {@code data}, or null if it cannot apply. */
    private byte[] byteMutation(byte[] data, Rng r, int which) {
        int n = data.length;
        switch (which) {
            case 0: {
                // EraseBytes
                if (n <= 1) {
                    return null;
                }
                int len = 1 + r.below(Math.max(1, n / 2));
                int at = r.below(n - len + 1);
                byte[] out = new byte[n - len];
                System.arraycopy(data, 0, out, 0, at);
                System.arraycopy(data, at + len, out, at, n - at - len);
                return out;
            }
            case 1:
                // InsertByte
                return insertBytes(data, r.below(n + 1), new byte[] {(byte) r.below(256)});
            case 2: {
                // InsertRepeatedBytes
                byte[] run = new byte[3 + r.below(126)];
                Arrays.fill(run, r.below(2) == 0 ? (byte) r.below(256) : (r.below(2) == 0 ? 0 : (byte) 0xff));
                return insertBytes(data, r.below(n + 1), run);
            }
            case 3: {
                // ChangeByte
                if (n == 0) {
                    return null;
                }
                byte[] out = data.clone();
                out[r.below(n)] = (byte) r.below(256);
                return out;
            }
            case 4: {
                // ChangeBit
                if (n == 0) {
                    return null;
                }
                byte[] out = data.clone();
                int at = r.below(n);
                out[at] = (byte) (out[at] ^ (1 << r.below(8)));
                return out;
            }
            case 5: {
                // ShuffleBytes
                if (n == 0) {
                    return null;
                }
                int len = 1 + r.below(Math.min(n, 8));
                int at = r.below(n - len + 1);
                byte[] out = data.clone();
                for (int i = len - 1; i > 0; i--) {
                    int j = r.below(i + 1);
                    byte t = out[at + i];
                    out[at + i] = out[at + j];
                    out[at + j] = t;
                }
                return out;
            }
            case 6:
                return changeAsciiInteger(data, r);
            case 7: {
                // CopyPart, over or into the input itself
                if (n == 0) {
                    return null;
                }
                int from = r.below(n);
                int len = 1 + r.below(n - from);
                byte[] part = Arrays.copyOfRange(data, from, from + len);
                int to = r.below(n + 1);
                return r.below(2) == 0 ? insertBytes(data, to, part) : overwriteBytes(data, Math.min(to, n - 1), part);
            }
            case 8: {
                // CrossOver with another input of the corpus
                byte[] other = corpus.get(r.below(corpus.size()));
                if (other.length == 0) {
                    return null;
                }
                int from = r.below(other.length);
                int len = 1 + r.below(other.length - from);
                return insertBytes(data, r.below(n + 1), Arrays.copyOfRange(other, from, from + len));
            }
            case 9:
                // AddWordFromManualDictionary, inserted
                return insertBytes(data, r.below(n + 1), dict.get(r.below(dict.size())));
            case 10: {
                // AddWordFromManualDictionary, written over the input
                byte[] word = dict.get(r.below(dict.size()));
                if (n < word.length) {
                    return null;
                }
                return overwriteBytes(data, r.below(n - word.length + 1), word);
            }
            default:
                throw new AstException("unexpected byte mutation " + which, AstException.AST__INTER);
        }
    }

    /**
     * libFuzzer's {@code ChangeASCIIInteger}: a run of ASCII digits from a random position, read as
     * a number and replaced by it plus or minus one, half or twice it, or a random number below its
     * square, written in the same number of characters or more.
     */
    private static byte[] changeAsciiInteger(byte[] data, Rng r) {
        int n = data.length;
        if (n == 0) {
            return null;
        }
        int b = r.below(n);
        while (b < n && (data[b] < '0' || data[b] > '9')) {
            b++;
        }
        if (b == n) {
            return null;
        }
        int e = b;
        while (e < n && data[e] >= '0' && data[e] <= '9') {
            e++;
        }
        long val = 0;
        for (int i = b; i < e && i < b + 18; i++) {
            val = val * 10 + (data[i] - '0');
        }
        switch (r.below(5)) {
            case 0:
                val++;
                break;
            case 1:
                val--;
                break;
            case 2:
                val /= 2;
                break;
            case 3:
                val *= 2;
                break;
            case 4:
                val = val == 0 ? 0 : Long.remainderUnsigned(r.next(), Math.max(1, Math.abs(val * val)));
                break;
            default:
                throw new AstException("unexpected integer change", AstException.AST__INTER);
        }
        byte[] digits = ascii(Long.toString(val));
        byte[] out = new byte[n - (e - b) + digits.length];
        System.arraycopy(data, 0, out, 0, b);
        System.arraycopy(digits, 0, out, b, digits.length);
        System.arraycopy(data, e, out, b + digits.length, n - e);
        return out;
    }

    // ------------------------------------------------------------------
    // Dictionaries
    // ------------------------------------------------------------------

    /**
     * The tokens of a libFuzzer dictionary: each line {@code "token"}, perhaps after a name and
     * {@code =}, with {@code \\}, {@code \"} and {@code \xNN} escapes; lines starting {@code #} and
     * blank lines are ignored.
     */
    static List<byte[]> readDict(Path file) {
        List<String> lines;
        try {
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        List<byte[]> tokens = new ArrayList<>();
        for (String line : lines) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) {
                continue;
            }
            int open = t.indexOf('"');
            if (open < 0 || !t.endsWith("\"") || t.length() - 1 <= open) {
                throw new IllegalArgumentException(file + ": not a dictionary entry: " + line);
            }
            tokens.add(unescape(t.substring(open + 1, t.length() - 1)));
        }
        return tokens;
    }

    private static byte[] unescape(String s) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '\\' && i + 3 < s.length() && s.charAt(i + 1) == 'x') {
                out.write(Integer.parseInt(s.substring(i + 2, i + 4), 16));
                i += 4;
            } else if (c == '\\' && i + 1 < s.length()) {
                out.write(s.charAt(i + 1));
                i += 2;
            } else {
                byte[] b = String.valueOf(c).getBytes(StandardCharsets.UTF_8);
                out.write(b, 0, b.length);
                i++;
            }
        }
        return out.toByteArray();
    }
}
