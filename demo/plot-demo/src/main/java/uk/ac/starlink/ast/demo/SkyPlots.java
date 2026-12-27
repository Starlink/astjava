package uk.ac.starlink.ast.demo;

import java.awt.geom.Rectangle2D;
import uk.ac.starlink.ast.AstException;
import uk.ac.starlink.ast.AstObject;
import uk.ac.starlink.ast.FitsChan;
import uk.ac.starlink.ast.FrameSet;
import uk.ac.starlink.ast.Plot;
import uk.ac.starlink.ast.Region;

/**
 * The picture a region on the sky is drawn in: an image in ICRS, centred on the region, with the
 * projection and scale that its extent needs. A region with no centre or bounds is drawn on the
 * whole sky.
 */
public final class SkyPlots {

    /** The width and height of the image in pixels. */
    public static final int IMAGE_SIZE = 1000;

    /** The bounds of the image in its pixel coordinates. */
    public static final Rectangle2D.Double IMAGE = new Rectangle2D.Double(0.5, 0.5, IMAGE_SIZE, IMAGE_SIZE);

    static final double[] PLOT_BOX = {0.5, 0.5, IMAGE_SIZE + 0.5, IMAGE_SIZE + 0.5};

    /** The smallest extent, in degrees, that the scale is made for. */
    public static final double MIN_EXTENT = 0.1;

    /** The part of the image's width that a region's extent takes up. */
    private static final double FILL = 0.8;

    private static final double WHOLE_SKY_SCALE = 0.36;

    private SkyPlots() {}

    /**
     * Whether a region covers the whole sky, by its bounds: one is not a number that limits it, or
     * the upper declination is below the lower.
     *
     * @param region a Region on the sky
     * @return whether it does
     */
    public static boolean isWholeSky(Region region) {
        double[][] bounds = region.getRegionBounds();
        for (int i = 0; i < 2; i++) {
            if (!(Math.abs(bounds[0][i]) < Double.MAX_VALUE && Math.abs(bounds[1][i]) < Double.MAX_VALUE)) {
                return true;
            }
        }
        return bounds[1][1] < bounds[0][1];
    }

    /**
     * The centre and extent of a region: the centre of mass, on the sphere, of points on its
     * boundary, and twice the largest distance of one from there. This is how the CDS's programs
     * frame a MOC.
     *
     * @param region a Region on the sky, in ICRS
     * @return the right ascension, from 0 to 360, and declination of the centre, and the extent, all
     *     in degrees; or null if the region covers the whole sky, or the points have no centre, as
     *     those of a great circle have not
     */
    public static double[] extent(Region region) {
        if (isWholeSky(region)) {
            return null;
        }
        double[][] mesh = region.getRegionMesh(true);
        int n = mesh[0].length;
        double[][] points = new double[n][];
        double[] c = new double[3];
        for (int i = 0; i < n; i++) {
            if (mesh[0][i] != AstObject.AST__BAD && mesh[1][i] != AstObject.AST__BAD) {
                double cosDec = Math.cos(mesh[1][i]);
                points[i] = new double[] {
                    cosDec * Math.cos(mesh[0][i]), cosDec * Math.sin(mesh[0][i]), Math.sin(mesh[1][i])
                };
                for (int j = 0; j < 3; j++) {
                    c[j] += points[i][j];
                }
            }
        }
        double norm = Math.sqrt(dot(c, c));
        // What is left by rounding when the vectors of a great circle cancel.
        if (norm < 1e-9) {
            return null;
        }
        for (int j = 0; j < 3; j++) {
            c[j] /= norm;
        }
        double radius = 0.0;
        for (double[] p : points) {
            if (p != null) {
                double[] x = {c[1] * p[2] - c[2] * p[1], c[2] * p[0] - c[0] * p[2], c[0] * p[1] - c[1] * p[0]};
                radius = Math.max(radius, Math.atan2(Math.sqrt(dot(x, x)), dot(c, p)));
            }
        }
        double ra = Math.toDegrees(Math.atan2(c[1], c[0]));
        return new double[] {
            ra < 0.0 ? ra + 360.0 : ra, Math.toDegrees(Math.atan2(c[2], Math.hypot(c[0], c[1]))), Math.toDegrees(2.0 * radius)
        };
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    /**
     * The FITS code of the projection for an extent.
     *
     * @param extent what {@link #extent} gives, or null for the whole sky
     * @return {@code TAN} under 30 degrees, {@code ZEA} under 150, and otherwise {@code AIT}
     */
    public static String projection(double[] extent) {
        if (extent == null || extent[2] >= 150.0) {
            return "AIT";
        }
        return extent[2] < 30.0 ? "TAN" : "ZEA";
    }

    /**
     * The FITS header of the image for an extent.
     *
     * @param extent what {@link #extent} gives, or null for the whole sky
     * @return its cards
     */
    public static String[] header(double[] extent) {
        String proj = projection(extent);
        double scale =
                "AIT".equals(proj) ? WHOLE_SKY_SCALE : Math.max(extent[2], MIN_EXTENT) / FILL / IMAGE_SIZE;
        double crpix = IMAGE_SIZE / 2.0 + 0.5;
        return new String[] {
            "NAXIS1  = " + IMAGE_SIZE,
            "NAXIS2  = " + IMAGE_SIZE,
            "CTYPE1  = 'RA---" + proj + "'",
            "CTYPE2  = 'DEC--" + proj + "'",
            "CRPIX1  = " + crpix,
            "CRPIX2  = " + crpix,
            "CRVAL1  = " + (extent == null ? 0.0 : extent[0]),
            "CRVAL2  = " + (extent == null ? 0.0 : extent[1]),
            "CDELT1  = " + -scale,
            "CDELT2  = " + scale,
            "RADESYS = 'ICRS'",
        };
    }

    /**
     * The coordinates of the image for an extent: from its pixels to ICRS.
     *
     * @param extent what {@link #extent} gives, or null for the whole sky
     * @return the FrameSet
     * @throws DrawException if the header gives none
     */
    public static FrameSet grid(double[] extent) throws DrawException {
        try {
            FitsChan fc = new FitsChan();
            for (String card : header(extent)) {
                fc.putFits(card, false);
            }
            fc.clear("Card");
            AstObject object = fc.read();
            if (object instanceof FrameSet) {
                return (FrameSet) object;
            }
            throw new DrawException("The header of the picture holds no coordinate system", null);
        } catch (AstException e) {
            throw new DrawException(e.getMessage(), e);
        }
    }

    /**
     * The Plot of a part of the image.
     *
     * @param grid the coordinates of the image
     * @param title the title
     * @param attr Plot attributes to apply
     * @param gbox where to draw it, in pixels with y downward
     * @param pbox the part, in the image's pixels: {@code {x1, y1, x2, y2}}
     * @return the Plot
     * @throws DrawException with the library's message if there can be no such Plot
     */
    public static Plot plot(FrameSet grid, String title, String attr, Rectangle2D.Float gbox, double[] pbox)
            throws DrawException {
        try {
            Plot plot = new Plot(grid, gbox, pbox);
            // The page is black, and DefaultGrf's own default colour is too.
            plot.set("Colour=1");
            plot.setTitle(title);
            Plots.applySettings(plot, attr);
            return plot;
        } catch (AstException e) {
            throw new DrawException(e.getMessage(), e);
        }
    }
}
