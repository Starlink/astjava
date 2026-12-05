package uk.ac.starlink.ast.demo;

import java.awt.Color;
import java.awt.font.FontRenderContext;
import java.awt.geom.Rectangle2D;
import java.io.StringWriter;
import uk.ac.starlink.ast.AstException;
import uk.ac.starlink.ast.AstObject;
import uk.ac.starlink.ast.FitsChan;
import uk.ac.starlink.ast.Frame;
import uk.ac.starlink.ast.Grf;
import uk.ac.starlink.ast.Plot;
import uk.ac.starlink.ast.grf.DefaultGrf;
import uk.ac.starlink.ast.grf.SvgGrf;

/** Builds the Plots of the cases and draws them through the library's backends. */
public final class Plots {

    /** The smallest width or height, in pixels, of a drawing area the live panel draws in. */
    public static final int MIN_SIDE = 100;

    /** What the user is told when the drawing area is smaller than {@link #MIN_SIDE}. */
    public static final String TOO_SMALL = "The window is too small to draw in.";

    private static final String TITLE = "A FITS test";

    private Plots() {}

    /**
     * Applies settings to a Plot, in {@code astSet} syntax ({@code Name=value} separated by commas)
     * with C's names, abbreviations and errors, as {@link AstObject#set} does. A Frame attribute
     * reaches the Plot's current Frame.
     *
     * @param plot the Plot
     * @param settings the settings, possibly empty
     * @throws DrawException with the library's message for the first setting that fails
     */
    public static void applySettings(Plot plot, String settings) throws DrawException {
        if (settings.trim().isEmpty()) {
            return;
        }
        try {
            plot.set(settings);
        } catch (AstException e) {
            throw new DrawException(e.getMessage(), e);
        }
    }

    /** The Frame the case's header describes, read through a FitsChan with the case's attributes. */
    private static Frame frameOf(GridCase c) throws DrawException {
        FitsChan fc = new FitsChan();
        try {
            for (String setting : c.fattr().split(",")) {
                String s = setting.trim();
                if (s.isEmpty()) {
                    continue;
                }
                // Only the one FitsChan attribute the cases use is accepted.
                if (!"carlin=1".equalsIgnoreCase(s)) {
                    throw new DrawException("Unknown FitsChan setting \"" + s + "\"", null, AstException.AST__BADAT);
                }
                fc.setCarLin(true);
            }
            for (String card : c.header().split("\r?\n")) {
                fc.putFits(card, false);
            }
            fc.clear("Card");
            AstObject object = fc.read();
            if (!(object instanceof Frame)) {
                throw new DrawException(c.head() + " holds no coordinate system", null, AstException.AST__BADIN);
            }
            return (Frame) object;
        } catch (AstException e) {
            throw new DrawException(e.getMessage(), e);
        }
    }

    private static Plot finish(Plot plot, String attr) throws DrawException {
        try {
            plot.setTitle(TITLE);
        } catch (AstException e) {
            throw new DrawException(e.getMessage(), e);
        }
        applySettings(plot, attr);
        return plot;
    }

    /**
     * The Plot of a case for a drawing area of {@code width} by {@code height} pixels, built with
     * the pixel constructor an application uses, so its graphics y axis runs down.
     *
     * @param c the case
     * @param attr Plot attributes to apply
     * @param width the area's width in pixels
     * @param height the area's height in pixels
     * @return the Plot, with its default {@link DefaultGrf}
     * @throws DrawException if the area is smaller than {@link #MIN_SIDE}, or the case cannot be
     *     built with these attributes
     */
    public static Plot livePlot(GridCase c, String attr, int width, int height) throws DrawException {
        if (width < MIN_SIDE || height < MIN_SIDE) {
            throw new DrawException(TOO_SMALL, null);
        }
        Frame frame = frameOf(c);
        double[] pbox = Cases.plotBox(c);
        Rectangle2D.Float gbox = Cases.graphicsBox(width, height, pbox);
        try {
            Plot plot = new Plot(frame, gbox, pbox);
            // DefaultGrf's own default is black, as in jniast, for a white page; the panel is black like the
            // SVG pages, so every primitive is drawn in colour 1, PGPLOT's foreground, unless attr says otherwise.
            plot.set("Colour=1");
            return finish(plot, attr);
        } catch (AstException e) {
            throw new DrawException(e.getMessage(), e);
        }
    }

    /**
     * The Plot of a case as {@code testgrid.c} builds it, with C's constructor on its page 0 to 1.
     *
     * @param c the case
     * @param attr Plot attributes to apply
     * @return the Plot
     * @throws DrawException if the case cannot be built with these attributes
     */
    public static Plot svgPlot(GridCase c, String attr) throws DrawException {
        Frame frame = frameOf(c);
        double[] pbox = Cases.plotBox(c);
        try {
            return finish(new Plot(frame, Cases.testgridBox(pbox), pbox), attr);
        } catch (AstException e) {
            throw new DrawException(e.getMessage(), e);
        }
    }

    /**
     * Draws a Plot's grid through a Grf.
     *
     * @param plot the Plot
     * @param grf the backend
     * @throws DrawException with the library's message if drawing fails
     */
    public static void drawGrid(Plot plot, Grf grf) throws DrawException {
        try {
            plot.setGrf(grf);
            plot.grid();
        } catch (AstException e) {
            throw new DrawException(e.getMessage(), e);
        }
    }

    /**
     * Draws the live panel's grid through a new {@link DefaultGrf}.
     *
     * @param c the case
     * @param attr Plot attributes to apply
     * @param width the area's width in pixels
     * @param height the area's height in pixels
     * @param frc the font render context of the component that will paint it
     * @param background the colour behind the drawing, which the box under each text is blanked with
     * @return the backend, holding the drawing, which {@link DefaultGrf#paint} draws
     * @throws DrawException if the area is too small or the case cannot be built or drawn
     */
    public static DefaultGrf drawLive(GridCase c, String attr, int width, int height, FontRenderContext frc, Color background)
            throws DrawException {
        Plot plot = livePlot(c, attr, width, height);
        DefaultGrf grf = new DefaultGrf(frc);
        grf.setBackground(background);
        drawGrid(plot, grf);
        return grf;
    }

    /**
     * The SVG {@link SvgGrf} writes for a case in {@code testgrid.c}'s layout, with its default equal-aspect
     * drawing on a centred square.
     *
     * @param c the case
     * @param attr Plot attributes to apply
     * @return the SVG document's text
     * @throws DrawException if the case cannot be built or drawn
     */
    public static String drawSvg(GridCase c, String attr) throws DrawException {
        Plot plot = svgPlot(c, attr);
        StringWriter out = new StringWriter();
        try (SvgGrf grf = new SvgGrf(out)) {
            drawGrid(plot, grf);
        }
        return out.toString();
    }
}
