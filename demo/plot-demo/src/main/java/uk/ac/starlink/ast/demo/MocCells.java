package uk.ac.starlink.ast.demo;

import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.List;
import uk.ac.starlink.ast.AstObject;
import uk.ac.starlink.ast.FrameSet;
import uk.ac.starlink.ast.Moc;
import uk.ac.starlink.ast.PointList;
import uk.ac.starlink.ast.Region;

/**
 * Mocs made from regions, compared with those of the CDS, and their cells as shapes. The edges of the
 * cells are those {@link Moc#cellBoundary} gives, put in the picture by its own coordinates, so what
 * is seen is AST's work alone.
 */
public final class MocCells {

    private MocCells() {}

    /** A cell of a Moc. */
    public static final class Cell {

        private final int order;
        private final long npix;
        private final double[][] sky;
        private final Path2D.Double outline;

        Cell(int order, long npix, double[][] sky, Path2D.Double outline) {
            this.order = order;
            this.npix = npix;
            this.sky = sky;
            this.outline = outline;
        }

        /** Returns the HEALPix order of the cell. */
        public int order() {
            return order;
        }

        /** Returns the index of the cell in its order, in the nested scheme. */
        public long npix() {
            return npix;
        }

        /** Returns points along the edge of the cell: their right ascensions and declinations, in radians. */
        public double[][] sky() {
            return sky;
        }

        /**
         * Returns the cell in the pixels of the image, or null if it cannot be filled, because the edge
         * of the image or of the projection cuts it.
         */
        public Path2D.Double outline() {
            return outline;
        }
    }

    /**
     * How many parts to divide each edge of a cell into: more for a larger cell, whose edges are seen
     * to be curved, but at least two, so that no two points of a whole cell are more than half an edge
     * apart, which is how a cell cut by the edge of the projection is known.
     *
     * @param order the MaxOrder of the Moc
     * @param cellOrder the order of the cell
     * @return 2, 4, 8 or 16
     */
    public static int subdivision(int order, int cellOrder) {
        return 1 << Math.max(1, Math.min(4, order - cellOrder));
    }

    /**
     * The cells of a Moc. One cannot be filled if a point of its edge has no place in the image or is
     * outside it, or if two points next to each other are more than half the image apart.
     *
     * @param grid the coordinates of the image, from its pixels to ICRS
     * @param moc the Moc
     * @param order its MaxOrder
     * @return the cells
     */
    public static List<Cell> of(FrameSet grid, Moc moc, int order) {
        int n = moc.getMocLength();
        long[][] ids = new long[n][];
        double[][][] skies = new double[n][][];
        int npoint = 0;
        for (int i = 0; i < n; i++) {
            ids[i] = moc.getCell(i);
            int cellOrder = (int) ids[i][0];
            skies[i] = moc.cellBoundary(cellOrder, ids[i][1], subdivision(order, cellOrder));
            npoint += skies[i][0].length;
        }
        List<Cell> cells = new ArrayList<>(n);
        if (n == 0) {
            return cells;
        }
        // One transformation of all the points takes much less time than one for each cell.
        double[][] all = new double[2][npoint];
        int at = 0;
        for (double[][] sky : skies) {
            System.arraycopy(sky[0], 0, all[0], at, sky[0].length);
            System.arraycopy(sky[1], 0, all[1], at, sky[1].length);
            at += sky[0].length;
        }
        double[][] pixels = grid.tranP(npoint, 2, all, false, 2);
        at = 0;
        for (int i = 0; i < n; i++) {
            int np = skies[i][0].length;
            cells.add(new Cell((int) ids[i][0], ids[i][1], skies[i], outline(pixels, at, np)));
            at += np;
        }
        return cells;
    }

    private static Path2D.Double outline(double[][] pixels, int from, int n) {
        double half = 0.5 * SkyPlots.IMAGE_SIZE;
        double lastX = pixels[0][from + n - 1];
        double lastY = pixels[1][from + n - 1];
        Path2D.Double path = new Path2D.Double(Path2D.WIND_NON_ZERO, n + 1);
        for (int i = from; i < from + n; i++) {
            double x = pixels[0][i];
            double y = pixels[1][i];
            boolean good = x != AstObject.AST__BAD
                    && y != AstObject.AST__BAD
                    && x >= SkyPlots.PLOT_BOX[0]
                    && x <= SkyPlots.PLOT_BOX[2]
                    && y >= SkyPlots.PLOT_BOX[1]
                    && y <= SkyPlots.PLOT_BOX[3];
            if (!good || Math.abs(x - lastX) > half || Math.abs(y - lastY) > half) {
                return null;
            }
            if (i == from) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
            lastX = x;
            lastY = y;
        }
        path.closePath();
        return path;
    }

    /**
     * Makes the Moc of a region.
     *
     * @param region the Region
     * @param order the Moc's MaxOrder
     * @param minEqualsMax whether to set MinOrder to the same, so that every cell in the region's box
     *     is tested
     * @return the Moc
     */
    public static Moc build(Region region, int order, boolean minEqualsMax) {
        Moc moc = new Moc();
        moc.setMaxOrder(order);
        if (minEqualsMax) {
            moc.setMinOrder(order);
        }
        moc.addRegion(Moc.AST__OR, region);
        return moc;
    }

    /**
     * Reads a string MOC.
     *
     * @param text the text
     * @return the Moc, whose MaxOrder is the highest order in the text
     */
    public static Moc parse(String text) {
        Moc moc = new Moc();
        moc.addMocString(Moc.AST__OR, false, -1, text);
        return moc;
    }

    /**
     * The cells of a region's Moc that are outside the limits the CDS's programs give.
     *
     * @param ast the Moc
     * @param fullin the cells wholly inside the region, which it should have
     * @param overlap the cells the region touches, outside which it should have none
     * @return the cells missing, and those beyond
     */
    public static Moc[] outside(Moc ast, Moc fullin, Moc overlap) {
        return new Moc[] {minus(fullin, ast), minus(ast, overlap)};
    }

    /** The cells of one Moc that are not in another. */
    static Moc minus(Moc a, Moc b) {
        Moc result = (Moc) a.copy();
        result.addRegion(Moc.AST__XOR, b);
        // An empty Moc may take the whole of an area it is combined with by AND.
        if (result.getMocLength() != 0) {
            result.addRegion(Moc.AST__AND, a);
        }
        return result;
    }

    /**
     * Why a region's Moc is empty.
     *
     * @param region the Region
     * @param moc its Moc
     * @return the reason, or an empty string if the Moc has cells
     */
    public static String emptyReason(Region region, Moc moc) {
        if (moc.getMocLength() != 0) {
            return "";
        } else if (region instanceof PointList) {
            return "no cell has its centre at the point";
        } else if (SkyPlots.isWholeSky(region)) {
            return "AST, as the C library, makes an empty Moc of the whole sky (Starlink/ast issue 116)";
        } else {
            return "no cell has its centre inside the region at this order";
        }
    }
}
