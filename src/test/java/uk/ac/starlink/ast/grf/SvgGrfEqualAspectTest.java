package uk.ac.starlink.ast.grf;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringWriter;
import org.junit.jupiter.api.Test;

/**
 * The equal-aspect layout of {@link SvgGrf}, a translation of the Rust tests {@code
 * equal_aspect_*} of {@code test_grf.rs}.
 */
class SvgGrfEqualAspectTest {

    private static final float[] UP = {0f, 1f};

    private static SvgGrf grf(StringWriter out, int width, int height, boolean equalAspect) {
        return new SvgGrf(out, width, height, true, equalAspect);
    }

    /**
     * Graphics coordinates 0 to 1 span the square PGPLOT's {@code PGWNAD(0, 1, 0, 1)} makes of its
     * default viewport: inside a margin of four character heights, 60 pixels when the shorter side is
     * 600, with characters 600 / 40 = 15 pixels high at text size 1.
     */
    @Test
    void equalAspectDrawsOnTheCentredSquare() {
        StringWriter out = new StringWriter();
        try (SvgGrf g = grf(out, 800, 600, true)) {
            g.line(2, new float[] {0f, 1f}, new float[] {0f, 1f});
            g.text("x", 0.5f, 0.5f, "CC", 0f, 1f);
        }
        String svg = out.toString();
        assertTrue(svg.contains("points=\"160,540 640,60 \""), svg);
        assertTrue(svg.contains("<text x=\"400\" y=\"300\""), svg);
        assertTrue(svg.contains("font-size=\"15\""), svg);
    }

    private static String drawX(boolean equalAspect, float[] up) {
        StringWriter out = new StringWriter();
        try (SvgGrf g = grf(out, 600, 600, equalAspect)) {
            g.text("x", 0.5f, 0.5f, "CC", up[0], up[1]);
        }
        return out.toString();
    }

    /**
     * With equal aspect text turns the way its up vector points to a tenth of a degree; without it
     * the SVG turns text in whole degrees, as C's logging module writes it.
     */
    @Test
    void equalAspectTurnsTextTheWayItsUpVectorPoints() {
        float[] left = {-1f, 0f};
        assertTrue(drawX(true, left).contains("transform=\"rotate(-90,300,300)\""));
        assertTrue(drawX(false, left).contains("transform=\"rotate(-90,300,300)\""));
        // 32.4 degrees anticlockwise: C's SVG rounds it to whole degrees.
        float s = (float) Math.sin(Math.toRadians(32.4f));
        float c = (float) Math.cos(Math.toRadians(32.4f));
        assertTrue(drawX(true, new float[] {-s, c}).contains("transform=\"rotate(-32.4,300,300)\""));
        assertTrue(drawX(false, new float[] {-s, c}).contains("transform=\"rotate(-32,300,300)\""));
    }

    private static float width(boolean equalAspect, String text) {
        SvgGrf g = grf(new StringWriter(), 600, 600, equalAspect);
        float[][] box = g.txExt(text, 0f, 0f, "BL", 0f, 1f);
        return box[0][1] - box[0][0];
    }

    /**
     * With equal aspect text is measured with Helvetica's widths and the SVG asks for those fonts;
     * without it every character is 0.6 of the height wide, as C's logging module has it.
     */
    @Test
    void equalAspectMeasuresTextWithHelveticaWidths() {
        // Characters 1/32 of the square high; the box is padded by 0.2 of that.
        float h = 1.0f / 32.0f;
        // A hyphen 0.333 of the height, a digit 0.556, a minus sign 0.584.
        assertEquals((0.333f + 0.556f + 0.2f) * h, width(true, "-0"), 1e-6f);
        assertEquals((0.584f + 0.556f + 0.2f) * h, width(true, "−" + "0"), 1e-6f);
        assertEquals((0.944f + 0.222f + 0.2f) * h, width(true, "Wi"), 1e-6f);
        assertEquals((1.2f + 0.2f) * 0.02f, width(false, "-0"), 1e-6f);
        assertTrue(drawX(true, UP).contains("font-family=\"Helvetica, Arial, 'Liberation Sans', sans-serif\""));
        assertTrue(drawX(false, UP).contains("font-family=\"sans-serif\""));
    }

    /**
     * With equal aspect a {@code Plot} lays text out at the height it is drawn: PGPLOT's square is
     * 0.8 of the image's shorter side and a character 1/40 of it, so a character is 1/32 of the
     * square at any image size.
     */
    @Test
    void equalAspectReportsTheCharacterHeightItDraws() {
        int[][] sizes = {{600, 600}, {800, 600}, {300, 900}};
        for (int[] size : sizes) {
            SvgGrf g = grf(new StringWriter(), size[0], size[1], true);
            assertArrayEquals(new float[] {0.03125f, 0.03125f}, g.qch());
        }
        assertArrayEquals(
                new float[] {0.02f, 0.02f},
                grf(new StringWriter(), 720, 540, false).qch());
    }
}
