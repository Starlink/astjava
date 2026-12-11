package uk.ac.starlink.ast;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * C's reading of the XML that XmlChan's tokenizer reads, for C's refusals of it: the states of
 * {@code ReadContent} (xml.c:6037), run over a construct the tokenizer has found a fault in, give
 * C's refusal of the construct, if C refuses it, and the checks C makes of the names it reads give
 * C's message for a name C refuses.
 *
 * <p>C reads text as bytes, so the states run over the UTF-8 bytes of the text, and the messages
 * are built from bytes, each held as one char, and decoded once made.
 */
final class XmlCRefusals {

    /** The routine C names in the messages of a read. */
    private static final String READ = "astRead(XmlChan): ";

    private final XmlInput in;
    private final XmlInput.LineSource src;

    /** The item as written so far, which more of the text is read into as C reads on. */
    @SuppressWarnings("PMD.AvoidStringBufferField") // the tokenizer's, for one refusal
    private final StringBuilder raw;

    /** The tag C quotes for the element whose content is being read, or null outside every element. */
    private final String enclosingTag;

    /** That tag as C formats it while reading the construct. */
    private final String parent;

    private XmlCRefusals(XmlInput in, XmlInput.LineSource src, StringBuilder raw, String enclosingTag, String parent) {
        this.in = in;
        this.src = src;
        this.raw = raw;
        this.enclosingTag = enclosingTag;
        this.parent = parent;
    }

    /**
     * C's refusal of the construct the tokenizer is reading, or null if C reads it without one: C's
     * states run over the construct as {@code ReadContent} (xml.c:6037) runs them, byte by byte over
     * its UTF-8 form, from state {@code cState} at {@code raw[cFrom]}, through the rest of {@code raw}
     * and then the text after it, which is read into {@code raw} as C reads it, up to the end of the
     * construct. The construct ends where C next reaches state 0, 12 or 200; refusals that depend on
     * where the item is in the document are the reader's.
     *
     * <p>C's checks on the item it makes are included wherever C would make it: {@code CheckName}
     * through {@code InitXmlElement}, {@code InitXmlAttribute} and {@code InitXmlNamespace}, {@code
     * CheckPrefName}, {@code InitXmlCom} and {@code InitXmlPI}. C makes no comment or PI from an
     * element it is passing over, so never checks one there; their refusal is C's all the same.
     *
     * @param in the text not yet read
     * @param src the source of further lines of the text
     * @param raw the item as written so far, line ends normalised, which ends in the construct
     * @param cState the C state at the start of the construct: 2 after a {@code <}, or 12 for an
     *     attribute of a start tag
     * @param cFrom the index in {@code raw} of the first character of the construct C reads in
     *     {@code cState}, after the {@code <} or the white space or quote before the attribute
     * @param enclosingTag the tag C quotes for the element whose content is being read, or null
     *     outside every element
     * @param parent that tag as C formats it while reading the construct
     */
    static AstException refusal(
            XmlInput in,
            XmlInput.LineSource src,
            StringBuilder raw,
            int cState,
            int cFrom,
            String enclosingTag,
            String parent)
            throws IOException {
        return new XmlCRefusals(in, src, raw, enclosingTag, parent).run(cState, cFrom);
    }

    /** C's states run from {@code cState} at {@code raw[cFrom]}, as {@link #refusal} describes. */
    private AstException run(int cState, int cFrom) throws IOException {
        CBytes source = new CBytes(cFrom);
        StringBuilder msg = new StringBuilder(b(raw.substring(0, cFrom)));
        StringBuilder text1 = null;
        int state = cState;
        // The character before the construct: '<', a quote or white space, none of which the first
        // state consults; lc2 is consulted only two characters into a comment or CDATA section.
        int lc = raw.charAt(cFrom - 1);
        int lc2 = 0;
        int quoted = 0;
        while (true) {
            int c = source.read();
            if (c < 0) {
                // xml.c:6253, :6259; C's msg is the whole of raw by now.
                return Ast.err(AstException.AST__XMLWF, XmlTokenizer.endOfTextMessage(parent, raw));
            }
            msg.append((char) c);
            switch (state) {
                case 2:
                    // xml.c:6347, a character after '<'.
                    if (c == '>') {
                        return cErr(
                                AstException.AST__XMLWF,
                                b(READ + "Illegal XML tag \"<>\" encountered" + within() + "."));
                    } else if (c == '?') {
                        state = 3;
                    } else if (c == '!') {
                        state = 4;
                    } else if (c == '/') {
                        state = 5;
                    } else {
                        state = 6;
                        text1 = append(text1, c);
                    }
                    break;
                case 3:
                    // xml.c:6383, a PI target.
                    if (c == '>' && lc == '?') {
                        if (text1 != null) {
                            text1.setLength(text1.length() - 1);
                        }
                        return endOfPi(text1, msg);
                    } else if (CScan.isCSpace((char) c)) {
                        state = 7;
                    } else {
                        text1 = append(text1, c);
                    }
                    break;
                case 4:
                    // xml.c:6395, a character after "<!".
                    if (c == '-') {
                        state = 8;
                    } else if (c == 'D') {
                        state = 16;
                        text1 = new StringBuilder("<!D");
                    } else if (c == '[') {
                        state = 9;
                        text1 = new StringBuilder("<![");
                    } else {
                        return startingWith("<!" + (char) c);
                    }
                    break;
                case 5:
                    // xml.c:6417, an end tag.
                    if (c == '>') {
                        return endOfEndTag(text1, msg);
                    }
                    text1 = append(text1, c);
                    break;
                case 6:
                    // xml.c:6426, an element's name; text1 holds the character state 2 stored.
                    if (c == '>' || CScan.isCSpace((char) c)) {
                        return endOfName(text1);
                    } else if (c != '/') {
                        text1.append((char) c);
                    }
                    break;
                case 7:
                    // xml.c:6437, a PI's text, which C refuses nothing in.
                    if (c == '>' && lc == '?') {
                        return endOfPi(text1, msg);
                    }
                    break;
                case 8:
                    // xml.c:6446, a character after "<!-".
                    if (c != '-') {
                        return startingWith("<!-" + (char) c);
                    }
                    state = 10;
                    break;
                case 9:
                    // xml.c:6462, "<![" and up to ten bytes in all.
                    if (c == '[' && "<![CDATA".contentEquals(text1)) {
                        state = 11;
                    } else if (c != '[' && text1.length() < 10) {
                        text1.append((char) c);
                    } else {
                        return startingWith(text1.toString() + (char) c);
                    }
                    break;
                case 10:
                    // xml.c:6500, a comment's text.
                    if (c == '>' && lc == '-' && lc2 == '-') {
                        if (text1 == null) {
                            // "<!-->": C writes through a null pointer, and fails without a refusal.
                            return null;
                        }
                        // C ends the text two bytes back; for "<!--->" that is before the string,
                        // which it leaves as it is.
                        if (text1.length() >= 2) {
                            text1.setLength(text1.length() - 2);
                        }
                        return endOfComment(text1);
                    }
                    text1 = append(text1, c);
                    break;
                case 11:
                    // xml.c:6509, a CDATA section's text, which C refuses nothing in.
                    if (c == '>' && lc == ']' && lc2 == ']') {
                        return null;
                    }
                    break;
                case 12:
                    // xml.c:6519, an attribute's name or the end of the tag.
                    if (c == '=') {
                        state = 13;
                    } else if (c == '>') {
                        if (text1 == null) {
                            return null;
                        }
                        // C's message within an element has two spaces before the quote.
                        return cErr(
                                AstException.AST__XMLWF,
                                parent != null
                                        ? b(READ + "Illegal XML tag  \"")
                                                + msg
                                                + b("...\" encountered within element " + parent + ".")
                                        : b(READ + "Illegal XML tag \"") + msg + b("...\" encountered."));
                    } else if ((text1 != null || !CScan.isCSpace((char) c)) && c != '/') {
                        text1 = append(text1, c);
                    }
                    break;
                case 13:
                case 14:
                case 15:
                    // xml.c:6548, :6563, :6578, an attribute's value. C passes a null name to the
                    // message where the value had none; the name is empty here.
                    if (state == 13 && (c == '"' || c == '\'')) {
                        state = c == '"' ? 14 : 15;
                    } else if (state != 13 && c == (state == 14 ? '"' : '\'')) {
                        return endOfAttribute(text1, msg);
                    } else if (c == '>') {
                        return cErr(
                                AstException.AST__XMLWF,
                                b(READ + "Illegal value for attribute \"")
                                        + (text1 == null ? "" : text1)
                                        + b("\" in XML tag \"")
                                        + msg
                                        + b("...\"."));
                    }
                    break;
                case 16:
                    // xml.c:6592, "<!D" and up to fifteen bytes in all.
                    if (CScan.isCSpace((char) c) && "<!DOCTYPE".contentEquals(text1)) {
                        state = 17;
                    } else if (!CScan.isCSpace((char) c) && text1.length() < 15) {
                        text1.append((char) c);
                    } else {
                        return startingWith(text1.toString() + (char) c);
                    }
                    break;
                case 17:
                    // xml.c:6627, the start of the DOCTYPE's name.
                    if (!CScan.isCSpace((char) c)) {
                        state = 18;
                    }
                    break;
                case 18:
                    // xml.c:6634, the DOCTYPE's name.
                    if (CScan.isCSpace((char) c)) {
                        state = 19;
                    } else if (c == '>') {
                        return null;
                    }
                    break;
                case 19:
                case 21:
                    // xml.c:6645, :6682, after the name: an external identifier, the internal
                    // subset or the end.
                    if (c == '[') {
                        state = 20;
                    } else if (c == '>') {
                        return null;
                    } else if (!CScan.isCSpace((char) c)) {
                        state = 21;
                    }
                    break;
                case 20:
                    // xml.c:6660, the internal subset, through a ']' outside quotes.
                    if ((c == '\'' || c == '"') && (quoted == 0 || quoted == c)) {
                        quoted = quoted == 0 ? c : 0;
                    } else if (quoted == 0 && c == ']') {
                        state = 22;
                    }
                    break;
                case 22:
                    // xml.c:6692, after the internal subset.
                    if (c == '>') {
                        return null;
                    } else if (!CScan.isCSpace((char) c)) {
                        return cErr(
                                AstException.AST__XMLWF,
                                b(READ + "Extra text found at end of XML DOCTYPE tag \"") + msg + b("\"."));
                    }
                    break;
                default:
                    throw Ast.err(
                            AstException.AST__INTER,
                            "XmlCRefusals: Illegal C state (" + state
                                    + ") encountered (AST internal programming error).");
            }
            lc2 = lc;
            lc = c;
        }
    }

    /**
     * C's refusal of markup it cannot read on from, {@code start} being the bytes it read and the
     * byte it stopped at, each held as one char (xml.c:6406, :6410, :6451, :6455, :6469, :6473,
     * :6485, :6489, :6599, :6603, :6615, :6619).
     */
    private AstException startingWith(String start) {
        return cErr(
                AstException.AST__XMLWF,
                b(READ + "Illegal XML tag starting with \"") + start + b("...\" encountered" + within() + "."));
    }

    /**
     * C's refusal of markup with nothing in it to make an item from, {@code msg} being the bytes it
     * read, each held as one char (xml.c:6766, :6802, :6963).
     */
    private static AstException illegalTag(CharSequence msg) {
        return cErr(AstException.AST__XMLWF, b(READ + "Illegal XML tag \"") + msg + b("\" encountered."));
    }

    /** " within element" and the enclosing element's tag, as C words it, or nothing outside every element. */
    private String within() {
        return XmlTokenizer.withinElement(parent);
    }

    /**
     * C's state 100 (xml.c:6717), the end of a PI with target {@code text1}: a PI with no target
     * refused, or one whose target is {@code xml} in another case, by {@code InitXmlPI}
     * (xml.c:5101); the target {@code xml} is the XML declaration, which C refuses only by where it
     * is.
     */
    private static AstException endOfPi(StringBuilder text1, StringBuilder msg) {
        if (text1 == null) {
            return illegalTag(msg);
        }
        String target = text(text1);
        if (!"xml".equals(target) && "XML".equalsIgnoreCase(target)) {
            return Ast.err(
                    AstException.AST__XMLPT, "InitXmlPI(xml): Illegal XML PI target \"" + target + "\" supplied.");
        }
        return null;
    }

    /**
     * C's state 101 (xml.c:6776), the end of an end tag naming {@code text1}: none refused, or a name
     * {@code CheckPrefName} refuses, after which C reports the end tag as closing another element or
     * none. For the first, C quotes the enclosing tag through {@code astXmlGetTag}, which returns
     * null once an error is reported, so that C prints "(null)"; the tag is given here.
     */
    private AstException endOfEndTag(StringBuilder text1, StringBuilder msg) {
        if (text1 == null) {
            return illegalTag(msg);
        }
        String bad = checkPrefName(text(text1), "element", "astRead(XmlChan)");
        if (bad == null) {
            return null;
        }
        String tag = text(msg);
        String second = enclosingTag != null
                ? READ + "Start tag \"" + enclosingTag + "\" closed by end tag \"" + tag + "\"."
                : READ + "Unmatched end tag \"" + tag + "\" encountered.";
        return Ast.err(AstException.AST__XMLWF, bad + "\n" + second);
    }

    /** C's states 102 to 104 (xml.c:6824), an element named {@code text1}, checked by {@code InitXmlElement}. */
    private static AstException endOfName(StringBuilder text1) {
        String bad = checkQualified(text(text1), "element", "InitXmlElement");
        return bad == null ? null : Ast.err(AstException.AST__XMLNM, bad);
    }

    /** C's state 105 (xml.c:6871), a comment with text {@code text1}, checked by {@code InitXmlComment} (xml.c:4607). */
    private static AstException endOfComment(StringBuilder text1) {
        String text = text(text1);
        if (!text.contains("--")) {
            return null;
        }
        return Ast.err(
                AstException.AST__XMLCM,
                "InitXmlCom(xml): Illegal XML comment supplied \"" + text
                        + "\" - comments may not contain the string \"--\".");
    }

    /**
     * C's state 107 (xml.c:6939), an attribute named {@code text1}: none refused, and otherwise a
     * namespace declaration, whose prefix {@code InitXmlNamespace} checks unless {@code
     * astXmlAddURI} (xml.c:1218) takes it as blank, or an attribute, checked by {@code
     * InitXmlAttribute}.
     */
    private static AstException endOfAttribute(StringBuilder text1, StringBuilder msg) {
        if (text1 == null) {
            return illegalTag(msg);
        }
        String bad = checkAttributeName(text(text1));
        return bad == null ? null : Ast.err(AstException.AST__XMLNM, bad);
    }

    /**
     * C's check at state 107 (xml.c:6939) of the name of an attribute or namespace declaration: the
     * message C reports, or null. A namespace declaration's prefix is checked by {@code
     * InitXmlNamespace} unless {@code astXmlAddURI} (xml.c:1218) takes it as blank, which makes the
     * declaration one of the default namespace; an attribute's name is checked by {@code
     * InitXmlAttribute}.
     */
    static String checkAttributeName(String name) {
        if ("xmlns".equals(name)) {
            return null;
        } else if (name.startsWith("xmlns:")) {
            String prefix = name.substring(6);
            return chrLen(b(prefix)) == 0 ? null : checkName(prefix, "namespace prefix", "InitXmlNamespace", false);
        } else {
            return checkQualified(name, "attribute", "InitXmlAttribute");
        }
    }

    /**
     * C's check of an element or attribute name in {@code InitXmlElement} (xml.c:4825) or {@code
     * InitXmlAttribute} (xml.c:4342): the name after the first colon, then any prefix before it,
     * which may be empty.
     */
    static String checkQualified(String name, String noun, String method) {
        int colon = name.indexOf(':');
        if (colon < 0) {
            return checkName(name, noun, method, false);
        }
        String bad = checkName(name.substring(colon + 1), noun, method, false);
        return bad != null ? bad : checkName(name.substring(0, colon), noun, method, true);
    }

    /**
     * C's {@code CheckPrefName} (xml.c:3073): the prefix before the first colon, then the name after
     * it, neither of which may be empty, or the whole name.
     */
    static String checkPrefName(String name, String noun, String method) {
        int colon = name.indexOf(':');
        if (colon < 0) {
            return checkName(name, noun, method, false);
        }
        String bad = checkName(name.substring(0, colon), noun + " prefix", method, false);
        return bad != null ? bad : checkName(name.substring(colon + 1), noun, method, false);
    }

    /**
     * C's {@code CheckName} (xml.c:3002): the message C reports if {@code name} is not a name C
     * accepts, a letter or underscore then letters, digits, underscores, hyphens and full stops,
     * all ASCII, or null.
     */
    static String checkName(String name, String noun, String method, boolean nullok) {
        if (name.isEmpty()) {
            return nullok ? null : method + ": An empty string was supplied instead of an XML " + noun + " name.";
        }
        char first = name.charAt(0);
        boolean ok = isCAlpha(first) || first == '_';
        for (int i = 1; ok && i < name.length(); i++) {
            char c = name.charAt(i);
            ok = isCAlpha(c) || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.';
        }
        return ok ? null : method + ": The illegal XML " + noun + " name \"" + name + "\" was encountered.";
    }

    /** C's {@code astChrLen} (memory.c:4469) of the bytes {@code s}: its length without trailing bytes that are not printing characters. */
    private static int chrLen(String s) {
        int n = s.length();
        while (n > 0 && (s.charAt(n - 1) <= ' ' || s.charAt(n - 1) > '~')) {
            n--;
        }
        return n;
    }

    /** The UTF-8 bytes of the text, from raw[from] on and then from the input, one at a time, as C reads them. */
    private final class CBytes {
        private int next;
        private byte[] pending = new byte[0];
        private int pos;

        CBytes(int from) {
            next = from;
        }

        /** The next byte, or -1 at the end of the text. */
        int read() throws IOException {
            while (pos >= pending.length) {
                if (!more()) {
                    return -1;
                }
                int start = next++;
                if (Character.isHighSurrogate(raw.charAt(start))
                        && more()
                        && Character.isLowSurrogate(raw.charAt(next))) {
                    next++;
                }
                pending = raw.substring(start, next).getBytes(StandardCharsets.UTF_8);
                pos = 0;
            }
            return pending[pos++] & 0xff;
        }

        /** Whether raw[next] exists, reading it from the input if need be. */
        private boolean more() throws IOException {
            if (next < raw.length()) {
                return true;
            }
            int c = in.next(src);
            if (c < 0) {
                return false;
            }
            raw.append((char) c);
            return true;
        }
    }

    // ------------------------------------------------------------------
    // Bytes
    // ------------------------------------------------------------------

    /** Whether {@code c} is a letter to C's {@code isalpha} in the C locale. */
    private static boolean isCAlpha(char c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z');
    }

    /** {@code sb}, made if null, with byte {@code c} appended, as C's {@code AppendChar}. */
    private static StringBuilder append(StringBuilder sb, int c) {
        StringBuilder out = sb == null ? new StringBuilder() : sb;
        out.append((char) c);
        return out;
    }

    /** The UTF-8 bytes of {@code s}, each held as one char, as C holds text. */
    private static String b(String s) {
        return new String(s.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1);
    }

    /** The text whose UTF-8 bytes {@code bytes} holds, each as one char. */
    private static String text(CharSequence bytes) {
        return new String(bytes.toString().getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
    }

    /** An error with {@code status} and the message whose UTF-8 bytes {@code bytes} holds. */
    private static AstException cErr(int status, String bytes) {
        return Ast.err(status, text(bytes));
    }
}
