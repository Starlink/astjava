package uk.ac.starlink.ast.demo;

/** The part of the image in view: a square of it, which is magnified to fill the frame. */
public final class SkyView {

    /** The view of the whole image. */
    public static final SkyView WHOLE = new SkyView(1.0, SkyPlots.PLOT_BOX[0], SkyPlots.PLOT_BOX[1]);

    /** The highest magnification. */
    public static final double MAX_ZOOM = 50.0;

    /** How much one notch of the mouse's wheel magnifies. */
    public static final double NOTCH = 1.1;

    private final double zoom;
    private final double x;
    private final double y;

    private SkyView(double zoom, double x, double y) {
        this.zoom = zoom;
        this.x = x;
        this.y = y;
    }

    /** A view that is as near to the one asked for as stays in the image. */
    private static SkyView within(double zoom, double x, double y) {
        // Zooming in and out by the same notches may leave a rounding error.
        if (zoom < 1.0 + 1e-9) {
            return WHOLE;
        }
        double size = SkyPlots.IMAGE_SIZE / zoom;
        return new SkyView(
                zoom,
                Math.max(SkyPlots.PLOT_BOX[0], Math.min(SkyPlots.PLOT_BOX[2] - size, x)),
                Math.max(SkyPlots.PLOT_BOX[1], Math.min(SkyPlots.PLOT_BOX[3] - size, y)));
    }

    /** Returns the magnification, 1 for the whole image. */
    public double zoom() {
        return zoom;
    }

    /** Returns the part in view, in the image's pixels: {@code {x1, y1, x2, y2}}. */
    public double[] pbox() {
        double size = SkyPlots.IMAGE_SIZE / zoom;
        return new double[] {x, y, x + size, y + size};
    }

    /**
     * The view after the mouse's wheel is turned: the point stays where it is in the frame, unless the
     * view would then reach outside the image.
     *
     * @param notches how far the wheel is turned, positive to magnify
     * @param px the point, in the image's pixels
     * @param py its other coordinate
     * @return the view
     */
    public SkyView zoomed(double notches, double px, double py) {
        double to = Math.max(1.0, Math.min(MAX_ZOOM, zoom * Math.pow(NOTCH, notches)));
        return within(to, px - (px - x) * zoom / to, py - (py - y) * zoom / to);
    }

    /**
     * The view moved, as far as the edge of the image.
     *
     * @param dpx how far, in the image's pixels
     * @param dpy how far on the other axis
     * @return the view
     */
    public SkyView panned(double dpx, double dpy) {
        return within(zoom, x + dpx, y + dpy);
    }
}
