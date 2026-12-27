package uk.ac.starlink.ast.grf;

import java.awt.Graphics;
import java.io.Closeable;
import java.io.Flushable;
import java.io.IOException;
import java.util.Arrays;
import uk.ac.starlink.ast.AstException;
import uk.ac.starlink.ast.AstObject;
import uk.ac.starlink.ast.Grf;
import uk.ac.starlink.ast.Grf3D;

/**
 * A {@link Grf3D} that draws nothing and writes one line of text for each drawing call, describing
 * it.
 *
 * <p>It measures text in the text's own plane, with characters 4 mm high at a text size of 1, each
 * 0.6 times its height wide, and turns lengths into graphics coordinates by a scale in millimetres
 * for each unit, 200 unless {@link #setScale} changes it. Its log is line for line what the C
 * library's logging module ({@code grf3d_log.c}) writes for the same calls, which makes it suited to
 * testing a {@code Plot3D}. Text is measured in characters, so an accented letter is as wide as any
 * other, where C counts the bytes of its UTF-8.
 *
 * <p>Nothing is drawn onto a screen, so {@link #paint} and {@link #clear} do nothing, as C's module
 * has neither. {@link #flush} logs {@code G3DFlush} and flushes the log if it can be flushed. A
 * failure to write is an {@link AstException} with status {@code AST__GRFER}.
 *
 * <p>Ported from the call log of C {@code grf3d_log.c}, with Rust {@code grf/log3d.rs}. The SVG
 * drawing C's module can write as well is not made here.
 */
public final class LogGrf3D implements Grf3D, Closeable {

    /** The scale of an object that has not been given one, in mm for each unit of graphics coordinates. */
    private static final double DEFAULT_MM_PER_WORLD = 200.0;

    private final Appendable out;

    /** The attributes by attribute then primitive, each starting at 1. */
    private final double[][] values = new double[Grf.GRF__COLOUR + 1][3];

    private double mmPerWorld = DEFAULT_MM_PER_WORLD;

    /**
     * Constructs an object that writes its log to {@code out}, with every attribute of every primitive
     * 1 and a scale of 200 mm for each unit.
     *
     * @param out where the log goes
     */
    public LogGrf3D(Appendable out) {
        this.out = out;
        for (double[] row : values) {
            Arrays.fill(row, 1.0);
        }
    }

    /**
     * Sets the scale by which text is measured (C's {@code astGrf3DLogSetScale}).
     *
     * @param mmPerWorld the millimetres in one unit of graphics coordinates
     */
    public void setScale(double mmPerWorld) {
        this.mmPerWorld = mmPerWorld;
    }

    /**
     * Returns the scale by which text is measured.
     *
     * @return the millimetres in one unit of graphics coordinates
     */
    public double getScale() {
        return mmPerWorld;
    }

    private void write(String line) {
        try {
            out.append(line);
        } catch (IOException e) {
            throw LogGrf.writeFailed(e);
        }
    }

    private void flushOut() {
        if (out instanceof Flushable) {
            try {
                ((Flushable) out).flush();
            } catch (IOException e) {
                throw LogGrf.writeFailed(e);
            }
        }
    }

    private static String triple(float x, float y, float z) {
        return "(" + GrfPage.fixed(3, x) + "," + GrfPage.fixed(3, y) + "," + GrfPage.fixed(3, z) + ")";
    }

    private static String triple(float[] v) {
        return triple(v[0], v[1], v[2]);
    }

    /** C's {@code LogPoints}: each point after a space. */
    private static String points(int n, float[] x, float[] y, float[] z) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < n; i++) {
            s.append(' ').append(triple(x[i], y[i], z[i]));
        }
        return s.toString();
    }

    /** The check of the point count of {@code line} and {@code mark}. */
    static void checkPoints(String caller, int n, float[] x, float[] y, float[] z) {
        int nx = x == null ? 0 : x.length;
        int ny = y == null ? 0 : y.length;
        int nz = z == null ? 0 : z.length;
        if (n < 0 || nx < n || ny < n || nz < n) {
            throw new AstException(
                    caller + ": " + n + " points were given with " + nx + " x values, " + ny + " y values and " + nz
                            + " z values.",
                    AstException.AST__GRFER);
        }
    }

    /** The character height in mm at the current text size, a size at or below zero counting as 1. */
    private double chrHtMm() {
        double size = values[Grf.GRF__SIZE][Grf.GRF__TEXT];
        return GrfPage.DEFAULT_CHR_HT * (size <= 0.0 ? 1.0 : size);
    }

    /** Flushes the log if it can be flushed; it is left open. */
    @Override
    public void close() {
        flushOut();
    }

    @Override
    public void paint(Graphics g) {
        // Nothing is drawn onto a screen.
    }

    @Override
    public void clear() {
        // C's logging module has no clear.
    }

    @Override
    public void flush() {
        write("G3DFlush\n");
        flushOut();
    }

    /** As C's {@code astG3DLine}, every call is logged, even one without points. */
    @Override
    public void line(int n, float[] x, float[] y, float[] z) {
        checkPoints("astG3DLine", n, x, y, z);
        write("G3DLine n=" + n + points(n, x, y, z) + "\n");
    }

    @Override
    public void mark(int n, float[] x, float[] y, float[] z, int type, float[] norm) {
        checkPoints("astG3DMark", n, x, y, z);
        write("G3DMark type=" + type + " norm=" + triple(norm) + " n=" + n + points(n, x, y, z) + "\n");
    }

    @Override
    public void text(String text, float[] ref, String just, float[] up, float[] norm) {
        write("G3DText \"" + (text == null ? "" : text) + "\" ref=" + triple(ref) + " just=" + GrfPage.justCodes(just)
                + " up=" + triple(up) + " norm=" + triple(norm) + "\n");
    }

    @Override
    public float[][] txExt(String text, float[] ref, String just, float[] up, float[] norm) {
        String t = text == null ? "" : text;
        float[][] box;
        if (t.isEmpty()) {
            box = new float[][] {new float[4], new float[4], new float[4], new float[3]};
        } else {
            float[][] axes = TextPlane.axes("astG3DTxExt", up, norm);
            double chrHt = chrHtMm();
            float above = (float) (1.0 * chrHt);
            float below = (float) (0.2 * chrHt);
            float width = (float) (t.codePointCount(0, t.length()) * chrHt * 0.6) + 0.2f * above;
            box = TextPlane.box(ref, just, axes, width, above, below, (float) (1.0 / mmPerWorld));
        }
        write("G3DTxExt \"" + t + "\" ref=" + triple(ref) + " just=" + GrfPage.justCodes(just) + " box="
                + corner(box, 0) + "-" + corner(box, 1) + "-" + corner(box, 2) + "-" + corner(box, 3) + " bl="
                + triple(box[3]) + "\n");
        return box;
    }

    private static String corner(float[][] box, int i) {
        return triple(box[0][i], box[1][i], box[2][i]);
    }

    @Override
    public float qch() {
        float ch = (float) (chrHtMm() / mmPerWorld);
        write("G3DQch ch=" + GrfPage.fixed(6, ch) + "\n");
        return ch;
    }

    /** As C's {@code astG3DAttr}, an attribute is logged only when it is set. */
    @Override
    public double attr(int attr, double value, int prim) {
        if (attr < Grf.GRF__STYLE || attr > Grf.GRF__COLOUR) {
            throw new AstException(
                    "astG3DAttr: Unknown graphics attribute '" + attr + "' requested.", AstException.AST__GRFER);
        }
        int p = GrfPage.primIndex(prim);
        double old = values[attr][p];
        if (value != AstObject.AST__BAD) {
            values[attr][p] = value;
            String[] names = {"STYLE", "WIDTH", "SIZE", "FONT", "COLOUR"};
            String[] prims = {"TEXT", "LINE", "MARK"};
            write("G3DAttr " + names[attr] + "=" + GrfPage.fixed(4, value) + " prim=" + prims[p] + "\n");
        }
        return old;
    }

    /** No capability is supported, as in C. */
    @Override
    public int cap(int cap, int value) {
        return 0;
    }
}
