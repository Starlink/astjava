package uk.ac.starlink.ast.grf;

/**
 * A viewpoint from which a {@link DefaultGrf3D} paints what a {@link uk.ac.starlink.ast.Plot3D
 * Plot3D} drew.
 *
 * <p>The eye goes round the centre of a box, always looking at it and with the Z axis pointing up
 * the screen. Its place is given by an azimuth and an elevation in degrees; its distance does not
 * change. Zooming magnifies the picture and leaves the eye where it is, so it does not alter the
 * strength of the perspective.
 *
 * <p>An object of this class does not change: each {@code with} method returns another.
 */
public final class Camera3D {

    /** The largest elevation: at 90 degrees the line of sight is along the direction that is to be up. */
    private static final double MAX_ELEVATION = 89.0;

    private static final double MIN_ZOOM = 0.05;
    private static final double MAX_ZOOM = 20.0;

    private final double[] centre;
    private final double distance;

    /** The part of the screen seen at a zoom of one: left, right, bottom and top. */
    private final double[] fitted;

    private final double azimuth;
    private final double elevation;
    private final double zoom;
    private final boolean perspective;
    private final Projection3D projection;

    /** With a null {@code fitted}, the part of the screen is fitted to {@code box}. */
    private Camera3D(
            double[] centre,
            double distance,
            double[] fitted,
            double[] box,
            double azimuth,
            double elevation,
            double zoom,
            boolean perspective) {
        this.centre = centre;
        this.distance = distance;
        this.azimuth = azimuth;
        this.elevation = Math.max(-MAX_ELEVATION, Math.min(MAX_ELEVATION, elevation));
        this.zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom));
        this.perspective = perspective;
        double az = Math.toRadians(azimuth);
        double el = Math.toRadians(this.elevation);
        double[] eye = {
            centre[0] + distance * Math.cos(el) * Math.cos(az),
            centre[1] + distance * Math.cos(el) * Math.sin(az),
            centre[2] + distance * Math.sin(el)
        };
        projection = new Projection3D(eye, centre, new double[] {0.0, 0.0, 1.0}, perspective ? distance : 0.0);
        this.fitted = fitted == null ? projection.fit(box) : fitted;
    }

    /**
     * Returns the viewpoint that the C library's logging graphics module chooses for a box: in
     * perspective, from slightly off the direction of the second corner, with the whole box in view.
     *
     * <p>The direction is that of the corner itself, so a box much thinner along one axis than the
     * others is seen nearly edge-on; {@link #withElevation} and {@link #withAzimuth} give a better
     * view of it.
     *
     * @param graphbox two opposite corners of the box, {@code {x1, y1, z1, x2, y2, z2}}, such as the
     *     graphics box a Plot3D was made with
     * @return the viewpoint
     * @throws IllegalArgumentException if there are not six finite values, or the box has no extent
     *     on an axis
     */
    public static Camera3D automatic(double[] graphbox) {
        checkBox(graphbox);
        double[] fraction = {0.85, 0.75, 0.75};
        double[] centre = new double[3];
        double[] d = new double[3];
        for (int i = 0; i < 3; i++) {
            centre[i] = 0.5 * (graphbox[i] + graphbox[i + 3]);
            // Seven times the way from the centre to a point near the corner.
            d[i] = 7.0 * (fraction[i] - 0.5) * (graphbox[i + 3] - graphbox[i]);
        }
        double distance = Math.sqrt(Projection3D.dot(d, d));
        return new Camera3D(
                centre,
                distance,
                null,
                graphbox,
                Math.toDegrees(Math.atan2(d[1], d[0])),
                Math.toDegrees(Math.asin(d[2] / distance)),
                1.0,
                true);
    }

    /** Throws the exception {@link #automatic} declares. */
    static void checkBox(double[] box) {
        boolean good = box.length == 6;
        for (int i = 0; good && i < 3; i++) {
            double size = Math.abs(box[i + 3] - box[i]);
            good = size > 0.0 && size <= Double.MAX_VALUE;
        }
        if (!good) {
            throw new IllegalArgumentException("a graphics box is two finite corners that differ on every axis");
        }
    }

    private Camera3D with(double az, double el, double magnification, boolean persp) {
        return new Camera3D(centre, distance, fitted, null, az, el, magnification, persp);
    }

    /**
     * Returns the direction of the eye about the Z axis.
     *
     * @return the angle in degrees from the X axis towards the Y axis
     */
    public double getAzimuth() {
        return azimuth;
    }

    /**
     * Returns the direction of the eye above the plane of the X and Y axes.
     *
     * @return the angle in degrees, from -89 to 89
     */
    public double getElevation() {
        return elevation;
    }

    /**
     * Returns the magnification of the picture.
     *
     * @return the magnification, 1 for the automatic viewpoint
     */
    public double getZoom() {
        return zoom;
    }

    /**
     * Tells whether things further from the eye look smaller.
     *
     * @return true for a perspective view, false for an orthographic one
     */
    public boolean isPerspective() {
        return perspective;
    }

    /**
     * Returns this viewpoint with another azimuth.
     *
     * @param degrees the angle from the X axis towards the Y axis; the azimuth stays as it is if this
     *     is not finite
     * @return the viewpoint
     */
    public Camera3D withAzimuth(double degrees) {
        return with(Double.isFinite(degrees) ? degrees : azimuth, elevation, zoom, perspective);
    }

    /**
     * Returns this viewpoint with another elevation.
     *
     * @param degrees the angle above the plane of the X and Y axes, held to 89 degrees either way; the
     *     elevation stays as it is if this is not finite
     * @return the viewpoint
     */
    public Camera3D withElevation(double degrees) {
        return with(azimuth, Double.isFinite(degrees) ? degrees : elevation, zoom, perspective);
    }

    /**
     * Returns this viewpoint with another magnification.
     *
     * @param factor the magnification, held to the range 0.05 to 20; it stays as it is if this is not
     *     finite
     * @return the viewpoint
     */
    public Camera3D withZoom(double factor) {
        return with(azimuth, elevation, Double.isFinite(factor) ? factor : zoom, perspective);
    }

    /**
     * Returns this viewpoint in perspective or without it.
     *
     * @param on true for a perspective view, false for an orthographic one
     * @return the viewpoint
     */
    public Camera3D withPerspective(boolean on) {
        return with(azimuth, elevation, zoom, on);
    }

    Projection3D getProjection() {
        return projection;
    }

    /** The part of the screen seen: left, right, bottom and top. */
    double[] window() {
        double cx = 0.5 * (fitted[0] + fitted[1]);
        double cy = 0.5 * (fitted[2] + fitted[3]);
        double hx = 0.5 * (fitted[1] - fitted[0]) / zoom;
        double hy = 0.5 * (fitted[3] - fitted[2]) / zoom;
        return new double[] {cx - hx, cx + hx, cy - hy, cy + hy};
    }

    /** Where a position is on the screen, to the right and up, or null if it is behind the eye. */
    double[] project(double x, double y, double z) {
        return projection.project(x, y, z);
    }
}
