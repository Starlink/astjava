package uk.ac.starlink.ast;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Writes an Object's description as XML, as C's XmlChan does: the description rendered as the text
 * of an element tree, and each line of the text cut into pieces no longer than XmlLength where the
 * text allows (Rust {@code channel/xmlchan/write.rs}).
 *
 * <p>Each Object is an element named after its class, each value an {@code _attribute} element and
 * each class boundary an {@code _isa} element; the namespace prefix, if any, names every element,
 * and the top-level element declares it. The text is on one line, or, with Indent, laid out with
 * each element on its own line, indented by three spaces for each level.
 *
 * <p>The text is well-formed XML, which C's is not always, so it departs from C's bytes in four
 * ways. A line is cut only where a line break is white space XML ignores ({@link #outputText}),
 * where C cuts inside quoted values, names and characters. A tab, line feed or carriage return in
 * an attribute value is written as a character
 * reference, so that a conforming parser reads it back, where C writes it as it is and a carriage
 * return as a line feed. A value or comment holding a character XML 1.0 forbids fails the write,
 * where C writes it. An XmlPrefix is checked as a name with no colon (Namespaces in XML 1.0 §3
 * [4]) and refused if it is {@code xml} or {@code xmlns}, which may not be declared for another
 * namespace, where C checks it as an ASCII name and writes the reserved ones; where C refuses a
 * prefix too, the refusal has C's status and text.
 */
// C: xmlchan.c WriteBegin (:12156), WriteIsA (:12854), WriteInt (:12560), WriteInt64 (:12707),
// WriteDouble (:12269), WriteString (:13086), WriteObject (:12948) and WriteEnd (:12427) build the
// element tree that xml.c astXmlFormat (:1653) and astXmlShow (:2961) turn into text through Format
// (:3924), FormatTag (:4164) and AppendLine (:637); OutputText (xmlchan.c:6031) cuts the lines.
final class XmlWriter {

    /** The spaces each level of elements is indented by with Indent. */
    // C: xml.c IND_INC (:75).
    private static final int IND_INC = 3;

    /** The value written for AST__BAD. */
    // C: xmlchan.c BAD_STRING (:226).
    private static final String BAD_STRING = "<bad>";

    /** The routine named in the messages of a write. */
    private static final String WRITE = "astWrite(XmlChan): ";

    /** The routine C names when it refuses an element's prefix. */
    private static final String INIT_ELEMENT = "InitXmlElement: ";

    /** Where the pieces of a line go. */
    @FunctionalInterface
    interface LineSink {
        /**
         * Takes one piece of a line.
         *
         * @throws IOException if the piece cannot be written
         */
        void put(String line) throws IOException;
    }

    private XmlWriter() {}

    // ------------------------------------------------------------------
    // The element tree
    // ------------------------------------------------------------------

    /** An item of an element's content. */
    private abstract static class Content {
        /**
         * The item's text, as C's {@code Format} gives it: with each line of content inside it
         * indented by {@code ind} spaces more than the item, or all on one line if {@code ind} is
         * negative.
         */
        abstract String format(int ind);
    }

    /** A comment. */
    private static final class Comment extends Content {
        private final String text;

        Comment(String text) {
            this.text = text;
        }

        // C: xml.c FormatTag (:4164) writes a comment's text as it is.
        @Override
        String format(int ind) {
            return "<!--" + text + "-->";
        }
    }

    /** An element: its name, the text of each of its attributes and its content. */
    private static final class Element extends Content {
        private final String name;
        private final List<String> attributes = new ArrayList<>();
        private final List<Content> content = new ArrayList<>();

        Element(String name) {
            this.name = name;
        }

        /** Adds an attribute whose value is written escaped. */
        void attribute(String attrName, String value) {
            attributes.add(attrName + "=\"" + escape(value) + "\"");
        }

        // C: xml.c Format (:3924) and FormatTag (:4164).
        @Override
        String format(int ind) {
            StringBuilder sb = new StringBuilder();
            sb.append('<').append(name);
            for (String attr : attributes) {
                sb.append(' ').append(attr);
            }
            if (content.isEmpty()) {
                return sb.append("/>").toString();
            }
            sb.append('>');
            int inner = ind > -1 ? ind + IND_INC : -1;
            for (Content item : content) {
                String text = item.format(inner);
                if (ind > -1) {
                    appendLine(sb, text, inner);
                } else {
                    sb.append(text);
                }
            }
            String end = "</" + name + ">";
            if (ind > -1) {
                appendLine(sb, end, ind);
            } else {
                sb.append(end);
            }
            return sb.toString();
        }
    }

    /**
     * Appends {@code str} to {@code sb} on a new line indented by {@code ind} spaces, as C's {@code
     * AppendLine} does: the white space but line feeds at the end of {@code sb} removed, a line
     * feed added unless {@code sb} then ends in one, and with a positive {@code ind} the white space
     * at the start of {@code str} skipped, and then a line feed at its start.
     */
    // C: xml.c AppendLine (:637).
    private static void appendLine(StringBuilder sb, String str, int ind) {
        int n = sb.length();
        if (n > 0) {
            while (n > 0 && CScan.isCSpace(sb.charAt(n - 1)) && sb.charAt(n - 1) != '\n') {
                n--;
            }
            sb.setLength(n);
            if (n == 0 || sb.charAt(n - 1) != '\n') {
                sb.append('\n');
            }
        }
        int start = 0;
        if (ind > 0) {
            while (start < str.length() && CScan.isCSpace(str.charAt(start))) {
                start++;
            }
        }
        if (start < str.length() && str.charAt(start) == '\n') {
            start++;
        }
        for (int j = 0; j < ind; j++) {
            sb.append(' ');
        }
        sb.append(str, start, str.length());
    }

    /**
     * {@code text} as an attribute value: the five characters XML escapes written as C's {@code
     * AddEscapes} writes them, and a tab, line feed or carriage return as a character reference, so
     * that a conforming parser, which reads each of these written as it is as a space, reads it.
     */
    // C: xml.c AddEscapes (:405) escapes the five; C writes the other three as they are.
    static String escape(String text) {
        return XmlElement.addEscapes(text)
                .replace("\t", "&#9;")
                .replace("\n", "&#10;")
                .replace("\r", "&#13;");
    }

    /**
     * Refuses {@code text}, a value or comment written as {@code what}, if it holds a character XML
     * 1.0 [2] forbids: one below U+0020 but tab, line feed and carriage return, U+FFFE, U+FFFF or a
     * surrogate that is not one of a pair.
     */
    private static void checkCharacters(String text, String what) {
        int i = 0;
        while (i < text.length()) {
            int c = text.codePointAt(i);
            if (!XmlTokenizer.isChar(c)) {
                throw Ast.err(
                        AstException.AST__XMLWF,
                        WRITE + String.format(Locale.ROOT, "Illegal character U+%04X encountered", c) + " in " + what
                                + ".");
            }
            i += Character.charCount(c);
        }
    }

    // ------------------------------------------------------------------
    // Rendering a description
    // ------------------------------------------------------------------

    /** What the XmlChan's attributes decide of a write. */
    private static final class Settings {
        final boolean comment;
        final boolean quoted;
        final String prefix;

        Settings(boolean comment, boolean quoted, String prefix) {
            this.comment = comment;
            this.quoted = quoted;
            this.prefix = prefix;
        }

        /** The name of the element {@code name}, with the prefix. */
        String name(String name) {
            return prefix.isEmpty() ? name : prefix + ":" + name;
        }
    }

    /**
     * The XML text of the description {@code node}, its lines separated by line feeds: laid out
     * over indented lines if {@code options.indent} is not zero, with comments if {@code
     * options.comment} is set, the unset values {@code options.full} selects, {@code quoted="true"}
     * on each string value if {@code quoted} is set, and every element named with {@code prefix}
     * unless it is empty.
     *
     * @throws AstException with status {@code AST__XMLNM} if {@code prefix} is not a name with no
     *     colon, or is {@code xml} or {@code xmlns}; or {@code AST__XMLWF} if a value or comment
     *     holds a character XML forbids
     */
    static String render(NativeNode node, ChannelOptions options, boolean quoted, String prefix) {
        checkPrefix(prefix);
        Settings settings = new Settings(options.comment, quoted, prefix);
        Element top = new Element(settings.name(node.className));
        // C: xml.c astXmlAddURI (:1218) declares an empty prefix as the default namespace.
        top.attribute(prefix.isEmpty() ? "xmlns" : "xmlns:" + prefix, XmlChan.AST__XMLNS);
        fill(top, node, true, options.full, settings);
        // C: xmlchan.c WriteEnd (:12498-12502) shows the tree with astXmlShow when Indent is not
        // zero, and with astXmlFormat otherwise.
        return top.format(options.indent != 0 ? 0 : -1);
    }

    /**
     * Refuses an XmlPrefix that is not a name with no colon, as C's {@code InitXmlElement} does
     * with C's message where C refuses it too, and one Namespaces in XML 1.0 §3 reserves: {@code
     * xmlns} may not be declared, and {@code xml} only for its own namespace.
     */
    // C: xml.c InitXmlElement (:4825) checks the prefix with CheckName (:3002), which accepts ASCII
    // names only and does not know the reserved prefixes.
    private static void checkPrefix(String prefix) {
        if (prefix.isEmpty()) {
            return;
        }
        if (!isNcName(prefix)) {
            String bad = XmlCRefusals.checkName(prefix, "element", "InitXmlElement", true);
            if (bad == null) {
                // CheckName accepts only a name of ASCII letters, digits, '_', '-' and '.' starting
                // with a letter or '_', which is a name with no colon.
                throw Ast.err(
                        AstException.AST__INTER,
                        "XmlWriter: XmlPrefix \"" + prefix
                                + "\" is not a name with no colon, but CheckName accepts it (AST internal"
                                + " programming error).");
            }
            throw Ast.err(AstException.AST__XMLNM, bad);
        } else if ("xmlns".equals(prefix)) {
            throw Ast.err(
                    AstException.AST__XMLNM, INIT_ELEMENT + "The XML namespace prefix \"xmlns\" cannot be declared.");
        } else if ("xml".equals(prefix)) {
            throw Ast.err(
                    AstException.AST__XMLNM,
                    INIT_ELEMENT + "The XML namespace prefix \"xml\" cannot be bound to \"" + XmlChan.AST__XMLNS
                            + "\".");
        }
    }

    /** Whether {@code s} is a name with no colon (Namespaces in XML 1.0 §3 [4]). */
    private static boolean isNcName(String s) {
        if (s.isEmpty()) {
            return false;
        }
        int i = 0;
        while (i < s.length()) {
            int c = s.codePointAt(i);
            boolean ok = i == 0 ? XmlTokenizer.isNameStartChar(c) : XmlTokenizer.isNameChar(c);
            if (!ok || c == ':') {
                return false;
            }
            i += Character.charCount(c);
        }
        return true;
    }

    /**
     * Fills {@code elem}, the element of the Object {@code node}, with its class comment and, if
     * the Object is set, its values at Full {@code full}.
     */
    // C: xmlchan.c WriteBegin (:12247-12254) adds the class comment; each Write function writes
    // nothing while objectset is clear, so an unset Object's element holds no values.
    private static void fill(Element elem, NativeNode node, boolean set, int full, Settings settings) {
        if (settings.comment && node.classComment != null && !node.classComment.isEmpty()) {
            checkCharacters(node.classComment, "the comment of class \"" + node.className + "\"");
            elem.content.add(new Comment(node.classComment));
        }
        if (!set) {
            return;
        }
        // C: XmlChan write_isa, cleared by WriteBegin and WriteIsA and set by each value written.
        boolean writeIsA = false;
        for (NativeNode.Item item : node.items) {
            if (item.isIsA()) {
                // C: xmlchan.c WriteIsA (:12854-12946).
                if (NativeWriter.writesIsA(writeIsA, full) && item.value.kind == NativeNode.Kind.STRING) {
                    String cls = item.value.stringValue;
                    Element isa = new Element(settings.name("_isa"));
                    isa.attribute("class", cls);
                    addDesc(isa, item.comment, settings, "the comment of class \"" + cls + "\"");
                    elem.content.add(isa);
                }
                writeIsA = false;
            } else if (NativeWriter.use(item.set, item.helpful, full)) {
                elem.content.add(
                        item.value.kind == NativeNode.Kind.OBJECT
                                ? objectElement(item, full, settings)
                                : valueElement(item, settings));
                writeIsA = true;
            }
        }
    }

    /** Adds the {@code desc} attribute of a comment, if comments are written and it is not empty. */
    private static void addDesc(Element elem, String comment, Settings settings, String what) {
        if (settings.comment && comment != null && !comment.isEmpty()) {
            checkCharacters(comment, what);
            elem.attribute("desc", comment);
        }
    }

    /** The element of the Object that is the value of {@code item}, written at Full {@code full}. */
    // C: xmlchan.c WriteObject (:12948-13084) and WriteBegin (:12156-12267).
    private static Element objectElement(NativeNode.Item item, int full, Settings settings) {
        NativeNode child = item.value.object;
        Element elem = new Element(settings.name(child.className));
        elem.attribute("label", item.key);
        if (!item.set) {
            elem.attribute("default", "true");
        }
        // C: xmlchan.c:12258 tests the usage comment's pointer alone, so an empty one is written.
        if (settings.comment && item.comment != null) {
            checkCharacters(item.comment, "the comment of \"" + item.key + "\"");
            elem.attribute("desc", item.comment);
        }
        // A class that caps Full for a nested Object writes it with Full -1 unless Full is positive.
        fill(elem, child, item.set, child.fullCapped && full <= 0 ? -1 : full, settings);
        return elem;
    }

    /** The {@code _attribute} element of the scalar value of {@code item}. */
    // C: xmlchan.c WriteInt (:12560), WriteInt64 (:12707), WriteDouble (:12269) and WriteString
    // (:13086).
    private static Element valueElement(NativeNode.Item item, Settings settings) {
        Element elem = new Element(settings.name("_attribute"));
        elem.attribute("name", item.key);
        NativeNode.Value value = item.value;
        String text;
        switch (value.kind) {
            case INT:
                text = Long.toString(value.intValue);
                break;
            case DOUBLE:
                text = value.doubleValue == AstObject.AST__BAD
                        ? BAD_STRING
                        : NativeWriter.formatDoubleG(value.doubleValue, NativeWriter.DBL_DIG);
                break;
            case STRING:
                if (settings.quoted) {
                    elem.attribute("quoted", "true");
                }
                text = value.stringValue;
                checkCharacters(text, "the value of \"" + item.key + "\"");
                break;
            case OBJECT:
            default:
                throw Ast.err(
                        AstException.AST__INTER,
                        WRITE + "Item \"" + item.key + "\" of kind " + value.kind
                                + " is not a scalar value (internal AST programming error).");
        }
        elem.attribute("value", text);
        addDesc(elem, item.comment, settings, "the comment of \"" + item.key + "\"");
        if (!item.set) {
            elem.attribute("default", "true");
        }
        return elem;
    }

    // ------------------------------------------------------------------
    // Cutting lines
    // ------------------------------------------------------------------

    /** No cut is allowed at the place. */
    static final byte NO_CUT = 0;

    /** A cut is allowed at the place, which is before white space outside every quoted value or after a closing quote. */
    private static final byte QUOTE_OR_SPACE = 1;

    /** A cut is allowed at the place, which is after the {@code >} that ends a tag or comment. */
    private static final byte AFTER_GT = 2;

    /**
     * Passes {@code line} to {@code sink} in pieces cut only where a line break is white space XML
     * ignores, each no longer than {@code mxlen} bytes of UTF-8 where such places allow, or whole
     * when {@code mxlen} is less than 1.
     *
     * <p>A place for a cut is allowed if a line feed there leaves every element, attribute name and
     * attribute value the same for an XML parser: before a white-space character outside every
     * quoted value (inside a tag, inside a comment or between elements), after the closing quote of
     * a value, and after the {@code >} that ends a tag or comment. So no cut falls inside a quoted
     * value, a name or other token of markup, or a character. Nor does one fall at the start of the
     * line, where it would make an empty piece, as C's does at an {@code mxlen} of 3 or less. The
     * line is taken to start outside markup, as each line of the text {@link #render} makes does.
     *
     * <p>Each cut is first chosen as C's does: when a piece reaches {@code mxlen - 2} bytes, at the
     * later of its last closing quote and its last white space, except that inside a quoted value
     * closed on the piece it is after that value; failing both after its last {@code >}; and
     * failing that where the count ran out. Only what lies on the current piece decides where it
     * ends, and a quoted value open where a piece ends is still open at the start of the next. Where
     * that place is allowed the cut is made there. Where it is not, the cut is at the last allowed
     * place on the piece that is after a closing quote or before white space; failing that at the
     * last allowed place on the piece after a {@code >}; failing both at the first allowed place
     * after the piece, so that the piece is longer than {@code mxlen}, as is any piece holding a
     * stretch of markup longer than {@code mxlen} with no allowed place inside it, such as an
     * attribute or a name; and the line ends where its text does.
     *
     * @throws IOException if {@code sink} throws it
     */
    // C: xmlchan.c OutputText (:6031-6195) chooses each cut; C makes it wherever it falls, which can
    // be inside a quoted value, a name or a character of several bytes, so that a parser given the
    // pieces as lines of a file reads other values or names, or refuses the text. Where C's cut is
    // allowed it is made as C makes it, so that a piece starts where C's does with C's state, and a
    // line every one of whose cuts C makes at an allowed place is cut as C cuts it. And when a cut
    // falls at the end of the text C reads on past it (:6180 then :6100), into the next line of the
    // document; the loop here stops at the end of the text.
    static void outputText(String line, int mxlen, LineSink sink) throws IOException {
        if (mxlen < 1) {
            sink.put(line);
            return;
        }
        byte[] bytes = line.getBytes(StandardCharsets.UTF_8);
        byte[] cuts = allowedCuts(bytes);
        // Positions are byte indexes, -1 for none; a quote is the quote character, -1 for none.
        // quoteAfter[i] is the quote C has open after byte i of the current piece.
        int[] quoteAfter = new int[bytes.length];
        int quote = -1;
        int spacequote = -1;
        int lastend = -1;
        int lastgt = -1;
        int lastspace = -1;
        int len = 0;
        int linestart = 0;
        int next = 0;
        while (next < bytes.length) {
            int c = next;
            next = c + 1;
            int ch = bytes[c] & 0xff;

            // Note whether this is inside a quoted value, the position of the last closing quote,
            // and the position after the last '>' outside a quoted value.
            if (quote < 0) {
                if (ch == '"' || ch == '\'') {
                    quote = ch;
                } else if (ch == '>') {
                    lastgt = c + 1;
                }
            } else if (ch == quote) {
                quote = -1;
                lastend = c;
            }
            quoteAfter[c] = quote;

            // Note the position of the last space and the quote open there.
            // ch is a byte, 0 to 255, so the cast keeps its value.
            if (CScan.isCSpace((char) ch)) {
                lastspace = c;
                spacequote = quote;
            }

            // C's cut, if one is due (C: :6139), and the quote open there, which the next piece
            // starts in.
            len++;
            if (len + 2 < mxlen) {
                continue;
            }
            int newquote = -1;
            int breakat;
            if (quote < 0 || lastend < 0) {
                if (lastend >= 0 && lastspace >= 0) {
                    if (lastend > lastspace) {
                        breakat = lastend + 1;
                    } else {
                        breakat = lastspace;
                        newquote = spacequote;
                    }
                } else if (lastend >= 0) {
                    breakat = lastend + 1;
                } else if (lastspace >= 0) {
                    breakat = lastspace;
                    newquote = spacequote;
                } else if (lastgt >= 0) {
                    breakat = lastgt;
                } else {
                    breakat = c;
                    newquote = quote;
                }
            } else {
                breakat = lastend + 1;
            }

            // An allowed cut in place of C's, and the quote C would have open there.
            if (breakat <= linestart || cuts[breakat] == NO_CUT) {
                breakat = allowedCut(cuts, linestart, c + 1);
                if (breakat <= c + 1) {
                    newquote = quoteAfter[breakat - 1];
                } else {
                    newquote = quote;
                    for (int i = c + 1; i < breakat; i++) {
                        newquote = cQuote(newquote, bytes[i] & 0xff);
                    }
                }
            }
            sink.put(new String(bytes, linestart, breakat - linestart, StandardCharsets.UTF_8));
            // C sets c to the cut, so the loop's increment passes over the byte at the cut. The
            // positions noted on the piece just written are forgotten.
            next = breakat + 1;
            linestart = breakat;
            if (breakat < bytes.length) {
                quoteAfter[breakat] = newquote;
            }
            len = 0;
            quote = newquote;
            lastend = -1;
            lastgt = -1;
            lastspace = -1;
        }
        if (linestart < bytes.length) {
            sink.put(new String(bytes, linestart, bytes.length - linestart, StandardCharsets.UTF_8));
        }
    }

    /** The quote C has open after the byte {@code ch}, with {@code quote} open before it; -1 for none. */
    private static int cQuote(int quote, int ch) {
        if (quote < 0) {
            return ch == '"' || ch == '\'' ? ch : -1;
        }
        return ch == quote ? -1 : quote;
    }

    /**
     * The cut of a piece starting at {@code linestart} whose cut, as C chooses it, is not allowed:
     * the last allowed place up to {@code end}, the end of the piece, that is after a closing quote
     * or before white space; failing that, the last allowed place up to {@code end} after a {@code
     * >}; failing both, the first allowed place after {@code end}, or the end of the line. {@code
     * cuts} gives the place allowed at each byte index, as {@link #allowedCuts} does.
     */
    private static int allowedCut(byte[] cuts, int linestart, int end) {
        int gt = -1;
        for (int p = end; p > linestart; p--) {
            if (cuts[p] == QUOTE_OR_SPACE) {
                return p;
            } else if (cuts[p] == AFTER_GT && gt < 0) {
                gt = p;
            }
        }
        if (gt >= 0) {
            return gt;
        }
        for (int p = end + 1; p < cuts.length; p++) {
            if (cuts[p] != NO_CUT) {
                return p;
            }
        }
        return cuts.length - 1;
    }

    /** Where a line, outside markup at its start, is read: between markup, in a tag, in a quoted value or in a comment. */
    private enum Lexed {
        TEXT,
        TAG,
        QUOTED,
        COMMENT
    }

    /**
     * The kind of cut allowed at each place of the line whose UTF-8 bytes are {@code bytes}, from
     * before its first byte to after its last: {@link #QUOTE_OR_SPACE} before a white-space
     * character outside every quoted value (XML 1.0 §2.3 [3] S) or after a closing quote, {@link
     * #AFTER_GT} after the {@code >} that ends a tag or comment, and {@link #NO_CUT} elsewhere,
     * before the first byte among them. The line holds only what {@link #render} writes: tags, whose
     * values are quoted and escaped, comments, and white space between them.
     */
    static byte[] allowedCuts(byte[] bytes) {
        byte[] cuts = new byte[bytes.length + 1];
        Lexed state = Lexed.TEXT;
        int quote = 0;
        int i = 0;
        while (i < bytes.length) {
            int ch = bytes[i] & 0xff;
            boolean space = ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r';
            switch (state) {
                case TEXT:
                    if (ch == '<' && startsWith(bytes, i, "<!--")) {
                        state = Lexed.COMMENT;
                        i += 4;
                        continue;
                    } else if (ch == '<') {
                        state = Lexed.TAG;
                    } else if (space && i > 0) {
                        cuts[i] = QUOTE_OR_SPACE;
                    }
                    break;
                case TAG:
                    if (ch == '"' || ch == '\'') {
                        state = Lexed.QUOTED;
                        quote = ch;
                    } else if (ch == '>') {
                        cuts[i + 1] = AFTER_GT;
                        state = Lexed.TEXT;
                    } else if (space) {
                        cuts[i] = QUOTE_OR_SPACE;
                    }
                    break;
                case QUOTED:
                    if (ch == quote) {
                        cuts[i + 1] = QUOTE_OR_SPACE;
                        state = Lexed.TAG;
                    }
                    break;
                case COMMENT:
                    if (startsWith(bytes, i, "-->")) {
                        cuts[i + 3] = AFTER_GT;
                        state = Lexed.TEXT;
                        i += 3;
                        continue;
                    } else if (space) {
                        cuts[i] = QUOTE_OR_SPACE;
                    }
                    break;
                default:
                    throw Ast.err(
                            AstException.AST__INTER,
                            "XmlWriter: Illegal state " + state + " encountered (AST internal programming error).");
            }
            i++;
        }
        return cuts;
    }

    /** Whether {@code bytes} holds the ASCII text {@code text} from index {@code at}. */
    private static boolean startsWith(byte[] bytes, int at, String text) {
        if (at + text.length() > bytes.length) {
            return false;
        }
        for (int k = 0; k < text.length(); k++) {
            if (bytes[at + k] != text.charAt(k)) {
                return false;
            }
        }
        return true;
    }
}
