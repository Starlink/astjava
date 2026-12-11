package uk.ac.starlink.ast;

import java.io.InputStream;
import java.io.OutputStream;

/**
 * A Channel that reads and writes Objects as XML.
 *
 * <p>Writing an Object to an XmlChan generates an XML description of it, and reading from an
 * XmlChan creates a new Object from its XML description. As for a Channel, the text is read from
 * the {@link #source} and written to the {@link #sink}, or to and from the SourceFile and SinkFile
 * attributes' files; with none of these it is read from standard input and written to standard
 * output.
 *
 * <p>The XmlChan attributes are XmlFormat, XmlLength and XmlPrefix, and its defaults for the
 * Channel attributes differ from a Channel's: Comment is false, Full is -1 and Indent is 0 (an
 * Indent of zero writes the description on one line). An XmlChan is saved in the Native encoding
 * with its attributes, as any Object is.
 *
 * @see <a href='http://star-www.rl.ac.uk/cgi-bin/htxserver/sun211.htx/?xref_XmlChan'>AST XmlChan</a>
 */
public class XmlChan extends Channel {

    /** The namespace URI of the elements an XmlChan writes Objects as, and reads them from. */
    public static final String AST__XMLNS = "http://www.starlink.ac.uk/ast/xml/";

    /** The values of the XmlFormat attribute: the conventions by which an Object is written as XML. */
    enum Format {
        /** The XML form of the Native text. */
        NATIVE,
        /** The Native form, with {@code quoted="true"} on each string value. */
        QUOTED,
        /** V1.20 of the IVOA STC-X schema. */
        IVOA
    }

    /** The XmlFormat attribute, or null when unset. */
    private Format xmlFormat;

    /** The XmlLength attribute, or null when unset; never negative. */
    private Integer xmlLength;

    /** The XmlPrefix attribute, or null when unset. */
    private String xmlPrefix;

    /**
     * The format an unset XmlFormat takes, which follows the last document read (C's {@code
     * formatdef}); NATIVE until a document has been read.
     */
    Format formatDefault = Format.NATIVE;

    /**
     * Creates an XmlChan that reads from the given {@code InputStream} and writes to the given
     * {@code OutputStream}.
     *
     * @param in a stream to read AST objects from; if null, standard input is used
     * @param out a stream to write AST objects to; if null, standard output is used
     */
    public XmlChan(InputStream in, OutputStream out) {
        super(in, out);
    }

    /**
     * Creates an XmlChan for a subclass that overrides {@link #source} and {@link #sink}. If it
     * does not, the XmlChan reads from standard input and writes to standard output.
     */
    protected XmlChan() {
        super();
    }

    /**
     * Constructs an XmlChan from its description, as C's {@code astLoadXmlChan} does. It has no
     * source or sink, so reads standard input and writes standard output. {@code XmlLen} and
     * {@code XmlPrf} are stored as read; {@code XmlFmt} is a format name in any case, or exactly
     * {@code UNKNOWN} for an unset XmlFormat.
     *
     * @throws AstException with status {@code AST__RDERR} if {@code XmlFmt} is not one of these
     */
    XmlChan(NativeNode node) {
        super(node);
        NativeNode part = node.section("XmlChan");
        int length = part.readInt("XmlLen", -Integer.MAX_VALUE);
        xmlLength = length == -Integer.MAX_VALUE ? null : length;
        xmlPrefix = part.getStringIfSet("XmlPrf");
        String name = part.readString("XmlFmt", UNKNOWN);
        if (!UNKNOWN.equals(name)) {
            xmlFormat = formatNamed(name);
            if (xmlFormat == null) {
                throw Ast.err(
                        AstException.AST__RDERR,
                        "astRead(" + part.channelClass + "): Illegal value '" + name
                                + "' supplied for the XmlChan component 'XmlFmt'.");
            }
        }
    }

    /** The name a Native dump gives an unset XmlFormat that has no default either. */
    private static final String UNKNOWN = "UNKNOWN";

    /** The format whose name is {@code name} in any case, or null if there is none. */
    private static Format formatNamed(String name) {
        for (Format f : Format.values()) {
            if (FitsCard.equalsIgnoreAsciiCase(f.name(), name)) {
                return f;
            }
        }
        return null;
    }

    /** The XmlFormat attribute: the value set, or else the format default. */
    Format format() {
        return xmlFormat == null ? formatDefault : xmlFormat;
    }

    /**
     * Gets the XmlFormat attribute: the formatting system used to write Objects as XML, {@code
     * "NATIVE"}, {@code "QUOTED"} or {@code "IVOA"}.
     *
     * <p>NATIVE is the XML form of the Native encoding's text: each Object an element named after
     * its class, each value an {@code _attribute} element, each class boundary an {@code _isa}
     * element. QUOTED is the same with {@code quoted="true"} on each string value, so that client
     * code can turn the XML into text a standard Channel can read. IVOA is an early draft (V1.20)
     * of the IVOA STC-X schema; it can be set, saved and loaded, but no Object is written in it.
     *
     * <p>Unless it is set, the attribute takes the format of the last document read, NATIVE before
     * any: IVOA if the document held an element in an IVOA namespace, QUOTED if one of its values
     * carried a {@code quoted} attribute, and NATIVE otherwise.
     *
     * @return the XmlFormat attribute
     */
    public String getXmlFormat() {
        return getC("XmlFormat");
    }

    /**
     * Sets the XmlFormat attribute. The name is case insensitive and may be abbreviated.
     *
     * @param xmlFormat the formatting system, {@code "NATIVE"}, {@code "QUOTED"} or {@code "IVOA"}
     * @throws AstException with status {@code AST__BADAT} if it is not the name of a format
     */
    public void setXmlFormat(String xmlFormat) {
        setC("XmlFormat", xmlFormat);
    }

    /**
     * Gets whether written text is laid out over indented lines: the Indent attribute is not zero.
     * With the default, false, the whole description is written on one line.
     *
     * @return whether Indent is not zero
     */
    public boolean getXmlIndent() {
        return getIndent() != 0;
    }

    /**
     * Sets whether written text is laid out over indented lines, by setting the Indent attribute
     * to 1 or 0.
     *
     * @param xmlIndent whether to indent
     */
    public void setXmlIndent(boolean xmlIndent) {
        setIndent(xmlIndent ? 1 : 0);
    }

    /**
     * Gets the XmlLength attribute: the most characters in a line of text a write passes to the
     * sink. A longer line is split where it can be, and a value of zero (the default) means that
     * there is no limit.
     *
     * @return the XmlLength attribute
     */
    public int getXmlLength() {
        return xmlLength == null ? 0 : xmlLength;
    }

    /**
     * Sets the XmlLength attribute. A negative value is stored as zero.
     *
     * @param xmlLength the most characters in a line
     */
    public void setXmlLength(int xmlLength) {
        setI("XmlLength", xmlLength);
    }

    /**
     * Gets the XmlPrefix attribute: the namespace prefix of every element a write produces, the
     * top-level element declaring it for the namespace {@link #AST__XMLNS}. With the default, an
     * empty string, elements have no prefix and the top-level element declares {@link #AST__XMLNS}
     * as the default namespace.
     *
     * @return the XmlPrefix attribute
     */
    public String getXmlPrefix() {
        return getC("XmlPrefix");
    }

    /**
     * Sets the XmlPrefix attribute.
     *
     * @param xmlPrefix the namespace prefix
     */
    public void setXmlPrefix(String xmlPrefix) {
        setC("XmlPrefix", xmlPrefix);
    }

    /** The Comment attribute, whose default for an XmlChan is false (xmlchan.c {@code GetComment}). */
    @Override
    public boolean getComment() {
        return testAttrib("comment") && super.getComment();
    }

    /** The Full attribute, whose default for an XmlChan is -1 (xmlchan.c {@code GetFull}). */
    @Override
    public int getFull() {
        return testAttrib("full") ? super.getFull() : -1;
    }

    /** The Indent attribute, whose default for an XmlChan is 0 (xmlchan.c {@code GetIndent}). */
    @Override
    int getIndent() {
        return testAttrib("indent") ? super.getIndent() : 0;
    }

    @Override
    String dumpComment() {
        return "XML I/O channel";
    }

    /**
     * Writes the description of this XmlChan, as xmlchan.c {@code Dump} does: the Object and
     * Channel parts, then XmlLen, XmlFmt (the format default if unset, which is written as a
     * comment) and XmlPrf.
     */
    @Override
    void dump(NativeNode node) {
        super.dump(node);
        node.writeIsA("Channel", "Basic I/O Channel");
        node.writeInt("XmlLen", xmlLength != null, false, getXmlLength(), "XML buffer length");
        node.writeString("XmlFmt", xmlFormat != null, true, format().name(), "Formatting system");
        node.writeString("XmlPrf", xmlPrefix != null, true, xmlPrefix == null ? "" : xmlPrefix, "Namespace prefix");
    }

    @Override
    String getAttrib(String attrib) {
        switch (attrib) {
            case "xmllength":
                return Integer.toString(getXmlLength());
            case "xmlformat":
                return format().name();
            case "xmlprefix":
                return xmlPrefix == null ? "" : xmlPrefix;
            default:
                return super.getAttrib(attrib);
        }
    }

    @Override
    void setAttrib(String attrib, String value) {
        Integer ival = CScan.scanInt(value);
        if ("xmllength".equals(attrib) && ival != null) {
            xmlLength = Math.max(0, ival);
        } else if ("xmlformat".equals(attrib) && value.indexOf('\n') < 0 && !value.isEmpty()) {
            // C compares as many characters as the value has, so an abbreviation matches; the
            // message shows the value as given.
            String name = value.substring(0, FitsCard.chrLen(value));
            Format found = null;
            for (Format f : Format.values()) {
                if (found == null
                        && name.length() <= f.name().length()
                        && FitsCard.equalsIgnoreAsciiCase(f.name().substring(0, name.length()), name)) {
                    found = f;
                }
            }
            if (found == null) {
                throw Ast.err(
                        AstException.AST__BADAT,
                        "astSet(" + astClass() + "): Unknown XML format '" + value + "' requested for a " + astClass()
                                + ".");
            }
            xmlFormat = found;
        } else if ("xmlprefix".equals(attrib) && value.indexOf('\n') < 0 && !value.isEmpty()) {
            xmlPrefix = value;
        } else {
            super.setAttrib(attrib, value);
        }
    }

    @Override
    boolean testAttrib(String attrib) {
        switch (attrib) {
            case "xmllength":
                return xmlLength != null;
            case "xmlformat":
                return xmlFormat != null;
            case "xmlprefix":
                return xmlPrefix != null;
            default:
                return super.testAttrib(attrib);
        }
    }

    @Override
    void clearAttrib(String attrib) {
        switch (attrib) {
            case "xmllength":
                xmlLength = null;
                break;
            case "xmlformat":
                xmlFormat = null;
                break;
            case "xmlprefix":
                xmlPrefix = null;
                break;
            default:
                super.clearAttrib(attrib);
        }
    }
}
