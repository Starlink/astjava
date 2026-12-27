package uk.ac.starlink.ast.demo;

import java.awt.Graphics;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.List;
import uk.ac.starlink.ast.AstObject;
import uk.ac.starlink.ast.Grf;

/** A Grf that keeps the lines and markers a Plot draws as shapes, in graphics coordinates. */
final class PathGrf implements Grf {

    private final Path2D.Double lines = new Path2D.Double();
    private final List<Point2D> marks = new ArrayList<>();

    /** The lines drawn. */
    Path2D.Double lines() {
        return lines;
    }

    /** The places of the markers drawn. */
    List<Point2D> marks() {
        return marks;
    }

    @Override
    public void line(int n, float[] x, float[] y) {
        for (int i = 0; i < n; i++) {
            if (i == 0) {
                lines.moveTo(x[i], y[i]);
            } else {
                lines.lineTo(x[i], y[i]);
            }
        }
    }

    @Override
    public void mark(int n, float[] x, float[] y, int type) {
        for (int i = 0; i < n; i++) {
            marks.add(new Point2D.Double(x[i], y[i]));
        }
    }

    @Override
    public void paint(Graphics g2) {
        // The shapes are painted by who asks for them.
    }

    @Override
    public void clear() {
        lines.reset();
        marks.clear();
    }

    @Override
    public void flush() {
        // Nothing is held back.
    }

    @Override
    public void text(String text, float x, float y, String just, float upx, float upy) {
        // Only lines and markers are kept.
    }

    @Override
    public double attr(int attr, double value, int prim) {
        return AstObject.AST__BAD;
    }

    @Override
    public float[] qch() {
        return new float[] {1.0f, 1.0f};
    }

    @Override
    public float[][] txExt(String text, float x, float y, String just, float upx, float upy) {
        return new float[][] {{x, x, x, x}, {y, y, y, y}};
    }

    @Override
    public float[] scales() {
        return new float[] {1.0f, 1.0f};
    }

    @Override
    public int cap(int cap, int value) {
        return cap == GRF__SCALES ? 1 : 0;
    }
}
