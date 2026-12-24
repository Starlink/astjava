package uk.ac.starlink.ast;

import java.io.IOException;

/**
 * Writes the tree of KeyMaps that describes an Object as an ASDF document.
 *
 * <p>Each KeyMap is an ASDF object, written as a YAML mapping of its entries in the order of its
 * SortBy, or as a sequence of their values if it has the entry {@link #YAMLSEQ}. Its tag is the entry
 * {@link #YAMLTAG}. An entry of one value is a scalar and one of several a sequence, and the entries
 * whose keys are its own followed by {@link #SEQ_SUFFIX}, {@link #QUOTE_SUFFIX} and {@link #TAG_SUFFIX}
 * say more about how it is written.
 */
// C: yamlchan.c WriteValues (:19019), WriteYamlObject (:19580) and WriteYamlEntry (:19719).
final class YamlAsdfEmitter {

    /** The key of the entry that holds a KeyMap's tag. */
    static final String YAMLTAG = "YAMLTAG";

    /** The key of the entry that marks a KeyMap as a sequence. */
    static final String YAMLSEQ = "YAMLSEQ";

    /** Follows the key of an entry of strings in that of the integer which is not zero if they are quoted. */
    static final String QUOTE_SUFFIX = "_QUOTE";

    /** Follows the key of an entry of strings in that of the tag they are given. */
    static final String TAG_SUFFIX = "_TAG";

    /** Follows the key of an entry of one value in that of the mark that it is a sequence. */
    static final String SEQ_SUFFIX = "_SEQ";

    // C: yamlchan.c ROOT_TAG.
    private static final String ROOT_TAG = "tag:stsci.edu:asdf/core/asdf-1.1.0";

    private YamlAsdfEmitter() {}

    /**
     * Writes a document that holds one object.
     *
     * @param out where to write it
     * @param key the key of the object
     * @param tree the KeyMap of the object
     */
    static void write(YamlEmitter out, String key, KeyMap tree) throws IOException {
        out.startAsdfDocument();
        out.startTaggedMapping(null, ROOT_TAG);
        writeObject(out, key, tree);
        out.endMapping();
        out.endDocument();
    }

    /**
     * {@code tag} after the prefix it lacks: none if it starts {@code tag:}, astropy's if {@code
     * astropy} is true and it starts {@code astropy}, and otherwise STScI's.
     */
    static String fullTag(String tag, boolean astropy) {
        if (tag == null || tag.startsWith("tag:")) {
            return tag;
        }
        return (astropy && tag.startsWith("astropy") ? YamlTree.ASTROPY_TAG : YamlTree.STSCI_TAG) + tag;
    }

    /** Whether an entry says how others are written, and is not written itself. */
    private static boolean isAuxiliary(String key) {
        return YAMLSEQ.equals(key)
                || YAMLTAG.equals(key)
                || key.contains(QUOTE_SUFFIX)
                || key.contains(TAG_SUFFIX)
                || key.contains(SEQ_SUFFIX);
    }

    /** Writes the object {@code km} under {@code key}, or as an element of a sequence if that is null. */
    private static void writeObject(YamlEmitter out, String key, KeyMap km) throws IOException {
        String tag = km.mapGet0C(YAMLTAG);
        boolean isSeq = km.mapHasKey(YAMLSEQ);
        if (isSeq) {
            out.startSequence(key, fullTag(tag, false));
        } else {
            out.startTaggedMapping(key, fullTag(tag, true));
        }
        for (String entry : km.sortedKeys()) {
            if (!isAuxiliary(entry)) {
                writeEntry(out, km, entry, isSeq ? null : entry);
            }
        }
        if (isSeq) {
            out.endSequence();
        } else {
            out.endMapping();
        }
    }

    /** Writes the entry {@code name} of {@code km} under {@code key}, or as an element of a sequence if that is null. */
    private static void writeEntry(YamlEmitter out, KeyMap km, String name, String key) throws IOException {
        int type = km.mapType(name);
        boolean scalar = km.mapLength(name) == 1 && !km.mapHasKey(name + SEQ_SUFFIX);
        switch (type) {
            case KeyMap.AST__DOUBLETYPE:
                if (scalar) {
                    out.number(key, km.mapGet0D(name), false);
                } else {
                    out.numbers(key, km.mapGet1D(name));
                }
                break;
            case KeyMap.AST__INTTYPE:
                if (scalar) {
                    out.number(key, km.mapGet0I(name));
                } else {
                    out.numbers(key, km.mapGet1I(name));
                }
                break;
            case KeyMap.AST__STRINGTYPE:
                writeStrings(out, km, name, key, scalar);
                break;
            case KeyMap.AST__OBJECTTYPE:
                AstObject[] objects = km.mapGet1A(name);
                if (scalar) {
                    writeObject(out, key, keyMap(objects[0], name));
                } else {
                    out.startSequence(key, null);
                    for (AstObject object : objects) {
                        writeObject(out, null, keyMap(object, name));
                    }
                    out.endSequence();
                }
                break;
            default:
                throw internal("Unexpected keymap data type");
        }
    }

    private static void writeStrings(YamlEmitter out, KeyMap km, String name, String key, boolean scalar)
            throws IOException {
        if (key == null) {
            // C takes the length of the missing key; no writer puts a string in a sequence.
            throw internal("a string cannot be written as a sequence element");
        }
        Integer quoted = km.mapGet0I(name + QUOTE_SUFFIX);
        boolean quote = quoted != null && quoted != 0;
        String tag = fullTag(km.mapGet0C(name + TAG_SUFFIX), false);
        if (scalar) {
            out.string(key, km.mapGet0C(name), quote, tag);
        } else {
            out.strings(key, km.mapGet1C(name), quote, tag);
        }
    }

    private static KeyMap keyMap(AstObject object, String name) {
        if (!(object instanceof KeyMap)) {
            // C takes any Object for a KeyMap.
            throw internal("the entry '" + name + "' holds an Object that is not a KeyMap");
        }
        return (KeyMap) object;
    }

    private static AstException internal(String what) {
        return Ast.err(AstException.AST__INTER, "astWrite(YamlChan): " + what + " (internal AST programming error).");
    }
}
