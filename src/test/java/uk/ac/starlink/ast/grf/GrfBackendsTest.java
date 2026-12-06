package uk.ac.starlink.ast.grf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.font.FontRenderContext;
import java.awt.image.BufferedImage;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.xml.sax.InputSource;
import uk.ac.starlink.ast.Grf;

/**
 * Text that is awkward for a backend, and drawing on two threads at once, through each of the three
 * backends ({@code LogGrf}, {@code SvgGrf} and {@code DefaultGrf}).
 */
class GrfBackendsTest {

    @BeforeAll
    static void headless() {
        System.setProperty("java.awt.headless", "true");
    }

    private static final String[] AWKWARD = {
        "",
        " ",
        "° é日本語",
        "😀 emoji",
        "unpaired \uD83D high",
        "unpaired \uDE00 low",
        "control \u0001 \u0000 \u001f",
        "￾￿",
        "%^50+sup%^+ %v+ %% %s70+x%s+",
        "unterminated %^",
        "unterminated %^50",
        "trailing %",
        "%",
        "%%%",
        "%^ ",
        "<&>\"'",
        "tab\tnew\nline\rreturn",
    };

    @Test
    void awkwardTextThroughEveryBackend() throws Exception {
        for (String text : AWKWARD) {
            for (String just : new String[] {"CC", "TL", "BR", "MC"}) {
                StringWriter logOut = new StringWriter();
                try (LogGrf log = new LogGrf(logOut)) {
                    log.txExt(text, 0.5f, 0.5f, just, 0f, 1f);
                    log.text(text, 0.5f, 0.5f, just, 0.3f, 0.9f);
                }
                assertTrue(logOut.toString().contains("GText \"" + text + "\""), "log of " + text);

                StringWriter svgOut = new StringWriter();
                try (SvgGrf svg = new SvgGrf(svgOut, 720, 540, true, false)) {
                    svg.txExt(text, 0.5f, 0.5f, just, 0f, 1f);
                    svg.text(text, 0.5f, 0.5f, just, 0.3f, 0.9f);
                }
                DocumentBuilderFactory.newInstance()
                        .newDocumentBuilder()
                        .parse(new InputSource(new StringReader(svgOut.toString())));

                DefaultGrf grf = new DefaultGrf(new FontRenderContext(null, true, true));
                grf.txExt(text, 50f, 20f, just, 0f, 1f);
                grf.text(text, 50f, 20f, just, 0.3f, 0.9f);
                paint(grf);
            }
        }
    }

    private static BufferedImage paint(DefaultGrf grf) {
        BufferedImage image = new BufferedImage(120, 80, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            grf.paint(g);
        } finally {
            g.dispose();
        }
        return image;
    }

    /** A fixed drawing, with the font the caller got from the font manager. */
    private static void draw(Grf grf, int font, float scale) throws Exception {
        for (int i = 0; i < 40; i++) {
            float f = i / 40f;
            grf.attr(Grf.GRF__COLOUR, 1 + i % 15, Grf.GRF__LINE);
            grf.attr(Grf.GRF__WIDTH, 1 + i % 3, Grf.GRF__LINE);
            grf.line(3, new float[] {f * scale, 0.5f * scale, (1f - f) * scale}, new float[] {
                0.1f * scale, f * scale, 0.9f * scale
            });
            grf.attr(Grf.GRF__FONT, font, Grf.GRF__TEXT);
            grf.text("label " + i, f * scale, (1f - f) * scale, "BL", 0.2f, 0.9f);
            grf.mark(2, new float[] {f * scale, (1f - f) * scale}, new float[] {f * scale, f * scale}, 1 + i % 4);
            grf.qch();
            grf.txExt("extent " + i, f * scale, f * scale, "CC", 0f, 1f);
        }
    }

    private static String svg(int font) throws Exception {
        StringWriter out = new StringWriter();
        try (SvgGrf grf = new SvgGrf(out, 720, 540, true, false)) {
            draw(grf, font, 1f);
        }
        return out.toString();
    }

    private static int pixels(int font) throws Exception {
        DefaultGrf grf = new DefaultGrf(new FontRenderContext(null, true, true));
        // DefaultGrf draws in pixels, so scale the fixed drawing's coordinates up.
        draw(grf, font, 100f);
        BufferedImage image = paint(grf);
        int[] rgb = image.getRGB(0, 0, 120, 80, null, 0, 120);
        return Arrays.hashCode(rgb);
    }

    @Test
    @SuppressWarnings("PMD.CloseResource") // ExecutorService is not AutoCloseable on Java 8, which the library targets
    void twoThreadsDrawIndependently() throws Exception {
        DefaultGrfFontManager manager = DefaultGrfFontManager.getReference();
        int font = manager.add(new Font("SansSerif", Font.BOLD, 12));
        String aloneSvg = svg(font);
        int alonePixels = pixels(font);
        int fontsBefore = manager.count();
        int rounds = 6;
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int t = 0; t < 2; t++) {
                results.add(pool.submit(() -> {
                    for (int r = 0; r < rounds; r++) {
                        manager.add(new Font("Serif", Font.PLAIN, 10 + r));
                        assertEquals(aloneSvg, svg(font));
                        assertEquals(alonePixels, pixels(font));
                    }
                    return Boolean.TRUE;
                }));
            }
            for (Future<Boolean> f : results) {
                assertTrue(f.get());
            }
        } finally {
            pool.shutdownNow();
        }
        assertEquals(fontsBefore + 2 * rounds, manager.count(), "no font was lost");
    }
}
