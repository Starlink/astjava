package uk.ac.starlink.ast.grf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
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

    private static BufferedImage paintOn(DefaultGrf grf, Color background) {
        BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setBackground(background);
            g.clearRect(0, 0, W, H);
            grf.paint(g);
        } finally {
            g.dispose();
        }
        return image;
    }

    /**
     * Text blanks the box txExt reports for it with the background of the Graphics2D painted onto, so
     * a line drawn earlier stops short of it, while a line elsewhere is still drawn. The text is
     * blank, so every pixel of the box is the blanking.
     */
    @Test
    void textBlanksItsBoxWithTheBackground() throws Exception {
        for (float[] up : new float[][] {{0f, 1f}, {1f, 1f}, {-1f, 0f}}) {
            DefaultGrf grf = grf();
            grf.attr(Grf.GRF__WIDTH, 3, Grf.GRF__LINE);
            grf.attr(Grf.GRF__COLOUR, 1, Grf.GRF__LINE);
            grf.line(2, new float[] {10f, 90f}, new float[] {20f, 20f});
            grf.line(2, new float[] {10f, 90f}, new float[] {5f, 5f});
            grf.text("    ", 50f, 20f, "CC", up[0], up[1]);
            float[][] box = grf.txExt("    ", 50f, 20f, "CC", up[0], up[1]);
            Color background = new Color(0x2040a0);
            BufferedImage image = paintOn(grf, background);
            // The middle of the box and the middle of each half-way point of its diagonals.
            float cx = (box[0][0] + box[0][2]) / 2f;
            float cy = (box[1][0] + box[1][2]) / 2f;
            assertEquals(background.getRGB(), image.getRGB(Math.round(cx), Math.round(cy)), "centre, up " + up[0]);
            float qx = (cx + box[0][1]) / 2f;
            float qy = (cy + box[1][1]) / 2f;
            assertEquals(background.getRGB(), image.getRGB(Math.round(qx), Math.round(qy)), "quarter, up " + up[0]);
            // The line below the text is still drawn, and so is the part of the first beyond the box.
            assertEquals(0xffffffff, image.getRGB(50, 5));
            assertEquals(0xffffffff, image.getRGB(12, 20));
        }
    }

    /** A component supplies the background text is blanked with. */
    @Test
    void aComponentSuppliesTheBackground() throws Exception {
        JPanel panel = new JPanel();
        panel.setBackground(new Color(0x804000));
        DefaultGrf grf = new DefaultGrf(panel) {
            @Override
            public FontRenderContext getFontRenderContext() {
                return new FontRenderContext(null, true, true);
            }
        };
        grf.attr(Grf.GRF__COLOUR, 1, Grf.GRF__LINE);
        grf.line(2, new float[] {10f, 90f}, new float[] {20f, 20f});
        grf.text("    ", 50f, 20f, "CC", 0f, 1f);
        assertEquals(0xff804000, paintOn(grf, Color.BLUE).getRGB(50, 20));
    }
}
