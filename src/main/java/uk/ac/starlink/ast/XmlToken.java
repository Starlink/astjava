package uk.ac.starlink.ast;

import java.util.Collections;
import java.util.List;

/**
 * One item of XML markup or character data, as {@link XmlTokenizer} reads it.
 *
 * <p>Names are qualified names as written; namespace declarations are attributes like any other.
 * Attribute values and character data are decoded: the five predefined entities and numeric
 * character references replaced, and an attribute value normalised as XML 1.0 §3.3.3 requires.
 */
// MODERN-JAVA(16): record
final class XmlToken {

    /** The kinds of item. */
    enum Kind {
        /** A start tag or empty-element tag. */
        START,
        /** An end tag. */
        END,
        /** A comment. */
        COMMENT,
        /** A CDATA section. */
        CDATA,
        /** A processing instruction other than the XML declaration. */
        PI,
        /** The XML declaration. */
        DECLARATION,
        /** A document type declaration. */
        DOCTYPE,
        /** A run of character data. */
        TEXT
    }

    /** The kind of item. */
    final Kind kind;

    /**
     * The qualified name of a start or end tag, the target of a processing instruction, {@code xml}
     * for the XML declaration, the name of a document type declaration's root element, or null.
     */
    final String name;

    /**
     * The attributes of a start tag, in the order written, each its qualified name, its decoded
     * value and its value as written between the quotes, line ends normalised; empty for any other
     * item.
     */
    final List<String[]> attributes;

    /** Whether a start tag is an empty-element tag ({@code <a/>}). */
    final boolean empty;

    /**
     * The decoded character data, the text of a comment or CDATA section, the text of a processing
     * instruction or of the XML declaration after its target and the white space following it, the
     * text of a document type declaration from the {@code [} of its internal subset up to the {@code
     * >} ending the declaration where C ends it, or null for a tag or a document type declaration
     * with no internal subset.
     */
    final String text;

    /** The item as written, for messages that quote it. */
    final String raw;

    XmlToken(Kind kind, String name, List<String[]> attributes, boolean empty, String text, String raw) {
        this.kind = kind;
        this.name = name;
        this.attributes = Collections.unmodifiableList(attributes);
        this.empty = empty;
        this.text = text;
        this.raw = raw;
    }
}
