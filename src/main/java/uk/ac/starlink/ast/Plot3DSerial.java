package uk.ac.starlink.ast;

import java.util.Locale;

/**
 * A Plot3D's Native description: its Plot's, then Norm and RootCorner, the Plots that show each
 * world axis, and the three Plots themselves (C's {@code Dump} and {@code astLoadPlot3D}, plot3d.c).
 *
 * <p>The graphics box is not in a description, and C leaves it in a Plot3D it reads as whatever the
 * memory held. It is found here from the boxes of the three Plots.
 *
 * <p>Ported from Rust {@code plot3d/serial.rs}.
 */
final class Plot3DSerial {

    private static final char[] AXES = {'X', 'Y', 'Z'};

    private static final String[] PLANES = {"XY", "XZ", "YZ"};

    private Plot3DSerial() {}

    /** Writes the Plot3D class's part of a description, after the Plot class's part. */
    static void dump(Plot3D p, NativeNode node) {
        node.writeIsA("Plot", "Provide facilities for 2D graphical output");
        for (int axis = 1; axis <= 3; axis++) {
            node.writeDouble("Norm" + axis, p.testNorm(axis), true, p.getNorm(axis), "Text plane normal vector");
        }
        node.writeString("RootCn", p.testRootCorner(), true, p.getRootCorner(), "Corner where labelled axes meet");
        int[][] plots = p.axisPlots();
        int[][] indices = p.axisIndices();
        for (int k = 0; k < 2; k++) {
            String plot = k == 0 ? "Plot used to label the 3D " : "Other Plot touching the 3D ";
            String index = k == 0 ? "Plot axis index used to label the 3D " : "Other Plot axis index touching the 3D ";
            for (int i = 0; i < 3; i++) {
                node.writeInt("AxPl" + AXES[i] + (k + 1), true, true, plots[k][i], plot + AXES[i] + " axis");
            }
            for (int i = 0; i < 3; i++) {
                node.writeInt("AxIn" + AXES[i] + (k + 1), true, true, indices[k][i], index + AXES[i] + " axis");
            }
        }
        node.writeInt("BasePl", true, true, p.baseplot(), "Plot spanning two connected 3D axes");
        for (int plane = Plot3D.XY; plane <= Plot3D.YZ; plane++) {
            String name = PLANES[plane - 1];
            node.writeObject(
                    "Plot" + name, true, true, NativeNode.of(p.plane(plane)), "Plot describing the " + name + " plane");
        }
        node.writeInt("PixFrm", true, false, p.pixFrame(), "Index of original base Frame");
    }

    /** What the Plot3D class's part of a description holds. */
    static final class Items {
        final double[] norm = new double[3];

        /** The index of the root corner, or -1 if it is not set. */
        int corner = -1;

        final int[][] axisPlot = new int[2][3];

        final int[][] axisIndex = new int[2][3];

        int basePlane;

        final Plot[] planes = new Plot[3];

        int pixFrame;
    }

    private static AstException corrupt(String what) {
        return Ast.err(AstException.AST__LDERR, "astLoad(Plot3D): Corrupt Plot3D " + what);
    }

    private static boolean isPlane(int code) {
        return code >= Plot3D.XY && code <= Plot3D.YZ;
    }

    /**
     * Reads the Plot3D class's part of a description.
     *
     * @param nframe the number of Frames in the Plot3D, whose other parts have been loaded
     * @throws AstException with status {@code AST__INTER} if the root corner is not one, or {@code
     *     AST__LDERR} if another item is missing or invalid
     */
    static Items load(NativeNode whole, int nframe) {
        NativeNode node = whole.section("Plot3D");
        Items items = new Items();
        for (int i = 0; i < 3; i++) {
            items.norm[i] = node.readDouble("norm" + (i + 1), AstObject.AST__BAD);
        }
        String corner = node.readString("rootcn", " ");
        if (!" ".equals(corner)) {
            items.corner = Plot3D.cornerIndex(corner);
            if (items.corner < 0) {
                throw Ast.err(
                        AstException.AST__INTER,
                        "astRead(Plot3D): Corrupt Plot3D contains invalid RootCorner attribute value (" + corner
                                + ").");
            }
        }
        for (int k = 0; k < 2; k++) {
            for (int i = 0; i < 3; i++) {
                char axis = CScan.toLower(AXES[i]);
                items.axisPlot[k][i] = node.readInt("axpl" + axis + (k + 1), -1);
                items.axisIndex[k][i] = node.readInt("axin" + axis + (k + 1), -1);
            }
        }
        items.basePlane = node.readInt("basepl", -1);
        checkAxes(items);

        AstObject[] objects = new AstObject[3];
        for (int k = 0; k < 3; k++) {
            objects[k] = node.loadObject("plot" + PLANES[k].toLowerCase(Locale.ROOT));
        }
        for (int k = 0; k < 3; k++) {
            if (!(objects[k] instanceof Plot)
                    || ((Plot) objects[k]).getNin() != 2
                    || ((Plot) objects[k]).getNout() != 2) {
                throw corrupt("has a missing or invalid " + PLANES[k] + " Plot.");
            }
            items.planes[k] = (Plot) objects[k];
        }

        // C does not check this index, and fails when it is used.
        items.pixFrame = node.readInt("pixfrm", FrameSet.AST__NOFRAME);
        if (items.pixFrame < 1 || items.pixFrame > nframe) {
            throw corrupt("specifies an invalid pixel Frame index (" + items.pixFrame + ").");
        }
        return items;
    }

    private static void checkAxes(Items items) {
        for (int i = 0; i < 3; i++) {
            if (!isPlane(items.axisPlot[0][i]) || !isPlane(items.axisPlot[1][i])) {
                throw corrupt("specifies an invalid Plot for labelling 3D axis " + (i + 1) + ".");
            }
            for (int k = 0; k < 2; k++) {
                if (items.axisIndex[k][i] < 0 || items.axisIndex[k][i] > 1) {
                    throw corrupt("specifies an invalid Plot axis index for labelling 3D axis " + (i + 1) + ".");
                }
            }
        }
        if (!isPlane(items.basePlane)) {
            throw corrupt("specifies an invalid base Plot.");
        }
    }

    /**
     * The graphics box, {@code {x1, y1, z1, x2, y2, z2}}, that a Plot3D was made with, from the Plots
     * of its XY and XZ planes, which were made with the corners (x2, y1) and (x1, y2), and (x1, z1) and
     * (x2, z2). A Plot holds the limits of each axis in increasing order and whether they were given
     * reversed, and a root corner at the upper limit of Z has reversed the X axis of the XY Plot once
     * more.
     *
     * @param corner the index of the root corner
     */
    static double[] graphicsBox(Plot xy, Plot xz, int corner) {
        boolean mirrored = (corner & 4) != 0;
        boolean fromHigh = xy.xrev != mirrored;
        return new double[] {
            fromHigh ? xy.xlo : xy.xhi,
            xy.yrev ? xy.yhi : xy.ylo,
            xz.yrev ? xz.yhi : xz.ylo,
            fromHigh ? xy.xhi : xy.xlo,
            xy.yrev ? xy.ylo : xy.yhi,
            xz.yrev ? xz.ylo : xz.yhi
        };
    }
}
