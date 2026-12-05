package uk.ac.starlink.ast;

/**
 * The border round the regions of the plotting area where the current Frame's coordinates are
 * valid: the edges of the plotting area, and the boundary inside it between valid and invalid
 * coordinates, found by sampling the Plot on a grid and refining the cells that hold the boundary.
 *
 * <p>Ported from C {@code plot.c} ({@code Border}, {@code Boundary}, {@code TraceBorder}, {@code
 * GraphGrid} and {@code MakeGrid}) with Rust {@code plot/border.rs} and {@code plot/sample.rs}.
 */
final class PlotBorder {

    private static final double BAD = AstObject.AST__BAD;

    private PlotBorder() {}

    /**
     * C's {@code Border}: draws the border.
     *
     * @return whether any invalid coordinates were found
     */
    static boolean border(Plot p) {
        PlotGrfAttrs.resetBoxp(p);
        PlotCurves.checkBase2D(p, "astBorder");
        Plot reduced = p.fset2DCurrent();
        if (reduced == null) {
            return border2D(p);
        }
        p.lendDrawState(reduced);
        try {
            return border2D(reduced);
        } finally {
            p.returnDrawState(reduced);
        }
    }

    private static boolean border2D(Plot p) {
        int naxes = p.getNout();
        if (naxes != 2) {
            throw Ast.err(
                    AstException.AST__NAXIN,
                    "astBorder(" + p.astClass() + "): Number of axes (" + naxes
                            + ") in the current Frame of the supplied " + p.astClass()
                            + " is invalid - this number should be 2.");
        }
        PlotGrfAttrs.resetGrf(p);
        PlotGrfAttrs.grfAttrs(p, PlotElement.BORDER, true, Grf.GRF__LINE);
        double xlo = p.xlo;
        double xhi = p.xhi;
        double ylo = p.ylo;
        double yhi = p.yhi;
        PlotCurves.linePlot(p, xlo, ylo, xhi, ylo, true, "astBorder");
        PlotCurves.linePlot(p, xhi, ylo, xhi, yhi, true, "astBorder");
        PlotCurves.linePlot(p, xhi, yhi, xlo, yhi, true, "astBorder");
        PlotCurves.linePlot(p, xlo, yhi, xlo, ylo, true, "astBorder");
        boolean inval = boundary(p);
        PlotCurves.fpoly(p);
        PlotGrfAttrs.grfAttrs(p, PlotElement.BORDER, false, Grf.GRF__LINE);
        return inval;
    }

    /**
     * C's {@code Boundary}: draws the boundary inside the plotting area between valid and invalid
     * coordinates, or the outline of a Region that traces its own. (C disables {@code astRate} while tracing, for speed; Mappings here have no such
     * switch.)
     *
     * @return whether any invalid coordinates were found
     */
    private static boolean boundary(Plot p) {
        // A Region that can trace its own boundary is drawn from that.
        if (PlotCurves.drawRegion(p, "astBorder")) {
            return false;
        }
        double tol = 0.25 * p.tol();
        // C: `(int) 4*pow( tol, power ) + 10`, which casts only the 4.
        int dim = (int) (4.0 * Math.pow(tol, -0.666666666) + 10.0);
        dim = Math.max(3, Math.min(400, dim));
        // C measures both from the x extent.
        double dx = Math.abs(p.xhi - p.xlo);
        double dy = Math.abs(p.xhi - p.xlo);
        tol *= dx > dy ? dx : dy;
        double xlo = p.xlo;
        double xhi = p.xhi;
        double ylo = p.ylo;
        double yhi = p.yhi;
        Frame cfrm = p.getFrame(FrameSet.AST__CURRENT);
        if (cfrm instanceof Region) {
            // For a Region that does not trace its own boundary, a grid as fine over the graphics
            // bounds of the Region as the usual grid is over the plotting area.
            Mapping map = p.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
            map.invert();
            Region breg = ((Region) cfrm).mapRegionInto(map.removeRegions(), p.getFrame(FrameSet.AST__BASE));
            double[][] bounds = breg.getRegionBounds();
            double rat = ((bounds[1][0] - bounds[0][0]) * (bounds[1][1] - bounds[0][1]))
                    / ((p.xhi - p.xlo) * (p.yhi - p.ylo));
            rat = Math.sqrt(rat);
            dim = Math.max(3, Math.min(2000, (int) (rat * dim)));
            xlo = bounds[0][0];
            ylo = bounds[0][1];
            xhi = bounds[1][0];
            yhi = bounds[1][1];
        }
        return traceBorder(p, xlo, xhi, ylo, yhi, dim, tol, new boolean[4]);
    }

    /** C's {@code GraphGrid}: a regular grid of {@code dim} by {@code dim} graphics positions, {@code {xs, ys}}. */
    static double[][] graphGrid(int dim, boolean disk, double xlo, double xhi, double ylo, double yhi) {
        double dx = (xhi - xlo) / (dim - 1);
        double dy = (yhi - ylo) / (dim - 1);
        double cen = 0.5 * (dim - 1);
        double r2 = 1.9 * cen * cen;
        double[] px = new double[dim * dim];
        double[] py = new double[dim * dim];
        int n = 0;
        for (int j = 0; j < dim; j++) {
            double dy2 = j - cen;
            dy2 *= dy2;
            double y = ylo + j * dy;
            for (int i = 0; i < dim; i++) {
                boolean ok = true;
                if (disk) {
                    double dx2 = i - cen;
                    dx2 *= dx2;
                    ok = dx2 + dy2 <= r2;
                }
                if (ok) {
                    px[n] = xlo + i * dx;
                    py[n++] = y;
                }
            }
        }
        return new double[][] {java.util.Arrays.copyOf(px, n), java.util.Arrays.copyOf(py, n)};
    }

    /**
     * C's {@code MakeGrid}: the physical positions of a regular grid of graphics positions, in the
     * Plot's base to current Mapping.
     *
     * @return the physical positions, {@code [ncoord][npoint]}
     */
    static double[][] makeGrid(Plot p, double[][] graph, Frame frm, boolean norm) {
        return p.trans(frm, null, graph, graph[0].length, true, norm);
    }

    /**
     * C's {@code TraceBorder}: draws the boundary between valid and invalid coordinates in a
     * rectangle of graphics coordinates by sampling it on a {@code dim} by {@code dim} grid and
     * tracing each cell that holds a boundary, recursively until the cells are smaller than {@code
     * tol}.
     *
     * @param edges receives whether the boundary reaches the left, top, right and bottom edges
     * @return whether any invalid coordinates were found
     */
    private static boolean traceBorder(
            Plot p, double xlo, double xhi, double ylo, double yhi, int dim, double tol, boolean[] edges) {
        java.util.Arrays.fill(edges, false);
        boolean result = false;
        double[][] phys = makeGrid(p, graphGrid(dim, false, xlo, xhi, ylo, yhi), null, false);
        double[] px = phys[0];
        double[] py = phys[1];
        int ncell = dim - 1;
        int totcells = ncell * ncell;
        double dx = (xhi - xlo) / ncell;
        double dy = (yhi - ylo) / ncell;
        boolean recurse = dx > tol || dy > tol;
        boolean[] bndry = new boolean[recurse ? totcells : 0];
        boolean[] drawn = new boolean[recurse ? totcells : 0];
        double cylo = ylo;
        double cyhi = ylo + dy;
        int lastcell = ncell - 1;
        int icell = 0;
        for (int irow = 0; irow < ncell; irow++) {
            // The grid point at the bottom left of the row's first cell, and the one above it.
            int row = irow * dim;
            boolean bad1 = px[row] == BAD || py[row] == BAD;
            boolean bad2 = px[row + dim] == BAD || py[row + dim] == BAD;
            for (int icol = 0; icol < ncell; icol++) {
                int k3 = row + icol + 1;
                int k4 = row + dim + icol + 1;
                boolean bad3 = px[k3] == BAD || py[k3] == BAD;
                boolean bad4 = px[k4] == BAD || py[k4] == BAD;
                if (bad1 || bad2 || bad3 || bad4) {
                    result = true;
                }
                if (bad2 != bad1 || bad3 != bad1 || bad4 != bad1) {
                    if (recurse) {
                        bndry[icell] = true;
                    } else {
                        double cxlo = xlo + icol * dx;
                        double cxhi = cxlo + dx;
                        float xc = (float) (0.5 * (cxlo + cxhi));
                        float yc = (float) (0.5 * (cylo + cyhi));
                        if (bad1 == bad4 && bad2 == bad3) {
                            PlotCurves.bpoly(p, (float) cxlo, yc);
                            PlotCurves.apoly(p, (float) cxhi, yc);
                            PlotCurves.bpoly(p, xc, (float) cylo);
                            PlotCurves.apoly(p, xc, (float) cyhi);
                        } else if (bad1 != bad2) {
                            if (icol == 0) {
                                PlotCurves.bpoly(p, (float) cxlo, yc);
                            }
                            if (bad2 != bad4) {
                                PlotCurves.apoly(p, xc, (float) cyhi);
                            } else if (bad3 != bad4) {
                                PlotCurves.apoly(p, (float) cxhi, yc);
                            } else {
                                PlotCurves.apoly(p, xc, (float) cylo);
                            }
                        } else if (bad4 != bad2) {
                            if (bad3 != bad4) {
                                PlotCurves.bpoly(p, xc, (float) cyhi);
                                PlotCurves.apoly(p, (float) cxhi, yc);
                            } else {
                                PlotCurves.bpoly(p, xc, (float) cyhi);
                                PlotCurves.apoly(p, xc, (float) cylo);
                            }
                        } else {
                            PlotCurves.bpoly(p, xc, (float) cylo);
                            PlotCurves.apoly(p, (float) cxhi, yc);
                        }
                        if (icol == 0) {
                            if (bad1 != bad2) {
                                edges[0] = true;
                            }
                        } else if (icol == lastcell && bad3 != bad4) {
                            edges[2] = true;
                        }
                        if (irow == 0) {
                            if (bad1 != bad3) {
                                edges[3] = true;
                            }
                        } else if (irow == lastcell && bad2 != bad4) {
                            edges[1] = true;
                        }
                    }
                }
                bad1 = bad3;
                bad2 = bad4;
                icell++;
            }
            cylo = cyhi;
            cyhi = cylo + dy;
        }
        boolean[] sedges = new boolean[4];
        while (recurse) {
            recurse = false;
            cylo = ylo;
            cyhi = ylo + dy;
            icell = 0;
            for (int irow = 0; irow < ncell; irow++) {
                for (int icol = 0; icol < ncell; icol++) {
                    if (bndry[icell] && !drawn[icell]) {
                        double cxlo = xlo + icol * dx;
                        double cxhi = cxlo + dx;
                        if (traceBorder(p, cxlo, cxhi, cylo, cyhi, 3, tol, sedges)) {
                            result = true;
                        }
                        if (sedges[0]) {
                            if (icol == 0) {
                                edges[0] = true;
                            } else if (!bndry[icell - 1]) {
                                bndry[icell - 1] = true;
                                recurse = true;
                            }
                        }
                        if (sedges[1]) {
                            if (irow == lastcell) {
                                edges[1] = true;
                            } else {
                                bndry[icell + ncell] = true;
                            }
                        }
                        if (sedges[2]) {
                            if (icol == lastcell) {
                                edges[2] = true;
                            } else {
                                bndry[icell + 1] = true;
                            }
                        }
                        if (sedges[3]) {
                            if (irow == 0) {
                                edges[3] = true;
                            } else if (!bndry[icell - ncell]) {
                                bndry[icell - ncell] = true;
                                recurse = true;
                            }
                        }
                        drawn[icell] = true;
                    }
                    icell++;
                }
                cylo += dy;
                cyhi = cylo + dy;
            }
        }
        return result;
    }
}
