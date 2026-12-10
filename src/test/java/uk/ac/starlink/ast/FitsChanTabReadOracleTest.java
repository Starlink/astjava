package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Translation of Rust {@code tests/test_fitschan_tab_read_oracle.rs}: reading FITS-WCS headers whose
 * axes use the {@code -TAB} algorithm of FITS-WCS paper III, against C ({@code fitschan.c}
 * {@code TabMapping}): the look-up tables the FrameSet uses, the errors, the tables left in the
 * FitsChan, the cards left after the read, and a table source.
 *
 * <p>Each case of {@code oracle/fitschan_tab_read.json} (from {@code
 * tools/oracle_fixtures/fitschan_tab_read_probe.c}) is a script of operations the probe ran through
 * the C library, recording the result of each and dumping what is read; the same script is run here
 * and the two transcripts compared exactly. C's table source stores the table it reads with {@code
 * astPutTable}; here the source returns it, and the FitsChan stores it under the name asked for.
 */
class FitsChanTabReadOracleTest {

    /**
     * Cases that differ from C for a reason unrelated to {@code -TAB}, each with the reason. {@link
     * #excludedCasesStillDiffer} fails when one starts to match. Empty, as in the Rust test.
     */
    private static final Map<String, String> EXCLUDED = Collections.emptyMap();

    /**
     * Cases whose transcript holds the rotation matrix of a pair of celestial axes, whose elements
     * hang on the last bits of {@code Math.sin} and {@code Math.cos}, which are not C's libm and
     * differ between platforms, with the reason. In such a case only the {@code M<n>} and {@code
     * IM<n>} lines of the MatrixMap may differ from C's, each value by at most {@link
     * #ROTATION_ULPS} times {@code ulp(1.0)}; every other line is compared exactly, and a case is
     * not reported when it matches C, since on another runtime it may not.
     */
    private static final Map<String, String> RUNTIME_MATH = Collections.singletonMap(
            "mixed",
            "the rotation matrix of the celestial axes (FitsWcsCelestial.wcsNative): Math.sin(-120 deg), from"
                    + " CRVAL2 = -30, is 1 ULP from C's libm (and from StrictMath.sin) on AArch64");

    /**
     * The bound, in units of {@code u = ulp(1.0)}, on the difference between an element of the
     * rotation matrix of {@code wcsNative} and C's, derived from the computation, which is C's
     * operation for operation and differs only in the sines and cosines.
     *
     * <p>The matrix is the unit matrix rotated three times with {@code MatrixMap.mtrRot}, about the
     * Z, Y and Z axes, by angles whose bits equal C's (-LONPOLE, the pole latitude less pi/2 and pi
     * plus the pole longitude; for TAN {@code wcsNatPole} takes the pole as the fiducial point
     * without trigonometry), none with a cosine of one, so neither side takes {@code mtrRot}'s
     * shortcut. {@code Math.sin} and {@code Math.cos} are within 1 ULP of the exact value, as is
     * C's libm, and their results are at most 1 in magnitude, so each differs from C's by at most
     * 2u.
     *
     * <ul>
     *   <li>The elements of each rotation matrix, about a unit coordinate axis, are 0, a sine or a
     *       cosine (each at most 2u from C's), and the axis element {@code (1 - cos) + cos}: the
     *       difference is at most 2u, plus u/2 for each of the two roundings on each side (results
     *       below 2), so 2u + u for {@code 1 - cos}, then 3u + 2u + u = 6u. So each rotation
     *       element is within e_R = 6u.
     *   <li>The first rotation multiplies the unit matrix, exactly, so its elements are within
     *       e_1 = 6u.
     *   <li>Each later rotation makes each element a 3-term dot product of a row of the rotation
     *       and a column of the matrix so far; both are rows or columns of near-orthogonal
     *       matrices, so their 1-norms are at most sqrt(3), and the difference of the exact dot
     *       products is at most sqrt(3) (e_R + e_M). Each side rounds 3 products and 2 additions,
     *       all of magnitude below 2, each by at most u/2, adding 5u for the two sides.
     *   <li>So e_2 = sqrt(3) (6 + 6) u + 5u = 25.8u and e_3 = sqrt(3) (6 + 25.8) u + 5u = 60.1u.
     * </ul>
     *
     * <p>The inverse matrix is made by the same rotations applied the other way round, with the
     * same bound.
     */
    private static final int ROTATION_ULPS = 61;

    /** The key of a matrix element line of a MatrixMap dump, {@code M<n>} or {@code IM<n>}. */
    private static final Pattern MATRIX_LINE = Pattern.compile("^\\|\\s*(I?M\\d+) = (\\S+) \\t# (.*)$");

    /**
     * Whether {@code got} matches {@code want} line for line, the lines being equal, or both
     * matrix element lines for the same element with the same comment whose values differ by at
     * most {@code ulps} times {@code ulp(1.0)}.
     */
    private static boolean matricesWithin(String got, String want, int ulps) {
        String[] g = got.split("\n", -1);
        String[] w = want.split("\n", -1);
        if (g.length != w.length) {
            return false;
        }
        for (int i = 0; i < g.length; i++) {
            if (g[i].equals(w[i])) {
                continue;
            }
            Matcher gm = MATRIX_LINE.matcher(g[i]);
            Matcher wm = MATRIX_LINE.matcher(w[i]);
            if (!gm.matches()
                    || !wm.matches()
                    || !gm.group(1).equals(wm.group(1))
                    || !gm.group(3).equals(wm.group(3))
                    || g[i].indexOf('=') != w[i].indexOf('=')) {
                return false;
            }
            double a = Double.parseDouble(gm.group(2));
            double b = Double.parseDouble(wm.group(2));
            if (Math.abs(a - b) > ulps * Math.ulp(1.0)) {
                return false;
            }
        }
        return true;
    }

    /** The FitsChan the script works on. */
    private FitsChan fc;

    /** The tables the script has built, by extension name, in the order they were made. */
    private Map<String, FitsTable> held;

    /** The lines the table source has logged since the last read. */
    private List<String> log;

    /** The values in a comma-separated list, none for an empty string. */
    private static String[] list(String s) {
        List<String> out = new ArrayList<>();
        for (String v : s.split(",", -1)) {
            if (!v.isEmpty()) {
                out.add(v);
            }
        }
        return out.toArray(new String[0]);
    }

    /** The text of one operation, with any error added as the probe records it. */
    private String run(String op) {
        String[] f = op.split("\\|", 6);
        switch (f[0]) {
            case "C":
                fc.putFits(f[1], false);
                return "=\n";
            case "S":
                fc.set(f[1]);
                return "=\n";
            case "TC": {
                FitsTable table = held.computeIfAbsent(f[1], k -> new FitsTable());
                String[] dimText = list(f[3]);
                int[] dims = new int[dimText.length];
                for (int i = 0; i < dims.length; i++) {
                    dims[i] = Integer.parseInt(dimText[i]);
                }
                table.addColumn(f[2], KeyMap.AST__DOUBLETYPE, dims, " ");
                String[] valText = list(f[4]);
                double[] vals = new double[valText.length];
                for (int i = 0; i < vals.length; i++) {
                    vals[i] = Double.parseDouble(valText[i]);
                }
                String key = f[2] + "(1)";
                if (vals.length == 1 && dims.length == 0) {
                    table.mapPut0D(key, vals[0], null);
                } else if (vals.length > 0) {
                    table.mapPut1D(key, vals, null);
                }
                return "=\n";
            }
            case "PT":
                for (Map.Entry<String, FitsTable> e : held.entrySet()) {
                    fc.putTable(e.getValue(), e.getKey());
                }
                return "=\n";
            case "SRC": {
                Map<String, FitsTable> tables = new LinkedHashMap<>(held);
                fc.setTableSource((extname, extver, extlevel) -> {
                    log.add("~ source " + extname + " " + extver + " " + extlevel + "\n");
                    return tables.get(extname);
                });
                return "=\n";
            }
            case "R": {
                fc.setCard(1);
                AstObject obj;
                StringBuilder text = new StringBuilder();
                try {
                    obj = fc.read();
                } catch (AstException e) {
                    obj = null;
                    text.append("! ").append(e.getStatus()).append('\n');
                }
                String called = String.join("", log);
                log.clear();
                if (text.length() > 0) {
                    return called + "= null\n" + text;
                }
                text.append(called);
                if (obj == null) {
                    return text + "= null\n";
                }
                text.append("= ")
                        .append(obj instanceof FrameSet ? "FrameSet" : "another class")
                        .append('\n');
                for (String line : ChannelText.dump(obj).split("\n", -1)) {
                    if (!line.isEmpty()) {
                        text.append('|').append(line).append('\n');
                    }
                }
                return text.toString();
            }
            case "GT": {
                KeyMap km = fc.getTables();
                if (km == null) {
                    return "= null\n";
                }
                StringBuilder s = new StringBuilder("= ").append(km.mapSize());
                for (int i = 0; i < km.mapSize(); i++) {
                    s.append(' ').append(km.mapKey(i));
                }
                return s.append('\n').toString();
            }
            case "CARDS": {
                fc.setCard(1);
                StringBuilder s = new StringBuilder("=\n");
                String card;
                while ((card = fc.findFits("%f", true)) != null) {
                    s.append('|').append(card).append('\n');
                }
                return s.toString();
            }
            default:
                throw new IllegalArgumentException("operation " + op + " is not handled");
        }
    }

    /** The port's transcript of the operations {@code ops}. */
    private String transcript(JsonNode ops) {
        fc = new FitsChan();
        held = new LinkedHashMap<>();
        log = new ArrayList<>();
        StringBuilder out = new StringBuilder();
        for (JsonNode o : ops) {
            String op = o.asText();
            out.append("> ").append(op).append('\n').append(run(op));
        }
        return out.toString();
    }

    @Test
    void fitschanTabReadsMatchC() {
        List<String> failed = new ArrayList<>();
        int ncase = 0;
        for (JsonNode c : ProbeData.load("fitschan_tab_read").get("CASES")) {
            String name = c.get(0).asText();
            if (EXCLUDED.containsKey(name)) {
                continue;
            }
            ncase++;
            String out = transcript(c.get(1));
            String want = c.get(2).asText();
            boolean matches =
                    RUNTIME_MATH.containsKey(name) ? matricesWithin(out, want, ROTATION_ULPS) : out.equals(want);
            if (!matches) {
                failed.add(name + ":\n--- Java\n" + out + "--- C\n" + want);
            }
        }
        assertTrue(ncase > 0, "the oracle has cases");
        assertTrue(failed.isEmpty(), failed.size() + " cases differ:\n" + String.join("\n", failed));
    }

    @Test
    void excludedCasesStillDiffer() {
        for (Map.Entry<String, String> e : EXCLUDED.entrySet()) {
            JsonNode found = null;
            for (JsonNode c : ProbeData.load("fitschan_tab_read").get("CASES")) {
                if (c.get(0).asText().equals(e.getKey())) {
                    found = c;
                }
            }
            assertNotNull(found, e.getKey() + ": an excluded case is in the corpus");
            assertNotEquals(
                    found.get(2).asText(),
                    transcript(found.get(1)),
                    e.getKey() + " now matches C (" + e.getValue() + "); remove its exclusion");
        }
    }
}
