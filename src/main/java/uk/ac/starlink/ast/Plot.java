package uk.ac.starlink.ast;

import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.font.FontRenderContext;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.Objects;
import uk.ac.starlink.ast.PlotAttrs.AxisAttr;
import uk.ac.starlink.ast.PlotAttrs.Scalar;
import uk.ac.starlink.ast.PlotAttrs.StyleAttr;
import uk.ac.starlink.ast.grf.DefaultGrf;

/**
 * A FrameSet that draws annotated coordinate grids and other graphics.
 *
 * <p>A Plot joins a graphics coordinate system, in which a {@link Grf} draws, to the coordinate
 * systems of a Frame or FrameSet. Its base Frame is a 2-D Frame with the Domain {@code GRAPHICS},
 * mapped onto a box in the base Frame of the Frame or FrameSet it was made from, and its current
 * Frame is that FrameSet's current Frame, so a Plot converts graphics coordinates to physical ones
 * as any FrameSet does. Two things differ from a FrameSet: transforming points from graphics
 * coordinates gives values normalised in the current Frame, and a Plot can carry a clipping
 * region ({@link #clip}), outside which transformed points are bad.
 *
 * <p>A Plot made with a {@link Rectangle2D} draws through a {@link DefaultGrf} until {@link
 * #setGrf} gives it another Grf; one read from a Channel does the same. Normally the Plot belongs
 * to a {@code JComponent}, whose {@code paintComponent} calls {@link #paint}:
 *
 * <pre>
 * class PlotHolder extends JPanel {
 *     public Plot plot;
 *
 *     protected void paintComponent(Graphics g) {
 *         super.paintComponent(g);
 *         plot.paint(g);
 *     }
 * }
 * </pre>
 *
 * <p>A copy of a Plot ({@link #copy}) draws through the same Grf as the original.
 *
 * <p>The attributes of a Plot control how it draws. Those that jniast gives accessors for have
 * them here; the others, such as {@code Abbrev}, {@code Centre} and {@code ForceExterior}, are
 * reached through {@link #getC} and {@link #setC}. An attribute that is not set and whose value
 * depends on what a grid draws (Gap, Labelling, Edge and the like) is read by working the grid
 * out without drawing.
 *
 * <p>Ported from C {@code plot.c} with Rust {@code plot/}; the public methods are jniast's.
 */
public class Plot extends FrameSet {

    /** The Grf that draws for the Plot. */
    private Grf grfobj;

    /** The lower and upper bounds of the graphics box on each axis, and whether it was given reversed. */
    double xlo;

    double ylo;

    double xhi;

    double yhi;

    boolean xrev;

    boolean yrev;

    /**
     * The plot box in the base Frame of the Frame or FrameSet the Plot was made from, as given:
     * x1, y1, x2, y2.
     */
    double[] bbox = new double[4];

    /** The clipping region, or null. */
    ClipRegion clipRegion;

    /** The major and minor tick values given for each axis, to be drawn in place of those a grid chooses. */
    double[][] majorTicks = new double[PlotAttrs.NAX][0];

    double[][] minorTicks = new double[PlotAttrs.NAX][0];

    /** The Plot's own attributes. */
    PlotAttrs attrs = new PlotAttrs();

    /** The values the last grid recorded for the attributes left unset. */
    PlotUsed used = new PlotUsed();

    /** What the Plot remembers while it draws. */
    PlotDrawState draw = new PlotDrawState();

    /**
     * A clipping region: points whose position in a chosen Frame of the Plot falls outside bounds
     * on each of its axes are bad.
     */
    static final class ClipRegion {
        /** The index of the clipping Frame, numbered from 1. A loaded Plot may hold any index. */
        final int frame;

        /** The lower bound on each axis of the clipping Frame. */
        final double[] lbnd;

        /** The upper bound on each axis of the clipping Frame. */
        final double[] ubnd;

        ClipRegion(int frame, double[] lbnd, double[] ubnd) {
            this.frame = frame;
            this.lbnd = lbnd;
            this.ubnd = ubnd;
        }

        ClipRegion copy() {
            return new ClipRegion(frame, lbnd.clone(), ubnd.clone());
        }
    }

    /** What the constructors work out before the FrameSet part of the Plot can be made. */
    private static final class Prepared {
        /** The 2-D FrameSet to plot. */
        FrameSet fset;

        /** The graphics Frame, with its axes' directions set. */
        Frame graphics;

        double xlo;
        double ylo;
        double xhi;
        double yhi;
        boolean xrev;
        boolean yrev;
    }

    /**
     * Creates a Plot which plots onto a given rectangle.
     *
     * @param frame the Frame describing the physical coordinate system in which to plot; a FrameSet
     *     may be given, in which case its current Frame defines the physical coordinate system and
     *     its base Frame is mapped onto graphics coordinates; null gives a default 2-dimensional
     *     Frame, whose labels and the like are set through the Plot's Frame attributes
     * @param graphrect the rectangle onto which plotting is done (it excludes the area used for
     *     graph annotation)
     * @param basebox the coordinates {@code {x1, y1, x2, y2}} of two points in the supplied Frame
     *     (or base Frame of a FrameSet) which correspond to the bottom left and top right corners of
     *     {@code graphrect}; the order in which the points are given defines up, down, left and
     *     right for subsequent graphical operations
     * @throws AstException if the Frame is not 2-dimensional or the box is degenerate
     */
    public Plot(Frame frame, Rectangle2D graphrect, double[] basebox) {
        this(frame, graphrect, basebox, 0, 0, 0, 0);
    }

    /**
     * Creates a Plot which plots onto a given rectangle with specified spaces round the edge.
     *
     * @param frame the Frame describing the physical coordinate system in which to plot, as for
     *     {@link #Plot(Frame, Rectangle2D, double[])}
     * @param graphrect the rectangle within which both the plot and space for axis annotations
     *     are drawn
     * @param basebox the coordinates {@code {x1, y1, x2, y2}} of two points in the supplied Frame
     *     which correspond to the bottom left and top right corners of the plotting area
     * @param lgap the gap in graphics coordinates (pixels) free for annotation at the left of the
     *     rectangle
     * @param rgap the gap free for annotation at the right
     * @param bgap the gap free for annotation at the bottom
     * @param tgap the gap free for annotation at the top
     * @throws AstException if the gaps leave no space for the plot or an error occurs in the
     *     library
     */
    public Plot(Frame frame, Rectangle2D graphrect, double[] basebox, int lgap, int rgap, int bgap, int tgap) {
        this(frame, graphBox(graphrect, lgap, rgap, bgap, tgap), basebox);
    }

    /**
     * Creates a Plot as C's {@code astPlot} does, from the corners of the graphics box.
     *
     * <p>A box given right to left or top to bottom, as on a screen whose y axis runs down,
     * reverses the corresponding graphics axis. A Plot made this way draws through a {@link
     * DefaultGrf} until {@link #setGrf} gives it another Grf.
     *
     * @param frame the Frame describing the physical coordinate system in which to plot, as for
     *     {@link #Plot(Frame, Rectangle2D, double[])}; a Plot may also be given, whose Frames the
     *     new Plot keeps
     * @param graphbox the plotting area in graphics coordinates, {@code {x1, y1, x2, y2}}, the
     *     corners of a box
     * @param basebox the coordinates {@code {x1, y1, x2, y2}} that the two corners have in the
     *     base Frame of {@code frame}, so that the graphics box maps linearly onto that box
     * @throws AstException with status {@code AST__NAXIN} if the base Frame does not have two axes
     *     (a Frame with more is reduced to its first two), or {@code AST__BADBX} if the graphics
     *     box has zero width or height or a corner of either box is bad or not finite
     */
    public Plot(Frame frame, float[] graphbox, double[] basebox) {
        this(prepare(frame, graphbox, basebox), graphbox, basebox);
    }

    /**
     * The corners of the graphics box of a rectangle with gaps for annotation, as jniast makes them:
     * the box starts at the lower left corner and its y axis runs down the screen.
     */
    private static float[] graphBox(Rectangle2D graphrect, int lgap, int rgap, int bgap, int tgap) {
        if (lgap + rgap >= graphrect.getWidth()
                || lgap < 0
                || rgap < 0
                || tgap + bgap >= graphrect.getHeight()
                || tgap < 0
                || bgap < 0) {
            throw new AstException("Gaps leave no space for the plot");
        }
        return new float[] {
            (float) (graphrect.getX() + lgap),
            (float) (graphrect.getY() + graphrect.getHeight() - bgap),
            (float) (graphrect.getX() + graphrect.getWidth() - rgap),
            (float) (graphrect.getY() + tgap)
        };
    }

    private static AstException badBox(String text) {
        return Ast.err(AstException.AST__BADBX, "astInitPlot(Plot): " + text);
    }

    /**
     * C's {@code Fset2D} (plot.c): {@code fs} unchanged if its base Frame (or current Frame, if not
     * {@code base}) has two axes or fewer; otherwise with a new 2-D Frame of that Frame's first two
     * axes, joined to it by a PermMap that gives the other axes the value 0, as the new base (or
     * current) Frame.
     */
    static FrameSet fset2D(FrameSet fs, boolean base) {
        Frame frm = fs.getFrame(base ? AST__BASE : AST__CURRENT);
        int nax = frm.getNaxes();
        if (nax <= 2) {
            return fs;
        }
        Frame newfrm = frm.pickAxes(2, new int[] {1, 2}, null);
        int[] inperm = new int[nax];
        inperm[0] = 1;
        inperm[1] = 2;
        for (int i = 2; i < nax; i++) {
            inperm[i] = -1;
        }
        PermMap map = new PermMap(nax, inperm, 2, new int[] {1, 2}, new double[] {0.0});
        int ic = fs.getCurrent();
        fs.addFrame(base ? AST__BASE : AST__CURRENT, map, newfrm);
        if (base) {
            fs.setBase(fs.getCurrent());
            fs.setCurrent(ic);
        }
        return fs;
    }

    /**
     * What C's {@code astInitPlot_} works out before it initialises the FrameSet part: the 2-D
     * FrameSet to plot, the checks of the boxes, and the graphics Frame.
     */
    private static Prepared prepare(Frame frame, float[] graphbox, double[] basebox) {
        Objects.requireNonNull(graphbox, "graphbox");
        Objects.requireNonNull(basebox, "basebox");
        if (graphbox.length < 4 || basebox.length < 4) {
            throw new IllegalArgumentException("graphbox and basebox must each have 4 elements");
        }
        FrameSet fset;
        String mess;
        if (frame == null) {
            fset = new FrameSet(new Frame(2));
            mess = "default 2-d Frame";
        } else if (frame instanceof Plot) {
            fset = (FrameSet) new FrameSet(frame).copy();
            // C walks astGetFrame( fset, i ) from i = 0, the base Frame, to one less than the
            // number of Frames, so the last Frame is never examined.
            int nframe = fset.getNframe();
            clearGraphicsDomain(fset.getFrame(AST__BASE));
            for (int i = 1; i < nframe; i++) {
                clearGraphicsDomain(fset.getFrame(i));
            }
            mess = "base Frame of the supplied Plot";
        } else if (frame instanceof FrameSet) {
            fset = fset2D(new FrameSet(frame), true);
            mess = "base Frame of the supplied FrameSet";
        } else {
            fset = fset2D(new FrameSet(frame), true);
            mess = "supplied Frame";
        }
        int naxes = fset.getFrame(AST__BASE).getNaxes();
        if (naxes != 2) {
            throw Ast.err(
                    AstException.AST__NAXIN,
                    "astInitPlot(Plot): Number of axes (" + naxes + ") in the " + mess
                            + " is invalid - this number should be 2.");
        }
        if (graphbox[2] == graphbox[0] || graphbox[3] == graphbox[1]) {
            throw badBox("The plotting area has zero size in the graphics world coordinate system.");
        }
        for (int i = 0; i < 4; i++) {
            if (isBadOrNonFinite(graphbox[i])) {
                throw badBox("The plotting area has undefined limits in the graphics world coordinate system.");
            }
        }
        if (isBadOrNonFinite(basebox[2]) || isBadOrNonFinite(basebox[0])) {
            throw badBox("The limits of the horizontal axis of the Plot are undefined or bad.");
        } else if (isBadOrNonFinite(basebox[3]) || isBadOrNonFinite(basebox[1])) {
            throw badBox("The limits of the vertical axis of the Plot are undefined or bad.");
        }

        Prepared p = new Prepared();
        p.fset = fset;
        p.graphics = new Frame(2);
        p.graphics.setDomain("GRAPHICS");
        p.graphics.setTitle("Graphical Coordinates");
        if (graphbox[0] <= graphbox[2]) {
            p.xlo = graphbox[0];
            p.xhi = graphbox[2];
        } else {
            p.xhi = graphbox[0];
            p.xlo = graphbox[2];
            p.xrev = true;
            p.graphics.setDirection(1, false);
        }
        if (graphbox[1] <= graphbox[3]) {
            p.ylo = graphbox[1];
            p.yhi = graphbox[3];
        } else {
            p.yhi = graphbox[1];
            p.ylo = graphbox[3];
            p.yrev = true;
            p.graphics.setDirection(2, false);
        }
        return p;
    }

    private static void clearGraphicsDomain(Frame f) {
        if ("GRAPHICS".equals(f.rawDomain())) {
            f.clearDomain();
        }
    }

    // The FrameSet constructor and addFrame, which the C constructor calls through the object's
    // own virtual table, are not overridden by a class that has not finished its construction.
    @SuppressWarnings({"this-escape", "PMD.ConstructorCallsOverridableMethod"})
    private Plot(Prepared p, float[] graphbox, double[] basebox) {
        super(p.graphics);
        xlo = p.xlo;
        ylo = p.ylo;
        xhi = p.xhi;
        yhi = p.yhi;
        xrev = p.xrev;
        yrev = p.yrev;
        System.arraycopy(basebox, 0, bbox, 0, 4);
        double[] gbox = {graphbox[0], graphbox[1], graphbox[2], graphbox[3]};
        // The base box of the supplied FrameSet maps linearly onto the graphics box, until LogPlot
        // says otherwise.
        WinMap map = new WinMap(
                2,
                new double[] {gbox[0], gbox[1]},
                new double[] {gbox[2], gbox[3]},
                new double[] {basebox[0], basebox[1]},
                new double[] {basebox[2], basebox[3]});
        FrameSet fset = p.fset;
        int bi = fset.getBase();
        int ci = fset.getCurrent();
        fset.setCurrent(bi);
        addFrame(1, map, fset);
        setCurrent(ci + 1);
        grfobj = newDefaultGrf();
    }

    /**
     * Loads a Plot from its description, as C's {@code astLoadPlot} does. The Plot draws through a
     * {@link DefaultGrf} until {@link #setGrf} gives it another Grf.
     *
     * @param node the description
     * @throws AstException with status {@code AST__NAXIN} if the base Frame has more than three
     *     axes, or {@code AST__LDERR} or the status of the item if an item is invalid
     */
    Plot(NativeNode node) {
        super(node);
        grfobj = newDefaultGrf();
        PlotSerial.load(this, node);
    }

    /** A Grf that draws onto the Graphics a call of {@link #paint} gives. */
    private static Grf newDefaultGrf() {
        BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = image.createGraphics();
        try {
            FontRenderContext frc = g2.getFontRenderContext();
            return new DefaultGrf(frc);
        } finally {
            g2.dispose();
        }
    }

    // ------------------------------------------------------------------
    // The Grf
    // ------------------------------------------------------------------

    /**
     * Paints the component. This method calls the {@code paint} method of this Plot's {@link Grf}
     * to (re)paint all the graphics caused by any methods called on this Plot since its creation or
     * the last call of {@link #clear()}. It should normally be invoked by the {@code
     * paintComponent} method of the {@code JComponent} which holds this Plot.
     *
     * @param g the graphics context into which to paint the graphics
     */
    public void paint(Graphics g) {
        grfobj.paint(g);
    }

    /**
     * Clears the component. This method calls the {@code clear} method of this Plot's {@link Grf}
     * to reset the list of items painted by {@link #paint}. It does not erase any graphics from the
     * screen, but an immediately following call of {@code paint} draws nothing.
     */
    public void clear() {
        grfobj.clear();
    }

    /**
     * Gets the Grf object which implements the graphics. By default this is a {@link DefaultGrf},
     * but custom implementations of the Grf interface may be written and substituted if required.
     *
     * @return the Grf object which is used for plotting
     */
    public Grf getGrf() {
        return grfobj;
    }

    /**
     * Sets the Grf object which implements the graphics. By default this is a {@link DefaultGrf},
     * but custom implementations of the Grf interface may be written and substituted if required.
     *
     * @param grf the Grf object to use for plotting
     */
    public void setGrf(Grf grf) {
        grfobj = grf;
    }

    /**
     * Starts a graphics buffering context, by calling {@link Grf#bBuf}. What that does depends on
     * the Grf: it may hold back the graphics drawn until the matching call of {@link #eBuf}.
     *
     * @throws AstException with status {@code AST__GRFER} if the Grf reports an error
     */
    @SuppressWarnings("PMD.AvoidCatchingGenericException") // Grf's methods throw Exception.
    public void bBuf() {
        try {
            grfobj.bBuf();
        } catch (Exception e) {
            throw grfError("astGBBuf", "astBBuf", e);
        }
    }

    /**
     * Ends the graphics buffering context the last {@link #bBuf} started, by calling {@link
     * Grf#eBuf}.
     *
     * @throws AstException with status {@code AST__GRFER} if the Grf reports an error
     */
    @SuppressWarnings("PMD.AvoidCatchingGenericException") // Grf's methods throw Exception.
    public void eBuf() {
        try {
            grfobj.eBuf();
        } catch (Exception e) {
            throw grfError("astGEBuf", "astEBuf", e);
        }
    }

    /**
     * The error an exception thrown by one of the Plot's Grf calls becomes: status {@code
     * AST__GRFER}, the message C gives and the Grf's exception as the cause.
     *
     * @param grfCall the name of the C graphics function, such as {@code astGLine}
     * @param method the name of the method that was drawing
     * @param cause what the Grf threw
     */
    AstException grfError(String grfCall, String method, Throwable cause) {
        AstException e =
                Ast.err(AstException.AST__GRFER, method + "(" + astClass() + "): Graphics error in " + grfCall + ". ");
        e.initCause(cause);
        return e;
    }

    /** Completes a copy as C's {@code Copy} (plot.c) does: the attributes, clipping and tick values are copied. */
    @Override
    void deepCopy() {
        super.deepCopy();
        bbox = bbox.clone();
        clipRegion = clipRegion == null ? null : clipRegion.copy();
        majorTicks = copyRows(majorTicks);
        minorTicks = copyRows(minorTicks);
        attrs = attrs.copy();
        used = used.copy();
        draw = draw.copy();
    }

    private static double[][] copyRows(double[][] rows) {
        double[][] out = new double[rows.length][];
        for (int i = 0; i < rows.length; i++) {
            out[i] = rows[i].clone();
        }
        return out;
    }

    @Override
    String dumpComment() {
        return "Provide facilities for 2D graphical output";
    }

    @Override
    void dump(NativeNode node) {
        super.dump(node);
        PlotSerial.dump(this, node);
    }

    // ------------------------------------------------------------------
    // Frames, and transforming points
    // ------------------------------------------------------------------

    /**
     * Removes a Frame, as {@link FrameSet#removeFrame} does. If the Plot has a clipping region,
     * removing its Frame removes the clipping region, and removing a Frame before it keeps it on
     * the same Frame (C's {@code RemoveFrame}, plot.c).
     *
     * @param iframe the index of the Frame, or {@link #AST__BASE} or {@link #AST__CURRENT}
     * @throws AstException as {@link FrameSet#removeFrame}
     */
    @Override
    public void removeFrame(int iframe) {
        int ifrm = validateFrameIndex(iframe, "astRemoveFrame");
        super.removeFrame(iframe);
        if (clipRegion != null) {
            if (ifrm < clipRegion.frame) {
                clipRegion = new ClipRegion(clipRegion.frame - 1, clipRegion.lbnd, clipRegion.ubnd);
            } else if (ifrm == clipRegion.frame) {
                clipRegion = null;
            }
        }
    }

    /**
     * This Plot cast into the class of another Frame (C's {@code Cast}, frameset.c, which a Plot
     * inherits): a copy of the Plot for a Plot, a plain FrameSet of copies of its Frames and Mappings
     * for any other FrameSet, and otherwise the current Frame cast into the class of {@code obj}.
     */
    @Override
    Frame cast(Frame obj) {
        if (obj instanceof Plot3D) {
            return null;
        }
        if (obj instanceof Plot) {
            return (Frame) copy();
        }
        if (obj instanceof FrameSet) {
            if (obj.getClass() != FrameSet.class) {
                return null;
            }
            FrameSet plain = (FrameSet) new FrameSet(this).copy();
            plain.castCopyFrom(this);
            return plain;
        }
        return getFrame(AST__CURRENT).cast(obj);
    }

    /**
     * Transforms points through the Plot: through its FrameSet, then, going forward, normalising
     * them in the current Frame, then setting those outside the clipping region bad (C's {@code
     * Transform} (plot.c), which calls {@code Trans} with normalisation).
     */
    @Override
    void kernel(double[][] in, int npoint, boolean forward, double[][] out, double bad) {
        double[][] result = trans(null, null, in, npoint, forward, true);
        for (int c = 0; c < result.length; c++) {
            double[] from = result[c];
            double[] to = out[c];
            for (int p = 0; p < npoint; p++) {
                to[p] = orBad(from[p], bad);
            }
        }
    }

    /**
     * C's {@code Trans} (plot.c): transforms points through {@code mapping}, the Plot's base to
     * current Mapping or one standing for it (the Plot's own Mapping if null), normalising forward
     * results in {@code frm} (the current Frame if null) when {@code norm} is set, then setting
     * points outside the clipping region bad. The input is not changed: where C normalises the
     * caller's input in place, a copy is normalised.
     *
     * @return the transformed points, {@code [ncoord][npoint]}
     */
    final double[][] trans(Frame frm, Mapping mapping, double[][] in, int npoint, boolean forward, boolean norm) {
        double[][] result;
        if (mapping == null) {
            result = new double[forward ? getNout() : getNin()][npoint];
            super.kernel(in, npoint, forward, result, AST__BAD);
        } else {
            result = mapping.transform(in, npoint, forward);
        }
        int ncoord = result.length;
        if (forward && norm) {
            normalise(frm != null ? frm : getFrame(AST__CURRENT), result, npoint);
        }
        if (clipRegion == null) {
            return result;
        }
        ClipRegion clip = clipRegion;
        int clipFrame = validateFrameIndex(clip.frame, "astTransform");
        Frame fr = getFrame(clipFrame);
        int naxes = fr.getNaxes();
        if (naxes != clip.lbnd.length) {
            throw Ast.err(
                    AstException.AST__CLPAX,
                    "astTransform(" + astClass() + "): The supplied " + astClass() + " specifies clipping in "
                            + clip.lbnd.length + " dimensions, but the clipping Frame ('" + fr.rawTitle() + "') has "
                            + naxes + " axes.");
        }
        // The positions in the clipping Frame. C uses the input or result PointSet itself when the
        // clipping Frame is the base or current Frame, and so normalises the caller's input in
        // place; a copy is normalised here. Going backwards with the base Frame clipping, the
        // result itself is normalised, which the caller receives normalised, as from C.
        int base = getBase();
        int current = getCurrent();
        boolean clipNorm = true;
        double[][] clipPts;
        if (clipFrame == base) {
            if (forward) {
                clipPts = copyColumns(in, npoint);
            } else {
                normalise(fr, result, npoint);
                clipNorm = false;
                clipPts = copyColumns(result, npoint);
            }
        } else if (clipFrame == current) {
            if (forward) {
                if (norm) {
                    clipNorm = false;
                }
                clipPts = copyColumns(result, npoint);
            } else {
                clipPts = copyColumns(in, npoint);
            }
        } else {
            Mapping map = getMapping(forward ? AST__CURRENT : AST__BASE, clipFrame);
            clipPts = map.transform(result, npoint, true);
        }
        if (clipNorm) {
            normalise(fr, clipPts, npoint);
        }
        boolean clipOr = scalar(Scalar.CLIPOP) != 0;
        // C sets the first naxes output coordinates bad, which are all of them only when the
        // clipping Frame has as many axes as the current Frame.
        int nbad = Math.min(naxes, ncoord);
        for (int j = 0; j < npoint; j++) {
            boolean clipit = clipOr;
            for (int i = 0; i < naxes; i++) {
                double axval = clipPts[i][j];
                if (axval == AST__BAD) {
                    clipit = true;
                    break;
                }
                double lbnd = clip.lbnd[i];
                double ubnd = clip.ubnd[i];
                boolean axin = lbnd <= ubnd ? axval >= lbnd && axval <= ubnd : axval < ubnd || axval > lbnd;
                if (axin && clipOr) {
                    clipit = false;
                    break;
                } else if (!axin && !clipOr) {
                    clipit = true;
                    break;
                }
            }
            if (clipit) {
                for (int i = 0; i < nbad; i++) {
                    result[i][j] = AST__BAD;
                }
            }
        }
        return result;
    }

    /** Normalises each of {@code npoint} points in {@code frm}, in place. */
    private static void normalise(Frame frm, double[][] pts, int npoint) {
        double[] work = new double[pts.length];
        for (int j = 0; j < npoint; j++) {
            for (int i = 0; i < pts.length; i++) {
                work[i] = pts[i][j];
            }
            frm.norm(work);
            for (int i = 0; i < pts.length; i++) {
                pts[i][j] = work[i];
            }
        }
    }

    private static double[][] copyColumns(double[][] pts, int npoint) {
        double[][] out = new double[pts.length][];
        for (int i = 0; i < pts.length; i++) {
            out[i] = Arrays.copyOf(pts[i], npoint);
        }
        return out;
    }

    /**
     * Sets the clipping region. Graphics are clipped at the edge of the plotting area as the Clip
     * attribute says; this clips positions as well, in addition to that: a position whose
     * coordinates in the chosen Frame fall outside the bounds is bad when transformed, and a drawing
     * method draws nothing there.
     *
     * @param iframe the index of the Frame in which the bounds are given, {@link #AST__BASE} or
     *     {@link #AST__CURRENT}; {@link #AST__NOFRAME} removes the clipping region, and the bounds
     *     are then ignored
     * @param lbnd the lower bound on each axis of the clipping Frame of the region to remain visible;
     *     {@code AST__BAD} leaves the axis unbounded below
     * @param ubnd the upper bound on each axis of the clipping Frame; {@code AST__BAD} leaves the
     *     axis unbounded above
     * @throws IllegalArgumentException if an array has fewer elements than the clipping Frame has
     *     axes
     * @throws AstException if the base Frame of the Plot does not have two axes or the Frame index
     *     is invalid
     */
    public void clip(int iframe, double[] lbnd, double[] ubnd) {
        int naxes = getNin();
        if (naxes != 2) {
            throw Ast.err(
                    AstException.AST__NAXIN,
                    "astClip(" + astClass() + "): Number of axes (" + naxes
                            + ") in the base Frame of the supplied " + astClass()
                            + " is invalid - this number should be 2.");
        }
        if (iframe == AST__NOFRAME) {
            clipRegion = null;
            return;
        }
        Objects.requireNonNull(lbnd, "lbnd");
        Objects.requireNonNull(ubnd, "ubnd");
        int ifrm = validateFrameIndex(iframe, "astClip");
        int n = getFrame(ifrm).getNaxes();
        if (lbnd.length < n || ubnd.length < n) {
            throw new IllegalArgumentException("lbnd and ubnd must each have " + n + " elements");
        }
        double[] lo = Arrays.copyOf(lbnd, n);
        double[] hi = Arrays.copyOf(ubnd, n);
        for (int i = 0; i < n; i++) {
            if (lo[i] == AST__BAD) {
                lo[i] = -Double.MAX_VALUE;
            }
            if (hi[i] == AST__BAD) {
                hi[i] = Double.MAX_VALUE;
            }
        }
        clipRegion = new ClipRegion(ifrm, lo, hi);
    }

    // ------------------------------------------------------------------
    // Drawing
    // ------------------------------------------------------------------

    /** The Grf the Plot draws through. */
    final Grf grf() {
        return grfobj;
    }

    /** Whether the Plot draws in invisible ink. */
    final boolean invisible() {
        return scalar(Scalar.INVISIBLE) != 0;
    }

    /** Whether escape sequences in text are interpreted. */
    final boolean escape() {
        return scalar(Scalar.ESCAPE) != 0;
    }

    /** The Clip attribute: bit 0 clips curves and bit 1 clips markers. */
    final int clip() {
        return (int) scalar(Scalar.CLIP);
    }

    /** Whether an axis of the graphics Frame is mapped logarithmically; the axis is numbered from 1. */
    final boolean logPlot(int axis) {
        return axisValue(AxisAttr.LOGPLOT, axis) != 0;
    }

    /** Whether the ticks of an axis are spaced logarithmically; the axis is numbered from 1. */
    final boolean logTicks(int axis) {
        return axisValue(AxisAttr.LOGTICKS, axis) != 0;
    }

    /**
     * C's {@code Fset2D( this, AST__CURRENT )}: a copy of the Plot whose current Frame has two
     * axes, made from the first two of the current Frame's axes if it has more; null if it has two
     * or fewer, when C uses the Plot itself.
     */
    final Plot fset2DCurrent() {
        if (getFrame(AST__CURRENT).getNaxes() <= 2) {
            return null;
        }
        Plot copy = (Plot) copy();
        fset2D(copy, false);
        return copy;
    }

    /**
     * Gives the drawing state to a reduced copy of this Plot made by {@link #fset2DCurrent}, so
     * that what it draws is recorded as if this Plot drew it. The pushed text attributes, the
     * position of the last {@code %h} escape and the tick marks stay with this Plot.
     */
    final void lendDrawState(Plot copy) {
        PlotDrawState d = draw;
        draw = new PlotDrawState();
        draw.gat = d.gat;
        draw.hmarkX = d.hmarkX;
        draw.hmarkY = d.hmarkY;
        draw.ticks = d.ticks;
        d.gat = new java.util.ArrayList<>();
        d.ticks = new PlotDrawState.DrawnTicks();
        copy.draw = d;
    }

    /** Takes back the drawing state lent to {@code copy}. */
    final void returnDrawState(Plot copy) {
        PlotDrawState d = copy.draw;
        d.gat = draw.gat;
        d.hmarkX = draw.hmarkX;
        d.hmarkY = draw.hmarkY;
        d.ticks = draw.ticks;
        draw = d;
    }

    /**
     * Draws a border round the regions of the plotting area that hold valid physical coordinates.
     *
     * @throws AstException if the border cannot be drawn
     */
    public void border() {
        drawBorder();
    }

    /**
     * C's {@code astBorder}: draws the border and says whether any invalid coordinates were found.
     */
    boolean drawBorder() {
        String saved = draw.method;
        draw.begin("astBorder");
        try {
            return PlotBorder.border(this);
        } finally {
            draw.method = saved;
        }
    }

    /**
     * Gets the bounding box of the graphics the last drawing method produced.
     *
     * @return the box in graphics coordinates
     * @throws AstException if the box cannot be found
     */
    public Rectangle2D boundingBox() {
        PlotCurves.checkBase2D(this, "astBoundingBox");
        float[] lbnd = draw.boxpLbnd;
        float[] ubnd = draw.boxpUbnd;
        return new Rectangle2D.Float(lbnd[0], lbnd[1], ubnd[0] - lbnd[0], ubnd[1] - lbnd[1]);
    }

    /**
     * Draws a geodesic curve between two positions in the physical coordinate system.
     *
     * @param start the position at which the curve starts, one value for each axis of the current Frame
     * @param finish the position at which the curve ends
     * @throws AstException if the curve cannot be drawn
     */
    public void curve(double[] start, double[] finish) {
        int naxes = getNaxes();
        checkArrayLength(start, naxes, "start");
        checkArrayLength(finish, naxes, "finish");
        String saved = draw.method;
        draw.begin("astCurve");
        try {
            PlotCurves.curve(this, start, finish);
        } finally {
            draw.method = saved;
        }
    }

    /** Checks an array argument as jniast does: a null array or one with too few elements is refused. */
    private static void checkArrayLength(double[] array, int min, String name) {
        Objects.requireNonNull(array, name);
        if (array.length < min) {
            throw new IllegalArgumentException(name + " must have at least " + min + " elements");
        }
    }

    /**
     * Draws a general curve defined by a Mapping.
     *
     * @param map the Mapping from one input to the physical coordinates of the curve
     * @throws AstException if the curve cannot be drawn
     */
    public void genCurve(Mapping map) {
        Objects.requireNonNull(map, "map");
        String saved = draw.method;
        draw.begin("astGenCurve");
        try {
            PlotCurves.genCurve(this, map);
        } finally {
            draw.method = saved;
        }
    }

    /**
     * Draws a grid of coordinate values with annotated axes.
     *
     * @throws AstException if the grid cannot be drawn
     */
    public void grid() {
        drawGrid(!invisible());
    }

    /** Draws the grid, or without {@code ink} only works it out. */
    final void drawGrid(boolean ink) {
        String saved = draw.method;
        draw.begin("astGrid");
        try {
            PlotGrid.grid(this, ink);
        } finally {
            draw.method = saved;
        }
    }

    /**
     * Draws a grid line, a curve of constant value on one axis.
     *
     * @param axis the axis whose value is varied, numbered from 1
     * @param start the position at which the line starts
     * @param length the length of the line, in the units of the axis
     * @throws AstException if the line cannot be drawn
     */
    public void gridLine(int axis, double[] start, double length) {
        String saved = draw.method;
        draw.begin("astGridLine");
        try {
            PlotCurves.gridLine(this, axis, start, length);
        } finally {
            draw.method = saved;
        }
    }

    /**
     * Draws a set of markers.
     *
     * @param nmark the number of markers
     * @param ncoord the number of coordinates for each marker
     * @param in the positions, {@code in[ncoord][nmark]}
     * @param type the type of marker, an integer code whose meaning the graphics system defines
     * @throws AstException if the markers cannot be drawn
     */
    public void mark(int nmark, int ncoord, double[][] in, int type) {
        double[][] columns = checkPositions(nmark, ncoord, in);
        String saved = draw.method;
        draw.begin("astMark");
        try {
            PlotCurves.mark(this, nmark, columns, type);
        } finally {
            draw.method = saved;
        }
    }

    /**
     * Checks a {@code [ncoord][n]} array of positions as jniast does, and copies the first {@code n}
     * values of the first {@code ncoord} axes.
     */
    static double[][] checkPositions(int n, int ncoord, double[][] in) {
        Objects.requireNonNull(in, "in");
        if (n < 0) {
            // C's astPointSet refuses the count when the positions are put in a PointSet.
            throw Ast.err(
                    AstException.AST__NPTIN, "astInitPointSet(PointSet): Number of points (" + n + ") is not valid.");
        }
        if (in.length < ncoord) {
            throw new IllegalArgumentException("in must have at least " + ncoord + " elements");
        }
        double[][] columns = new double[ncoord][];
        for (int i = 0; i < ncoord; i++) {
            checkArrayLength(in[i], n, "in[" + i + "]");
            columns[i] = Arrays.copyOf(in[i], n);
        }
        return columns;
    }

    /**
     * Draws a series of connected geodesic curves.
     *
     * @param npoint the number of points
     * @param ncoord the number of coordinates for each point
     * @param in the positions, {@code in[ncoord][npoint]}
     * @throws AstException if the curves cannot be drawn
     */
    public void polyCurve(int npoint, int ncoord, double[][] in) {
        double[][] columns = checkPositions(npoint, ncoord, in);
        String saved = draw.method;
        draw.begin("astPolyCurve");
        try {
            PlotCurves.polyCurve(this, npoint, ncoord, columns);
        } finally {
            draw.method = saved;
        }
    }

    /**
     * Draws a character string at a given position.
     *
     * @param text the text to draw
     * @param pos the position, one value for each axis of the current Frame
     * @param up the direction of the text's up vector in graphics coordinates, {@code {x, y}}
     * @param just the justification, two characters: vertical ({@code T}, {@code C}, {@code B} or
     *     {@code M}) then horizontal ({@code L}, {@code C} or {@code R})
     * @throws AstException if the text cannot be drawn
     */
    public void text(String text, double[] pos, float[] up, String just) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(just, "just");
        if (up.length < 2) {
            throw new IllegalArgumentException("up must have 2 elements");
        }
        String saved = draw.method;
        draw.begin("astText");
        try {
            PlotText.text(this, text, pos, up, just);
        } finally {
            draw.method = saved;
        }
    }

    /**
     * Draws the outline of a Region.
     *
     * @param region the Region
     * @throws AstException if the outline cannot be drawn
     */
    public void regionOutline(Region region) {
        Objects.requireNonNull(region, "region");
        int ibase = getBase();
        FrameSet fs;
        try {
            fs = convert(region, " ");
        } finally {
            setBase(ibase);
        }
        if (fs == null) {
            throw Ast.err(
                    AstException.AST__NOCNV,
                    "astRegionOutline(" + astClass() + "): Cannot find a mapping from the " + getNout()
                            + "-dimensional Plot coordinate system (" + rawTitle() + ") to the "
                            + region.getNout() + "-dimensional Region coordinate system (" + region.rawTitle()
                            + ").");
        }
        int icurr = getCurrent();
        int nframe = getNframe();
        Mapping map = fs.getMapping(AST__BASE, AST__CURRENT);
        try {
            // On a Plot3D this can fail with the Region already added.
            addFrame(icurr, map, region);
            drawBorder();
        } finally {
            setCurrent(icurr);
            if (getNframe() > nframe) {
                removeFrame(nframe + 1);
            }
        }
    }

    // ------------------------------------------------------------------
    // Attributes: the strings C's attribute functions read
    // ------------------------------------------------------------------

    @Override
    String getAttrib(String attrib) {
        String value = PlotStrings.get(this, attrib);
        return value != null ? value : super.getAttrib(attrib);
    }

    @Override
    void setAttrib(String attrib, String value) {
        if (!PlotStrings.set(this, attrib, value)) {
            super.setAttrib(attrib, value);
        }
    }

    @Override
    boolean testAttrib(String attrib) {
        int set = PlotStrings.test(this, attrib);
        return set == PlotStrings.NOT_PLOT ? super.testAttrib(attrib) : set != 0;
    }

    @Override
    void clearAttrib(String attrib) {
        if (!PlotStrings.clear(this, attrib)) {
            super.clearAttrib(attrib);
        }
    }

    /**
     * The values a grid records for the attributes left unset: C's {@code GetUsed*} functions run
     * {@code astGrid} with Ink off when an attribute that is not set is asked for, and read the
     * values it records.
     *
     * @throws AstException if the grid cannot be worked out
     */
    PlotUsed usedValues() {
        drawGrid(false);
        return used;
    }

    // ------------------------------------------------------------------
    // Attributes: the typed accessors C's astGet<Attribute> functions give
    // ------------------------------------------------------------------

    /** The value of a Plot-wide attribute, or its default if it is not set. */
    final double scalar(Scalar a) {
        return attrs.get(a);
    }

    final boolean testScalar(Scalar a) {
        return attrs.test(a);
    }

    /**
     * Sets a Plot-wide attribute as C's setter does: a flag is stored as 0 or 1, Tol is clamped to
     * 1.0e-7 to 1.0, Clip must be 0 to 3, and a floating-point value that is {@code AST__BAD} leaves
     * the attribute unset.
     *
     * @throws AstException with status {@code AST__ATTIN} if Clip is invalid
     */
    void setScalar(Scalar a, double value) {
        switch (a.kind) {
            case FLAG:
                attrs.set(a, value != 0 ? 1 : 0);
                break;
            case INT:
                if (value < 0 || value > 3) {
                    throw Ast.err(
                            AstException.AST__ATTIN,
                            "astSetClip(Plot): Invalid value " + (int) value + " supplied for Clip attribute");
                }
                attrs.set(a, value);
                break;
            case DOUBLE:
                if (a == Scalar.TOL) {
                    // C's astMIN( astMAX( value, 1.0E-7 ), 1.0 ).
                    double t = value > 1.0e-7 ? value : 1.0e-7;
                    attrs.set(a, t < 1.0 ? t : 1.0);
                } else if (value == AST__BAD) {
                    attrs.clear(a);
                } else {
                    attrs.set(a, value);
                }
                break;
            case NAME:
                attrs.set(a, value);
                break;
            default:
                throw Ast.err(AstException.AST__INTER, "astSet: unexpected attribute kind " + a.kind + ".");
        }
    }

    void clearScalar(Scalar a) {
        attrs.clear(a);
    }

    /**
     * The 0-based index of a 1-based axis of a per-axis attribute (the check of C's accessor
     * macros). C checks only against the number of inputs and then indexes arrays of three, reading
     * past them for a fourth axis of a Plot with more inputs; this stops at three.
     *
     * @param op {@code Set}, {@code Get}, {@code Test} or {@code Clear}
     * @throws AstException with status {@code AST__AXIIN} if the axis is out of range
     */
    final int attrAxis(String op, String name, int axis) {
        int nin = Math.min(getNin(), PlotAttrs.NAX);
        if (axis < 1 || axis > nin) {
            throw Ast.err(
                    AstException.AST__AXIIN,
                    "ast" + op + name + "(" + astClass() + "): Index (" + axis + ") is invalid for attribute " + name
                            + " - it should be in the range 1 to " + nin + ".");
        }
        return axis - 1;
    }

    /** The axis of LogPlot, which C checks against 2 rather than the number of inputs. */
    private int logPlotAxis(String op, int axis) {
        if (axis < 1 || axis > 2) {
            throw Ast.err(
                    AstException.AST__AXIIN,
                    "ast" + op + "LogPlot(" + astClass() + "): Index (" + axis
                            + ") is invalid for attribute LogPlot - it should be in the range 1 to 2.");
        }
        return axis - 1;
    }

    /**
     * The value of a per-axis attribute (C's {@code astGet<Attribute>}): the stored value, or the
     * default, which for LabelUnits, LogTicks, LogLabel, TextLabGap and Edge depends on other
     * state. For an attribute whose default a grid works out, this is the fixed default.
     *
     * @param axis the axis, numbered from 1
     */
    double axisValue(AxisAttr a, int axis) {
        int i = attrAxis("Get", a.cName, axis);
        if (attrs.test(a, i)) {
            return attrs.get(a, i);
        }
        switch (a) {
            case LABELUNITS:
                return defaultLabelUnits(i) ? 1 : 0;
            case LOGTICKS:
                return axisValue(AxisAttr.LOGPLOT, axis) != 0 ? 1 : 0;
            case LOGLABEL:
                return axisValue(AxisAttr.LOGTICKS, axis);
            case TEXTLABGAP:
                return scalar(Scalar.TEXTGAPTYPE) == 1 ? 0.07 : 0.01;
            case EDGE:
                return i == 0 ? 3 : 0;
            default:
                return a.dflt;
        }
    }

    /**
     * The default of LabelUnits (C's {@code GetLabelUnits}): false for an axis of a SkyFrame that
     * represents ICRS, FK4, FK5, apparent geocentric, ecliptic, galactic or supergalactic
     * coordinates, whose units the numerical labels show, and true otherwise.
     */
    private boolean defaultLabelUnits(int axis0) {
        Frame fr = getFrame(AST__CURRENT);
        // The current Frame may be a CmpFrame, so find the primary Frame that holds the axis.
        Frame prim = fr.primaryFrame(axis0 + 1, new int[1]);
        if (prim instanceof SkyFrame) {
            int system = ((SkyFrame) prim).systemValue();
            return !(system == SkyFrame.AST__ICRS
                    || system == SkyFrame.AST__FK4
                    || system == SkyFrame.AST__FK4_NO_E
                    || system == SkyFrame.AST__FK5
                    || system == SkyFrame.AST__GAPPT
                    || system == SkyFrame.AST__ECLIPTIC
                    || system == SkyFrame.AST__GALACTIC
                    || system == SkyFrame.AST__SUPERGALACTIC);
        }
        return true;
    }

    final boolean testAxisValue(AxisAttr a, int axis) {
        int i = attrAxis("Test", a.cName, axis);
        return attrs.test(a, i);
    }

    /**
     * Sets a per-axis attribute as C's setter does: a flag is stored as 0 or 1, MinTick is at least
     * 1, and a floating-point value that is {@code AST__BAD} leaves the attribute unset. Setting
     * LogPlot remaps the graphics Frame.
     *
     * @param axis the axis, numbered from 1
     */
    void setAxisValue(AxisAttr a, int axis, double value) {
        if (a == AxisAttr.LOGPLOT) {
            applyLogPlot(axis, value != 0);
            return;
        }
        int i = attrAxis("Set", a.cName, axis);
        switch (a.kind) {
            case FLAG:
                attrs.set(a, i, value != 0 ? 1 : 0);
                break;
            case INT:
                attrs.set(a, i, Math.max(1, (int) value));
                break;
            case NAME:
                attrs.set(a, i, value);
                break;
            case DOUBLE:
                if (value == AST__BAD) {
                    attrs.clear(a, i);
                } else {
                    attrs.set(a, i, value);
                }
                break;
            default:
                throw Ast.err(AstException.AST__INTER, "astSet: unexpected attribute kind " + a.kind + ".");
        }
    }

    /** Clears a per-axis attribute; clearing LogPlot remaps the graphics Frame if its value changes. */
    void clearAxisValue(AxisAttr a, int axis) {
        if (a == AxisAttr.LOGPLOT) {
            clearLogPlot(axis);
            return;
        }
        int i = attrAxis("Clear", a.cName, axis);
        attrs.clear(a, i);
    }

    /**
     * Sets LogPlot (C's {@code SetLogPlot}), remapping the graphics Frame if the value changes.
     * C keeps the integer a dump gave when the value is unchanged.
     */
    private void applyLogPlot(int axis, boolean value) {
        int i = logPlotAxis("Set", axis);
        int oldval = (int) axisValue(AxisAttr.LOGPLOT, axis);
        if (value != (oldval != 0)) {
            if (toggleLogLin(axis, oldval != 0)) {
                attrs.set(AxisAttr.LOGPLOT, i, oldval == 0 ? 1 : 0);
            }
        } else {
            attrs.set(AxisAttr.LOGPLOT, i, oldval);
        }
    }

    /** Clears LogPlot (C's {@code ClearLogPlot}), remapping the graphics Frame if its value changes. */
    private void clearLogPlot(int axis) {
        int i = logPlotAxis("Clear", axis);
        if (!attrs.test(AxisAttr.LOGPLOT, i)) {
            return;
        }
        int oldval = (int) attrs.get(AxisAttr.LOGPLOT, i);
        attrs.clear(AxisAttr.LOGPLOT, i);
        boolean newval = axisValue(AxisAttr.LOGPLOT, axis) != 0;
        if ((oldval != 0) != newval && !toggleLogLin(axis, oldval != 0)) {
            attrs.set(AxisAttr.LOGPLOT, i, oldval);
        }
    }

    /**
     * Remaps the graphics Frame so that {@code axis} becomes linearly related to the plot box if
     * {@code islog}, or logarithmically if not (C's {@code ToggleLogLin}).
     *
     * @param axis the axis, numbered from 1
     * @return whether it could: not when the plot box's range on the axis includes zero
     */
    private boolean toggleLogLin(int axis, boolean islog) {
        double g1;
        double g2;
        double b1;
        double b2;
        if (axis == 1) {
            g1 = xrev ? xhi : xlo;
            g2 = xrev ? xlo : xhi;
            b1 = bbox[0];
            b2 = bbox[2];
        } else {
            g1 = yrev ? yhi : ylo;
            g2 = yrev ? ylo : yhi;
            b1 = bbox[1];
            b2 = bbox[3];
        }
        // The limits are bad if this Plot was read from a dump of a Plot made before the LogPlot
        // attributes were added.
        if (!(b1 != AST__BAD && b2 != AST__BAD && g1 != g2 && b1 != b2 && b1 * b2 > 0.0)) {
            return false;
        }
        WinMap linmap = new WinMap(1, new double[] {g1}, new double[] {g2}, new double[] {b1}, new double[] {b2});
        double c = Math.log10(b1 / b2);
        double a = (g1 - g2) / c;
        String fwd;
        String inv;
        if (b1 > 0.0) {
            double b = (g2 * Math.log10(b1) - g1 * Math.log10(b2)) / c;
            fwd = "b=pow(10,(g-" + g17(b) + ")/" + g17(a) + ")";
            inv = "g=" + g17(a) + "*log10(b)+" + g17(b);
        } else {
            double b = (g2 * Math.log10(-b1) - g1 * Math.log10(-b2)) / c;
            fwd = "b=-pow(10,(g-" + g17(b) + ")/" + g17(a) + ")";
            inv = "g=" + g17(a) + "*log10(-b)+" + g17(b);
        }
        MathMap logmap = new MathMap(1, 1, new String[] {fwd}, new String[] {inv});
        logmap.set("SimpFI=1,SimpIF=1");
        Mapping remap1;
        if (islog) {
            linmap.invert();
            remap1 = new CmpMap(logmap, linmap, true);
        } else {
            logmap.invert();
            remap1 = new CmpMap(linmap, logmap, true);
        }
        UnitMap unitmap = new UnitMap(1);
        Mapping remap2 = axis == 1 ? new CmpMap(remap1, unitmap, false) : new CmpMap(unitmap, remap1, false);
        remapFrame(AST__BASE, remap2);
        return true;
    }

    private static String g17(double v) {
        return CFormat.format("%.17g", v);
    }

    // ------------------------------------------------------------------
    // Attributes of graphical elements
    // ------------------------------------------------------------------

    /**
     * The single element whose value a getter reports for {@code element}: the element itself, or
     * the first member of a group that has {@code a} set, else its first member (C's {@code GetUse*}).
     */
    private int styleSource(StyleAttr a, PlotElement element) {
        int[] ids = element.members(getNin());
        for (int id : ids) {
            if (attrs.test(a, id)) {
                return id;
            }
        }
        return ids[0];
    }

    /**
     * The value of a style attribute of an element, or of a group of elements: the first member
     * that has it set, else the default of 1.
     */
    final double styleValue(StyleAttr a, PlotElement element) {
        Double v = attrs.get(a, styleSource(a, element));
        return v != null ? v : 1.0;
    }

    /** Whether a style attribute is set for an element, or for every member of a group. */
    final boolean testStyle(StyleAttr a, PlotElement element) {
        for (int id : element.members(getNin())) {
            if (!attrs.test(a, id)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Sets a style attribute of an element, or of each member of a group, as C's setters do: -1 for
     * an integer value and {@code AST__BAD} for a floating-point one leave it unset, and a zero
     * Width or Size is refused, with a message that names a Plot whatever the class, as C's does.
     *
     * @throws AstException with status {@code AST__ATTIN} if a Width or Size is zero
     */
    void setStyle(StyleAttr a, PlotElement element, double value) {
        for (int id : element.members(getNin())) {
            if (a.real) {
                if (value == 0.0) {
                    throw Ast.err(
                            AstException.AST__ATTIN,
                            "astSet" + a.cName + "(Plot):" + (a == StyleAttr.WIDTH ? "" : " ")
                                    + "Invalid zero value supplied for " + a.cName + "("
                                    + PlotElement.at(id).item()
                                    + ") attribute");
                }
                if (value == AST__BAD) {
                    attrs.clear(a, id);
                } else {
                    attrs.set(a, id, value);
                }
            } else if (value == -1) {
                attrs.clear(a, id);
            } else {
                attrs.set(a, id, value);
            }
        }
    }

    /** Clears a style attribute of an element, or of each member of a group. */
    void clearStyle(StyleAttr a, PlotElement element) {
        for (int id : element.members(getNin())) {
            attrs.clear(a, id);
        }
    }

    // ------------------------------------------------------------------
    // Typed accessors for the drawing code
    // ------------------------------------------------------------------

    /** The plotting tolerance. */
    final double tol() {
        return scalar(Scalar.TOL);
    }

    /** The colour of an element. */
    final int colour(PlotElement element) {
        return (int) styleValue(StyleAttr.COLOUR, element);
    }

    /** The line style of an element. */
    final int style(PlotElement element) {
        return (int) styleValue(StyleAttr.STYLE, element);
    }

    /** The font of an element. */
    final int font(PlotElement element) {
        return (int) styleValue(StyleAttr.FONT, element);
    }

    /** The line width of an element. */
    final double width(PlotElement element) {
        return styleValue(StyleAttr.WIDTH, element);
    }

    /** The size of an element. */
    final double size(PlotElement element) {
        return styleValue(StyleAttr.SIZE, element);
    }

    // ------------------------------------------------------------------
    // The accessors of jniast's Plot
    // ------------------------------------------------------------------

    /** Checks an axis number against the number of axes, as jniast's accessors do. */
    private void checkAxis(int axis) {
        int naxes = getNaxes();
        if (axis < 1 || axis > naxes) {
            throw new IndexOutOfBoundsException("axis value " + axis + " is not in the range 1.." + naxes);
        }
    }

    /**
     * Gets the Border attribute: whether a border is drawn round the regions of valid coordinates when a grid is drawn.
     * The default is {@code true}.
     *
     * @return the attribute's value
     * @throws AstException if the value cannot be worked out
     */
    public boolean getBorder() {
        return getB("Border");
    }

    /**
     * Sets the Border attribute: whether a border is drawn round the regions of valid coordinates when a grid is drawn.
     *
     * @param border the new value
     * @throws AstException if the value is invalid
     */
    public void setBorder(boolean border) {
        setB("Border", border);
    }

    /**
     * Gets the Clip attribute: which graphics are clipped at the edges of the plotting area, as the sum of 1 for curves and 2 for markers; a value outside 0 to 3 is refused.
     * The default is {@code 1}.
     *
     * @return the attribute's value
     * @throws AstException if the value cannot be worked out
     */
    public int getClip() {
        return getI("Clip");
    }

    /**
     * Sets the Clip attribute: which graphics are clipped at the edges of the plotting area, as the sum of 1 for curves and 2 for markers; a value outside 0 to 3 is refused.
     *
     * @param clip the new value
     * @throws AstException if the value is invalid
     */
    public void setClip(int clip) {
        setI("Clip", clip);
    }

    /**
     * Gets the ClipOp attribute: whether a point is kept by the clipping region when any one of its axes is within bounds, rather than all of them.
     * The default is {@code false}.
     *
     * @return the attribute's value
     * @throws AstException if the value cannot be worked out
     */
    public boolean getClipOp() {
        return getB("ClipOp");
    }

    /**
     * Sets the ClipOp attribute: whether a point is kept by the clipping region when any one of its axes is within bounds, rather than all of them.
     *
     * @param clipOp the new value
     * @throws AstException if the value is invalid
     */
    public void setClipOp(boolean clipOp) {
        setB("ClipOp", clipOp);
    }

    /**
     * Gets the DrawTitle attribute: whether a grid is drawn with the current Frame's title.
     * The default is {@code true}.
     *
     * @return the attribute's value
     * @throws AstException if the value cannot be worked out
     */
    public boolean getDrawTitle() {
        return getB("DrawTitle");
    }

    /**
     * Sets the DrawTitle attribute: whether a grid is drawn with the current Frame's title.
     *
     * @param drawTitle the new value
     * @throws AstException if the value is invalid
     */
    public void setDrawTitle(boolean drawTitle) {
        setB("DrawTitle", drawTitle);
    }

    /**
     * Gets the Escape attribute: whether escape sequences in text change its appearance, rather than being drawn as text.
     * The default is {@code true}.
     *
     * @return the attribute's value
     * @throws AstException if the value cannot be worked out
     */
    public boolean getEscape() {
        return getB("Escape");
    }

    /**
     * Sets the Escape attribute: whether escape sequences in text change its appearance, rather than being drawn as text.
     *
     * @param escape the new value
     * @throws AstException if the value is invalid
     */
    public void setEscape(boolean escape) {
        setB("Escape", escape);
    }

    /**
     * Gets the Grid attribute: whether a grid covers the plotting area with curves of constant coordinate value, rather than marking only its edges with ticks.
     * The default is {@code false}.
     *
     * @return the attribute's value
     * @throws AstException if the value cannot be worked out
     */
    public boolean getGrid() {
        return getB("Grid");
    }

    /**
     * Sets the Grid attribute: whether a grid covers the plotting area with curves of constant coordinate value, rather than marking only its edges with ticks.
     *
     * @param grid the new value
     * @throws AstException if the value is invalid
     */
    public void setGrid(boolean grid) {
        setB("Grid", grid);
    }

    /**
     * Gets the Invisible attribute: whether graphics are drawn in invisible ink, so that only their extent, as reported by the bounding box, is found.
     * The default is {@code false}.
     *
     * @return the attribute's value
     * @throws AstException if the value cannot be worked out
     */
    public boolean getInvisible() {
        return getB("Invisible");
    }

    /**
     * Sets the Invisible attribute: whether graphics are drawn in invisible ink, so that only their extent, as reported by the bounding box, is found.
     *
     * @param invisible the new value
     * @throws AstException if the value is invalid
     */
    public void setInvisible(boolean invisible) {
        setB("Invisible", invisible);
    }

    /**
     * Gets the TickAll attribute: whether tick marks are drawn on all edges of the plotting area, rather than only the labelled ones.
     * The default is {@code true}.
     *
     * @return the attribute's value
     * @throws AstException if the value cannot be worked out
     */
    public boolean getTickAll() {
        return getB("TickAll");
    }

    /**
     * Sets the TickAll attribute: whether tick marks are drawn on all edges of the plotting area, rather than only the labelled ones.
     *
     * @param tickAll the new value
     * @throws AstException if the value is invalid
     */
    public void setTickAll(boolean tickAll) {
        setB("TickAll", tickAll);
    }

    /**
     * Gets the TitleGap attribute: the gap between the top of a grid and its title, as a fraction of the smaller dimension of the plotting area.
     * The default is {@code 0.05}.
     *
     * @return the attribute's value
     * @throws AstException if the value cannot be worked out
     */
    public double getTitleGap() {
        return getD("TitleGap");
    }

    /**
     * Sets the TitleGap attribute: the gap between the top of a grid and its title, as a fraction of the smaller dimension of the plotting area.
     *
     * @param titleGap the new value
     * @throws AstException if the value is invalid
     */
    public void setTitleGap(double titleGap) {
        setD("TitleGap", titleGap);
    }

    /**
     * Gets the Tol attribute: the plotting tolerance: the largest distance, as a fraction of the diagonal of the plotting area, by which a drawn curve may depart from the true one; a value outside 1.0e-7 to 1.0 is taken as the nearer of those.
     * The default is {@code 0.01}.
     *
     * @return the attribute's value
     * @throws AstException if the value cannot be worked out
     */
    public double getTol() {
        return getD("Tol");
    }

    /**
     * Sets the Tol attribute: the plotting tolerance: the largest distance, as a fraction of the diagonal of the plotting area, by which a drawn curve may depart from the true one; a value outside 1.0e-7 to 1.0 is taken as the nearer of those.
     *
     * @param tol the new value
     * @throws AstException if the value is invalid
     */
    public void setTol(double tol) {
        setD("Tol", tol);
    }

    /**
     * Gets the Labelling attribute: where a grid's numerical labels are put: {@code "exterior"}, round the edges of the plotting area, or {@code "interior"}, along curves inside it.
     * The default is {@code "exterior"}.
     *
     * @return the attribute's value
     * @throws AstException if the value cannot be worked out
     */
    public String getLabelling() {
        return getC("Labelling");
    }

    /**
     * Sets the Labelling attribute: where a grid's numerical labels are put: {@code "exterior"}, round the edges of the plotting area, or {@code "interior"}, along curves inside it.
     *
     * @param labelling the new value
     * @throws AstException if the value is invalid
     */
    public void setLabelling(String labelling) {
        setC("Labelling", labelling);
    }

    /**
     * Gets the DrawAxes attribute of an axis: whether a curve is drawn through the tick marks of an axis when they are inside the plotting area.
     * The default is {@code true}.
     *
     * @param axis the axis, numbered from 1
     * @return the attribute's value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value cannot be worked out
     */
    public boolean getDrawAxes(int axis) {
        checkAxis(axis);
        return getB("DrawAxes(" + axis + ")");
    }

    /**
     * Sets the DrawAxes attribute of an axis.
     *
     * @param axis the axis, numbered from 1
     * @param drawAxes the new value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value is invalid
     */
    public void setDrawAxes(int axis, boolean drawAxes) {
        checkAxis(axis);
        setB("DrawAxes(" + axis + ")", drawAxes);
    }

    /**
     * Gets the DrawAxes attribute of the first axis.
     *
     * @return the attribute's value
     * @throws AstException if the value cannot be worked out
     */
    public boolean getDrawAxes() {
        return getB("DrawAxes");
    }

    /**
     * Sets the DrawAxes attribute of every axis.
     *
     * @param drawAxes the new value
     * @throws AstException if the value is invalid
     */
    public void setDrawAxes(boolean drawAxes) {
        setB("DrawAxes", drawAxes);
    }

    /**
     * Gets the Edge attribute of an axis: the edge of the plotting area on which an axis's labels are put when labelling is exterior: {@code "left"}, {@code "top"}, {@code "right"} or {@code "bottom"}.
     * The default is {@code "bottom"} for axis 1 and {@code "left"} for axis 2, until a grid works out another.
     *
     * @param axis the axis, numbered from 1
     * @return the attribute's value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value cannot be worked out
     */
    public String getEdge(int axis) {
        checkAxis(axis);
        return getC("Edge(" + axis + ")");
    }

    /**
     * Sets the Edge attribute of an axis.
     *
     * @param axis the axis, numbered from 1
     * @param edge the new value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value is invalid
     */
    public void setEdge(int axis, String edge) {
        checkAxis(axis);
        setC("Edge(" + axis + ")", edge);
    }

    /**
     * Gets the Gap attribute of an axis: the gap between major tick marks on an axis, in the axis's coordinates; AST__BAD asks the Plot to choose.
     * The default is chosen by the grid.
     *
     * @param axis the axis, numbered from 1
     * @return the attribute's value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value cannot be worked out
     */
    public double getGap(int axis) {
        checkAxis(axis);
        return getD("Gap(" + axis + ")");
    }

    /**
     * Sets the Gap attribute of an axis.
     *
     * @param axis the axis, numbered from 1
     * @param gap the new value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value is invalid
     */
    public void setGap(int axis, double gap) {
        checkAxis(axis);
        setD("Gap(" + axis + ")", gap);
    }

    /**
     * Sets the Gap attribute of every axis.
     *
     * @param gap the new value
     * @throws AstException if the value is invalid
     */
    public void setGap(double gap) {
        setD("Gap", gap);
    }

    /**
     * Gets the LabelAt attribute of an axis: the value on the other axis at which an axis's numerical labels are put when labelling is interior; AST__BAD asks the Plot to choose.
     * The default is chosen by the grid.
     *
     * @param axis the axis, numbered from 1
     * @return the attribute's value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value cannot be worked out
     */
    public double getLabelAt(int axis) {
        checkAxis(axis);
        return getD("LabelAt(" + axis + ")");
    }

    /**
     * Sets the LabelAt attribute of an axis.
     *
     * @param axis the axis, numbered from 1
     * @param labelAt the new value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value is invalid
     */
    public void setLabelAt(int axis, double labelAt) {
        checkAxis(axis);
        setD("LabelAt(" + axis + ")", labelAt);
    }

    /**
     * Gets the LabelUnits attribute of an axis: whether an axis's descriptive label includes its units.
     * The default is {@code false} for an axis of a SkyFrame in an ICRS, FK4, FK5, apparent geocentric, ecliptic, galactic or supergalactic system, whose units the numerical labels show, and {@code true} otherwise.
     *
     * @param axis the axis, numbered from 1
     * @return the attribute's value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value cannot be worked out
     */
    public boolean getLabelUnits(int axis) {
        checkAxis(axis);
        return getB("LabelUnits(" + axis + ")");
    }

    /**
     * Sets the LabelUnits attribute of an axis.
     *
     * @param axis the axis, numbered from 1
     * @param labelUnits the new value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value is invalid
     */
    public void setLabelUnits(int axis, boolean labelUnits) {
        checkAxis(axis);
        setB("LabelUnits(" + axis + ")", labelUnits);
    }

    /**
     * Sets the LabelUnits attribute of every axis.
     *
     * @param labelUnits the new value
     * @throws AstException if the value is invalid
     */
    public void setLabelUnits(boolean labelUnits) {
        setB("LabelUnits", labelUnits);
    }

    /**
     * Gets the LabelUp attribute of an axis: whether the numerical labels of an axis are drawn upright, rather than along the axis.
     * The default is {@code false}.
     *
     * @param axis the axis, numbered from 1
     * @return the attribute's value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value cannot be worked out
     */
    public boolean getLabelUp(int axis) {
        checkAxis(axis);
        return getB("LabelUp(" + axis + ")");
    }

    /**
     * Sets the LabelUp attribute of an axis.
     *
     * @param axis the axis, numbered from 1
     * @param labelUp the new value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value is invalid
     */
    public void setLabelUp(int axis, boolean labelUp) {
        checkAxis(axis);
        setB("LabelUp(" + axis + ")", labelUp);
    }

    /**
     * Sets the LabelUp attribute of every axis.
     *
     * @param labelUp the new value
     * @throws AstException if the value is invalid
     */
    public void setLabelUp(boolean labelUp) {
        setB("LabelUp", labelUp);
    }

    /**
     * Gets the LogGap attribute of an axis: the ratio between major tick marks on an axis whose ticks are spaced logarithmically; AST__BAD asks the Plot to choose.
     * The default is chosen by the grid.
     *
     * @param axis the axis, numbered from 1
     * @return the attribute's value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value cannot be worked out
     */
    public double getLogGap(int axis) {
        checkAxis(axis);
        return getD("LogGap(" + axis + ")");
    }

    /**
     * Sets the LogGap attribute of an axis.
     *
     * @param axis the axis, numbered from 1
     * @param logGap the new value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value is invalid
     */
    public void setLogGap(int axis, double logGap) {
        checkAxis(axis);
        setD("LogGap(" + axis + ")", logGap);
    }

    /**
     * Sets the LogGap attribute of every axis.
     *
     * @param logGap the new value
     * @throws AstException if the value is invalid
     */
    public void setLogGap(double logGap) {
        setD("LogGap", logGap);
    }

    /**
     * Gets the LogLabel attribute of an axis: whether the numerical labels of an axis are in the form 10^x.
     * The default is the value of LogTicks for the axis.
     *
     * @param axis the axis, numbered from 1
     * @return the attribute's value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value cannot be worked out
     */
    public boolean getLogLabel(int axis) {
        checkAxis(axis);
        return getB("LogLabel(" + axis + ")");
    }

    /**
     * Sets the LogLabel attribute of an axis.
     *
     * @param axis the axis, numbered from 1
     * @param logLabel the new value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value is invalid
     */
    public void setLogLabel(int axis, boolean logLabel) {
        checkAxis(axis);
        setB("LogLabel(" + axis + ")", logLabel);
    }

    /**
     * Sets the LogLabel attribute of every axis.
     *
     * @param logLabel the new value
     * @throws AstException if the value is invalid
     */
    public void setLogLabel(boolean logLabel) {
        setB("LogLabel", logLabel);
    }

    /**
     * Gets the LogPlot attribute of an axis: whether an axis of the plotting area is mapped logarithmically onto the plot box, rather than linearly; setting it changes the Mapping from graphics coordinates to the base Frame of the Frame or FrameSet the Plot was built from, and has no effect when the plot box's range on the axis includes zero.
     * The default is {@code false}.
     *
     * @param axis the axis, numbered from 1
     * @return the attribute's value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value cannot be worked out
     */
    public boolean getLogPlot(int axis) {
        checkAxis(axis);
        return getB("LogPlot(" + axis + ")");
    }

    /**
     * Sets the LogPlot attribute of an axis.
     *
     * @param axis the axis, numbered from 1
     * @param logPlot the new value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value is invalid
     */
    public void setLogPlot(int axis, boolean logPlot) {
        checkAxis(axis);
        setB("LogPlot(" + axis + ")", logPlot);
    }

    /**
     * Sets the LogPlot attribute of every axis.
     *
     * @param logPlot the new value
     * @throws AstException if the value is invalid
     */
    public void setLogPlot(boolean logPlot) {
        setB("LogPlot", logPlot);
    }

    /**
     * Gets the LogTicks attribute of an axis: whether the tick marks of an axis are spaced logarithmically.
     * The default is the value of LogPlot for the axis.
     *
     * @param axis the axis, numbered from 1
     * @return the attribute's value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value cannot be worked out
     */
    public boolean getLogTicks(int axis) {
        checkAxis(axis);
        return getB("LogTicks(" + axis + ")");
    }

    /**
     * Sets the LogTicks attribute of an axis.
     *
     * @param axis the axis, numbered from 1
     * @param logTicks the new value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value is invalid
     */
    public void setLogTicks(int axis, boolean logTicks) {
        checkAxis(axis);
        setB("LogTicks(" + axis + ")", logTicks);
    }

    /**
     * Sets the LogTicks attribute of every axis.
     *
     * @param logTicks the new value
     * @throws AstException if the value is invalid
     */
    public void setLogTicks(boolean logTicks) {
        setB("LogTicks", logTicks);
    }

    /**
     * Gets the MajTickLen attribute of an axis: the length of an axis's major tick marks, as a fraction of the smaller dimension of the plotting area; a negative length draws them outwards.
     * The default is {@code 0.015}.
     *
     * @param axis the axis, numbered from 1
     * @return the attribute's value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value cannot be worked out
     */
    public double getMajTickLen(int axis) {
        checkAxis(axis);
        return getD("MajTickLen(" + axis + ")");
    }

    /**
     * Sets the MajTickLen attribute of an axis.
     *
     * @param axis the axis, numbered from 1
     * @param majTickLen the new value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value is invalid
     */
    public void setMajTickLen(int axis, double majTickLen) {
        checkAxis(axis);
        setD("MajTickLen(" + axis + ")", majTickLen);
    }

    /**
     * Sets the MajTickLen attribute of every axis.
     *
     * @param majTickLen the new value
     * @throws AstException if the value is invalid
     */
    public void setMajTickLen(double majTickLen) {
        setD("MajTickLen", majTickLen);
    }

    /**
     * Gets the MinTickLen attribute of an axis: the length of an axis's minor tick marks, as a fraction of the smaller dimension of the plotting area; a negative length draws them outwards.
     * The default is {@code 0.007}.
     *
     * @param axis the axis, numbered from 1
     * @return the attribute's value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value cannot be worked out
     */
    public double getMinTickLen(int axis) {
        checkAxis(axis);
        return getD("MinTickLen(" + axis + ")");
    }

    /**
     * Sets the MinTickLen attribute of an axis.
     *
     * @param axis the axis, numbered from 1
     * @param minTickLen the new value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value is invalid
     */
    public void setMinTickLen(int axis, double minTickLen) {
        checkAxis(axis);
        setD("MinTickLen(" + axis + ")", minTickLen);
    }

    /**
     * Sets the MinTickLen attribute of every axis.
     *
     * @param minTickLen the new value
     * @throws AstException if the value is invalid
     */
    public void setMinTickLen(double minTickLen) {
        setD("MinTickLen", minTickLen);
    }

    /**
     * Gets the MinTick attribute of an axis: the number of divisions between an axis's major tick marks, one fewer minor tick marks being drawn; a value below 1 is taken as 1.
     * The default is {@code 1}.
     *
     * @param axis the axis, numbered from 1
     * @return the attribute's value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value cannot be worked out
     */
    public int getMinTick(int axis) {
        checkAxis(axis);
        return getI("MinTick(" + axis + ")");
    }

    /**
     * Sets the MinTick attribute of an axis.
     *
     * @param axis the axis, numbered from 1
     * @param minTick the new value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value is invalid
     */
    public void setMinTick(int axis, int minTick) {
        checkAxis(axis);
        setI("MinTick(" + axis + ")", minTick);
    }

    /**
     * Sets the MinTick attribute of every axis.
     *
     * @param minTick the new value
     * @throws AstException if the value is invalid
     */
    public void setMinTick(int minTick) {
        setI("MinTick", minTick);
    }

    /**
     * Gets the NumLab attribute of an axis: whether an axis has numerical labels.
     * The default is {@code true}.
     *
     * @param axis the axis, numbered from 1
     * @return the attribute's value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value cannot be worked out
     */
    public boolean getNumLab(int axis) {
        checkAxis(axis);
        return getB("NumLab(" + axis + ")");
    }

    /**
     * Sets the NumLab attribute of an axis.
     *
     * @param axis the axis, numbered from 1
     * @param numLab the new value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value is invalid
     */
    public void setNumLab(int axis, boolean numLab) {
        checkAxis(axis);
        setB("NumLab(" + axis + ")", numLab);
    }

    /**
     * Sets the NumLab attribute of every axis.
     *
     * @param numLab the new value
     * @throws AstException if the value is invalid
     */
    public void setNumLab(boolean numLab) {
        setB("NumLab", numLab);
    }

    /**
     * Gets the NumLabGap attribute of an axis: the gap between an axis's numerical labels and the edge or curve they label, as a fraction of the smaller dimension of the plotting area.
     * The default is {@code 0.01}.
     *
     * @param axis the axis, numbered from 1
     * @return the attribute's value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value cannot be worked out
     */
    public double getNumLabGap(int axis) {
        checkAxis(axis);
        return getD("NumLabGap(" + axis + ")");
    }

    /**
     * Sets the NumLabGap attribute of an axis.
     *
     * @param axis the axis, numbered from 1
     * @param numLabGap the new value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value is invalid
     */
    public void setNumLabGap(int axis, double numLabGap) {
        checkAxis(axis);
        setD("NumLabGap(" + axis + ")", numLabGap);
    }

    /**
     * Sets the NumLabGap attribute of every axis.
     *
     * @param numLabGap the new value
     * @throws AstException if the value is invalid
     */
    public void setNumLabGap(double numLabGap) {
        setD("NumLabGap", numLabGap);
    }

    /**
     * Gets the TextLab attribute of an axis: whether an axis has a descriptive label.
     * The default is {@code true}.
     *
     * @param axis the axis, numbered from 1
     * @return the attribute's value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value cannot be worked out
     */
    public boolean getTextLab(int axis) {
        checkAxis(axis);
        return getB("TextLab(" + axis + ")");
    }

    /**
     * Sets the TextLab attribute of an axis.
     *
     * @param axis the axis, numbered from 1
     * @param textLab the new value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value is invalid
     */
    public void setTextLab(int axis, boolean textLab) {
        checkAxis(axis);
        setB("TextLab(" + axis + ")", textLab);
    }

    /**
     * Sets the TextLab attribute of every axis.
     *
     * @param textLab the new value
     * @throws AstException if the value is invalid
     */
    public void setTextLab(boolean textLab) {
        setB("TextLab", textLab);
    }

    /**
     * Gets the TextLabGap attribute of an axis: the gap between an axis's descriptive label and the edge of the plotting area or of the box enclosing the numerical labels, as a fraction of the smaller dimension of the plotting area.
     * The default is 0.07 when the TextGapType attribute is {@code "plot"} and 0.01 otherwise.
     *
     * @param axis the axis, numbered from 1
     * @return the attribute's value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value cannot be worked out
     */
    public double getTextLabGap(int axis) {
        checkAxis(axis);
        return getD("TextLabGap(" + axis + ")");
    }

    /**
     * Sets the TextLabGap attribute of an axis.
     *
     * @param axis the axis, numbered from 1
     * @param textLabGap the new value
     * @throws IndexOutOfBoundsException if the axis is out of range
     * @throws AstException if the value is invalid
     */
    public void setTextLabGap(int axis, double textLabGap) {
        checkAxis(axis);
        setD("TextLabGap(" + axis + ")", textLabGap);
    }

    /**
     * Sets the TextLabGap attribute of every axis.
     *
     * @param textLabGap the new value
     * @throws AstException if the value is invalid
     */
    public void setTextLabGap(double textLabGap) {
        setD("TextLabGap", textLabGap);
    }

    /**
     * Gets the Colour attribute of a graphical element: the colour of an element, as an index into the graphics system's colour table.
     * For a group of elements, the value is that of its first member that is set, or else of its first member.
     * The default is {@code 1}.
     *
     * @param element the element or group of elements, such as {@code "Grid1"} or {@code "Axes"}, or null or empty for the default element
     * @return the attribute's value
     * @throws AstException if the element is unknown or ambiguous
     */
    public int getColour(String element) {
        if (element == null || element.isEmpty()) {
            return getI("Colour");
        }
        return getI("Colour( " + element + ")");
    }

    /**
     * Sets the Colour attribute of a graphical element, or of every element.
     *
     * @param element the element or group of elements, or null or empty for every element
     * @param colour the new value
     * @throws AstException if the element is unknown or ambiguous, or the value is invalid
     */
    public void setColour(String element, int colour) {
        if (element == null || element.isEmpty()) {
            setI("Colour", colour);
        } else {
            setI("Colour(" + element + ")", colour);
        }
    }

    /**
     * Sets the Colour attribute of every graphical element.
     *
     * @param colour the new value
     * @throws AstException if the value is invalid
     */
    public void setColour(int colour) {
        setI("Colour", colour);
    }

    /**
     * Gets the Font attribute of a graphical element: the font used for the text of an element, as an integer code whose meaning the graphics system defines.
     * For a group of elements, the value is that of its first member that is set, or else of its first member.
     * The default is {@code 1}.
     *
     * @param element the element or group of elements, such as {@code "Grid1"} or {@code "Axes"}, or null or empty for the default element
     * @return the attribute's value
     * @throws AstException if the element is unknown or ambiguous
     */
    public int getFont(String element) {
        if (element == null || element.isEmpty()) {
            return getI("Font");
        }
        return getI("Font( " + element + ")");
    }

    /**
     * Sets the Font attribute of a graphical element, or of every element.
     *
     * @param element the element or group of elements, or null or empty for every element
     * @param font the new value
     * @throws AstException if the element is unknown or ambiguous, or the value is invalid
     */
    public void setFont(String element, int font) {
        if (element == null || element.isEmpty()) {
            setI("Font", font);
        } else {
            setI("Font(" + element + ")", font);
        }
    }

    /**
     * Sets the Font attribute of every graphical element.
     *
     * @param font the new value
     * @throws AstException if the value is invalid
     */
    public void setFont(int font) {
        setI("Font", font);
    }

    /**
     * Gets the Font attribute of the default element.
     *
     * @return the attribute's value
     */
    public int getFont() {
        return getI("Font");
    }

    /**
     * Gets the Size attribute of a graphical element: the size of an element's text or markers, as a multiple of the graphics system's default size.
     * For a group of elements, the value is that of its first member that is set, or else of its first member.
     * The default is {@code 1.0}.
     *
     * @param element the element or group of elements, such as {@code "Grid1"} or {@code "Axes"}, or null or empty for the default element
     * @return the attribute's value
     * @throws AstException if the element is unknown or ambiguous
     */
    public double getSize(String element) {
        if (element == null || element.isEmpty()) {
            return getD("Size");
        }
        return getD("Size( " + element + ")");
    }

    /**
     * Sets the Size attribute of a graphical element, or of every element.
     *
     * @param element the element or group of elements, or null or empty for every element
     * @param size the new value
     * @throws AstException if the element is unknown or ambiguous, or the value is invalid
     */
    public void setSize(String element, double size) {
        if (element == null || element.isEmpty()) {
            setD("Size", size);
        } else {
            setD("Size(" + element + ")", size);
        }
    }

    /**
     * Sets the Size attribute of every graphical element.
     *
     * @param size the new value
     * @throws AstException if the value is invalid
     */
    public void setSize(double size) {
        setD("Size", size);
    }

    /**
     * Gets the Size attribute of the default element.
     *
     * @return the attribute's value
     */
    public double getSize() {
        return getD("Size");
    }

    /**
     * Gets the Style attribute of a graphical element: the line style of an element, as an integer code whose meaning the graphics system defines.
     * For a group of elements, the value is that of its first member that is set, or else of its first member.
     * The default is {@code 1}.
     *
     * @param element the element or group of elements, such as {@code "Grid1"} or {@code "Axes"}, or null or empty for the default element
     * @return the attribute's value
     * @throws AstException if the element is unknown or ambiguous
     */
    public int getStyle(String element) {
        if (element == null || element.isEmpty()) {
            return getI("Style");
        }
        return getI("Style( " + element + ")");
    }

    /**
     * Sets the Style attribute of a graphical element, or of every element.
     *
     * @param element the element or group of elements, or null or empty for every element
     * @param style the new value
     * @throws AstException if the element is unknown or ambiguous, or the value is invalid
     */
    public void setStyle(String element, int style) {
        if (element == null || element.isEmpty()) {
            setI("Style", style);
        } else {
            setI("Style(" + element + ")", style);
        }
    }

    /**
     * Sets the Style attribute of every graphical element.
     *
     * @param style the new value
     * @throws AstException if the value is invalid
     */
    public void setStyle(int style) {
        setI("Style", style);
    }

    /**
     * Gets the Width attribute of a graphical element: the line width of an element, as a multiple of the graphics system's default width.
     * For a group of elements, the value is that of its first member that is set, or else of its first member.
     * The default is {@code 1.0}.
     *
     * @param element the element or group of elements, such as {@code "Grid1"} or {@code "Axes"}, or null or empty for the default element
     * @return the attribute's value
     * @throws AstException if the element is unknown or ambiguous
     */
    public double getWidth(String element) {
        if (element == null || element.isEmpty()) {
            return getD("Width");
        }
        return getD("Width( " + element + ")");
    }

    /**
     * Sets the Width attribute of a graphical element, or of every element.
     *
     * @param element the element or group of elements, or null or empty for every element
     * @param width the new value
     * @throws AstException if the element is unknown or ambiguous, or the value is invalid
     */
    public void setWidth(String element, double width) {
        if (element == null || element.isEmpty()) {
            setD("Width", width);
        } else {
            setD("Width(" + element + ")", width);
        }
    }

    /**
     * Sets the Width attribute of every graphical element.
     *
     * @param width the new value
     * @throws AstException if the value is invalid
     */
    public void setWidth(double width) {
        setD("Width", width);
    }
}
