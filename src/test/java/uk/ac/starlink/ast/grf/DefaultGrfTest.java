package uk.ac.starlink.ast.grf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.font.FontRenderContext;
import java.awt.image.BufferedImage;
import javax.swing.JPanel;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.AstObject;
import uk.ac.starlink.ast.Grf;

/**
 * The drawing code of {@code DefaultGrf} and its colour rule, made headless: the parts of jniast's
 * {@code AstTest.testPlot} that need no Plot (line styles, the colour attributes, markers and
 * fonts), drawn onto an image.
 */
class DefaultGrfTest {

    private static final int W = 100;
    private static final int H = 40;

    @BeforeAll
    static void headless() {
        System.setProperty("java.awt.headless", "true");
    }

    private static DefaultGrf grf() {
        return new DefaultGrf(new FontRenderContext(null, true, true));
    }

    private static BufferedImage paint(DefaultGrf grf) {
        BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            grf.paint(g);
        } finally {
            g.dispose();
        }
        return image;
    }

    /** The pixel at the middle of a thick horizontal line drawn in {@code colour}. */
    private static int lineColour(double colour) throws Exception {
        DefaultGrf grf = grf();
        grf.attr(Grf.GRF__WIDTH, 9, Grf.GRF__LINE);
        grf.attr(Grf.GRF__COLOUR, colour, Grf.GRF__LINE);
        grf.line(2, new float[] {10f, 90f}, new float[] {20f, 20f});
        return paint(grf).getRGB(50, 20);
    }

    @Test
    void colourZeroIsOpaqueWhite() throws Exception {
        assertEquals(0xffffffff, lineColour(0));
    }

    @Test
    void coloursOneToFifteenAreThePgplotTable() throws Exception {
        int[] table = {
            0xffffff, 0xff0000, 0x00ff00, 0x0000ff, 0x00ffff, 0xff00ff, 0xffff00, 0xff8000, 0x80ff00, 0x00ff80,
            0x0080ff, 0x8000ff, 0xff0080, 0x555555, 0xaaaaaa
        };
        for (int i = 0; i < table.length; i++) {
            assertEquals(0xff000000 | table[i], lineColour(i + 1), "colour " + (i + 1));
        }
    }

    @Test
    void aValueWithAZeroTopByteIsAnOpaqueRgb() throws Exception {
        assertEquals(0xffffbbcc, lineColour(0xffbbcc));
        assertEquals(0xff000010, lineColour(16));
    }

    @Test
    void anArgbValueKeepsItsAlpha() throws Exception {
        int argb = lineColour(0x80ff0000);
        int alpha = argb >>> 24;
        assertTrue(alpha >= 127 && alpha <= 129, "alpha " + alpha);
        assertEquals(0xff0000, argb & 0xffffff);
        assertEquals(0xffff0000, lineColour(0xffff0000));
    }

    @Test
    void theColourAttributeReadsBackWhatRestoresIt() throws Exception {
        DefaultGrf grf = grf();
        double[] values = {0, 1, 7, 15, 0xffbbcc, 0x80ff0000, 0xff123456, 0xffffffff};
        for (double v : values) {
            grf.attr(Grf.GRF__COLOUR, v, Grf.GRF__TEXT);
            double got = grf.attr(Grf.GRF__COLOUR, AstObject.AST__BAD, Grf.GRF__TEXT);
            grf.attr(Grf.GRF__COLOUR, 0xff00ff00, Grf.GRF__TEXT);
            grf.attr(Grf.GRF__COLOUR, got, Grf.GRF__TEXT);
            assertEquals(got, grf.attr(Grf.GRF__COLOUR, AstObject.AST__BAD, Grf.GRF__TEXT), "restored " + v);
        }
    }

    @Test
    void encodeAndDecodeColorRoundTripWhite() {
        assertEquals(0, DefaultGrf.encodeColor(Color.WHITE));
        assertEquals(Color.WHITE, DefaultGrf.decodeColor(0));
        assertEquals(Color.RED, DefaultGrf.decodeColor(DefaultGrf.encodeColor(Color.RED)));
    }

    @Test
    void stylesMarkersAndFontsDraw() throws Exception {
        DefaultGrf grf = grf();
        int font = DefaultGrfFontManager.getReference().add(new Font("SansSerif", Font.BOLD, 12));
        grf.attr(Grf.GRF__STYLE, DefaultGrf.DOTDASH, Grf.GRF__LINE);
        grf.attr(Grf.GRF__WIDTH, 3, Grf.GRF__LINE);
        grf.attr(Grf.GRF__COLOUR, 0xffff0000, Grf.GRF__LINE);
        grf.line(3, new float[] {5f, 50f, 95f}, new float[] {5f, 10f, 5f});
        grf.attr(Grf.GRF__COLOUR, 0xff0000ff, Grf.GRF__MARK);
        grf.attr(Grf.GRF__SIZE, 5, Grf.GRF__MARK);
        grf.mark(2, new float[] {30f, 70f}, new float[] {30f, 30f}, DefaultGrfMarker.FILLEDDIAMOND);
        grf.attr(Grf.GRF__FONT, font, Grf.GRF__TEXT);
        grf.attr(Grf.GRF__COLOUR, 0xff00ff00, Grf.GRF__TEXT);
        grf.text("JNI", 20f, 20f, "BL", -1f, 1f);
        BufferedImage drawn = paint(grf);
        int inked = 0;
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                if ((drawn.getRGB(x, y) >>> 24) != 0) {
                    inked++;
                }
            }
        }
        assertTrue(inked > 50, "inked " + inked);
        assertEquals(0xff0000ff, drawn.getRGB(30, 30), "marker centre");
        grf.clear();
        BufferedImage cleared = paint(grf);
        assertEquals(0, cleared.getRGB(30, 30));
        assertNotEquals(0, drawn.getRGB(30, 30));
    }

    @Test
    void theGrfCapabilitiesAreScalesOnly() {
        DefaultGrf grf = grf();
        assertEquals(1, grf.cap(Grf.GRF__SCALES, 0));
        assertEquals(0, grf.cap(Grf.GRF__ESC, 1));
        assertEquals(0, grf.cap(Grf.GRF__MJUST, 0));
    }

    private static BufferedImage paintOn(DefaultGrf grf) {
        BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            grf.paint(g);
        } finally {
            g.dispose();
        }
        return image;
    }

    private static final Color BG = new Color(0x2040a0);

    /** Text whose middle is spaces, so the middle of the box its glyphs cover has no ink. */
    private static final String TEXT = "I    I";

    /**
     * A DefaultGrf with a white line through the middle of text turned by {@code up}, drawn in
     * colour 0 so that its ink cannot be taken for the line or the background.
     */
    private static DefaultGrf lineAndBlankText(DefaultGrf grf, float[] up) {
        grf.attr(Grf.GRF__WIDTH, 3, Grf.GRF__LINE);
        grf.attr(Grf.GRF__COLOUR, 1, Grf.GRF__LINE);
        grf.line(2, new float[] {0f, 99f}, new float[] {20f, 20f});
        grf.line(2, new float[] {0f, 99f}, new float[] {5f, 5f});
        grf.attr(Grf.GRF__COLOUR, 3, Grf.GRF__TEXT);
        grf.text(TEXT, 50f, 20f, "CC", up[0], up[1]);
        return grf;
    }

    /**
     * The box the glyphs of {@link #TEXT} cover, placed as the text is: the glyphs' visual bounds,
     * as drawn on an image, with a margin of a tenth of the font's size, carried by the map that takes the font's logical box onto the box txExt
     * reports.
     */
    private static float[][] glyphBox(DefaultGrf grf, float[] up) {
        Font font = DefaultGrfFontManager.getReference().getFont(0);
        // txExt measures with the Grf's context, the glyphs are drawn with the image's.
        java.awt.geom.Rectangle2D logical = font.getStringBounds(TEXT, grf.getFontRenderContext());
        Graphics2D g = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics();
        java.awt.geom.Rectangle2D ink;
        try {
            ink = font.createGlyphVector(g.getFontRenderContext(), TEXT).getVisualBounds();
        } finally {
            g.dispose();
        }
        float[][] t = grf.txExt(TEXT, 50f, 20f, "CC", up[0], up[1]);
        // txExt's corners 3, 2 and 0 are the logical box's top left, top right and bottom left.
        double[] o = {t[0][3], t[1][3]};
        double[] u = {(t[0][2] - o[0]) / logical.getWidth(), (t[1][2] - o[1]) / logical.getWidth()};
        double[] v = {(t[0][0] - o[0]) / logical.getHeight(), (t[1][0] - o[1]) / logical.getHeight()};
        double m = 0.1 * font.getSize2D();
        double[][] corners = {
            {ink.getMinX() - m, ink.getMinY() - m},
            {ink.getMaxX() + m, ink.getMinY() - m},
            {ink.getMaxX() + m, ink.getMaxY() + m},
            {ink.getMinX() - m, ink.getMaxY() + m}
        };
        float[][] box = new float[2][4];
        for (int i = 0; i < 4; i++) {
            double dx = corners[i][0] - logical.getX();
            double dy = corners[i][1] - logical.getY();
            box[0][i] = (float) (o[0] + dx * u[0] + dy * v[0]);
            box[1][i] = (float) (o[1] + dx * u[1] + dy * v[1]);
        }
        return box;
    }

    private static final float[][] UPS = {{0f, 1f}, {1f, 1f}, {-1f, 0f}};

    /** Whether the point is inside the quadrilateral {@code box} (corners in order), as the fill takes it. */
    private static boolean inside(float[][] box, double px, double py) {
        java.awt.geom.Path2D.Float path = new java.awt.geom.Path2D.Float();
        path.moveTo(box[0][0], box[1][0]);
        for (int i = 1; i < 4; i++) {
            path.lineTo(box[0][i], box[1][i]);
        }
        path.closePath();
        return path.contains(px, py);
    }

    /**
     * With a background set, text blanks exactly the box its glyphs cover: every pixel whose centre
     * is well inside the box is the background or the text's ink, every pixel well outside it keeps
     * what was drawn, and a line elsewhere is still drawn.
     */
    @Test
    void textBlanksTheBoxItsGlyphsCover() throws Exception {
        for (float[] up : UPS) {
            DefaultGrf grf = grf();
            grf.setBackground(BG);
            lineAndBlankText(grf, up);
            float[][] box = glyphBox(grf, up);
            BufferedImage image = paintOn(grf);
            int inBox = 0;
            int outside = 0;
            for (int y = 0; y < H; y++) {
                for (int x = 0; x < W; x++) {
                    double px = x + 0.5;
                    double py = y + 0.5;
                    boolean in = inside(box, px, py);
                    // Pixels within a pixel of the edge may be partly covered.
                    boolean near = inside(box, px + 1, py) != in
                            || inside(box, px - 1, py) != in
                            || inside(box, px, py + 1) != in
                            || inside(box, px, py - 1) != in;
                    if (in && !near) {
                        // Background, or the text's antialiased ink over it; never the line.
                        int rgb = image.getRGB(x, y);
                        if (rgb == BG.getRGB()) {
                            inBox++;
                        } else {
                            assertNotEquals(0xffffffff, rgb, "in box at " + x + "," + y + " up " + up[0]);
                        }
                    } else if (!in && !near && x > 1 && x < W - 2 && (y == 20 || y == 5)) {
                        // The two lines, each 3 pixels wide, away from the box.
                        outside++;
                        assertEquals(0xffffffff, image.getRGB(x, y), "line at " + x + "," + y);
                    }
                }
            }
            assertTrue(inBox > 50, "background covers " + inBox + " pixels of the box");
            assertTrue(
                    outside > 50,
                    "line outside the box covers " + outside + " pixels, box " + java.util.Arrays.toString(box[0])
                            + java.util.Arrays.toString(box[1]));
        }
    }

    /** A DefaultGrf with a one-pixel white line at {@code y} under "-60" whose baseline is at 20. */
    private static DefaultGrf lineUnderDigits(float y) {
        DefaultGrf grf = grf();
        grf.setBackground(BG);
        grf.attr(Grf.GRF__COLOUR, 1, Grf.GRF__LINE);
        grf.line(2, new float[] {0f, 99f}, new float[] {y, y});
        grf.attr(Grf.GRF__COLOUR, 2, Grf.GRF__TEXT);
        grf.text("-60", 50f, 20f, "BC", 0f, 1f);
        return grf;
    }

    /**
     * A line further below the baseline of text without descenders than a tenth of the font's
     * height is not blanked: the box blanked is the one the glyphs cover with that margin, not the
     * font's logical box, which reaches the full descent below the baseline and would cover a line a
     * numerical label sits beside.
     */
    @Test
    void aLineBelowTheMarginUnderDigitsIsKept() throws Exception {
        DefaultGrf grf = lineUnderDigits(22.5f);
        float[][] box = grf.txExt("-60", 50f, 20f, "BC", 0f, 1f);
        // The font's logical box does reach below the line's middle.
        assertTrue(Math.max(box[1][0], box[1][2]) > 22.9f, "logical box " + java.util.Arrays.toString(box[1]));
        BufferedImage image = paintOn(grf);
        for (int x = 1; x < W - 1; x++) {
            assertEquals(0xffffffff, image.getRGB(x, 22), "x " + x);
        }
    }

    /**
     * A line within a tenth of the font's height (1.4 pixels for the 14-point default) of the ink is
     * blanked, so a line ending at a label stops short of it rather than touching it.
     */
    @Test
    void aLineWithinTheMarginUnderDigitsIsBlanked() throws Exception {
        // The line is drawn on row 20, just below the baseline; at x 40 the ink above it is the
        // hyphen, at mid-height, so only the margin can blank it there.
        BufferedImage image = paintOn(lineUnderDigits(20.7f));
        assertEquals(BG.getRGB(), image.getRGB(40, 20));
        assertEquals(0xffffffff, image.getRGB(10, 20));
        assertEquals(0xffffffff, image.getRGB(90, 20));
    }

    /** A component supplies the background, which is used rather than an explicit colour. */
    @Test
    void aComponentSuppliesTheBackground() throws Exception {
        JPanel panel = new JPanel();
        panel.setBackground(new Color(0x804000));
        DefaultGrf grf = new DefaultGrf(panel) {
            @Override
            public FontRenderContext getFontRenderContext() {
                // component.getGraphics() is null for a panel that was never shown.
                return new FontRenderContext(null, true, true);
            }
        };
        grf.setBackground(BG);
        lineAndBlankText(grf, UPS[0]);
        assertEquals(0xff804000, paintOn(grf).getRGB(50, 20));
    }

    /** A translucent background blanks opaquely, so the line does not show through. */
    @Test
    void theBlankingIsOpaque() throws Exception {
        DefaultGrf grf = grf();
        grf.setBackground(new Color(0x802040a0, true));
        lineAndBlankText(grf, UPS[0]);
        assertEquals(0xff2040a0, paintOn(grf).getRGB(50, 20));
    }

    /**
     * With no component and no background set nothing is blanked and the painted pixels are those of
     * a drawing that never blanks, whatever the Graphics2D's own background is.
     */
    @Test
    void withNoBackgroundNothingIsBlanked() throws Exception {
        for (Color gbg : new Color[] {Color.BLACK, Color.WHITE}) {
            DefaultGrf grf = lineAndBlankText(grf(), UPS[0]);
            BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = image.createGraphics();
            g.setBackground(gbg);
            grf.paint(g);
            g.dispose();
            // The line runs unbroken through the text: each pixel is the line or the text's green
            // ink over it, and the middle of the text, which is spaces, is the line.
            for (int x = 1; x < W - 1; x++) {
                int rgb = image.getRGB(x, 20);
                int r = (rgb >> 16) & 0xff;
                int gr = (rgb >> 8) & 0xff;
                int b = rgb & 0xff;
                assertTrue(
                        rgb == 0xffffffff || (gr > r && gr > b),
                        "x " + x + " graphics background " + gbg + " pixel " + Integer.toHexString(rgb));
            }
            assertEquals(0xffffffff, image.getRGB(50, 20), "middle, graphics background " + gbg);
            assertNull(grf.getBackground());
        }
    }
}
