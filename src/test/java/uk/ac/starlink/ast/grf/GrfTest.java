package uk.ac.starlink.ast.grf;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringWriter;
import java.io.Writer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.AstException;
import uk.ac.starlink.ast.AstObject;
import uk.ac.starlink.ast.Grf;
import uk.ac.starlink.ast.testsupport.GrfProbe;

/**
 * The logging and SVG backends checked against C's {@code grf_log.c}, a translation of the Rust
 * tests {@code test_grf.rs} that need no Rust-only API.
 *
 * <p>The C probe {@code probes/grf_log_probe.c} drives {@code grf_log.c} through a fixed sequence
 * of calls covering every function and attribute of C's graphics interface and records what each
 * returned, the call log and the SVG. Its SVG is compared from the run of the probe against a copy
 * of {@code grf_log.c} patched to PGPLOT's colours ({@code grf_log_probe_pgplot.out}); the call log
 * is the same in both runs.
 */
class GrfTest {

    private static final String BAD_MSG = "Zero length up-vector supplied.";

    private static final GrfProbe PROBE = GrfProbe.load("grf_log_probe.out");

    private static final GrfProbe PGPLOT_PROBE = GrfProbe.load("grf_log_probe_pgplot.out");

    /**
     * Calls whose result differs from C's by design, each with its reason: text that is not ASCII,
     * which C, written before Unicode, measures by bytes and the port by characters. A text extent
     * is left out of the comparison with the log line it writes, and a drawn text keeps its log
     * line and {@code <text>} line but loses the box blanked under it; {@link
     * #textWidthExclusionsStillDiffer} fails when one matches C again.
     */
    private static final int[] TEXT_WIDTH_EXCLUDED = {26, 28, 47};

    static boolean excluded(int call) {
        for (int i : TEXT_WIDTH_EXCLUDED) {
            if (i == call) {
                return true;
            }
        }
        return false;
    }

    private static int attr(Object name) {
        switch ((String) name) {
            case "Style":
                return Grf.GRF__STYLE;
            case "Width":
                return Grf.GRF__WIDTH;
            case "Size":
                return Grf.GRF__SIZE;
            case "Font":
                return Grf.GRF__FONT;
            case "Colour":
                return Grf.GRF__COLOUR;
            default:
                throw new IllegalArgumentException("unknown attribute " + name);
        }
    }

    private static int prim(Object name) {
        switch ((String) name) {
            case "Text":
                return Grf.GRF__TEXT;
            case "Line":
                return Grf.GRF__LINE;
            case "Mark":
                return Grf.GRF__MARK;
            default:
                throw new IllegalArgumentException("unknown primitive " + name);
        }
    }

    private static int cap(Object name) {
        switch ((String) name) {
            case "Escapes":
                return Grf.GRF__ESC;
            case "MJust":
                return Grf.GRF__MJUST;
            case "Scales":
                return Grf.GRF__SCALES;
            default:
                throw new IllegalArgumentException("unknown capability " + name);
        }
    }

    private static float[] floats(Object list) {
        List<?> l = (List<?>) list;
        float[] f = new float[l.size()];
        for (int i = 0; i < f.length; i++) {
            f[i] = ((Number) l.get(i)).floatValue();
        }
        return f;
    }

    private static float f(Object o) {
        return ((Number) o).floatValue();
    }

    private static void assertBits(float[] want, float[] got, String what) {
        assertEquals(want.length, got.length, what);
        for (int i = 0; i < want.length; i++) {
            assertEquals(Float.floatToIntBits(want[i]), Float.floatToIntBits(got[i]), what + " [" + i + "]");
        }
    }

    /** Replays the probe's calls through {@code grf}, checking each return. */
    static void replay(Grf grf) throws Exception {
        List<GrfProbe.Step> steps = PROBE.steps();
        for (int i = 0; i < steps.size(); i++) {
            GrfProbe.Step s = steps.get(i);
            List<?> a = s.args;
            String what = "call " + i + ": " + s.call + a;
            switch (s.call) {
                case "Scales":
                    assertBits(floats(s.value), grf.scales(), what);
                    break;
                case "Qch":
                    assertBits(floats(s.value), grf.qch(), what);
                    break;
                case "TxExt":
                    replayTxExt(grf, s, i, what);
                    break;
                case "Text":
                    grf.text(
                            (String) a.get(0),
                            f(a.get(1)),
                            f(a.get(2)),
                            (String) a.get(3),
                            f(((List<?>) a.get(4)).get(0)),
                            f(((List<?>) a.get(4)).get(1)));
                    break;
                case "Line": {
                    float[] x = floats(a.get(0));
                    grf.line(x.length, x, floats(a.get(1)));
                    break;
                }
                case "Mark": {
                    float[] x = floats(a.get(0));
                    grf.mark(x.length, x, floats(a.get(1)), ((Number) a.get(2)).intValue());
                    break;
                }
                case "Attr": {
                    double v = a.get(1) == null ? AstObject.AST__BAD : ((Number) a.get(1)).doubleValue();
                    assertEquals(((Number) s.value).doubleValue(), grf.attr(attr(a.get(0)), v, prim(a.get(2))), what);
                    break;
                }
                case "Cap":
                    assertEquals(
                            ((Boolean) s.value) ? 1 : 0, grf.cap(cap(a.get(0)), ((Number) a.get(1)).intValue()), what);
                    break;
                case "Flush":
                    grf.flush();
                    break;
                case "BBuf":
                case "EBuf":
                    // jniast's Grf has no buffering calls.
                    break;
                default:
                    throw new IllegalArgumentException(what);
            }
        }
    }

    private static void replayTxExt(Grf grf, GrfProbe.Step s, int i, String what) throws Exception {
        List<?> a = s.args;
        List<?> up = (List<?>) a.get(4);
        if (excluded(i)) {
            grf.txExt((String) a.get(0), f(a.get(1)), f(a.get(2)), (String) a.get(3), f(up.get(0)), f(up.get(1)));
            return;
        }
        if ("Error".equals(s.result)) {
            AstException e = assertThrows(
                    AstException.class,
                    () -> grf.txExt(
                            (String) a.get(0), f(a.get(1)), f(a.get(2)), (String) a.get(3), f(up.get(0)), f(up.get(1))),
                    what);
            assertEquals(AstException.AST__GRFER, e.getStatus(), what);
            return;
        }
        float[][] box =
                grf.txExt((String) a.get(0), f(a.get(1)), f(a.get(2)), (String) a.get(3), f(up.get(0)), f(up.get(1)));
        List<?> want = (List<?>) s.value;
        assertBits(floats(want.get(0)), box[0], what + " x");
        assertBits(floats(want.get(1)), box[1], what + " y");
    }

    /** The lines of {@code text} but those an excluded call writes. */
    static String withoutExcluded(String text) {
        List<String> lines = Arrays.asList(text.split("\n", -1));
        StringBuilder out = new StringBuilder();
        for (int k = 0; k < lines.size(); k++) {
            if (lines.get(k).isEmpty() && k == lines.size() - 1) {
                break;
            }
            String next = k + 1 < lines.size() ? lines.get(k + 1) : null;
            if (!isExcludedLine(lines.get(k), next)) {
                out.append(lines.get(k)).append('\n');
            }
        }
        return out.toString();
    }

    private static boolean isExcludedLine(String line, String next) {
        for (int i : TEXT_WIDTH_EXCLUDED) {
            GrfProbe.Step s = PROBE.steps().get(i);
            String t = (String) s.args.get(0);
            if ("TxExt".equals(s.call) && line.startsWith("GTxExt \"" + t + "\"")) {
                return true;
            }
            if ("Text".equals(s.call)
                    && line.startsWith("<polygon ")
                    && next != null
                    && next.startsWith("<text ")
                    && next.endsWith(">" + t + "</text>")) {
                return true;
            }
        }
        return false;
    }

    static void assertLinesEqual(String want, String got, String what) {
        String[] w = want.split("\n", -1);
        String[] g = got.split("\n", -1);
        for (int i = 0; i < Math.min(w.length, g.length); i++) {
            assertEquals(w[i], g[i], what + ": first difference at line " + (i + 1));
        }
        assertEquals(w.length, g.length, what + ": one is a prefix of the other");
    }

    @Test
    void logGrfMatchesTheCLibrary() throws Exception {
        StringWriter out = new StringWriter();
        try (LogGrf grf = new LogGrf(out)) {
            replay(grf);
        }
        assertLinesEqual(withoutExcluded(PROBE.log()), withoutExcluded(out.toString()), "log");
        assertEquals(PROBE.log(), PGPLOT_PROBE.log(), "the probe's two runs log the same calls");
    }

    @Test
    void svgGrfMatchesTheCLibrary() throws Exception {
        StringWriter out = new StringWriter();
        try (SvgGrf grf = new SvgGrf(out, 720, 540, true, false)) {
            replay(grf);
        }
        assertLinesEqual(
                withoutColourExcluded(withoutExcluded(PGPLOT_PROBE.svg())),
                withoutColourExcluded(withoutExcluded(out.toString())),
                "svg");
    }

    @Test
    void textWidthExclusionsStillDiffer() throws Exception {
        for (int i : TEXT_WIDTH_EXCLUDED) {
            GrfProbe.Step s = PROBE.steps().get(i);
            List<?> a = s.args;
            List<?> up = (List<?>) a.get(4);
            if ("TxExt".equals(s.call)) {
                try (LogGrf grf = new LogGrf(new StringWriter())) {
                    float[][] box = grf.txExt(
                            (String) a.get(0), f(a.get(1)), f(a.get(2)), (String) a.get(3), f(up.get(0)), f(up.get(1)));
                    assertFalse(
                            Arrays.equals(floats(((List<?>) s.value).get(0)), box[0]), "call " + i + " now matches C");
                }
            } else {
                StringWriter out = new StringWriter();
                try (SvgGrf grf = new SvgGrf(out, 720, 540, true, false)) {
                    grf.text(
                            (String) a.get(0), f(a.get(1)), f(a.get(2)), (String) a.get(3), f(up.get(0)), f(up.get(1)));
                }
                String t = (String) a.get(0);
                String[] mine = out.toString().split("\n", -1);
                String[] c = PGPLOT_PROBE.svg().split("\n", -1);
                assertNotEquals(polygonBefore(c, t), polygonBefore(mine, t), "call " + i + " now matches C");
            }
        }
    }

    private static String polygonBefore(String[] lines, String text) {
        for (int k = 1; k < lines.length; k++) {
            if (lines[k].startsWith("<text ") && lines[k].endsWith(">" + text + "</text>")) {
                assertTrue(lines[k - 1].startsWith("<polygon "), lines[k - 1]);
                return lines[k - 1];
            }
        }
        throw new AssertionError("no <text> line for " + text);
    }

    /** Counts the flushes of the writer it wraps. */
    private static final class CountingWriter extends Writer {
        private final StringWriter inner = new StringWriter();
        int flushes;

        @Override
        public void write(char[] buf, int off, int len) {
            inner.write(buf, off, len);
        }

        @Override
        public void flush() {
            flushes++;
        }

        @Override
        public void close() {}

        @Override
        public String toString() {
            return inner.toString();
        }
    }

    @Test
    void theSvgConstructorsSetThePageAndCloseWritesTheTail() throws Exception {
        StringWriter out = new StringWriter();
        new SvgGrf(out, 720, 540, true, false).close();
        assertEquals(
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                        + "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"720\" height=\"540\" viewBox=\"0 0 720 540\">\n"
                        + "<rect width=\"100%\" height=\"100%\" fill=\"black\"/>\n"
                        + "</svg>\n",
                out.toString());
        out = new StringWriter();
        new SvgGrf(out, 800, 600, true, false).close();
        assertTrue(out.toString().contains("width=\"800\" height=\"600\" viewBox=\"0 0 800 600\""), out.toString());
        assertTrue(out.toString().endsWith("</svg>\n"), out.toString());
    }

    @Test
    void flushOnlyFlushesTheWriterAndClearAndPaintDoNothing() throws Exception {
        try (CountingWriter w = new CountingWriter();
                SvgGrf svg = new SvgGrf(w, 720, 540, true, false)) {
            String before = w.toString();
            svg.flush();
            svg.clear();
            svg.paint(null);
            assertEquals(before, w.toString());
            assertTrue(w.flushes > 0);
        }
        try (CountingWriter lw = new CountingWriter();
                LogGrf log = new LogGrf(lw)) {
            log.clear();
            log.paint(null);
            assertEquals("", lw.toString());
            log.flush();
            assertEquals("GFlush\n", lw.toString());
            assertEquals(1, lw.flushes);
        }
    }

    @Test
    void mismatchedPointsAreAnError() throws Exception {
        try (LogGrf log = new LogGrf(new StringWriter());
                SvgGrf svg = new SvgGrf(new StringWriter(), 720, 540, true, false)) {
            for (Grf grf : new Grf[] {log, svg}) {
                AstException e = assertThrows(
                        AstException.class, () -> grf.line(2, new float[] {0.1f, 0.2f}, new float[] {0.1f}));
                assertEquals(AstException.AST__GRFER, e.getStatus());
                e = assertThrows(AstException.class, () -> grf.mark(1, new float[] {0.1f}, new float[0], 1));
                assertEquals(AstException.AST__GRFER, e.getStatus());
            }
        }
    }

    @Test
    void aBadValueIsAQueryAsInC() throws Exception {
        StringWriter out = new StringWriter();
        try (LogGrf log = new LogGrf(out);
                SvgGrf svg = new SvgGrf(new StringWriter(), 720, 540, true, false)) {
            for (Grf grf : new Grf[] {log, svg}) {
                grf.attr(Grf.GRF__COLOUR, 3.0, Grf.GRF__LINE);
                assertEquals(3.0, grf.attr(Grf.GRF__COLOUR, AstObject.AST__BAD, Grf.GRF__LINE));
            }
        }
        assertEquals("GAttr COLOUR=3.0000 prim=LINE\n", out.toString());
    }

    @Test
    void anUnknownAttributeIsAnError() throws Exception {
        try (LogGrf log = new LogGrf(new StringWriter())) {
            AstException e = assertThrows(AstException.class, () -> log.attr(99, 1.0, Grf.GRF__LINE));
            assertEquals(AstException.AST__GRFER, e.getStatus());
            assertTrue(e.getMessage().contains("astGAttr: Unknown graphics attribute '99' requested."), e.getMessage());
        }
    }

    private static List<String> drawn(StringWriter out) {
        List<String> lines = new ArrayList<>(Arrays.asList(out.toString().split("\n", -1)));
        assertEquals("", lines.remove(lines.size() - 1), "the SVG ends with a newline");
        assertEquals("<rect width=\"100%\" height=\"100%\" fill=\"black\"/>", lines.get(2));
        assertEquals("</svg>", lines.get(lines.size() - 1));
        return lines.subList(3, lines.size() - 1);
    }

    /** The lines SvgGrf writes for one text. */
    static List<String> drawText(boolean erase, String text, float x, float y, String just, float upx, float upy)
            throws Exception {
        StringWriter out = new StringWriter();
        SvgGrf grf = new SvgGrf(out, 720, 540, erase, false);
        grf.text(text, x, y, just, upx, upy);
        grf.close();
        return drawn(out);
    }

    @Test
    void charactersXmlForbidsAreReplaced() throws Exception {
        List<String> lines = drawText(false, "a\u0001b\u0000c\td￿e\uD83Df\uDE00g😀", 0.5f, 0.5f, "CC", 0f, 1f);
        assertTrue(lines.get(0).endsWith(">a�b�c\td�e�f�g😀</text>"), lines.toString());
    }

    /** The polygon blanking a box, its corners in the order txExt gives them, as pixels of the default page. */
    static String blankingPolygon(String text, float x, float y, String just, float upx, float upy) throws Exception {
        SvgGrf grf = new SvgGrf(new StringWriter(), 720, 540, true, false);
        float[][] box = grf.txExt(text, x, y, just, upx, upy);
        StringBuilder sb = new StringBuilder("<polygon fill=\"black\" points=\"");
        for (int i = 0; i < 4; i++) {
            sb.append((int) Math.round((double) (box[0][i] * 720.0f)))
                    .append(',')
                    .append((int) Math.round((double) (540.0f - box[1][i] * 540.0f)))
                    .append(' ');
        }
        return sb.append("\"/>").toString();
    }

    @Test
    void aBoxCrossingThePageEdgeRoundsAsCDoes() throws Exception {
        List<String> lines = drawText(true, "Edge", 0f, 0.5f, "CR", 0f, 1f);
        String want = blankingPolygon("Edge", 0f, 0.5f, "CR", 0f, 1f);
        assertEquals(want, lines.get(0));
        assertTrue(want.contains("points=\"-"), want);
        lines = drawText(true, "Edge", 0.5f, 1f, "BL", 0f, 1f);
        want = blankingPolygon("Edge", 0.5f, 1f, "BL", 0f, 1f);
        assertEquals(want, lines.get(0));
        assertTrue(want.contains(",-"), want);
    }

    @Test
    void aZeroUpVectorIsAnErrorWhileBlanking() throws Exception {
        SvgGrf grf = new SvgGrf(new StringWriter(), 720, 540, true, false);
        AstException e = assertThrows(AstException.class, () -> grf.text("ab", 0.5f, 0.5f, "CC", 0f, 0f));
        assertEquals(AstException.AST__GRFER, e.getStatus());
        assertTrue(e.getMessage().contains("astGText: " + BAD_MSG), e.getMessage());
        List<String> lines = drawText(false, "ab", 0.5f, 0.5f, "CC", 0f, 0f);
        assertEquals(1, lines.size(), lines.toString());
        assertFalse(lines.get(0).contains("transform"), lines.toString());
    }

    @Test
    void textIsMeasuredInCharactersNotBytes() throws Exception {
        try (LogGrf grf = new LogGrf(new StringWriter())) {
            float[][] two = grf.txExt("ab", 0f, 0f, "BL", 0f, 1f);
            float[][] accented = grf.txExt("é°", 0f, 0f, "BL", 0f, 1f);
            assertArrayEquals(two[0], accented[0]);
            float[][] astral = grf.txExt("😀", 0f, 0f, "BL", 0f, 1f);
            float[][] one = grf.txExt("a", 0f, 0f, "BL", 0f, 1f);
            assertArrayEquals(one[0], astral[0]);
        }
    }

    /**
     * The one line of the probe's SVG that differs from C's by design, apart from the text boxes
     * of {@link #TEXT_WIDTH_EXCLUDED}: the line the probe draws after setting its colour to 16.
     * The patched C module draws a colour outside 0 to 15 as colour 1 (white); {@code SvgGrf} reads 16
     * as the opaque {@code 0x000010}, as the colour rule says.
     */
    private static final String COLOUR_16_POINTS = "points=\"216,324 504,324 \"/>";

    private static String withoutColourExcluded(String svg) {
        StringBuilder sb = new StringBuilder();
        for (String l : svg.split("\n", -1)) {
            if (!isColourExcluded(l)) {
                sb.append(l).append('\n');
            }
        }
        return sb.toString();
    }

    private static boolean isColourExcluded(String line) {
        return line.startsWith("<polyline ") && line.endsWith(COLOUR_16_POINTS);
    }

    @Test
    void theColourSixteenLineStillDiffersFromC() throws Exception {
        StringWriter out = new StringWriter();
        try (SvgGrf grf = new SvgGrf(out, 720, 540, true, false)) {
            replay(grf);
        }
        String mine = null;
        for (String l : out.toString().split("\n", -1)) {
            if (isColourExcluded(l)) {
                mine = l;
            }
        }
        String c = null;
        for (String l : PGPLOT_PROBE.svg().split("\n", -1)) {
            if (isColourExcluded(l)) {
                c = l;
            }
        }
        assertEquals("<polyline fill=\"none\" stroke=\"#ffffff\" stroke-width=\"1\" " + COLOUR_16_POINTS, c);
        assertEquals("<polyline fill=\"none\" stroke=\"#000010\" stroke-width=\"1\" " + COLOUR_16_POINTS, mine);
    }

    @Test
    void svgColoursFollowTheColourRule() throws Exception {
        String[] table = {
            "#000000", "#ffffff", "#ff0000", "#00ff00", "#0000ff", "#00ffff", "#ff00ff", "#ffff00", "#ff8000",
            "#80ff00", "#00ff80", "#0080ff", "#8000ff", "#ff0080", "#555555", "#aaaaaa"
        };
        for (int i = 0; i < table.length; i++) {
            assertEquals("stroke=\"" + table[i] + "\"", strokeColour(i));
        }
        // A fraction rounds half away from zero.
        assertEquals("stroke=\"#00ff00\"", strokeColour(2.5));
        assertEquals("stroke=\"#ff0000\"", strokeColour(1.5));
        // A zero top byte is an opaque RGB, an opaque ARGB is the same colour.
        assertEquals("stroke=\"#ffbbcc\"", strokeColour(0xffbbcc));
        assertEquals("stroke=\"#000010\"", strokeColour(16));
        assertEquals("stroke=\"#ffbbcc\"", strokeColour(0xffffbbcc));
        assertEquals("stroke=\"#ffffff\"", strokeColour(-1));
        // A partly transparent ARGB writes the opacity too.
        assertEquals("stroke=\"#ff0000\" stroke-opacity=\"0.502\"", strokeColour(0x80ff0000));
    }

    @Test
    void fillColoursAndOpacityApplyToTextAndMarks() throws Exception {
        StringWriter out = new StringWriter();
        try (SvgGrf grf = new SvgGrf(out, 720, 540, false, false)) {
            grf.attr(Grf.GRF__COLOUR, 0x80ff0000, Grf.GRF__MARK);
            grf.mark(1, new float[] {0.5f}, new float[] {0.5f}, 1);
            grf.attr(Grf.GRF__COLOUR, 0x80ff0000, Grf.GRF__TEXT);
            grf.text("t", 0.5f, 0.5f, "CC", 0f, 1f);
        }
        String svg = out.toString();
        assertTrue(svg.contains("r=\"2\" fill=\"#ff0000\" fill-opacity=\"0.502\"/>"), svg);
        assertTrue(svg.contains("fill=\"#ff0000\" fill-opacity=\"0.502\" text-anchor"), svg);
    }

    private static String strokeColour(double colour) throws Exception {
        StringWriter out = new StringWriter();
        try (SvgGrf grf = new SvgGrf(out, 720, 540, true, false)) {
            grf.attr(Grf.GRF__COLOUR, colour, Grf.GRF__LINE);
            grf.line(2, new float[] {0f, 1f}, new float[] {0f, 1f});
        }
        String line = out.toString().split("\n", -1)[3];
        int at = line.indexOf("stroke=\"");
        return line.substring(at, line.indexOf(" stroke-width"));
    }
}
