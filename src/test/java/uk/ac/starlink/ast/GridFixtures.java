package uk.ac.starlink.ast;

import java.util.function.Function;
import uk.ac.starlink.ast.testsupport.Fixtures;

/** The Plots of the grid tests: a FITS header of the C fixtures, as C's {@code testgrid.c} and its relatives build them. */
final class GridFixtures {

    private GridFixtures() {}

    /**
     * The graphics box {@code testgridgap.c} gives a plot box: 0.1 to 0.9, shrunk on one axis to
     * keep the aspect ratio, the shrunk bounds computed in double precision and then rounded to
     * single, with no guard on the aspect ratio.
     */
    static float[] testgridgapGbox(double[] pbox) {
        double asp = (pbox[3] - pbox[1]) / (pbox[2] - pbox[0]);
        if (asp > 1.0) {
            return new float[] {(float) (0.5 - 0.4 / asp), 0.1f, (float) (0.5 + 0.4 / asp), 0.9f};
        }
        return new float[] {0.1f, (float) (0.5 - 0.4 * asp), 0.9f, (float) (0.5 + 0.4 * asp)};
    }

    /**
     * The Plot of a FITS header under the C fixtures: the header read through a FitsChan with the
     * attributes {@code fattr}, a Plot of it titled "A FITS test" on the graphics box {@code gbox}
     * gives for the plot box, and the attributes {@code attr} set.
     *
     * @param rel the header's path under the fixtures directory
     * @param pbox the plot box, or null for the header's pixel grid
     */
    static Plot fixturePlot(String rel, String attr, String fattr, double[] pbox, Function<double[], float[]> gbox) {
        double[] box = pbox != null ? pbox : PlotDrawTest.naxisBox(Fixtures.read(rel));
        Plot plot = new Plot((Frame) PlotDrawTest.readHead(rel, fattr), gbox.apply(box), box);
        plot.setTitle("A FITS test");
        if (!attr.isEmpty()) {
            plot.set(attr);
        }
        return plot;
    }

    /** {@link #fixturePlot} on the graphics box {@code testgrid.c} uses. */
    static Plot fixturePlot(String rel, String attr, String fattr, double[] pbox) {
        return fixturePlot(rel, attr, fattr, pbox, PlotDrawTest::testgridGbox);
    }
}
