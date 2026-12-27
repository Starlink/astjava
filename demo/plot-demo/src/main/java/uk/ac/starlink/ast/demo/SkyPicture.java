package uk.ac.starlink.ast.demo;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import uk.ac.starlink.ast.AstException;
import uk.ac.starlink.ast.FrameSet;
import uk.ac.starlink.ast.Mapping;
import uk.ac.starlink.ast.Moc;
import uk.ac.starlink.ast.Plot;
import uk.ac.starlink.ast.PointList;
import uk.ac.starlink.ast.Region;
import uk.ac.starlink.ast.grf.DefaultGrf;

/**
 * The picture of an STC-S document: its region and the cells of its Moc, as shapes in the image's
 * pixels, over a grid drawn for the part of the image in view.
 */
public final class SkyPicture {

    static final Color BACKGROUND = Color.BLACK;

    private static final Color REGION = new Color(255, 230, 90);
    private static final Color CELL = new Color(70, 150, 255);
    private static final Color CDS = new Color(255, 140, 40);
    private static final Color OUTSIDE = new Color(255, 40, 60);
    private static final int FILL_ALPHA = 90;

    /**
     * The Plot's Tol attribute for the outline: small enough that a curve is true to a fraction of a
     * pixel at the highest zoom.
     */
    private static final double TOLERANCE = 1.0E-4;

    private final StcsCase stcsCase;
    private final SkyDocument document;
    private final FrameSet grid;

    /** What {@link #layers} takes its copies of, so that no two threads use the same Object. */
    private final Region regionMaster;

    private final FrameSet gridMaster;
    private final Path2D.Double outline;
    private final List<Point2D> marks;
    private final String outlineError;

    /** What to draw besides the region. */
    public static final class Settings {

        /** The region alone. */
        public static final Settings NONE = new Settings(false, 8, true, false);

        private final boolean moc;
        private final int order;
        private final boolean minEqualsMax;
        private final boolean cds;

        /**
         * Creates the settings.
         *
         * @param moc whether to draw the cells of the Moc that AST makes
         * @param order the Moc's MaxOrder
         * @param minEqualsMax whether its MinOrder is the same
         * @param cds whether to draw the cells of the CDS's Mocs, if there are any at this order
         */
        public Settings(boolean moc, int order, boolean minEqualsMax, boolean cds) {
            this.moc = moc;
            this.order = order;
            this.minEqualsMax = minEqualsMax;
            this.cds = cds;
        }

        /** Returns the Moc's MaxOrder. */
        public int order() {
            return order;
        }
    }

    /** The shapes to draw, in the image's pixels. */
    public static final class Layers {

        private Path2D.Double outline;
        private List<Point2D> marks;
        private Moc moc;
        private int order;
        private long nanos;
        private String reason = "";
        private String message = "";
        private boolean compared;
        private int missing;
        private int beyond;
        private List<Cell> cells = Collections.emptyList();
        private List<Cell> cdsFull = Collections.emptyList();
        private List<Cell> cdsLines = Collections.emptyList();
        private List<Cell> outside = Collections.emptyList();
        private int cut;
        private List<MocCells.Cell> mocCells = Collections.emptyList();

        private Layers() {}

        /** Returns the outline of the region. */
        public Path2D.Double outline() {
            return outline;
        }

        /** Returns the points of a region that is a list of points. */
        public List<Point2D> marks() {
            return marks;
        }

        /** Returns the Moc AST makes of the region, or null if it was not asked for or there is none. */
        public Moc moc() {
            return moc;
        }

        /** Returns the MaxOrder that was asked for. */
        public int order() {
            return order;
        }

        /** Returns the cells of the Moc. */
        public List<MocCells.Cell> cells() {
            return mocCells;
        }

        /** Returns what the library said of the layers it refused, or an empty string. */
        public String message() {
            return message;
        }

        private void add(String text) {
            message = message.isEmpty() ? text : message + "\n" + text;
        }
    }

    /** A cell's shape, with its bounds, and whether it can be filled. */
    private static final class Cell {
        final Path2D.Double path;
        final Rectangle2D bounds;
        final boolean fill;

        Cell(Path2D.Double path, boolean fill) {
            this.path = path;
            this.bounds = path.getBounds2D();
            this.fill = fill;
        }
    }

    /** A step that asks the library for a layer. */
    private interface Step {
        void run() throws DrawException;
    }

    /**
     * Prepares the picture of a document, which may take a while.
     *
     * @param stcsCase the case
     * @param document what its text reads to
     * @throws DrawException if there can be no picture
     */
    public SkyPicture(StcsCase stcsCase, SkyDocument document) throws DrawException {
        this.stcsCase = stcsCase;
        this.document = document;
        try {
            grid = SkyPlots.grid(SkyPlots.extent(document.region()));
        } catch (AstException e) {
            throw new DrawException(e.getMessage(), e);
        }
        regionMaster = (Region) document.region().copy();
        gridMaster = (FrameSet) grid.copy();
        PathGrf grf = new PathGrf();
        String error = "";
        try {
            drawRegion(plotOfPixels(grid, grf), document.region());
        } catch (AstException | DrawException e) {
            error = e.getMessage();
        }
        outline = grf.lines();
        marks = Collections.unmodifiableList(grf.marks());
        outlineError = error;
    }

    /** A Plot whose graphics coordinates are the image's pixels. */
    private static Plot plotOfPixels(FrameSet grid, PathGrf grf) {
        float[] box = new float[4];
        for (int i = 0; i < 4; i++) {
            box[i] = (float) SkyPlots.PLOT_BOX[i];
        }
        Plot plot = new Plot(grid, box, SkyPlots.PLOT_BOX);
        plot.setTol(TOLERANCE);
        plot.setGrf(grf);
        return plot;
    }

    private static void drawRegion(Plot plot, Region region) throws DrawException {
        if (!(region instanceof PointList)) {
            plot.regionOutline(region);
            return;
        }
        Mapping toPlot = region.getRegionFrame().convert(plot.getFrame(FrameSet.AST__CURRENT), "");
        if (toPlot == null) {
            throw new DrawException("The region's points cannot be converted to ICRS", null);
        }
        double[][] points = region.getRegionPoints();
        int n = points[0].length;
        plot.mark(n, 2, toPlot.tranP(n, 2, points, true, 2), 2);
    }

    /** Returns the coordinates of the image, from its pixels to ICRS. */
    public FrameSet grid() {
        return grid;
    }

    /** Returns the case. */
    public StcsCase stcsCase() {
        return stcsCase;
    }

    /** Returns the document. */
    public SkyDocument document() {
        return document;
    }

    private Region copyOfRegion() {
        synchronized (regionMaster) {
            return (Region) regionMaster.copy();
        }
    }

    private FrameSet copyOfGrid() {
        synchronized (gridMaster) {
            return (FrameSet) gridMaster.copy();
        }
    }

    /**
     * Makes the shapes to draw. It may take a while, and may be done in several threads at once and
     * while another draws. A layer that the library refuses is left out, and its message kept.
     *
     * @param settings what to draw
     * @return the shapes
     */
    public Layers layers(Settings settings) {
        Region region = copyOfRegion();
        FrameSet pixels = copyOfGrid();
        Layers l = new Layers();
        l.outline = outline;
        l.marks = marks;
        l.order = settings.order;
        if (!outlineError.isEmpty()) {
            l.add(outlineError);
        }
        if (settings.moc) {
            attempt(l, () -> {
                long start = System.nanoTime();
                Moc moc = MocCells.build(region, settings.order, settings.minEqualsMax);
                l.nanos = System.nanoTime() - start;
                l.moc = moc;
                l.reason = MocCells.emptyReason(region, moc);
                l.mocCells = MocCells.of(pixels, moc, settings.order);
                l.cells = shapes(pixels, l.mocCells);
                l.cut = (int) l.mocCells.stream().filter(c -> c.outline() == null).count();
            });
        }
        if (settings.cds && stcsCase.mocOrder() == settings.order) {
            attempt(l, () -> {
                Moc fullin = MocCells.parse(stcsCase.cdsFullin());
                Moc overlap = MocCells.parse(stcsCase.cdsOverlap());
                l.cdsFull = shapes(pixels, MocCells.of(pixels, fullin, settings.order));
                List<Cell> lines = shapes(pixels, MocCells.of(pixels, MocCells.minus(overlap, fullin), settings.order));
                l.cdsFull.stream().filter(c -> !c.fill).forEach(lines::add);
                l.cdsLines = lines;
                if (l.moc != null) {
                    Moc[] outside = MocCells.outside(l.moc, fullin, overlap);
                    l.missing = outside[0].getMocLength();
                    l.beyond = outside[1].getMocLength();
                    l.outside = shapes(pixels, MocCells.of(pixels, outside[1], settings.order));
                    l.compared = true;
                }
            });
        }
        return l;
    }

    private static void attempt(Layers l, Step step) {
        try {
            step.run();
        } catch (AstException | DrawException e) {
            l.add(e.getMessage());
        }
    }

    /** The shapes of cells: those that cannot be filled are the lines the Plot draws of their edges. */
    private static List<Cell> shapes(FrameSet grid, List<MocCells.Cell> cells) {
        List<Cell> shapes = new ArrayList<>(cells.size());
        PathGrf grf = null;
        Plot plot = null;
        for (MocCells.Cell c : cells) {
            if (c.outline() != null) {
                shapes.add(new Cell(c.outline(), true));
                continue;
            }
            if (plot == null) {
                grf = new PathGrf();
                plot = plotOfPixels(grid, grf);
            }
            int n = c.sky()[0].length;
            double[][] closed = new double[2][n + 1];
            for (int i = 0; i < 2; i++) {
                System.arraycopy(c.sky()[i], 0, closed[i], 0, n);
                closed[i][n] = closed[i][0];
            }
            plot.polyCurve(n + 1, 2, closed);
            Path2D.Double lines = new Path2D.Double(grf.lines());
            grf.clear();
            if (lines.getCurrentPoint() != null) {
                shapes.add(new Cell(lines, false));
            }
        }
        return shapes;
    }

    /**
     * Draws the picture for a view, except for painting it. A grid the library refuses is left out, and
     * its message kept.
     *
     * @param layers the shapes
     * @param view the part of the image in view
     * @param attr Plot attributes to apply to the grid
     * @param width the width of the drawing area in pixels
     * @param height its height
     * @param frc the font render context of the component that will paint it
     * @return the drawing
     * @throws DrawException if the area is too small
     */
    public Drawing draw(Layers layers, SkyView view, String attr, int width, int height, FontRenderContext frc)
            throws DrawException {
        if (width < Plots.MIN_SIDE || height < Plots.MIN_SIDE) {
            throw new DrawException(Plots.TOO_SMALL, null);
        }
        Rectangle2D.Float gbox = Cases.graphicsBox(width, height, SkyPlots.PLOT_BOX);
        DefaultGrf grf = new DefaultGrf(frc);
        grf.setBackground(BACKGROUND);
        String error = "";
        try {
            Plots.drawGrid(SkyPlots.plot(grid, stcsCase.name(), attr, gbox, view.pbox()), grf);
        } catch (DrawException e) {
            grf = null;
            error = e.getMessage();
        }
        return new Drawing(layers, view, gbox, grf, error);
    }

    /** Where the image's pixels are when a view of it fills the frame. */
    static AffineTransform toFrame(SkyView view, Rectangle2D.Float gbox) {
        double[] pbox = view.pbox();
        double sx = gbox.width / (pbox[2] - pbox[0]);
        double sy = gbox.height / (pbox[3] - pbox[1]);
        return new AffineTransform(sx, 0.0, 0.0, -sy, gbox.x - sx * pbox[0], gbox.y + sy * pbox[3]);
    }

    /** A picture ready to be painted. */
    public static final class Drawing {

        private static final BasicStroke THIN = new BasicStroke(1.0f);
        private static final BasicStroke HEAVY = new BasicStroke(3.0f);
        private static final double MARK = 6.0;

        private final Layers layers;
        private final SkyView view;
        private final Rectangle2D.Float gbox;
        private final DefaultGrf grf;
        private final String error;
        private final AffineTransform toFrame;
        private final Shape cellFill;
        private final Shape cellLines;
        private final Shape cdsFill;
        private final Shape cdsLines;
        private final Shape outsideLines;

        private Drawing(Layers layers, SkyView view, Rectangle2D.Float gbox, DefaultGrf grf, String error) {
            this.layers = layers;
            this.view = view;
            this.gbox = gbox;
            this.grf = grf;
            this.error = error;
            toFrame = toFrame(view, gbox);
            cellFill = inView(layers.cells, true);
            cellLines = inView(layers.cells, false);
            cdsFill = inView(layers.cdsFull, true);
            cdsLines = inView(layers.cdsLines, false);
            outsideLines = inView(layers.outside, false);
        }

        /** The cells in view as one shape, where they are in the frame: those that can be filled, or all. */
        private Shape inView(List<Cell> cells, boolean fill) {
            double[] b = view.pbox();
            Path2D.Double all = new Path2D.Double(Path2D.WIND_NON_ZERO);
            for (Cell c : cells) {
                // The bounds of a line along an axis have no area, which Rectangle2D does not intersect.
                if ((c.fill || !fill)
                        && c.bounds.getMaxX() >= b[0]
                        && c.bounds.getMinX() <= b[2]
                        && c.bounds.getMaxY() >= b[1]
                        && c.bounds.getMinY() <= b[3]) {
                    all.append(c.path.getPathIterator(toFrame), false);
                }
            }
            return all;
        }

        /**
         * Paints the picture.
         *
         * @param g what to paint on, at the size and in the place it was drawn for
         */
        public void paint(Graphics2D g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.clip(gbox);
                fill(g2, cdsFill, CDS);
                fill(g2, cellFill, CELL);
                line(g2, cdsLines, CDS, THIN);
                line(g2, cellLines, CELL, THIN);
                line(g2, outsideLines, OUTSIDE, HEAVY);
                line(g2, toFrame.createTransformedShape(layers.outline), REGION, THIN);
                for (Point2D mark : layers.marks) {
                    Point2D p = toFrame.transform(mark, null);
                    Path2D.Double cross = new Path2D.Double();
                    cross.moveTo(p.getX() - MARK, p.getY());
                    cross.lineTo(p.getX() + MARK, p.getY());
                    cross.moveTo(p.getX(), p.getY() - MARK);
                    cross.lineTo(p.getX(), p.getY() + MARK);
                    line(g2, cross, REGION, THIN);
                }
            } finally {
                g2.dispose();
            }
            if (grf != null) {
                grf.paint(g);
            }
        }

        private static void fill(Graphics2D g, Shape shape, Color colour) {
            g.setColor(new Color(colour.getRed(), colour.getGreen(), colour.getBlue(), FILL_ALPHA));
            g.fill(shape);
        }

        private static void line(Graphics2D g, Shape shape, Color colour, BasicStroke stroke) {
            g.setColor(colour);
            g.setStroke(stroke);
            g.draw(shape);
        }

        /** Returns the frame the picture is in, in the pixels of the drawing area. */
        public Rectangle2D.Float frame() {
            return new Rectangle2D.Float(gbox.x, gbox.y, gbox.width, gbox.height);
        }

        /** Returns what the picture shows, in a line. */
        public String status() {
            List<String> parts = new ArrayList<>();
            if (layers.moc != null) {
                String s = "Order " + layers.order + ": " + layers.mocCells.size() + " cells";
                if (layers.cut > 0) {
                    s += ", " + layers.cut + " cut by the edge and not filled";
                }
                if (!layers.reason.isEmpty()) {
                    s += " (" + layers.reason + ")";
                }
                parts.add(s);
                parts.add(String.format(Locale.ROOT, "made in %.1f ms", layers.nanos / 1.0E6));
            }
            if (layers.compared) {
                parts.add("CDS limits: " + layers.missing + " missing, " + layers.beyond + " beyond");
            }
            parts.add(String.format(Locale.ROOT, "zoom %.1f", view.zoom()));
            return String.join("; ", parts);
        }

        /** Returns what the library said of what it refused to draw, or an empty string. */
        public String errors() {
            return Stream.of(error, layers.message)
                    .filter(s -> !s.isEmpty())
                    .collect(Collectors.joining("\n"));
        }
    }
}
