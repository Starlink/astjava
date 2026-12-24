package uk.ac.starlink.ast;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.IdentityHashMap;

/**
 * One read of an ASDF document: the state its readers share, the limits on what they build, and the
 * reading of a transform of any class.
 *
 * <p>C's readers carry on after an error, with calls that do nothing, and so follow it with the
 * context messages of the readers it passes through on its way out. Here an error is an exception,
 * and each reader it passes through adds the same context.
 */
// C: yamlchan.c ReadTransform and ReadIdentity. The limits are Rust's (yamlchan/asdf/mod.rs); C builds
// and simplifies whatever a document describes.
final class YamlAsdfReader {

    /** The deepest Mappings may nest in a Mapping that is read, so that a FrameSet of them can be written. */
    static final int MAX_YAML_MAPPING_NESTING = NativeStream.MAX_NATIVE_NESTING - 1;

    /** The most Mappings that hold no other a Mapping that is read may combine. */
    static final int MAX_YAML_MAPPINGS = NativeStream.MAX_NATIVE_NESTING - 1;

    /** The most values that the simplifications of one read may count, as {@link #simplifying} does. */
    static final int MAX_YAML_SIMPLIFIED_VALUES = 20_000;

    /** The most axes that a frame's own number of axes, or the transform beside it, may give it. */
    static final int MAX_YAML_FRAME_AXES = 10_000;

    /** Degrees to radians. */
    // C: AST__DD2R.
    static final double DD2R = Math.PI / 180.0;

    /** Radians to degrees. */
    // C: AST__DR2D.
    static final double DR2D = 180.0 / Math.PI;

    /** Whether the name of a transform becomes the Ident of its Mapping, rather than its ID. */
    final boolean preserveName;

    /** What the simplifications of this read have counted so far. */
    private int simplified;

    YamlAsdfReader(boolean preserveName) {
        this.preserveName = preserveName;
    }

    /** The error {@code text} of a read, with the status {@code status}. */
    static AstException error(int status, String text) {
        return Ast.err(status, "astRead(YamlChan): " + text);
    }

    /** {@code e} with the context C adds to an error in reading an object of the ASDF class {@code cls}. */
    static AstException inContext(AstException e, String cls) {
        return Ast.withContext(e, "Error occurred when reading an ASDF '" + cls + "' object.");
    }

    /** The product of a reader that may fail. */
    @FunctionalInterface
    interface Reading<T> {
        T get();
    }

    /** What {@code reading} gives, its error with the context of {@link #inContext}. */
    static <T> T inContext(String cls, Reading<T> reading) {
        try {
            return reading.get();
        } catch (AstException e) {
            throw inContext(e, cls);
        }
    }

    /** {@code first} followed by {@code second}. */
    static CmpMap series(Mapping first, Mapping second) {
        return new CmpMap(first, second, true);
    }

    /**
     * Counts a simplification of {@code map}, which {@code km} describes, before it is made: every value
     * of {@code km}, and every input and output of each Mapping in {@code map} that holds no other.
     *
     * @throws AstException with status {@code AST__YAML} if the read's simplifications count too many
     */
    void simplifying(KeyMap km, Mapping map) {
        long count = checkSimplifiable(km);
        Walk walk = new Walk(map);
        while (walk.next()) {
            count += walk.leaf ? (long) walk.map.getNin() + walk.map.getNout() : 0;
        }
        checkCount(count);
        simplified += (int) count;
    }

    /**
     * Refuses the transform {@code km} if its values alone are more than its simplification may count,
     * before the Mapping to simplify is made, and gives their number.
     *
     * @throws AstException with status {@code AST__YAML} if they are too many
     */
    long checkSimplifiable(KeyMap km) {
        long count = YamlTree.countValues(km, MAX_YAML_SIMPLIFIED_VALUES - simplified);
        checkCount(count);
        return count;
    }

    private void checkCount(long count) {
        if (count > MAX_YAML_SIMPLIFIED_VALUES - simplified) {
            throw error(
                    AstException.AST__YAML,
                    "Transforms whose simplifications count more than " + MAX_YAML_SIMPLIFIED_VALUES
                            + " values cannot be read.");
        }
    }

    /**
     * Whether Mappings nest more than {@code limit} deep in {@code map}. A Mapping that others share is
     * gone to again only where it is deeper, so the time does not grow with the number of ways to it.
     */
    static boolean nestsBeyond(Mapping map, int limit) {
        Walk walk = new Walk(map, new IdentityHashMap<>());
        while (walk.next()) {
            if (walk.depth > limit) {
                return true;
            }
        }
        return false;
    }

    /**
     * A walk of the Mappings in a Mapping, which does not recurse: the components of each CmpMap and
     * TranMap, and the Mappings held in the KeyMap of associated data of any, such as the operands a
     * {@code divide} keeps. The readers build no other class that holds a Mapping.
     */
    // A Map would hide that the keys are compared by identity, which Error Prone does not allow.
    @SuppressWarnings("PMD.LooseCoupling")
    private static final class Walk {
        private final Deque<Mapping> maps = new ArrayDeque<>();
        private final Deque<Integer> depths = new ArrayDeque<>();

        /** The Mapping the walk has come to, how deep it is, and whether it has no components. */
        Mapping map;

        int depth;
        boolean leaf;

        /** The depth each Mapping was last gone to at, or null to go to it by every way there is. */
        private final IdentityHashMap<Mapping, Integer> deepest;

        /** A walk that goes to a Mapping by every way there is to it. */
        Walk(Mapping root) {
            this(root, null);
        }

        /** A walk that goes to a Mapping again only where it is deeper than {@code deepest} has it. */
        Walk(Mapping root, IdentityHashMap<Mapping, Integer> deepest) {
            this.deepest = deepest;
            add(root, 1);
        }

        private void add(Mapping m, int at) {
            if (deepest != null) {
                Integer before = deepest.get(m);
                if (before != null && before >= at) {
                    return;
                }
                deepest.put(m, at);
            }
            maps.push(m);
            depths.push(at);
        }

        /** Moves on, and gives whether there was a Mapping to come to. */
        boolean next() {
            if (maps.isEmpty()) {
                return false;
            }
            map = maps.pop();
            depth = depths.pop();
            if (map.hasAssocKeyMap()) {
                KeyMap km = map.assocKeyMap();
                for (String key : km.sortedKeys()) {
                    if (km.mapType(key) == KeyMap.AST__OBJECTTYPE) {
                        for (AstObject held : km.mapGet1A(key)) {
                            if (held instanceof Mapping) {
                                // The KeyMap is a level of its own.
                                add((Mapping) held, depth + 2);
                            }
                        }
                    }
                }
            }
            leaf = false;
            if (map instanceof CmpMap) {
                add(((CmpMap) map).getMap1(), depth + 1);
                add(((CmpMap) map).getMap2(), depth + 1);
            } else if (map instanceof TranMap) {
                add(((TranMap) map).getMap1(), depth + 1);
                add(((TranMap) map).getMap2(), depth + 1);
            } else {
                leaf = true;
            }
            return true;
        }
    }

    /**
     * How a Mapping is put together: how deep its Mappings nest, and how many of them hold no other.
     * Those held in a KeyMap of associated data count, since copying or writing the Mapping visits them.
     */
    static final class Size {

        /** The size of a Mapping that holds no other. */
        static final Size ONE = new Size(1, 1);

        final int depth;
        final int count;

        private Size(int depth, int count) {
            this.depth = depth;
            this.count = count;
        }

        /** The size of {@code map}. */
        static Size of(Mapping map) {
            int depth = 0;
            int count = 0;
            Walk walk = new Walk(map);
            while (walk.next()) {
                depth = Math.max(depth, walk.depth);
                count += walk.leaf ? 1 : 0;
            }
            return new Size(depth, count);
        }

        /** The size of a CmpMap or TranMap of Mappings of the sizes {@code a} and {@code b}, checked. */
        static Size wrap(Size a, Size b) {
            return new Size(Math.max(a.depth, b.depth) + 1, a.count + b.count).checked();
        }

        /** This size with Mappings of the sizes {@code held} in the KeyMap of associated data, checked. */
        Size holding(Size... held) {
            int d = depth;
            int n = count;
            for (Size h : held) {
                d = Math.max(d, h.depth + 2);
                n += h.count;
            }
            return new Size(d, n).checked();
        }

        /**
         * This size, if a read may build a Mapping of it.
         *
         * @throws AstException with status {@code AST__YAML} if it may not
         */
        Size checked() {
            if (depth > MAX_YAML_MAPPING_NESTING) {
                throw error(
                        AstException.AST__YAML,
                        "Mappings nested more than " + MAX_YAML_MAPPING_NESTING + " deep cannot be read.");
            }
            if (count > MAX_YAML_MAPPINGS) {
                throw error(
                        AstException.AST__YAML,
                        "A Mapping combining more than " + MAX_YAML_MAPPINGS + " Mappings cannot be read.");
            }
            return this;
        }
    }

    /** A Mapping that a reader has built, with its size. */
    static final class Nested {
        final Mapping map;
        final Size size;

        Nested(Mapping map, Size size) {
            this.map = map;
            this.size = size;
        }

        /** {@code map}, whose size is found from it. */
        static Nested leaf(Mapping map) {
            return new Nested(map, Size.of(map).checked());
        }
    }

    /** The Mapping that the ASDF transform {@code km} describes, named by its {@code name}. */
    // C: yamlchan.c ReadTransform.
    Nested readTransform(KeyMap km) {
        try {
            Nested result = read(km);
            String name = YamlAsdfGet.get0C(km, "name", true, null);
            if (name != null) {
                if (preserveName) {
                    result.map.setIdent(name);
                } else {
                    result.map.setID(name);
                }
            }
            KeyMap inverse = YamlAsdfGet.get0A(km, "inverse", true, "transform");
            return inverse == null ? result : YamlAsdfCompound.withInverse(result, readTransform(inverse));
        } catch (AstException e) {
            throw inContext(e, "transform");
        }
    }

    /** The Mapping that {@code km} describes, without its name or explicit inverse. */
    private Nested read(KeyMap km) {
        YamlAsdfClass.expect(km, "transform", cls -> "Expected KeyMap to hold a transform but got a " + cls);
        String cls = YamlAsdfClass.of(km);
        if (YamlAsdfClass.isA(km, "skyprojection")) {
            return Nested.leaf(YamlAsdfSimple.readSkyProjection(km, true, true));
        }
        // The class has passed the test of a transform, so it has a version and is known in any case.
        String name = CScan.toLower(YamlAsdfClass.baseName(cls));
        switch (name) {
            case "compose":
                return YamlAsdfCompound.readCompose(this, km);
            case "concatenate":
                return YamlAsdfCompound.readConcatenate(this, km);
            case "divide":
                return YamlAsdfCompound.readDivide(this, km);
            case "fix_inputs":
                return YamlAsdfCompound.readFixInputs(this, km);
            default:
                return Nested.leaf(readLeaf(name, cls, km));
        }
    }

    /** The Mapping of a transform that holds no other, of the class {@code cls}, whose name is {@code name}. */
    private Mapping readLeaf(String name, String cls, KeyMap km) {
        switch (name) {
            case "identity":
                return readIdentity(km);
            case "scale":
                return YamlAsdfSimple.readScale(km);
            case "multiplyscale":
                return YamlAsdfSimple.readMultiplyScale(km);
            case "remap_axes":
                return YamlAsdfSimple.readRemapAxes(km);
            case "shift":
                return YamlAsdfSimple.readShift(km);
            case "constant":
                return YamlAsdfSimple.readConstant(km);
            case "affine":
                return YamlAsdfSimple.readAffine(this, km);
            case "rotate2d":
                return YamlAsdfSimple.readRotate2d(km);
            case "rotate_sequence_3d":
                return YamlAsdfSimple.readRotateSequence3d(km);
            case "rotate3d":
                return YamlAsdfSimple.readRotate3d(km);
            case "linear1d":
                return YamlAsdfSimple.readLinear1d(km);
            case "planar2d":
                return YamlAsdfSimple.readPlanar2d(km);
            case "spherical_cartesian":
                return YamlAsdfSimple.readSphericalCartesian(km);
            case "polynomial":
                return YamlAsdfCompound.readPolynomial(this, km);
            case "ortho_polynomial":
                return YamlAsdfCompound.readOrthoPolynomial(this, km);
            case "fitswcs_imaging":
                return YamlAsdfCompound.readFitswcsImaging(this, km);
            default:
                throw error(
                        AstException.AST__BYAML,
                        "The '" + cls + "' class of ASDF transform is not currently supported by AST.");
        }
    }

    // C: yamlchan.c ReadIdentity.
    private static Mapping readIdentity(KeyMap km) {
        return inContext("identity", () -> {
            YamlAsdfClass.expect(km, "identity", cls -> "Expected KeyMap to hold an identity but got a " + cls);
            return new UnitMap(YamlAsdfGet.get0I(km, "n_dims", false, 0));
        });
    }
}
