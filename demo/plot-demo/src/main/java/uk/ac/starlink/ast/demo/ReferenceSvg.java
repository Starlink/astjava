package uk.ac.starlink.ast.demo;

import java.io.IOException;
import java.nio.file.Path;

/** C's committed reference SVGs and the PGPLOT-coloured form the C panel shows by default. */
public final class ReferenceSvg {

    /** The colour {@code grf_log.c} gives colour 1, which it takes from PLplot's colour map. */
    private static final String PLPLOT_COLOUR_1 = "#ff0000";

    /** PGPLOT's colour 1, the foreground, which {@code SvgGrf} and {@code DefaultGrf} draw. */
    private static final String PGPLOT_COLOUR_1 = "#ffffff";

    private ReferenceSvg() {}

    /**
     * Reads C's committed reference SVG of a case, which draws everything in colour 1 as red.
     *
     * @param fixtures the fixtures directory
     * @param c the case
     * @return the SVG's text
     * @throws IOException if the case has no reference or it cannot be read
     */
    public static String committed(Path fixtures, GridCase c) throws IOException {
        if (c.reference().isEmpty()) {
            throw new IOException(c.name() + " has no reference SVG");
        }
        return Fixtures.read(fixtures, c.reference());
    }

    /**
     * The reference as C draws it with the PGPLOT colour rule. Every committed reference uses
     * colour 1 alone, and C's capture with the colour fix applied differs from it only in that
     * colour, so the capture is the reference with that colour replaced.
     *
     * @param committed the committed reference's text
     * @return the SVG's text with colour 1 as PGPLOT draws it
     */
    public static String patched(String committed) {
        return committed.replace(PLPLOT_COLOUR_1, PGPLOT_COLOUR_1);
    }
}
