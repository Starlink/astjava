package uk.ac.starlink.ast;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * A Channel that reads and writes {@link Moc}s as text, in the string or JSON form that version 1.1
 * of the MOC recommendation of the IVOA describes, such as {@code 1/3 2/37 101-103} and {@code
 * {"1":[3],"2":[37,101,102,103]}}.
 *
 * <p>The text is read from the {@link #source} and written to the {@link #sink}, or to and from the
 * SourceFile and SinkFile attributes' files; with none of these it is read from standard input and
 * written to standard output.
 *
 * <p>The MocChan attributes are MocFormat and MocLineLen. It has those of a Channel too, but does
 * not use the ones that control how an Object is described. A MocChan is saved in the Native
 * encoding with its attributes, as any Object is.
 *
 * @see <a href='http://star-www.rl.ac.uk/cgi-bin/htxserver/sun211.htx/?xref_MocChan'>AST MocChan</a>
 */
// Ported from C mocchan.c, with Rust channel/mocchan.rs.
public class MocChan extends Channel {

    /** The values of the MocFormat attribute, in the order in which C compares a name with them. */
    enum Format {
        /** The string form. */
        STRING("JSON", "JSON means STRING (backwards compatibility)"),
        /** The JSON form. */
        JSON("STRING", "STRING means JSON (backwards compatibility)"),
        /** Not known, as when unset; the string form is written. */
        UNKNOWN("UNKNOWN", "Format");

        /**
         * The name in a Native dump. Those of the two forms are the wrong way round; every version
         * of C writes and reads them so, and so every dump means the same to all.
         */
        final String dumpName;

        /** What a dump says of the name. */
        final String dumpComment;

        Format(String dumpName, String dumpComment) {
            this.dumpName = dumpName;
            this.dumpComment = dumpComment;
        }
    }

    /** The MocLineLen attribute when unset. */
    private static final int DEFAULT_LINE_LEN = 80;

    /** The MocFormat attribute, which is unset if it is {@link Format#UNKNOWN}. */
    private Format mocFormat = Format.UNKNOWN;

    /** The MocLineLen attribute, or null when unset. */
    private Integer mocLineLen;

    /**
     * Creates a MocChan whose source is {@code in} and whose sink is {@code out}, each read or
     * written as UTF-8 text.
     *
     * @param in where the text of a MOC is read from, or null for standard input
     * @param out where the text of a MOC is written to, or null for standard output
     */
    public MocChan(InputStream in, OutputStream out) {
        super(in, out);
    }

    /**
     * Creates a MocChan whose text comes from the {@link #source} and goes to the {@link #sink} of a
     * subclass. A subclass that does not override one of them reads standard input, or writes
     * standard output, in its place.
     */
    protected MocChan() {
        super();
    }

    /**
     * Constructs a MocChan from its description, as C's {@code astLoadMocChan} does. It has no source
     * or sink, so reads standard input and writes standard output.
     *
     * @throws AstException with status {@code AST__RDERR} if {@code MocEnc} is neither {@code
     *     UNKNOWN} nor the name of a format in any case
     */
    MocChan(NativeNode node) {
        super(node);
        NativeNode part = node.section("MocChan");
        String name = part.readString("MocEnc", Format.UNKNOWN.dumpName);
        if (!Format.UNKNOWN.dumpName.equals(name)) {
            if (chrMatch(name, Format.STRING.dumpName)) {
                mocFormat = Format.STRING;
            } else if (chrMatch(name, Format.JSON.dumpName)) {
                mocFormat = Format.JSON;
            } else {
                throw Ast.err(
                        AstException.AST__RDERR,
                        "astRead(" + part.channelClass + "): Illegal value '" + name
                                + "' supplied for the MocChan component 'MocEnc'.");
            }
        }
        int len = part.readInt("MocLLn", -Integer.MAX_VALUE);
        if (len != -Integer.MAX_VALUE) {
            mocLineLen = Math.max(0, len);
        }
    }

    /**
     * Gets the MocFormat attribute: the form in which a Moc is written, {@code "STRING"}, {@code
     * "JSON"} or, the default, {@code "UNKNOWN"}, with which the string form is written.
     *
     * <p>A read finds the form from the text, whatever the value of the attribute, and then sets the
     * attribute to it.
     *
     * @return the MocFormat attribute
     */
    public String getMocFormat() {
        return getC("MocFormat");
    }

    /**
     * Sets the MocFormat attribute. The name is case insensitive and may be abbreviated.
     *
     * @param mocFormat the form, {@code "STRING"} or {@code "JSON"}, or {@code "UNKNOWN"} to clear the
     *     attribute
     * @throws AstException with status {@code AST__BADAT} if it is none of these
     */
    public void setMocFormat(String mocFormat) {
        setC("MocFormat", mocFormat);
    }

    /**
     * Gets the MocLineLen attribute: the most characters in a line of the text written (default 80).
     * A line may be shorter, since no value is divided between lines: each line but the last ends
     * after a space or comma.
     *
     * @return the MocLineLen attribute
     */
    public int getMocLineLen() {
        return mocLineLen == null ? DEFAULT_LINE_LEN : mocLineLen;
    }

    /**
     * Sets the MocLineLen attribute.
     *
     * @param mocLineLen the most characters in a line; a negative value is stored as 0, which is too
     *     few for any Moc
     */
    public void setMocLineLen(int mocLineLen) {
        setI("MocLineLen", mocLineLen);
    }

    /**
     * Reads a Moc from this MocChan. The warnings of the previous read or write are discarded.
     *
     * <p>All the lines left in the source are read, as one text in either form, so that a value may
     * continue from one line to the next; the first character that is not white space shows which
     * form it is, and the MocFormat attribute is set to that. The MaxOrder of the Moc is the highest
     * order in the text.
     *
     * <p>If the text is not a MOC the read stops there, leaving MocFormat as it was and the lines that
     * follow for the next read.
     *
     * @return the Moc read, never null
     * @throws IOException if {@link #source} throws it
     * @throws AstException with status {@code AST__INMOC} if the text is not a MOC, or there is none,
     *     as when an earlier read has used it; {@code AST__RDERR} if the SourceFile cannot be opened;
     *     or {@code AST__BGMOC} if the Moc would have too many cells
     */
    @Override
    public AstObject read() throws IOException {
        clearWarnings();
        Moc moc = new Moc();
        boolean json = MocText.read(moc, -1, this::readLine, "astRead");
        moc.mocNorm(false, Moc.AST__OR, 0);
        mocFormat = json ? Format.JSON : Format.STRING;
        return moc;
    }

    /**
     * Writes a Moc to this MocChan as text, in lines of at most MocLineLen characters. The warnings of
     * the previous read or write are discarded.
     *
     * <p>The JSON form is written if the MocFormat attribute is {@code "JSON"}, and otherwise the
     * string form. Lines written before an error stay in the sink.
     *
     * <p>An Object that implements {@link NeedsChannelizing} has its {@code channelize} method
     * called before it is written, and its {@code unChannelize} method after, as for a Channel.
     *
     * @param obj the Object to write
     * @return the number of Objects written: 1 for a Moc, or 0 for any other Object, of which nothing
     *     is written
     * @throws IOException if {@link #sink} throws it
     * @throws AstException with status {@code AST__SMBUF} if a line is too short to hold a value,
     *     {@code AST__WRERR} if the SinkFile cannot be opened, or {@code AST__BGMOC} if the Moc has too
     *     many cells
     */
    @Override
    public int write(AstObject obj) throws IOException {
        clearWarnings();
        if (!(obj instanceof Moc)) {
            return 0;
        }
        channelize(obj);
        MocText.write((Moc) obj, mocFormat == Format.JSON, getMocLineLen(), this::writeLine, "astWrite");
        flushSinkFile();
        unChannelize(obj);
        return 1;
    }

    /** That of C, which is the one of the StcsChan class. */
    @Override
    String dumpComment() {
        return "STC-S I/O Channel";
    }

    /**
     * Writes the description of this MocChan, as mocchan.c {@code Dump} does: the Object and Channel
     * parts, then MocEnc (which is written as a comment if unset) and MocLLn.
     */
    @Override
    void dump(NativeNode node) {
        super.dump(node);
        node.writeIsA("Channel", "Basic I/O Channel");
        node.writeString("MocEnc", mocFormat != Format.UNKNOWN, true, mocFormat.dumpName, mocFormat.dumpComment);
        node.writeInt("MocLLn", mocLineLen != null, false, getMocLineLen(), "Moc line length");
    }

    @Override
    String getAttrib(String attrib) {
        switch (attrib) {
            case "mocformat":
                return mocFormat.name();
            case "moclinelen":
                return String.valueOf(getMocLineLen());
            default:
                return super.getAttrib(attrib);
        }
    }

    @Override
    void setAttrib(String attrib, String value) {
        if ("mocformat".equals(attrib) && value.indexOf('\n') < 0 && !value.isEmpty()) {
            // C compares as many characters as the value has, so an abbreviation matches.
            int nc = FitsCard.chrLen(value);
            for (Format f : Format.values()) {
                if (chrMatchN(value, f.name(), nc)) {
                    mocFormat = f;
                    return;
                }
            }
            throw Ast.err(
                    AstException.AST__BADAT, "astSet(" + astClass() + "): Unknown MOC form '" + value + "' requested.");
        }
        Integer ival = "moclinelen".equals(attrib) ? CScan.scanInt(value) : null;
        if (ival != null) {
            mocLineLen = Math.max(0, ival);
        } else {
            super.setAttrib(attrib, value);
        }
    }

    @Override
    boolean testAttrib(String attrib) {
        switch (attrib) {
            case "mocformat":
                return mocFormat != Format.UNKNOWN;
            case "moclinelen":
                return mocLineLen != null;
            default:
                return super.testAttrib(attrib);
        }
    }

    @Override
    void clearAttrib(String attrib) {
        switch (attrib) {
            case "mocformat":
                mocFormat = Format.UNKNOWN;
                break;
            case "moclinelen":
                mocLineLen = null;
                break;
            default:
                super.clearAttrib(attrib);
        }
    }
}
