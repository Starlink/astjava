package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Describing WCS axes with the {@code -TAB} algorithm of FITS-WCS paper III: whether the pixel to
 * WCS Mapping of an axis can be expressed as a look-up table, and the FitsTable columns that hold
 * it. C's {@code IsMapTab1D}, {@code IsMapTab2D}, {@code AdaptLut} and {@code ChangePermSplit}
 * (fitschan.c), with the storing of a {@code -TAB} axis that C's {@code OtherAxes} and {@code
 * SpectralAxes} share.
 *
 * <p>Ported from Rust {@code fitschan/fset_to_store/map_tab.rs}, following fitschan.c.
 */
final class FitsMapTab {

    private static final double AST__BAD = AstObject.AST__BAD;

    /**
     * The name of the FITS binary table extension a write puts its look-up tables in.
     */
    // C: fitschan.c AST_TABEXTNAME.
    static final String TABEXTNAME = "WCS-TAB";

    private FitsMapTab() {}

    /**
     * The look-up table of a write, C's {@code store->tables}, which a write fills under the one
     * name {@link #TABEXTNAME}: every {@code -TAB} axis of the descriptions made from one
     * FrameSet adds its columns to the one FitsTable.
     */
    static final class TableStore {
        /** The table, or null until an axis is described with {@code -TAB}. */
        FitsTable table;
    }

    /**
     * C's {@code IsMapTab1D}: whether output {@code iax} of the pixel to WCS Mapping {@code map}
     * can be described by a look-up table for FITS-WCS axis {@code iwcs}, and if so the Mapping
     * from that WCS axis to the one grid axis that feeds it, the table's columns being added to
     * {@code table[0]}, a FitsTable made if it is null.
     *
     * <p>The grid axis is found by splitting off the output from the inverse of {@code map};
     * failing that, by splitting off each input of {@code map} in turn until one feeds the output;
     * and failing that, by splitting the inverse again with every PermMap using its alternative
     * split. The output can be tabulated if exactly one grid axis feeds it and either the Mapping
     * from the grid axis holds a LutMap applied forward in series, whose table is used, transformed
     * by the Mappings after it and indexed by the inverse of those before it, or the number of
     * pixels on the grid axis is known, when the Mapping is sampled across them adaptively ({@link
     * #adaptLut}) to within a quarter of a pixel. The coordinates, multiplied by {@code scale}, go
     * in a column {@code COORDS<iwcs+1>} of shape (1, n); the grid positions of the entries go in a
     * column {@code INDEX<iwcs+1>} unless they are 1, 2, 3, ... to within 1.0E-6.
     *
     * @param map the pixel to WCS Mapping; its Invert attribute is changed while it is split, and
     *     restored
     * @param scale the factor from AST units to FITS units of the tabulated values
     * @param unit the unit of the coordinate column, or null for the Unit of axis {@code iax} of
     *     {@code wcsfrm}
     * @param wcsfrm the WCS Frame
     * @param dim the number of pixels along each grid axis, {@code AST__BAD} where unknown
     * @param iax the zero-based output of {@code map}
     * @param iwcs the zero-based FITS-WCS axis, which names the table columns
     * @param table holds in its first element the FitsTable the columns are added to, or null for a
     *     new one, which it then receives when columns are added
     * @param icolmain receives in its first element the one-based index of the coordinate column,
     *     or -1
     * @param icolindex receives in its first element the one-based index of the index column, or
     *     -1 when there is none
     * @param interp receives in its first element the interpolation method of the table (0 linear,
     *     1 nearest neighbour)
     * @return the Mapping from the WCS axis to the grid axis, or null where the output cannot be
     *     tabulated, when no columns are added
     */
    static Mapping isMapTab1D(
            Mapping map,
            double scale,
            String unit,
            Frame wcsfrm,
            double[] dim,
            int iax,
            int iwcs,
            FitsTable[] table,
            int[] icolmain,
            int[] icolindex,
            int[] interp) {
        icolmain[0] = -1;
        icolindex[0] = -1;
        interp[0] = 0;
        String colunit = unit != null ? unit : wcsfrm.rawUnit(iax + 1);

        // The grid inputs feeding the output and the Mapping from the output to them: split off
        // the output from the inverse Mapping, since astMapSplit splits off inputs.
        MapSplit split = splitInverse(map, iax);
        int[] ins = split != null ? split.outputs : null;
        Mapping ret = split != null ? split.map : null;

        // Failing that, each input in turn, to see if it alone feeds the output.
        if (ins == null) {
            int nin = map.getNin();
            for (int iin = 0; iin < nin && ins == null; iin++) {
                MapSplit s = map.mapSplit(new int[] {iin});
                if (s != null) {
                    int[] outs = s.outputs;
                    int nout = s.map.getNout();
                    int iout = 0;
                    while (iout < nout && outs[iout] != iax) {
                        iout++;
                    }
                    if (iout < nout) {
                        // The 1-input split followed by a PermMap selecting the output, inverted
                        // to map the WCS axis to the grid axis.
                        int[] inperm = new int[nout];
                        Arrays.fill(inperm, -1);
                        inperm[iout] = 0;
                        PermMap pm = PermMap.fromInternal(nout, inperm, 1, new int[] {iout}, null);
                        ret = new CmpMap(s.map, pm, true);
                        ret.invert();
                        ins = new int[] {iin};
                    }
                }
            }
        }

        // Failing that, the inverse again, with every PermMap using its alternative split.
        if (ins == null) {
            map.invert();
            MapSplit s;
            try {
                Mapping tmap = (Mapping) map.copy();
                changePermSplit(tmap);
                s = tmap.mapSplit(new int[] {iax});
            } finally {
                map.invert();
            }
            ins = s != null ? s.outputs : null;
            ret = s != null ? s.map : null;
        }

        if (ins == null || ret == null || ret.getNout() != 1) {
            // A Mapping is returned only together with its table columns, so an output fed by more
            // than one grid axis, for which none are added, gives none.
            return null;
        }

        // From the grid axis to the WCS axis.
        ret.invert();
        String colname = "COORDS" + (iwcs + 1);
        String indexname = "INDEX" + (iwcs + 1);

        // The Mappings in series, searched for a LutMap applied forward.
        List<Mapping> maps = new ArrayList<>();
        List<Boolean> inverts = new ArrayList<>();
        ret.mapList(true, ret.getInvert(), maps, inverts);
        int ilut = -1;
        for (int imap = 0; imap < maps.size(); imap++) {
            if (maps.get(imap) instanceof LutMap && !inverts.get(imap)) {
                ilut = imap;
                break;
            }
        }

        if (ilut >= 0) {
            // The Mappings before and after the LutMap, each combined behind a UnitMap with the
            // Invert values the list gives them.
            Mapping premap = combine(maps, inverts, 0, ilut);
            Mapping postmap = combine(maps, inverts, ilut + 1, maps.size());

            LutMap lutmap = (LutMap) maps.get(ilut);
            double[] lut = lutmap.lutTable();
            double start = lutmap.lutStart();
            double inc = lutmap.lutInc();
            int nlut = lut.length;
            interp[0] = lutmap.getLutInterp();

            if (table[0] == null) {
                table[0] = new FitsTable();
            }

            // The coordinate array is 2-dimensional, with an initial degenerate axis, as FITS-WCS
            // paper III requires.
            table[0].addColumn(colname, KeyMap.AST__DOUBLETYPE, new int[] {1, nlut}, colunit);
            icolmain[0] = table[0].getNcolumn();

            // The WCS values of the table entries, in FITS units.
            double[] work1 = postmap.tran1(nlut, lut, true);
            for (int i = 0; i < nlut; i++) {
                work1[i] *= scale;
            }
            table[0].mapPut1D(colname + "(1)", work1, null);

            // The grid coordinates of the centres of the table entries.
            double[] centres = new double[nlut];
            for (int i = 0; i < nlut; i++) {
                centres[i] = start + i * inc;
            }
            icolindex[0] = addIndex(table[0], indexname, premap.tran1(nlut, centres, false));
        } else if (dim[ins[0]] != AST__BAD) {
            // Without a LutMap, the Mapping is sampled at grid positions, the number of pixels
            // along the grid axis being known.
            double[] x = {1.0, dim[ins[0]]};
            double[] v = ret.tran1(2, x, true);
            double[][] work = {{x[0]}, {v[0]}};
            int[] nsamp = {1};
            adaptLut(ret, 3, 0.25, x[0], x[1], v[0], v[1], work, nsamp);
            int nlut = nsamp[0];

            if (table[0] == null) {
                table[0] = new FitsTable();
            }
            table[0].addColumn(colname, KeyMap.AST__DOUBLETYPE, new int[] {1, nlut}, colunit);
            icolmain[0] = table[0].getNcolumn();

            double[] coords = Arrays.copyOf(work[1], nlut);
            for (int i = 0; i < nlut; i++) {
                coords[i] *= scale;
            }
            table[0].mapPut1D(colname + "(1)", coords, null);
            icolindex[0] = addIndex(table[0], indexname, Arrays.copyOf(work[0], nlut));
        } else {
            return null;
        }

        // From the WCS axis to the grid axis.
        ret.invert();
        return ret;
    }

    /**
     * The Mappings {@code from} (inclusive) to {@code to} (exclusive) of a list in series, each with
     * the Invert value the list gives it, combined in series behind a UnitMap, as C combines them
     * with each Invert attribute set for the duration.
     */
    private static Mapping combine(List<Mapping> maps, List<Boolean> inverts, int from, int to) {
        Mapping combined = new UnitMap(1);
        for (int imap = from; imap < to; imap++) {
            Mapping m = maps.get(imap);
            int saved = m.swapInvert(inverts.get(imap));
            try {
                combined = new CmpMap(combined, m, true);
            } finally {
                m.restoreInvert(saved);
            }
        }
        return combined;
    }

    /**
     * Adds to {@code table} the column {@code name} holding the index vector {@code grid}, the grid
     * coordinates of the table entries, unless they form the unit index (entry i is i + 1, to within
     * 1.0E-6), returning the one-based index of the column, or -1 when none is added.
     */
    private static int addIndex(FitsTable table, String name, double[] grid) {
        int n = grid.length;
        int i = 0;
        while (i < n && Math.abs(grid[i] - i - 1.0) <= 1.0E-6) {
            i++;
        }
        if (i == n) {
            return -1;
        }
        table.addColumn(name, KeyMap.AST__DOUBLETYPE, new int[] {n}, " ");
        int icol = table.getNcolumn();
        table.mapPut1D(name + "(1)", grid, null);
        return icol;
    }

    /** The split of output {@code iax} from the inverse of {@code map}, which is left as it was. */
    private static MapSplit splitInverse(Mapping map, int iax) {
        map.invert();
        try {
            return map.mapSplit(new int[] {iax});
        } finally {
            map.invert();
        }
    }

    /**
     * C's {@code IsMapTab2D}: whether outputs {@code iax1} and {@code iax2} of {@code map} can be
     * described by look-up tables, for FITS-WCS axes {@code iwcs1} and {@code iwcs2}. Each must be
     * separable ({@link #isMapTab1D}), its columns being added to {@code table[0]}; the Mapping
     * from the two WCS axes to their grid axes is then split from the inverse of {@code map} where
     * it can be (a PermMap duplicating the grid axis when both are fed by one) and otherwise the
     * two 1-D Mappings in parallel. When only one is separable, its columns are removed from the
     * table again. Non-separable outputs are not tabulated (C has no 2-D table yet).
     *
     * @param max1 receives 1 in its first element when both outputs are separable: each axis is
     *     the first of its coordinate array
     * @param max2 as {@code max1}, for the second output
     * @return the Mapping from the two WCS axes to the grid axes, or null where they cannot be
     *     tabulated
     */
    static Mapping isMapTab2D(
            Mapping map,
            double scale,
            String unit,
            Frame wcsfrm,
            double[] dim,
            int iax1,
            int iax2,
            int iwcs1,
            int iwcs2,
            FitsTable[] table,
            int[] icolmain1,
            int[] icolmain2,
            int[] icolindex1,
            int[] icolindex2,
            int[] max1,
            int[] max2,
            int[] interp1,
            int[] interp2) {
        Mapping ret = null;
        Mapping ret1 = isMapTab1D(map, scale, unit, wcsfrm, dim, iax1, iwcs1, table, icolmain1, icolindex1, interp1);
        Mapping ret2 = isMapTab1D(map, scale, unit, wcsfrm, dim, iax2, iwcs2, table, icolmain2, icolindex2, interp2);

        if (ret1 != null && ret2 != null) {
            max1[0] = 1;
            max2[0] = 1;

            // The Mapping from the two WCS axes to their grid axes, split from the inverse.
            map.invert();
            MapSplit split;
            try {
                split = map.mapSplit(new int[] {iax1, iax2});
            } finally {
                map.invert();
            }
            if (split != null) {
                ret = split.map;
                if (ret.getNout() > 2) {
                    ret = null;
                } else if (ret.getNout() == 1) {
                    // Both WCS axes fed by one grid axis: a PermMap duplicates it.
                    PermMap pm = PermMap.fromInternal(1, new int[] {0}, 2, new int[] {0, 0}, null);
                    ret = new CmpMap(ret, pm, true);
                }
            }
            // Otherwise the two 1-D Mappings in parallel; they may not be independent, which is why
            // the split is tried first.
            if (ret == null) {
                ret = new CmpMap(ret1, ret2, false);
            }
        } else if (ret1 != null) {
            removeColumns(table[0], icolmain1[0], icolindex1[0]);
        } else if (ret2 != null) {
            removeColumns(table[0], icolmain2[0], icolindex2[0]);
        }
        return ret;
    }

    /** Removes the index column {@code icolindex}, if not -1, then the coordinate column {@code icolmain}. */
    private static void removeColumns(FitsTable table, int icolmain, int icolindex) {
        if (icolindex >= 0) {
            table.removeColumn(table.columnName(icolindex));
        }
        table.removeColumn(table.columnName(icolmain));
    }

    /**
     * Stores the {@code -TAB} description of world axis {@code iax}, FITS axis {@code fitsI}, as
     * C's {@code OtherAxes} and {@code SpectralAxes} do: the extension name (PS<i>_0), the table
     * version {@code extver} (PV<i>_1, and {@code EXTVER} in the table's header), the coordinate
     * column (PS<i>_1), any index column (PS<i>_2) and the interpolation method (PV<i>_4). Returns
     * the Mapping from world to intermediate world coordinates, which for {@code -TAB} are the
     * grid coordinates of the look-up: a PermMap into FITS axis order, then {@code tmap0} for the
     * axis beside UnitMaps for the other {@code nwcs - 1} axes.
     */
    static Mapping storeTabAxis(
            FitsStore store,
            FitsTable table,
            int extver,
            Mapping tmap0,
            int icolmain,
            int icolindex,
            int interp,
            int iax,
            int fitsI,
            int nwcs,
            int[] wperm) {
        store.ps[fitsI][0] = TABEXTNAME;
        store.setPv(fitsI, 1, (double) extver);
        setExtver(table, extver);
        store.ps[fitsI][1] = table.columnName(icolmain);
        if (icolindex >= 0) {
            store.ps[fitsI][2] = table.columnName(icolindex);
        }
        store.setPv(fitsI, 4, (double) interp);

        Mapping tmap1 = FitsOtherAxes.addUnitMaps(tmap0, iax, nwcs);
        return new CmpMap(fitsOrderPerm(wperm), tmap1, true);
    }

    /**
     * The PermMap from world axis order to the FITS axis order {@code wperm}. When two world axes
     * depend on one pixel axis, {@code wperm} can name an axis past the last: the PermMap takes such
     * an index as giving a bad value, as C's does, and an output no axis feeds gives a bad value
     * too, where C stores past the end of its array and leaves that output uninitialised.
     */
    static PermMap fitsOrderPerm(int[] wperm) {
        int n = wperm.length;
        int[] inperm = Arrays.copyOf(wperm, n);
        int[] outperm = new int[n];
        Arrays.fill(outperm, n);
        for (int i = 0; i < n; i++) {
            if (wperm[i] < n) {
                outperm[wperm[i]] = i;
            }
        }
        return PermMap.fromInternal(n, inperm, n, outperm, null);
    }

    /**
     * Stores the table version {@code extver} as {@code EXTVER} in the header of {@code table}.
     * C flags every card made during a write as new, in whichever FitsChan it is made, so the card
     * carries those flags, which the write never clears from the table's header.
     */
    static void setExtver(FitsTable table, int extver) {
        FitsCardList cards = table.ownHeader().cards();
        cards.beginMarkingNew();
        try {
            table.ownHeader().setFitsI("EXTVER", extver, "Table version number", false);
        } finally {
            cards.endMarkingNew();
        }
    }

    /**
     * C's {@code AdaptLut}: appends to the samples {@code work[0]} (grid positions) and {@code
     * work[1]} (values), of which {@code nsamp[0]} are used, samples of the 1-D Mapping {@code map}
     * over the interval from {@code x0} (value {@code v0}) to {@code x1} (value {@code v1}),
     * excluding {@code x0}: {@code npos} evenly spaced interior samples and {@code x1}, each
     * sub-interval being sampled again in the same way wherever a sample departs from the straight
     * line between the ends by more than {@code eps} in input (or is bad).
     */
    static void adaptLut(
            Mapping map,
            int npos,
            double eps,
            double x0,
            double x1,
            double v0,
            double v1,
            double[][] work,
            int[] nsamp) {
        double dx = (x1 - x0) / (npos + 1);
        double xx0 = x0 + dx;
        double[] xx = new double[npos];
        for (int ipos = 0; ipos < npos; ipos++) {
            xx[ipos] = xx0 + ipos * dx;
        }
        double[] vv = map.tran1(npos, xx, true);

        boolean subdivide = false;
        if (v0 == v1) {
            for (int ipos = 0; ipos < npos; ipos++) {
                if (vv[ipos] != v0) {
                    subdivide = true;
                    break;
                }
            }
        } else {
            double rg = (x1 - x0) / (v1 - v0);
            for (int ipos = 0; ipos < npos; ipos++) {
                if (vv[ipos] == AST__BAD || Math.abs(rg * (vv[ipos] - v0) - (xx[ipos] - x0)) > eps) {
                    subdivide = true;
                    break;
                }
            }
        }

        if (subdivide) {
            for (int ipos = 0; ipos < npos; ipos++) {
                adaptLut(map, npos, eps, x0, xx[ipos], v0, vv[ipos], work, nsamp);
                x0 = xx[ipos];
                v0 = vv[ipos];
            }
            adaptLut(map, npos, eps, x0, x1, v0, v1, work, nsamp);
        } else {
            int isamp = nsamp[0];
            nsamp[0] += npos + 1;
            if (work[0].length < nsamp[0]) {
                work[0] = Arrays.copyOf(work[0], Math.max(nsamp[0], 2 * work[0].length));
                work[1] = Arrays.copyOf(work[1], work[0].length);
            }
            for (int ipos = 0; ipos < npos; ipos++, isamp++) {
                work[0][isamp] = xx[ipos];
                work[1][isamp] = vv[ipos];
            }
            work[0][isamp] = x1;
            work[1][isamp] = v1;
        }
    }

    /**
     * C's {@code ChangePermSplit}: sets PermSplit on every PermMap in {@code map}, looking inside
     * the Mappings C's {@code astDecompose} gives two components for.
     */
    static void changePermSplit(Mapping map) {
        if (map instanceof PermMap) {
            ((PermMap) map).setPermSplit(true);
        } else {
            Mapping[] parts = map.decomposeInto(new boolean[3]);
            if (parts.length == 2) {
                changePermSplit(parts[0]);
                changePermSplit(parts[1]);
            }
        }
    }
}
