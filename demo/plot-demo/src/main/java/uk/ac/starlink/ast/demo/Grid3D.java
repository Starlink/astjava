package uk.ac.starlink.ast.demo;

import java.awt.Graphics2D;
import uk.ac.starlink.ast.AstException;
import uk.ac.starlink.ast.Plot3D;
import uk.ac.starlink.ast.grf.Camera3D;
import uk.ac.starlink.ast.grf.DefaultGrf3D;

/** The grid of a {@link Plot3D}, drawn once and painted from any viewpoint. */
public final class Grid3D {

    private final DefaultGrf3D grf;

    private Grid3D(DefaultGrf3D grf) {
        this.grf = grf;
    }

    /**
     * Draws the grid of a case.
     *
     * @param c the case
     * @param attributes Plot3D attributes to apply, in {@code astSet} syntax
     * @param textSize the size of the text, 1 for characters a thirtieth of the side of the box high
     * @return the grid
     * @throws DrawException with the library's message if it cannot be drawn with these attributes
     */
    public static Grid3D draw(Case3D c, String attributes, double textSize) throws DrawException {
        try {
            Plot3D plot = new Plot3D(c.frame(), c.graphicsBox(), c.baseBox());
            DefaultGrf3D grf = (DefaultGrf3D) plot.getGrf3D();
            grf.setCharHeight(textSize * grf.getCharHeight());
            // DefaultGrf3D's own default is black, for a white page; the panel is black.
            plot.set("Colour=1");
            Plots.applySettings(plot, attributes);
            plot.grid();
            return new Grid3D(grf);
        } catch (AstException e) {
            throw new DrawException(e.getMessage(), e);
        }
    }

    /**
     * Paints the grid.
     *
     * @param g the graphics to paint on
     * @param width the width of the picture
     * @param height the height of the picture
     * @param camera where to see it from
     */
    public void paint(Graphics2D g, int width, int height, Camera3D camera) {
        grf.setCamera(camera);
        grf.paint(g, width, height);
    }

    /** Returns the viewpoint C's module chooses for the box. */
    public Camera3D automatic() {
        return Camera3D.automatic(grf.getGraphicsBox());
    }
}
