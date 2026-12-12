package uk.ac.starlink.ast;

import java.io.IOException;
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
 * <p>An XmlChan also reads documents in the V1.20 draft of the IVOA STC-X schema: each {@code
 * STCResourceProfile}, {@code SearchLocation}, {@code CatalogEntryLocation}, {@code
 * ObservationLocation} or {@code ObsDataLocation} element gives an Stc: an StcResourceProfile, an
 * StcSearchLocation, an StcCatalogEntryLocation or, for the last two elements, an
 * StcObsDataLocation. Each
 * {@code AstroCoordSystem}, {@code TimeFrame}, {@code SpaceFrame}, {@code SpectralFrame} or {@code
 * RedshiftFrame} element gives a Frame. What such a document holds that cannot be read as it says, or is
 * not read at all, is a warning, which {@link #warnings} returns after the read when the
 * ReportLevel is at least 1; with Strict set each warning is an error instead. A document in the
 * namespace of STC-X 1.30 is refused, where the C library reads it with its V1.20 readers. No
 * Object is written in STC-X.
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
     * What a read leaves for the next: the rest of the line it stopped in and the elements still
     * open. An XmlChan that is made, copied or loaded starts on a fresh line outside every element.
     */
    // C: xmlchan.c readcontext, with GetNextChar's line buffer (:4939), which C keeps per thread.
    private XmlReadContext readContext = new XmlReadContext();

    /**
     * Creates an XmlChan whose source is {@code in} and whose sink is {@code out}, each read or
     * written as UTF-8 text.
     *
     * @param in where Objects' descriptions are read from, or null for standard input
     * @param out where Objects' descriptions are written to, or null for standard output
     */
    public XmlChan(InputStream in, OutputStream out) {
        super(in, out);
    }

    /**
     * Creates an XmlChan whose text comes from the {@link #source} and goes to the {@link #sink} of a
     * subclass. A subclass that does not override one of them reads standard input, or writes
     * standard output, in its place.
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
     * of the IVOA STC-X schema, which is read (see the class description) but in which no Object is
     * written.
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
     * Gets the XmlLength attribute: the most bytes, in UTF-8, in a line of text a write passes to
     * the sink, where the text allows; a value of zero (the default) means that there is no limit.
     * A longer line is cut into pieces, each passed to the sink as a line, only where a line break
     * is white space XML ignores, so that the lines are XML a parser reads as it reads the text
     * uncut: never inside a quoted value, a name or a character. A piece holding a stretch of markup
     * longer than the limit with no place where XML ignores a line break, such as an attribute with
     * its value or an element's name, is longer than XmlLength; C's XmlChan cuts it, as it cuts
     * wherever the count runs out.
     *
     * @return the XmlLength attribute
     */
    public int getXmlLength() {
        return xmlLength == null ? 0 : xmlLength;
    }

    /**
     * Sets the XmlLength attribute. A negative value is stored as zero. A line is cut only where a
     * line break is white space XML ignores, so a line can be longer ({@link #getXmlLength}).
     *
     * @param xmlLength the most bytes in a line, where the text allows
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

    /**
     * Reads the next Object from this XmlChan, from its XML description. The source's lines are
     * joined with nothing between them, and the read stops at the end tag of the element the Object
     * is made from, so the rest of the line, and any element around that one that is still open,
     * are left for the next read. A carriage return that ends a line is part of the line end, and is
     * dropped with it, and a byte order mark that starts the SourceFile or source is passed over.
     *
     * <p>The Object is made from the first element in no namespace or the namespace {@link
     * #AST__XMLNS} whose name is an AST class, or in an IVOA namespace, one whose URI holds {@code
     * STC}, {@code stc}, {@code IVOA} or {@code ivoa}, whose name makes an Object in the V1.20 draft
     * of STC-X: {@code STCResourceProfile}, {@code SearchLocation}, {@code CatalogEntryLocation},
     * {@code ObservationLocation}, {@code ObsDataLocation}, {@code AstroCoordSystem}, {@code
     * TimeFrame}, {@code SpaceFrame}, {@code SpectralFrame} or {@code RedshiftFrame}. With Skip set,
     * other elements are searched for one, and text and markup outside them are passed over; with
     * Skip clear they are an error. The warnings of the previous read or write are discarded.
     *
     * <p>An element in the namespace of STC-X 1.30, whose URI holds {@code stc-v1.30}, is refused
     * when the format is IVOA, whether set or taken from the document, with Skip set or clear.
     *
     * <p>An unset XmlFormat takes the format of the document read: IVOA if an element in an IVOA
     * namespace was met, QUOTED if a value of the Object carried a {@code quoted} attribute, and
     * NATIVE otherwise. If the read fails it is left as it was, and the next read starts a new
     * document with the rest of the line.
     *
     * <p>An Object read that implements {@link NeedsChannelizing} has its {@code unChannelize}
     * method called, as jniast's Channel calls it; an exception it throws is passed on unchanged.
     *
     * @return the Object read, or null if there are no more Objects to read
     * @throws IOException if {@link #source} throws it
     * @throws AstException with status {@code AST__BADIN} if no Object can be made from an element
     *     while Skip is not set, an {@code _attribute} element has no {@code value} or an {@code
     *     _isa} element no {@code class}, a value is not of the type its class reads, or an
     *     Object's element holds anything its class does not read; {@code AST__XMLWF}, {@code
     *     AST__XMLNM}, {@code AST__XMLCM} or {@code AST__XMLPT} if the text is not well-formed XML;
     *     {@code AST__LDERR} if elements are nested more than 131 deep; {@code AST__BADIN} for an
     *     element in the namespace of STC-X 1.30 when the format is IVOA; {@code AST__INTER} if the
     *     format is IVOA and no IVOA reader makes an Object from the element; {@code AST__RDERR} if
     *     the SourceFile cannot be opened; or the error of making the Object from its description
     */
    // C: xmlchan.c Read (:7048-7135).
    @Override
    public AstObject read() throws IOException {
        clearWarnings();
        Format before = formatDefault;
        AstObject obj;
        boolean done = false;
        try {
            obj = readNextObject();
            done = true;
        } finally {
            if (!done) {
                formatDefault = before;
            }
        }
        unChannelize(obj);
        return obj;
    }

    /**
     * Writes an Object to this XmlChan as XML, after any written before. The warnings of the
     * previous read or write are discarded.
     *
     * <p>The Object is an element named after its class, in the namespace {@link #AST__XMLNS},
     * declared as the default namespace or, with XmlPrefix set, for that prefix, which names every
     * element. With XmlFormat QUOTED each string value carries {@code quoted="true"}; IVOA writes as
     * NATIVE does. The whole description is on one line unless Indent is not zero, when each element
     * starts a line indented by its depth. A line longer than XmlLength bytes of UTF-8 is cut into
     * pieces, each passed to the sink as a line, only where a line break is white space XML ignores
     * ({@link #getXmlLength}).
     *
     * <p>A tab, line feed or carriage return in a value is written as a character reference, so that
     * an XML parser reads it back; the description is made in full before any line is written, so a
     * write that fails writes nothing.
     *
     * <p>An Object that implements {@link NeedsChannelizing} has its {@code channelize} method
     * called before it is written, and its {@code unChannelize} method after, as for a Channel.
     *
     * @param obj the Object to write
     * @return the number of Objects written: 1
     * @throws IOException if {@link #sink} throws it
     * @throws AstException with status {@code AST__XMLNM} if XmlPrefix is not an XML name with no
     *     colon, or is {@code xml} or {@code xmlns}; {@code AST__XMLWF} if a value or comment holds a
     *     character XML 1.0 forbids; or {@code AST__WRERR} if the SinkFile cannot be opened
     */
    // C: xmlchan.c Write is channel.c's; WriteEnd (:12427-12545) shows the text and passes each of
    // its lines to OutputText (:6031), the last only if it is not empty.
    @Override
    public int write(AstObject obj) throws IOException {
        channelize(obj);
        clearWarnings();
        // C tests astGetIndent for zero (xmlchan.c:12498), so a negative Indent lays the text out
        // too; ChannelOptions holds a negative Indent as zero.
        ChannelOptions options = new ChannelOptions(getComment(), getFull(), getIndent() != 0 ? 1 : 0);
        // C: xmlchan.c WriteString (:13203) tests for QUOTED alone, so IVOA writes as NATIVE.
        String text = XmlWriter.render(NativeNode.of(obj), options, format() == Format.QUOTED, getXmlPrefix());
        int mxlen = getXmlLength();
        int start = 0;
        for (int nl = text.indexOf('\n'); nl >= 0; nl = text.indexOf('\n', start)) {
            XmlWriter.outputText(text.substring(start, nl), mxlen, this::writeLine);
            start = nl + 1;
        }
        if (start < text.length()) {
            XmlWriter.outputText(text.substring(start), mxlen, this::writeLine);
        }
        flushSinkFile();
        unChannelize(obj);
        return 1;
    }

    /** The next Object from the source, or null if there is none; the document is ended if it cannot be made. */
    private AstObject readNextObject() throws IOException {
        formatDefault = Format.NATIVE;
        XmlElement elem = XmlReader.readUsableElement(readContext, this::readXmlLine, getSkip(), this::isUsable);
        if (elem == null) {
            return null;
        }
        boolean made = false;
        try {
            AstObject obj = makeObject(elem);
            made = true;
            return obj;
        } finally {
            if (!made) {
                // C: xmlchan.c:7125.
                readContext.discardDocument();
            }
        }
    }

    /** The next line of the SourceFile or source, as a read reads it ({@link #xmlLine}), or null at the end. */
    private String readXmlLine() throws IOException {
        boolean first = atSourceStart();
        String line = readLine();
        return line == null ? null : xmlLine(line, first);
    }

    /**
     * The text a read takes from {@code line}, a line of the SourceFile or source: the line without
     * one carriage return that ends it, and, if it is the first line of the SourceFile or source
     * ({@code first}), without a byte order mark, U+FEFF, that starts it.
     *
     * <p>A carriage return and the line feed after it are one line end (XML 1.0 §2.11), and a read
     * joins lines with nothing between them, so the carriage return of a line end, which a SourceFile
     * with CRLF line ends leaves on each line, is no more part of the text than its line feed. A
     * UTF-8 document may start with a byte order mark (XML 1.0 §4.3.3 and Appendix F), which is not
     * part of its text either. C keeps both. It reads the carriage return as the next character of
     * the text: in character data or an attribute value, which xml.c {@code CleanText} (:3312)
     * cleans, it becomes a line feed (the probe case {@code std-cr-line-end-in-value} reads the
     * Title {@code ab}, LF, {@code cd}), but in a namespace URI, which is not cleaned, it stays a
     * carriage return, so that a URI cut there is no longer AST's ({@code
     * std-cr-line-end-in-namespace}, AST__BADIN). The mark is character data outside every
     * element, which C refuses.
     */
    static String xmlLine(String line, boolean first) {
        int start = first && line.startsWith("\uFEFF") ? 1 : 0;
        int end = line.endsWith("\r") ? line.length() - 1 : line.length();
        return line.substring(start, Math.max(start, end));
    }

    /**
     * Whether an Object can be made from {@code elem}: it is an IVOA element whose name has a reader
     * ({@link IvoaReader#findIvoaClass}), or its namespace is none or {@link #AST__XMLNS} and its
     * name is a class C has a loader for. An element in an IVOA namespace sets the format default to
     * IVOA, whether or not it is usable.
     */
    // C: xmlchan.c IsUsable (:5217-5317).
    private boolean isUsable(XmlElement elem) {
        boolean result = false;
        IvoaReader.IvoaClass cls = IvoaReader.findIvoaClass(elem);
        if (cls.ivoa) {
            if (cls.reader != null) {
                result = true;
            }
            formatDefault = Format.IVOA;
        }
        String uri = elem.namespace;
        if (!result && (uri == null || AST__XMLNS.equals(uri))) {
            result = NativeStream.hasLoader(elem.name);
        }
        return result;
    }

    /** The Object made from {@code elem}, once it is checked that its class used everything in it. */
    // C: xmlchan.c MakeAstFromXml (:5319-5442) and Remove (:8900).
    private AstObject makeObject(XmlElement elem) {
        if (format() == Format.IVOA) {
            // C: xmlchan.c:5380-5396. C reads an element of any IVOA namespace with its V1.20
            // readers; refusing STC-X 1.30 is the port's own. The readers use the element without
            // taking items out of it, so there is no leftover report, which C prevents by deleting
            // every item after the reader returns.
            IvoaReader.IvoaClass cls = IvoaReader.findIvoaClass(elem);
            if (cls.version == IvoaReader.StcxVersion.V1_30) {
                throw IvoaReader.v130Refusal(elem.namespace);
            }
            if (cls.ivoa && cls.reader != null) {
                return cls.reader.read(this, elem);
            }
            throw IvoaReader.noReader(elem);
        }
        boolean[] sawQuoted = {false};
        NativeNode node = XmlObjectReader.nodeFromElement(elem, sawQuoted);
        // C: xmlchan.c:7758-7762.
        if (sawQuoted[0] && formatDefault == Format.NATIVE) {
            formatDefault = Format.QUOTED;
        }
        AstObject obj = loadDescription(node);
        XmlObjectReader.reportLeftovers(elem, node);
        return obj;
    }

    /**
     * Reports the condition {@code msg} met in reading {@code elem}.
     *
     * <p>A {@link IvoaReader.Severity#WARNING}, with Strict clear, adds the warning {@code
     * astRead(XmlChan): Warning whilst reading a <name> element: <msg>} ({@code an} before a vowel)
     * at level 1, so only when the ReportLevel is at least 1. With Strict set, and for a {@link
     * IvoaReader.Severity#FAILURE}, the condition is the error {@link #fail}, whatever the
     * ReportLevel.
     *
     * @param elem the element being read
     * @param severity how serious the condition is
     * @param msg the condition
     * @throws AstException with status {@code AST__BADIN} when the condition is an error
     */
    // C: xmlchan.c Report (:9017-9075). Its RESET severity has no caller; the warnings are cleared
    // at the start of every read. The article is C's ANA macro (:223), for which an empty name,
    // whose first byte is the terminating NUL that strchr finds, takes "an".
    void report(XmlElement elem, IvoaReader.Severity severity, String msg) {
        if (severity == IvoaReader.Severity.WARNING && !getStrict()) {
            String name = elem.name;
            String article = name.isEmpty() || "AaEeIiOoUu".indexOf(name.charAt(0)) >= 0 ? "an" : "a";
            addWarning(
                    "XmlChan",
                    1,
                    "astRead(XmlChan): Warning whilst reading " + article + " " + name + " element: " + msg,
                    "astRead");
        } else {
            throw fail(elem, msg);
        }
    }

    /**
     * The error of a condition {@code msg} met in reading {@code elem} that stops the read: {@code
     * AST__BADIN} {@code astRead(XmlChan): Failed to read <tag> element: <msg>}, {@code <tag>} the
     * element's opening tag as {@link IvoaReader#getTag} gives it, as {@link #report} gives it for a
     * {@link IvoaReader.Severity#FAILURE}.
     *
     * @param elem the element being read
     * @param msg the condition
     * @return the error
     */
    // C: xmlchan.c Report (:9017-9075), its FAILURE severity, which always ends in astError; a reader
    // throws this error at once, where C goes on with the status set.
    AstException fail(XmlElement elem, String msg) {
        return Ast.err(
                AstException.AST__BADIN,
                "astRead(XmlChan): Failed to read " + IvoaReader.getTag(elem) + " element: " + msg);
    }

    /** A copy starts reading on a fresh line outside every element. */
    // C: xmlchan.c Copy (:13524) sets readcontext to NULL and reset_source to 1.
    @Override
    void deepCopy() {
        super.deepCopy();
        readContext = readContext.fresh();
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
