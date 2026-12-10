package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Reading axes described by the {@code -TAB} algorithm of FITS-WCS paper III, whose world
 * coordinates are looked up in a FITS binary table held by the FitsChan as a {@link FitsTable}.
 *
 * <p>C's table source function is passed the FitsChan, and stores the table it reads with {@code
 * astPutTable}. Here a {@link TableSource} returns the table, which the FitsChan stores (a copy, as
 * {@code astPutTable} stores) under the extension name asked for, as a source that follows C's
 * documentation does.
 *
 * <p>Ported from Rust {@code fitschan/wcs_tab.rs}, C's {@code TabMapping}, {@code MakeColumnMap}
 * and {@code GetNamedTable} in {@code fitschan.c}.
 */
final class FitsWcsTab {

    /** The method C names in the errors of a read. */
    private static final String METHOD = "astRead";

    /** The size of C's {@code name} buffer in {@code TabMapping}, which holds the new CTYPE value. */
    private static final int NAME_SIZE = 21;

    private FitsWcsTab() {}

    /** The result of {@link #tabMapping}. */
    static final class TabLookup {
        /**
         * The Mapping from the axes the CRVAL values describe (C's psi) to the world axes, with one
         * input and output per FITS-WCS axis. {@link FitsWcsCelestial} replaces it when the
         * celestial axes both use {@code -TAB}.
         */
        Mapping map;

        /** Whether each FITS-WCS axis is a {@code -TAB} axis (C's {@code tabaxis}). */
        final boolean[] axes;

        TabLookup(Mapping map, boolean[] axes) {
            this.map = map;
            this.axes = axes;
        }
    }

    /**
     * C's {@code GetNamedTable} (fitschan.c:14340), with errors reported: asks any table source for
     * the table, storing what it returns under {@code extname}, then returns the table stored under
     * {@code extname}.
     *
     * @throws AstException with status {@code AST__NOTAB} if no table is stored under that name, or
     *     whatever the table source throws
     */
    private static FitsTable namedTable(FitsChan fc, String extname, int extver, int extlevel) {
        TableSource source = fc.registeredTableSource();
        if (source != null) {
            FitsTable table = source.readTable(extname, extver, extlevel);
            if (table != null) {
                fc.putTable(table, extname);
            }
        }
        KeyMap tables = fc.tableStore();
        if (tables != null && tables.mapType(extname) == KeyMap.AST__OBJECTTYPE) {
            AstObject obj = tables.mapGet0A(extname);
            if (obj instanceof FitsTable) {
                return (FitsTable) obj;
            }
        }
        throw Ast.err(
                AstException.AST__NOTAB,
                METHOD + "(" + fc.astClass() + "): Failed to read FITS binary table from extension '" + extname
                        + "' (extver=" + extver + ", extlevel=" + extlevel + ").");
    }

    /** Whether {@code ctype} names the {@code -TAB} algorithm, as C tests it. */
    private static boolean isTab(String ctype) {
        return ctype != null && ctype.length() > 4 && ctype.startsWith("-TAB", 4);
    }

    /** Parameter {@code m} of {@code values}, or null if there is none. */
    private static Double pv(Double[] values, int m) {
        return m < values.length ? values[m] : null;
    }

    /**
     * The required string parameter {@code m} of axis {@code iaxis} (C's {@code GetItemC} with a
     * keyword name for the error).
     *
     * @throws AstException with status {@code AST__NOFTS} if it is not given
     */
    private static String requiredPs(FitsChan fc, FitsStore store, int iaxis, int m, char s) {
        String value = store.ps[iaxis][m];
        if (value == null) {
            throw Ast.err(
                    AstException.AST__NOFTS,
                    METHOD + "(" + fc.astClass() + "): No value can be found for PS" + (iaxis + 1) + "_" + m + s + ".");
        }
        return value;
    }

    /** An {@code AST__BADTAB} error of the read. */
    private static AstException badtab(FitsChan fc, String text) {
        return Ast.err(AstException.AST__BADTAB, METHOD + "(" + fc.astClass() + "): " + text);
    }

    /**
     * C's {@code TabMapping} (fitschan.c:34726): the Mapping that performs the look-ups of every
     * {@code -TAB} axis of axis description {@code s}, or null when the TabOK attribute of {@code fc}
     * is not positive or no axis uses {@code -TAB}.
     *
     * <p>For each {@code -TAB} axis the table is the one in the extension PS{@code i}_0 names
     * (version PV{@code i}_1 and level PV{@code i}_2, default 1), its coordinate array the column
     * PS{@code i}_1 names, any index vector of the dimension of the coordinate array the axis maps
     * onto (PV{@code i}_3, default 1) the column PS{@code i}_2 names, and PV{@code i}_4 (translated
     * from QV{@code i}_4) chooses nearest neighbour interpolation when not zero. Axes sharing a
     * coordinate array are handled together.
     *
     * <p>Each {@code -TAB} axis has the {@code -TAB} removed from its CTYPE in {@code store}, so that
     * the rest of the read treats it as linear. The tables used are removed from the FitsChan once
     * the Mapping is made; an error leaves them.
     *
     * @throws AstException with status {@code AST__NOFTS} for a missing PS{@code i}_0 or PS{@code
     *     i}_1, {@code AST__NOTAB} for a table that cannot be found, {@code AST__BADTAB} for a
     *     table that cannot be used, or {@code AST__INTER} for a coordinate array of more than one
     *     dimension, which C does not read
     */
    static TabLookup tabMapping(FitsChan fc, FitsStore store, char s) {
        if (fc.getTabOK() <= 0) {
            return null;
        }
        // store.naxis is C's wcsaxes here: WCSAXES, or the number of pixel axes without it.
        int wcsaxes = store.naxis;
        List<String> usedTables = new ArrayList<>();
        boolean[] tabaxis = new boolean[wcsaxes];

        // The FITS-WCS axis of each input of tmap0, and its inverse.
        int[] permout = new int[wcsaxes];
        int[] permin = new int[wcsaxes];
        for (int i = 0; i < wcsaxes; i++) {
            permout[i] = -1;
            permin[i] = -1;
        }
        int nperm = 0;
        Mapping tmap0 = null;
        boolean found = false;

        for (int iaxis = 0; iaxis < wcsaxes; iaxis++) {
            // An axis that shares a coordinate array with an earlier one has been handled with it.
            if (permin[iaxis] != -1) {
                continue;
            }
            String ctype = store.ctype[iaxis];
            Mapping tmap2;
            if (isTab(ctype)) {
                found = true;
                String extname = requiredPs(fc, store, iaxis, 0, s);
                Double dval = pv(store.pv[iaxis], 1);
                int extver = dval != null ? (int) (double) dval : 1;
                dval = pv(store.pv[iaxis], 2);
                int extlevel = dval != null ? (int) (double) dval : 1;
                FitsTable table = namedTable(fc, extname, extver, extlevel);
                if (!usedTables.contains(extname)) {
                    usedTables.add(extname);
                }

                String coordscol = requiredPs(fc, store, iaxis, 1, s);
                if (!table.hasColumn(coordscol)) {
                    throw badtab(
                            fc,
                            "Unable to find the coordinate array for FITS-WCS axis " + (iaxis + 1) + " (type " + ctype
                                    + "): column '" + coordscol + "' cannot be found in table '" + extname + "'.");
                }
                int mdim = table.getColumnNdim(coordscol);
                if (mdim == 1) {
                    throw badtab(
                            fc,
                            "Unable to use the coordinate array for FITS-WCS axis " + (iaxis + 1) + " (type " + ctype
                                    + "): column '" + coordscol + "' in table '" + extname
                                    + "' has one axis but at least two are required.");
                }

                // The FITS-WCS axis of each dimension of the coordinate array after the first,
                // which enumerates the coordinates.
                int[] marray = new int[Math.max(mdim, 0)];
                for (int maxis = 0; maxis < marray.length; maxis++) {
                    marray[maxis] = -1;
                }
                for (int maxis = 1; maxis < mdim; maxis++) {
                    for (int iiaxis = 0; iiaxis < wcsaxes; iiaxis++) {
                        if (!extname.equals(store.ps[iiaxis][0]) || !coordscol.equals(store.ps[iiaxis][1])) {
                            continue;
                        }
                        Double v = pv(store.pv[iiaxis], 3);
                        double ival = v != null ? CMath.roundHalfAway(v) : 1;
                        if (ival != maxis) {
                            continue;
                        }
                        if (marray[maxis] == -1) {
                            marray[maxis] = iiaxis;
                        } else {
                            throw badtab(
                                    fc,
                                    "Unable to use the coordinate array for FITS-WCS axis " + (iaxis + 1) + " (type "
                                            + ctype + "): more than one intermediate WCS axis is mapped onto "
                                            + " dimension " + maxis + " of the coordinate array in column '"
                                            + coordscol + "' of table '" + extname + "'.");
                        }
                    }
                }
                for (int maxis = 1; maxis < mdim; maxis++) {
                    if (marray[maxis] == -1) {
                        throw badtab(
                                fc,
                                "Unable to use the coordinate array for FITS-WCS axis " + (iaxis + 1) + " (type "
                                        + ctype + "): no intermediate WCS axis is mapped onto  dimension " + maxis
                                        + " of the coordinate array in column  '" + coordscol + "' of table '"
                                        + extname + "'.");
                    }
                }

                // The index vector of each dimension, as an inverted LutMap, or a UnitMap for a
                // dimension that has none.
                Mapping indexmap = null;
                boolean unit = true;
                for (int maxis = 1; maxis < mdim; maxis++) {
                    String indexcol = store.ps[marray[maxis]][2];
                    Mapping tmap1;
                    if (indexcol != null) {
                        tmap1 = makeColumnMap(fc, table, indexcol, true, 0);
                        tmap1.invert();
                        unit = false;
                    } else {
                        tmap1 = new UnitMap(1);
                    }
                    indexmap = indexmap == null ? tmap1 : new CmpMap(indexmap, tmap1, false);
                }

                // An extension to the published algorithm: PVi_4 (translated from QVi_4) is zero
                // for linear and otherwise nearest neighbour interpolation.
                Double v = pv(store.pv[iaxis], 4);
                int interp = v != null ? (int) CMath.roundHalfAway(v) : 0;
                Mapping tmap1 = makeColumnMap(fc, table, coordscol, false, interp);
                tmap2 = !unit && indexmap != null ? new CmpMap(indexmap, tmap1, true) : tmap1;

                for (int maxis = 1; maxis < mdim; maxis++) {
                    permout[nperm] = marray[maxis];
                    permin[marray[maxis]] = nperm++;
                }

                // The axis is linear from now on: what remains maps pixel coordinates to the psi
                // values the look-up starts from. C builds the new value in a 21-character buffer
                // (strncpy of 4 characters, then snprintf of the rest), keeping at most 20.
                String name = ctype.substring(0, 4) + (ctype.length() > 8 ? ctype.substring(8) : "");
                if (name.length() > NAME_SIZE - 1) {
                    name = name.substring(0, NAME_SIZE - 1);
                }
                store.ctype[iaxis] = name;
                tabaxis[iaxis] = true;
            } else {
                permout[nperm] = iaxis;
                permin[iaxis] = nperm++;
                tmap2 = new UnitMap(1);
            }
            tmap0 = tmap0 == null ? tmap2 : new CmpMap(tmap0, tmap2, false);
        }

        TabLookup result = null;
        if (found && tmap0 != null) {
            for (int iaxis = 0; iaxis < wcsaxes; iaxis++) {
                int pin = permin[iaxis];
                if (pin < 0 || pin >= wcsaxes || permout[pin] != iaxis) {
                    throw Ast.err(
                            AstException.AST__INTER,
                            METHOD + "(" + fc.astClass() + "): Invalid permutation arrays in function TabMapping"
                                    + " (internal AST progranmming error).");
                }
            }

            // Sandwich the look-ups between PermMaps so that the inputs and outputs are in
            // FITS-WCS axis order.
            int[] inperm = new int[wcsaxes];
            int[] outperm = new int[wcsaxes];
            for (int i = 0; i < wcsaxes; i++) {
                inperm[i] = permin[i] + 1;
                outperm[i] = permout[i] + 1;
            }
            PermMap pm = new PermMap(wcsaxes, inperm, wcsaxes, outperm, null);
            Mapping tmap1 = new CmpMap(pm, tmap0, true);
            PermMap pmInv = (PermMap) pm.copy();
            pmInv.invert();
            Mapping tmap2 = new CmpMap(tmap1, pmInv, true);
            result = new TabLookup(tmap2.simplify(), tabaxis);
        }

        // The tables have been used, so are removed from the FitsChan, each with C's
        // astRemoveTables, which splits a name at commas.
        for (String name : usedTables) {
            fc.removeTables(name);
        }
        return result;
    }

    /**
     * C's {@code MakeColumnMap} (fitschan.c): a LutMap from the array in row 1 of column {@code col}
     * of {@code table}, either an index vector ({@code isindex}) or a coordinate array, using
     * interpolation {@code interp} (zero for linear). An unusable column is an error, with C's
     * context message added.
     */
    private static Mapping makeColumnMap(FitsChan fc, FitsTable table, String col, boolean isindex, int interp) {
        try {
            return makeColumnMapInner(fc, table, col, isindex, interp);
        } catch (AstException e) {
            throw Ast.withContext(
                    e,
                    METHOD + "(" + fc.astClass() + "): Cannot read a look-up table for a tabular WCS axis from column '"
                            + col + "' of a FITS binary table.");
        }
    }

    private static Mapping makeColumnMapInner(FitsChan fc, FitsTable table, String col, boolean isindex, int interp) {
        int ndim = table.getColumnNdim(col);
        // FITS-WCS paper III puts the table in row 1, the only row.
        String key = col.substring(0, FitsCard.chrLen(col)) + "(1)";
        double[] lut;
        if (isindex) {
            // FITS-WCS paper II requires an index vector to be one-dimensional.
            if (ndim != 1) {
                throw badtab(
                        fc,
                        "Column '" + col + "' has " + ndim + " dimensions but it holds an index vector and should"
                                + " therefore be 1-dimensional.");
            }
            int nel = table.getColumnLength(col);
            lut = cell(fc, table, key, col, nel);
        } else {
            // The first dimension of a coordinate array enumerates the coordinates, so has length
            // ndim - 1. C reads it from an array of ndim elements, which astColumnShape pads with
            // ones.
            int[] dims = table.columnShape(col);
            int first = dims.length > 0 ? dims[0] : 1;
            if (first != ndim - 1) {
                throw badtab(
                        fc,
                        "The first dimension of the coordinate array has length " + first + " (should be " + (ndim - 1)
                                + " since the array has " + ndim + " dimensions).");
            }
            // Only a one-dimensional look-up, held in an array whose first dimension spans a
            // single element, is supported.
            if (ndim > 2) {
                throw Ast.err(
                        AstException.AST__INTER,
                        METHOD + "(" + fc.astClass() + "): AST can currently only handle 1-dimensional coordinate"
                                + " look-up tables (the supplied table has " + (ndim - 1) + " dimensions).");
            }
            lut = cell(fc, table, key, col, dims.length > 1 ? dims[1] : 1);
        }

        // FITS-WCS paper III (sec 6.1.2) puts the first entry at grid coordinate 1.
        LutMap map = new LutMap(lut, 1.0, 1.0);
        map.set("LutInterp=" + interp);
        return map;
    }

    /**
     * At most {@code nel} values of the cell {@code key} of {@code table}, C's {@code astMapGet1D}
     * with an array of {@code nel} elements.
     *
     * @throws AstException with status {@code AST__BADTAB} if the cell is empty
     */
    private static double[] cell(FitsChan fc, FitsTable table, String key, String col, int nel) {
        double[] values = table.mapGet1D(key);
        if (values == null) {
            throw badtab(fc, "Row 1 of the binary table contains no value for column '" + col + "'.");
        }
        return values.length > nel ? Arrays.copyOf(values, nel) : values;
    }
}
