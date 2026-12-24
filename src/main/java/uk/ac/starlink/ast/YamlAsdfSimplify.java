package uk.ac.starlink.ast;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * The simplification of the transform of a GWCS step: the scalings between radians and degrees that the
 * step puts around the transform of its Mapping are cancelled against each other, or absorbed into the
 * transform beside them, and identities are removed.
 *
 * <p>It works on the KeyMaps of the tree alone. A scaling is known by its name, {@code AST__DR2D} or
 * {@code AST__DD2R}, which the writer of a ZoomMap gives to one of either factor. It is a {@code scale},
 * or a {@code concatenate} of two scalings in the same direction, and has no custom inverse, since what
 * has one does something else in its inverse direction. For the same reason an identity with a custom
 * inverse is kept.
 *
 * <p>A KeyMap of the tree is never changed: a transform that is simplified is a new KeyMap, which may
 * share the parts that were not.
 */
// C: yamlchan.c SimplifyAsdf, ExpandAsdf, MergeAsdf, AsdfConversion and AsdfConversionAxes.
final class YamlAsdfSimplify {

    /** The deepest the KeyMaps of a transform may nest once it has been simplified. */
    // Rust's limit; C joins the transforms however many there are.
    static final int MAX_YAML_WRITE_STEP_DEPTH = YamlAsdfWriter.MAX_YAML_WRITE_NESTING + 6;

    private static final String FORWARD_KEY = "forward";
    private static final String INVERSE_KEY = "inverse";
    private static final String NAME_KEY = "name";

    private YamlAsdfSimplify() {}

    private static String tag(KeyMap km, String function) {
        String tag = km.mapGet0C(YamlAsdfEmitter.YAMLTAG);
        if (tag == null) {
            throw YamlAsdfWriter.internal("Supplied ASDF object has no tag in " + function);
        }
        return tag;
    }

    private static KeyMap inverse(KeyMap km) {
        return (KeyMap) km.mapGet0A(INVERSE_KEY);
    }

    /** The two transforms that a {@code compose} or a {@code concatenate} holds. */
    private static KeyMap[] forward(KeyMap km, String type, String function) {
        AstObject[] held = km.mapGet1A(FORWARD_KEY);
        if (held == null || held.length != 2) {
            throw YamlAsdfWriter.internal(
                    "Supplied ASDF " + type + " does not have two forward transforms in " + function);
        }
        return new KeyMap[] {(KeyMap) held[0], (KeyMap) held[1]};
    }

    /** How deeply KeyMaps nest in {@code km}: 1 if it holds no other, and 0 if it is null. */
    static int depth(KeyMap km) {
        int depth = 0;
        List<KeyMap> level = new ArrayList<>();
        if (km != null) {
            level.add(km);
        }
        while (!level.isEmpty()) {
            depth++;
            List<KeyMap> next = new ArrayList<>();
            for (KeyMap held : level) {
                for (int i = 0; i < held.mapSize(); i++) {
                    String key = held.mapKey(i);
                    if (held.mapType(key) == KeyMap.AST__OBJECTTYPE) {
                        for (AstObject obj : held.mapGet1A(key)) {
                            next.add((KeyMap) obj);
                        }
                    }
                }
            }
            level = next;
        }
        return depth;
    }

    private static void checkDepth(int depth) {
        if (depth > MAX_YAML_WRITE_STEP_DEPTH) {
            throw Ast.err(
                    AstException.AST__YAML,
                    "astWrite(YamlChan): A step whose transform nests more than " + MAX_YAML_WRITE_STEP_DEPTH
                            + " deep when simplified cannot be written.");
        }
    }

    /** The {@code concatenate} of two transforms, checked not to be too deep. */
    private static KeyMap concatenate(YamlAsdfWriter w, KeyMap km0, KeyMap km1, KeyMap inverse, String name) {
        checkDepth(1 + Math.max(depth(inverse), Math.max(depth(km0), depth(km1))));
        return YamlAsdfLeaf.concatenate(w, km0, km1, inverse, name);
    }

    /**
     * {@code km} simplified, or {@code km} itself if nothing in it can be.
     *
     * @throws AstException with status {@code AST__YAML} if the result would nest too deeply
     */
    // C: yamlchan.c SimplifyAsdf.
    static KeyMap simplify(YamlAsdfWriter w, KeyMap km) {
        String tag = tag(km, "SimplifyAsdf");
        if (tag.contains("/concatenate")) {
            return simplifyConcatenate(w, km);
        } else if (tag.contains("/compose")) {
            return simplifyCompose(w, km);
        } else {
            return km;
        }
    }

    @SuppressWarnings({"ReferenceEquality", "PMD.CompareObjectsWithEquals"}) // Itself means unchanged.
    private static boolean changed(KeyMap before, KeyMap after) {
        return before != after;
    }

    private static KeyMap simplifyConcatenate(YamlAsdfWriter w, KeyMap km) {
        KeyMap inverse = inverse(km);
        KeyMap newInverse = inverse == null ? null : simplify(w, inverse);
        KeyMap[] forward = forward(km, "concatenate", "SimplifyAsdf");
        KeyMap new0 = simplify(w, forward[0]);
        KeyMap new1 = simplify(w, forward[1]);
        return changed(inverse, newInverse) || changed(forward[0], new0) || changed(forward[1], new1)
                ? concatenate(w, new0, new1, newInverse, km.mapGet0C(NAME_KEY))
                : km;
    }

    /**
     * The transforms that a {@code compose} applies in series. One inside it is expanded too unless it
     * has a custom inverse.
     */
    // C: yamlchan.c ExpandAsdf.
    private static List<KeyMap> expand(KeyMap compose) {
        List<KeyMap> list = new ArrayList<>();
        Deque<KeyMap> pending = new ArrayDeque<>();
        KeyMap[] held = forward(compose, "compose", "ExpandAsdf");
        pending.push(held[1]);
        pending.push(held[0]);
        while (!pending.isEmpty()) {
            KeyMap km = pending.pop();
            if (tag(km, "ExpandAsdf").contains("/compose") && !km.mapHasKey(INVERSE_KEY)) {
                held = forward(km, "compose", "ExpandAsdf");
                pending.push(held[1]);
                pending.push(held[0]);
            } else {
                list.add(km);
            }
        }
        return list;
    }

    /** 1 if {@code km} is a scaling from radians to degrees, -1 if it is one from degrees to radians, or 0. */
    // C: yamlchan.c AsdfConversion.
    private static int conversion(KeyMap km) {
        String name = km.mapGet0C(NAME_KEY);
        int result = 0;
        if (!km.mapHasKey(INVERSE_KEY)) {
            if (YamlAsdfLeaf.DR2D_NAME.equals(name)) {
                result = 1;
            } else if (YamlAsdfLeaf.DD2R_NAME.equals(name)) {
                result = -1;
            }
        }
        if (result == 0) {
            return 0;
        }
        String tag = tag(km, "AsdfConversion");
        if (tag.contains("/concatenate-")) {
            KeyMap[] held = forward(km, "concatenate", "AsdfConversion");
            return conversion(held[0]) == result && conversion(held[1]) == result ? result : 0;
        }
        return tag.contains("/scale-") ? result : 0;
    }

    /** The number of axes of an {@code identity}, or of a {@code scale} or a {@code concatenate} of them, or 0. */
    // C: yamlchan.c AsdfConversionAxes.
    private static int axes(KeyMap km) {
        String tag = tag(km, "AsdfConversionAxes");
        if (tag.contains("/identity")) {
            Integer ndim = km.mapGet0I("n_dims");
            return ndim == null ? 0 : ndim;
        } else if (tag.contains("/scale")) {
            return 1;
        } else if (tag.contains("/concatenate")) {
            KeyMap[] held = forward(km, "concatenate", "AsdfConversionAxes");
            int n0 = axes(held[0]);
            int n1 = axes(held[1]);
            return n0 == 0 || n1 == 0 ? 0 : n0 + n1;
        } else {
            return 0;
        }
    }

    // C: the compose branch of yamlchan.c SimplifyAsdf.
    private static KeyMap simplifyCompose(YamlAsdfWriter w, KeyMap km) {
        KeyMap inverse = inverse(km);
        KeyMap newInverse = inverse == null ? null : simplify(w, inverse);
        boolean changed = changed(inverse, newInverse);

        // Each is simplified alone, and the identities are left out.
        int naxes = 0;
        List<KeyMap> list = new ArrayList<>();
        for (KeyMap part : expand(km)) {
            KeyMap simplified = simplify(w, part);
            changed |= changed(part, simplified);
            if (tag(simplified, "SimplifyAsdf").contains("identity") && !simplified.mapHasKey(INVERSE_KEY)) {
                naxes = naxes == 0 ? axes(simplified) : naxes;
                changed = true;
            } else {
                list.add(simplified);
            }
        }

        // Each scaling cancels one in the other direction that was just before it.
        int left = 0;
        int last = 0;
        List<KeyMap> kept = new ArrayList<>();
        for (KeyMap part : list) {
            int r2d = conversion(part);
            if (r2d != 0 && last == -r2d) {
                naxes = naxes == 0 ? axes(part) : naxes;
                kept.remove(kept.size() - 1);
                left--;
                changed = true;
                // What was before the two is not beside what comes next for this purpose, as in C.
                last = 0;
            } else {
                kept.add(part);
                left += r2d == 0 ? 0 : 1;
                last = r2d;
            }
        }

        changed |= left > 0 && mergeScalings(w, kept, left);
        return changed ? joined(w, km, kept, newInverse, naxes) : km;
    }

    /**
     * Merges each scaling in {@code list} into the transform before it, or if that cannot take it the one
     * after it.
     *
     * @param nscale the number of scalings
     * @return whether any was merged
     */
    private static boolean mergeScalings(YamlAsdfWriter w, List<KeyMap> list, int nscale) {
        KeyMap[] slots = list.toArray(new KeyMap[0]);
        int left = nscale;
        for (int i = 0; i < slots.length && left > 0; i++) {
            int r2d = conversion(slots[i]);
            if (r2d != 0) {
                // A transform merged into the one after it leaves an empty slot, which takes nothing.
                KeyMap merged = i > 0 && slots[i - 1] != null ? merge(w, slots[i - 1], r2d == 1, false) : null;
                int into = i - 1;
                if (merged == null && i + 1 < slots.length) {
                    merged = merge(w, slots[i + 1], r2d == 1, true);
                    into = i + 1;
                }
                if (merged != null) {
                    slots[i] = null;
                    slots[into] = merged;
                    left--;
                }
            }
        }
        if (left == nscale) {
            return false;
        }
        list.clear();
        for (KeyMap slot : slots) {
            if (slot != null) {
                list.add(slot);
            }
        }
        return true;
    }

    /**
     * The transforms of {@code list} in series, with the name of {@code km} and the custom inverse {@code
     * inverse}: an identity of {@code naxes} axes if there are none.
     */
    private static KeyMap joined(YamlAsdfWriter w, KeyMap km, List<KeyMap> list, KeyMap inverse, int naxes) {
        String name = km.mapGet0C(NAME_KEY);
        int n = list.size();
        if (n == 0) {
            if (naxes <= 0) {
                throw YamlAsdfWriter.internal("Cannot find the number of axes of a compose that simplifies to an "
                        + "identity in SimplifyAsdf");
            }
            return YamlAsdfLeaf.identity(w, naxes, inverse, name);
        }
        // Each transform after the first adds a level above those before it.
        int depth = inverse == null ? 0 : 1 + depth(inverse);
        for (int i = 0; i < n; i++) {
            depth = Math.max(depth, depth(list.get(i)) + n - Math.max(i, 1));
        }
        checkDepth(depth);
        KeyMap result = list.get(0);
        if (n == 1 && (name != null || inverse != null)) {
            result = (KeyMap) result.copy();
            if (name != null) {
                YamlAsdfTree.store0C(result, NAME_KEY, false, name, null);
            }
            if (inverse != null) {
                result.mapPut0A(INVERSE_KEY, inverse, null);
            }
        }
        for (int i = 1; i < n; i++) {
            boolean last = i == n - 1;
            result = YamlAsdfLeaf.compose(w, result, list.get(i), last ? inverse : null, last ? name : null);
        }
        return result;
    }

    /**
     * A transform with a scaling merged into it, or null if it cannot take one. A {@code scale} takes it
     * into its factor, an {@code affine} into its matrix, and its translation if the scaling comes after
     * it, and a {@code concatenate} into both its transforms. A custom inverse must take the opposite
     * scaling on its other side.
     *
     * @param toDegrees whether the scaling is from radians to degrees, rather than back
     * @param before whether the scaling comes before the transform
     */
    // C: yamlchan.c MergeAsdf.
    private static KeyMap merge(YamlAsdfWriter w, KeyMap km, boolean toDegrees, boolean before) {
        String tag = tag(km, "MergeAsdf");
        boolean isConcatenate = tag.contains("/concatenate");
        boolean isScale = tag.contains("/scale");
        if (!isConcatenate && !isScale && !tag.contains("/affine")) {
            return null;
        }
        KeyMap inverse = inverse(km);
        KeyMap newInverse = inverse == null ? null : merge(w, inverse, !toDegrees, !before);
        if (inverse != null && newInverse == null) {
            return null;
        }
        if (isConcatenate) {
            KeyMap[] forward = forward(km, "concatenate", "MergeAsdf");
            KeyMap new0 = merge(w, forward[0], toDegrees, before);
            KeyMap new1 = merge(w, forward[1], toDegrees, before);
            return new0 == null || new1 == null ? null : concatenate(w, new0, new1, newInverse, km.mapGet0C(NAME_KEY));
        }
        double factor = toDegrees ? YamlAsdfReader.DR2D : YamlAsdfReader.DD2R;
        KeyMap ret = (KeyMap) km.copy();
        if (isScale) {
            ret.mapPut0D("factor", ret.mapGet0D("factor") * factor, null);
        } else {
            if (!before) {
                scaleValues((KeyMap) ret.mapGet0A("translation"), "data", factor);
            }
            KeyMap rows = (KeyMap) ((KeyMap) ret.mapGet0A("matrix")).mapGet0A("data");
            for (int irow = 0; rows.mapHasKey("data_" + irow); irow++) {
                scaleValues(rows, "data_" + irow, factor);
            }
        }
        if (newInverse != null) {
            ret.mapPut0A(INVERSE_KEY, newInverse, null);
        }
        return ret;
    }

    private static void scaleValues(KeyMap km, String key, double factor) {
        double[] values = km.mapGet1D(key);
        for (int i = 0; i < values.length; i++) {
            values[i] *= factor;
        }
        km.mapPut1D(key, values, null);
    }
}
