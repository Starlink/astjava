package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Translation of Rust {@code tests/test_fitschan_tab_write_oracle.rs}: writing FrameSets whose axes
 * need the {@code -TAB} algorithm of FITS-WCS paper III, against C ({@code fitschan.c} {@code
 * IsMapTab1D}, {@code IsMapTab2D}, {@code AdaptLut}): the header cards, the look-up tables left in
 * the FitsChan, and the FrameSet read back from the header and tables.
 *
 * <p>Each case of {@code oracle/fitschan_tab_write.json} (from {@code
 * tools/oracle_fixtures/fitschan_tab_write_probe.c}) is a FrameSet whose native dump the probe
 * recorded, with the FitsChan's attributes and cards, and what C writes and reads back; the FrameSet
 * is read from its dump here, written, and the two transcripts compared exactly.
 */
class FitsChanTabWriteOracleTest {

    /**
     * Cases that differ from C, each with the reason. {@link #excludedCasesStillDiffer} fails when
     * one starts to match. Empty, as in the Rust test.
     */
    private static final Map<String, String> EXCLUDED = Collections.emptyMap();

    /**
     * Cases whose transcript holds an observer position, whose numbers hang on the last bits of
     * {@code Math.sin}, {@code Math.cos}, {@code Math.atan} and {@code Math.atan2}, which are not
     * C's libm and differ between platforms, with the reason. In such a case only the {@code
     * OBSGEO-X}, {@code OBSGEO-Y} and {@code OBSGEO-Z} cards and the {@code ObsLat}, {@code ObsLon}
     * and {@code ObsAlt} lines of a dump may differ from C's, each value by at most {@link
     * #OBSGEO_ULPS} units in its last place, {@link #OBSLAT_TOL} radians, {@link #OBSLON_TOL}
     * radians and {@link #OBSALT_TOL} metres respectively; every other line is compared exactly,
     * and a case is not reported when it matches C, since on another runtime it may not.
     */
    private static final Map<String, String> RUNTIME_MATH = Collections.singletonMap(
            "sparse",
            "OBSGEO-Z, from the DSBSpecFrame's ObsLat by eraGd2gc (FitsSpectralAxes): Math.sin(0.34602606900014399)"
                    + " is 0x1.5b4d4fbd41bc9p-2 on AArch64 and in macOS's libm, and 0x1.5b4d4fbd41bcap-2 in the libm"
                    + " of the C oracle (and in StrictMath.sin), 1 ULP apart; the observer position read back from"
                    + " the cards differs in its last bits in turn");

    /**
     * The bound, in units in the last place of the value, on the difference between an {@code
     * OBSGEO} value and C's, derived from {@code eraGd2gce}, which is C's operation for operation
     * and differs only in the sines and cosines. With {@code e = 2^-52}, each sine and cosine is
     * within 1 ULP of the exact value, as is C's, so each differs from C's by at most 2e
     * relatively, and each rounding adds at most e/2 relatively on each side, e in all:
     *
     * <ul>
     *   <li>{@code d = cp*cp + w*sp*sp}, a sum of positive terms: 4e from the squares, 4e from the
     *       four roundings, 8e;
     *   <li>{@code sqrt(d)} 4e + e, {@code ac = a/sqrt(d)} 6e, {@code as = w*ac} 7e, plus the
     *       height 8e, so {@code Z = (as + h)*sp} is within 8e + 2e + e = 11e;
     *   <li>{@code r = (ac + h)*cp} is within 6e + e + 2e + e = 10e, so {@code X = r*cos(lon)} and
     *       {@code Y = r*sin(lon)} are within 10e + 2e + e = 13e.
     * </ul>
     *
     * <p>Since a value is at most 2^53 units in its last place, 13e of it is at most 26 units.
     */
    private static final int OBSGEO_ULPS = 26;

    /**
     * The bound, in radians, on the difference between the {@code ObsLat} read back from the cards
     * and C's, the sum of three parts.
     *
     * <ul>
     *   <li>The position: the OBSGEO values differ by at most {@link #OBSGEO_ULPS} units in their
     *       last place, at most 26 (9.31e-10 + 4.66e-10 + 4.66e-10) = 4.84e-8 m in all for the
     *       position of this case (|X| below 2^23 m, |Y| and |Z| below 2^22 m); a change of
     *       position moves the geodetic latitude by at most the change over the smallest radius of
     *       curvature of the WGS84 ellipsoid, b^2 / a = 6335439 m, so by 7.64e-15.
     *   <li>The roundings of {@code eraGc2gde}, counted in u = e/2, the relative error of one
     *       rounding on one side, to first order, through the code in order: {@code p2} 2u, {@code
     *       p} 2u, {@code s0} 1u, {@code pn} 3u, {@code zc} 2u, {@code c0} 4u, {@code c02} 9u,
     *       {@code c03} 14u, {@code s02} 3u, {@code s03} 5u, {@code a02} 10u, {@code a0} 6u, {@code
     *       a03} 17u, {@code d0} 21u (a sum of positive terms of 20u and 6u), {@code f0} 23u (a
     *       difference of terms of 21u and 15u, the second below 0.0067 of the first, so 21.25u
     *       and a rounding). {@code b0} carries the cancellation of {@code a0 - ec}, an absolute
     *       error of at most 7u, but is scaled by {@code e4t*s02*c02*pn}, below 7e-5, so it changes
     *       {@code s1} and {@code cc} by below 1e-4 u relatively; allowing 1u for it, {@code s1 =
     *       d0*f0 - b0*s0} is within 47u and {@code cc = ec*(f0*f0 - b0*c0)} within 50u, and their
     *       ratio, the tangent of the latitude, within 98u. Taken on both sides, 98e, which moves
     *       the latitude by at most 98e sin(lat) cos(lat), with sin(lat) cos(lat) = 0.319 for the
     *       latitude 0.346 of this case: 6.94e-15.
     *   <li>The arctangent: 1 ULP on each side, Java's {@code Math.atan} and C's, 1.1e-16.
     * </ul>
     *
     * <p>In all 1.47e-14, rounded up to 1.5e-14.
     */
    private static final double OBSLAT_TOL = 1.5e-14;

    /**
     * The bound, in radians, on the difference between the {@code ObsLon} read back from the cards
     * and C's. {@code eraGc2gde} gives it as {@code atan2(Y, X)} of the OBSGEO values, each within
     * 13e of C's relatively (see {@link #OBSGEO_ULPS}); relative changes {@code dx} of X and
     * {@code dy} of Y move it by {@code (dy - dx) XY / (X^2 + Y^2)}, at most 26e / 2 = 13e =
     * 2.89e-15. {@code Math.atan2} is within 2 ULP of the exact value and C's within 1, 3 ULP of the
     * longitude -2.71 in all, 1.33e-15: 4.22e-15, rounded up to 4.5e-15.
     */
    private static final double OBSLON_TOL = 4.5e-15;

    /**
     * The bound, in metres, on the difference between the {@code ObsAlt} read back from the cards
     * and C's, the sum of the 4.84e-8 m by which the position may differ (see {@link
     * #OBSLAT_TOL}), which changes the height by no more, and the roundings of {@code eraGc2gde}'s
     * height, {@code (p*cc + absz*s1 - a*sqrt(ec2*s12 + cc2)) / sqrt(s12 + cc2)}. With the counts
     * of {@link #OBSLAT_TOL}, its three terms are within 53u ({@code p*cc}), 48u ({@code absz*s1})
     * and 53u ({@code a*sqrt(...)}, from {@code s12} 95u, {@code cc2} 101u, their sum 102u and its
     * root 52u), and each, divided by the denominator, is p cos(lat), |z| sin(lat) or a sqrt(ec2
     * sin(lat)^2 + cos(lat)^2), none above a = 6378137 m; with 2u for the addition and the
     * subtraction, of partial sums below 2a, the numerator over the denominator is within 158u a,
     * and the error of the denominator, 52u, multiplies the height, here 2e-9 m, so adds nothing
     * to speak of. Taken on both sides, 158e a = 2.24e-7 m: 2.72e-7 m in all, rounded up to 3e-7.
     */
    private static final double OBSALT_TOL = 3e-7;

    /** An {@code OBSGEO} card: the keyword, the value and the comment. */
    private static final Pattern OBSGEO_CARD = Pattern.compile("^\\|(OBSGEO-[XYZ])=\\s*(\\S+) / (.*)$");

    /** An {@code ObsLat}, {@code ObsLon} or {@code ObsAlt} line of a dump: the name, the value and the comment. */
    private static final Pattern OBSERVER_LINE =
            Pattern.compile("^(\\|\\s*)(ObsLat|ObsLon|ObsAlt) = (\\S+) \\t# (.*)$");

    /** The bound on the difference of the dump line of the observer position {@code name}. */
    private static double observerTolerance(String name) {
        switch (name) {
            case "ObsLat":
                return OBSLAT_TOL;
            case "ObsLon":
                return OBSLON_TOL;
            case "ObsAlt":
                return OBSALT_TOL;
            default:
                throw new AstException("no bound for the observer line " + name, AstException.AST__INTER);
        }
    }

    /**
     * Whether {@code got} matches {@code want} line for line, the lines being equal, or both the
     * same {@code OBSGEO} card or the same {@code ObsLat}, {@code ObsLon} or {@code ObsAlt} line
     * of a dump, with the same comment, whose values differ by no more than the bound for them.
     */
    private static boolean observerWithin(String got, String want) {
        String[] g = got.split("\n", -1);
        String[] w = want.split("\n", -1);
        if (g.length != w.length) {
            return false;
        }
        for (int i = 0; i < g.length; i++) {
            if (g[i].equals(w[i])) {
                continue;
            }
            Matcher gc = OBSGEO_CARD.matcher(g[i]);
            Matcher wc = OBSGEO_CARD.matcher(w[i]);
            Matcher gl = OBSERVER_LINE.matcher(g[i]);
            Matcher wl = OBSERVER_LINE.matcher(w[i]);
            if (gc.matches() && wc.matches()) {
                double a = Double.parseDouble(gc.group(2));
                double b = Double.parseDouble(wc.group(2));
                if (!gc.group(1).equals(wc.group(1))
                        || !gc.group(3).equals(wc.group(3))
                        || Math.abs(a - b) > OBSGEO_ULPS * Math.ulp(b)) {
                    return false;
                }
            } else if (gl.matches() && wl.matches()) {
                double a = Double.parseDouble(gl.group(3));
                double b = Double.parseDouble(wl.group(3));
                double tol = observerTolerance(gl.group(2));
                if (!gl.group(1).equals(wl.group(1))
                        || !gl.group(2).equals(wl.group(2))
                        || !gl.group(4).equals(wl.group(4))
                        || Math.abs(a - b) > tol) {
                    return false;
                }
            } else {
                return false;
            }
        }
        return true;
    }

    /** Each card of {@code fc} from the first, prefixed by "|". */
    private static String cards(FitsChan fc) {
        fc.setCard(1);
        StringBuilder s = new StringBuilder();
        String card;
        while ((card = fc.findFits("%f", true)) != null) {
            s.append('|').append(card).append('\n');
        }
        return s.toString();
    }

    /** The native dump of {@code obj}, each line prefixed by "|". */
    private static String dump(AstObject obj) {
        String text = ChannelText.dump(obj);
        if (text.endsWith("\n")) {
            text = text.substring(0, text.length() - 1);
        }
        StringBuilder s = new StringBuilder();
        for (String line : text.split("\n", -1)) {
            s.append('|').append(line).append('\n');
        }
        return s.toString();
    }

    /** The FitsChan the probe writes to: its attributes, then its cards. */
    private static FitsChan fitschan(String attrs, String hdr) {
        FitsChan fc = new FitsChan();
        for (String setting : attrs.split(",", -1)) {
            String name = setting.substring(0, setting.indexOf('='));
            switch (name) {
                case "Encoding":
                case "CDMatrix":
                case "TabOK":
                case "ForceTab":
                    fc.set(setting);
                    break;
                default:
                    throw new IllegalArgumentException("attribute " + name + " is not handled");
            }
        }
        for (String card : hdr.split(";", -1)) {
            if (!card.isEmpty()) {
                fc.putFits(card, false);
            }
        }
        return fc;
    }

    /** The transcript of writing the FrameSet dumped as {@code fsdump}. */
    private static String transcript(String attrs, String hdr, String fsdump) {
        AstObject fs = ChannelText.read(fsdump);
        FitsChan fc = fitschan(attrs, hdr);
        StringBuilder out = new StringBuilder();
        try {
            out.append("= written ").append(fc.write(fs)).append('\n');
        } catch (AstException e) {
            out.append("! ").append(e.getStatus()).append('\n');
        }
        out.append(cards(fc));

        KeyMap km = fc.getTables();
        if (km == null) {
            out.append("= tables null\n");
        } else {
            out.append("= tables");
            for (int i = 0; i < km.mapSize(); i++) {
                out.append(' ').append(km.mapKey(i));
            }
            out.append('\n');
            for (int i = 0; i < km.mapSize(); i++) {
                AstObject obj = km.mapGet0A(km.mapKey(i));
                if (obj != null) {
                    out.append(dump(obj)).append("~\n");
                    if (obj instanceof FitsTable) {
                        out.append(cards(((FitsTable) obj).getTableHeader()));
                    }
                }
            }
        }

        fc.set("TabOK=1");
        fc.setCard(1);
        try {
            AstObject obj = fc.read();
            if (obj == null) {
                out.append("= read null\n");
            } else {
                out.append("= read ")
                        .append(obj instanceof FrameSet ? "FrameSet" : "another class")
                        .append('\n')
                        .append(dump(obj));
            }
        } catch (AstException e) {
            out.append("! ").append(e.getStatus()).append('\n');
        }
        return out.toString();
    }

    private static String transcript(JsonNode c) {
        return transcript(c.get(1).asText(), c.get(2).asText(), c.get(3).asText());
    }

    @Test
    void fitschanTabWritesMatchC() {
        List<String> failed = new ArrayList<>();
        int ncase = 0;
        for (JsonNode c : ProbeData.load("fitschan_tab_write").get("CASES")) {
            String name = c.get(0).asText();
            if (EXCLUDED.containsKey(name)) {
                continue;
            }
            ncase++;
            String out = transcript(c);
            String want = c.get(4).asText();
            boolean matches = RUNTIME_MATH.containsKey(name) ? observerWithin(out, want) : out.equals(want);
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
            for (JsonNode c : ProbeData.load("fitschan_tab_write").get("CASES")) {
                if (c.get(0).asText().equals(e.getKey())) {
                    found = c;
                }
            }
            assertNotNull(found, e.getKey() + ": an excluded case is in the corpus");
            assertNotEquals(
                    found.get(4).asText(),
                    transcript(found),
                    e.getKey() + " now matches C (" + e.getValue() + "); remove its exclusion");
        }
    }
}
