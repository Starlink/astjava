package uk.ac.starlink.ast;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * The data items of an Object in the NATIVE encoding, taken from the KeyMap that {@link YamlTree}
 * built of its mapping.
 *
 * <p>A mapping tagged with an AST class is an Object of that class, and its entries are its items, in
 * the order of the document. An entry whose value is a mapping is an item holding an Object, which
 * must be tagged with an AST class too; any other is an item whose value is text. Item names are read
 * without regard to case, and a key made unique within its mapping ({@code IsA%1%}) is read as the key
 * the document has.
 */
// C: yamlchan.c GetNextData (:4919), whose this->obj and this->index are the top of the stack here.
final class YamlNativeReader implements NativeStream.DataSource {

    /** A mapping being read as an Object. */
    private static final class Level {
        final KeyMap km;
        final String cls;

        /** The keys of the mapping, in the order of the document, and the index of the next to read. */
        final List<String> keys;

        int next;

        Level(KeyMap km, String cls) {
            this.km = km;
            this.cls = cls;
            keys = km.sortedKeys();
        }

        /** The key of the next entry that is an item, or null if there is none. */
        String nextKey() {
            while (next < keys.size()) {
                String key = keys.get(next++);
                if (!YamlTree.isBookkeeping(key)) {
                    return key;
                }
            }
            return null;
        }
    }

    /** The mapping whose {@code begin} is the next item, or null. */
    private Level pending;

    /** The mappings being read, innermost first. */
    private final Deque<Level> stack = new ArrayDeque<>();

    /**
     * Creates a source of the items of the Object that {@code km} describes.
     *
     * @param km the KeyMap of the Object's mapping
     * @param cls the Object's class, {@link #nativeClass} of {@code km}
     */
    YamlNativeReader(KeyMap km, String cls) {
        pending = new Level(km, cls);
    }

    /** The AST class of the Object the mapping {@code km} describes, or null if it is not tagged as one. */
    // C: yamlchan.c GetNativeClass (:4804).
    static String nativeClass(KeyMap km) {
        String tag = km.mapGet0C(YamlTree.ASDF_CLASS);
        if (tag == null) {
            throw YamlTree.internal("No ASDFclass found in KeyMap");
        }
        if (isBlank(tag)) {
            throw YamlTree.internal("Blank ASDFclass found in KeyMap");
        }
        return tag.startsWith(YamlEmitter.AST_TAG) ? tag.substring(YamlEmitter.AST_TAG.length()) : null;
    }

    /** Whether C's {@code astChrLen} of {@code text} is zero: it has no printing character but spaces. */
    private static boolean isBlank(String text) {
        return text.chars().noneMatch(c -> c > ' ' && c <= '~');
    }

    @Override
    public NativeStream.Datum next(boolean skip, List<NativeNode.Item> defaults) {
        if (pending != null) {
            Level level = pending;
            pending = null;
            stack.push(level);
            return new NativeStream.Datum("begin", level.cls, "", null, null);
        }
        Level level = stack.peek();
        if (level == null) {
            return null;
        }
        String key = level.nextKey();
        if (key == null) {
            stack.pop();
            return new NativeStream.Datum("end", level.cls, "", null, null);
        }
        String written = documentKey(key);
        String name = CScan.toLower(written);
        if (level.km.mapType(key) != KeyMap.AST__OBJECTTYPE) {
            String text = itemText(level.km, key);
            return new NativeStream.Datum(name, text, written, NativeNode.Value.ofString(text), null);
        }
        KeyMap child = (KeyMap) level.km.mapGet0A(key);
        String cls = nativeClass(child);
        if (cls == null) {
            throw Ast.err(
                    AstException.AST__BADIN,
                    "astRead(YamlChan): The value of \"" + name
                            + "\" is a YAML mapping or sequence that is not tagged as an AST Object.");
        }
        pending = new Level(child, cls);
        return new NativeStream.Datum(name, null, written, null, null);
    }

    /** Always 0: the items are not of the source's lines, so none are handed back to it. */
    @Override
    public int mark() {
        return 0;
    }

    /** {@code key} without the suffix {@code %<n>%} that made it unique in its KeyMap, if it has one. */
    private static String documentKey(String key) {
        int start = key.indexOf('%');
        return start >= 0 && start < key.length() - 1 && key.endsWith("%") ? key.substring(0, start) : key;
    }

    /**
     * The text of the item {@code key}, which does not hold an Object: the document's, if it was kept,
     * and else the value as a Channel writes it, a double with all its digits.
     */
    private static String itemText(KeyMap km, String key) {
        if (km.mapType(YamlTree.SOURCE_TEXT) == KeyMap.AST__OBJECTTYPE) {
            String text = ((KeyMap) km.mapGet0A(YamlTree.SOURCE_TEXT)).mapGet0C(key);
            if (text != null) {
                return text;
            }
        }
        if (km.mapType(key) == KeyMap.AST__DOUBLETYPE) {
            double value = km.mapGet0D(key);
            if (value != AstObject.AST__BAD && !Double.isInfinite(value) && !Double.isNaN(value)) {
                return CFormat.format("%." + NativeWriter.DBL_DIG + "g", value);
            }
        }
        return km.mapGet0C(key);
    }
}
