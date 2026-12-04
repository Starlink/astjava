package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * A CmpFrame used as a Mapping, compared with the C library: a translation of Rust {@code
 * tests/test_cmpframe_mapping.rs}, whose cases come from the Rust repository's {@code
 * tools/oracle_fixtures/cmpframe_mapping_probe.c}, converted to {@code oracle/cmpframe_mapping.json}.
 *
 * <p>Each case is a FrameSet whose current Frame is a CmpFrame holding a Region. The Mapping from
 * its base Frame to its current Frame then holds the CmpFrame, which transforms as the parallel
 * combination of its components: a Region masks positions outside it, a FrameSet applies its own
 * Mapping, and any other Frame passes them through. The tests compare the Mapping's dump, its
 * transformation, its simplification, its splits and its removal of Regions, and the CmpFrame's
 * own transformation and rate, with what the C library gives for the same FrameSet.
 *
 * <p>Divergence from the Rust: a split picking one axis of a CmpFrame gives a plain Frame, which C
 * returns as the Mapping; this library's Frame is a Mapping, as C's is, so those splits are
 * compared with C's dumps too, where Rust writes a UnitMap ({@code SPLIT_DUMP_EXCLUDED}). Rust's
 * {@code a_cmpframe_in_a_mapping_slot_round_trips} is {@code FrameInMapSlotTest}'s.
 */
class CmpFrameMappingOracleTest {

    private static final JsonNode CONSTS = ProbeData.load("cmpframe_mapping");

    private static List<JsonNode> cases() {
        List<JsonNode> out = new ArrayList<>();
        for (JsonNode c : CONSTS.get("CASES")) {
            out.add(c);
        }
        return out;
    }

    private static JsonNode caseNamed(String name) {
        for (JsonNode c : CONSTS.get("CASES")) {
            if (name.equals(c.get("name").asText())) {
                return c;
            }
        }
        throw new IllegalArgumentException("no case " + name);
    }

    /** The case's FrameSet: the one C dumped, with the case's Domain change made through it when the case records one. */
    private static FrameSet frameset(JsonNode c) {
        FrameSet fs = (FrameSet) ChannelText.read(c.get("frameset").asText());
        if (!c.get("frameset_after").asText().isEmpty()) {
            fs.setDomain("CHANGED");
        }
        return fs;
    }

    private static Mapping baseToCurrent(JsonNode c) {
        return frameset(c).getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
    }

    /** The CmpFrame of the case's FrameSet: the first Frame that is one. */
    private static CmpFrame caseCmpFrame(JsonNode c) {
        FrameSet fs = frameset(c);
        for (int i = 1; i <= fs.getNframe(); i++) {
            Frame f = fs.getFrame(i);
            if (f instanceof CmpFrame) {
                return (CmpFrame) f;
            }
        }
        throw new IllegalStateException(c.get("name").asText() + ": the FrameSet holds no CmpFrame");
    }

    private static double[][] rows(JsonNode array) {
        double[][] out = new double[array.size()][];
        for (int i = 0; i < array.size(); i++) {
            JsonNode r = array.get(i);
            out[i] = new double[r.size()];
            for (int j = 0; j < r.size(); j++) {
                out[i][j] = ProbeData.toDouble(r.get(j));
            }
        }
        return out;
    }

    /** The points as {@code [ncoord][npoint]}, from one row per point. */
    private static double[][] columns(double[][] points) {
        int ncoord = points.length == 0 ? 0 : points[0].length;
        double[][] out = new double[ncoord][points.length];
        for (int i = 0; i < points.length; i++) {
            for (int j = 0; j < ncoord; j++) {
                out[j][i] = points[i][j];
            }
        }
        return out;
    }

    /** Whether two values have the same bits, so that bad values compare too. */
    private static boolean sameBits(double[] a, double[] b) {
        if (a.length != b.length) {
            return false;
        }
        for (int i = 0; i < a.length; i++) {
            if (Double.doubleToRawLongBits(a[i]) != Double.doubleToRawLongBits(b[i])) {
                return false;
            }
        }
        return true;
    }

    /** {@code map}'s transformation of the points, one row per point, compared with C's rows. */
    private static void addTransformFailures(
            List<String> failures, String what, Mapping map, double[][] points, boolean forward, double[][] want) {
        int nin = forward ? map.getNin() : map.getNout();
        int nout = forward ? map.getNout() : map.getNin();
        double[][] out = map.tranP(points.length, nin, columns(points), forward, nout);
        for (int i = 0; i < want.length; i++) {
            double[] got = new double[nout];
            for (int j = 0; j < nout; j++) {
                got[j] = out[j][i];
            }
            if (!sameBits(got, want[i])) {
                failures.add(what + (forward ? " forward" : " inverse") + " point " + i + ": " + Arrays.toString(got)
                        + ", C gives " + Arrays.toString(want[i]));
            }
        }
    }

    @Test
    void frameSetMappingMatchesTheCLibrary() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : cases()) {
            String got = ChannelText.dump(baseToCurrent(c));
            if (!got.equals(c.get("mapping").asText())) {
                failures.add(c.get("name").asText() + ":\n" + got + "\nC gives:\n"
                        + c.get("mapping").asText());
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    @Test
    void cmpFrameTransformsAsTheCLibrary() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : cases()) {
            Mapping map = baseToCurrent(c);
            String name = c.get("name").asText();
            assertEquals(c.get("naxes").asInt(), map.getNin(), name);
            assertEquals(c.get("naxes").asInt(), map.getNout(), name);
            double[][] points = rows(c.get("points"));
            addTransformFailures(failures, name, map, points, true, rows(c.get("forward")));
            addTransformFailures(failures, name, map, points, false, rows(c.get("inverse")));
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    /**
     * The CmpFrame itself, not the FrameSet's Mapping holding it, takes the case's points forward
     * and inverse as C's does: a FrameSet component applies its own Mapping, a Region masks and a
     * plain Frame passes through.
     */
    @Test
    void cmpFrameItselfTransformsAsTheCLibrary() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : cases()) {
            CmpFrame cf = caseCmpFrame(c);
            double[][] points = rows(c.get("points"));
            String name = c.get("name").asText();
            addTransformFailures(failures, name, cf, points, true, rows(c.get("direct_forward")));
            addTransformFailures(failures, name, cf, points, false, rows(c.get("direct_inverse")));
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    /** The CmpFrame's rate of each output with each input, at the case's first point it keeps, is C's, bit for bit. */
    @Test
    void rateMatchesTheCLibrary() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : cases()) {
            CmpFrame cf = caseCmpFrame(c);
            double[] at = rows(c.get("points"))[c.get("rate_at").asInt()];
            double[][] rate = rows(c.get("rate"));
            for (int ax1 = 0; ax1 < rate.length; ax1++) {
                for (int ax2 = 0; ax2 < rate[ax1].length; ax2++) {
                    double got = cf.rate(at, ax1 + 1, ax2 + 1);
                    if (Double.doubleToRawLongBits(got) != Double.doubleToRawLongBits(rate[ax1][ax2])) {
                        failures.add(c.get("name").asText() + " rate(" + (ax1 + 1) + ", " + (ax2 + 1) + "): " + got
                                + ", C gives " + rate[ax1][ax2]);
                    }
                }
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    @Test
    void simplifiedMappingMatchesTheCLibrary() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : cases()) {
            String got = ChannelText.dump(baseToCurrent(c).simplify());
            if (!got.equals(c.get("simplified").asText())) {
                failures.add(c.get("name").asText() + ":\n" + got + "\nC gives:\n"
                        + c.get("simplified").asText());
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    @Test
    void mapSplitMatchesTheCLibrary() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : cases()) {
            String name = c.get("name").asText();
            Mapping map = baseToCurrent(c);
            double[][] points = rows(c.get("points"));
            for (JsonNode want : c.get("splits")) {
                int[] in = new int[want.get("in_axes").size()];
                for (int i = 0; i < in.length; i++) {
                    in[i] = want.get("in_axes").get(i).asInt() + 1;
                }
                int[] out = new int[map.getNout()];
                Mapping sub = map.mapSplit(in, out);
                String what = name + " split " + want.get("in_axes");
                JsonNode wantOuts = want.get("out_axes");
                if (wantOuts.isNull()) {
                    if (sub != null) {
                        failures.add(what + ": a split, C gives none");
                    }
                    continue;
                }
                if (sub == null) {
                    failures.add(what + ": no split, C gives " + wantOuts);
                    continue;
                }
                int[] outs = new int[sub.getNout()];
                List<Integer> gotOuts = new ArrayList<>();
                for (int i = 0; i < outs.length; i++) {
                    outs[i] = out[i] - 1;
                    gotOuts.add(outs[i]);
                }
                if (!gotOuts.toString().replace(" ", "").equals(wantOuts.toString())) {
                    failures.add(what + ": outputs " + gotOuts + ", C gives " + wantOuts);
                    continue;
                }
                double[][] fwdIn = new double[points.length][in.length];
                double[][] invIn = new double[points.length][outs.length];
                for (int p = 0; p < points.length; p++) {
                    for (int i = 0; i < in.length; i++) {
                        fwdIn[p][i] = points[p][in[i] - 1];
                    }
                    for (int i = 0; i < outs.length; i++) {
                        invIn[p][i] = points[p][outs[i]];
                    }
                }
                addTransformFailures(failures, what, sub, fwdIn, true, rows(want.get("forward")));
                addTransformFailures(failures, what, sub, invIn, false, rows(want.get("inverse")));
                String gotDump = ChannelText.dump(sub);
                if (!gotDump.equals(want.get("mapping").asText())) {
                    failures.add(what + ":\n" + gotDump + "\nC gives:\n"
                            + want.get("mapping").asText());
                }
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    @Test
    void removeRegionsMatchesTheCLibrary() {
        List<String> failures = new ArrayList<>();
        for (JsonNode c : cases()) {
            String got = ChannelText.dump(baseToCurrent(c).removeRegions());
            if (!got.equals(c.get("without_regions").asText())) {
                failures.add(c.get("name").asText() + ":\n" + got + "\nC gives:\n"
                        + c.get("without_regions").asText());
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    /** A parallel CmpMap built from a FrameSet holds the FrameSet's Mapping, as C's does, so removing its Regions keeps the ZoomMap. */
    @Test
    void aCmpMapOfAFrameSetHoldsItsMapping() {
        String text = CONSTS.get("FRAMESET_IN_CMPMAP").asText();
        Mapping map = (Mapping) ChannelText.read(text);
        assertEquals(text, ChannelText.dump(map));
        assertEquals(CONSTS.get("FRAMESET_IN_CMPMAP_WITHOUT_REGIONS").asText(), ChannelText.dump(map.removeRegions()));
    }

    /**
     * Removing the Regions from a TranMap replaces a FrameSet component by a UnitMap, discarding
     * its Mapping, as C does: a FrameSet is a Frame to C's test for a Region that came back as its
     * Frame.
     */
    @Test
    void removingRegionsReplacesAFrameSetComponentAsTheCLibraryDoes() {
        String text = CONSTS.get("FRAMESET_IN_TRANMAP").asText();
        Mapping map = (Mapping) ChannelText.read(text);
        assertEquals(text, ChannelText.dump(map));
        assertEquals(CONSTS.get("FRAMESET_IN_TRANMAP_WITHOUT_REGIONS").asText(), ChannelText.dump(map.removeRegions()));
    }

    /** A Report set on a CmpFrame is written in the Mapping part of its description, reads back, and is written again, as C does. */
    @Test
    void aReportSetOnACmpFrameIsWrittenAsTheCLibraryDoes() {
        String text = CONSTS.get("REPORT_SET").asText();
        FrameSet read = (FrameSet) ChannelText.read(text);
        assertEquals(text, ChannelText.dump(read));
        assertTrue(read.getFrame(FrameSet.AST__CURRENT).getReport());

        FrameSet fs = frameset(caseNamed("frame_box"));
        fs.getFrame(FrameSet.AST__CURRENT).setReport(true);
        assertEquals(text, ChannelText.dump(fs));
    }

    /**
     * C's dump of a FrameSet with a plain Frame in a Mapping slot, which Rust {@code
     * test_frame_in_map_slot.rs} refuses ({@code FRAME_IN_MAP_SLOT_DECLINED}): this library's Frame
     * is a Mapping, as C's is, so the dump reads and is written back as C wrote it.
     */
    @Test
    void aPlainFrameInAMappingSlotReadsAsInC() {
        String text = CONSTS.get("PLAIN_FRAME_IN_MAP_SLOT").asText();
        assertEquals(text, ChannelText.dump(ChannelText.read(text)));
    }

    @Test
    void aFrameAttributeSetThroughTheFrameSetRestoresIntegrity() {
        JsonNode c = caseNamed("set_attribute");
        assertFalse(c.get("frameset_after").asText().isEmpty());
        assertEquals(c.get("frameset_after").asText(), ChannelText.dump(frameset(c)));
    }

    @Test
    void aCmpFrameIsEqualToItselfAsAMapping() {
        CmpFrame other = caseCmpFrame(caseNamed("box_box"));
        for (JsonNode c : cases()) {
            CmpFrame cf = caseCmpFrame(c);
            AstObject copy = cf.copy();
            assertTrue(cf.astEqual(copy), c.get("name").asText());
            if (!"box_box".equals(c.get("name").asText())) {
                assertFalse(cf.astEqual(other), c.get("name").asText());
            }
        }
    }
}
