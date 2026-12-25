package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/** Tests of {@link FitsAddColumns}: translation of the tests of Rust {@code add_columns.rs}. */
class FitsAddColumnsTest {

    /** The full matrix, by columns, with constant axes at zero and no rounding error; {@code sky}: axes 1 and 2 are. */
    private static double[][] full(int nout, boolean sky, int[] wperm, double[]... cols) {
        return FitsAddColumns.addColumns(
                nout, cols.length, cols, sky ? 0 : -1, sky ? 1 : -1, wperm, new double[nout], new double[nout]);
    }

    @Test
    void aSquareMatrixIsReturnedUnchanged() {
        double[][] cols = {{1.0, 2.0}, {3.0, 4.0}};
        assertArrayEquals(cols, full(2, false, new int[] {0, 1}, cols));
    }

    /**
     * The spectrum of a long slit aligned with north: the missing axis is perpendicular to the slit on the sky
     * with the same pixel size, and moves longitude in the opposite sense to latitude.
     */
    @Test
    void aMissingSkyAxisIsPerpendicularToTheSlit() {
        double[][] got =
                full(3, true, new int[] {2, 0, 1}, new double[] {0.0, 0.5, 0.0}, new double[] {0.0, 0.0, 10.0});
        assertArrayEquals(new double[] {-0.5, 0.0, 0.0}, got[2]);
    }

    /** With only a spectral axis, longitude and latitude are constant, and each gets a pixel of one degree. */
    @Test
    void constantSkyAxesGetPixelsOfADegree() {
        double[][] got = full(3, true, new int[] {1, 2, 0}, new double[] {0.0, 0.0, 10.0});
        assertArrayEquals(new double[] {-1.0, 0.0, 0.0}, got[1]);
        assertArrayEquals(new double[] {0.0, 1.0, 0.0}, got[2]);
    }

    /** The pixel of a constant axis is no larger than its value, and at least 100 times the rounding error in it. */
    @Test
    void thePixelOfAConstantAxisSuitsItsValue() {
        double[][] cases = {{0.0, 0.0, 1.0}, {1.6e-16, 0.0, 1.6e-16}, {250.0, 0.0, 1.0}, {1.0e18, 900.0, 9.0e4}};
        for (double[] c : cases) {
            double[][] got = FitsAddColumns.addColumns(
                    2,
                    1,
                    new double[][] {{1.0, 0.0}},
                    -1,
                    -1,
                    new int[] {0, 1},
                    new double[] {0.0, c[0]},
                    new double[] {0.0, c[1]});
            assertArrayEquals(new double[] {0.0, c[2]}, got[1], "value " + c[0]);
        }
    }

    /**
     * The missing axis is associated with the only world axis that the supplied one changes, so it changes the
     * other instead.
     */
    @Test
    void aMissingAxisDoesNotRepeatTheSuppliedOne() {
        assertArrayEquals(
                new double[][] {{0.0, 2.0}, {1.0, 0.0}}, full(2, false, new int[] {0, 1}, new double[] {0.0, 2.0}));
    }

    /** A grid axis given as null is missing even though it is not the last. */
    @Test
    void anAxisInTheMiddleCanBeMissing() {
        assertArrayEquals(
                new double[][] {{1.0, 0.0}, {0.0, 3.0}},
                full(2, false, new int[] {0, 1}, null, new double[] {0.0, 3.0}));
    }

    @Test
    void dependentColumnsGiveNone() {
        assertNull(full(3, false, new int[] {0, 1, 2}, new double[] {1.0, 1.0, 0.0}, new double[] {2.0, 2.0, 0.0}));
        assertNull(full(2, false, new int[] {0, 1}, new double[] {0.0, 0.0}));
    }
}
