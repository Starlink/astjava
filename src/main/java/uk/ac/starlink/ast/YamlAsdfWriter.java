package uk.ac.starlink.ast;

/**
 * One write of an ASDF document: the state its writers share, and the writing of a Mapping of any class.
 *
 * <p>A writer describes part of an Object as the KeyMap of an ASDF object ({@link YamlAsdfTree}), or
 * gives null for what ASDF cannot hold, so that an Object with any such part writes nothing.
 *
 * <p>Nothing in the Object is changed, though a Mapping may be marked as simplified. What the writers know about a Mapping beyond the Mapping itself
 * goes beside it, as the {@link Proxy} of a {@link MapRef}.
 */
// C: yamlchan.c, whose writers set a Mapping's Proxy attribute, and its Invert for the time it takes
// to write it.
final class YamlAsdfWriter {

    /** What the writers know about a Mapping that is not part of it. */
    enum Proxy {
        /** Nothing. */
        UNSET,
        /** It is written as an inverse, or an operand of a {@code divide}, and has no inverse of its own. */
        NO_INV,
        /** It is a CmpMap that matches no pattern of Mappings that one ASDF transform describes. */
        NOT_ASDF
    }

    /** A Mapping to write, with what the writers know about it. */
    static final class MapRef {
        final Mapping map;
        final Proxy proxy;

        MapRef(Mapping map, Proxy proxy) {
            this.map = map;
            this.proxy = proxy;
        }

        /** {@code map}, of which nothing is known. */
        MapRef(Mapping map) {
            this(map, Proxy.UNSET);
        }
    }

    /** The deepest transforms may nest, counting those of a Mapping that is written as several. */
    // Rust's limit; C's writers recurse without one.
    static final int MAX_YAML_WRITE_NESTING = YamlAsdfReader.MAX_YAML_MAPPING_NESTING + 3;

    /** Whether the name of a transform is the Ident of its Mapping, rather than its ID. */
    final boolean preserveName;

    /** How many Mappings are being written, each inside the last. */
    private int depth;

    YamlAsdfWriter(boolean preserveName) {
        this.preserveName = preserveName;
    }

    /** The error of a fault in the writers themselves. */
    static AstException internal(String what) {
        return Ast.err(AstException.AST__INTER, "astWrite(YamlChan): " + what + " (internal AST programming error).");
    }

    /**
     * The KeyMap of an Object under the key an ASDF document gives it.
     *
     * @return the KeyMap, or null if ASDF cannot hold the Object
     */
    KeyMap tree(AstObject obj) {
        if (obj instanceof FrameSet) {
            return YamlAsdfSteps.writeFrameSet(this, (FrameSet) obj);
        } else if (obj instanceof Frame) {
            return YamlAsdfSteps.writeFrame((Frame) obj);
        } else {
            // An Object that is not a Mapping has no place in ASDF.
            return obj instanceof Mapping ? writeWhole((Mapping) obj) : null;
        }
    }

    /** The key an ASDF document gives an Object of the class of {@code obj}. */
    static String rootKey(AstObject obj) {
        if (obj instanceof FrameSet) {
            return "wcs";
        }
        return obj instanceof Frame ? "frame" : "transform";
    }

    /**
     * The KeyMap of a transform given to a writer: {@code part} itself if it is a KeyMap, and otherwise
     * that of the Mapping of the {@link MapRef} it is, named {@code name} unless that is null.
     */
    KeyMap transform(Object part, String name) {
        if (part instanceof KeyMap) {
            return (KeyMap) part;
        } else if (part instanceof MapRef) {
            return writeMapping((MapRef) part, null, name);
        } else {
            throw internal("a transform is neither a Mapping nor a KeyMap");
        }
    }

    /**
     * The KeyMap of the transform of a Mapping.
     *
     * @param ref the Mapping
     * @param inverse its custom inverse, as for {@link YamlAsdfTree#startTransform}
     * @param name its name, or null for the Mapping's own
     * @return the KeyMap, or null if ASDF cannot hold the Mapping
     * @throws AstException with status {@code AST__YAML} if it is inside too many others
     */
    KeyMap writeMapping(MapRef ref, Object inverse, String name) {
        return writeMappingBelow(0, ref, inverse, name);
    }

    /**
     * The KeyMap that {@link #writeMapping} gives, for a Mapping whose transform is that of the Mapping
     * being written, and so is no deeper.
     */
    KeyMap writeMappingAtSameLevel(MapRef ref, Object inverse, String name) {
        return YamlAsdfMappings.write(this, ref, inverse, name);
    }

    /**
     * The KeyMap that {@link #writeMapping} gives, for a Mapping that {@code levels} transforms made
     * without a call of it hold.
     */
    KeyMap writeMappingBelow(int levels, MapRef ref, Object inverse, String name) {
        checkNesting(levels + 1);
        depth += levels + 1;
        KeyMap ret = YamlAsdfMappings.write(this, ref, inverse, name);
        depth -= levels + 1;
        return ret;
    }

    /**
     * Checks that {@code levels} more transforms may nest inside those being written.
     *
     * @throws AstException with status {@code AST__YAML} if they may not
     */
    void checkNesting(int levels) {
        if (depth + levels > MAX_YAML_WRITE_NESTING) {
            throw nestingError();
        }
    }

    private static AstException nestingError() {
        return Ast.err(
                AstException.AST__YAML,
                "astWrite(YamlChan): Transforms nested more than " + MAX_YAML_WRITE_NESTING
                        + " deep cannot be written.");
    }

    /** The KeyMap of the transform of a Mapping that no other holds. */
    KeyMap writeWhole(Mapping map) {
        if (YamlAsdfReader.nestsBeyond(map, MAX_YAML_WRITE_NESTING)) {
            throw nestingError();
        }
        return writeMapping(new MapRef(map), null, null);
    }

    /**
     * {@code map} as it is applied with its Invert attribute {@code invert}: itself if that is its value,
     * and otherwise a copy, which keeps its ID. The copy of a CmpMap or TranMap holds the same
     * components, which so keep their IDs too, and is made in a time that does not depend on them.
     */
    // C sets the Invert of the Mapping itself for the time it takes to write it.
    static Mapping oriented(Mapping map, boolean invert) {
        if (map.getInvert() == invert) {
            return map;
        }
        boolean compound = map instanceof CmpMap || map instanceof TranMap;
        Mapping copy = (Mapping) (compound ? map.withSameParts() : map.copy());
        copy.setInvert(invert);
        if (!compound && map.testAttrib("id")) {
            copy.setID(map.rawID());
        }
        return copy;
    }
}
