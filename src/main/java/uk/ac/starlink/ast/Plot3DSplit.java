package uk.ac.starlink.ast;

/**
 * The three 2-dimensional FrameSets a Plot3D's Plots show, made from a FrameSet with three axes in
 * its base and current Frames: a pair of world axes that depend on two base axes alone gives one,
 * and the third world axis against each axis of the pair the other two.
 *
 * <p>Ported from C {@code plot3d.c} ({@code SplitFrameSet} and {@code Fset3D}) with Rust {@code
 * plot3d/split.rs}.
 */
final class Plot3DSplit {

    private Plot3DSplit() {}

    /** The result of {@link #split}. Each array is in the order XY, XZ, YZ. */
    static final class Split {
        /** The FrameSet for each Plot. */
        final FrameSet[] fsets;

        /** Whether each axis of each Plot is labelled. */
        final boolean[][] label;

        /** The world axis, from 0, that each axis of each Plot shows. */
        final int[][] wcs;

        /** The Plot that spans the pair of world axes: {@link Plot3D#XY}, {@link Plot3D#XZ} or {@link Plot3D#YZ}. */
        final int basePlane;

        Split(FrameSet[] fsets, boolean[][] label, int[][] wcs, int basePlane) {
            this.fsets = fsets;
            this.label = label;
            this.wcs = wcs;
            this.basePlane = basePlane;
        }
    }

    /**
     * C's {@code Fset3D}: {@code fs} unchanged if its base Frame has three axes or fewer; otherwise
     * with a new 3-D Frame of that Frame's first three axes, joined to it by a PermMap that gives the
     * other axes the value 0, as the new base Frame.
     */
    static FrameSet fset3D(FrameSet fs) {
        Frame frm = fs.getFrame(FrameSet.AST__BASE);
        int nax = frm.getNaxes();
        if (nax <= 3) {
            return fs;
        }
        Frame newfrm = pick(frm, 0, 1, 2);
        int[] inperm = new int[nax];
        for (int i = 0; i < nax; i++) {
            inperm[i] = i < 3 ? i + 1 : -1;
        }
        PermMap map = new PermMap(nax, inperm, 3, new int[] {1, 2, 3}, new double[] {0.0});
        int ic = fs.getCurrent();
        fs.addFrame(FrameSet.AST__BASE, map, newfrm);
        fs.setBase(FrameSet.AST__CURRENT);
        fs.setCurrent(ic);
        return fs;
    }

    /** The Frame of the axes of {@code frame} given, numbered from 0. */
    private static Frame pick(Frame frame, int... axes) {
        int[] oneBased = new int[axes.length];
        for (int i = 0; i < axes.length; i++) {
            oneBased[i] = axes[i] + 1;
        }
        return frame.pickAxes(axes.length, oneBased, null);
    }

    private static FrameSet twoFrames(Frame base, Mapping map, Frame current) {
        FrameSet fs = new FrameSet(base);
        fs.addFrame(FrameSet.AST__BASE, map, current);
        return fs;
    }

    /**
     * C's {@code SplitFrameSet}.
     *
     * @param fs the FrameSet, with three axes in its base Frame
     * @param cls the class of the FrameSet, for the message of the error
     * @throws AstException with status {@code AST__3DFSET} if no pair of world axes and a third
     *     each depend on base axes of their own
     */
    static Split split(FrameSet fs, String cls) {
        String text = "astInitPlot3D(Plot3D): Supplied " + cls + " contains no independent axes.";
        Split split;
        try {
            split = trySplit(fs);
        } catch (AstException e) {
            throw Ast.reportAfter(e, AstException.AST__3DFSET, text);
        }
        if (split == null) {
            throw Ast.err(AstException.AST__3DFSET, text);
        }
        return split;
    }

    /** The world axes against each other in one Plot, before it is known which Plot it is. */
    private static final class Side {
        final FrameSet fset;
        final boolean[] label;
        final int[] wcs;

        Side(FrameSet fset, boolean[] label, int[] wcs) {
            this.fset = fset;
            this.label = label;
            this.wcs = wcs;
        }
    }

    private static Split trySplit(FrameSet fs) {
        Mapping map = fs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT).simplify();
        Frame bfrm = fs.getFrame(FrameSet.AST__BASE);
        Frame cfrm = fs.getFrame(FrameSet.AST__CURRENT);
        for (int i = 0; i < 3; i++) {
            // The pairs of base axes, in the order XY, XZ, YZ.
            int[] axin = {i < 2 ? 0 : 1, i == 0 ? 1 : 2};
            MapSplit pair = map.mapSplit(axin);
            if (pair == null || pair.map.getNout() != 2) {
                continue;
            }
            int other = 3 - axin[0] - axin[1];
            MapSplit single = map.mapSplit(new int[] {other});
            if (single == null || single.map.getNout() != 1) {
                continue;
            }
            int[] axout = pair.outputs;
            int otherOut = single.outputs[0];

            Side side1 = new Side(
                    twoFrames(pick(bfrm, axin), pair.map, pick(cfrm, axout)),
                    new boolean[] {true, true},
                    new int[] {axout[0], axout[1]});
            Frame cfrm1d = pick(cfrm, otherOut);
            Side side2 = mixed(bfrm, axin[0], axout[0], other, otherOut, single.map, cfrm1d, i < 2, true);
            Side side3 = mixed(bfrm, axin[1], axout[1], other, otherOut, single.map, cfrm1d, i == 0, false);
            switch (i) {
                case 0:
                    return assemble(side1, side2, side3, Plot3D.XY);
                case 1:
                    return assemble(side2, side1, side3, Plot3D.XZ);
                default:
                    return assemble(side2, side3, side1, Plot3D.YZ);
            }
        }
        return null;
    }

    private static Split assemble(Side xy, Side xz, Side yz, int basePlane) {
        return new Split(
                new FrameSet[] {xy.fset, xz.fset, yz.fset},
                new boolean[][] {xy.label, xz.label, yz.label},
                new int[][] {xy.wcs, xz.wcs, yz.wcs},
                basePlane);
    }

    /**
     * The Plot of the third world axis against one of the pair, which is shown by the base axis
     * {@code baseAxis} it goes with, in the base Frame's own coordinates.
     *
     * @param pairAxis the world axis of the pair
     * @param other the base axis on which the third world axis, {@code otherOut}, depends
     * @param pairFirst whether the axis of the pair is the first of the Plot
     * @param labelled whether the third world axis is labelled on this Plot
     */
    private static Side mixed(
            Frame bfrm,
            int baseAxis,
            int pairAxis,
            int other,
            int otherOut,
            Mapping map1d,
            Frame cfrm1d,
            boolean pairFirst,
            boolean labelled) {
        Frame dummy = pick(bfrm, baseAxis);
        UnitMap unit = new UnitMap(1);
        if (pairFirst) {
            return new Side(
                    twoFrames(pick(bfrm, baseAxis, other), new CmpMap(unit, map1d, false), new CmpFrame(dummy, cfrm1d)),
                    new boolean[] {false, labelled},
                    new int[] {pairAxis, otherOut});
        }
        return new Side(
                twoFrames(pick(bfrm, other, baseAxis), new CmpMap(map1d, unit, false), new CmpFrame(cfrm1d, dummy)),
                new boolean[] {labelled, false},
                new int[] {otherOut, pairAxis});
    }
}
