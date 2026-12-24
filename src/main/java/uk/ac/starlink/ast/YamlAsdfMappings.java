package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The writers of each class of Mapping as an ASDF transform.
 *
 * <p>In each, {@code w} is the write under way, {@code inverse} is the custom inverse of the transform,
 * as for {@link YamlAsdfTree#startTransform}, and {@code name} is its name, or null for the Mapping's
 * own. Each gives null for a Mapping that ASDF cannot hold.
 */
// C: yamlchan.c WriteMapping, WriteProxy, AddR2D and the writers of each class.
final class YamlAsdfMappings {

    private YamlAsdfMappings() {}

    /** The KeyMap of the transform of the Mapping of {@code ref}. */
    // C: yamlchan.c WriteMapping.
    static KeyMap write(YamlAsdfWriter w, YamlAsdfWriter.MapRef ref, Object inverse, String name) {
        KeyMap ret = writeProxy(w, ref.map, inverse, name);
        if (ret != null) {
            return ret;
        }
        Mapping map = ref.map;
        if (map instanceof CmpMap) {
            return cmpMap(w, (CmpMap) map, ref.proxy, inverse, name);
        } else if (map instanceof TranMap) {
            return tranMap(w, (TranMap) map, inverse, name);
        } else if (map instanceof UnitMap) {
            return YamlAsdfLeaf.identity(w, map.getNin(), inverse, YamlAsdfTree.getName(w, name, map));
        } else if (map instanceof ZoomMap) {
            return zoomMap(w, (ZoomMap) map, inverse, name);
        } else if (map instanceof ShiftMap) {
            return shiftMap(w, (ShiftMap) map, inverse, name);
        } else if (map instanceof WinMap) {
            return winMap(w, (WinMap) map, inverse, name);
        } else if (map instanceof MatrixMap) {
            return matrixMap(w, (MatrixMap) map, inverse, name);
        } else if (map instanceof PermMap) {
            return permMap(w, (PermMap) map, ref.proxy, inverse, name);
        } else if (map instanceof PolyMap) {
            return polyMap(w, (PolyMap) map, ref.proxy, inverse, name);
        } else if (map instanceof WcsMap) {
            return wcsMap(w, (WcsMap) map, inverse, name);
        } else if (map instanceof SphMap) {
            return sphMap(w, (SphMap) map, inverse, name);
        } else {
            return null;
        }
    }

    // ------------------------------------------------------------------
    // Mappings that stand in for one transform
    // ------------------------------------------------------------------

    /**
     * The transform that the Mapping's KeyMap of associated data describes, or null if there is none.
     *
     * @throws AstException with status {@code AST__INTER} if the transform is of an unknown type
     */
    // C: yamlchan.c WriteProxy.
    static KeyMap writeProxy(YamlAsdfWriter w, Mapping map, Object inverse, String givenName) {
        if (!map.hasAssocKeyMap() || !map.assocKeyMap().mapHasKey(YamlAsdfCompound.PROXY_TYPE)) {
            return null;
        }
        KeyMap km = map.assocKeyMap();
        String type = km.mapGet0C(YamlAsdfCompound.PROXY_TYPE);
        String name = YamlAsdfTree.getName(w, givenName, map);
        switch (type) {
            case "rotate3d":
                return proxyRotate3D(w, km, inverse, name);
            case "affine":
                return proxyAffine(w, km, inverse, name);
            case "divide":
                return map.getInvert() ? null : proxyDivide(w, km, inverse, name);
            case "fitswcs_imaging":
                return map.getInvert() ? null : proxyFitswcsImaging(w, km, inverse, name);
            default:
                throw Ast.err(
                        AstException.AST__INTER,
                        "WriteProxy(YamlChan): KeyMap has unrecognised PROXY_TYPE \"" + type
                                + "\" -- was it added to the proxy_writers table? (internal AST programming error)");
        }
    }

    /** The first {@code n} numbers of an entry, or null if there is no such entry. */
    private static double[] numbers(KeyMap km, String key, int n) {
        if (!km.mapHasKey(key)) {
            return null;
        }
        double[] values = km.mapGet1D(key);
        if (values.length < n) {
            throw YamlAsdfWriter.internal("the ASDF summary entry " + key + " is too short");
        }
        return Arrays.copyOf(values, n);
    }

    /** The Mapping an entry holds, or null if there is no such entry. */
    private static <T extends Mapping> T mapping(KeyMap km, String key, Class<T> cls) {
        if (!km.mapHasKey(key)) {
            return null;
        }
        AstObject obj = km.mapGet0A(key);
        if (!cls.isInstance(obj)) {
            throw YamlAsdfWriter.internal("the ASDF summary entry " + key + " is not a " + cls.getSimpleName());
        }
        return cls.cast(obj);
    }

    /** A {@code rotate3d}, which is in degrees, between scalings of the radians beside it. */
    // C: yamlchan.c WriteProxyRotate3d.
    private static KeyMap proxyRotate3D(YamlAsdfWriter w, KeyMap km, Object inverse, String name) {
        double[] angles = numbers(km, "ANGLES", 3);
        if (angles == null) {
            return null;
        }
        return inRadians(w, YamlAsdfLeaf.rotate3D(w, angles, inverse, name), 2);
    }

    // C: yamlchan.c WriteProxyAffine.
    private static KeyMap proxyAffine(YamlAsdfWriter w, KeyMap km, Object inverse, String name) {
        double[] shift = numbers(km, "AFFINE_SHIFT", 2);
        double[] matrix = numbers(km, "AFFINE_MATRIX", 4);
        return shift == null || matrix == null ? null : YamlAsdfLeaf.affine(w, 2, matrix, shift, inverse, name);
    }

    // C: yamlchan.c WriteProxyDivide.
    private static KeyMap proxyDivide(YamlAsdfWriter w, KeyMap km, Object inverse, String name) {
        Mapping a = mapping(km, YamlAsdfCompound.DIVIDE_MAPA, Mapping.class);
        Mapping b = mapping(km, YamlAsdfCompound.DIVIDE_MAPB, Mapping.class);
        if (a == null || b == null) {
            return null;
        }
        return YamlAsdfLeaf.divide(w, new YamlAsdfWriter.MapRef(a), new YamlAsdfWriter.MapRef(b), inverse, name);
    }

    // C: yamlchan.c WriteProxyFitswcsImaging.
    private static KeyMap proxyFitswcsImaging(YamlAsdfWriter w, KeyMap km, Object inverse, String name) {
        double[] crpix = numbers(km, YamlAsdfCompound.FITSWCS_CRPIX, 2);
        double[] crval = numbers(km, YamlAsdfCompound.FITSWCS_CRVAL, 2);
        double[] cdelt = numbers(km, YamlAsdfCompound.FITSWCS_CDELT, 2);
        double[] pc = numbers(km, YamlAsdfCompound.FITSWCS_PC, 4);
        WcsMap proj = mapping(km, YamlAsdfCompound.FITSWCS_PROJ, WcsMap.class);
        if (crpix == null || crval == null || cdelt == null || pc == null || proj == null) {
            return null;
        }
        // The Ident a read gives the Mapping keeps it whole when it is simplified, and is no name.
        String own = YamlAsdfCompound.FITSWCS_IDENT.equals(name) ? null : name;
        return YamlAsdfLeaf.fitswcsImaging(w, crpix, crval, cdelt, pc, proj, inverse, own);
    }

    // ------------------------------------------------------------------
    // Compound Mappings
    // ------------------------------------------------------------------

    /**
     * The transform a CmpMap is a sequence of Mappings of; or, if it holds such sequences among other
     * Mappings, a chain of the transforms of all of them; or otherwise a {@code compose} or {@code
     * concatenate} of its components.
     *
     * <p>If no sequence is found, a component whose Mappings were among those searched is written knowing
     * that it holds none. If the transform of the one sequence cannot be written, a component is searched
     * in its turn.
     */
    // C: yamlchan.c WriteCmpMap, with what SetNotAsdf marks.
    private static KeyMap cmpMap(
            YamlAsdfWriter w, CmpMap map, YamlAsdfWriter.Proxy proxy, Object inverse, String givenName) {
        String name = YamlAsdfTree.getName(w, givenName, map);
        List<YamlAsdfPatterns.Element> found = YamlAsdfPatterns.find(map, proxy);
        if (found != null && found.size() > 1) {
            return YamlAsdfPatterns.writeChain(w, found, inverse, name);
        }
        YamlAsdfWriter.Proxy known = YamlAsdfWriter.Proxy.NOT_ASDF;
        if (found != null) {
            KeyMap ret = writeProxy(w, found.get(0).map, inverse, name);
            if (ret != null) {
                return ret;
            }
            known = YamlAsdfWriter.Proxy.UNSET;
        }
        boolean[] flags = new boolean[3];
        Mapping[] parts = map.decomposeInto(flags);
        YamlAsdfWriter.MapRef map1 = component(parts[0], flags[1], map, known);
        YamlAsdfWriter.MapRef map2 = component(parts[1], flags[2], map, known);
        return flags[0]
                ? YamlAsdfLeaf.compose(w, map1, map2, inverse, name)
                : YamlAsdfLeaf.concatenate(w, map1, map2, inverse, name);
    }

    /** A component of {@code parent}, of which {@code known} is known if it was flattened with it. */
    private static YamlAsdfWriter.MapRef component(
            Mapping part, boolean invert, CmpMap parent, YamlAsdfWriter.Proxy known) {
        boolean flattened =
                part instanceof CmpMap && ((CmpMap) part).isSeries() == parent.isSeries() && !part.doNotSimplify();
        return new YamlAsdfWriter.MapRef(
                YamlAsdfWriter.oriented(part, invert), flattened ? known : YamlAsdfWriter.Proxy.UNSET);
    }

    /**
     * The transform of the first Mapping of a TranMap, whose custom inverse is the second. ASDF wants a
     * transform whose forward direction is the inverse, so the second is inverted.
     */
    // C: yamlchan.c WriteTranMap, which calls itself for a first Mapping that is a TranMap too. The
    // inverses nest as well, so the calls of the two together would grow as the square of the nesting.
    private static KeyMap tranMap(YamlAsdfWriter w, TranMap map, Object inverse, String givenName) {
        Object used = inverse;
        String name = givenName;
        Mapping first = map;
        do {
            boolean[] flags = new boolean[3];
            Mapping[] parts = ((TranMap) first).decomposeInto(flags);
            if (used == null) {
                used = new YamlAsdfWriter.MapRef(YamlAsdfWriter.oriented(parts[1], !flags[2]));
            }
            name = YamlAsdfTree.getName(w, name, first);
            first = YamlAsdfWriter.oriented(parts[0], flags[1]);
        } while (first instanceof TranMap && !first.hasAssocKeyMap());
        return w.writeMappingAtSameLevel(new YamlAsdfWriter.MapRef(first), used, name);
    }

    // ------------------------------------------------------------------
    // Mappings of each axis alone
    // ------------------------------------------------------------------

    /** The transform of the axes of one level of a chain, counted from 0. */
    @FunctionalInterface
    private interface Level {
        KeyMap write(int level, String name);
    }

    /**
     * The transform of a Mapping of many axes: a {@code concatenate} of the transform of the axes of the
     * first level and a {@code concatenate} of the rest, and so on.
     *
     * @param names the name of the {@code concatenate} of each level and those after it, and of the axes
     *     of the last level
     * @param extra how many Mappings deep the transform of the last level is, below its own
     * @throws AstException with status {@code AST__YAML} if there are too many levels
     */
    // C writes a Mapping of the first axes and one of the rest, and so calls itself for each level.
    private static KeyMap levels(YamlAsdfWriter w, String[] names, int extra, Level level, Object inverse) {
        int n = names.length;
        w.checkNesting(n - 1 + extra);
        KeyMap rest = level.write(n - 1, names[n - 1]);
        for (int i = n - 2; i > 0; i--) {
            rest = YamlAsdfLeaf.concatenate(w, level.write(i, names[i + 1]), rest, null, names[i]);
        }
        return YamlAsdfLeaf.concatenate(w, level.write(0, names[1]), rest, inverse, names[0]);
    }

    /** The names of the levels of a chain whose first is named {@code name}. */
    private static String[] levelNames(int n, String name) {
        String[] names = new String[n];
        names[0] = name;
        Arrays.fill(names, 1, n, YamlAsdfLeaf.scalingName(name));
        return names;
    }

    /** The error of making a Mapping of {@code n} axes, as C does for a Mapping of none. */
    private static AstException badAxes(String cls, int n) {
        return Ast.err(
                AstException.AST__BADNI,
                "astInitMapping(" + cls + "): Bad number of input coordinates (" + n
                        + ").\nThis number should be zero or more.");
    }

    /** The name of a scaling that has no other, if it is between degrees and radians. */
    private static String zoomName(double zoom, boolean inverted) {
        if (Math.abs(zoom - YamlAsdfReader.DD2R) < 1.0E-12) {
            return inverted ? YamlAsdfLeaf.DR2D_NAME : YamlAsdfLeaf.DD2R_NAME;
        } else if (Math.abs(zoom - YamlAsdfReader.DR2D) < 1.0E-8) {
            return inverted ? YamlAsdfLeaf.DD2R_NAME : YamlAsdfLeaf.DR2D_NAME;
        } else {
            return null;
        }
    }

    // C: yamlchan.c WriteZoomMap.
    private static KeyMap zoomMap(YamlAsdfWriter w, ZoomMap map, Object inverse, String givenName) {
        double zoom = map.getZoom();
        double factor = map.getInvert() ? 1.0 / zoom : zoom;
        String name = YamlAsdfTree.getName(w, givenName != null ? givenName : zoomName(zoom, map.getInvert()), map);
        int nin = map.getNin();
        if (nin == 0) {
            throw badAxes("ZoomMap", -1);
        } else if (nin == 1) {
            return YamlAsdfLeaf.scale(w, factor, inverse, name);
        } else {
            String[] names = levelNames(nin, name);
            if (names[1] == null) {
                Arrays.fill(names, 1, nin, zoomName(factor, false));
            }
            return levels(w, names, 0, (i, own) -> YamlAsdfLeaf.scale(w, factor, null, own), inverse);
        }
    }

    // C: yamlchan.c WriteShiftMap.
    private static KeyMap shiftMap(YamlAsdfWriter w, ShiftMap map, Object inverse, String givenName) {
        double[] shifts = map.getShifts();
        String name = YamlAsdfTree.getName(w, givenName, map);
        if (shifts.length == 0) {
            throw badAxes("ShiftMap", -1);
        } else if (shifts.length == 1) {
            return YamlAsdfLeaf.shift(w, shifts[0], inverse, name);
        } else {
            Level level = (i, own) -> YamlAsdfLeaf.shift(w, shifts[i], null, own);
            return levels(w, levelNames(shifts.length, name), 0, level, inverse);
        }
    }

    /** A {@code scale} and a {@code shift} for one axis, an {@code affine} for two, and otherwise a chain of those. */
    // C: yamlchan.c WriteWinMap.
    private static KeyMap winMap(YamlAsdfWriter w, WinMap map, Object inverse, String givenName) {
        double[][] terms = map.winTerms();
        String name = YamlAsdfTree.getName(w, givenName, map);
        int nin = map.getNin();
        if (nin == 0) {
            throw badAxes("WinMap", -2);
        } else if (nin <= 2) {
            return winMapAxes(w, terms, 0, inverse, name);
        } else {
            // The scale and shift of a last axis alone are Mappings of their own.
            Level level = (i, own) -> winMapAxes(w, terms, 2 * i, null, own);
            return levels(w, levelNames(nin / 2 + nin % 2, name), nin % 2, level, inverse);
        }
    }

    /** The transform of the axis {@code first} of a WinMap, from 0, and the one after it, if there is one. */
    private static KeyMap winMapAxes(YamlAsdfWriter w, double[][] terms, int first, Object inverse, String name) {
        double[] shifts = Arrays.copyOfRange(terms[0], first, Math.min(first + 2, terms[0].length));
        double[] scales = Arrays.copyOfRange(terms[1], first, Math.min(first + 2, terms[1].length));
        if (shifts.length == 1) {
            return YamlAsdfLeaf.compose(
                    w,
                    new YamlAsdfWriter.MapRef(new ZoomMap(1, scales[0])),
                    new YamlAsdfWriter.MapRef(new ShiftMap(shifts)),
                    inverse,
                    name);
        }
        return YamlAsdfLeaf.affine(w, 2, new double[] {scales[0], 0.0, 0.0, scales[1]}, shifts, inverse, name);
    }

    // ------------------------------------------------------------------
    // Matrices, permutations and polynomials
    // ------------------------------------------------------------------

    /** Whether a matrix has a bad element. */
    private static boolean hasBad(double[] matrix) {
        return Arrays.stream(matrix).anyMatch(v -> v == AstObject.AST__BAD);
    }

    /**
     * An {@code affine}, if the MatrixMap has two inputs and two outputs, and a matrix in the direction it
     * is applied that is not the lost inverse of one with a zero on its diagonal.
     */
    // C: yamlchan.c WriteMatrixMap and LostInverse.
    private static KeyMap matrixMap(YamlAsdfWriter w, MatrixMap map, Object inverse, String name) {
        if (map.getNin() != 2 || map.getNout() != 2) {
            return null;
        }
        double[] forward = map.mtrGet(true, true, new int[1]);
        if (forward == null || lostInverse(map)) {
            return null;
        }
        return YamlAsdfLeaf.affine(w, 2, forward, new double[2], inverse, YamlAsdfTree.getName(w, name, map));
    }

    /**
     * Whether the matrix a MatrixMap applies has bad elements that stand for the reciprocals of zeros in
     * the matrix it applies the other way.
     */
    // C: yamlchan.c LostInverse.
    static boolean lostInverse(MatrixMap map) {
        double[] forward = map.mtrGet(true, true, new int[1]);
        double[] back = map.mtrGet(false, true, new int[1]);
        return forward != null && back != null && hasBad(forward) && !hasBad(back);
    }

    /** What feeds each output of a PermMap: an input, from 0, or if that is negative a constant. */
    private static final class PermOutputs {
        final int[] inputs;
        final double[] constants;

        // C: the reading of what PermOutputs gives in yamlchan.c WritePermMap.
        PermOutputs(PermMap map) {
            int[] perm = YamlAsdfPatterns.permOutputs(map, map.getInvert());
            inputs = new int[perm.length];
            constants = new double[perm.length];
            for (int i = 0; i < perm.length; i++) {
                boolean fed = perm[i] >= 0 && perm[i] < map.getNin();
                inputs[i] = fed ? perm[i] : -1;
                constants[i] = perm[i] < 0 ? map.constantFor(perm[i]) : AstObject.AST__BAD;
            }
        }

        /** The input that feeds each output, 0 for one that is a constant. */
        int[] mapping() {
            return Arrays.stream(inputs).map(i -> Math.max(i, 0)).toArray();
        }

        boolean isConstant(int iout) {
            return inputs[iout] < 0;
        }
    }

    /**
     * A {@code remap_axes}; or a {@code constant} for one constant output of one or two inputs; or, if
     * other outputs are constant, a {@code remap_axes} and then a {@code concatenate} of a {@code
     * constant} for each of those and an {@code identity} for each run of the others.
     *
     * <p>Its custom inverse, unless it is to have none, is the PermMap inverted.
     */
    // C: yamlchan.c WritePermMap.
    private static KeyMap permMap(
            YamlAsdfWriter w, PermMap map, YamlAsdfWriter.Proxy proxy, Object givenInverse, String givenName) {
        Object inverse = givenInverse;
        if (inverse == null && proxy == YamlAsdfWriter.Proxy.UNSET) {
            inverse = inverted(map);
        }
        int nin = map.getNin();
        PermOutputs outputs = new PermOutputs(map);
        int nout = outputs.inputs.length;
        boolean anyConstant = Arrays.stream(outputs.inputs).anyMatch(i -> i < 0);
        String name = YamlAsdfTree.getName(w, givenName, map);
        if (!anyConstant) {
            return YamlAsdfLeaf.remapAxes(w, nin, outputs.mapping(), inverse, name);
        } else if (nout == 1 && (nin == 1 || nin == 2)) {
            return YamlAsdfLeaf.constant(w, nin, outputs.constants[0], inverse, name);
        } else if (nin == 0) {
            return null;
        } else {
            KeyMap remap = YamlAsdfLeaf.remapAxes(w, nin, outputs.mapping(), null, null);
            return YamlAsdfLeaf.compose(w, remap, permRuns(w, outputs), inverse, name);
        }
    }

    /** The {@code concatenate} of the constant outputs of a PermMap and the runs of the others. */
    private static KeyMap permRuns(YamlAsdfWriter w, PermOutputs outputs) {
        int nout = outputs.inputs.length;
        List<KeyMap> runs = new ArrayList<>();
        int i = 0;
        while (i < nout) {
            if (outputs.isConstant(i)) {
                runs.add(YamlAsdfLeaf.constant(w, 1, outputs.constants[i], null, null));
                i++;
            } else {
                int start = i;
                while (i < nout && !outputs.isConstant(i)) {
                    i++;
                }
                runs.add(YamlAsdfLeaf.identity(w, i - start, null, null));
            }
        }
        // Each run after the first is a level deeper.
        w.checkNesting(runs.size());
        KeyMap all = runs.get(0);
        for (KeyMap run : runs.subList(1, runs.size())) {
            all = YamlAsdfLeaf.concatenate(w, all, run, null, null);
        }
        return all;
    }

    /** {@code map} inverted, as the custom inverse of its own transform, and so with none itself. */
    private static YamlAsdfWriter.MapRef inverted(Mapping map) {
        Mapping copy = (Mapping) map.copy();
        copy.invert();
        return new YamlAsdfWriter.MapRef(copy, YamlAsdfWriter.Proxy.NO_INV);
    }

    /**
     * A {@code polynomial}, or for two outputs a {@code remap_axes} that repeats the inputs and then a
     * {@code concatenate} of a {@code polynomial} for each.
     *
     * <p>Its custom inverse, unless it is to have none, is the PolyMap inverted, if its inverse is defined
     * by polynomials. A PolyMap of more than two inputs or outputs, or with no coefficients for an output,
     * cannot be held.
     */
    // C: yamlchan.c WritePolyMap.
    private static KeyMap polyMap(
            YamlAsdfWriter w, PolyMap map, YamlAsdfWriter.Proxy proxy, Object givenInverse, String givenName) {
        int nin = map.getNin();
        int nout = map.getNout();
        if (nin > 2 || nout > 2) {
            return null;
        }
        Object inverse = givenInverse;
        if (inverse == null && proxy == YamlAsdfWriter.Proxy.UNSET && map.getTranInverse() && !map.getIterInverse()) {
            inverse = inverted(map);
        }
        double[][] domain = map instanceof ChebyMap ? ((ChebyMap) map).chebyDomain(true) : null;
        double[] coeffs = map.polyCoeffs(true);
        if (coeffs.length == 0) {
            return null;
        }
        String name = YamlAsdfTree.getName(w, givenName, map);
        if (nout == 1) {
            return YamlAsdfLeaf.polynomial(w, nin, 0, coeffs, domain, inverse, name);
        }
        KeyMap first = YamlAsdfLeaf.polynomial(w, nin, 0, coeffs, domain, null, null);
        KeyMap second = first == null ? null : YamlAsdfLeaf.polynomial(w, nin, 1, coeffs, domain, null, null);
        if (second == null) {
            return null;
        }
        int[] repeat = nin == 1 ? new int[] {0, 0} : new int[] {0, 1, 0, 1};
        return YamlAsdfLeaf.compose(
                w,
                YamlAsdfLeaf.remapAxes(w, nin, repeat, null, null),
                YamlAsdfLeaf.concatenate(w, first, second, null, null),
                inverse,
                name);
    }

    // ------------------------------------------------------------------
    // Mappings of angles
    // ------------------------------------------------------------------

    /**
     * The projection of a WcsMap, if ASDF has one of its type, between scalings of the radians beside it.
     * If the longitude and latitude are not its only axes, in that order, it goes between permutations
     * that move them there and back, and beside an {@code identity} of the other axes.
     */
    // C: yamlchan.c WriteWcsMap.
    private static KeyMap wcsMap(YamlAsdfWriter w, WcsMap map, Object inverse, String givenName) {
        if (YamlAsdfLeaf.projection(map.getWcsType()) == null) {
            return null;
        }
        int nax = map.getNin();
        String name = YamlAsdfTree.getName(w, givenName, map);
        if (nax == 2 && map.getWcsAxis(1) == 1) {
            KeyMap ret = YamlAsdfLeaf.projection(w, map, inverse, name);
            return ret == null ? null : inRadians(w, ret, nax);
        }
        KeyMap proj = YamlAsdfLeaf.projection(w, map, null, null);
        if (nax > 2) {
            YamlAsdfWriter.MapRef others = new YamlAsdfWriter.MapRef(new UnitMap(nax - 2));
            proj = YamlAsdfLeaf.concatenate(w, proj, others, null, null);
        }
        int[] outperm = new int[nax];
        int[] inperm = new int[nax];
        int next = 2;
        for (int iin = 1; iin <= nax; iin++) {
            int iout;
            if (iin == map.getWcsAxis(1)) {
                iout = 0;
            } else if (iin == map.getWcsAxis(2)) {
                iout = 1;
            } else {
                iout = next++;
            }
            outperm[iout] = iin;
            inperm[iin - 1] = iout + 1;
        }
        PermMap perm = new PermMap(nax, inperm, nax, outperm, null);
        KeyMap moved = YamlAsdfLeaf.compose(w, new YamlAsdfWriter.MapRef(perm), proj, null, null);
        perm.invert();
        KeyMap ret = YamlAsdfLeaf.compose(w, moved, new YamlAsdfWriter.MapRef(perm), inverse, name);
        return ret == null ? null : inRadians(w, ret, nax);
    }

    /**
     * A {@code spherical_cartesian}, and a scaling on the side of the angles. A SphMap gives spherical
     * coordinates, and an inverted one takes them.
     */
    // C: yamlchan.c WriteSphMap.
    private static KeyMap sphMap(YamlAsdfWriter w, SphMap map, Object inverse, String name) {
        boolean toCartesian = map.getInvert();
        KeyMap ret = YamlAsdfLeaf.sphericalCartesian(w, toCartesian, inverse, YamlAsdfTree.getName(w, name, map));
        return addR2D(w, ret, toCartesian, toCartesian, 2);
    }

    /** {@code km}, a transform of degrees, between scalings of the radians beside it. */
    private static KeyMap inRadians(YamlAsdfWriter w, KeyMap km, int naxes) {
        return addR2D(w, addR2D(w, km, true, true, naxes), false, false, naxes);
    }

    /**
     * {@code km} with a scaling of {@code naxes} axes before it or after it.
     *
     * @param toDegrees whether the scaling is from radians to degrees, rather than back
     * @param before whether it is applied before {@code km}
     * @throws AstException with status {@code AST__OBJIN} if {@code km} is null
     */
    // C: yamlchan.c AddR2D.
    static KeyMap addR2D(YamlAsdfWriter w, KeyMap km, boolean toDegrees, boolean before, int naxes) {
        if (km == null) {
            // What astIsAObject reports for a null pointer.
            throw Ast.err(
                    AstException.AST__OBJIN,
                    "astIsAObject(<NULL>): Invalid Object pointer given (points at address 0x0).");
        }
        ZoomMap zoom = new ZoomMap(naxes, toDegrees ? YamlAsdfReader.DR2D : YamlAsdfReader.DD2R);
        String name = toDegrees ? YamlAsdfLeaf.DR2D_NAME : YamlAsdfLeaf.DD2R_NAME;
        if (w.preserveName) {
            zoom.setIdent(name);
        } else {
            zoom.setID(name);
        }
        YamlAsdfWriter.MapRef scaling = new YamlAsdfWriter.MapRef(zoom);
        return before
                ? YamlAsdfLeaf.compose(w, scaling, km, null, null)
                : YamlAsdfLeaf.compose(w, km, scaling, null, null);
    }
}
