package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The sequences of Mappings in a CmpMap that one ASDF transform describes: an {@code affine}, a {@code
 * rotate3d} and a {@code divide}.
 *
 * <p>The CmpMap is flattened into the list of Mappings it applies. Each sequence found in the list is
 * replaced by a CmpMap of its Mappings that stands in for it, whose KeyMap of associated data describes
 * the transform, as that of a Mapping read from ASDF does.
 *
 * <p>As in C, a CmpMap that stands in for a sequence among other Mappings is given the Invert of the
 * first of the sequence. What is written for it does not depend on that, since an {@code affine} or
 * {@code rotate3d} is written as described whatever its Invert, and a {@code divide} is found only where
 * the first is not inverted.
 */
// C: yamlchan.c IsAsdfTransform, FindRotate3d, FindAffine, FindDivide, CompactMapList and PermOutputs.
final class YamlAsdfPatterns {

    /** A Mapping of the list, with the Invert the list applies it with, which need not be its own. */
    static final class Element {
        final Mapping map;
        final boolean invert;

        Element(Mapping map, boolean invert) {
            this.map = map;
            this.invert = invert;
        }

        /** The Mapping as the list applies it. */
        Mapping applied() {
            return YamlAsdfWriter.oriented(map, invert);
        }
    }

    /** A test of a run of Mappings of the list. */
    @FunctionalInterface
    interface Matcher {
        /** The Mapping that stands in for {@code run}, or null if it is not a sequence. */
        Mapping match(List<Element> run);
    }

    private YamlAsdfPatterns() {}

    /** The Mappings that {@code map} applies, in series or in parallel as it combines its own two. */
    // astMapList gives a CmpMap that may not be simplified whole. C expands the one being written even so,
    // so that its Ident does not hide the sequences it holds.
    static List<Element> flatten(CmpMap map) {
        boolean[] flags = new boolean[3];
        Mapping[] parts = map.decomposeInto(flags);
        List<Mapping> maps = new ArrayList<>();
        List<Boolean> inverts = new ArrayList<>();
        parts[0].mapList(flags[0], flags[1], maps, inverts);
        parts[1].mapList(flags[0], flags[2], maps, inverts);
        List<Element> list = new ArrayList<>(maps.size());
        for (int i = 0; i < maps.size(); i++) {
            list.add(new Element(maps.get(i), inverts.get(i)));
        }
        return list;
    }

    /**
     * The Mappings that {@code map} applies in series, one standing in for each sequence, so that there is
     * one alone if the CmpMap is a single sequence.
     *
     * @param proxy what is known of {@code map}
     * @return the Mappings, or null if no sequence is found
     */
    // C: yamlchan.c IsAsdfTransform.
    static List<Element> find(CmpMap map, YamlAsdfWriter.Proxy proxy) {
        if (proxy == YamlAsdfWriter.Proxy.NOT_ASDF || !map.isSeries()) {
            return null;
        }
        List<Element> list = flatten(map);
        boolean changed = replaceRuns(list, 3, YamlAsdfPatterns::rotate3D);
        changed |= replaceRuns(list, 2, YamlAsdfPatterns::affine);
        changed |= replaceRuns(list, 4, YamlAsdfPatterns::divide);
        return changed ? list : null;
    }

    /**
     * Replaces each run of {@code width} Mappings that {@code matcher} matches by what it gives, with the
     * Invert of the first of the run, going on after each.
     *
     * @return whether there was one
     */
    // C: the loops of yamlchan.c FindRotate3d and the others, and CompactMapList.
    static boolean replaceRuns(List<Element> list, int width, Matcher matcher) {
        List<Element> result = new ArrayList<>(list.size());
        boolean found = false;
        int i = 0;
        while (i < list.size()) {
            Mapping match = i + width <= list.size() ? matcher.match(list.subList(i, i + width)) : null;
            if (match == null) {
                result.add(list.get(i));
                i++;
            } else {
                result.add(new Element(match, list.get(i).invert));
                found = true;
                i += width;
            }
        }
        if (found) {
            list.clear();
            list.addAll(result);
        }
        return found;
    }

    /** The CmpMap of the Mappings of {@code run}, described by an entry PROXY_TYPE of {@code type}. */
    private static CmpMap standIn(List<Element> run, String type) {
        Mapping joined = run.get(0).applied();
        CmpMap result = null;
        for (Element e : run.subList(1, run.size())) {
            result = CmpMap.transientCmpMap(joined, e.applied(), true);
            joined = result;
        }
        if (result == null) {
            throw YamlAsdfWriter.internal("a sequence of one Mapping");
        }
        result.assocKeyMap().mapPut0C(YamlAsdfCompound.PROXY_TYPE, type, null);
        return result;
    }

    /** An inverted SphMap, a MatrixMap that is a rotation, and a SphMap. */
    // C: yamlchan.c FindRotate3d.
    private static CmpMap rotate3D(List<Element> run) {
        Element first = run.get(0);
        Element middle = run.get(1);
        Element last = run.get(2);
        if (!(first.map instanceof SphMap && middle.map instanceof MatrixMap && last.map instanceof SphMap)
                || !first.invert
                || last.invert) {
            return null;
        }
        double[] angles = ((MatrixMap) middle.applied()).mtrEuler();
        if (angles == null) {
            return null;
        }
        CmpMap result = standIn(run, "rotate3d");
        double[] degrees =
                Arrays.stream(angles).map(a -> a * YamlAsdfReader.DR2D).toArray();
        result.assocKeyMap().mapPut1D("ANGLES", degrees, null);
        return result;
    }

    /** A MatrixMap that has two inputs as it is applied, with a matrix in that direction, and a ShiftMap. */
    // C: yamlchan.c FindAffine.
    private static CmpMap affine(List<Element> run) {
        Element first = run.get(0);
        Element last = run.get(1);
        if (!(first.map instanceof MatrixMap && last.map instanceof ShiftMap) || last.map.getNin() != 2) {
            return null;
        }
        // C counts the inputs before it sets the Invert, and so can take a matrix of another shape.
        MatrixMap matrix = (MatrixMap) first.applied();
        if (matrix.getNin() != 2) {
            return null;
        }
        double[] elements = matrix.mtrGet(true, true, new int[1]);
        if (elements == null || YamlAsdfMappings.lostInverse(matrix)) {
            return null;
        }
        CmpMap result = standIn(run, "affine");
        result.assocKeyMap().mapPut1D("AFFINE_SHIFT", ((ShiftMap) last.applied()).getShifts(), null);
        result.assocKeyMap().mapPut1D("AFFINE_MATRIX", elements, null);
        return result;
    }

    /**
     * The input that feeds each output of a PermMap applied with the Invert {@code invert}, from 0, as it
     * holds them: another number is a constant or a bad value.
     */
    // C: yamlchan.c PermOutputs.
    static int[] permOutputs(PermMap map, boolean invert) {
        PermMap asMade = (PermMap) YamlAsdfWriter.oriented(map, false);
        return invert ? asMade.storedInPerm() : asMade.storedOutPerm();
    }

    /** Whether each output {@code i} of a PermMap is fed by the input {@code feeds[i]}. */
    private static boolean isPerm(Element e, int nin, int... feeds) {
        if (!(e.map instanceof PermMap)) {
            return false;
        }
        int[] perm = permOutputs((PermMap) e.map, e.invert);
        int[] back = permOutputs((PermMap) e.map, !e.invert);
        return back.length == nin && Arrays.equals(perm, feeds);
    }

    /**
     * What a {@code divide} is read as: a PermMap that copies its inputs, the two transforms in parallel,
     * a PermMap that puts each output of the one beside that of the other, and MathMaps that divide each
     * pair.
     */
    // C: yamlchan.c FindDivide.
    private static CmpMap divide(List<Element> run) {
        Element pair = run.get(1);
        Element division = run.get(3);
        if (!(run.get(0).map instanceof PermMap)
                || run.get(0).invert
                || !isParallel(pair.map)
                || !isParallel(division.map)) {
            return null;
        }
        CmpMap both = (CmpMap) pair.applied();
        int nin = both.getNin() / 2;
        int nout = both.getNout() / 2;
        if (both.getNin() != 2 * nin
                || both.getNout() != 2 * nout
                || division.map.getNin() != 2 * nout
                || division.map.getNout() != nout) {
            return null;
        }
        int[] fork = new int[2 * nin];
        for (int i = 0; i < nin; i++) {
            fork[i] = i;
            fork[nin + i] = i;
        }
        int[] interleave = new int[2 * nout];
        for (int i = 0; i < nout; i++) {
            interleave[2 * i] = i;
            interleave[2 * i + 1] = nout + i;
        }
        if (!isPerm(run.get(0), nin, fork) || !isPerm(run.get(2), 2 * nout, interleave)) {
            return null;
        }
        List<Mapping> maps = new ArrayList<>();
        division.map.mapList(false, division.invert, maps, new ArrayList<>());
        Mapping reference = YamlAsdfCompound.division();
        if (maps.size() != nout || !maps.stream().allMatch(m -> m instanceof MathMap && m.astEqual(reference))) {
            return null;
        }
        boolean[] flags = new boolean[3];
        Mapping[] parts = both.decomposeInto(flags);
        CmpMap result = standIn(run, "divide");
        KeyMap km = result.assocKeyMap();
        km.mapPut0A(YamlAsdfCompound.DIVIDE_MAPA, copyWithInvert(parts[0], flags[1]), null);
        km.mapPut0A(YamlAsdfCompound.DIVIDE_MAPB, copyWithInvert(parts[1], flags[2]), null);
        return result;
    }

    private static boolean isParallel(Mapping map) {
        return map instanceof CmpMap && !((CmpMap) map).isSeries();
    }

    /** A copy of {@code map}, which has no ID, with the Invert {@code invert}. */
    private static Mapping copyWithInvert(Mapping map, boolean invert) {
        Mapping copy = (Mapping) map.copy();
        copy.setInvert(invert);
        return copy;
    }

    /**
     * The {@code compose} of the Mappings of {@code list}, each joined to those before it.
     *
     * <p>The Mappings are written in the order, and counted as deep, as if each {@code compose} were that
     * of a CmpMap of those before it and the last.
     */
    // C: yamlchan.c IsAsdfTransform builds the CmpMaps, and WriteCmpMap writes them.
    static KeyMap writeChain(YamlAsdfWriter w, List<Element> list, Object inverse, String name) {
        int n = list.size();
        KeyMap joined = null;
        boolean held = true;
        for (int k = 0; k < n; k++) {
            int levels = k == 0 ? n - 2 : n - 1 - k;
            YamlAsdfWriter.MapRef ref = new YamlAsdfWriter.MapRef(list.get(k).applied());
            KeyMap km = w.writeMappingBelow(levels, ref, null, null);
            boolean last = k == n - 1;
            held &= km != null;
            if (!held) {
                joined = null;
            } else if (k == 0) {
                joined = km;
            } else {
                joined = YamlAsdfLeaf.compose(w, joined, km, last ? inverse : null, last ? name : null);
                held = joined != null;
            }
        }
        return joined;
    }
}
