package uk.ac.starlink.ast;

import java.awt.Graphics;
import java.awt.geom.Rectangle2D;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.ObjIntConsumer;
import uk.ac.starlink.ast.PlotAttrs.AxisAttr;
import uk.ac.starlink.ast.PlotAttrs.Scalar;
import uk.ac.starlink.ast.PlotAttrs.StyleAttr;
import uk.ac.starlink.ast.grf.DefaultGrf3D;

/**
 * A Plot that draws annotated coordinate grids in a 3-dimensional graphics space.
 *
 * <p>A Plot3D joins a 3-D graphics coordinate system, in which a {@link Grf3D} draws, to the
 * coordinate systems of a Frame or FrameSet with three axes. As a FrameSet its base Frame is a 3-D
 * Frame with the Domain {@code GRAPHICS}, mapped onto a box in the base Frame of the Frame or
 * FrameSet it was made from, and its current Frame is that FrameSet's current Frame. Unlike a Plot,
 * it does not normalise the positions it transforms.
 *
 * <p>The grid is drawn on three faces of the graphics box that meet at one of its corners, the one
 * the RootCorner attribute names. Each is drawn by a 2-dimensional Plot the Plot3D holds, of the X
 * and Y, X and Z or Y and Z graphics axes. For that, two of the three world axes must depend on two
 * axes of the base Frame alone, and the third on the other one alone.
 *
 * <p>The attributes of a Plot are those of a Plot3D, and those of a single axis can be given for
 * axes 1 to 3. Setting one sets it in the Plots that draw the axis.
 *
 * <p>A copy of a Plot3D ({@link #copy}) draws through the same Grf3D as the original.
 *
 * <p>These methods of a Plot cannot be used with a Plot3D, and throw an {@link AstException}:
 * {@code bBuf}, {@code boundingBox}, {@code clip}, {@code curve}, {@code eBuf}, {@code genCurve},
 * {@code getGrf}, {@code gridLine}, {@code polyCurve} and {@code setGrf}.
 *
 * <p>Some of what is drawn is as the C library draws it, though it may surprise. With some root
 * corners the text label of an axis on a face is on the plot's side of its reference point and lies
 * over the numerical labels. An attribute whose default is worked out as a grid is drawn, such as
 * {@code Gap(1)} or {@code Edge(1)}, has no useful value as long as it is not set; with a plane's
 * suffix, as in {@code Gap_XY(1)}, it does. A dump keeps what is set for one plane, but when it is
 * read an attribute that is set for the Plot3D as a whole is set again for all three.
 *
 * <p>Ported from C {@code plot3d.c} with Rust {@code plot3d/}.
 */
public class Plot3D extends Plot {

    /** The Plot of the X and Y graphics axes, as C numbers the planes. */
    static final int XY = 1;

    /** The Plot of the X and Z graphics axes. */
    static final int XZ = 2;

    /** The Plot of the Y and Z graphics axes. */
    static final int YZ = 3;

    /** The codes of the edges of a Plot. */
    private static final int LEFT = 0;

    private static final int TOP = 1;
    private static final int RIGHT = 2;
    private static final int BOTTOM = 3;

    /** The names of the corners: bits 0, 1 and 2 of the index are set for the upper limit of X, Y and Z. */
    private static final String[] CORNERS = {"LLL", "ULL", "LUL", "UUL", "LLU", "ULU", "LUU", "UUU"};

    private Grf3D grf3d;

    /** The graphics box as given: x1, y1, z1, x2, y2, z2. */
    private double[] gbox;

    /** The three Plots, at {@code plane - 1}; null until they have been made. */
    private Plot[] planes;

    /** The index of the Frame whose axes the graphics axes are mapped onto linearly. */
    private int pixIndex;

    /** The Plot that spans the pair of world axes that depend on each other. */
    private int basePlane;

    /**
     * The two Plots that show each world axis, {@code [k][axis]}: the first labels it. As C does, 0
     * stands for none.
     */
    private int[][] axisPlot = new int[2][3];

    /** Which axis, 0 or 1, of each of those Plots shows it. */
    private int[][] axisIndex = new int[2][3];

    /** The Norm attribute on each axis; {@code AST__BAD} where it is not set. */
    private double[] norm = {AST__BAD, AST__BAD, AST__BAD};

    /** The RootCorner attribute, an index in {@link #CORNERS}; -1 if it is not set. */
    private int cornerSet = -1;

    /** The corner the three Plots are being moved to, or -1. */
    private int movingTo = -1;

    /**
     * Creates a Plot3D as C's {@code astPlot3D} does, from two corners of the graphics box. It
     * draws through its own Grf3D until {@link #setGrf3D} gives it another.
     *
     * @param frame the Frame describing the physical coordinate system in which to plot; a FrameSet
     *     may be given, in which case its current Frame defines the physical coordinate system and
     *     its base Frame is mapped onto graphics coordinates; a base Frame with more than three
     *     axes is reduced to its first three; null gives a default 3-dimensional Frame
     * @param graphbox the plotting volume in graphics coordinates, {@code {x1, y1, z1, x2, y2,
     *     z2}}, two opposite corners of a box
     * @param basebox the coordinates {@code {x1, y1, z1, x2, y2, z2}} that the two corners have in
     *     the base Frame of {@code frame}, so that the graphics box maps linearly onto that box
     * @throws IllegalArgumentException if a box has fewer than six elements
     * @throws AstException with status {@code AST__NAXIN} if the base Frame has fewer than three
     *     axes, {@code AST__BADBX} if the graphics box has no extent on an axis or a corner of
     *     either box is bad or not finite, or {@code AST__3DFSET} if no two world axes and a third
     *     each depend on axes of the base Frame of their own
     */
    public Plot3D(Frame frame, float[] graphbox, double[] basebox) {
        this(frame, graphbox, basebox, new DefaultGrf3D());
    }

    /**
     * Creates a Plot3D that draws through a given Grf3D, by which the Plots that show it are measured
     * from the start.
     */
    // The methods called are this package's own, and do nothing to the three Plots until those exist.
    @SuppressWarnings({"this-escape", "PMD.ConstructorCallsOverridableMethod"})
    Plot3D(Frame frame, float[] graphbox, double[] basebox, Grf3D grf) {
        super((Frame) null, new float[] {0f, 0f, 1f, 1f}, new double[] {0.0, 0.0, 1.0, 1.0});
        grf3d = Objects.requireNonNull(grf, "grf");
        super.setGrf(new Plot3DFace.Part(this));
        Objects.requireNonNull(graphbox, "graphbox");
        Objects.requireNonNull(basebox, "basebox");
        if (graphbox.length < 6 || basebox.length < 6) {
            throw new IllegalArgumentException("graphbox and basebox must each have 6 elements");
        }
        FrameSet fset;
        String mess;
        if (frame == null) {
            fset = new FrameSet(new Frame(3));
            mess = "default 3-d Frame";
        } else if (frame instanceof Plot3D) {
            fset = (FrameSet) new FrameSet(frame).copy();
            clearGraphicsDomains(fset);
            mess = "base Frame of the supplied Plot3D";
        } else if (frame instanceof FrameSet) {
            fset = Plot3DSplit.fset3D(new FrameSet(frame));
            mess = "base Frame of the supplied FrameSet";
        } else {
            fset = Plot3DSplit.fset3D(new FrameSet(frame));
            mess = "supplied Frame";
        }
        checkBoxes(fset.getFrame(AST__BASE).getNaxes(), mess, graphbox, basebox);

        // Replace the two Frames of the default Plot by a 3-D graphics Frame.
        Frame graphics = new Frame(3);
        graphics.setDomain("GRAPHICS");
        graphics.setTitle("Graphical Coordinates");
        removeFrame(2);
        addFrame(1, new PermMap(2, null, 3, null, null), graphics);
        removeFrame(1);

        gbox = new double[] {graphbox[0], graphbox[1], graphbox[2], graphbox[3], graphbox[4], graphbox[5]};
        tellGraphicsBox();
        WinMap map = new WinMap(
                3,
                Arrays.copyOfRange(gbox, 0, 3),
                Arrays.copyOfRange(gbox, 3, 6),
                Arrays.copyOfRange(basebox, 0, 3),
                Arrays.copyOfRange(basebox, 3, 6));
        int bi = fset.getBase();
        int ci = fset.getCurrent();
        fset.setCurrent(bi);
        addFrame(1, map, fset);
        setCurrent(ci + 1);
        pixIndex = bi + 1;
        fset.setCurrent(ci);

        String cls = frame instanceof Plot && !(frame instanceof Plot3D) ? "Plot" : "FrameSet";
        createPlots(fset, cls, graphbox, basebox);
        super.setScalar(Scalar.GRF, 1);
        changeRootCorner(0, 0);
        updatePlots();
    }

    /**
     * Loads a Plot3D from its description, as C's {@code astLoadPlot3D} does. It draws through its own
     * Grf3D until {@link #setGrf3D} gives it another.
     *
     * @param node the description
     * @throws AstException with status {@code AST__LDERR}, or the status of the item, if an item is
     *     invalid
     */
    // The methods called are this package's own.
    @SuppressWarnings({"this-escape", "PMD.ConstructorCallsOverridableMethod"})
    Plot3D(NativeNode node) {
        super(node);
        grf3d = new DefaultGrf3D();
        super.setGrf(new Plot3DFace.Part(this));
        Plot3DSerial.Items items = Plot3DSerial.load(node, getNframe());
        norm = items.norm;
        cornerSet = items.corner;
        axisPlot = items.axisPlot;
        axisIndex = items.axisIndex;
        basePlane = items.basePlane;
        pixIndex = items.pixFrame;
        gbox = Plot3DSerial.graphicsBox(items.planes[XY - 1], items.planes[XZ - 1], rootCorner());
        tellGraphicsBox();
        planes = items.planes;
        for (int k = 0; k < 3; k++) {
            planes[k].setGrf(new Plot3DFace(this, k + 1));
            planes[k].setScalar(Scalar.GRF, 1);
        }
        passOnAllThatIsSet();
    }

    /** Sets each attribute of the Plot part that is set once more, which passes it on to the three Plots. */
    private void passOnAllThatIsSet() {
        for (AxisAttr a : AxisAttr.values()) {
            for (int axis = 1; axis <= 3; axis++) {
                if (target(a) != Target.NONE && testAxisValue(a, axis)) {
                    setAxisValue(a, axis, axisValue(a, axis));
                }
            }
        }
        for (StyleAttr a : StyleAttr.values()) {
            for (int id = 0; id < PlotElement.NPID; id++) {
                PlotElement e = PlotElement.at(id);
                if (testStyle(a, e)) {
                    setStyle(a, e, styleValue(a, e));
                }
            }
        }
        for (Scalar a : Scalar.values()) {
            if (passedOn(a) && testScalar(a)) {
                setScalar(a, scalar(a));
            }
        }
    }

    @Override
    String dumpComment() {
        return "Provide facilities for 3D graphical output";
    }

    @Override
    void dump(NativeNode node) {
        super.dump(node);
        Plot3DSerial.dump(this, node);
    }

    /**
     * Clears the Domain of the Frames that have the Domain GRAPHICS. C walks astGetFrame( fset, i )
     * from i = 0, the base Frame, to one less than the number of Frames, so the last Frame is never
     * examined.
     */
    private static void clearGraphicsDomains(FrameSet fset) {
        int nframe = fset.getNframe();
        for (int i = 0; i < nframe; i++) {
            Frame f = fset.getFrame(i == 0 ? AST__BASE : i);
            if ("GRAPHICS".equals(f.rawDomain())) {
                f.clearDomain();
            }
        }
    }

    private static AstException fault(AstException before, int status, String text) {
        String message = "astInitPlot3D(Plot3D): " + text;
        return before == null ? Ast.err(status, message) : Ast.reportAfter(before, status, message);
    }

    /** The checks of C's {@code astInitPlot3D}, which reports each fault it finds. */
    private static void checkBoxes(int naxes, String mess, float[] graphbox, double[] basebox) {
        AstException err = null;
        if (naxes != 3) {
            err = fault(
                    err,
                    AstException.AST__NAXIN,
                    "Number of axes (" + naxes + ") in the " + mess + " is invalid - this number should be 3.");
        }
        boolean badGraph = false;
        boolean badBase = false;
        for (int i = 0; i < 6; i++) {
            badGraph |= isBadOrNonFinite(graphbox[i]);
            badBase |= isBadOrNonFinite(basebox[i]);
        }
        if (badGraph) {
            err = fault(
                    err,
                    AstException.AST__BADBX,
                    "The plotting volume has undefined limits in the graphics world coordinate system.");
        }
        if (err == null && (graphbox[3] == graphbox[0] || graphbox[4] == graphbox[1] || graphbox[5] == graphbox[2])) {
            err = fault(
                    null,
                    AstException.AST__BADBX,
                    "The plotting volume has zero size in the graphics world coordinate system.");
        }
        if (badBase) {
            err = fault(err, AstException.AST__BADBX, "The limits of the Plot3D are undefined or bad.");
        }
        if (err != null) {
            throw err;
        }
    }

    /**
     * C's {@code CreatePlots}: makes the three Plots. Each is on its face so that, seen from outside
     * the graphics box, its first axis increases from left to right and its second from bottom to
     * top.
     */
    private void createPlots(FrameSet fset, String cls, float[] g, double[] b) {
        Plot3DSplit.Split split = Plot3DSplit.split(fset, cls);
        int[][] corners = {{3, 1, 0, 4}, {0, 2, 3, 5}, {4, 2, 1, 5}};
        Plot[] made = new Plot[3];
        for (int k = 0; k < 3; k++) {
            int[] c = corners[k];
            made[k] = new Plot(split.fsets[k], new float[] {g[c[0]], g[c[1]], g[c[2]], g[c[3]]}, new double[] {
                b[c[0]], b[c[1]], b[c[2]], b[c[3]]
            });
            made[k].setGrf(new Plot3DFace(this, k + 1));
            setPlotAttr(made[k], split.label[k]);
        }
        planes = made;
        storeAxisInfo(split.label, split.wcs);
        basePlane = split.basePlane;
    }

    /** C's {@code SetPlotAttr}: the attributes each of the three Plots always has. */
    private static void setPlotAttr(Plot plot, boolean[] label) {
        plot.setScalar(Scalar.GRF, 1);
        plot.setScalar(Scalar.DRAWTITLE, 0);
        for (int axis = 1; axis <= 2; axis++) {
            if (!label[axis - 1]) {
                plot.setAxisValue(AxisAttr.LABELUNITS, axis, 0);
                plot.setAxisValue(AxisAttr.NUMLAB, axis, 0);
                plot.setAxisValue(AxisAttr.TEXTLAB, axis, 0);
            }
        }
    }

    /**
     * C's {@code StoreAxisInfo}: records the two Plots that show each world axis, the one that labels it
     * first.
     */
    private void storeAxisInfo(boolean[][] label, int[][] wcs) {
        int[] nfound = new int[3];
        for (int k = 0; k < 3; k++) {
            for (int axis2d = 0; axis2d < 2; axis2d++) {
                int axis3d = wcs[k][axis2d];
                int n = nfound[axis3d];
                if (n < 2) {
                    axisPlot[n][axis3d] = k + 1;
                    axisIndex[n][axis3d] = axis2d;
                    nfound[axis3d] = n + 1;
                }
            }
        }
        for (int k = 0; k < 3; k++) {
            for (int axis2d = 0; axis2d < 2; axis2d++) {
                int axis3d = wcs[k][axis2d];
                if (label[k][axis2d] && axisPlot[0][axis3d] != k + 1) {
                    int temp = axisPlot[0][axis3d];
                    axisPlot[0][axis3d] = axisPlot[1][axis3d];
                    axisPlot[1][axis3d] = temp;
                    // C means to swap the axis indices as well, but puts the first one back, so each
                    // index stays where it was and is that of the other Plot.
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // The three Plots
    // ------------------------------------------------------------------

    static AstException badPlane(int plane) {
        return Ast.err(
                AstException.AST__INTER,
                "Plot3D: Illegal value " + plane + " for a plane (internal AST programming error).");
    }

    /**
     * One of the three Plots.
     *
     * @param plane {@link #XY}, {@link #XZ} or {@link #YZ}
     */
    final Plot plane(int plane) {
        if (plane < XY || plane > YZ) {
            throw badPlane(plane);
        }
        return planes[plane - 1];
    }

    /** The index of the Frame whose axes the graphics axes are mapped onto linearly. */
    final int pixFrame() {
        return pixIndex;
    }

    /** The graphics box: x1, y1, z1, x2, y2, z2. */
    final double[] graphicsBox() {
        return gbox.clone();
    }

    /** The Plot that spans the pair of world axes that depend on each other. */
    final int baseplot() {
        return basePlane;
    }

    /** The two Plots that show each world axis, {@code [k][axis]}: the first labels it. */
    final int[][] axisPlots() {
        return new int[][] {axisPlot[0].clone(), axisPlot[1].clone()};
    }

    /** Which axis, 0 or 1, of each of those Plots shows it. */
    final int[][] axisIndices() {
        return new int[][] {axisIndex[0].clone(), axisIndex[1].clone()};
    }

    /** The Plot that labels a world axis, numbered from 1 (C's {@code AxisPlot}). */
    private int labellingPlane(int axis) {
        int code = axisPlot[0][axis - 1];
        if (code < XY || code > YZ) {
            throw Ast.err(
                    AstException.AST__INTER,
                    "AxisPlot(Plot3D): Illegal value " + code + " for axis3d (internal AST programming error).");
        }
        return code;
    }

    /**
     * C's {@code UpdatePlots}: gives the three Plots the current Frame of the Plot3D and its
     * Mapping, after a change to either. It does nothing until the Plots have been made.
     *
     * @throws AstException if the current Frame cannot be shown by three Plots
     */
    final void updatePlots() {
        if (planes == null) {
            return;
        }
        FrameSet fset = (FrameSet) new FrameSet(this).copy();
        fset.setBase(pixIndex);
        fset.removeFrame(1);
        Plot3DSplit.Split split = Plot3DSplit.split(fset, "FrameSet");
        for (int k = 0; k < 3; k++) {
            FrameSet fs = split.fsets[k];
            planes[k].addFrame(2, fs.getMapping(1, 2), fs.getFrame(2));
            planes[k].removeFrame(3);
            setPlotAttr(planes[k], split.label[k]);
        }
        storeAxisInfo(split.label, split.wcs);
        int corner = rootCorner();
        changeRootCorner(corner, corner);
        basePlane = split.basePlane;
    }

    static boolean topOrBottom(int edge) {
        return edge == TOP || edge == BOTTOM;
    }

    /** The edge on which a Plot would label its first axis, were its Edge not set. */
    private int defaultEdge(int plane) {
        return plane(plane).usedValues().edge[0];
    }

    /**
     * C's {@code ChangeRootCorner}: mirrors the Plots whose face moves, and labels the axes along the
     * edges of the box that keep the labels outside it.
     *
     * @param old the present corner, an index in {@link #CORNERS}
     * @param corner the new one
     */
    private void changeRootCorner(int old, int corner) {
        movingTo = corner;
        try {
            if (((old ^ corner) & 1) != 0) {
                plane(YZ).xrev = !plane(YZ).xrev;
            }
            if (((old ^ corner) & 2) != 0) {
                plane(XZ).xrev = !plane(XZ).xrev;
            }
            if (((old ^ corner) & 4) != 0) {
                plane(XY).xrev = !plane(XY).xrev;
            }
            labelOutside(corner);
        } finally {
            movingTo = -1;
        }
    }

    private void labelOutside(int corner) {
        boolean xup = (corner & 1) != 0;
        boolean yup = (corner & 2) != 0;
        boolean zup = (corner & 4) != 0;
        int xyRight = xup == zup ? RIGHT : LEFT;
        int xzSide = xup == yup ? LEFT : RIGHT;
        for (Plot plot : planes) {
            plot.clearAxisValue(AxisAttr.EDGE, 1);
            plot.clearAxisValue(AxisAttr.EDGE, 2);
        }

        // Which axis of its Plot each world axis is, judged by the edge the Plot itself would choose for
        // its first axis. All three are found before any Edge is set.
        int planeX = labellingPlane(1);
        int axisX = topOrBottom(defaultEdge(planeX)) ? 1 : 2;
        int edgeX = (planeX == XY ? yup : zup) ? TOP : BOTTOM;

        int planeY = labellingPlane(2);
        boolean tbY = topOrBottom(defaultEdge(planeY));
        int axisY;
        int edgeY;
        if (planeY == XY) {
            axisY = tbY ? 2 : 1;
            edgeY = xyRight;
        } else {
            axisY = tbY ? 1 : 2;
            edgeY = zup ? TOP : BOTTOM;
        }

        int planeZ = labellingPlane(3);
        int axisZ = topOrBottom(defaultEdge(planeZ)) ? 2 : 1;
        // C chooses the YZ Plot's side here by comparing X with Z, and below by comparing X with Y.
        int edgeZ = planeZ == XZ ? xzSide : xyRight;

        plane(planeX).setAxisValue(AxisAttr.EDGE, axisX, edgeX);
        plane(planeY).setAxisValue(AxisAttr.EDGE, axisY, edgeY);
        plane(planeZ).setAxisValue(AxisAttr.EDGE, axisZ, edgeZ);

        setUnsetEdges(XY, yup ? TOP : BOTTOM, xyRight);
        setUnsetEdges(XZ, zup ? TOP : BOTTOM, xzSide);
        setUnsetEdges(YZ, zup ? TOP : BOTTOM, xup == yup ? RIGHT : LEFT);
    }

    private void setUnsetEdges(int plane, int edge1, int edge2) {
        Plot plot = plane(plane);
        if (!plot.testAxisValue(AxisAttr.EDGE, 1)) {
            plot.setAxisValue(AxisAttr.EDGE, 1, edge1);
        }
        if (!plot.testAxisValue(AxisAttr.EDGE, 2)) {
            plot.setAxisValue(AxisAttr.EDGE, 2, edge2);
        }
    }

    /** The corner at which the three faces meet, for the Grfs of the three Plots. */
    final int faceCorner() {
        return movingTo >= 0 ? movingTo : rootCorner();
    }

    // ------------------------------------------------------------------
    // The Grf3D
    // ------------------------------------------------------------------

    /**
     * Gets the Grf3D object which implements the graphics.
     *
     * @return the Grf3D object which is used for plotting
     */
    public Grf3D getGrf3D() {
        return grf3d;
    }

    /**
     * Sets the Grf3D object which implements the graphics. A {@link DefaultGrf3D} that has not been
     * told a graphics box is told that of this Plot3D.
     *
     * @param grf the Grf3D object to use for plotting
     */
    public void setGrf3D(Grf3D grf) {
        grf3d = Objects.requireNonNull(grf, "grf");
        tellGraphicsBox();
    }

    /** Tells a DefaultGrf3D the graphics box, on which its viewpoint and the size of its text depend. */
    private void tellGraphicsBox() {
        if (grf3d instanceof DefaultGrf3D && ((DefaultGrf3D) grf3d).getGraphicsBox() == null) {
            ((DefaultGrf3D) grf3d).setGraphicsBox(gbox);
        }
    }

    private static AstException noGrf(String method) {
        return Ast.err(
                AstException.AST__NAXIN,
                method + "(Plot3D): A Plot3D has no 2-dimensional graphics object - use " + method
                        + "3D to get at its 3-dimensional one.");
    }

    /**
     * Refused: a Plot3D draws through a {@link Grf3D}, which {@link #getGrf3D} gives.
     *
     * @return never returns
     * @throws AstException always
     */
    @Override
    public Grf getGrf() {
        throw noGrf("getGrf");
    }

    /**
     * Refused: a Plot3D draws through a {@link Grf3D}, which {@link #setGrf3D} sets.
     *
     * @param grf not used
     * @throws AstException always
     */
    @Override
    public void setGrf(Grf grf) {
        throw noGrf("setGrf");
    }

    // ------------------------------------------------------------------
    // Frames, and transforming points
    // ------------------------------------------------------------------

    /**
     * Sets the Current attribute, and shows the new current Frame on the three Plots.
     *
     * @param iframe the index of the new current Frame, or {@link #AST__BASE} or {@link
     *     #AST__CURRENT}
     * @throws AstException with status {@code AST__FRMIN} if the index is not that of a Frame, or
     *     {@code AST__3DFSET} if the Frame cannot be shown by three Plots; it is then the current
     *     Frame all the same
     */
    @Override
    public void setCurrent(int iframe) {
        super.setCurrent(iframe);
        updatePlots();
    }

    @Override
    void clearCurrent() {
        super.clearCurrent();
        updatePlots();
    }

    /**
     * Removes a Frame, as {@link FrameSet#removeFrame} does. The Frame onto which the graphics
     * coordinates are mapped, the base Frame of the FrameSet the Plot3D was made from, cannot be
     * removed.
     *
     * @param iframe the index of the Frame, or {@link #AST__BASE} or {@link #AST__CURRENT}
     * @throws AstException with status {@code AST__PXFRRM} for the Frame that cannot be removed, or
     *     as {@link FrameSet#removeFrame}
     */
    @Override
    public void removeFrame(int iframe) {
        int ifrm = validateFrameIndex(iframe, "astRemoveFrame");
        if (planes == null) {
            super.removeFrame(iframe);
            return;
        }
        if (ifrm == pixIndex) {
            throw Ast.err(
                    AstException.AST__PXFRRM,
                    "astRemoveFrame(Plot3D): Cannot delete Frame number " + iframe
                            + " from the supplied Plot3D since it is the Frame that defines the mapping onto the"
                            + " graphics plane.");
        }
        // C brings the three Plots up to date inside the parent's method, when the current Frame's index
        // changes, and so before it moves the index of the pixel Frame.
        super.removeFrame(iframe);
        if (ifrm < pixIndex) {
            pixIndex--;
        }
    }

    /** Transforms points as the FrameSet does: C's Plot3D does not normalise or clip them as a Plot does. */
    @Override
    void transformInto(double[][] in, int npoint, boolean forward, double[][] out) {
        validateTransformInto(in, npoint, forward, out);
        getMapping(AST__BASE, AST__CURRENT).transformInto(in, npoint, forward, out);
    }

    /**
     * This Plot3D cast into the class of another Frame (C's {@code Cast}, plot3d.c): a copy for a
     * Plot3D, a copy of the Plot of the X and Y axes for a Plot, and otherwise as a Plot is cast.
     */
    @Override
    Frame cast(Frame obj) {
        if (obj instanceof Plot3D) {
            return (Frame) copy();
        }
        return obj instanceof Plot ? (Frame) plane(XY).copy() : super.cast(obj);
    }

    /** C's {@code Equal} (plot3d.c): the FrameSets, the three Plots and the Norms are equal. */
    @Override
    boolean equalTo(AstObject that) {
        if (!super.equalTo(that)) {
            return false;
        }
        Plot3D other = (Plot3D) that;
        for (int k = 0; k < 3; k++) {
            if (!planes[k].astEqual(other.planes[k]) || norm[k] != other.norm[k]) {
                return false;
            }
        }
        return true;
    }

    /** Completes a copy as C's {@code Copy} (plot3d.c) does: with Plots of its own, which draw for it. */
    @Override
    void deepCopy() {
        super.deepCopy();
        super.setGrf(new Plot3DFace.Part(this));
        gbox = gbox.clone();
        norm = norm.clone();
        axisPlot = axisPlots();
        axisIndex = axisIndices();
        planes = planes.clone();
        for (int k = 0; k < 3; k++) {
            planes[k] = (Plot) planes[k].copy();
            planes[k].setGrf(new Plot3DFace(this, k + 1));
        }
    }

    // ------------------------------------------------------------------
    // Attributes: strings
    // ------------------------------------------------------------------

    @Override
    String getAttrib(String attrib) {
        String value = Plot3DStrings.get(this, attrib);
        return value != null ? value : super.getAttrib(attrib);
    }

    @Override
    void setAttrib(String attrib, String value) {
        if (!Plot3DStrings.set(this, attrib, value)) {
            super.setAttrib(attrib, value);
        }
    }

    @Override
    boolean testAttrib(String attrib) {
        int set = Plot3DStrings.test(this, attrib);
        return set == PlotStrings.NOT_PLOT ? super.testAttrib(attrib) : set != 0;
    }

    @Override
    void clearAttrib(String attrib) {
        if (!Plot3DStrings.clear(this, attrib)) {
            super.clearAttrib(attrib);
        }
    }

    /** C's {@code VSet} (plot3d.c): the three Plots are brought up to date once all is set. */
    @Override
    void vset(String head, String value) {
        super.vset(head, value);
        updatePlots();
    }

    /**
     * Clears attribute values, restoring their defaults. The names are a comma-separated list.
     *
     * @param attrib the attribute names
     * @throws AstException if an attribute does not exist or is read-only
     */
    @Override
    public void clear(String attrib) {
        super.clear(attrib);
        updatePlots();
    }

    // ------------------------------------------------------------------
    // Attributes: the typed accessors of a Plot, passed on to the three Plots
    // ------------------------------------------------------------------

    /** Whether a Plot-wide attribute is passed on to the three Plots (plot3d.c's {@code MAKE_SET}). */
    private static boolean passedOn(Scalar a) {
        switch (a) {
            case GRF:
            case DRAWTITLE:
            case TITLEGAP:
            case TEXTGAPTYPE:
                return false;
            default:
                return true;
        }
    }

    @Override
    void setScalar(Scalar a, double value) {
        super.setScalar(a, value);
        if (planes != null && passedOn(a)) {
            for (Plot plot : planes) {
                plot.setScalar(a, value);
            }
        }
    }

    @Override
    void clearScalar(Scalar a) {
        super.clearScalar(a);
        if (planes != null && passedOn(a)) {
            for (Plot plot : planes) {
                plot.clearScalar(a);
            }
        }
    }

    /** The Plots a per-axis attribute is passed on to. */
    private enum Target {
        /** None: the attribute is the Plot3D's own. */
        NONE,
        /** The two Plots that draw the graphics axis. */
        BOTH,
        /** The Plot that labels the world axis. */
        LABELLING
    }

    private static Target target(AxisAttr a) {
        switch (a) {
            case EDGE:
            case LABELAT:
            case CENTRE:
                return Target.NONE;
            case MINTICK:
            case LOGPLOT:
            case LOGTICKS:
            case DRAWAXES:
            case MINTICKLEN:
            case MAJTICKLEN:
                return Target.BOTH;
            default:
                return Target.LABELLING;
        }
    }

    /** Changes the Plots that an attribute of a world axis, numbered from 1, is passed on to. */
    private void passOn(AxisAttr a, int axis, ObjIntConsumer<Plot> change) {
        if (planes == null) {
            return;
        }
        switch (target(a)) {
            case NONE:
                break;
            case BOTH:
                // X is the first axis of XY and XZ, Y the second of XY and first of YZ, and Z the second of
                // XZ and YZ.
                change.accept(plane(axis == 3 ? XZ : XY), axis == 1 ? 1 : 2);
                change.accept(plane(axis == 1 ? XZ : YZ), axis == 3 ? 2 : 1);
                break;
            case LABELLING:
                change.accept(plane(labellingPlane(axis)), axisIndex[0][axis - 1] + 1);
                break;
            default:
                throw Ast.err(AstException.AST__INTER, "Plot3D: unexpected target " + target(a) + ".");
        }
    }

    /** The Plot3D's own value of an attribute it passes on, or, if that is not set, the labelling Plot's. */
    @Override
    double axisValue(AxisAttr a, int axis) {
        if (planes == null || target(a) == Target.NONE || testAxisValue(a, axis)) {
            return super.axisValue(a, axis);
        }
        return plane(labellingPlane(axis)).axisValue(a, axisIndex[0][axis - 1] + 1);
    }

    @Override
    void setAxisValue(AxisAttr a, int axis, double value) {
        super.setAxisValue(a, axis, value);
        passOn(a, axis, (plot, axis2d) -> plot.setAxisValue(a, axis2d, value));
    }

    @Override
    void clearAxisValue(AxisAttr a, int axis) {
        super.clearAxisValue(a, axis);
        passOn(a, axis, (plot, axis2d) -> plot.clearAxisValue(a, axis2d));
    }

    /**
     * Changes a single element of the three Plots: the same one, or for an element of a world axis the
     * element of the axis that shows it in the two Plots that do (C's {@code Element2D}).
     */
    private void passOn(PlotElement element, java.util.function.BiConsumer<Plot, PlotElement> change) {
        if (planes == null) {
            return;
        }
        int axis3d = element.axis();
        if (axis3d < 0) {
            for (Plot plot : planes) {
                change.accept(plot, element);
            }
            return;
        }
        for (int k = 0; k < 2; k++) {
            int code = axisPlot[k][axis3d];
            if (code < XY || code > YZ) {
                throw Ast.err(
                        AstException.AST__INTER,
                        "Element2D(Plot3D): Illegal value " + code + " for the Plot of axis " + (axis3d + 1)
                                + " (internal AST programming error).");
            }
            int first = element.index() - axis3d;
            change.accept(plane(code), PlotElement.at(axisIndex[k][axis3d] != 0 ? first + 1 : first));
        }
    }

    @Override
    void setStyle(StyleAttr a, PlotElement element, double value) {
        for (int id : element.members(getNin())) {
            PlotElement e = PlotElement.at(id);
            super.setStyle(a, e, value);
            passOn(e, (plot, e2d) -> plot.setStyle(a, e2d, value));
        }
    }

    @Override
    void clearStyle(StyleAttr a, PlotElement element) {
        for (int id : element.members(getNin())) {
            PlotElement e = PlotElement.at(id);
            super.clearStyle(a, e);
            passOn(e, (plot, e2d) -> plot.clearStyle(a, e2d));
        }
    }

    // ------------------------------------------------------------------
    // Norm and RootCorner
    // ------------------------------------------------------------------

    private static int normAxis(String op, int axis) {
        if (axis < 1 || axis > 3) {
            throw Ast.err(
                    AstException.AST__AXIIN,
                    "ast" + op + "Norm(Plot3D): Index (" + axis
                            + ") is invalid for attribute Norm - it should be in the range 1 to 3.");
        }
        return axis - 1;
    }

    /**
     * Gets the Norm attribute of an axis: a component of the vector normal to the plane in which
     * {@link #text} and {@link #mark} draw. The default is 1.
     *
     * @param axis the axis of the graphics coordinate system, numbered from 1
     * @return the attribute's value
     * @throws AstException with status {@code AST__AXIIN} if the axis is not 1, 2 or 3
     */
    public double getNorm(int axis) {
        int i = normAxis("Get", axis);
        return norm[i] == AST__BAD ? 1.0 : norm[i];
    }

    /**
     * Sets the Norm attribute of an axis: a component of the vector normal to the plane in which
     * {@link #text} and {@link #mark} draw. Its length is of no importance.
     *
     * @param axis the axis of the graphics coordinate system, numbered from 1
     * @param value the new value; {@code AST__BAD} restores the default
     * @throws AstException with status {@code AST__AXIIN} if the axis is not 1, 2 or 3
     */
    public void setNorm(int axis, double value) {
        changeNorm(axis, value);
        updatePlots();
    }

    /** Sets Norm without bringing the three Plots up to date. */
    final void changeNorm(int axis, double value) {
        norm[normAxis("Set", axis)] = value;
    }

    final boolean testNorm(int axis) {
        return norm[normAxis("Test", axis)] != AST__BAD;
    }

    final void clearNorm(int axis) {
        norm[normAxis("Clear", axis)] = AST__BAD;
    }

    private int rootCorner() {
        return cornerSet < 0 ? 0 : cornerSet;
    }

    /**
     * Gets the RootCorner attribute: the corner of the graphics box at which the three annotated
     * faces meet. The default is {@code LLL}.
     *
     * @return three letters, for the X, Y and Z axes in turn, each {@code L} for the lower limit of
     *     the box on that axis or {@code U} for the upper
     */
    public String getRootCorner() {
        return CORNERS[rootCorner()];
    }

    /**
     * Sets the RootCorner attribute: the corner of the graphics box at which the three annotated faces
     * meet.
     *
     * @param corner three letters, for the X, Y and Z axes in turn, each {@code L} for the lower
     *     limit of the box on that axis or {@code U} for the upper; case is ignored
     * @throws AstException with status {@code AST__ATTIN} if the text names no corner
     */
    public void setRootCorner(String corner) {
        changeRootCorner(corner);
        updatePlots();
    }

    /** The index in {@link #CORNERS} of a corner's name, in any case and with any white space after it, or -1. */
    static int cornerIndex(String name) {
        for (int i = 0; i < CORNERS.length; i++) {
            if (chrMatch(name, CORNERS[i])) {
                return i;
            }
        }
        return -1;
    }

    /** Sets RootCorner without bringing the three Plots up to date with the Frames. */
    final void changeRootCorner(String corner) {
        int value = cornerIndex(corner);
        if (value < 0) {
            // C puts an empty string in place of the text it was given.
            throw Ast.err(
                    AstException.AST__ATTIN,
                    "astSetAttrib(Plot3D): Unusable value \"\" given for attribute RootCorner.");
        }
        try {
            changeRootCorner(rootCorner(), value);
        } finally {
            cornerSet = value;
        }
    }

    final boolean testRootCorner() {
        return cornerSet >= 0;
    }

    final void clearRootCorner() {
        int old = rootCorner();
        try {
            if (old != 0) {
                changeRootCorner(old, 0);
            }
        } finally {
            cornerSet = -1;
        }
    }

    // ------------------------------------------------------------------
    // Drawing
    // ------------------------------------------------------------------

    /**
     * Draws a set of labelled coordinate axes, with a grid of lines if the Grid attribute asks for
     * one, on the three faces of the graphics box that meet at the root corner.
     *
     * @throws AstException if the grid cannot be drawn
     */
    @Override
    public void grid() {
        Plot3DDraw.grid(this, true);
    }

    /**
     * Works out the grid without drawing it. The grid is that of the three Plots, and C records no
     * values from it for the Plot3D itself, whose own therefore stay as unset.
     */
    @Override
    PlotUsed usedValues() {
        Plot3DDraw.grid(this, false);
        return used;
    }

    /**
     * Draws a border round the region of valid coordinates on each of the three faces of the graphics
     * box that meet at the root corner. If no invalid coordinates were found on them, the other three
     * edges of the box are drawn as well.
     *
     * @throws AstException with status {@code AST__NAXIN} if the current Frame does not have three
     *     axes, or if the border cannot be drawn
     */
    @Override
    public void border() {
        drawBorder();
    }

    @Override
    boolean drawBorder() {
        return Plot3DDraw.border(this);
    }

    /**
     * Draws a set of markers, each in the plane through its position that is normal to the vector the
     * Norm attribute gives. A position that is bad or has no graphics position is left out.
     *
     * @param nmark the number of markers
     * @param ncoord the number of coordinates for each marker
     * @param in the positions in the current Frame, {@code in[ncoord][nmark]}
     * @param type the type of marker, an integer code whose meaning the graphics system defines
     * @throws AstException with status {@code AST__ATTIN} if the vector has zero length, or if the
     *     markers cannot be drawn
     */
    @Override
    public void mark(int nmark, int ncoord, double[][] in, int type) {
        Plot3DDraw.mark(this, nmark, checkPositions(nmark, ncoord, in), type);
    }

    /**
     * Draws a character string at a given position, in the plane through it that is normal to the
     * vector the Norm attribute gives. Escape sequences in the text are drawn as they stand, white
     * space at its end is ignored, and nothing is drawn at a position with no graphics position.
     *
     * @param text the text to draw
     * @param pos the position, one value for each axis of the current Frame
     * @param up the direction of the text's up vector in graphics coordinates, {@code {x, y, z}}; its
     *     part in the plane of the text is used
     * @param just the justification, two characters: vertical ({@code T}, {@code C}, {@code B} or
     *     {@code M}) then horizontal ({@code L}, {@code C} or {@code R})
     * @throws IllegalArgumentException if {@code pos} or {@code up} has too few elements
     * @throws AstException with status {@code AST__ATTIN} if the vector has zero length, or if the
     *     text cannot be drawn
     */
    @Override
    public void text(String text, double[] pos, float[] up, String just) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(just, "just");
        if (up.length < 3) {
            throw new IllegalArgumentException("up must have 3 elements");
        }
        Plot3DDraw.text(this, text, pos, up, just);
    }

    /** The error of a method of a Plot that a Plot3D does not have. */
    private AstException notFor3D(String method) {
        return Ast.err(
                AstException.AST__INTER,
                method + "(" + astClass() + "): The " + method
                        + " method cannot be used with a Plot3D (programming error).");
    }

    /**
     * Refused: what a Plot3D draws has no 2-dimensional bounding box.
     *
     * @return never returns
     * @throws AstException always
     */
    @Override
    public Rectangle2D boundingBox() {
        throw notFor3D("astBoundingBox");
    }

    /**
     * Refused: what a Plot3D draws cannot be clipped.
     *
     * @param iframe not used
     * @param lbnd not used
     * @param ubnd not used
     * @throws AstException always
     */
    @Override
    public void clip(int iframe, double[] lbnd, double[] ubnd) {
        throw notFor3D("astClip");
    }

    /**
     * Refused: a Plot3D draws no curves but those of its grid.
     *
     * @param start not used
     * @param finish not used
     * @throws AstException always
     */
    @Override
    public void curve(double[] start, double[] finish) {
        throw notFor3D("astCurve");
    }

    /**
     * Refused: a Plot3D draws no curves but those of its grid.
     *
     * @param map not used
     * @throws AstException always
     */
    @Override
    public void genCurve(Mapping map) {
        throw notFor3D("astGenCurve");
    }

    /**
     * Refused: a Plot3D draws no curves but those of its grid.
     *
     * @param axis not used
     * @param start not used
     * @param length not used
     * @throws AstException always
     */
    @Override
    public void gridLine(int axis, double[] start, double length) {
        throw notFor3D("astGridLine");
    }

    /**
     * Refused: a Plot3D draws no curves but those of its grid.
     *
     * @param npoint not used
     * @param ncoord not used
     * @param in not used
     * @throws AstException always
     */
    @Override
    public void polyCurve(int npoint, int ncoord, double[][] in) {
        throw notFor3D("astPolyCurve");
    }

    @Override
    public void paint(Graphics g) {
        grf3d.paint(g);
    }

    @Override
    public void clear() {
        grf3d.clear();
    }
}
