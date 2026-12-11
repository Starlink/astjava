package uk.ac.starlink.ast;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Reads one usable element at a time from an XmlChan's source, as the items {@link XmlTokenizer}
 * gives (Rust {@code channel/xmlchan/tree.rs}).
 *
 * <p>Each read stops at the end tag of the element it returns, so the rest of the line it was in,
 * and the elements around it that are still open, are kept in an {@link XmlReadContext} for the
 * next read. An element is usable when the caller's test accepts its local name and namespace.
 * Every element the test is asked about that has no namespace is then put in the AST namespace,
 * which its content inherits. With Skip set an element that is not usable is searched for a usable
 * one among its content; with Skip clear it is an error.
 *
 * <p>Names and namespaces follow Namespaces in XML 1.0 (third edition): element and attribute names
 * are qualified names, every prefix but {@code xml} is declared, no prefix is bound to an empty URI,
 * the reserved prefixes and namespaces keep their bindings, no two attributes of an element share a
 * namespace and local name, and no processing instruction's target holds a colon. Where C refuses
 * a name too, the refusal has C's status and text.
 *
 * <p>An error message quotes the markup it is about as it is written, except that the start tag of
 * an element it names is rebuilt, with any namespace the element was given.
 */
// C: xmlchan.c GetNextChar (:4939) is the source, and xml.c ReadContent (:6037) the rules for each
// item; IsUsable (xmlchan.c:5217) decides which elements are wanted and gives every element it is
// asked about with no namespace the AST namespace through astXmlAddURI. Messages quote C's msg, the
// markup as read, which is the raw text of each token.
final class XmlReader {

    /**
     * The deepest an element may be nested inside others, counting the elements that wrap the
     * Objects: one more than {@link NativeStream#MAX_NATIVE_NESTING}, as each Object is an element
     * and the values of the innermost are elements inside it.
     */
    // A limit C's reader does not have, guarding the stack of the recursive loaders.
    static final int MAX_XML_NESTING = NativeStream.MAX_NATIVE_NESTING + 1;

    /** The namespace the prefix {@code xml} is bound to (Namespaces in XML 1.0 §3). */
    static final String XML_NAMESPACE = "http://www.w3.org/XML/1998/namespace";

    /** The namespace the prefix {@code xmlns} is bound to (Namespaces in XML 1.0 §3). */
    static final String XMLNS_NAMESPACE = "http://www.w3.org/2000/xmlns/";

    /** The routine C names in the messages of a read. */
    private static final String READ = "astRead(XmlChan): ";

    /** The test of whether an element is usable. */
    @FunctionalInterface
    interface Usable {
        /**
         * Whether the element with local name {@code name} in namespace {@code namespace}, or in none
         * if it is null, is usable.
         */
        boolean test(String name, String namespace);
    }

    private XmlReader() {}

    /**
     * The next element of the source that {@code usable} accepts, with its content, or null when the
     * source ends with no such element.
     *
     * <p>A read starts where the last read with the same context stopped and stops at the end tag of
     * the element it returns. A read that returns no element, or fails, ends the document, so the
     * next read starts a new one. With {@code skip} set an element {@code usable} refuses is
     * searched, its content asked of in turn; with {@code skip} clear it is an error.
     *
     * @param ctx where the last read stopped
     * @param src the source's lines
     * @param skip whether elements that are not usable, and markup inside them, are passed over
     * @param usable the test of each element at the top level or inside an element not usable
     * @throws AstException {@code AST__BADIN} for an element {@code usable} refuses with {@code skip}
     *     clear, for a CDATA section outside every element, and for a comment, a processing
     *     instruction, a CDATA section or character data that is not white space inside an element
     *     left open by an earlier read, with {@code skip} clear; {@code AST__LDERR} for an element
     *     nested more than {@link #MAX_XML_NESTING} deep; {@code AST__XMLCM} for character data that
     *     is not white space outside every element, the source's last text included; {@code
     *     AST__XMLNM} and {@code AST__XMLPT} for a name or prefix Namespaces in XML forbids; {@code
     *     AST__XMLWF} for text that is not well-formed XML, an end tag that does not match the
     *     innermost open element, a source that ends inside an element, an XML declaration anywhere
     *     but at the start of the document, a document type declaration inside or after the root
     *     element or after another, or with an internal subset, and a second root element: a
     *     top-level element after a wrapper from inside which an element was returned; and the
     *     tokenizer's refusals
     * @throws IOException if the source fails
     */
    // C: xmlchan.c ReadXmlText (:7860) and Read (:7125), which annul the document when no element is
    // found or an error occurs.
    static XmlElement readUsableElement(XmlReadContext ctx, XmlInput.LineSource src, boolean skip, Usable usable)
            throws IOException {
        XmlElement element = null;
        try {
            element = readFromDocument(ctx, src, skip, usable);
            return element;
        } finally {
            if (element == null) {
                ctx.discardDocument();
            }
        }
    }

    /** The body of {@link #readUsableElement}, which leaves {@code ctx} as the read stopped. */
    // C: xml.c ReadContent (:6037), at the document level and in elements not wanted.
    private static XmlElement readFromDocument(XmlReadContext ctx, XmlInput.LineSource src, boolean skip, Usable usable)
            throws IOException {
        List<XmlElement> open = ctx.open;
        while (true) {
            XmlElement top = open.isEmpty() ? null : open.get(open.size() - 1);
            // C adds no content but child elements to an element that is not wanted: character data,
            // comments and PIs only to a wanted one (xml.c:6296-6302), and a child element from its
            // start tag until it is returned or deleted (xml.c:7005-7075). Between children
            // astXmlGetTag( parent, 1 ) finds no items and closes the tag with "/>".
            String topTag = top == null ? null : top.tag(true);
            XmlTokenizer.DoctypePlace doctypePlace = doctypePlace(ctx, top);
            XmlToken token = XmlTokenizer.next(ctx.input, src, topTag, doctypePlace);
            if (token == null) {
                if (top != null) {
                    throw endOfInput(topTag);
                }
                return null;
            }
            switch (token.kind) {
                case TEXT:
                    if (top != null) {
                        // C: xml.c:6306-6322, inside an element left open by an earlier read with
                        // Skip set. C tests the text as written, and acts on character data at the
                        // "<" after it (xml.c:6290), so never on data the source ends in.
                        if (!skip && ctx.input.peek(src) >= 0 && !FitsCard.isBlank(token.raw)) {
                            throw cannotInterpretWithin(token.raw, topTag);
                        }
                    } else if (FitsCard.isBlank(token.raw)) {
                        ctx.addMiscItem();
                    } else {
                        // C: xml.c:986, which quotes the text with C's five entities replaced. Only
                        // white space as written may be outside every element (XML 1.0 §2.1 [1],
                        // [27]), and C keeps every other reference as written, so that C and the
                        // standard refuse the same text; but C drops the data the source ends in,
                        // never acting on it (std-text-at-end), where the standard refuses it too.
                        throw Ast.err(
                                AstException.AST__XMLCM,
                                "astXmlAddCharData(xml): Illegal attempt to add non-white character data to the "
                                        + "prologue or epilogue of an XML document: \""
                                        + XmlElement.removeEscapes(token.raw)
                                        + "\".");
                    }
                    break;
                case START: {
                    XmlElement element = startElement(token, Collections.<XmlElement>emptyList(), open);
                    if (top == null && ctx.rootKept) {
                        // C: xml.c:7022.
                        throw Ast.err(AstException.AST__XMLWF, READ + "Multiple root elements encountered.");
                    }
                    checkDepth(open.size() + 1);
                    boolean isUsable = usable.test(element.name, element.namespace);
                    if (element.namespace == null) {
                        takeAstNamespace(element);
                    }
                    if (isUsable) {
                        if (!token.empty) {
                            readContent(ctx, src, element);
                        }
                        if (top != null) {
                            ctx.rootKept = true;
                        }
                        return element;
                    }
                    if (!skip) {
                        // C: xml.c:7045 and :7049. C has added the element to the one it is in
                        // before asking about it, so that it quotes that one as holding an item.
                        throw top == null
                                ? cannotInterpret(token.raw)
                                : cannotInterpretWithin(token.raw, top.tag(false));
                    }
                    if (!token.empty) {
                        open.add(element);
                    }
                    break;
                }
                case END:
                    checkEndTag(token, topTag);
                    if (top == null) {
                        throw unmatchedEnd(token.raw);
                    } else if (!top.qualifiedName().equals(token.name)) {
                        throw mismatchedEnd(topTag, token.raw);
                    }
                    open.remove(open.size() - 1);
                    break;
                case CDATA:
                    // C: xml.c:6923, and :6919 within an element. XML 1.0 §2.1 [1] allows no CDATA
                    // section outside every element, which C passes over at Skip 1.
                    if (top == null) {
                        throw cannotInterpret(token.raw);
                    } else if (!skip) {
                        throw cannotInterpretWithin(token.raw, topTag);
                    }
                    break;
                case DECLARATION:
                    // C: xml.c:6724, where an open element means a root.
                    if (top != null || ctx.rootKept || ctx.prolog || ctx.epilogue) {
                        throw declarationInBody(token.raw);
                    }
                    ctx.prolog = true;
                    break;
                case DOCTYPE:
                    // The tokenizer refuses a declaration anywhere but where one may be; one where
                    // one may be has its name and then its internal subset checked.
                    if (doctypePlace != XmlTokenizer.DoctypePlace.ALLOWED) {
                        throw unexpected(token);
                    } else if (!isQName(token.name)) {
                        // Namespaces in XML 1.0 §5 [16], which C does not check.
                        throw Ast.err(
                                AstException.AST__XMLNM,
                                READ + "The illegal XML DOCTYPE name \"" + token.name + "\" was encountered.");
                    } else if (token.text != null) {
                        // C keeps the subset and applies none of its declarations.
                        throw Ast.err(AstException.AST__XMLWF, XmlTokenizer.internalSubsetMessage(token.raw));
                    }
                    ctx.doctype = true;
                    ctx.prolog = true;
                    break;
                case PI:
                    checkPiTarget(token, topTag);
                    // C: xml.c:6740 for a processing instruction within an element, and :6753
                    // outside every element, which reads prolog->dtdec as the DOCTYPE branch does.
                    miscItem(ctx, token, skip, topTag);
                    break;
                case COMMENT:
                    // C: xml.c:6880 within an element, and :6893 outside every element.
                    miscItem(ctx, token, skip, topTag);
                    break;
                default:
                    throw unexpected(token);
            }
        }
    }

    /**
     * Where a document type declaration read next at the document level would be, the element
     * {@code top} being the innermost open, or null outside every element.
     */
    // C: xml.c:6981-6991, which checks for a root, then for a declaration before. C reads
    // prolog->dtdec with no prologue and crashes; a document with no prologue has no document type
    // declaration.
    private static XmlTokenizer.DoctypePlace doctypePlace(XmlReadContext ctx, XmlElement top) {
        if (top != null || ctx.rootKept) {
            return XmlTokenizer.DoctypePlace.IN_BODY;
        } else if (ctx.doctype) {
            return XmlTokenizer.DoctypePlace.REPEATED;
        } else {
            return XmlTokenizer.DoctypePlace.ALLOWED;
        }
    }

    /**
     * A comment or processing instruction, {@code token}, read at the document level: recorded
     * outside every element, refused inside the element whose start tag is {@code topTag} unless
     * {@code skip} is set.
     */
    private static void miscItem(XmlReadContext ctx, XmlToken token, boolean skip, String topTag) {
        if (topTag == null) {
            ctx.addMiscItem();
        } else if (!skip) {
            throw cannotInterpretWithin(token.raw, topTag);
        }
    }

    /**
     * Reads the content of {@code element}, whose start tag has just been read, up to its end tag,
     * adding it to the element.
     */
    // C: xml.c ReadContent (:6037), for a wanted element.
    private static void readContent(XmlReadContext ctx, XmlInput.LineSource src, XmlElement element)
            throws IOException {
        // The element and the descendants whose end tags are still to come, outermost first.
        List<XmlElement> building = new ArrayList<>();
        building.add(element);
        while (true) {
            XmlElement top = building.get(building.size() - 1);
            String topTag = top.tag(top.items.isEmpty());
            XmlToken token = XmlTokenizer.next(ctx.input, src, topTag, XmlTokenizer.DoctypePlace.IN_BODY);
            if (token == null) {
                throw endOfInput(topTag);
            }
            switch (token.kind) {
                case TEXT:
                    // C: xml.c:6290-6302 adds character data at the "<" after it, so data the source
                    // ends in is never added.
                    if (ctx.input.peek(src) >= 0) {
                        top.items.add(XmlElement.Item.of(XmlElement.Item.Kind.TEXT, token.text));
                    }
                    break;
                case START: {
                    XmlElement child = startElement(token, building, ctx.open);
                    checkDepth(ctx.open.size() + building.size() + 1);
                    if (token.empty) {
                        top.items.add(XmlElement.Item.of(child));
                    } else {
                        building.add(child);
                    }
                    break;
                }
                case END:
                    checkEndTag(token, topTag);
                    if (!top.qualifiedName().equals(token.name)) {
                        throw mismatchedEnd(topTag, token.raw);
                    }
                    building.remove(building.size() - 1);
                    if (building.isEmpty()) {
                        return;
                    }
                    building.get(building.size() - 1).items.add(XmlElement.Item.of(top));
                    break;
                case CDATA:
                    top.items.add(XmlElement.Item.of(XmlElement.Item.Kind.CDATA, token.text));
                    break;
                case COMMENT:
                    top.items.add(XmlElement.Item.of(XmlElement.Item.Kind.COMMENT, token.text));
                    break;
                case PI:
                    checkPiTarget(token, topTag);
                    // C: xml.c FormatTag (:4164) writes the target, then a space and the text if
                    // there is any.
                    top.items.add(XmlElement.Item.of(
                            XmlElement.Item.Kind.PI,
                            token.text.isEmpty() ? token.name : token.name + " " + token.text));
                    break;
                case DECLARATION:
                    throw declarationInBody(token.raw);
                default:
                    // The tokenizer refuses a document type declaration in the body.
                    throw unexpected(token);
            }
        }
    }

    // ------------------------------------------------------------------
    // Names and namespaces
    // ------------------------------------------------------------------

    /**
     * The element the start tag {@code start} opens, with no content, its namespace resolved in the
     * scope of the elements {@code building} and then {@code open}, each outermost first.
     *
     * <p>The element's name is checked, then each attribute in turn, then the prefixes, which the
     * element's own declarations may bind, and then that no two attributes have one namespace and
     * local name.
     */
    private static XmlElement startElement(XmlToken start, List<XmlElement> building, List<XmlElement> open) {
        String qname = start.name;
        if (!isQName(qname)) {
            throw notQName(XmlCRefusals.checkQualified(qname, "element", "InitXmlElement"), "element", qname);
        }
        int colon = qname.indexOf(':');
        String prefix = colon < 0 ? null : qname.substring(0, colon);
        if ("xmlns".equals(prefix)) {
            // Namespaces in XML 1.0 §3, Reserved Prefixes and Namespace Names.
            throw Ast.err(
                    AstException.AST__XMLNM,
                    READ + "The XML namespace prefix \"xmlns\" cannot be used in the element name \"" + qname + "\".");
        }
        List<String[]> declarations = new ArrayList<>();
        List<String[]> attrs = new ArrayList<>();
        for (String[] a : start.attributes) {
            String key = a[0];
            if ("xmlns".equals(key)) {
                checkDefaultDeclaration(a[1], a[2]);
                declarations.add(new String[] {null, a[1], a[2]});
            } else if (key.startsWith("xmlns:")) {
                String p = key.substring(6);
                checkPrefixDeclaration(key, p, a[1], a[2]);
                declarations.add(new String[] {p, a[1], a[2]});
            } else if (isQName(key)) {
                attrs.add(a);
            } else {
                throw notQName(XmlCRefusals.checkAttributeName(key), "attribute", key);
            }
        }
        String namespace = resolve(prefix, declarations, building, open);
        if (prefix != null && namespace == null) {
            throw undeclaredPrefix("element", prefix);
        }
        checkAttributePrefixes(start, attrs, declarations, building, open);
        return new XmlElement(qname.substring(colon + 1), prefix, namespace, declarations, attrs);
    }

    /**
     * Refuses an attribute of {@code start}, one of {@code attrs}, whose prefix is not bound, or
     * which has the namespace and local name of an attribute before it (Namespaces in XML 1.0 §6.3,
     * NSC Attributes Unique), {@code declarations} being the element's own.
     */
    private static void checkAttributePrefixes(
            XmlToken start,
            List<String[]> attrs,
            List<String[]> declarations,
            List<XmlElement> building,
            List<XmlElement> open) {
        // The name of the first prefixed attribute with each namespace and local name. An attribute
        // with no prefix has no namespace, and the tokenizer refuses two with one name.
        Map<List<String>, String> seen = new HashMap<>();
        for (String[] a : attrs) {
            String key = a[0];
            int colon = key.indexOf(':');
            if (colon >= 0) {
                String p = key.substring(0, colon);
                String uri = resolve(p, declarations, building, open);
                if (uri == null) {
                    throw undeclaredPrefix("attribute", p);
                }
                String other = seen.putIfAbsent(Arrays.asList(uri, key.substring(colon + 1)), key);
                if (other != null) {
                    throw Ast.err(
                            AstException.AST__XMLWF,
                            READ + "Attributes \"" + other + "\" and \"" + key
                                    + "\" have the same namespace and local name in XML tag \"" + start.raw + "\".");
                }
            }
        }
    }

    /**
     * Refuses a default namespace declaration of {@code uri}, written {@code written} (Namespaces in
     * XML 1.0 §3).
     */
    private static void checkDefaultDeclaration(String uri, String written) {
        if (XML_NAMESPACE.equals(uri) || XMLNS_NAMESPACE.equals(uri)) {
            throw Ast.err(
                    AstException.AST__XMLNM,
                    READ + "The XML namespace \"" + written + "\" cannot be declared as the default namespace.");
        }
    }

    /**
     * Refuses the namespace declaration {@code key} of the prefix {@code prefix} for {@code uri},
     * written {@code written}: a prefix that is not a name C refuses as C does, and otherwise as
     * Namespaces in XML 1.0 §3, Reserved Prefixes and Namespace Names, and §5, NSC No Prefix
     * Undeclaring, require.
     */
    private static void checkPrefixDeclaration(String key, String prefix, String uri, String written) {
        if (!isNcName(prefix)) {
            // C takes a prefix astChrLen finds blank as a declaration of the default namespace.
            String bad = XmlCRefusals.checkAttributeName(key);
            if (bad == null) {
                bad = prefix.isEmpty()
                        ? READ + "An empty string was supplied instead of an XML namespace prefix name."
                        : READ + "The illegal XML namespace prefix name \"" + prefix + "\" was encountered.";
            }
            throw Ast.err(AstException.AST__XMLNM, bad);
        } else if ("xmlns".equals(prefix)) {
            throw Ast.err(AstException.AST__XMLNM, READ + "The XML namespace prefix \"xmlns\" cannot be declared.");
        } else if ("xml".equals(prefix)) {
            if (!XML_NAMESPACE.equals(uri)) {
                throw Ast.err(
                        AstException.AST__XMLNM,
                        READ + "The XML namespace prefix \"xml\" cannot be bound to \"" + written + "\".");
            }
        } else if (uri.isEmpty()) {
            throw Ast.err(
                    AstException.AST__XMLNM,
                    READ + "An empty string was supplied instead of an XML namespace URI for the prefix \"" + prefix
                            + "\".");
        } else if (XML_NAMESPACE.equals(uri) || XMLNS_NAMESPACE.equals(uri)) {
            throw Ast.err(
                    AstException.AST__XMLNM,
                    READ + "The XML namespace \"" + written + "\" cannot be bound to the prefix \"" + prefix + "\".");
        }
    }

    /**
     * The URI {@code prefix}, or the default namespace when it is null, resolves to, looking first
     * in {@code own}, the declarations of the element itself, then in those of {@code building} and
     * of {@code open}, each innermost first; null for a prefix that is not bound, or a default
     * namespace that is not declared or declared empty.
     */
    // C: xml.c ResolvePrefix (:5663) and DefaultURI (:3535). C takes a default namespace that
    // astChrLen finds blank to undo an enclosing one; Namespaces in XML 1.0 §6.2 makes only an empty
    // one do so. A prefix is never bound to an empty URI, its declaration being refused.
    private static String resolve(String prefix, List<String[]> own, List<XmlElement> building, List<XmlElement> open) {
        if ("xml".equals(prefix)) {
            return XML_NAMESPACE;
        }
        String uri = find(own, prefix);
        for (int i = building.size() - 1; uri == null && i >= 0; i--) {
            uri = find(building.get(i).declarations, prefix);
        }
        for (int i = open.size() - 1; uri == null && i >= 0; i--) {
            uri = find(open.get(i).declarations, prefix);
        }
        return uri == null || uri.isEmpty() ? null : uri;
    }

    /** The URI {@code declarations} binds {@code prefix}, or the default namespace when it is null, to, or null. */
    private static String find(List<String[]> declarations, String prefix) {
        for (String[] d : declarations) {
            if (Objects.equals(d[0], prefix)) {
                return d[1];
            }
        }
        return null;
    }

    /**
     * Declares the AST namespace as the default namespace of {@code element}, which has no
     * namespace, so that its content inherits it, and puts the element in it: an element with no
     * namespace has no prefix, an unbound prefix being refused.
     */
    // C: xmlchan.c IsUsable (:5311), through astXmlAddURI, for every element it is asked about with
    // no namespace, usable or not.
    private static void takeAstNamespace(XmlElement element) {
        element.namespace = XmlChan.AST__XMLNS;
        for (String[] d : element.declarations) {
            if (d[0] == null) {
                d[1] = XmlChan.AST__XMLNS;
                d[2] = XmlChan.AST__XMLNS;
                return;
            }
        }
        element.declarations.add(new String[] {null, XmlChan.AST__XMLNS, XmlChan.AST__XMLNS});
    }

    /**
     * Refuses an end tag whose name is not a qualified name, as C's {@code CheckPrefName} does, C
     * then reporting it as closing the element whose start tag is {@code startTag} or, if that is
     * null, as closing none.
     */
    // C: xml.c:6778, then :6788 or :6795. C formats the start tag after the first error is
    // reported, when astXmlGetTag returns NULL, and so quotes it as "(null)".
    private static void checkEndTag(XmlToken end, String startTag) {
        if (!isQName(end.name)) {
            String bad = XmlCRefusals.checkPrefName(end.name, "element", "astRead(XmlChan)");
            if (bad == null) {
                // CheckPrefName accepts only a name of ASCII letters, digits, '_', '-' and '.', or two
                // such names joined by a colon, each starting with a letter or '_', which is a
                // qualified name.
                throw Ast.err(
                        AstException.AST__INTER,
                        "XmlReader: End tag name \"" + end.name
                                + "\" is not a qualified name, but CheckPrefName accepts it (AST internal"
                                + " programming error).");
            }
            AstException second = startTag == null ? unmatchedEnd(end.raw) : mismatchedEnd(startTag, end.raw);
            throw Ast.err(AstException.AST__XMLWF, bad + "\n" + second.getMsgText());
        }
    }

    /**
     * Refuses a processing instruction whose target holds a colon (Namespaces in XML 1.0 §7), inside
     * the element whose start tag is {@code enclosingTag} or, if that is null, outside every element,
     * as the tokenizer refuses a target that is not a name.
     */
    private static void checkPiTarget(XmlToken pi, String enclosingTag) {
        if (pi.name.indexOf(':') >= 0) {
            throw Ast.err(AstException.AST__XMLPT, XmlTokenizer.piTargetMessage(pi.name, enclosingTag));
        }
    }

    /** Whether {@code name}, an XML name, is a qualified name (Namespaces in XML 1.0 §4 [7]). */
    private static boolean isQName(String name) {
        int colon = name.indexOf(':');
        // The part before a colon starts with the name's first character, so is a name with no colon.
        return colon < 0 || (colon > 0 && isNcName(name.substring(colon + 1)));
    }

    /** Whether {@code s}, a run of XML name characters, is a name with no colon (Namespaces in XML 1.0 §3 [4]). */
    private static boolean isNcName(String s) {
        return !s.isEmpty() && s.indexOf(':') < 0 && XmlTokenizer.isNameStartChar(s.codePointAt(0));
    }

    /**
     * The refusal of {@code name}, the name of an element or attribute ({@code noun}) that is not a
     * qualified name: C's, {@code cMessage}, where C refuses it, and otherwise one in C's words.
     */
    private static AstException notQName(String cMessage, String noun, String name) {
        return Ast.err(
                AstException.AST__XMLNM,
                cMessage != null
                        ? cMessage
                        : READ + "The illegal XML " + noun + " name \"" + name + "\" was encountered.");
    }

    /**
     * The refusal of {@code prefix}, used in the name of an element or attribute ({@code noun}) and
     * bound by no declaration in scope (Namespaces in XML 1.0 §5, NSC Prefix Declared).
     */
    private static AstException undeclaredPrefix(String noun, String prefix) {
        return Ast.err(
                AstException.AST__XMLNM,
                READ + "The undeclared XML " + noun + " prefix name \"" + prefix + "\" was encountered.");
    }

    // ------------------------------------------------------------------
    // Errors and text
    // ------------------------------------------------------------------

    /** Refuses an element nested {@code depth} deep, counting itself, beyond {@link #MAX_XML_NESTING}. */
    // A limit C's reader does not have.
    private static void checkDepth(int depth) {
        if (depth > MAX_XML_NESTING) {
            throw Ast.err(
                    AstException.AST__LDERR,
                    READ + "Elements nested more than " + MAX_XML_NESTING + " deep cannot be read.");
        }
    }

    /** The end of the source inside the element whose start tag is {@code startTag}. */
    // C: xml.c:6253.
    private static AstException endOfInput(String startTag) {
        return Ast.err(AstException.AST__XMLWF, XmlTokenizer.endOfContentMessage(startTag));
    }

    /** Markup outside every element, {@code raw} as written, that no element is read from. */
    // C: xml.c:7049 for an element, :6923 for a CDATA section.
    private static AstException cannotInterpret(String raw) {
        return Ast.err(AstException.AST__BADIN, READ + "Cannot interpret the input data: \"" + raw + "\".");
    }

    /**
     * Markup that no element is read from, {@code raw} as written, inside the element whose start
     * tag is {@code parentTag}.
     */
    // C: xml.c:6313 for character data, :6740 for a processing instruction, :6880 for a comment,
    // :6919 for a CDATA section and :7045 for an element.
    private static AstException cannotInterpretWithin(String raw, String parentTag) {
        return Ast.err(
                AstException.AST__BADIN,
                READ + "Cannot interpret the input data \"" + raw + "\" within element " + parentTag + ".");
    }

    /** An end tag, {@code raw} as written, met with no element open. */
    // C: xml.c:6795.
    private static AstException unmatchedEnd(String raw) {
        return Ast.err(AstException.AST__XMLWF, READ + "Unmatched end tag \"" + raw + "\" encountered.");
    }

    /** The end tag {@code rawEnd}, as written, closing the element whose start tag is {@code startTag}. */
    // C: xml.c:6788.
    private static AstException mismatchedEnd(String startTag, String rawEnd) {
        return Ast.err(
                AstException.AST__XMLWF, READ + "Start tag \"" + startTag + "\" closed by end tag \"" + rawEnd + "\".");
    }

    /** An XML declaration, {@code raw} as written, anywhere but at the start of the document. */
    // C: xml.c:6724.
    private static AstException declarationInBody(String raw) {
        return Ast.err(
                AstException.AST__XMLWF,
                READ + "An XML declaration \"" + raw + "\" was encountered within the body of the document.");
    }

    /** The error for a token of a kind the reader does not know. */
    private static AstException unexpected(XmlToken token) {
        return Ast.err(
                AstException.AST__INTER,
                "XmlReader: Unexpected XML item kind " + token.kind + " (AST internal programming error).");
    }
}
