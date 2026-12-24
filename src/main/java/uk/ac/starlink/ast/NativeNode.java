package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One Object's description in AST's native text format: its class name, then its items in order.
 * An item is a named value (an integer, a double, a string or a nested Object's description) that
 * is set or unset (written as a comment), or an {@code IsA} marker ending the items of one class.
 *
 * <p>Each class's {@code dump} method adds its items, as C's chained {@code Dump} functions write
 * them through {@code astWriteInt} and friends, and each class's loading constructor reads its own
 * items back, as C's {@code astLoad<Class>} functions read them through {@code astReadInt} and
 * friends. {@link NativeWriter} renders a description as text and {@link NativeReader} and {@link
 * NativeStream} parse text into one.
 *
 * <p>Ported from Rust {@code serial/node.rs}.
 */
final class NativeNode {

    /** The key of an {@code IsA} marker. */
    static final String ISA = "IsA";

    /**
     * The most values a dump can name (C's {@code MXLOADEL}, matrixmap.c). A name in a dump has at
     * most eight characters ({@code MAX_NAME}, channel.c), and the names that number a class's
     * values, such as a MatrixMap's {@code M0} to {@code M9999998}, start with at least one letter,
     * so no dump can supply more values than this. C's MatrixMap and PointSet loaders refuse a dump
     * claiming more; the loaders here refuse any count read from a dump that would make them size
     * or read more, so that a few bytes of input cannot make them allocate or loop without bound.
     */
    static final int MXLOADEL = 9_999_999;

    /** The most items a description searches one by one rather than through its {@link #index}. */
    private static final int UNINDEXED_ITEMS = 32;

    /** The kinds of value an item holds. */
    enum Kind {
        INT,
        DOUBLE,
        STRING,
        OBJECT
    }

    /** A shared flag recording whether a loader has read something. */
    static final class Flag {
        private boolean value;

        void set() {
            value = true;
        }

        boolean get() {
            return value;
        }
    }

    /** A typed value. Two values are equal when their kinds and payloads are equal. */
    // MODERN-JAVA(21): sealed interface with record variants and pattern-matching switch
    static final class Value {
        final Kind kind;
        final long intValue;
        final double doubleValue;
        final String stringValue;
        final NativeNode object;

        private Value(Kind kind, long i, double d, String s, NativeNode o) {
            this.kind = kind;
            this.intValue = i;
            this.doubleValue = d;
            this.stringValue = s;
            this.object = o;
        }

        static Value ofInt(long v) {
            return new Value(Kind.INT, v, 0.0, null, null);
        }

        static Value ofDouble(double v) {
            return new Value(Kind.DOUBLE, 0, v, null, null);
        }

        static Value ofString(String v) {
            return new Value(Kind.STRING, 0, 0.0, v, null);
        }

        static Value ofObject(NativeNode v) {
            return new Value(Kind.OBJECT, 0, 0.0, null, v);
        }

        @Override
        @SuppressWarnings("FloatingPointEquality") // Rust's f64 equality: 0.0 equals -0.0, NaN nothing
        public boolean equals(Object o) {
            if (!(o instanceof Value)) {
                return false;
            }
            Value v = (Value) o;
            if (v.kind != kind) {
                return false;
            }
            switch (kind) {
                case INT:
                    return v.intValue == intValue;
                case DOUBLE:
                    return v.doubleValue == doubleValue;
                case STRING:
                    return v.stringValue.equals(stringValue);
                case OBJECT:
                    return v.object.equals(object);
                default:
                    throw Ast.err(AstException.AST__INTER, "NativeNode: unknown value kind " + kind + ".");
            }
        }

        @Override
        public int hashCode() {
            switch (kind) {
                case INT:
                    return Long.hashCode(intValue);
                case DOUBLE:
                    return Double.hashCode(doubleValue == 0.0 ? 0.0 : doubleValue);
                case STRING:
                    return stringValue.hashCode();
                case OBJECT:
                    return object.hashCode();
                default:
                    throw Ast.err(AstException.AST__INTER, "NativeNode: unknown value kind " + kind + ".");
            }
        }

        @Override
        public String toString() {
            switch (kind) {
                case INT:
                    return "Int(" + intValue + ")";
                case DOUBLE:
                    return "Double(" + doubleValue + ")";
                case STRING:
                    return "String(" + stringValue + ")";
                case OBJECT:
                    return "Object(" + object + ")";
                default:
                    throw Ast.err(AstException.AST__INTER, "NativeNode: unknown value kind " + kind + ".");
            }
        }
    }

    /**
     * One item: a key, its value, whether the value is set (an unset value is written as a
     * comment), the comment text, whether a loader has read it, and whether an unset value is
     * helpful (written when Full is zero; channel.c {@code Use}). An {@code IsA} marker has the
     * key {@link #ISA} and the class name as a string value.
     */
    static final class Item {
        final String key;
        final Value value;
        final boolean set;
        final String comment;
        final boolean helpful;
        final Flag read = new Flag();

        /**
         * The value's text as C's reader holds it (channel.c {@code AstChannelValue}), with any
         * quotes removed, for an item read from a stream; null for one a dump made.
         */
        String text;

        Item(String key, Value value, boolean set, String comment, boolean helpful) {
            this.key = key;
            this.value = value;
            this.set = set;
            this.comment = comment;
            this.helpful = helpful;
        }

        /** Whether this is an {@code IsA} marker, and not an item of that name that holds an Object. */
        boolean isIsA() {
            return ISA.equals(key) && value.kind == Kind.STRING;
        }

        /** Items compare by key, value, setting, comment and helpfulness; read flags take no part. */
        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Item)) {
                return false;
            }
            Item i = (Item) o;
            return i.key.equals(key)
                    && i.value.equals(value)
                    && i.set == set
                    && (i.comment == null ? comment == null : i.comment.equals(comment))
                    && i.helpful == helpful;
        }

        @Override
        public int hashCode() {
            return key.hashCode() * 31 + value.hashCode();
        }
    }

    /** The AST class name. */
    final String className;

    /** The comment on the {@code Begin} line, or null. */
    String classComment;

    /** The items, in order. Items are only ever added. */
    final List<Item> items = new ArrayList<>();

    /**
     * The positions in {@link #items} of the items with each key, in lower case, made when a large
     * description is first searched and remade when items have been added; null until then. C's
     * loaders find each value in a hash table, so an Object of n items loads in time proportional
     * to n; searching the items for each key would take time proportional to n squared.
     */
    private Map<String, List<Integer>> index;

    /** The number of items when {@link #index} was made. */
    private int indexedItems;

    /**
     * Whether the class writing this Object as part of its own sets the Channel's Full to -1
     * around it unless Full is 1, as C's Frame does for its Axes (frame.c {@code Dump}). Full
     * applies to the whole of the Object's description, however deep it goes.
     */
    boolean fullCapped;

    /** Whether a loader has looked anything up in this description, shared by its sections. */
    Flag accessed = new Flag();

    /** The class of the Channel reading this description, which C's read errors name. */
    String channelClass = "Channel";

    /**
     * Whether values and Objects are looked up apart, as C's XmlChan looks for a value among the
     * {@code _attribute} elements and for an Object among the others (xmlchan.c {@code
     * FindAttribute} and {@code FindObject}): a lookup for a value never finds an Object item, nor
     * one for an Object a value item, so an item of the other kind with the name is left unread. A
     * description read from Native text has one set of names for both, as C's Channel does.
     */
    boolean valuesApartFromObjects;

    /**
     * The checks C makes of this description when the Object is read, before its class's loader
     * reads anything, each throwing its error; null if there are none. For an Object nested in
     * another that an XmlChan reads, C's {@code MakeAstFromXml} finds the loader of its class and
     * {@code ReadClassData} checks its {@code _isa} elements only when a loader asks for it.
     */
    Runnable loadCheck;

    /**
     * For a description read from a stream, the reader's mark after the part of each class, where
     * C's {@code ReadClassData} has read to when that class's loader starts; null otherwise.
     */
    Map<String, Integer> partEnds;

    /**
     * For a description read from a stream, shared by it, its sections and the descriptions nested
     * in it: the mark after the part of the class whose loader last asked for it, which is how far
     * C has read if that loader fails; null otherwise.
     */
    Progress progress;

    /** How far C's reader has read while an Object read from a stream is loaded. */
    static final class Progress {
        /** The reader's mark, or -1 if no loader has asked for its part. */
        int mark = -1;

        /** Whether a failed load of a nested Object has had its context added (C's {@code astreadclassdata_msg}). */
        boolean nestedMsg;
    }

    NativeNode(String className) {
        this.className = className;
    }

    NativeNode(String className, String classComment) {
        this.className = className;
        this.classComment = classComment;
    }

    /** The description of {@code obj}, as C's {@code astDump} writes it. */
    static NativeNode of(AstObject obj) {
        NativeNode node = new NativeNode(obj.astClass(), obj.dumpComment());
        // The dump describes the Object, so it keeps any escape sequences in its text.
        Escapes.beginRaw();
        try {
            obj.dump(node);
        } finally {
            Escapes.endRaw();
        }
        return node;
    }

    // ------------------------------------------------------------------
    // Writing
    // ------------------------------------------------------------------

    /** Appends an item. */
    void add(String key, Value value, boolean set, String comment, boolean helpful) {
        items.add(new Item(key, value, set, comment, set || helpful));
    }

    /**
     * Adds a value as C's {@code astWriteInt}, {@code astWriteDouble}, {@code astWriteString}
     * and {@code astWriteObject} do: active if {@code set}, otherwise as a comment that is written
     * when Full is zero only if {@code helpful}, and always when Full is positive (channel.c
     * {@code Use}).
     */
    void write(String key, boolean set, boolean helpful, Value value, String comment) {
        add(key, value, set, comment, helpful);
    }

    void writeInt(String key, boolean set, boolean helpful, long value, String comment) {
        write(key, set, helpful, Value.ofInt(value), comment);
    }

    void writeDouble(String key, boolean set, boolean helpful, double value, String comment) {
        write(key, set, helpful, Value.ofDouble(value), comment);
    }

    void writeString(String key, boolean set, boolean helpful, String value, String comment) {
        write(key, set, helpful, Value.ofString(value), comment);
    }

    void writeObject(String key, boolean set, boolean helpful, NativeNode value, String comment) {
        write(key, set, helpful, Value.ofObject(value), comment);
    }

    /** Adds an {@code IsA} marker, as C's {@code astWriteIsA} does. */
    void writeIsA(String cls, String comment) {
        add(ISA, Value.ofString(cls), true, comment, true);
    }

    // ------------------------------------------------------------------
    // Reading
    // ------------------------------------------------------------------

    /** Whether two keys are equal ignoring the case of ASCII letters. */
    static boolean keyMatches(String itemKey, String key) {
        if (itemKey.length() != key.length()) {
            return false;
        }
        for (int i = 0; i < key.length(); i++) {
            if (CScan.toLower(itemKey.charAt(i)) != CScan.toLower(key.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * The value of the first item called {@code key} whose value is set, ignoring ASCII case as C's
     * reader does, or null if there is none. Records the read. An unset value, written as a
     * comment, is not one C's reader reads.
     */
    Value get(String key) {
        Item item = setItem(key, false);
        return item == null ? null : item.value;
    }

    /**
     * The items called {@code key}, ignoring ASCII case, in order: the items themselves for a small
     * description, which the caller tests with {@link #keyMatches}, or those the index finds for a
     * large one.
     */
    private List<Item> candidates(String key) {
        if (items.size() <= UNINDEXED_ITEMS) {
            return items;
        }
        if (index == null || indexedItems != items.size()) {
            Map<String, List<Integer>> map = new HashMap<>();
            for (int i = 0; i < items.size(); i++) {
                map.computeIfAbsent(lowerKey(items.get(i).key), k -> new ArrayList<>(1))
                        .add(i);
            }
            index = map;
            indexedItems = items.size();
        }
        List<Integer> positions = index.get(lowerKey(key));
        if (positions == null) {
            return new ArrayList<>(0);
        }
        List<Item> found = new ArrayList<>(positions.size());
        for (int i : positions) {
            found.add(items.get(i));
        }
        return found;
    }

    /** {@code key} with its ASCII letters in lower case, as {@link #keyMatches} compares them. */
    private static String lowerKey(String key) {
        StringBuilder b = new StringBuilder(key.length());
        for (int i = 0; i < key.length(); i++) {
            b.append(CScan.toLower(key.charAt(i)));
        }
        return b.toString();
    }

    /** The value of the first item called {@code key}, set or not, or null. Records the read. */
    Value getAny(String key) {
        accessed.set();
        for (Item item : candidates(key)) {
            if (keyMatches(item.key, key)) {
                item.read.set();
                return item.value;
            }
        }
        return null;
    }

    /** The first item called {@code key}, or null, without recording a read. */
    Item item(String key) {
        for (Item item : candidates(key)) {
            if (keyMatches(item.key, key)) {
                return item;
            }
        }
        return null;
    }

    private static Long asLong(Value v) {
        if (v == null) {
            return null;
        }
        switch (v.kind) {
            case INT:
                return v.intValue;
            case DOUBLE:
                // Rust's `as i64`: truncation, saturating, NaN to zero; Java's (long) does the same.
                return (long) v.doubleValue;
            case STRING:
            case OBJECT:
                return null;
            default:
                throw Ast.err(AstException.AST__INTER, "NativeNode: unknown value kind " + v.kind + ".");
        }
    }

    /** The integer value of {@code key}, set or not, or null if there is no such number. */
    Long getIntAny(String key) {
        return asLong(getAny(key));
    }

    /**
     * The first item called {@code key} whose value is set, ignoring ASCII case, or null if there is
     * none. Records the read. With {@link #valuesApartFromObjects} only an Object item is found if
     * {@code object} is true, and only a value item otherwise.
     */
    private Item setItem(String key, boolean object) {
        accessed.set();
        for (Item item : candidates(key)) {
            if (item.set && keyMatches(item.key, key) && isLookedFor(item, object)) {
                item.read.set();
                return item;
            }
        }
        return null;
    }

    /** Whether a lookup for an Object if {@code object} is true, or for a value otherwise, can find {@code item}. */
    private boolean isLookedFor(Item item, boolean object) {
        return !valuesApartFromObjects || (item.value.kind == Kind.OBJECT) == object;
    }

    /** The text C's reader holds for {@code item}'s value. */
    private static String cText(Item item) {
        if (item.text != null) {
            return item.text;
        }
        Value v = item.value;
        switch (v.kind) {
            case INT:
                return Long.toString(v.intValue);
            case DOUBLE:
                return CFormat.format("%.17g", v.doubleValue);
            case STRING:
                return v.stringValue;
            case OBJECT:
                return "<" + v.object.className + ">";
            default:
                throw Ast.err(AstException.AST__INTER, "NativeNode: unknown value kind " + v.kind + ".");
        }
    }

    /** The text C scans for the string value of {@code item}. */
    private static String scanText(Item item) {
        return item.text != null ? item.text : item.value.stringValue;
    }

    /** C's error for a value that cannot be read as {@code what} (channel.c ReadInt, ReadDouble). */
    private AstException notA(Item item, String what) {
        String name = CScan.toLower(item.key);
        if (item.value.kind == Kind.OBJECT) {
            return Ast.err(
                    AstException.AST__BADIN,
                    "astRead(" + channelClass + "): The Object \"" + name + " = <" + item.value.object.className
                            + ">\" cannot be read as " + what + ".");
        }
        return Ast.err(
                AstException.AST__BADIN,
                "astRead(" + channelClass + "): The value \"" + name + " = " + cText(item) + "\" cannot be read as "
                        + what + ".");
    }

    /**
     * C's {@code astReadInt} of an item (channel.c:3165-3180): its text read with {@code sscanf}'s
     * {@code " %d %n"}, which must take all of it, or AST__BADIN. A number beyond the range of an
     * {@code int} is AST__BADIN too, as C's {@code astChanStr2Int} (channel.c) makes it.
     */
    private int cInt(Item item) {
        Value v = item.value;
        Long n;
        switch (v.kind) {
            case INT:
                n = v.intValue;
                break;
            case DOUBLE:
                // A decimal point, an exponent, "<bad>" or an integer beyond a long, at which %d
                // stops before the end of the text or which it cannot hold.
                n = null;
                break;
            case STRING:
                n = CScan.scanLong(scanText(item));
                break;
            case OBJECT:
                throw notA(item, "an integer");
            default:
                throw Ast.err(AstException.AST__INTER, "NativeNode: unknown value kind " + v.kind + ".");
        }
        if (n == null || n < Integer.MIN_VALUE || n > Integer.MAX_VALUE) {
            throw notA(item, "an integer");
        }
        return (int) (long) n;
    }

    /**
     * C's {@code astReadInt64} of an item (channel.c {@code ReadInt64}): its text read with {@code
     * sscanf}'s {@code " %" SCNd64 " %n"}, which must take all of it, or AST__BADIN. A number
     * beyond the range of a {@code long} is AST__BADIN too, as C's {@code astChanStr2Int64}
     * (channel.c) makes it.
     */
    private long cInt64(Item item) {
        Value v = item.value;
        switch (v.kind) {
            case INT:
                return v.intValue;
            case DOUBLE:
                throw notA(item, "a 64 bit integer");
            case STRING:
                Long exact = CScan.scanExactLong(scanText(item));
                if (exact == null) {
                    throw notA(item, "a 64 bit integer");
                }
                return exact;
            case OBJECT:
                throw notA(item, "a 64 bit integer");
            default:
                throw Ast.err(AstException.AST__INTER, "NativeNode: unknown value kind " + v.kind + ".");
        }
    }

    /**
     * C's {@code astReadDouble} of an item (channel.c:3039-3075): {@code <bad>} is {@code AST__BAD};
     * otherwise its text read with {@code sscanf}'s {@code " %lf %n"}, which must take all of it,
     * and a value that is not finite, are AST__BADIN.
     */
    private double cDouble(Item item) {
        Value v = item.value;
        double d;
        switch (v.kind) {
            case DOUBLE:
                d = v.doubleValue;
                break;
            case INT:
                return v.intValue;
            case STRING:
                String t = scanText(item);
                if ("<bad>".equals(t.trim())) {
                    return AstObject.AST__BAD;
                }
                Double scanned = CScan.scanDouble(t);
                if (scanned == null) {
                    throw notA(item, "a double precision floating point number");
                }
                d = scanned;
                break;
            case OBJECT:
                throw notA(item, "a double precision floating point number");
            default:
                throw Ast.err(AstException.AST__INTER, "NativeNode: unknown value kind " + v.kind + ".");
        }
        if (Double.isNaN(d) || Double.isInfinite(d)) {
            throw Ast.err(
                    AstException.AST__BADIN,
                    "astRead(" + channelClass + "): Illegal double precision floating point value \"" + cText(item)
                            + "\" read for \"" + CScan.toLower(item.key) + "\".");
        }
        return d;
    }

    /**
     * The integer value of {@code key}, as C's {@code astReadInt} reads it, or null if it is absent
     * or unset.
     *
     * @throws AstException with status AST__BADIN if the value cannot be read as an integer
     */
    Long getIntIfSet(String key) {
        Item item = setItem(key, false);
        return item == null ? null : (long) cInt(item);
    }

    /**
     * The 64-bit integer value of {@code key}, as C's {@code astReadInt64} reads it, or {@code
     * dflt}.
     *
     * @throws AstException with status AST__BADIN if the value cannot be read as such an integer
     */
    long readLong(String key, long dflt) {
        Item item = setItem(key, false);
        return item == null ? dflt : cInt64(item);
    }

    /**
     * The integer value of {@code key}, as C's {@code astReadInt} reads it, or {@code dflt}.
     *
     * @throws AstException with status AST__BADIN if the value cannot be read as an integer
     */
    int readInt(String key, int dflt) {
        Item item = setItem(key, false);
        return item == null ? dflt : cInt(item);
    }

    /**
     * The double value of {@code key}, as C's {@code astReadDouble} reads it, or {@code dflt}.
     *
     * @throws AstException with status AST__BADIN if the value cannot be read as a finite double
     */
    double readDouble(String key, double dflt) {
        Item item = setItem(key, false);
        return item == null ? dflt : cDouble(item);
    }

    /**
     * The double value of {@code key}, as C's {@code astReadDouble} reads it, or null if it is
     * absent or unset.
     *
     * @throws AstException with status AST__BADIN if the value cannot be read as a finite double
     */
    Double getDoubleIfSet(String key) {
        Item item = setItem(key, false);
        return item == null ? null : cDouble(item);
    }

    /** The string value of {@code key}, or {@code dflt}. */
    String readString(String key, String dflt) {
        String v = getStringIfSet(key);
        return v == null ? dflt : v;
    }

    /**
     * The string value of {@code key}, as C's {@code astReadString} reads it (channel.c {@code
     * ReadString}): the text of any value that is not an Object, or null if it is absent or unset.
     *
     * @throws AstException with status AST__BADIN if the item holds an Object
     */
    String getStringIfSet(String key) {
        Item item = setItem(key, false);
        if (item == null) {
            return null;
        }
        if (item.value.kind == Kind.OBJECT) {
            throw notA(item, "a string");
        }
        return item.value.kind == Kind.STRING ? item.value.stringValue : cText(item);
    }

    /**
     * The nested Object description of {@code key}, or null if there is none, as C's {@code
     * astReadObject} finds it (channel.c {@code ReadObject}).
     *
     * @throws AstException with status AST__BADIN if the item holds a value that is not an Object
     */
    NativeNode readObject(String key) {
        Item item = setItem(key, true);
        if (item == null) {
            return null;
        }
        if (item.value.kind != Kind.OBJECT) {
            throw Ast.err(
                    AstException.AST__BADIN,
                    "astRead(" + channelClass + "): The value \"" + CScan.toLower(item.key) + " = " + cText(item)
                            + "\" cannot be read as an Object.");
        }
        return item.value.object;
    }

    /**
     * The Object item {@code key} holds, loaded as C's {@code astReadObject} gives it, or null if
     * there is none.
     *
     * @throws AstException with status AST__BADIN if the item holds a value that is not an Object,
     *     or the error of loading it
     */
    AstObject loadObject(String key) {
        NativeNode desc = readObject(key);
        return desc == null ? null : ObjectRegistry.loadNested(desc, key);
    }

    /**
     * The error for a description read by {@code loader} (such as {@code astLoadLutMap}) of an
     * Object of class {@code cls} whose count {@code claim}, such as "The LutMap read has 10000000
     * lookup table elements", needs more than {@link #MXLOADEL} values. A limit C has only for a
     * MatrixMap's and a PointSet's counts.
     */
    static AstException tooManyValues(String loader, String cls, String claim) {
        return Ast.err(
                AstException.AST__LDERR,
                loader + "(" + cls + "): " + claim + ", but a dump cannot hold more than " + MXLOADEL + " values.");
    }

    /**
     * Records that the loader has read the items called {@code key}, which C's loader reads but
     * whose values come from elsewhere, so that a Channel does not report them as unrecognised.
     */
    void markRead(String key) {
        accessed.set();
        for (Item item : candidates(key)) {
            if (keyMatches(item.key, key) && isLookedFor(item, false)) {
                item.read.set();
            }
        }
    }

    /**
     * The part of this description that belongs to {@code cls}, as C's {@code astReadClassData}
     * gives it to that class's loader (channel.c {@code ReadClassData}): the items between the
     * previous {@code IsA} marker and {@code IsA cls}, or, for the Object's own class, those after
     * the last marker. A part that is not there is empty, as is the part of a class whose marker
     * was left out because nothing preceded it: those items belong to the class named by the next
     * marker. The items are shared with this description, so reads through the section are
     * recorded here.
     */
    NativeNode section(String cls) {
        NativeNode node = new NativeNode(className, classComment);
        node.accessed = accessed;
        node.channelClass = channelClass;
        node.valuesApartFromObjects = valuesApartFromObjects;
        node.progress = progress;
        if (progress != null && partEnds != null && partEnds.containsKey(cls)) {
            progress.mark = partEnds.get(cls);
        }
        List<Item> current = new ArrayList<>();
        for (Item item : items) {
            if (item.isIsA()) {
                if (item.value.stringValue.equals(cls)) {
                    node.items.addAll(current);
                    return node;
                }
                current = new ArrayList<>();
            } else {
                current.add(item);
            }
        }
        if (className.equals(cls)) {
            node.items.addAll(current);
        }
        return node;
    }

    /** Descriptions compare by class, class comment, items and Full capping. */
    @Override
    public boolean equals(Object o) {
        if (!(o instanceof NativeNode)) {
            return false;
        }
        NativeNode n = (NativeNode) o;
        return n.className.equals(className)
                && (n.classComment == null ? classComment == null : n.classComment.equals(classComment))
                && n.items.equals(items)
                && n.fullCapped == fullCapped;
    }

    @Override
    public int hashCode() {
        return className.hashCode() * 31 + items.size();
    }

    @Override
    public String toString() {
        return "NativeNode(" + className + ")";
    }
}
