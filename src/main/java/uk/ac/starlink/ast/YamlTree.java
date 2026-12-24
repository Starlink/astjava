package uk.ac.starlink.ast;

import java.io.IOException;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * The tree of KeyMaps that a read of a {@link YamlChan} builds from the events of a YAML document.
 *
 * <p>The top-level mapping becomes a KeyMap, and so does each mapping in it, held by its parent under
 * the mapping's key. Each is sorted by {@code KeyAgeDown}, so its keys come back in document order,
 * and holds the mapping's tag under {@link #ASDF_CLASS}, or {@link #ANON_TYPE} if it has none.
 *
 * <p>A scalar is stored as a double, an int, a byte ({@code True} and {@code False}) or a string. A
 * number is a double if it has a decimal point or an exponent, or is too large for an int; an
 * {@code e} in a hexadecimal number is a digit. {@code 1e+20}, which YAML 1.1 takes to be a string,
 * is a number. The YAML 1.1 spellings of NaN ({@code .nan}) in a plain scalar are a double that is
 * bad, and those of the infinities ({@code -.inf}) are infinite. A quoted number is a number,
 * although YAML takes it to be a string.
 *
 * <p>The text of a quoted scalar that is the first value of an entry is also kept, in a KeyMap under
 * {@link #SOURCE_TEXT}, keyed by the entry; so is that of a plain decimal integer stored as a double
 * because it is too large for an int.
 *
 * <p>A sequence of numbers or of strings becomes a vector, a sequence of mappings a vector of
 * KeyMaps, and any other sequence a KeyMap of its own. An anchor keeps a copy of the entry it names,
 * and an alias stores a copy of that copy.
 *
 * <p>Reading stops when a mapping tagged as a GWCS {@code wcs} object ends, and what follows it, such
 * as the binary blocks of an ASDF file, is never read.
 */
// C: yamlchan.c ReadValues, ReadYAMLMapping, ReadYAMLItem, ReadYAMLEvent, ReadYAMLSequence,
// ReadYAMLAlias, StoreAnchor, StoreSourceText, ReadSpecialDouble and PutIntoKeyMap, one method each.
// The limits on nesting and on copying are Rust's (yamlchan/tree.rs); C has none.
final class YamlTree {

    /** The deepest the mappings and sequences of a document may nest, counting the top-level mapping. */
    static final int MAX_YAML_NESTING = NativeStream.MAX_NATIVE_NESTING + 1;

    /** The most values that the anchors and aliases of a document may copy. */
    static final int MAX_YAML_COPIED_VALUES = 100_000;

    /** The key under which the KeyMap of a mapping holds the mapping's tag. */
    static final String ASDF_CLASS = "ASDFclass";

    /** The value of {@link #ASDF_CLASS} for a mapping with no tag. */
    static final String ANON_TYPE = "<anonymous>";

    /** The value of {@link #ASDF_CLASS} for a KeyMap that holds a sequence. */
    static final String SEQ_TYPE = "<sequence>";

    /** The key under which the KeyMap of a mapping holds the texts of its scalars that are kept. */
    static final String SOURCE_TEXT = "SOURCE_TEXT";

    /** The key under which a KeyMap being filled holds the key last stored by {@link #putIntoKeyMap}. */
    private static final String PREVIOUS_KEY = "PREVIOUS_KEY";

    private static final String STARLINK_TAG = "tag:starlink.ac.uk:";

    /** The prefix of the tags of astropy's classes. */
    static final String ASTROPY_TAG = "tag:astropy.org:";

    /** The prefix of the tags of the classes of ASDF and GWCS. */
    static final String STSCI_TAG = "tag:stsci.edu:";

    private static final String GWCS_WCS_TAG = "tag:stsci.edu:gwcs/wcs-";

    private final YamlEventReader events;

    /** A copy of the entry each anchor names, keyed by the anchor's name. */
    final KeyMap anchors = new KeyMap();

    /** Whether a mapping tagged as a GWCS {@code wcs} object has ended. */
    private boolean gotWcs;

    /** The encoding the tags read so far show, or null if none has shown one. */
    private YamlChan.Encoding shownEncoding;

    /** The number of mappings and sequences being read. */
    private int depth;

    /**
     * For each KeyMap being filled, the number in the last key {@code id%<n>%} made for each repeated
     * {@code id}. No lower one becomes free, as only an anchor's name is ever removed from such a
     * KeyMap, and it cannot hold a {@code %}.
     */
    // Error Prone (IdentityHashMapUsage) wants the type to show that keys are compared by identity.
    @SuppressWarnings("PMD.LooseCoupling")
    private final IdentityHashMap<KeyMap, Map<String, Integer>> repeats = new IdentityHashMap<>();

    /** The number of values that anchors and aliases have copied. */
    int copiedValues;

    YamlTree(YamlEventReader events) {
        this.events = events;
    }

    /**
     * The encoding that the tags of the document show, or null if none does; after a read that
     * failed, that of the tags read before it did.
     */
    YamlChan.Encoding defaultEncoding() {
        return shownEncoding;
    }

    /**
     * Whether {@code key} is one under which the KeyMap of a mapping holds something other than an
     * entry of the mapping. C also has the keys of the pointers its reader keeps in the KeyMap.
     */
    // C: the keys yamlchan.c GetNextData skips.
    static boolean isBookkeeping(String key) {
        return ASDF_CLASS.equals(key)
                || PREVIOUS_KEY.equals(key)
                || SOURCE_TEXT.equals(key)
                || "PARENT_KM".equals(key)
                || "PARENT_INDEX".equals(key);
    }

    private static AstException error(int status, String text) {
        return Ast.err(status, "astRead(YamlChan): " + text);
    }

    static AstException internal(String text) {
        return error(AstException.AST__INTER, text + " (internal AST programming error).");
    }

    /** The next event, which must be of the kind {@code kind}, called {@code name} in the error. */
    private void expect(YamlEvent.Kind kind, String name) throws IOException {
        if (events.next().kind != kind) {
            throw error(
                    AstException.AST__YAML, "Cannot interpret the supplied YAML text: expected a " + name + " event.");
        }
    }

    /**
     * Reads the document to its end, or to the end of its first GWCS {@code wcs} object, and gives the
     * KeyMap of its top-level mapping.
     *
     * @throws IOException if the source throws it
     * @throws AstException with status {@code AST__YAML} if the text is not a single document whose
     *     top level is a mapping, or a limit is exceeded; {@code AST__LYAML} if it is not YAML; or
     *     {@code AST__BASDF} for an alias to an anchor that names no entry
     */
    KeyMap build() throws IOException {
        expect(YamlEvent.Kind.STREAM_START, "stream-start");
        expect(YamlEvent.Kind.DOCUMENT_START, "document-start");
        expect(YamlEvent.Kind.MAPPING_START, "mapping-start");
        KeyMap result = readMapping();
        if (!gotWcs) {
            expect(YamlEvent.Kind.DOCUMENT_END, "document-end");
            expect(YamlEvent.Kind.STREAM_END, "stream-end");
        }
        return result;
    }

    /** Counts one more mapping or sequence being read. */
    private void enter() {
        if (depth >= MAX_YAML_NESTING) {
            throw nestedTooDeep();
        }
        depth++;
    }

    private static AstException nestedTooDeep() {
        return error(AstException.AST__YAML, "YAML nested more than " + MAX_YAML_NESTING + " deep cannot be read.");
    }

    private static KeyMap sortedKeyMap() {
        KeyMap km = new KeyMap();
        km.setSortBy(KeyMapSort.KEY_AGE_DOWN);
        return km;
    }

    /** The KeyMap of the mapping whose start has been read, which is read to its end. */
    private KeyMap readMapping() throws IOException {
        enter();
        KeyMap result = sortedKeyMap();
        while (!gotWcs) {
            YamlEvent event = events.next();
            if (event.kind == YamlEvent.Kind.MAPPING_END) {
                break;
            }
            if (event.kind != YamlEvent.Kind.SCALAR) {
                throw error(
                        AstException.AST__YAML,
                        "Cannot interpret the supplied YAML text:  unexpected event encountered.");
            }
            readItem(result, event.value);
        }
        result.mapRemove(PREVIOUS_KEY);
        repeats.remove(result);
        depth--;
        return result;
    }

    /** Reads into {@code km} the value of the item {@code id} of a mapping, whose key has been read. */
    private void readItem(KeyMap km, String id) throws IOException {
        YamlEvent event = events.next();
        readEvent(event, km, id);
        if (event.kind == YamlEvent.Kind.SCALAR) {
            storeSourceText(km, event.value, event.quoted);
        }
    }

    /** Whether {@code text} is an optional sign and one or more digits. */
    private static boolean isDecimalInteger(String text) {
        int start = text.startsWith("+") || text.startsWith("-") ? 1 : 0;
        for (int i = start; i < text.length(); i++) {
            if (text.charAt(i) < '0' || text.charAt(i) > '9') {
                return false;
            }
        }
        return text.length() > start;
    }

    /**
     * Keeps {@code text}, that of the scalar whose value has just been stored in {@code km}, if the
     * value is the first of its entry, and the scalar is quoted or is a plain decimal integer stored
     * as a double. A mapping whose own entry under {@link #SOURCE_TEXT} is not a KeyMap keeps none.
     */
    private static void storeSourceText(KeyMap km, String text, boolean quoted) {
        if (!quoted && !isDecimalInteger(text)) {
            return;
        }
        String key = km.mapGet0C(PREVIOUS_KEY);
        if (key == null || (!quoted && km.mapType(key) != KeyMap.AST__DOUBLETYPE) || km.mapLength(key) != 1) {
            return;
        }
        if (!km.mapHasKey(SOURCE_TEXT)) {
            km.mapPut0A(SOURCE_TEXT, new KeyMap(), null);
        }
        if (km.mapType(SOURCE_TEXT) == KeyMap.AST__OBJECTTYPE) {
            KeyMap texts = (KeyMap) km.mapGet0A(SOURCE_TEXT);
            if (!texts.mapHasKey(key)) {
                texts.mapPut0C(key, text, null);
            }
        }
    }

    /**
     * Stores under {@code id} in {@code km} the value that {@code event} starts, reading the rest of
     * it, and records it under the event's anchor if it has one.
     */
    private void readEvent(YamlEvent event, KeyMap km, String id) throws IOException {
        switch (event.kind) {
            case MAPPING_START:
                noteEncoding(event.tag);
                KeyMap value = readMapping();
                value.mapPut0C(ASDF_CLASS, event.tag == null ? ANON_TYPE : event.tag, null);
                putIntoKeyMap(km, id, value);
                if (event.tag != null && event.tag.startsWith(GWCS_WCS_TAG)) {
                    gotWcs = true;
                }
                storeAnchor(event.anchor, km, id);
                break;
            case SCALAR:
                putIntoKeyMap(km, id, scalarValue(event.value, event.quoted));
                storeAnchor(event.anchor, km, id);
                break;
            case SEQUENCE_START:
                readSequence(km, id);
                storeAnchor(event.anchor, km, id);
                break;
            case ALIAS:
                readAlias(event.anchor, km, id);
                break;
            default:
                throw error(
                        AstException.AST__YAML,
                        "Cannot interpret the supplied YAML text: Unexpected item of type '" + event.cName() + "'.");
        }
    }

    /** Records the encoding that the tag of a mapping shows, if any. */
    private void noteEncoding(String tag) {
        if (tag != null) {
            if (tag.contains(STARLINK_TAG)) {
                shownEncoding = YamlChan.Encoding.NATIVE;
            } else if (tag.contains(ASTROPY_TAG) || tag.contains(STSCI_TAG)) {
                shownEncoding = YamlChan.Encoding.ASDF;
            }
        }
    }

    /** The value of a YAML 1.1 spelling of NaN, which is bad, or of an infinity, or null for other text. */
    private static Double specialDouble(String text) {
        if (".nan".equals(text) || ".NaN".equals(text) || ".NAN".equals(text)) {
            return AstObject.AST__BAD;
        }
        boolean signed = text.startsWith("-") || text.startsWith("+");
        String rest = signed ? text.substring(1) : text;
        if (".inf".equals(rest) || ".Inf".equals(rest) || ".INF".equals(rest)) {
            return text.startsWith("-") ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
        }
        return null;
    }

    /** The value of a scalar: a Double, an Integer, a Byte or a String. */
    // C: part of yamlchan.c ReadYAMLEvent.
    private static Object scalarValue(String text, boolean quoted) {
        Double special = quoted ? null : specialDouble(text);
        if (special != null) {
            return special;
        }
        double dval = CScan.chr2Double(text);
        if (dval != AstObject.AST__BAD && !Double.isNaN(dval) && !Double.isInfinite(dval)) {
            boolean hex = text.indexOf('x') >= 0 || text.indexOf('X') >= 0;
            boolean exponent = !hex && (text.indexOf('e') >= 0 || text.indexOf('E') >= 0);
            if (text.indexOf('.') >= 0 || exponent || dval < Integer.MIN_VALUE || dval > Integer.MAX_VALUE) {
                return dval;
            }
            return (int) dval;
        }
        if (AstObject.chrMatch(text, KeyMapConvert.BAD_STRING)) {
            return AstObject.AST__BAD;
        }
        if (AstObject.chrMatch(text, "False")) {
            return (byte) 0;
        }
        if (AstObject.chrMatch(text, "True")) {
            return (byte) 1;
        }
        return text;
    }

    /** The elements of a sequence, and what they have in common. */
    private static final class Sequence {
        /** The elements, each under a key of its own. */
        final KeyMap stage = sortedKeyMap();

        int nval;
        boolean allText = true;
        boolean allNum = true;
        boolean allObj = true;
        boolean allSeq = true;

        /** Clears the flags that the element just stored under {@code key} does not share. */
        void classify(String key) {
            if (stage.mapLength(key) != 1) {
                allNum = false;
                allText = false;
                allObj = false;
                return;
            }
            switch (stage.mapType(key)) {
                case KeyMap.AST__DOUBLETYPE:
                case KeyMap.AST__FLOATTYPE:
                case KeyMap.AST__INTTYPE:
                case KeyMap.AST__SINTTYPE:
                case KeyMap.AST__BYTETYPE:
                    allText = false;
                    allObj = false;
                    allSeq = false;
                    break;
                case KeyMap.AST__STRINGTYPE:
                    allNum = false;
                    allObj = false;
                    allSeq = false;
                    break;
                case KeyMap.AST__OBJECTTYPE:
                    allNum = false;
                    allText = false;
                    String cls = ((KeyMap) stage.mapGet0A(key)).mapGet0C(ASDF_CLASS);
                    if (cls == null) {
                        throw internal("No ASDFclass found in KeyMap");
                    }
                    if (!SEQ_TYPE.equals(cls)) {
                        allSeq = false;
                    }
                    break;
                default:
                    allNum = false;
                    allText = false;
                    allObj = false;
                    allSeq = false;
                    break;
            }
        }
    }

    /**
     * Stores under {@code id} in {@code km} the sequence whose start has been read, which is read to
     * its end.
     *
     * <p>A sequence of single numbers or of single strings becomes a vector, and a sequence of KeyMaps
     * a vector of KeyMaps. A sequence of two or more sequences that are each stored as a KeyMap becomes
     * one KeyMap holding the entries of them all. Any other sequence is a KeyMap with an entry {@code
     * <id>_<i>} for each element, counted from zero. If {@code km} already holds {@code id}, the
     * sequence is appended to that entry as such a KeyMap.
     */
    private void readSequence(KeyMap km, String id) throws IOException {
        enter();
        Sequence seq = new Sequence();
        for (YamlEvent e = events.next(); e.kind != YamlEvent.Kind.SEQUENCE_END; e = events.next()) {
            String key = id + "_" + seq.nval++;
            readEvent(e, seq.stage, key);
            seq.classify(key);
        }
        storeSequence(km, id, seq);
        depth--;
    }

    private static void storeSequence(KeyMap km, String id, Sequence seq) {
        KeyMap stage = seq.stage;
        int type = km.mapType(id);
        if (type != KeyMap.AST__BADTYPE) {
            if (type != KeyMap.AST__OBJECTTYPE) {
                throw internal("The container for the nested YAML sequence named '" + id
                        + "' should be a KeyMap but has type " + type);
            }
            km.mapPutElemA(id, -1, stage);
        } else if (seq.allNum) {
            for (int i = 0; i < seq.nval; i++) {
                km.mapPutElemD(id, -1, stage.mapGet0D(id + "_" + i));
            }
        } else if (seq.allText) {
            for (int i = 0; i < seq.nval; i++) {
                km.mapPutElemC(id, -1, stage.mapGet0C(id + "_" + i));
            }
        } else if (seq.allObj && seq.allSeq && seq.nval > 1) {
            KeyMap merged = new KeyMap();
            for (int i = 0; i < seq.nval; i++) {
                merged.mapCopy((KeyMap) stage.mapGet0A(id + "_" + i));
            }
            km.mapPut0A(id, merged, null);
        } else if (seq.allObj) {
            for (int i = 0; i < seq.nval; i++) {
                km.mapPutElemA(id, -1, stage.mapGet0A(id + "_" + i));
            }
        } else {
            stage.mapPut0C(ASDF_CLASS, SEQ_TYPE, null);
            km.mapPut0A(id, stage, null);
        }
    }

    /** Stores under {@code id} in {@code km} a copy of the entry that {@code anchor} names. */
    private void readAlias(String anchor, KeyMap km, String id) {
        if (!anchors.mapHasKey(anchor)) {
            throw error(AstException.AST__BASDF, "No definition found for YAML anchor '" + anchor + "'.");
        }
        if (depth + countCopy(anchors, anchor) > MAX_YAML_NESTING) {
            throw nestedTooDeep();
        }
        km.mapCopyEntry(anchor, anchors, false);
        km.mapRename(anchor, id);
    }

    /** Records a copy of the entry {@code id} of {@code km} as the value of {@code anchor}, if not null. */
    private void storeAnchor(String anchor, KeyMap km, String id) {
        if (anchor != null) {
            countCopy(km, id);
            anchors.mapCopyEntry(id, km, false);
            anchors.mapRename(id, anchor);
        }
    }

    /**
     * Counts the values of the entry {@code key} of {@code km} as copied, and gives the depth of the
     * deepest KeyMap in the entry.
     *
     * @throws AstException with status {@code AST__YAML} if too many values have been copied
     */
    private int countCopy(KeyMap km, String key) {
        Extent extent = new Extent(MAX_YAML_COPIED_VALUES - copiedValues);
        int deepest = extent.addEntry(km, key);
        if (extent.tooMany()) {
            throw error(
                    AstException.AST__YAML,
                    "YAML anchors and aliases that copy more than " + MAX_YAML_COPIED_VALUES
                            + " values cannot be read.");
        }
        copiedValues += extent.values;
        return deepest;
    }

    /** Counts the values of KeyMaps, however deeply held, until there are more than a limit. */
    private static final class Extent {
        private final int limit;
        int values;

        Extent(int limit) {
            this.limit = limit;
        }

        boolean tooMany() {
            return values > limit;
        }

        /** Adds the entry {@code key} of {@code km}, and gives the depth of the deepest KeyMap in it. */
        int addEntry(KeyMap km, String key) {
            values += km.mapLength(key);
            int deepest = 0;
            if (km.mapType(key) == KeyMap.AST__OBJECTTYPE && !tooMany()) {
                for (AstObject held : km.mapGet1A(key)) {
                    deepest = Math.max(deepest, addKeyMap((KeyMap) held));
                    if (tooMany()) {
                        break;
                    }
                }
            }
            return deepest;
        }

        /** Adds every entry of {@code km} but the texts kept in it, and gives its depth, at least 1. */
        private int addKeyMap(KeyMap km) {
            boolean texts = holdsSourceTexts(km);
            int deepest = 0;
            for (String key : km.sortedKeys()) {
                if (!texts || !SOURCE_TEXT.equals(key)) {
                    deepest = Math.max(deepest, addEntry(km, key));
                }
                if (tooMany()) {
                    break;
                }
            }
            return deepest + 1;
        }
    }

    /** The number of values in {@code km}, however deeply held, or more than {@code limit} if there are more. */
    static int countValues(KeyMap km, int limit) {
        Extent extent = new Extent(limit);
        extent.addKeyMap(km);
        return extent.values;
    }

    /**
     * Whether the entry {@link #SOURCE_TEXT} of {@code km} is texts that {@link #storeSourceText} kept,
     * or has their form: one KeyMap, each of whose entries is one string under a key of {@code km}.
     */
    private static boolean holdsSourceTexts(KeyMap km) {
        if (km.mapType(SOURCE_TEXT) != KeyMap.AST__OBJECTTYPE || km.mapLength(SOURCE_TEXT) != 1) {
            return false;
        }
        KeyMap texts = (KeyMap) km.mapGet0A(SOURCE_TEXT);
        for (String key : texts.sortedKeys()) {
            if (texts.mapType(key) != KeyMap.AST__STRINGTYPE || texts.mapLength(key) != 1 || !km.mapHasKey(key)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether an entry of the key {@code previous} takes the next value of the key {@code id}: it is
     * {@code id}, or was made from it by {@link #putIntoKeyMap}.
     */
    private static boolean continues(String previous, String id) {
        return previous.equals(id)
                || (previous.length() > id.length() + 2
                        && previous.startsWith(id)
                        && previous.charAt(id.length()) == '%'
                        && previous.endsWith("%"));
    }

    /**
     * Stores {@code value}, a KeyMap or a value of {@link #scalarValue}, under {@code id} in {@code
     * km}. If {@code id} is the key last stored, or the one that key was made from, the value is
     * appended to that entry. Otherwise it is a new entry, under {@code id} if that is free and else
     * the first free key of {@code id%1%}, {@code id%2%} and so on.
     */
    private void putIntoKeyMap(KeyMap km, String id, Object value) {
        String previous = km.mapGet0C(PREVIOUS_KEY);
        if (previous != null && continues(previous, id)) {
            if (value instanceof KeyMap) {
                km.mapPutElemA(previous, -1, (KeyMap) value);
            } else if (value instanceof Integer) {
                km.mapPutElemI(previous, -1, (Integer) value);
            } else if (value instanceof Double) {
                km.mapPutElemD(previous, -1, (Double) value);
            } else if (value instanceof String) {
                km.mapPutElemC(previous, -1, (String) value);
            } else if (value instanceof Byte) {
                km.mapPutElemB(previous, -1, (Byte) value);
            } else {
                throw internal("Unexpected value " + value);
            }
            return;
        }
        String key = km.mapHasKey(id) ? nextRepeat(km, id) : id;
        if (value instanceof KeyMap) {
            km.mapPut0A(key, (KeyMap) value, null);
        } else if (value instanceof Integer) {
            km.mapPut0I(key, (Integer) value, null);
        } else if (value instanceof Double) {
            km.mapPut0D(key, (Double) value, null);
        } else if (value instanceof String) {
            km.mapPut0C(key, (String) value, null);
        } else if (value instanceof Byte) {
            km.mapPut0B(key, (Byte) value, null);
        } else {
            throw internal("Unexpected value " + value);
        }
        km.mapPut0C(PREVIOUS_KEY, key, null);
    }

    /** The first free key of {@code id%1%}, {@code id%2%} and so on in {@code km}. */
    private String nextRepeat(KeyMap km, String id) {
        Map<String, Integer> last = repeats.computeIfAbsent(km, k -> new HashMap<>());
        int index = last.getOrDefault(id, 0);
        String key;
        do {
            index++;
            key = id + "%" + index + "%";
        } while (km.mapHasKey(key));
        last.put(id, index);
        return key;
    }
}
