package uk.ac.starlink.ast;

import java.util.Arrays;

/**
 * The values a grid records for the attributes of a Plot that are left unset, which getting such
 * an attribute reads (C's {@code ugap}, {@code uedge} and the like, set by {@code SetUsed*}).
 * Each starts as C's marker for "not recorded": {@code AST__BAD} for a floating-point value and -1
 * for an integer one. The arrays hold three axes, as C's do.
 *
 * <p>Ported from Rust {@code plot/grid.rs} ({@code UsedState}).
 */
final class PlotUsed {

    /** The gap between major tick marks on each axis. */
    final double[] gap = new double[3];

    /** The ratio between major tick marks on each axis. */
    final double[] logGap = new double[3];

    /** The tick mark origin on each axis. */
    final double[] centre = new double[3];

    /** The edge each axis is labelled on, as C's code: 0 left, 1 top, 2 right, 3 bottom. */
    final int[] edge = new int[3];

    /** Where the numerical labels of each axis are put. */
    final double[] labelAt = new double[3];

    /** Whether each axis's descriptive label includes its units. */
    final int[] labelUnits = new int[3];

    /** Whether the ticks of each axis are spaced logarithmically. */
    final int[] logTicks = new int[3];

    /** Whether the numerical labels of each axis are in the form 10^x. */
    final int[] logLabel = new int[3];

    /** The number of divisions between major tick marks on each axis. */
    final int[] minTick = new int[3];

    /** Whether each axis has a descriptive label. */
    final int[] textLab = new int[3];

    /** The length of the major tick marks of each axis. */
    final double[] majTickLen = new double[3];

    /** Whether a grid covering the plotting area was drawn. */
    int grid = -1;

    /** The labelling scheme: 0 exterior, anything else interior. */
    int labelling = -1;

    /** Whether a border was drawn. */
    int border = -1;

    PlotUsed() {
        Arrays.fill(gap, AstObject.AST__BAD);
        Arrays.fill(logGap, AstObject.AST__BAD);
        Arrays.fill(centre, AstObject.AST__BAD);
        Arrays.fill(edge, -1);
        Arrays.fill(labelAt, AstObject.AST__BAD);
        Arrays.fill(labelUnits, -1);
        Arrays.fill(logTicks, -1);
        Arrays.fill(logLabel, -1);
        Arrays.fill(minTick, -1);
        Arrays.fill(textLab, -1);
        Arrays.fill(majTickLen, AstObject.AST__BAD);
    }

    /** A copy of these values. */
    PlotUsed copy() {
        PlotUsed c = new PlotUsed();
        System.arraycopy(gap, 0, c.gap, 0, 3);
        System.arraycopy(logGap, 0, c.logGap, 0, 3);
        System.arraycopy(centre, 0, c.centre, 0, 3);
        System.arraycopy(edge, 0, c.edge, 0, 3);
        System.arraycopy(labelAt, 0, c.labelAt, 0, 3);
        System.arraycopy(labelUnits, 0, c.labelUnits, 0, 3);
        System.arraycopy(logTicks, 0, c.logTicks, 0, 3);
        System.arraycopy(logLabel, 0, c.logLabel, 0, 3);
        System.arraycopy(minTick, 0, c.minTick, 0, 3);
        System.arraycopy(textLab, 0, c.textLab, 0, 3);
        System.arraycopy(majTickLen, 0, c.majTickLen, 0, 3);
        c.grid = grid;
        c.labelling = labelling;
        c.border = border;
        return c;
    }
}
