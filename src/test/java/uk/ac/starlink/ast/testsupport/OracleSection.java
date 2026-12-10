package uk.ac.starlink.ast.testsupport;

import java.util.Collections;
import java.util.List;

/**
 * One section of a C transform oracle: sampled inputs and the C library's outputs for one fixture
 * in one direction, with the tolerances stated in the oracle file's header.
 */
public final class OracleSection {

    /** The fixture path, relative to {@link Fixtures#root}. */
    public final String path;

    /** Number of input coordinates. */
    public final int nin;

    /** Number of output coordinates. */
    public final int nout;

    /** Whether the section records the forward transformation. */
    public final boolean forward;

    /** One row per point: {@code nin} inputs then {@code nout} outputs, BAD read as {@link CValues#BAD}. */
    public final double[][] rows;

    /** Tolerances of the live outputs against the recorded values. */
    public final double rtol;

    public final double atol;

    /** Tolerances of a {@code .map} fixture against its {@code .simp}. */
    public final double equivRtol;

    public final double equivAtol;

    /** Tolerances of the round trip of inverse after forward. */
    public final double rtripRtol;

    public final double rtripAtol;

    /**
     * The kind of each output axis that the section's {@code # axes:} line names ({@code lon},
     * {@code lat}, {@code lonoff}, {@code latoff}, {@code spec}, {@code dsb}, {@code time}, {@code
     * flux} or {@code other}), or an empty list for a section with no such line. C writes the line
     * after the forward section of a fixture that loads as a FrameSet, describing its current Frame.
     */
    public final List<String> axisKinds;

    /**
     * The unit of each output axis that the section's {@code # axes:} line names, as C writes it:
     * {@code rad} for a sky axis, otherwise the Frame's {@code Unit(i)} with each space written as
     * {@code _}, or {@code -} when it is empty; an empty list for a section with no such line.
     */
    public final List<String> axisUnits;

    OracleSection(
            String path,
            int nin,
            int nout,
            boolean forward,
            double[][] rows,
            double[] tol,
            List<String> axisKinds,
            List<String> axisUnits) {
        this.path = path;
        this.nin = nin;
        this.nout = nout;
        this.forward = forward;
        this.rows = rows;
        this.rtol = tol[0];
        this.atol = tol[1];
        this.equivRtol = tol[2];
        this.equivAtol = tol[3];
        this.rtripRtol = tol[4];
        this.rtripAtol = tol[5];
        this.axisKinds = Collections.unmodifiableList(axisKinds);
        this.axisUnits = Collections.unmodifiableList(axisUnits);
    }

    /** Number of points. */
    public int npoint() {
        return rows.length;
    }

    /** The inputs as {@code [nin][npoint]}. */
    public double[][] inputs() {
        return columns(0, nin);
    }

    /** The outputs as {@code [nout][npoint]}. */
    public double[][] outputs() {
        return columns(nin, nout);
    }

    private double[][] columns(int first, int n) {
        double[][] out = new double[n][rows.length];
        for (int p = 0; p < rows.length; p++) {
            for (int c = 0; c < n; c++) {
                out[c][p] = rows[p][first + c];
            }
        }
        return out;
    }

    @Override
    public String toString() {
        return "[" + path + " nin=" + nin + " nout=" + nout + " dir=" + (forward ? "forward" : "inverse") + "]";
    }
}
