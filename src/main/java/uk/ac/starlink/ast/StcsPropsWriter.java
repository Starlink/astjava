package uk.ac.starlink.ast;

import java.io.IOException;

/**
 * Writes the text of an STC-S description from a KeyMap of properties, such as {@link
 * StcsPropsReader} reads.
 *
 * <p>The text is gathered into a line, which is written when the next word does not fit. If the
 * channel's Indent is zero the whole description is one line. Otherwise a line holds up to
 * StcsLength characters, one that continues another starts with three spaces, each sub-phrase
 * starts a line, and so does each region in a compound one, indented by its depth. A word is
 * followed by a space if there is room for it, so that most lines end with one.
 */
// Ported from C stcschan.c (WriteProps, PutRegionProps and AddItem), with Rust
// channel/stcschan/write.rs.
final class StcsPropsWriter {

    private final StcsChan chan;

    /** The most characters in a line, or 0 if there is no limit. */
    private final int length;

    @SuppressWarnings("PMD.AvoidStringBufferField") // it lasts as long as one write
    private final StringBuilder line = new StringBuilder();

    /** The room left in the line; without a limit it means nothing. */
    private int room;

    private StcsPropsWriter(StcsChan chan) {
        this.chan = chan;
        this.length = chan.getIndent() == 0 ? 0 : chan.getStcsLength();
        this.room = length;
    }

    /**
     * Writes the sub-phrases in {@code props} to the sink of {@code chan} (C's {@code WriteProps}).
     *
     * @param props the properties; it is changed only in the KeyError of its KeyMaps
     * @throws AstException with status {@code AST__MPKER} if a region lacks a property that its shape
     *     needs
     */
    static void write(StcsChan chan, KeyMap props) throws IOException {
        new StcsPropsWriter(chan).write(props);
    }

    private void write(KeyMap props) throws IOException {
        boolean pretty = chan.getIndent() != 0;
        // A sub-phrase without an identifier is taken to have that of the one before, as in C.
        String id = "";

        KeyMap sub = keyMap(props, "TIME_PROPS");
        if (sub != null) {
            id = start(sub, id);
            addAll(sub, "TIMESCALE", "REFPOS", "START", "STOP");
            finish(sub, id, "TIME", "Time ", false, pretty);
        }

        sub = keyMap(props, "SPACE_PROPS");
        if (sub != null) {
            id = start(sub, id);
            addAll(sub, "FRAME", "REFPOS", "FLAVOUR");
            addRegion(sub, id, pretty ? 0 : -1);
            finish(sub, id, "POSITION", "Position ", true, pretty);
        }

        sub = keyMap(props, "SPECTRAL_PROPS");
        if (sub != null) {
            id = start(sub, id);
            addAll(sub, "REFPOS", "LOLIMIT", "HILIMIT");
            finish(sub, id, "SPECTRAL", "Spectral ", false, pretty);
        }

        sub = keyMap(props, "REDSHIFT_PROPS");
        if (sub != null) {
            id = start(sub, id);
            addAll(sub, "REFPOS", "TYPE", "DOPPLERDEF", "LOLIMIT", "HILIMIT");
            finish(sub, id, "REDSHIFT", "Redshift ", false, pretty);
        }
        if (hasText()) {
            putLine();
        }
    }

    /** Adds what every sub-phrase starts with, and gives its identifier. */
    private String start(KeyMap sub, String previous) throws IOException {
        addAll(sub, "ID");
        addItem(sub, "FILLFACTOR", "fillfactor ");
        String id = sub.mapGet0C("ID");
        return id == null ? previous : id;
    }

    /**
     * Adds what every sub-phrase ends with.
     *
     * @param key the key of the coordinate
     * @param prefix the word before the coordinate, left out if it is the identifier
     */
    private void finish(KeyMap sub, String id, String key, String prefix, boolean space, boolean pretty)
            throws IOException {
        addItem(sub, key, AstObject.chrMatch(id, prefix.trim()) ? null : prefix);
        addItem(sub, "UNIT", "unit ");
        addItem(sub, "ERROR", "Error ");
        addItem(sub, "RESOLUTION", "Resolution ");
        if (space) {
            addItem(sub, "SIZE", "Size ");
        }
        addItem(sub, "PIXSIZE", "PixSize ");
        if (pretty && hasText()) {
            putLine();
            room = length;
        }
    }

    /**
     * Adds the arguments of the region {@code km}, whose identifier is on the line (C's {@code
     * PutRegionProps}).
     *
     * @param indentGiven the indentation of the region a compound region is in, 0 for the outermost,
     *     or negative if all is to be on one line
     */
    private void addRegion(KeyMap km, String id, int indentGiven) throws IOException {
        // A property that is not there is an error.
        km.setKeyError(true);
        StcsPropsReader.Shape shape = StcsPropsReader.Shape.of(id);
        if (shape == null) {
            throw internal("Illegal 'spaceid' value in function PutRegionProps");
        }
        switch (shape) {
            case ALL_SKY:
                break;
            case POSITION_INTERVAL:
                addAll(km, "LOLIMIT", "HILIMIT");
                break;
            case CIRCLE:
                addAll(km, "CENTRE", "RADIUS");
                break;
            case ELLIPSE:
                addAll(km, "CENTRE", "RADIUS1", "RADIUS2", "POSANGLE");
                break;
            case BOX:
                addAll(km, "CENTRE", "BSIZE");
                break;
            case POLYGON:
                addAll(km, "VERTICES");
                break;
            case CONVEX:
                throw internal("No Convex support yet");
            case POSITION:
                addAll(km, "POSITION");
                break;
            case UNION:
            case INTERSECTION:
            case DIFFERENCE:
            case NOT:
                addRegions(km, indentGiven);
                break;
            default:
                throw internal("Unknown shape " + shape);
        }
        km.setKeyError(false);
    }

    /** Adds the regions in the compound region {@code km}, in parentheses. */
    private void addRegions(KeyMap km, int indentGiven) throws IOException {
        int indent = indentGiven;
        add("( ");
        if (indent >= 0) {
            putLine();
            room = length;
            indent = indent == 0 ? 6 : indent + 3;
        }
        int nreg = km.mapGet0I("NREG");
        for (int i = 1; i <= nreg; i++) {
            KeyMap region = keyMap(km, "REGION" + i);
            if (indent > 0) {
                addSpaces(indent);
                room -= indent;
            }
            addAll(region, "ID");
            addRegion(region, region.mapGet0C("ID"), indent);
            if (indent > 0) {
                putLine();
                room = length;
            }
        }
        if (indent > 2) {
            indent -= 3;
            addSpaces(indent);
        }
        add(") ");
        // The properties after the outermost region go on a new line.
        if (indent > 0 && indent < 6) {
            putLine();
            addSpaces(indent);
            room = length - indent;
        }
    }

    private void add(String text) {
        line.append(text);
    }

    private void addSpaces(int n) {
        for (int i = 0; i < n; i++) {
            line.append(' ');
        }
    }

    /** Adds the properties {@code keys} of {@code km} that it has, in turn. */
    private void addAll(KeyMap km, String... keys) throws IOException {
        for (String key : keys) {
            addItem(km, key, null);
        }
    }

    /**
     * Adds the property {@code key} of {@code km}, if it has it, a word at a time (C's {@code
     * AddItem}). A word that does not fit goes on a new line, unless no line would hold it.
     *
     * @param prefix a word to go before it, with a space, or null
     */
    private void addItem(KeyMap km, String key, String prefix) throws IOException {
        String text = km.mapGet0C(key);
        if (text == null) {
            return;
        }
        if (prefix != null) {
            makeRoom(prefix.length());
            line.append(prefix);
            room -= prefix.length();
        }
        int n = text.length();
        int from = 0;
        while (from < n) {
            int end = from;
            while (end < n && !CScan.isCSpace(text.charAt(end))) {
                end++;
            }
            if (end > from) {
                addWord(text.substring(from, end));
            }
            from = end + 1;
        }
    }

    private void addWord(String word) throws IOException {
        makeRoom(word.length());
        room -= word.length();
        line.append(word);
        if (length == 0 || room > 0) {
            line.append(' ');
            room--;
        }
    }

    /** Starts a new line if {@code n} characters do not fit on this one but would on another. */
    private void makeRoom(int n) throws IOException {
        if (n > room && n < length) {
            putLine();
            line.append("   ");
            room = length - 3;
        }
    }

    /** Writes the line and empties it. */
    private void putLine() throws IOException {
        chan.writeLine(line.toString());
        line.setLength(0);
    }

    /** Whether the line has anything but white space (C's {@code astChrLen}). */
    private boolean hasText() {
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c > ' ' && c < 0x7F) {
                return true;
            }
        }
        return false;
    }

    /**
     * The KeyMap stored under {@code key}, or null if there is none.
     *
     * @throws AstException with status {@code AST__INTER} if something else is stored there
     */
    static KeyMap keyMap(KeyMap props, String key) {
        AstObject[] out = new AstObject[1];
        if (!props.mapGet0A(key, out)) {
            return null;
        }
        if (out[0] instanceof KeyMap) {
            return (KeyMap) out[0];
        } else {
            throw internal("The '" + key + "' property is not a KeyMap");
        }
    }

    private static AstException internal(String text) {
        return Ast.err(AstException.AST__INTER, "astWrite(StcsChan): " + text + " (internal AST programming error).");
    }
}
