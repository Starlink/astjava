package uk.ac.starlink.ast.grf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringWriter;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A translation of C's {@code ast_tester/testgrflog.c}, the unit test of the SVG that
 * {@code grf_log.c} draws. C's module writes its call log and its SVG together, and its test checks
 * that blanking the box under a text adds nothing to the log; here {@link LogGrf} and {@link
 * SvgGrf} are separate, so those checks are made on a {@code LogGrf} given the same call.
 */
class GrfLogTest {

    private static final String GTEXT_AB = "GText \"ab\" x=0.500 y=0.500 just=BL up=(0.000,1.000)\n";

    private static String logged(String text, float x, float y, String just, float upx, float upy) throws Exception {
        StringWriter out = new StringWriter();
        try (LogGrf grf = new LogGrf(out)) {
            grf.text(text, x, y, just, upx, upy);
        }
        return out.toString();
    }

    /** C's {@code test_svg_erase_default}. */
    @Test
    void theDefaultBlanksTheBox() throws Exception {
        List<String> lines = GrfTest.drawText(true, "ab", 0.5f, 0.5f, "BL", 0f, 1f);
        assertEquals(2, lines.size(), lines.toString());
        assertTrue(lines.get(0).startsWith("<polygon "), lines.toString());
        assertTrue(lines.get(1).startsWith("<text "), lines.toString());
        assertEquals(GTEXT_AB, logged("ab", 0.5f, 0.5f, "BL", 0f, 1f));
    }

    /** C's {@code test_svg_text_escaped}. */
    @Test
    void textIsEscapedForXml() throws Exception {
        List<String> lines = GrfTest.drawText(true, "a<b & \"c\">d", 0.5f, 0.5f, "CC", 0f, 1f);
        assertTrue(lines.get(lines.size() - 1).endsWith(">a&lt;b &amp; &quot;c&quot;&gt;d</text>"), lines.toString());
    }

    /** C's {@code test_svg_text_rotation}. */
    @Test
    void textTurnsTheWayItsUpVectorPoints() throws Exception {
        assertFalse(
                GrfTest.drawText(false, "ab", 0.5f, 0.5f, "CC", 0f, 1f).get(0).contains("transform"));
        Object[][] cases = {
            {-1f, 0f, " transform=\"rotate(-90,"},
            {1f, 0f, "rotate(90,"},
            {0.5f, 0.866f, "rotate(30,"},
            {-0.0349f, 0.9994f, "rotate(-2,"},
        };
        for (Object[] c : cases) {
            String line = GrfTest.drawText(false, "ab", 0.5f, 0.5f, "CC", (Float) c[0], (Float) c[1])
                    .get(0);
            assertTrue(line.contains((String) c[2]), line);
        }
    }

    /** C's {@code test_svg_erase}. */
    @Test
    void eraseFillsTheBoxWithCorners() throws Exception {
        List<String> lines = GrfTest.drawText(true, "ab", 0.5f, 0.5f, "BL", 0f, 1f);
        assertEquals(GrfTest.blankingPolygon("ab", 0.5f, 0.5f, "BL", 0f, 1f), lines.get(0));
        assertTrue(lines.get(1).endsWith(">ab</text>"), lines.toString());
        assertTrue(GrfTest.drawText(true, "", 0.5f, 0.5f, "BL", 0f, 1f).isEmpty());
        lines = GrfTest.drawText(false, "ab", 0.5f, 0.5f, "BL", 0f, 1f);
        assertEquals(1, lines.size(), lines.toString());
        assertTrue(lines.get(0).startsWith("<text "), lines.toString());
        // An empty text is logged though it draws nothing.
        assertEquals("GText \"\" x=0.500 y=0.500 just=BL up=(0.000,1.000)\n", logged("", 0.5f, 0.5f, "BL", 0f, 1f));
    }
}
