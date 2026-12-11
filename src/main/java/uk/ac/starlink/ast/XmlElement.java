package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.List;

/**
 * An XML element read by an XmlChan, and its content (Rust {@code tree::XmlElement}).
 *
 * <p>Names are as written, split at the colon of a qualified name; attribute values and namespace
 * URIs are as the tokenizer decodes them, each kept as written too, for the start tag an error
 * message quotes.
 */
final class XmlElement {

    /** The local name. */
    final String name;

    /** The namespace prefix of the name, or null if it has none. */
    final String prefix;

    /** The namespace URI the prefix, or the default namespace, resolves to, or null for none. */
    String namespace;

    /**
     * The namespaces the element declares, in order, each its prefix, null for the default namespace
     * ({@code xmlns}), its URI and its URI as written.
     */
    final List<String[]> declarations;

    /**
     * The attributes other than the namespace declarations, in order, each its qualified name, its
     * value and its value as written.
     */
    final List<String[]> attrs;

    /** The content, in order. */
    final List<Item> items = new ArrayList<>();

    /** One item of an element's content (Rust {@code tree::XmlItem}). */
    // MODERN-JAVA(17): a sealed interface with a record for each kind
    static final class Item {

        /** The kinds of item. */
        enum Kind {
            /** A child element, {@link #element}. */
            ELEMENT,
            /** Character data, decoded, white space included. */
            TEXT,
            /** The text of a CDATA section. */
            CDATA,
            /** The text of a comment. */
            COMMENT,
            /** A processing instruction: its target, then a space and its text if it has any. */
            PI
        }

        /** The kind of item. */
        final Kind kind;

        /** The child element of an {@link Kind#ELEMENT} item, or null. */
        final XmlElement element;

        /** The text of any other item, or null. */
        final String text;

        private Item(Kind kind, XmlElement element, String text) {
            this.kind = kind;
            this.element = element;
            this.text = text;
        }

        /** An item holding the child element {@code element}. */
        static Item of(XmlElement element) {
            return new Item(Kind.ELEMENT, element, null);
        }

        /** An item of kind {@code kind}, not {@link Kind#ELEMENT}, holding {@code text}. */
        static Item of(Kind kind, String text) {
            if (kind == Kind.ELEMENT) {
                throw Ast.err(
                        AstException.AST__INTER,
                        "XmlElement: An element item made from text (AST internal programming error).");
            }
            return new Item(kind, null, text);
        }
    }

    XmlElement(String name, String prefix, String namespace, List<String[]> declarations, List<String[]> attrs) {
        this.name = name;
        this.prefix = prefix;
        this.namespace = namespace;
        this.declarations = declarations;
        this.attrs = attrs;
    }

    /** The qualified name, {@code prefix:name}, or the name when there is no prefix. */
    String qualifiedName() {
        return prefix == null ? name : prefix + ":" + name;
    }

    /** The start tag, as an error message quotes it: {@code <name .../>} if {@code empty}, else {@code <name ...>}. */
    String tag(boolean empty) {
        return tagText(prefix, name, declarations, attrs, empty);
    }

    /**
     * The text of a start tag, as an error message quotes it: {@code <name/>} if {@code empty},
     * {@code <name>} otherwise, with the default namespace declaration, then the prefixed ones, then
     * the attributes, each in order. A URI is written as it was read, and an attribute value as read
     * with the five predefined entities replaced and then escaped again.
     */
    // C: xml.c FormatTag (:4164), with opening set, and Format (:3924) for the namespaces and
    // attributes in it. C keeps a namespace URI as written (xml.c:6948, :6951) and an attribute value
    // through RemoveEscapes (:6954), so that a character reference is quoted with its "&" escaped.
    static String tagText(
            String prefix, String name, List<String[]> declarations, List<String[]> attrs, boolean empty) {
        StringBuilder text = new StringBuilder("<");
        if (prefix != null) {
            text.append(prefix).append(':');
        }
        text.append(name);
        for (String[] d : declarations) {
            if (d[0] == null) {
                text.append(" xmlns=\"").append(d[2]).append('"');
            }
        }
        for (String[] d : declarations) {
            if (d[0] != null) {
                text.append(" xmlns:").append(d[0]).append("=\"").append(d[2]).append('"');
            }
        }
        for (String[] a : attrs) {
            text.append(' ')
                    .append(a[0])
                    .append("=\"")
                    .append(addEscapes(removeEscapes(a[2])))
                    .append('"');
        }
        return text.append(empty ? "/>" : ">").toString();
    }

    /** {@code text} with {@code <}, {@code >}, {@code "}, {@code '} and {@code &} replaced by entity references. */
    // C: xml.c AddEscapes (:405).
    static String addEscapes(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '<':
                    out.append("&lt;");
                    break;
                case '>':
                    out.append("&gt;");
                    break;
                case '"':
                    out.append("&quot;");
                    break;
                case '\'':
                    out.append("&apos;");
                    break;
                case '&':
                    out.append("&amp;");
                    break;
                default:
                    out.append(c);
                    break;
            }
        }
        return out.toString();
    }

    /** {@code text} with the five predefined entity references replaced, and any other reference kept. */
    // C: xml.c RemoveEscapes (:5493).
    static String removeEscapes(String text) {
        StringBuilder out = new StringBuilder(text.length());
        int i = 0;
        while (i < text.length()) {
            if (text.startsWith("&amp;", i)) {
                out.append('&');
                i += 5;
            } else if (text.startsWith("&lt;", i)) {
                out.append('<');
                i += 4;
            } else if (text.startsWith("&gt;", i)) {
                out.append('>');
                i += 4;
            } else if (text.startsWith("&apos;", i)) {
                out.append('\'');
                i += 6;
            } else if (text.startsWith("&quot;", i)) {
                out.append('"');
                i += 6;
            } else {
                out.append(text.charAt(i));
                i++;
            }
        }
        return out.toString();
    }
}
