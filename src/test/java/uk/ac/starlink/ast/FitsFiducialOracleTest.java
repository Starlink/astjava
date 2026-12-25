package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Headers whose fiducial point is not the reference point of the projection, compared with C: a
 * translation of Rust {@code tests/test_fitschan_fiducial_oracle.rs}.
 *
 * <p>A non-zero PVi_0 on the longitude axis says that PVi_1 and PVi_2 are the native longitude and
 * latitude of the point that has the CRVAL values (FITS-WCS paper II, section 2.5), so a read shifts
 * intermediate world coordinates by the projection plane coordinates of that point, and a write makes the
 * matching shift.
 *
 * <p>The cases are those of {@code oracle/fitschan_fiducial.json}, made by {@code
 * tools/oracle_fixtures/fitschan_fiducial_probe.c}. Each header gives positions mapped from pixels to the
 * world and back, the native dump of the FrameSet for most of the headers that vary one thing, and the
 * cards of the FrameSet written as FITS-WCS.
 */
class FitsFiducialOracleTest {

    /** The pixels mapped, the reference pixel of every header first. */
    private static final double[][] PIXELS = {{50, 40, 1}, {1, 1, 1}, {90, 25, 2}, {20, 70, 3}, {51.5, 38.25, 1.5}};

    /**
     * The tolerance on a number, which is that of the Rust test: the Mappings run through SphMap, whose
     * elementary functions are within 1 ULP of C's, and the inverse of a TPN projection is iterative.
     */
    private static final CValues.DriftTol TOL = new CValues.DriftTol(2, 3.0e-13);

    private static String numbers(double[] values) {
        StringBuilder sb = new StringBuilder();
        for (double v : values) {
            sb.append(' ').append(v == AstObject.AST__BAD ? "BAD" : String.valueOf(v));
        }
        return sb.toString();
    }

    /** The transcript this library gives for a header, with the native dump if {@code dump}. */
    private static List<String> transcript(String settings, JsonNode header, boolean dump) {
        List<String> out = new ArrayList<>();
        FitsChan fc = new FitsChan();
        if (!settings.isEmpty()) {
            fc.set(settings);
        }
        for (JsonNode card : header) {
            fc.putFits(card.asText(), false);
        }
        fc.clear("Card");
        FrameSet fs;
        try {
            fs = (FrameSet) fc.read();
        } catch (AstException e) {
            out.add("! " + e.getStatus());
            return out;
        }
        if (fs == null) {
            out.add("= none");
            return out;
        }
        int nin = fs.getNin();
        int nout = fs.getNout();
        for (double[] p : PIXELS) {
            double[] pixel = Arrays.copyOf(p, nin);
            double[] world = fs.tranN(1, nin, pixel, true, nout);
            out.add(">" + numbers(pixel) + " :" + numbers(world));
            out.add("<" + numbers(fs.tranN(1, nout, world, false, nin)));
        }
        if (dump) {
            for (String line : CValues.lines(ChannelText.dump(fs))) {
                out.add("| " + line);
            }
        }
        FitsChan written = new FitsChan();
        written.setEncoding("FITS-WCS");
        if (written.write(fs) == 0) {
            out.add("# not written");
        }
        for (String card : FitsHeaders.foundCards(written)) {
            out.add("# " + card);
        }
        return out;
    }

    /**
     * The header and line, from 1, at which this library gives a position and C none. The line is the
     * reference pixel of a TPN projection with a constant term, where whether C's iteration converges
     * depends on the last bit of the position ({@code docs/c-library-bugs.md}, "The inverse of a TPN
     * projection can fail at the reference pixel"), and the {@code atan2} of {@code java.lang.Math} gives
     * another last bit than C's.
     */
    private static final String ROUNDING_DECIDES = "TPN_at_20_35 line 2";

    /**
     * The headers whose projection has the same poles as the sky, a fiducial point at native longitude 20
     * and equal native and celestial latitudes of 50 degrees there. LONPOLE then has no effect, and its
     * value, 20 or 200, depends on the last bit of the celestial latitude, which is found by transforming
     * the fiducial point ({@code docs/rust-c-differences.md}, "The pole of a non-zenithal projection in
     * {@code SkyPole}").
     */
    private static final List<String> COINCIDENT_POLES =
            Arrays.asList("latitude_first", "cube_last", "cube_first", "cube_between");

    /** Whether two lines are a card giving LONPOLE, or its copy in projection parameter 3, as 200 and as 20. */
    private static boolean oppositePoles(String got, String want) {
        return (want.startsWith("# LONPOLE") || want.matches("# PV[123]_3 .*"))
                && got.equals(want.replace("  20.0 /", " 200.0 /"));
    }

    /** Whether two lines are the same but for numbers within {@link #TOL}. */
    private static boolean lineEq(String got, String want) {
        if (got.equals(want)) {
            return true;
        }
        String[] g = CValues.splitWhitespace(got);
        String[] w = CValues.splitWhitespace(want);
        if (g.length != w.length) {
            return false;
        }
        for (int i = 0; i < g.length; i++) {
            Double a = CValues.parseRustFloat(g[i]);
            Double b = CValues.parseRustFloat(w[i]);
            if (!g[i].equals(w[i]) && (a == null || b == null || !CValues.driftEq(a, b, TOL))) {
                return false;
            }
        }
        return true;
    }

    /** The positions and native dump of each header, or the outcome of a read that gives no FrameSet. */
    @Test
    void readsMatchC() throws IOException {
        List<String> failed = differences(false);
        assertTrue(failed.isEmpty(), failed.size() + " headers differ\n" + String.join("\n", failed));
    }

    /** The cards of each FrameSet written as FITS-WCS. */
    @Test
    void writtenCardsMatchC() throws IOException {
        List<String> failed = differences(true);
        assertTrue(failed.isEmpty(), failed.size() + " headers differ\n" + String.join("\n", failed));
    }

    /** The first line of each transcript that differs from C's, among those that are cards or those that are not. */
    private static List<String> differences(boolean cards) throws IOException {
        List<String> failed = new ArrayList<>();
        int run = 0;
        for (JsonNode c : ProbeData.load("fitschan_fiducial").get("CASES")) {
            run++;
            List<String> want = new ArrayList<>();
            boolean dump = false;
            for (JsonNode line : c.get(3)) {
                want.add(line.asText());
                dump |= line.asText().startsWith("|");
            }
            List<String> got = transcript(c.get(1).asText(), c.get(2), dump);
            got.removeIf(line -> line.startsWith("#") != cards);
            want.removeIf(line -> line.startsWith("#") != cards);
            for (int i = 0; i < Math.max(got.size(), want.size()); i++) {
                String g = i < got.size() ? got.get(i) : "none";
                String w = i < want.size() ? want.get(i) : "none";
                String where = c.get(0).asText() + " line " + (i + 1);
                if (!lineEq(g, w)
                        && !(ROUNDING_DECIDES.equals(where) && "< BAD BAD".equals(w))
                        && !(COINCIDENT_POLES.contains(c.get(0).asText()) && oppositePoles(g, w))) {
                    failed.add(where + "\n  java " + g + "\n  C    " + w);
                    break;
                }
            }
        }
        assertEquals(119, run, "headers");
        return failed;
    }
}
