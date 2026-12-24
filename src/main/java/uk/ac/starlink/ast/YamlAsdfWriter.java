package uk.ac.starlink.ast;

/**
 * One write of an ASDF document: the state its writers share, and the writing of a Mapping of any class.
 *
 * <p>A writer describes part of an Object as the KeyMap of an ASDF object ({@link YamlAsdfTree}), or
 * gives null for what ASDF cannot hold, so that an Object with any such part writes nothing.
 *
 * <p>Nothing in the Object is changed. What the writers know about a Mapping beyond the Mapping itself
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

    /** Whether the name of a transform is the Ident of its Mapping, rather than its ID. */
    final boolean preserveName;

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
        return obj instanceof Frame && !(obj instanceof FrameSet) ? YamlAsdfSteps.writeFrame((Frame) obj) : null;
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
     */
    KeyMap writeMapping(MapRef ref, Object inverse, String name) {
        return null;
    }
}
