package uk.ac.starlink.ast;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Reads XML text one item at a time for XmlChan: a start tag, end tag, comment, CDATA section,
 * processing instruction, XML declaration, document type declaration or run of character data.
 *
 * <p>What is accepted is what XML 1.0 (fifth edition) allows; namespaces are left to the element
 * reader, so a name is a qualified name as written and a namespace declaration an attribute like
 * any other. Line ends are normalised by {@link XmlInput}; character data and attribute values
 * have the five predefined entities and numeric character references decoded, and attribute
 * values are normalised as §3.3.3 requires; a character §2.2 forbids is refused wherever it is.
 *
 * <p>C reads XML with the state machine of {@code ReadContent} (xml.c:6037), which is not XML's
 * grammar. Each refusal here comes from a fault the grammar finds in one construct: a whole item
 * of markup, from its {@code <}, or, once the name of a start tag is read, one attribute, from
 * the character after the white space ending the name or after the previous attribute's closing
 * quote, through its own closing quote or the end of the tag. Where C refuses that construct, as
 * {@link XmlCRefusals} finds by running C's states over it, the refusal has C's status and text;
 * where C reads it, the refusal has the status C uses for that kind of fault and a message worded
 * as C's are. Character data C never refuses as such, and an attribute given twice C never checks.
 */
final class XmlTokenizer {

    /** The routine C names in the messages of a read. */
    private static final String READ = "astRead(XmlChan): ";

    /** The C state of a construct starting at {@code <}: the state for the character after it. */
    private static final int C_MARKUP = 2;

    /** The C state of an attribute of a start tag. */
    private static final int C_ATTRIBUTE = 12;

    /** No C state: character data, which C never refuses as such. */
    private static final int C_NONE = -1;

    /** The text of an XML declaration after its {@code xml}: XML 1.0 [23] to [32]. */
    private static final Pattern XML_DECL =
            Pattern.compile("[ \t\n]+version[ \t\n]*=[ \t\n]*(\"1\\.[0-9]+\"|'1\\.[0-9]+')"
                    + "([ \t\n]+encoding[ \t\n]*=[ \t\n]*(\"[A-Za-z][-A-Za-z0-9._]*\"|'[A-Za-z][-A-Za-z0-9._]*'))?"
                    + "([ \t\n]+standalone[ \t\n]*=[ \t\n]*(\"(yes|no)\"|'(yes|no)'))?[ \t\n]*");

    /** The characters of a public identifier other than letters and digits: XML 1.0 [13]. */
    private static final String PUBID_PUNCTUATION = " \n-'()+,./:=?;!*#@$_%";

    /** Where a document type declaration read next would be, as the element reader knows it. */
    enum DoctypePlace {
        /** In the prologue before any other, where XML 1.0 [22] allows one. */
        ALLOWED,
        /** Inside or after the root element, where XML 1.0 [1], [27] and [43] allow none. */
        IN_BODY,
        /** After another, where XML 1.0 [22] allows none. */
        REPEATED
    }

    private final XmlInput in;
    private final XmlInput.LineSource src;

    /** The tag C quotes for the element whose content is being read, or null outside every element. */
    private final String enclosingTag;

    /** Where a document type declaration read would be. */
    private final DoctypePlace doctypePlace;

    /** The item as written so far, line ends normalised. */
    @SuppressWarnings("PMD.AvoidStringBufferField") // a tokenizer reads one item and is dropped
    private final StringBuilder raw = new StringBuilder();

    /** The character last read, a code point, or -1 at the end of the text. */
    private int cur;

    /** The C state at the start of the construct being read: {@link #C_MARKUP}, {@link #C_ATTRIBUTE} or {@link #C_NONE}. */
    private int cState = C_NONE;

    /** The index in {@link #raw} of the first character of that construct C reads in {@link #cState}. */
    private int cFrom;

    private XmlTokenizer(XmlInput in, XmlInput.LineSource src, String enclosingTag, DoctypePlace doctypePlace) {
        this.in = in;
        this.src = src;
        this.enclosingTag = enclosingTag;
        this.doctypePlace = doctypePlace;
    }

    /**
     * The next item of the text, or null at the end of the text.
     *
     * @param in the text not yet read
     * @param src the source of further lines of the text
     * @param enclosingTag the start tag C's messages quote as the element whose content is being read,
     *     as {@code astXmlGetTag} formats it before this item is read, or null outside every element;
     *     a fault among a start tag's attributes, read after C has added the new element to the
     *     enclosing one, quotes it ending {@code >} where it ends {@code />}
     * @param doctypePlace where a document type declaration, if the item is one, would be; one
     *     anywhere but {@link DoctypePlace#ALLOWED} is refused from its {@code <!D}
     * @throws AstException if the item is not well-formed XML
     * @throws IOException if the source fails
     */
    static XmlToken next(XmlInput in, XmlInput.LineSource src, String enclosingTag, DoctypePlace doctypePlace)
            throws IOException {
        return new XmlTokenizer(in, src, enclosingTag, doctypePlace).item();
    }

    private XmlToken item() throws IOException {
        int c = in.peek(src);
        if (c < 0) {
            return null;
        }
        if (c != '<') {
            return text();
        }
        advance();
        cState = C_MARKUP;
        cFrom = 1;
        advance();
        if (cur == '?') {
            return pi();
        } else if (cur == '!') {
            return bang();
        } else if (cur == '/') {
            return endTag();
        } else {
            return startTag();
        }
    }

    // ------------------------------------------------------------------
    // The items, by XML 1.0's grammar
    // ------------------------------------------------------------------

    /** Character data, up to the next {@code <} or the end of the text: XML 1.0 [14], [43], [66], [68]. */
    private XmlToken text() throws IOException {
        StringBuilder text = new StringBuilder();
        int brackets = 0;
        while (in.peek(src) >= 0 && in.peek(src) != '<') {
            int at = raw.length();
            advance();
            if (cur == '&') {
                String ref = reference();
                if (ref == null) {
                    throw fault(
                            AstException.AST__XMLWF,
                            READ + "Illegal XML reference \"" + raw.substring(at) + "\" encountered" + within() + ".");
                }
                text.append(ref);
                brackets = 0;
            } else if (cur == '>' && brackets >= 2) {
                throw fault(
                        AstException.AST__XMLWF,
                        READ + "Illegal XML character data \"]]>\" encountered" + within() + ".");
            } else {
                brackets = cur == ']' ? brackets + 1 : 0;
                text.appendCodePoint(cur);
            }
        }
        return token(XmlToken.Kind.TEXT, null, Collections.<String[]>emptyList(), false, text.toString());
    }

    /** A start tag or empty-element tag, after its {@code <}: XML 1.0 [40], [41], [44]. */
    private XmlToken startTag() throws IOException {
        if (cur < 0 || !isNameStartChar(cur)) {
            throw markupFault();
        }
        String name = readName();
        List<String[]> attributes = new ArrayList<>();
        Set<String> names = new HashSet<>();
        // C makes the element at the white space ending the name (xml.c:6430), then reads
        // attributes in state 12.
        boolean spaced = isS(cur);
        if (spaced) {
            cState = C_ATTRIBUTE;
            cFrom = raw.length();
            skipS();
        }
        while (cur >= 0 && cur != '>' && cur != '/') {
            if (!spaced || !isNameStartChar(cur)) {
                throw markupFault();
            }
            attributes.add(attribute(names));
            spaced = skipS();
        }
        boolean empty = cur == '/';
        if (empty) {
            advance();
        }
        if (cur != '>') {
            throw markupFault();
        }
        return token(XmlToken.Kind.START, name, attributes, empty, null);
    }

    /**
     * An attribute starting at {@link #cur}, a name start character, through its closing quote, the
     * character after which is left in {@link #cur}: its name, its normalised value (XML 1.0 [41],
     * [10], §3.3.3) and its value as written. Its name is added to {@code names}, the names of the
     * tag's attributes before it, and it is refused if it is there already.
     */
    private String[] attribute(Set<String> names) throws IOException {
        String name = readName();
        skipS();
        if (cur != '=') {
            throw markupFault();
        }
        advance();
        skipS();
        if (cur != '"' && cur != '\'') {
            throw valueFault(name);
        }
        int quote = cur;
        int valueAt = raw.length();
        StringBuilder value = new StringBuilder();
        while (true) {
            advance();
            if (cur == quote) {
                break;
            } else if (cur < 0 || cur == '<') {
                throw valueFault(name);
            } else if (cur == '&') {
                String ref = reference();
                if (ref == null) {
                    throw valueFault(name);
                }
                value.append(ref);
            } else {
                value.appendCodePoint(isS(cur) ? ' ' : cur);
            }
        }
        if (!names.add(name)) {
            // XML 1.0 WFC Unique Att Spec, which C never checks: it keeps the last.
            throw Ast.err(
                    AstException.AST__XMLWF,
                    READ + "Repeated attribute \"" + name + "\" in XML tag \"" + raw + "...\".");
        }
        String written = raw.substring(valueAt, raw.length() - 1);
        cState = C_ATTRIBUTE;
        cFrom = raw.length();
        advance();
        return new String[] {name, value.toString(), written};
    }

    /** An end tag, after its {@code </}: XML 1.0 [42]. */
    private XmlToken endTag() throws IOException {
        advance();
        if (cur < 0 || !isNameStartChar(cur)) {
            throw markupFault();
        }
        String name = readName();
        skipS();
        if (cur != '>') {
            throw markupFault();
        }
        return token(XmlToken.Kind.END, name, Collections.<String[]>emptyList(), false, null);
    }

    /** A processing instruction or the XML declaration, after its {@code <?}: XML 1.0 [16], [17], [23]. */
    private XmlToken pi() throws IOException {
        advance();
        if (cur < 0 || !isNameStartChar(cur)) {
            throw targetFault();
        }
        String target = readName();
        if ("xml".equals(target)) {
            return declaration();
        }
        if ("xml".equalsIgnoreCase(target)) {
            throw targetFault();
        }
        if (cur == '?') {
            advance();
            if (cur != '>') {
                throw targetFault();
            }
            return token(XmlToken.Kind.PI, target, Collections.<String[]>emptyList(), false, "");
        }
        if (!isS(cur)) {
            throw targetFault();
        }
        skipS();
        return token(XmlToken.Kind.PI, target, Collections.<String[]>emptyList(), false, piData());
    }

    /** The XML declaration, after its {@code <?xml}: XML 1.0 [23] to [32]. */
    private XmlToken declaration() throws IOException {
        String data = piData();
        if (!XML_DECL.matcher(data).matches()) {
            throw fault(
                    AstException.AST__XMLWF,
                    READ + "Illegal XML declaration \"" + raw + "\" encountered" + within() + ".");
        }
        int start = 0;
        while (isS(data.charAt(start))) {
            start++;
        }
        return token(XmlToken.Kind.DECLARATION, "xml", Collections.<String[]>emptyList(), false, data.substring(start));
    }

    /** The text of a processing instruction from {@link #cur} up to its {@code ?>}, which is read. */
    private String piData() throws IOException {
        StringBuilder data = new StringBuilder();
        while (true) {
            if (cur < 0) {
                throw markupFault();
            }
            if (cur == '?') {
                advance();
                if (cur == '>') {
                    return data.toString();
                }
                data.append('?');
            } else {
                data.appendCodePoint(cur);
                advance();
            }
        }
    }

    /** A comment, CDATA section or document type declaration, after its {@code <!}. */
    private XmlToken bang() throws IOException {
        advance();
        if (cur == '-') {
            advance();
            if (cur != '-') {
                throw markupFault();
            }
            return comment();
        } else if (cur == '[') {
            expectRest("[CDATA[");
            return cdata();
        } else if (cur == 'D') {
            if (doctypePlace != DoctypePlace.ALLOWED) {
                throw misplacedDoctype();
            }
            expectRest("DOCTYPE");
            return doctype();
        } else {
            throw markupFault();
        }
    }

    /** A comment, after its {@code <!--}: XML 1.0 [15]. */
    private XmlToken comment() throws IOException {
        StringBuilder text = new StringBuilder();
        while (true) {
            advance();
            if (cur < 0) {
                throw markupFault();
            }
            if (cur == '-') {
                advance();
                if (cur == '-') {
                    advance();
                    if (cur == '>') {
                        return token(
                                XmlToken.Kind.COMMENT, null, Collections.<String[]>emptyList(), false, text.toString());
                    }
                    throw cur < 0
                            ? markupFault()
                            : fault(
                                    AstException.AST__XMLCM,
                                    READ + "Illegal XML comment \"" + raw + "...\" encountered" + within() + ".");
                }
                if (cur < 0) {
                    throw markupFault();
                }
                text.append('-');
            }
            text.appendCodePoint(cur);
        }
    }

    /** A CDATA section, after its {@code <![CDATA[}: XML 1.0 [18] to [21]. */
    private XmlToken cdata() throws IOException {
        StringBuilder text = new StringBuilder();
        while (true) {
            advance();
            if (cur < 0) {
                throw markupFault();
            }
            text.appendCodePoint(cur);
            int n = text.length();
            if (n >= 3 && text.charAt(n - 1) == '>' && text.charAt(n - 2) == ']' && text.charAt(n - 3) == ']') {
                text.setLength(n - 3);
                return token(XmlToken.Kind.CDATA, null, Collections.<String[]>emptyList(), false, text.toString());
            }
        }
    }

    /**
     * A document type declaration where one may be, after its {@code <!DOCTYPE}: XML 1.0 [28], [75].
     * An internal subset is read as C reads it and passed to the reader, which refuses it after
     * checking the declaration's name.
     */
    private XmlToken doctype() throws IOException {
        advance();
        if (!isS(cur)) {
            throw markupFault();
        }
        skipS();
        if (cur < 0) {
            throw markupFault();
        }
        int nameAt = raw.length() - Character.charCount(cur);
        if (!isNameStartChar(cur)) {
            throw doctypeNameFault(nameAt);
        }
        String name = readName();
        if (cur >= 0 && !isS(cur) && cur != '[' && cur != '>') {
            throw doctypeNameFault(nameAt);
        }
        if (skipS() && (cur == 'S' || cur == 'P')) {
            externalId();
            skipS();
        }
        if (cur == '[') {
            // C reads the internal subset through a ']' outside quotes, and then white space and the
            // '>' (xml.c:6660, :6692), which is where the declaration ends: Java does not read the
            // declarations of a subset it refuses.
            int subsetAt = raw.length();
            AstException c = cRefusal();
            if (c != null) {
                throw c;
            } else if (raw.length() == subsetAt) {
                // C ended the declaration at a '>' in a literal before the '[' (std-doctype-literal-gt)
                // and read no subset, so gives no end for it.
                throw Ast.err(AstException.AST__XMLWF, internalSubsetMessage(raw.toString()));
            }
            return token(
                    XmlToken.Kind.DOCTYPE,
                    name,
                    Collections.<String[]>emptyList(),
                    false,
                    raw.substring(subsetAt, raw.length() - 1));
        }
        if (cur != '>') {
            throw markupFault();
        }
        return token(XmlToken.Kind.DOCTYPE, name, Collections.<String[]>emptyList(), false, null);
    }

    /**
     * An external identifier starting at {@link #cur}, {@code S} or {@code P}, the character after
     * which is left in {@link #cur}: XML 1.0 [75], [11], [12].
     */
    private void externalId() throws IOException {
        boolean pub = cur == 'P';
        expectRest(pub ? "PUBLIC" : "SYSTEM");
        advance();
        if (!skipS()) {
            throw markupFault();
        }
        if (pub) {
            literal(true);
            if (!skipS()) {
                throw markupFault();
            }
        }
        literal(false);
    }

    /** A quoted literal starting at {@link #cur}, the character after which is left in {@link #cur}. */
    private void literal(boolean pubid) throws IOException {
        if (cur != '"' && cur != '\'') {
            throw markupFault();
        }
        int quote = cur;
        while (true) {
            advance();
            if (cur == quote) {
                break;
            } else if (cur < 0 || (pubid && !isPubidChar(cur))) {
                throw markupFault();
            }
        }
        advance();
    }

    /**
     * The rest of a reference after its {@code &}, through its {@code ;}: the character it stands
     * for, or null if it is not a reference to a legal character (XML 1.0 [66], WFC Legal
     * Character) or to one of the five predefined entities (§4.6, WFC Entity Declared).
     */
    private String reference() throws IOException {
        advance();
        if (cur == '#') {
            advance();
            int radix = 10;
            if (cur == 'x') {
                radix = 16;
                advance();
            }
            int value = 0;
            boolean any = false;
            int d;
            while ((d = digit(cur, radix)) >= 0) {
                value = Math.min(value * radix + d, Character.MAX_CODE_POINT + 1);
                any = true;
                advance();
            }
            return any && cur == ';' && isChar(value) ? new String(Character.toChars(value)) : null;
        }
        if (cur < 0 || !isNameStartChar(cur)) {
            return null;
        }
        String name = readName();
        if (cur != ';') {
            return null;
        }
        switch (name) {
            case "lt":
                return "<";
            case "gt":
                return ">";
            case "amp":
                return "&";
            case "apos":
                return "'";
            case "quot":
                return "\"";
            default:
                return null;
        }
    }

    // ------------------------------------------------------------------
    // Reading
    // ------------------------------------------------------------------

    /**
     * Reads the next character into {@link #cur} and {@link #raw}: a code point, a surrogate pair
     * read as one, or -1 at the end of the text.
     *
     * @throws AstException if the character is one XML 1.0 [2] forbids
     */
    private void advance() throws IOException {
        int c = in.next(src);
        if (c < 0) {
            cur = -1;
            return;
        }
        raw.append((char) c);
        if (Character.isHighSurrogate((char) c)) {
            int d = in.peek(src);
            if (d >= 0 && Character.isLowSurrogate((char) d)) {
                in.next(src);
                raw.append((char) d);
                c = Character.toCodePoint((char) c, (char) d);
            }
        }
        cur = c;
        if (!isChar(c)) {
            throw fault(
                    AstException.AST__XMLWF,
                    READ + String.format(Locale.ROOT, "Illegal character U+%04X encountered", c) + within() + ".");
        }
    }

    /** Reads a name starting at {@link #cur}, a name start character, leaving the character after it in {@link #cur}. */
    private String readName() throws IOException {
        StringBuilder name = new StringBuilder();
        do {
            name.appendCodePoint(cur);
            advance();
        } while (cur >= 0 && isNameChar(cur));
        return name.toString();
    }

    /** Reads past white space from {@link #cur}: whether there was any. */
    private boolean skipS() throws IOException {
        boolean any = false;
        while (isS(cur)) {
            advance();
            any = true;
        }
        return any;
    }

    /** Reads the characters of {@code word} after the first, which is {@link #cur}, each of which must be the next. */
    private void expectRest(String word) throws IOException {
        for (int i = 1; i < word.length(); i++) {
            advance();
            if (cur != word.charAt(i)) {
                throw markupFault();
            }
        }
    }

    private XmlToken token(XmlToken.Kind kind, String name, List<String[]> attributes, boolean empty, String text) {
        return new XmlToken(kind, name, attributes, empty, text, raw.toString());
    }

    // ------------------------------------------------------------------
    // Refusals
    // ------------------------------------------------------------------

    /**
     * The refusal of a fault in the construct being read: C's, if C refuses the construct, or one
     * with {@code status} and {@code message}.
     */
    private AstException fault(int status, String message) throws IOException {
        return fault(status, () -> message);
    }

    /**
     * The refusal of a fault in the construct being read: C's, if C refuses the construct, or one
     * with {@code status} and {@code message}, made once C has read the construct through.
     */
    private AstException fault(int status, Supplier<String> message) throws IOException {
        AstException c = cState == C_NONE ? null : cRefusal();
        return c != null ? c : Ast.err(status, message.get());
    }

    /**
     * The refusal of a document type declaration where none may be, a fault XML's grammar finds at
     * the {@code D} of its {@code <!D}: C's refusal of the declaration if C refuses it, and otherwise
     * C's refusal of where it is once C has read it through (xml.c:6985, :6991), which quotes the
     * declaration as C ends it and words it "An DOCTYPE" as C does.
     */
    private AstException misplacedDoctype() throws IOException {
        if (doctypePlace == DoctypePlace.IN_BODY) {
            return fault(
                    AstException.AST__XMLWF,
                    () -> READ + "An DOCTYPE tag \"" + raw + "\" was encountered within the body of the document.");
        } else if (doctypePlace == DoctypePlace.REPEATED) {
            return fault(AstException.AST__XMLWF, READ + "Multiple DOCTYPE tags encountered.");
        } else {
            throw Ast.err(
                    AstException.AST__INTER,
                    "XmlTokenizer: Unexpected DOCTYPE place " + doctypePlace + " (AST internal programming error).");
        }
    }

    /** The refusal of a fault in markup's structure, or of the end of the text inside markup. */
    private AstException markupFault() throws IOException {
        if (cur < 0) {
            return fault(AstException.AST__XMLWF, endOfText());
        }
        return fault(AstException.AST__XMLWF, READ + "Illegal XML tag \"" + raw + "...\" encountered" + within() + ".");
    }

    /** The refusal of a fault in the value of attribute {@code name}, as C words that at xml.c:6556. */
    private AstException valueFault(String name) throws IOException {
        if (cur < 0) {
            return markupFault();
        }
        return fault(
                AstException.AST__XMLWF,
                READ + "Illegal value for attribute \"" + name + "\" in XML tag \"" + raw + "...\".");
    }

    /**
     * The refusal of a processing instruction's target, quoting the target as C reads it: up to the
     * first white space or the {@code ?>} ending the instruction.
     */
    private AstException targetFault() throws IOException {
        if (cur < 0) {
            return markupFault();
        }
        return fault(AstException.AST__XMLPT, () -> {
            int end = 2;
            while (end < raw.length() && !isS(raw.charAt(end)) && raw.indexOf("?>", end) != end) {
                end++;
            }
            return piTargetMessage(raw.substring(2, end), parentTag());
        });
    }

    /** The refusal of a document type declaration's name, which starts at {@code raw[nameAt]}. */
    private AstException doctypeNameFault(int nameAt) throws IOException {
        return fault(AstException.AST__XMLNM, () -> {
            int end = nameAt;
            while (end < raw.length() && !isS(raw.charAt(end)) && raw.charAt(end) != '[' && raw.charAt(end) != '>') {
                end++;
            }
            return READ + "The illegal XML DOCTYPE name \"" + raw.substring(nameAt, end) + "\" was encountered.";
        });
    }

    /**
     * C's message for the end of the text inside markup (xml.c:6253, :6259), the markup being all
     * of {@link #raw}.
     */
    private String endOfText() {
        return endOfTextMessage(parentTag(), raw);
    }

    /**
     * C's message for the end of the text inside the markup {@code markup} (xml.c:6253, :6259),
     * inside the element whose tag C quotes as {@code parent}, or outside every element if that is
     * null.
     */
    static String endOfTextMessage(String parent, CharSequence markup) {
        return parent != null
                ? endOfContentMessage(parent)
                : READ + "End of XML input text reached whilst reading the document epilogue (\"" + markup + "\").";
    }

    /**
     * C's message for the end of the text inside the element whose start tag is {@code startTag},
     * between items or inside markup (xml.c:6253).
     */
    static String endOfContentMessage(String startTag) {
        return READ + "End of XML input text reached whilst reading the content of element " + startTag + ".";
    }

    /**
     * The message refusing the processing instruction target {@code target}, inside the element
     * whose start tag is {@code enclosingTag} or, if that is null, outside every element.
     */
    static String piTargetMessage(String target, String enclosingTag) {
        return READ + "Illegal XML PI target \"" + target + "\" encountered" + withinElement(enclosingTag) + ".";
    }

    /** The message refusing a document type declaration, {@code doctype} as written, that has an internal subset. */
    static String internalSubsetMessage(String doctype) {
        return READ + "Unsupported internal subset found in XML DOCTYPE tag \"" + doctype + "\".";
    }

    /** " within element" and the tag of the enclosing element, as C words it, or nothing outside every element. */
    private String within() {
        return withinElement(parentTag());
    }

    /** " within element" and {@code parent}, as C words it, or nothing for no parent. */
    static String withinElement(String parent) {
        return parent == null ? "" : " within element " + parent;
    }

    /**
     * The tag of the enclosing element as C formats it while reading the construct: among a start
     * tag's attributes, C has added the new element to it, so that it ends {@code >} rather than
     * {@code />}.
     */
    private String parentTag() {
        if (enclosingTag == null || cState != C_ATTRIBUTE || !enclosingTag.endsWith("/>")) {
            return enclosingTag;
        }
        return enclosingTag.substring(0, enclosingTag.length() - 2) + ">";
    }

    /** C's refusal of the construct being read, or null if C reads it without one. */
    private AstException cRefusal() throws IOException {
        return XmlCRefusals.refusal(in, src, raw, cState, cFrom, enclosingTag, parentTag());
    }

    // ------------------------------------------------------------------
    // Characters and bytes
    // ------------------------------------------------------------------

    /** Whether {@code c} is a character XML 1.0 [2] allows. */
    private static boolean isChar(int c) {
        return c == 0x9
                || c == 0xa
                || c == 0xd
                || (c >= 0x20 && c <= 0xd7ff)
                || (c >= 0xe000 && c <= 0xfffd)
                || (c >= 0x10000 && c <= Character.MAX_CODE_POINT);
    }

    /** Whether {@code c} is white space, XML 1.0 [3]. */
    private static boolean isS(int c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r';
    }

    /** Whether {@code c} may start a name, XML 1.0 [4]. */
    static boolean isNameStartChar(int c) {
        return c == ':'
                || (c >= 'A' && c <= 'Z')
                || c == '_'
                || (c >= 'a' && c <= 'z')
                || (c >= 0xc0 && c <= 0xd6)
                || (c >= 0xd8 && c <= 0xf6)
                || (c >= 0xf8 && c <= 0x2ff)
                || (c >= 0x370 && c <= 0x37d)
                || (c >= 0x37f && c <= 0x1fff)
                || (c >= 0x200c && c <= 0x200d)
                || (c >= 0x2070 && c <= 0x218f)
                || (c >= 0x2c00 && c <= 0x2fef)
                || (c >= 0x3001 && c <= 0xd7ff)
                || (c >= 0xf900 && c <= 0xfdcf)
                || (c >= 0xfdf0 && c <= 0xfffd)
                || (c >= 0x10000 && c <= 0xeffff);
    }

    /** Whether {@code c} may follow the first character of a name, XML 1.0 [4a]. */
    private static boolean isNameChar(int c) {
        return isNameStartChar(c)
                || c == '-'
                || c == '.'
                || (c >= '0' && c <= '9')
                || c == 0xb7
                || (c >= 0x300 && c <= 0x36f)
                || (c >= 0x203f && c <= 0x2040);
    }

    /** Whether {@code c} may appear in a public identifier, XML 1.0 [13]. */
    private static boolean isPubidChar(int c) {
        return (c >= 'a' && c <= 'z')
                || (c >= 'A' && c <= 'Z')
                || (c >= '0' && c <= '9')
                || PUBID_PUNCTUATION.indexOf(c) >= 0;
    }

    /** The value of ASCII digit {@code c} in base {@code radix}, 10 or 16, or -1. */
    private static int digit(int c, int radix) {
        if (c >= '0' && c <= '9') {
            return c - '0';
        } else if (radix == 16 && c >= 'a' && c <= 'f') {
            return c - 'a' + 10;
        } else if (radix == 16 && c >= 'A' && c <= 'F') {
            return c - 'A' + 10;
        } else {
            return -1;
        }
    }
}
