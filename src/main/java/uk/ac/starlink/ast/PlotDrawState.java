package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * What a Plot remembers while it draws, which C keeps in thread-static globals and in the Plot
 * itself: the cached character heights and axis scales, the polyline buffer, the bounding boxes of
 * what is drawn, the nesting of attribute saves, the description of the last curve and the text
 * attributes pushed by an escape sequence.
 *
 * <p>C's globals are shared by every Plot of a thread; these belong to one Plot, so a bounding box
 * is that of the last drawing on the same Plot, and a drawing method called from inside another
 * (Grid calls Border) shares them as in C.
 *
 * <p>Ported from Rust {@code plot/draw.rs} ({@code DrawState}).
 */
final class PlotDrawState {

    /** A growable list of floats. */
    static final class FloatList {
        private float[] data = new float[16];
        private int count;

        void add(float v) {
            if (count == data.length) {
                data = Arrays.copyOf(data, 2 * count);
            }
            data[count++] = v;
        }

        int size() {
            return count;
        }

        boolean isEmpty() {
            return count == 0;
        }

        float get(int i) {
            return data[i];
        }

        float last() {
            return data[count - 1];
        }

        /** Removes the two elements at {@code at} and {@code at + 1}. */
        void removePair(int at) {
            System.arraycopy(data, at + 2, data, at, count - at - 2);
            count -= 2;
        }

        void clear() {
            count = 0;
        }

        float[] toArray() {
            return Arrays.copyOf(data, count);
        }

        FloatList copy() {
            FloatList c = new FloatList();
            c.data = data.clone();
            c.count = count;
            return c;
        }
    }

    /** The graphics coordinates at which the tick marks of a grid start, for each axis. */
    static final class DrawnTicks {
        /** The x and y of each tick in turn, for the minor and the major ticks of each axis. */
        private final double[][] xy = new double[4][16];

        private final int[] count = new int[4];

        /** Records a tick of the 0-based {@code axis}. */
        void add(int axis, boolean major, double x, double y) {
            int k = 2 * axis + (major ? 1 : 0);
            if (count[k] == xy[k].length) {
                xy[k] = Arrays.copyOf(xy[k], 2 * count[k]);
            }
            xy[k][count[k]++] = x;
            xy[k][count[k]++] = y;
        }

        /** The major or minor ticks of the 0-based {@code axis}, as {@code {x, y}}. */
        double[][] get(int axis, boolean major) {
            int k = 2 * axis + (major ? 1 : 0);
            int n = count[k] / 2;
            double[][] out = new double[2][n];
            for (int i = 0; i < n; i++) {
                out[0][i] = xy[k][2 * i];
                out[1][i] = xy[k][2 * i + 1];
            }
            return out;
        }

        void clear() {
            Arrays.fill(count, 0);
        }

        DrawnTicks copy() {
            DrawnTicks c = new DrawnTicks();
            for (int k = 0; k < 4; k++) {
                c.xy[k] = xy[k].clone();
                c.count[k] = count[k];
            }
            return c;
        }
    }

    /** C's {@code AstGat}: the text attributes a {@code %-} escape sequence pushed. */
    static final class Gat {
        final float rise;
        final double size;
        final double width;
        final double font;
        final double style;
        final double col;

        Gat(float rise, double size, double width, double font, double style, double col) {
            this.rise = rise;
            this.size = size;
            this.width = width;
            this.font = font;
            this.style = style;
            this.col = col;
        }
    }

    /** The character heights Grf_chh and Grf_chv; AST__BAD when not cached. */
    double chh = AstObject.AST__BAD;

    double chv = AstObject.AST__BAD;

    /** The axis scales Grf_alpha and Grf_beta; zero when not cached. */
    float alpha;

    float beta;

    /** The bounding box of what a grid draws (Box_lbnd, Box_ubnd), which starts at FLT_MAX and FLT_MIN. */
    final float[] boxLbnd = {Float.MAX_VALUE, Float.MAX_VALUE};

    final float[] boxUbnd = {Float.MIN_NORMAL, Float.MIN_NORMAL};

    /** The bounding box of what the last drawing method drew (Boxp_lbnd, Boxp_ubnd, Boxp_freeze). */
    final float[] boxpLbnd = {Float.MAX_VALUE, Float.MAX_VALUE};

    final float[] boxpUbnd = {Float.MIN_NORMAL, Float.MIN_NORMAL};

    boolean boxpFreeze;

    /** The polyline being built (Poly_x, Poly_y) and those finished (Poly_xp, Poly_yp). */
    FloatList polyX = new FloatList();

    FloatList polyY = new FloatList();

    /** Each finished polyline, as {@code {x, y}}. */
    List<float[][]> polys = new ArrayList<>();

    /** How many {@code grfAttrs} calls are open, and the values the outermost one saved. */
    int grfattrsNesting;

    final double[] grfattrsSaved = new double[5];

    final boolean[] grfattrsHave = new boolean[5];

    /** The description of the last curve drawn (Curve_data). */
    PlotCurves.CurveData curveData = new PlotCurves.CurveData();

    /** The position of the last {@code %h} escape sequence (the Plot's hmarkx and hmarky). */
    float hmarkX = Float.MAX_VALUE;

    float hmarkY = Float.MAX_VALUE;

    /** The text attributes pushed by {@code %-} escape sequences (the Plot's gat and ngat). */
    List<Gat> gat = new ArrayList<>();

    /** The tick marks the last grid drew (the Plot's majtickgx, mintickgx and so on), which a Plot3D reads. */
    DrawnTicks ticks = new DrawnTicks();

    /** The name of the drawing method in progress, for the messages of errors in graphics calls. */
    String method = "astPlot";

    /**
     * Starts a drawing method: the nesting of attribute saves and the polyline buffer start empty,
     * as a drawing method that stopped on an error may have left them.
     *
     * @param name the name of the method, for the messages of errors in graphics calls
     */
    void begin(String name) {
        method = name;
        grfattrsNesting = 0;
        polyX.clear();
        polyY.clear();
        polys.clear();
    }

    /** A copy for a copied Plot: C's {@code Copy} starts the copy with no pushed text attributes. */
    PlotDrawState copy() {
        PlotDrawState c = new PlotDrawState();
        c.chh = chh;
        c.chv = chv;
        c.alpha = alpha;
        c.beta = beta;
        System.arraycopy(boxLbnd, 0, c.boxLbnd, 0, 2);
        System.arraycopy(boxUbnd, 0, c.boxUbnd, 0, 2);
        System.arraycopy(boxpLbnd, 0, c.boxpLbnd, 0, 2);
        System.arraycopy(boxpUbnd, 0, c.boxpUbnd, 0, 2);
        c.boxpFreeze = boxpFreeze;
        c.polyX = polyX.copy();
        c.polyY = polyY.copy();
        c.polys = new ArrayList<>(polys);
        c.grfattrsNesting = grfattrsNesting;
        System.arraycopy(grfattrsSaved, 0, c.grfattrsSaved, 0, 5);
        System.arraycopy(grfattrsHave, 0, c.grfattrsHave, 0, 5);
        c.curveData = curveData.copy();
        c.hmarkX = hmarkX;
        c.hmarkY = hmarkY;
        c.ticks = ticks.copy();
        c.method = method;
        return c;
    }
}
