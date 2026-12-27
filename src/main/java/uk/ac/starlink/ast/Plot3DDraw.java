package uk.ac.starlink.ast;

import java.util.Arrays;
import java.util.Locale;
import uk.ac.starlink.ast.PlotAttrs.AxisAttr;
import uk.ac.starlink.ast.PlotAttrs.Scalar;

/**
 * What a Plot3D draws: a grid and a border, each by its three Plots, and text and markers by itself.
 *
 * <p>Ported from C {@code plot3d.c} ({@code Grid}, {@code GridExterior}, {@code TicksOnEdge}, {@code
 * ExtendTicks}, {@code Border}, {@code Text} and {@code Mark}) with Rust {@code plot3d/draw.rs}.
 */
// The methods of a Grf3D may throw any Exception.
@SuppressWarnings("PMD.AvoidCatchingGenericException")
final class Plot3DDraw {

    private static final double BAD = AstObject.AST__BAD;

    private Plot3DDraw() {}

    // ------------------------------------------------------------------
    // The grid
    // ------------------------------------------------------------------

    /**
     * C's {@code Grid}: the base Plot draws its grid first, and each of the others then draws its own
     * with ticks at the positions of those along the edge it shares with the base Plot.
     *
     * @param ink whether anything is drawn; without it the grid is only worked out
     */
    static void grid(Plot3D p, boolean ink) {
        int base = p.baseplot();
        gridExterior(p, base, ink);

        // The Plot that shares the base Plot's first graphics axis, which of its axes that is, and the
        // base Plot's level on the third graphics axis.
        int second;
        int gaxis;
        int constant;
        // The same for the one that shares the base Plot's second graphics axis.
        int third;
        int thirdGaxis;
        switch (base) {
            case Plot3D.XY:
                second = Plot3D.XZ;
                gaxis = 0;
                constant = 2;
                third = Plot3D.YZ;
                thirdGaxis = 0;
                break;
            case Plot3D.XZ:
                second = Plot3D.XY;
                gaxis = 0;
                constant = 1;
                third = Plot3D.YZ;
                thirdGaxis = 1;
                break;
            case Plot3D.YZ:
                second = Plot3D.XY;
                gaxis = 1;
                constant = 0;
                third = Plot3D.XZ;
                thirdGaxis = 1;
                break;
            default:
                throw Plot3D.badPlane(base);
        }
        boolean upper = (p.faceCorner() & (1 << constant)) != 0;
        double level = p.graphicsBox()[constant + (upper ? 3 : 0)];
        int waxis = labelledOnX(p.plane(base));
        neighbourGrid(p, ink, second, gaxis, waxis, 1, level);
        neighbourGrid(p, ink, third, thirdGaxis, 1 - waxis, 0, level);
    }

    /**
     * C's {@code GridExterior}: draws the grid of one of the three Plots, labelled round its edges
     * unless ForceExterior is set in the Plot3D or Labelling asks for labels inside. The Plot's own
     * ForceExterior is as it was afterwards, also after an error.
     */
    private static void gridExterior(Plot3D p, int plane, boolean ink) {
        Plot plot = p.plane(plane);
        boolean forced = !p.testScalar(Scalar.FORCEEXTERIOR) && plot.scalar(Scalar.LABELLING) == 0;
        boolean wasSet = plot.testScalar(Scalar.FORCEEXTERIOR);
        double old = plot.scalar(Scalar.FORCEEXTERIOR);
        if (forced) {
            plot.setScalar(Scalar.FORCEEXTERIOR, 1);
        }
        try {
            plot.drawGrid(ink && !plot.invisible());
        } finally {
            if (forced) {
                if (wasSet) {
                    plot.setScalar(Scalar.FORCEEXTERIOR, old);
                } else {
                    plot.clearScalar(Scalar.FORCEEXTERIOR);
                }
            }
        }
    }

    /** Which axis, 0 or 1, of a Plot's current Frame is labelled along its first graphics axis. */
    private static int labelledOnX(Plot plot) {
        int edge = plot.testAxisValue(AxisAttr.EDGE, 1)
                ? (int) plot.axisValue(AxisAttr.EDGE, 1)
                : plot.usedValues().edge[0];
        return Plot3D.topOrBottom(edge) ? 0 : 1;
    }

    /**
     * Draws the grid of a Plot that shares one graphics axis with the base Plot, with the ticks the base
     * Plot drew along the edge they share. The Plot chooses its own ticks if those of the base Plot are
     * not on that edge, or if there are no minor ones.
     *
     * @param plane the Plot to draw
     * @param gaxis the graphics axis of that Plot, 0 or 1, that is along the edge
     * @param baseWaxis the axis of the base Plot's current Frame whose ticks are along the edge
     * @param edgeAxis the graphics axis of the base Plot, 0 or 1, that is constant along the edge
     * @param level the base Plot's level on the graphics axis it does not have
     */
    private static void neighbourGrid(
            Plot3D p, boolean ink, int plane, int gaxis, int baseWaxis, int edgeAxis, double level) {
        Plot base = p.plane(p.baseplot());
        Plot plot = p.plane(plane);
        double[][] major = base.draw.ticks.get(baseWaxis, true);
        major = major[0].length > 0 && ticksOnEdge(major[edgeAxis]) ? extendTicks(base, major) : null;
        double[][] minor = base.draw.ticks.get(baseWaxis, false);
        boolean handOn = major != null && minor[0].length > 0;
        double[] wmajor = null;
        double[] wminor = null;
        if (handOn) {
            wmajor = worldTicks(plot, major[1 - edgeAxis], gaxis, level);
            wminor = worldTicks(plot, minor[1 - edgeAxis], gaxis, level);
        }
        int waxis = labelledOnX(plot);
        if (gaxis == 1) {
            waxis = 1 - waxis;
        }
        if (handOn) {
            Arrays.sort(wmajor);
            Arrays.sort(wminor);
            plot.majorTicks[waxis] = wmajor;
            plot.minorTicks[waxis] = wminor;
        }
        try {
            gridExterior(p, plane, ink);
        } finally {
            plot.majorTicks[waxis] = new double[0];
            plot.minorTicks[waxis] = new double[0];
        }
    }

    /**
     * The values, on axis {@code gaxis} of a Plot's current Frame, of positions along its graphics axis
     * {@code gaxis} that are at {@code level} on the other.
     */
    private static double[] worldTicks(Plot plot, double[] along, int gaxis, double level) {
        int n = along.length;
        double[] across = new double[n];
        Arrays.fill(across, level);
        double[][] in = gaxis == 0 ? new double[][] {along, across} : new double[][] {across, along};
        double[][] out = new double[plot.getNout()][n];
        plot.transformInto(in, n, true, out);
        return out[gaxis];
    }

    /** C's {@code TicksOnEdge}: whether the good values of {@code v} are all the same. */
    private static boolean ticksOnEdge(double[] v) {
        double first = BAD;
        for (double x : v) {
            if (x != BAD) {
                if (first == BAD) {
                    first = x;
                } else if (Math.abs(x - first) > 1.0E-6 * (1.0 + Math.abs(first))) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * C's {@code ExtendTicks}: adds a tick before the first and one after the last, each outside the
     * plotting area, so that the curves drawn from them span the whole of the next Plot.
     */
    private static double[][] extendTicks(Plot plot, double[][] ticks) {
        double[] range = new double[2];
        AstException err = null;
        for (int axis = 0; axis < 2; axis++) {
            double lo = Double.MAX_VALUE;
            double hi = -Double.MAX_VALUE;
            for (double v : ticks[axis]) {
                if (v != BAD) {
                    lo = Math.min(lo, v);
                    hi = Math.max(hi, v);
                }
            }
            if (lo == Double.MAX_VALUE) {
                String cause = " (internal AST prgramming error)."; // codespell:ignore
                String text = "ExtendTicks{Plot3D): no good ticks on axis " + axis + cause;
                err = err == null
                        ? Ast.err(AstException.AST__INTER, text)
                        : Ast.reportAfter(err, AstException.AST__INTER, text);
            } else {
                range[axis] = hi - lo;
            }
        }
        if (err != null) {
            throw err;
        }
        int axis = range[0] > range[1] ? 0 : 1;
        double lo = axis == 0 ? plot.xlo : plot.ylo;
        double hi = axis == 0 ? plot.xhi : plot.yhi;
        double delta = 0.2 * (hi - lo);
        int n = ticks[0].length;
        // C reads past the end of a single tick to find which way the ticks go; one is taken as going up.
        boolean up = n < 2 || ticks[axis][0] < ticks[axis][1];
        double[][] out = new double[2][n + 2];
        for (int i = 0; i < 2; i++) {
            System.arraycopy(ticks[i], 0, out[i], 1, n);
        }
        out[axis][0] = up ? lo - delta : hi + delta;
        out[axis][n + 1] = up ? hi + delta : lo - delta;
        out[1 - axis][0] = ticks[1 - axis][0];
        out[1 - axis][n + 1] = ticks[1 - axis][n - 1];
        return out;
    }

    // ------------------------------------------------------------------
    // The border
    // ------------------------------------------------------------------

    private static AstException axesError(Plot3D p, String method, int naxes, String which) {
        return Ast.err(
                AstException.AST__NAXIN,
                method + "(" + p.astClass() + "): Number of axes (" + naxes + ") in the " + which
                        + " Frame of the supplied " + p.astClass() + " is invalid - this number should be 3.");
    }

    private static void checkBase3D(Plot3D p, String method) {
        if (p.getNin() != 3) {
            throw axesError(p, method, p.getNin(), "base");
        }
    }

    /**
     * C's {@code Border}: draws the borders of the three Plots and, if none of them met invalid
     * coordinates, the other three edges of the box.
     *
     * @return whether any invalid coordinates were found
     */
    static boolean border(Plot3D p) {
        checkBase3D(p, "astBorder");
        if (p.getNout() != 3) {
            throw axesError(p, "astBorder", p.getNout(), "current");
        }
        boolean invalid = p.plane(Plot3D.XY).drawBorder();
        invalid |= p.plane(Plot3D.XZ).drawBorder();
        invalid |= p.plane(Plot3D.YZ).drawBorder();
        if (invalid) {
            return true;
        }
        // The edges meet at the corner opposite the root corner.
        int corner = p.faceCorner();
        double[] box = p.graphicsBox();
        float[] from = new float[3];
        float[] to = new float[3];
        for (int i = 0; i < 3; i++) {
            boolean upper = (corner & (1 << i)) != 0;
            from[i] = (float) box[upper ? i : i + 3];
            to[i] = (float) box[upper ? i + 3 : i];
        }
        PlotGrfAttrs.grfAttrs(p, PlotElement.BORDER, true, Grf.GRF__LINE);
        try {
            for (int i = 0; i < 3; i++) {
                float[][] line = {{from[0], from[0]}, {from[1], from[1]}, {from[2], from[2]}};
                line[i][1] = to[i];
                line(p, line);
            }
        } finally {
            PlotGrfAttrs.grfAttrs(p, PlotElement.BORDER, false, Grf.GRF__LINE);
        }
        return false;
    }

    private static void line(Plot3D p, float[][] xyz) {
        try {
            p.getGrf3D().line(2, xyz[0], xyz[1], xyz[2]);
        } catch (Exception e) {
            throw p.grfError("astG3DLine", "astBorder", e);
        }
    }

    // ------------------------------------------------------------------
    // Text and markers
    // ------------------------------------------------------------------

    /** The Norm attribute as a vector, which must not have zero length. */
    private static float[] norm(Plot3D p, String method) {
        float[] norm = {(float) p.getNorm(1), (float) p.getNorm(2), (float) p.getNorm(3)};
        if (norm[0] == 0f && norm[1] == 0f && norm[2] == 0f) {
            throw Ast.err(
                    AstException.AST__ATTIN,
                    method + "(" + p.astClass() + "): The vector specified by the Norm attribute has zero length.");
        }
        return norm;
    }

    /** The graphics positions of {@code n} positions in the current Frame. */
    private static double[][] toGraphics(Plot3D p, double[][] in, int n) {
        double[][] out = new double[3][n];
        p.transformInto(in, n, false, out);
        return out;
    }

    private static boolean isGood(double[][] pos, int i) {
        return pos[0][i] != BAD && pos[1][i] != BAD && pos[2][i] != BAD;
    }

    /** C's {@code Text}. Escape sequences in the text are not interpreted. */
    static void text(Plot3D p, String text, double[] pos, float[] up, String just) {
        String method = "astText";
        checkBase3D(p, method);
        int ncoord = p.getNout();
        if (pos.length < ncoord) {
            throw new IllegalArgumentException("pos must have " + ncoord + " elements");
        }
        PlotGrfAttrs.grfAttrs(p, PlotElement.STRINGS, true, Grf.GRF__TEXT);
        try {
            double[][] in = new double[ncoord][];
            for (int i = 0; i < ncoord; i++) {
                in[i] = new double[] {pos[i]};
            }
            double[][] at = toGraphics(p, in, 1);
            if (isGood(at, 0)) {
                float[] ref = {(float) at[0][0], (float) at[1][0], (float) at[2][0]};
                float[] norm = norm(p, method);
                String shown = text.substring(0, PlotText.chrLen(text));
                String code = just.substring(0, Math.min(2, just.length())).toUpperCase(Locale.ROOT);
                write(p, shown, ref, code, Arrays.copyOf(up, 3), norm);
            }
        } finally {
            PlotGrfAttrs.grfAttrs(p, PlotElement.STRINGS, false, Grf.GRF__TEXT);
        }
    }

    private static void write(Plot3D p, String text, float[] ref, String just, float[] up, float[] norm) {
        try {
            p.getGrf3D().text(text, ref, just, up, norm);
        } catch (Exception e) {
            throw p.grfError("astG3DText", "astText", e);
        }
    }

    /** C's {@code Mark}: positions that are bad, or have no graphics position, are left out. */
    static void mark(Plot3D p, int nmark, double[][] in, int type) {
        String method = "astMark";
        checkBase3D(p, method);
        PlotGrfAttrs.grfAttrs(p, PlotElement.MARKERS, true, Grf.GRF__MARK);
        try {
            double[][] at = toGraphics(p, in, nmark);
            float[][] good = new float[3][nmark];
            int n = 0;
            for (int i = 0; i < nmark; i++) {
                if (isGood(at, i)) {
                    for (int k = 0; k < 3; k++) {
                        good[k][n] = (float) at[k][i];
                    }
                    n++;
                }
            }
            markers(p, n, good, type, norm(p, method));
        } finally {
            PlotGrfAttrs.grfAttrs(p, PlotElement.MARKERS, false, Grf.GRF__MARK);
        }
    }

    private static void markers(Plot3D p, int n, float[][] at, int type, float[] norm) {
        try {
            p.getGrf3D().mark(n, at[0], at[1], at[2], type, norm);
        } catch (Exception e) {
            throw p.grfError("astG3DMark", "astMark", e);
        }
    }
}
