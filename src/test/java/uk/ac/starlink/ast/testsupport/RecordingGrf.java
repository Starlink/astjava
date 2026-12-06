package uk.ac.starlink.ast.testsupport;

import java.awt.Graphics;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import uk.ac.starlink.ast.Grf;
import uk.ac.starlink.ast.grf.LogGrf;

/**
 * A Grf that keeps the vertices of every polyline drawn, as a Line function registered with C's
 * {@code astGrfSet} receives them, and otherwise does what a {@link LogGrf} does. It can be told
 * to fail every polyline after a given number.
 */
// The methods of Grf are declared to throw Exception, so a Grf that fails throws one.
@SuppressWarnings("PMD.AvoidThrowingRawExceptionTypes")
public final class RecordingGrf implements Grf {

    private final LogGrf inner = new LogGrf(new StringWriter());

    /** Each polyline's vertices in graphics coordinates, as {@code {x, y}} arrays, in drawing order. */
    private final List<double[][]> drawn = new ArrayList<>();

    private int linesLeft = Integer.MAX_VALUE;

    /** A recording backend that never fails. */
    public RecordingGrf() {}

    /** A recording backend that reports a failure from its {@code linesLeft}th polyline on. */
    public RecordingGrf(int linesLeft) {
        this.linesLeft = linesLeft;
    }

    /** The polylines drawn so far. */
    public List<double[][]> polylines() {
        return drawn;
    }

    @Override
    public void paint(Graphics g2) {
        inner.paint(g2);
    }

    @Override
    public void clear() {
        inner.clear();
    }

    @Override
    public void flush() {
        inner.flush();
    }

    @Override
    public void line(int n, float[] x, float[] y) throws Exception {
        if (linesLeft == 0) {
            throw new Exception("line fails");
        }
        linesLeft--;
        double[][] poly = new double[2][n];
        for (int i = 0; i < n; i++) {
            poly[0][i] = x[i];
            poly[1][i] = y[i];
        }
        drawn.add(poly);
        inner.line(n, x, y);
    }

    @Override
    public void mark(int n, float[] x, float[] y, int type) {
        inner.mark(n, x, y, type);
    }

    @Override
    public void text(String text, float x, float y, String just, float upx, float upy) {
        inner.text(text, x, y, just, upx, upy);
    }

    @Override
    public double attr(int attr, double value, int prim) {
        return inner.attr(attr, value, prim);
    }

    @Override
    public float[] qch() {
        return inner.qch();
    }

    @Override
    public float[][] txExt(String text, float x, float y, String just, float upx, float upy) {
        return inner.txExt(text, x, y, just, upx, upy);
    }

    @Override
    public float[] scales() {
        return inner.scales();
    }

    @Override
    public int cap(int cap, int value) {
        return inner.cap(cap, value);
    }
}
