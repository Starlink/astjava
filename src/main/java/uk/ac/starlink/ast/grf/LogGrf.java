package uk.ac.starlink.ast.grf;

import java.awt.Graphics;
import java.io.Closeable;
import java.io.IOException;
import java.io.Writer;
import uk.ac.starlink.ast.AstException;
import uk.ac.starlink.ast.AstObject;
import uk.ac.starlink.ast.Grf;

/**
 * A {@link Grf} that draws nothing and writes one line of text for each drawing call, describing
 * it.
 *
 * <p>It answers queries from a page 200 mm square, so a {@code Plot} lays out a drawing on it as it
 * would on a real page of that size. Its log is line for line what the C library's logging graphics
 * module ({@code grf_log.c}) writes for the same calls, which makes it suited to testing a Plot.
 * Text is measured in characters, so an accented letter is as wide as any other, where C counts the
 * bytes of its UTF-8.
 *
 * <p>Nothing is drawn onto a screen, so {@link #paint} and {@link #clear} do nothing, as C's module
 * has no clear. {@link #flush} logs {@code GFlush} and flushes the writer. A failure to write is an
 * {@link AstException} with status {@code AST__GRFER}.
 *
 * <p>Ported from the call log of C {@code grf_log.c} (its {@code astGrfLogInit} and the {@code astG*}
 * functions), with Rust {@code grf/log.rs}.
 */
public final class LogGrf implements Grf, Closeable {

    private final Writer out;
    private final GrfPage page = new GrfPage();

    /**
     * Constructs a backend that writes its log to {@code out}, with every attribute of every primitive
     * 1.
     *
     * @param out where the log goes
     */
    public LogGrf(Writer out) {
        this.out = out;
    }

    private void write(String line) {
        try {
            out.write(line);
        } catch (IOException e) {
            throw writeFailed(e);
        }
    }

    static AstException writeFailed(IOException e) {
        AstException ex = new AstException("Cannot write graphics output: " + e.getMessage(), AstException.AST__GRFER);
        ex.initCause(e);
        return ex;
    }

    /** Flushes the writer; it is left open. */
    @Override
    public void close() {
        try {
            out.flush();
        } catch (IOException e) {
            throw writeFailed(e);
        }
    }

    /** Logs the scales, as C's {@code astGQch} and {@code astGTxExt} do through their call of {@code astGScales}. */
    private float[] logScales() {
        float[] s = page.scales();
        write("GScales alpha=" + GrfPage.fixed(3, s[0]) + " beta=" + GrfPage.fixed(3, s[1]) + "\n");
        return s;
    }

    @Override
    public void paint(Graphics g2) {
        // Nothing is drawn onto a screen.
    }

    @Override
    public void clear() {
        // C's logging module has no clear.
    }

    @Override
    public void flush() {
        write("GFlush\n");
        try {
            out.flush();
        } catch (IOException e) {
            throw writeFailed(e);
        }
    }

    /** As C's {@code astGLine}, a line is logged only when it has more than one point and its ends differ. */
    @Override
    public void line(int n, float[] x, float[] y) {
        GrfPage.checkPoints("astGLine", n, x, y);
        if (n > 1 && (x[0] != x[n - 1] || y[0] != y[n - 1])) {
            write("GLine from=(" + GrfPage.fixed(3, x[0]) + "," + GrfPage.fixed(3, y[0]) + ") to=("
                    + GrfPage.fixed(3, x[n - 1]) + "," + GrfPage.fixed(3, y[n - 1]) + ")\n");
        }
    }

    /** As C's {@code astGMark}, only the first point is logged. */
    @Override
    public void mark(int n, float[] x, float[] y, int type) {
        GrfPage.checkPoints("astGMark", n, x, y);
        if (n > 0) {
            write("GMark type=" + type + " at=(" + GrfPage.fixed(3, x[0]) + "," + GrfPage.fixed(3, y[0]) + ")\n");
        }
    }

    @Override
    public void text(String text, float x, float y, String just, float upx, float upy) {
        write("GText \"" + (text == null ? "" : text) + "\" x=" + GrfPage.fixed(3, x) + " y=" + GrfPage.fixed(3, y)
                + " just=" + GrfPage.justCodes(just) + " up=(" + GrfPage.fixed(3, upx) + "," + GrfPage.fixed(3, upy)
                + ")\n");
    }

    @Override
    public float[][] txExt(String text, float x, float y, String just, float upx, float upy) {
        String t = text == null ? "" : text;
        if (!t.isEmpty()) {
            logScales();
        }
        float[][] box = page.textExtent(t, x, y, just, upx, upy);
        write("GTxExt \"" + t + "\" x=" + GrfPage.fixed(3, x) + " y=" + GrfPage.fixed(3, y) + " just="
                + GrfPage.justCodes(just) + " box=" + corner(box, 0) + "-" + corner(box, 1) + "-" + corner(box, 2) + "-"
                + corner(box, 3) + "\n");
        return box;
    }

    private static String corner(float[][] box, int i) {
        return "(" + GrfPage.fixed(3, box[0][i]) + "," + GrfPage.fixed(3, box[1][i]) + ")";
    }

    @Override
    public float[] qch() {
        logScales();
        float[] ch = page.charHeight();
        write("GQch chv=" + GrfPage.fixed(6, ch[0]) + " chh=" + GrfPage.fixed(6, ch[1]) + "\n");
        return ch;
    }

    @Override
    public float[] scales() {
        return logScales();
    }

    /** As C's {@code astGAttr}, an attribute is logged only when it is set. */
    @Override
    public double attr(int attr, double value, int prim) {
        double old = page.attr(attr, value, prim);
        if (value != AstObject.AST__BAD) {
            String[] names = {"STYLE", "WIDTH", "SIZE", "FONT", "COLOUR"};
            String[] prims = {"TEXT", "LINE", "MARK"};
            write("GAttr " + names[attr] + "=" + GrfPage.fixed(4, value) + " prim=" + prims[GrfPage.primIndex(prim)]
                    + "\n");
        }
        return old;
    }

    /** Only {@code GRF__SCALES} is supported, as in C. */
    @Override
    public int cap(int cap, int value) {
        return cap == GRF__SCALES ? 1 : 0;
    }
}
