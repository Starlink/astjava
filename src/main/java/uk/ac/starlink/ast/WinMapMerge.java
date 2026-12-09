package uk.ac.starlink.ast;

import java.util.Arrays;

/**
 * WinMap's {@code MapMerge} (winmap.c) and the functions of winmap.c it uses: {@code CanSwap},
 * {@code PermGet}, the swaps {@code WinMat}, {@code WinPerm} and {@code WinWcs}, {@code
 * MergeSeries} and {@code MergePair}, and the merges {@code WinWin}, {@code WinZoom}, {@code
 * WinShift}, {@code WinUnit} and {@code WinDiagMat}.
 *
 * <p>Each function that applies a Mapping of a list in the orientation the list gives it sets the
 * Mapping's Invert attribute to that value while it reads the Mapping, and puts the attribute back
 * afterwards, as C does.
 */
final class WinMapMerge {

    /** C's {@code DBL_EPSILON}. */
    private static final double DBL_EPSILON = Math.ulp(1.0);

    private WinMapMerge() {}

    /**
     * winmap.c {@code MapMerge}. A WinMap whose shifts are all exactly zero becomes a diagonal
     * MatrixMap, unless none of its scales has a value. Otherwise it merges with a neighbouring
     * WinMap, ZoomMap, ShiftMap, UnitMap or square diagonal MatrixMap whose scales are all defined
     * ({@link #isSquareDiagonal}), in series with as many neighbours as {@link #mergeSeries} takes;
     * in series, failing that, it is distributed into a neighbouring parallel CmpMap if that
     * simplifies either half, or else it is swapped with a neighbouring MatrixMap, PermMap or
     * WcsMap, if the swap can be made, towards the nearest Mapping it could merge with or where the
     * swap simplifies something. If nothing changed and its scales are all one, it becomes a
     * ShiftMap, its scales being compared with one by {@code astEQUALREL}.
     *
     * @param thisMap the nominated WinMap, at {@code where} in the list
     * @return the index of the first entry changed, or -1 if nothing changed
     */
    static int winMapMerge(WinMap thisMap, MergeList list, int where, boolean series) {
        int result = -1;
        int nin = list.map(where).getNin();
        WinMap oldwm = thisMap;

        WinMap newwm = (WinMap) list.map(where);
        double[] storedShifts = newwm.storedShifts();
        // C: ( newwm->a )[ i ] != 0.0. Only an exact zero will do: a shift in the units of its axis
        // may legitimately be very small, and one that is zero but for rounding has already been
        // set to zero where it was formed (mergeSeries, MatrixMap.mtrTranShift, the corners).
        boolean diag = true;
        for (int i = 0; i < nin; i++) {
            if (storedShifts[i] != 0.0) {
                diag = false;
                break;
            }
        }

        double[] b = null;
        if (diag) {
            int saved = newwm.swapInvert(list.invert(where));
            try {
                b = newwm.winTerms()[1];
            } finally {
                newwm.restoreInvert(saved);
            }
            // A MatrixMap cannot be made from scales that are all undefined, so the WinMap is then
            // left as it is.
            diag = false;
            for (int i = 0; i < nin; i++) {
                if (MatrixMapMerge.usableTerm(b[i])) {
                    diag = true;
                    break;
                }
            }
        }
        if (diag) {
            list.set(where, new MatrixMap(nin, nin, MatrixMap.DIAGONAL, b), false);
            result = where;
            // A WinMap whose scales are all one is turned into a ShiftMap only at the end, when
            // nothing else changed: ShiftMap's merge turns a ShiftMap straight back into a WinMap.
        } else {
            Mapping lower = where > 0 ? list.map(where - 1) : null;
            Mapping upper = where < list.size() - 1 ? list.map(where + 1) : null;
            if (series) {
                result = mergeSeries(list, where);
                if (result == -1) {
                    if (isCmpMap(lower) || isCmpMap(upper)) {
                        result = distribute(oldwm, list, where);
                    } else {
                        result = swap(list, where, lower, upper, series);
                    }
                }
            } else {
                int i1;
                int i2;
                if (lower != null && mergeTarget(lower, list.invert(where - 1))) {
                    i1 = where - 1;
                    i2 = where;
                } else if (upper != null && mergeTarget(upper, list.invert(where + 1))) {
                    i1 = where;
                    i2 = where + 1;
                } else {
                    i1 = -1;
                    i2 = -1;
                }
                if (i1 >= 0) {
                    boolean[] invert = new boolean[1];
                    Mapping merged = mergePair(list, where, i1, i2, false, invert);
                    list.replacePairWith(i1, merged, invert[0]);
                    result = i1;
                }
            }
        }

        if (result == -1) {
            double[] storedScales = oldwm.storedScales();
            boolean isshift = true;
            for (int i = 0; i < nin; i++) {
                // C: astEQUALREL( ( oldwm->b )[ i ], 1.0 ).
                if (!MappingHelpers.astEqualRel(storedScales[i], 1.0)) {
                    isshift = false;
                    break;
                }
            }
            if (isshift) {
                double[] a;
                int saved = oldwm.swapInvert(list.invert(where));
                try {
                    a = oldwm.winTerms()[0];
                } finally {
                    oldwm.restoreInvert(saved);
                }
                // The shifts are used as they are: one that is zero but for rounding has already
                // been set to zero where it was formed, so a shift here is either exactly zero or
                // significant.
                list.set(where, new ShiftMap(Arrays.copyOf(a, nin)), false);
                result = where;
            }
        }
        return result;
    }

    /** Whether the class of {@code m} is exactly {@code cls}, as C's comparison of class names tests. */
    private static boolean isClass(Mapping m, Class<?> cls) {
        return m.getClass() == cls;
    }

    private static boolean isCmpMap(Mapping m) {
        return m != null && isClass(m, CmpMap.class);
    }

    /**
     * Whether a WinMap moving through the list towards {@code m} would stop there to merge with
     * it, as C's searches for the nearest such Mapping test.
     */
    private static boolean mergeTarget(Mapping m, boolean invert) {
        return isClass(m, WinMap.class)
                || isClass(m, ZoomMap.class)
                || isClass(m, ShiftMap.class)
                || isClass(m, UnitMap.class)
                || (isClass(m, MatrixMap.class) && isSquareDiagonal((MatrixMap) m, invert));
    }

    /**
     * winmap.c {@code IsSquareDiagonal}: whether a WinMap can absorb a MatrixMap applied with the
     * Invert value {@code invert}: its matrix is unit or diagonal, it has as many outputs as
     * inputs, and the matrix it applies in that direction is defined and has no bad value ({@link
     * MatrixMap#fwdUsable}), the inverse of a diagonal matrix having none for an axis it scales by
     * zero.
     */
    static boolean isSquareDiagonal(MatrixMap map, boolean invert) {
        return map.isDiagonal() && map.getNin() == map.getNout() && map.fwdUsable(invert);
    }

    /** Whether a WinMap may be swapped past {@code m}, as C's searches test. */
    private static boolean swappable(Mapping m) {
        return isClass(m, MatrixMap.class) || isClass(m, WcsMap.class) || isClass(m, PermMap.class);
    }

    /**
     * winmap.c {@code MergePair}: the WinMap equal to the WinMap at {@code where} and its neighbour,
     * the pair being the entries {@code i1} and {@code i2}, applied in series or in parallel. The
     * list is not changed.
     *
     * @param invert receives at index 0 the Invert value with which to apply the result: that of
     *     the WinMap, which is itself the result, for a UnitMap neighbour in series, and false
     *     otherwise
     */
    private static WinMap mergePair(MergeList list, int where, int i1, int i2, boolean series, boolean[] invert) {
        Mapping first = list.map(i1);
        Mapping second = list.map(i2);
        boolean inv1 = list.invert(i1);
        boolean inv2 = list.invert(i2);
        boolean winFirst = i1 == where;
        Mapping neighbour = winFirst ? second : first;
        invert[0] = false;
        if (isClass(neighbour, WinMap.class)) {
            return winWin(first, second, inv1, inv2, series);
        } else if (isClass(neighbour, ZoomMap.class)) {
            return winFirst
                    ? winZoom((WinMap) first, (ZoomMap) second, inv1, inv2, true, series)
                    : winZoom((WinMap) second, (ZoomMap) first, inv2, inv1, false, series);
        } else if (isClass(neighbour, ShiftMap.class)) {
            return winFirst
                    ? winShift((WinMap) first, (ShiftMap) second, inv1, inv2, true, series)
                    : winShift((WinMap) second, (ShiftMap) first, inv2, inv1, false, series);
        } else if (isClass(neighbour, MatrixMap.class)) {
            return winFirst
                    ? winDiagMat((WinMap) first, (MatrixMap) second, inv1, inv2, true, series)
                    : winDiagMat((WinMap) second, (MatrixMap) first, inv2, inv1, false, series);
        } else if (isClass(neighbour, UnitMap.class)) {
            if (series) {
                invert[0] = list.invert(where);
                return (WinMap) list.map(where);
            }
            return winFirst
                    ? winUnit((WinMap) first, (UnitMap) second, inv1, true)
                    : winUnit((WinMap) second, (UnitMap) first, inv2, false);
        } else {
            throw Ast.err(
                    AstException.AST__INTER,
                    "astMapMerge(WinMap): Cannot merge a WinMap with a " + neighbour.astClass()
                            + " (internal AST programming error).");
        }
    }

    /**
     * winmap.c {@code MergeSeries}: merges the WinMap at {@code where} in a series list with a
     * neighbour it can merge with directly ({@link #mergeTarget}), the lower one if both can be,
     * and, if that neighbour was a WinMap or a ShiftMap, goes on merging the result with the next
     * neighbour for as long as that is a WinMap or a ShiftMap too.
     *
     * <p>A shift of the merged WinMap is the sum of a term from each Mapping merged, each multiplied
     * by the scales of the Mappings after it. Where these cancel, what is left depends on the order
     * of the operations and on how each was rounded (whether a multiply and an add were contracted,
     * for instance), not on the Mappings. So the uncertainty of each shift is tracked over the whole
     * series, each value that went into it (the terms, their products with the scales, and each
     * sum on the way) being taken as good to one unit in its last place, and at the end a shift of
     * a WinMap made here that is no larger than its uncertainty is set to zero. One unit rather than
     * a half is allowed because the terms are often the result of an earlier merge or of a move
     * past a MatrixMap: two shifts cancel if they are within two units in the last place of being
     * equal and opposite, and do not if they are four or more apart. Successive WinMaps and
     * ShiftMaps are merged in one go so that every value added is included: shifts of 1023.5, 0.3,
     * -1023.5 and -0.3 leave -4.5e-14, a quarter of the spacing of values near 1023.8 but two
     * hundred times that of values near 0.3. A ZoomMap, UnitMap or diagonal MatrixMap adds nothing
     * to a shift, so nothing more is merged with one of these in the same call, which would change
     * the form a series simplifies to. No other test is made for a negligible shift: the terms carry
     * the units of their axes, so a shift may be significant however small it is.
     *
     * @return the index of the merged WinMap, the first entry changed, or -1 if the WinMap merged
     *     with neither neighbour, the list then being unchanged
     */
    private static int mergeSeries(MergeList list, int where) {
        int result = -1;
        double[] unc = null;
        boolean added = false;
        boolean fresh = false;
        int nin = 0;
        int cur = where;
        while (true) {
            int i1;
            int i2;
            if (cur > 0 && mergeTarget(list.map(cur - 1), list.invert(cur - 1))) {
                i1 = cur - 1;
                i2 = cur;
            } else if (cur < list.size() - 1 && mergeTarget(list.map(cur + 1), list.invert(cur + 1))) {
                i1 = cur;
                i2 = cur + 1;
            } else {
                break;
            }
            Mapping neighbour = list.map(i1 == cur ? i2 : i1);

            // Only a WinMap or a ShiftMap adds to the shifts; once one merge has been made, another
            // is made only if both are of that kind.
            boolean adds = isClass(neighbour, WinMap.class) || isClass(neighbour, ShiftMap.class);
            if (result != -1 && !(adds && added)) {
                break;
            }
            added = adds;

            // The terms of the WinMap as the list applies it, and those of the merged WinMap.
            WinMap wm = (WinMap) list.map(cur);
            double[][] t0;
            int saved = wm.swapInvert(list.invert(cur));
            try {
                t0 = wm.winTerms();
            } finally {
                wm.restoreInvert(saved);
            }
            double[] a0 = t0[0];
            double[] b0 = t0[1];
            nin = a0.length;
            boolean[] invert = new boolean[1];
            WinMap newwm = mergePair(list, cur, i1, i2, true, invert);
            double[][] t1;
            saved = newwm.swapInvert(invert[0]);
            try {
                t1 = newwm.winTerms();
            } finally {
                newwm.restoreInvert(saved);
            }
            double[] a1 = t1[0];
            double[] b1 = t1[1];

            // The uncertainty of each shift is held as the sum of the absolute values of everything
            // that went into it, each uncertain by one unit in its last place: to begin with the
            // shift of the WinMap, and after that also the shift left by the previous merge.
            if (unc == null) {
                unc = new double[nin];
            }
            for (int i = 0; i < nin; i++) {
                if (unc[i] == AstObject.AST__BAD
                        || a0[i] == AstObject.AST__BAD
                        || b0[i] == AstObject.AST__BAD
                        || a1[i] == AstObject.AST__BAD
                        || b1[i] == AstObject.AST__BAD) {
                    // Unknown, so the shift is left alone, from now on.
                    unc[i] = AstObject.AST__BAD;
                } else if (i1 == cur) {
                    // The neighbour comes after the WinMap: it scales the shift, and everything
                    // that went into it, and adds its own shift; the scaled shift is a further
                    // rounded value unless the scale is one.
                    if (b0[i] != 0.0) {
                        double fac = b1[i] / b0[i];
                        double prod = a0[i] * fac;
                        double term = a1[i] - prod;
                        unc[i] = (unc[i] + Math.abs(a0[i])) * Math.abs(fac) + Math.abs(term);
                        if (Math.abs(fac) != 1.0) {
                            unc[i] += Math.abs(prod);
                        }
                    } else {
                        unc[i] = AstObject.AST__BAD;
                    }
                } else {
                    // The neighbour comes before the WinMap: its shift, scaled by the WinMap, is
                    // added to the shift, a product of two values unless the scale is one.
                    double term = a1[i] - a0[i];
                    unc[i] += Math.abs(a0[i]) + Math.abs(term);
                    if (Math.abs(b0[i]) != 1.0) {
                        unc[i] += Math.abs(term);
                    }
                }
                // An exactly zero shift has no uncertainty: everything in it cancelled exactly,
                // or the two Mappings were found to be the inverse of each other.
                if (a1[i] == 0.0) {
                    unc[i] = 0.0;
                }
            }

            list.replacePairWith(i1, newwm, invert[0]);
            cur = i1;
            result = i1;
            // A UnitMap leaves the WinMap that was given; any other merge makes a new WinMap,
            // applied forward.
            if (!isClass(neighbour, UnitMap.class)) {
                fresh = true;
            }
        }

        // A WinMap made here is referred to only by the list, so its terms can be changed in place.
        if (fresh) {
            WinMap wm = (WinMap) list.map(cur);
            double[] a = wm.storedShifts();
            for (int i = 0; i < nin; i++) {
                // C: unc[ i ] != AST__BAD && unc[ i ] <= DBL_MAX && wm->a[ i ] != AST__BAD &&
                // fabs( wm->a[ i ] ) <= DBL_EPSILON*unc[ i ].
                if (unc[i] != AstObject.AST__BAD
                        && unc[i] <= Double.MAX_VALUE
                        && a[i] != AstObject.AST__BAD
                        && Math.abs(a[i]) <= DBL_EPSILON * unc[i]) {
                    wm.zeroStoredShift(i);
                }
            }
        }
        return result;
    }

    /**
     * The WinMap at {@code where}, next to a CmpMap in a series list, made into a parallel CmpMap of
     * two WinMaps, one for each component of the CmpMap if that is parallel, each of which is
     * joined in series with its component; if either of those series CmpMaps simplifies, the
     * parallel CmpMap of the two, as simplifying gave them, replaces the pair.
     *
     * @return the index of the first entry of the pair, or -1 if nothing changed
     */
    private static int distribute(WinMap oldwm, MergeList list, int where) {
        int i1;
        int i2;
        CmpMap cm;
        boolean cmlow;
        if (isCmpMap(where > 0 ? list.map(where - 1) : null)) {
            i1 = where - 1;
            i2 = where;
            cm = (CmpMap) list.map(where - 1);
            cmlow = true;
        } else {
            i1 = where;
            i2 = where + 1;
            cm = (CmpMap) list.map(where + 1);
            cmlow = false;
        }
        Mapping map2 = null;
        Mapping first = list.map(i1);
        Mapping second = list.map(i2);
        int inc0 = first.swapInvert(list.invert(i1));
        int inc1 = second.swapInvert(list.invert(i2));
        try {
            double[][] terms = oldwm.winTerms();
            double[] a = terms[0];
            double[] b = terms[1];
            boolean[] flags = new boolean[3];
            Mapping[] mc = cm.decomposeInto(flags);
            if (!flags[0]) {
                int inc2 = mc[0].swapInvert(flags[1]);
                int inc3 = mc[1].swapInvert(flags[2]);
                try {
                    int n1 = cmlow ? mc[0].getNout() : mc[0].getNin();
                    int n2 = cmlow ? mc[1].getNout() : mc[1].getNin();
                    WinMap w1 = new WinMap(Arrays.copyOfRange(a, 0, n1), Arrays.copyOfRange(b, 0, n1));
                    WinMap w2 = new WinMap(Arrays.copyOfRange(a, n1, n1 + n2), Arrays.copyOfRange(b, n1, n1 + n2));
                    CmpMap nc0;
                    CmpMap nc1;
                    if (cmlow) {
                        nc0 = new CmpMap(mc[0], w1, true);
                        nc1 = new CmpMap(mc[1], w2, true);
                    } else {
                        nc0 = new CmpMap(w1, mc[0], true);
                        nc1 = new CmpMap(w2, mc[1], true);
                    }
                    // Unless either half simplifies, the parallel CmpMap would only be turned back
                    // into the series one by CmpMap's merge, and back again here.
                    Mapping simp1 = nc0.simplify();
                    Mapping simp2 = nc1.simplify();
                    if (changed(simp1, nc0) || changed(simp2, nc1)) {
                        map2 = new CmpMap(simp1, simp2, false);
                    }
                } finally {
                    mc[1].restoreInvert(inc3);
                    mc[0].restoreInvert(inc2);
                }
            }
        } finally {
            second.restoreInvert(inc1);
            first.restoreInvert(inc0);
        }
        if (map2 == null) {
            return -1;
        }
        list.replacePairWith(i1, map2, false);
        return i1;
    }

    /** Whether simplifying {@code before} gave another Mapping. */
    // C compares the pointers: astSimplify returns the same object when nothing changed.
    @SuppressWarnings({"ReferenceEquality", "PMD.CompareObjectsWithEquals"})
    private static boolean changed(Mapping after, Mapping before) {
        return after != before;
    }

    /**
     * The swap part of winmap.c {@code MapMerge}, in series, when the WinMap at {@code where} can
     * merge with neither neighbour. If it can be swapped with a neighbour, the WinMap is moved
     * towards the nearer Mapping it could merge with beyond a run of Mappings it can be swapped
     * past, or towards a PermMap the swap makes simpler, and the list after the swap is offered
     * to a merge; otherwise each possible swap is tried on copies and kept if it lets the
     * neighbours merge or simplifies either swapped Mapping.
     *
     * @return the index of the first entry changed, or -1 if nothing changed
     */
    private static int swap(MergeList list, int where, Mapping lower, Mapping upper, boolean series) {
        int nmap = list.size();
        boolean[] do2 = new boolean[1];
        boolean swaphi = false;
        if (where + 1 < nmap) {
            swaphi = canSwap(list.map(where), list.map(where + 1), list.invert(where), list.invert(where + 1), do2);
        }
        int nstep2 = -1;
        if (swaphi) {
            for (int i2 = where + 1; i2 < nmap; i2++) {
                Mapping m = list.map(i2);
                if (mergeTarget(m, list.invert(i2))) {
                    nstep2 = i2 - where - 1;
                    break;
                }
                if (!swappable(m)) {
                    break;
                }
            }
        }

        boolean[] do1 = new boolean[1];
        boolean swaplo = false;
        if (where > 0) {
            swaplo = canSwap(list.map(where - 1), list.map(where), list.invert(where - 1), list.invert(where), do1);
        }
        int nstep1 = -1;
        if (swaplo) {
            for (int i1 = where - 1; i1 >= 0; i1--) {
                Mapping m = list.map(i1);
                if (mergeTarget(m, list.invert(i1))) {
                    nstep1 = where - 1 - i1;
                    break;
                }
                if (!swappable(m)) {
                    break;
                }
            }
        }

        Mapping nclass;
        int i1;
        if (do1[0] || (nstep1 != -1 && (nstep2 == -1 || nstep2 > nstep1))) {
            nclass = lower;
            i1 = where - 1;
        } else if (do2[0] || nstep2 != -1) {
            nclass = upper;
            i1 = where;
        } else {
            nclass = null;
            i1 = -1;
        }

        if (nclass != null) {
            if (!swapPair(list, i1, where - i1, nclass)) {
                return -1;
            }
            if (where == i1 && where + 1 < list.size()) {
                list.mergeSubrange(where + 1, 0, series);
            } else if (where - 2 >= 0) {
                list.mergeSubrange(where - 2, 0, series);
            }
            return i1;
        }

        if (swaphi || swaplo) {
            for (int i = 0; i < 2; i++) {
                Mapping neighbour;
                int j1;
                if (i == 0 && swaplo) {
                    neighbour = lower;
                    j1 = where - 1;
                } else if (i == 1 && swaphi) {
                    neighbour = upper;
                    j1 = where;
                } else {
                    continue;
                }
                MergeList mc = new MergeList(
                        Arrays.asList((Mapping) list.map(j1).copy(), (Mapping)
                                list.map(j1 + 1).copy()),
                        Arrays.asList(list.invert(j1), list.invert(j1 + 1)));
                boolean swapped = swapPair(mc, 0, where - j1, neighbour);

                Mapping nc0 = null;
                Mapping nc1 = null;
                boolean inc0 = false;
                boolean inc1 = false;
                if (i == 0 && where != list.size() - 1) {
                    nc0 = mc.map(1);
                    nc1 = list.map(where + 1);
                    inc0 = mc.invert(1);
                    inc1 = list.invert(where + 1);
                } else if (i == 1 && where > 0) {
                    nc0 = list.map(where - 1);
                    nc1 = mc.map(0);
                    inc0 = list.invert(where - 1);
                    inc1 = mc.invert(0);
                }

                boolean doSwap = false;
                if (nc0 != null) {
                    MergeList pair = new MergeList(Arrays.asList(nc0, nc1), Arrays.asList(inc0, inc1));
                    int merged = Simplifier.dispatchMapMerge(nc0, pair, 0, series);
                    if (merged == -1) {
                        Simplifier.dispatchMapMerge(pair.map(1), pair, 1, series);
                    }
                    doSwap = pair.size() < 2;
                }
                if (!doSwap) {
                    Mapping smc0 = mc.map(0).simplify();
                    if (changed(smc0, mc.map(0))) {
                        doSwap = true;
                    } else {
                        Mapping smc1 = mc.map(1).simplify();
                        doSwap = changed(smc1, mc.map(1));
                    }
                }
                if (swapped && doSwap) {
                    list.set(j1, mc.map(0), mc.invert(0));
                    list.set(j1 + 1, mc.map(1), mc.invert(1));
                    return j1;
                }
            }
        }
        return -1;
    }

    /**
     * Swaps the WinMap at {@code base + iwm} with the Mapping {@code nclass} beside it, by the
     * function for that Mapping's class.
     *
     * @return whether the Mappings were swapped; a MatrixMap cannot always be ({@link #winMat})
     */
    private static boolean swapPair(MergeList maps, int base, int iwm, Mapping nclass) {
        if (isClass(nclass, MatrixMap.class)) {
            return winMat(maps, base, iwm);
        } else if (isClass(nclass, PermMap.class)) {
            winPerm(maps, base, iwm);
            return true;
        } else if (isClass(nclass, WcsMap.class)) {
            winWcs(maps, base, iwm);
            return true;
        } else {
            throw Ast.err(
                    AstException.AST__INTER,
                    "astMapMerge(WinMap): Cannot swap a WinMap with a " + nclass.astClass()
                            + " (internal AST programming error).");
        }
    }

    // ------------------------------------------------------------------
    // Swapping
    // ------------------------------------------------------------------

    /**
     * winmap.c {@code CanSwap}: whether two Mappings applied in series, one of them a WinMap, can
     * be swapped. A MatrixMap can be; a WcsMap can be if the WinMap has a zero shift and a unit
     * scale, as stored, on both its celestial axes; and a PermMap can be if every link it makes
     * between an input and an output works in both directions.
     *
     * @param simpler receives at index 0 whether swapping with a PermMap makes it simpler: one
     *     applied first with more outputs than inputs, or applied second with more inputs than
     *     outputs
     */
    static boolean canSwap(Mapping map1, Mapping map2, boolean inv1, boolean inv2, boolean[] simpler) {
        simpler[0] = false;
        boolean ret = false;
        int invert0 = map1.swapInvert(inv1);
        int invert1 = map2.swapInvert(inv2);
        try {
            Mapping nowin;
            WinMap win;
            boolean nowinFirst;
            if (isClass(map1, WinMap.class)) {
                nowin = map2;
                win = (WinMap) map1;
                nowinFirst = false;
            } else {
                nowin = map1;
                win = (WinMap) map2;
                nowinFirst = true;
            }
            if (isClass(nowin, MatrixMap.class)) {
                ret = true;
            } else if (isClass(nowin, WcsMap.class)) {
                WcsMap wcs = (WcsMap) nowin;
                int axlat = wcs.getWcsAxis(2) - 1;
                int axlon = wcs.getWcsAxis(1) - 1;
                double[] a = win.storedShifts();
                double[] b = win.storedScales();
                ret = a[axlon] == 0.0 && b[axlon] == 1.0 && a[axlat] == 0.0 && b[axlat] == 1.0;
            } else if (isClass(nowin, PermMap.class)) {
                int nin = nowin.getNin();
                int nout = nowin.getNout();
                PermParts perm = permGet((PermMap) nowin);
                ret = true;
                for (int i = 0; i < nout; i++) {
                    int o = perm.outperm[i];
                    if (o >= 0 && o < nin && perm.inperm[o] != i) {
                        ret = false;
                        break;
                    }
                }
                for (int i = 0; i < nin; i++) {
                    int p = perm.inperm[i];
                    if (p >= 0 && p < nout && perm.outperm[p] != i) {
                        ret = false;
                        break;
                    }
                }
                if (ret) {
                    simpler[0] = nowinFirst ? nout > nin : nin > nout;
                }
            }
        } finally {
            map2.restoreInvert(invert1);
            map1.restoreInvert(invert0);
        }
        return ret;
    }

    /** The permutations and constants of a PermMap, as winmap.c {@code PermGet} finds them. */
    static final class PermParts {
        /** For each output, the input it copies, or {@code -(k + 1)} for constant {@code k}. */
        final int[] outperm;

        /** For each input, the output it copies in the inverse, or {@code -(k + 1)} for constant {@code k}. */
        final int[] inperm;

        /** The constants, one for each axis that takes one. */
        final double[] consts;

        PermParts(int[] outperm, int[] inperm, double[] consts) {
            this.outperm = outperm;
            this.inperm = inperm;
            this.consts = consts;
        }
    }

    /**
     * winmap.c {@code PermGet}: the permutations and constants of a PermMap in its current
     * orientation, found by transforming the positions {@code [0, 1, 2, ...]} and {@code [-1, -1,
     * ...]} each way: an axis whose two values are the same takes a constant, which gets a slot of
     * its own, and any other copies the axis whose index its first value is.
     *
     * <p>C takes that index with {@code round}. A PermMap copies a value, gives a constant or gives
     * a bad value, the same at both positions, so an index that is not a constant is one of the
     * whole numbers given, and no input reaches the values (just below a half, or odd above 2^52)
     * where {@code round} and {@code floor(x + 0.5)} differ.
     */
    static PermParts permGet(PermMap map) {
        int nin = map.getNin();
        int nout = map.getNout();
        int[] outprm = new int[nout];
        int[] inprm = new int[nin];
        double[] cnst = new double[nout + nin];
        int nc = 0;

        double[][] ptr1 = new double[nin][2];
        for (int i = 0; i < nin; i++) {
            ptr1[i][0] = i;
            ptr1[i][1] = -1.0;
        }
        double[][] ptr2 = map.transform(ptr1, 2, true);
        for (int i = 0; i < nout; i++) {
            double op = ptr2[i][0];
            double cn = ptr2[i][1];
            if (op == cn) {
                cnst[nc] = cn;
                outprm[i] = -(nc + 1);
                nc++;
            } else {
                outprm[i] = (int) CMath.roundHalfAway(op);
            }
        }

        double[][] back = new double[nout][2];
        for (int i = 0; i < nout; i++) {
            back[i][0] = i;
            back[i][1] = -1.0;
        }
        ptr1 = map.transform(back, 2, false);
        for (int i = 0; i < nin; i++) {
            double ip = ptr1[i][0];
            double cn = ptr1[i][1];
            if (ip == cn) {
                cnst[nc] = cn;
                inprm[i] = -(nc + 1);
                nc++;
            } else {
                inprm[i] = (int) CMath.roundHalfAway(ip);
            }
        }
        return new PermParts(outprm, inprm, cnst);
    }

    /**
     * winmap.c {@code WinMat}: swaps a WinMap and a MatrixMap applied in series, the entries at
     * {@code base} and {@code base + 1}, the WinMap at {@code base + iwm}, if they can be. The
     * WinMap's scales go into the matrix ({@link MatrixMap#mtrProduct}), and its shifts,
     * transformed by the matrix with any that is zero but for rounding set to zero ({@link
     * MatrixMap#mtrTranShift}), become the shifts of a WinMap of unit scales on the other side;
     * each new Mapping is simplified, and is applied with its own Invert attribute.
     *
     * <p>They cannot be swapped if a term of the WinMap is not finite or is bad, if the product
     * cannot be formed, or if a new shift is not finite or is bad. With the MatrixMap first, the new
     * shifts come from the inverse of the new matrix, which must then be square and have an
     * inverse. With the WinMap first and a MatrixMap of fewer outputs than inputs that has an
     * inverse, each input the MatrixMap discards must have a zero shift and a scale other than
     * zero, since the MatrixMap's inverse gives zero for it, to which the WinMap's inverse is
     * applied before the swap and not after.
     *
     * @return whether the Mappings were swapped; if not, the list is left as it was
     */
    static boolean winMat(MergeList maps, int base, int iwm) {
        WinMap wm = (WinMap) maps.map(base + iwm);
        MatrixMap mm = (MatrixMap) maps.map(base + 1 - iwm);
        int oldWinv = wm.swapInvert(maps.invert(base + iwm));
        int oldMinv = mm.swapInvert(maps.invert(base + 1 - iwm));
        MatrixMap m2 = null;
        double[][] pset2 = null;
        boolean ok;
        try {
            double[][] terms = wm.winTerms();
            double[] a = terms[0];
            double[] b = terms[1];
            int nin = a.length;
            ok = true;
            for (int i = 0; i < nin && ok; i++) {
                if (!MatrixMapMerge.usableTerm(a[i]) || !MatrixMapMerge.usableTerm(b[i])) {
                    ok = false;
                }
            }
            if (ok) {
                MatrixMap m1 = new MatrixMap(nin, nin, MatrixMap.DIAGONAL, b);
                if (iwm == 0) {
                    if (mm.getNin() > mm.getNout() && mm.getTranInverse()) {
                        for (int i = mm.getNout(); i < nin; i++) {
                            if (a[i] != 0.0 || b[i] == 0.0) {
                                ok = false;
                            }
                        }
                    }
                    if (ok) {
                        m2 = m1.mtrProduct(mm);
                    }
                    if (m2 != null) {
                        // C: astMtrTranShift( mm, pset1, 1 ), pset1 holding the shifts.
                        pset2 = MatrixMapMerge.column(mm.mtrTranShift(a, true));
                    }
                } else {
                    m2 = mm.mtrProduct(m1);
                    if (m2 != null && m2.getNin() == m2.getNout() && m2.getTranInverse()) {
                        // C: astMtrTranShift( m2, pset1, 0 ).
                        pset2 = MatrixMapMerge.column(m2.mtrTranShift(a, false));
                    }
                }
                if (pset2 != null) {
                    for (double[] shift : pset2) {
                        if (!MatrixMapMerge.usableTerm(shift[0])) {
                            ok = false;
                        }
                    }
                } else {
                    ok = false;
                }
            }
        } finally {
            mm.restoreInvert(oldMinv);
            wm.restoreInvert(oldWinv);
        }
        if (!ok) {
            return false;
        }
        int nout = pset2.length;
        double[] aa = new double[nout];
        double[] bb = new double[nout];
        for (int i = 0; i < nout; i++) {
            bb[i] = 1.0;
            aa[i] = pset2[i][0];
        }
        Mapping sw1 = new WinMap(aa, bb).simplify();
        maps.set(base + 1 - iwm, sw1, sw1.getInvert());
        Mapping sm2 = m2.simplify();
        maps.set(base + iwm, sm2, sm2.getInvert());
        return true;
    }

    /**
     * winmap.c {@code WinPerm}: swaps a WinMap and a PermMap applied in series, the entries at
     * {@code base} and {@code base + 1}, the WinMap at {@code base + iwm}. The new WinMap gives each
     * axis the terms of the axis the PermMap takes it from, and a zero shift and unit scale to an
     * axis that takes a constant; the constants of the new PermMap are those the old one gave,
     * passed through the WinMap they no longer meet. Each new Mapping is simplified; the PermMap
     * is applied forward and the WinMap with its own Invert attribute.
     */
    static void winPerm(MergeList maps, int base, int iwm) {
        WinMap wm = (WinMap) maps.map(base + iwm);
        PermMap pm = (PermMap) maps.map(base + 1 - iwm);
        int oldWinv = wm.swapInvert(maps.invert(base + iwm));
        int oldPinv = pm.swapInvert(maps.invert(base + 1 - iwm));
        WinMap w1;
        PermMap p1;
        try {
            double[][] terms = wm.winTerms();
            double[] a = terms[0];
            double[] b = terms[1];
            int nin = a.length;
            PermParts perm = permGet(pm);
            int[] outperm = perm.outperm;
            int[] inperm = perm.inperm;
            double[] consts = perm.consts;
            int npin = pm.getNin();
            int npout = pm.getNout();
            if (iwm == 0) {
                double[] aa = new double[npout];
                double[] bb = new double[npout];
                for (int i = 0; i < npout; i++) {
                    int j = outperm[i];
                    if (j >= 0 && j < nin) {
                        aa[i] = a[j];
                        bb[i] = b[j];
                    } else {
                        aa[i] = 0.0;
                        bb[i] = 1.0;
                    }
                }
                for (int i = 0; i < npin; i++) {
                    if (inperm[i] < 0) {
                        int k = -inperm[i] - 1;
                        double c = consts[k];
                        if (c != AstObject.AST__BAD) {
                            if (a[i] != AstObject.AST__BAD && b[i] != AstObject.AST__BAD && b[i] != 0.0) {
                                consts[k] = (c - a[i]) / b[i];
                            } else {
                                consts[k] = AstObject.AST__BAD;
                            }
                        }
                    }
                }
                w1 = new WinMap(aa, bb);
            } else {
                double[] aa = new double[npin];
                double[] bb = new double[npin];
                for (int i = 0; i < npin; i++) {
                    int j = inperm[i];
                    if (j >= 0 && j < nin) {
                        aa[i] = a[j];
                        bb[i] = b[j];
                    } else {
                        aa[i] = 0.0;
                        bb[i] = 1.0;
                    }
                }
                for (int i = 0; i < npout; i++) {
                    if (outperm[i] < 0) {
                        int k = -outperm[i] - 1;
                        double c = consts[k];
                        if (c != AstObject.AST__BAD) {
                            if (a[i] != AstObject.AST__BAD && b[i] != AstObject.AST__BAD) {
                                consts[k] = a[i] + c * b[i];
                            } else {
                                consts[k] = AstObject.AST__BAD;
                            }
                        }
                    }
                }
                w1 = new WinMap(aa, bb);
            }
            p1 = PermMap.fromInternal(npin, inperm, npout, outperm, consts);
        } finally {
            pm.restoreInvert(oldPinv);
            wm.restoreInvert(oldWinv);
        }
        Mapping sp1 = p1.simplify();
        Mapping sw1 = w1.simplify();
        maps.set(base + iwm, sp1, false);
        maps.set(base + 1 - iwm, sw1, sw1.getInvert());
    }

    /**
     * winmap.c {@code WinWcs}: swaps a WinMap and a WcsMap applied in series, the entries at
     * {@code base} and {@code base + 1}, which {@link #canSwap} has found commute: they change
     * places as they are.
     *
     * @param iwm the index within the pair of the WinMap, which the swap does not need
     */
    static void winWcs(MergeList maps, int base, int iwm) {
        Mapping m1 = maps.map(base);
        boolean inv = maps.invert(base);
        maps.set(base, maps.map(base + 1), maps.invert(base + 1));
        maps.set(base + 1, m1, inv);
    }

    // ------------------------------------------------------------------
    // Merging
    // ------------------------------------------------------------------

    /**
     * winmap.c {@code WinWin}: the WinMap equal to two WinMaps applied in series or in parallel,
     * each with the Invert value given. In series, two WinMaps applied in opposite senses whose
     * stored terms are equal to within {@code astEQUALREL} ({@link MappingHelpers#astEqualRel})
     * cancel exactly; otherwise the terms are composed, a scale within 1e-15 of one becoming one, and
     * a bad term ({@link #badTerm}) making the axis bad. A shift that is zero but for rounding is
     * left to {@link #mergeSeries}, which knows what went into it.
     */
    static WinMap winWin(Mapping map1, Mapping map2, boolean inv1, boolean inv2, boolean series) {
        WinMap wm1 = (WinMap) map1;
        WinMap wm2 = (WinMap) map2;
        int invert0 = wm1.swapInvert(inv1);
        int invert1 = wm2.swapInvert(inv2);
        double[][] t0;
        double[][] t1;
        try {
            t0 = wm1.winTerms();
            t1 = wm2.winTerms();
        } finally {
            wm2.restoreInvert(invert1);
            wm1.restoreInvert(invert0);
        }
        double[] a0 = t0[0];
        double[] b0 = t0[1];
        double[] a1 = t1[0];
        double[] b1 = t1[1];
        int nin0 = a0.length;
        if (series) {
            boolean cancel = false;
            if (inv1 != inv2) {
                double[] sa1 = wm1.storedShifts();
                double[] sb1 = wm1.storedScales();
                double[] sa2 = wm2.storedShifts();
                double[] sb2 = wm2.storedScales();
                cancel = true;
                for (int i = 0; i < nin0; i++) {
                    // C: astEQUALREL on ( wm1->a )[ i ], ( wm2->a )[ i ] and the b terms.
                    if (!MappingHelpers.astEqualRel(sa1[i], sa2[i]) || !MappingHelpers.astEqualRel(sb1[i], sb2[i])) {
                        cancel = false;
                        break;
                    }
                }
            }
            if (cancel) {
                Arrays.fill(a0, 0.0);
                Arrays.fill(b0, 1.0);
            } else {
                for (int i = 0; i < nin0; i++) {
                    if (!badTerm(a0[i]) && !badTerm(b0[i]) && !badTerm(a1[i]) && !badTerm(b1[i])) {
                        a0[i] *= b1[i];
                        a0[i] += a1[i];
                        b0[i] *= b1[i];
                        // C: fabs( *b0 - 1.0 ) < 1E-15. A shift zero but for rounding is left to
                        // the caller, which knows what went into it (mergeSeries).
                        if (Math.abs(b0[i] - 1.0) < 1e-15) {
                            b0[i] = 1.0;
                        }
                    } else {
                        a0[i] = AstObject.AST__BAD;
                        b0[i] = AstObject.AST__BAD;
                        a1[i] = AstObject.AST__BAD;
                        b1[i] = AstObject.AST__BAD;
                    }
                }
            }
            return new WinMap(a0, b0);
        }
        return new WinMap(concat(a0, a1), concat(b0, b1));
    }

    /**
     * winmap.c {@code WinZoom}: the WinMap equal to a WinMap and a ZoomMap applied in series or in
     * parallel, each with the Invert value given, the WinMap first if {@code win1}. In series the
     * WinMap's scales, and if it comes first its shifts, are multiplied by the effective zoom
     * factor, a bad term ({@link #badTerm}) making the axis bad; in parallel the ZoomMap's axes get
     * a zero shift and that factor as scale.
     */
    static WinMap winZoom(WinMap wm, ZoomMap zm, boolean winv, boolean zinv, boolean win1, boolean series) {
        int oldWinv = wm.swapInvert(winv);
        int oldZinv = zm.swapInvert(zinv);
        double zfac;
        double[][] terms;
        int ninz;
        try {
            zfac = zm.getZoom();
            if (zinv) {
                zfac = 1.0 / zfac;
            }
            terms = wm.winTerms();
            ninz = zm.getNin();
        } finally {
            zm.restoreInvert(oldZinv);
            wm.restoreInvert(oldWinv);
        }
        double[] a = terms[0];
        double[] b = terms[1];
        if (series) {
            for (int i = 0; i < a.length; i++) {
                if (!badTerm(a[i]) && !badTerm(b[i]) && !badTerm(zfac)) {
                    b[i] *= zfac;
                    if (win1) {
                        a[i] *= zfac;
                    }
                } else {
                    b[i] = AstObject.AST__BAD;
                    a[i] = AstObject.AST__BAD;
                }
            }
            return new WinMap(a, b);
        }
        double[] za = new double[ninz];
        double[] zb = new double[ninz];
        Arrays.fill(zb, zfac);
        return win1 ? new WinMap(concat(a, za), concat(b, zb)) : new WinMap(concat(za, a), concat(zb, b));
    }

    /**
     * winmap.c {@code WinShift}: the WinMap equal to a WinMap and a ShiftMap applied in series or
     * in parallel, each with the Invert value given, the WinMap first if {@code win1}. In series
     * the effective shifts are added to the WinMap's shifts, after the WinMap's scales if it comes
     * second, a bad term ({@link #badTerm}) making the axis bad; in parallel the ShiftMap's axes get
     * its shifts and a unit scale.
     */
    static WinMap winShift(WinMap wm, ShiftMap sm, boolean winv, boolean sinv, boolean win1, boolean series) {
        int oldWinv = wm.swapInvert(winv);
        int oldSinv = sm.swapInvert(sinv);
        double[] shifts;
        double[][] terms;
        int nins;
        try {
            shifts = sm.getShifts();
            terms = wm.winTerms();
            nins = sm.getNin();
        } finally {
            sm.restoreInvert(oldSinv);
            wm.restoreInvert(oldWinv);
        }
        double[] a = terms[0];
        double[] b = terms[1];
        if (series) {
            for (int i = 0; i < a.length; i++) {
                if (!badTerm(a[i]) && !badTerm(b[i]) && !badTerm(shifts[i])) {
                    a[i] += win1 ? shifts[i] : b[i] * shifts[i];
                } else {
                    b[i] = AstObject.AST__BAD;
                    a[i] = AstObject.AST__BAD;
                }
            }
            return new WinMap(a, b);
        }
        double[] sb = new double[nins];
        Arrays.fill(sb, 1.0);
        double[] sa = Arrays.copyOf(shifts, nins);
        return win1 ? new WinMap(concat(a, sa), concat(b, sb)) : new WinMap(concat(sa, a), concat(sb, b));
    }

    /**
     * winmap.c {@code WinUnit}: the WinMap equal to a WinMap, applied with the Invert value given,
     * and a UnitMap in parallel, the WinMap first if {@code win1}; the UnitMap's axes get a zero
     * shift and a unit scale.
     */
    static WinMap winUnit(WinMap wm, UnitMap um, boolean winv, boolean win1) {
        int oldWinv = wm.swapInvert(winv);
        double[][] terms;
        try {
            terms = wm.winTerms();
        } finally {
            wm.restoreInvert(oldWinv);
        }
        int ninu = um.getNin();
        double[] ua = new double[ninu];
        double[] ub = new double[ninu];
        Arrays.fill(ub, 1.0);
        double[] a = terms[0];
        double[] b = terms[1];
        return win1 ? new WinMap(concat(a, ua), concat(b, ub)) : new WinMap(concat(ua, a), concat(ub, b));
    }

    /**
     * winmap.c {@code WinDiagMat}: the WinMap equal to a WinMap and a square diagonal or unit
     * MatrixMap applied in series or in parallel, each with the Invert value given, the WinMap
     * first if {@code win1}; a unit matrix is taken as a diagonal of ones. In series the WinMap's
     * scales, and if it comes first its shifts, are multiplied by the diagonal elements, a bad
     * term ({@link #badTerm}) making the axis bad; in parallel the MatrixMap's axes get a zero shift
     * and their diagonal element as scale.
     *
     * @throws AstException with status {@code AST__INTER} if the MatrixMap is not diagonal and
     *     square
     */
    static WinMap winDiagMat(WinMap wm, MatrixMap mm, boolean winv, boolean minv, boolean win1, boolean series) {
        int oldWinv = wm.swapInvert(winv);
        int oldMinv = mm.swapInvert(minv);
        int[] form = new int[1];
        double[] diag;
        double[][] terms;
        int ninm;
        try {
            diag = mm.mtrGet(true, false, form);
            ninm = mm.getNin();
            if (form[0] == MatrixMap.UNIT) {
                diag = new double[ninm];
                Arrays.fill(diag, 1.0);
            }
            if (form[0] == MatrixMap.FULL || ninm != mm.getNout()) {
                throw Ast.err(
                        AstException.AST__INTER,
                        "astSimplify(WinMap): supplied MatrixMap is not diagonal and square (internal AST"
                                + " programming error).");
            }
            terms = wm.winTerms();
        } finally {
            mm.restoreInvert(oldMinv);
            wm.restoreInvert(oldWinv);
        }
        double[] a = terms[0];
        double[] b = terms[1];
        if (series) {
            for (int i = 0; i < a.length; i++) {
                if (!badTerm(a[i]) && !badTerm(b[i]) && !badTerm(diag[i])) {
                    b[i] *= diag[i];
                    if (win1) {
                        a[i] *= diag[i];
                    }
                } else {
                    b[i] = AstObject.AST__BAD;
                    a[i] = AstObject.AST__BAD;
                }
            }
            return new WinMap(a, b);
        }
        double[] ma = new double[ninm];
        double[] mb = Arrays.copyOf(diag, ninm);
        return win1 ? new WinMap(concat(a, ma), concat(b, mb)) : new WinMap(concat(ma, a), concat(mb, b));
    }

    /**
     * Whether a term met in composing two Mappings in series makes the axis bad: the bad value, as
     * C tests ({@code WinWin}, {@code WinZoom}, {@code WinShift}, {@code WinDiagMat}). A term that is
     * not finite is composed as it is: an inverted WinMap of scale 1e-320 beside a ZoomMap gives, as
     * in C, a WinMap of infinite scale and NaN shift, where Rust's {@code compose_linear_terms}
     * makes the axis bad.
     */
    private static boolean badTerm(double v) {
        return v == AstObject.AST__BAD;
    }

    /** The values of {@code x} followed by those of {@code y}. */
    private static double[] concat(double[] x, double[] y) {
        double[] out = Arrays.copyOf(x, x.length + y.length);
        System.arraycopy(y, 0, out, x.length, y.length);
        return out;
    }
}
