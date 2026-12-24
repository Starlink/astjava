package uk.ac.starlink.ast;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * A Channel that reads and writes Objects as YAML.
 *
 * <p>YAML does not define a way to store coordinate systems or transformations, so a YamlChan reads
 * and writes the YAML of a schema that does, which the YamlEncoding attribute names. The text is
 * read from the {@link #source} and written to the {@link #sink}, or to and from the SourceFile and
 * SinkFile attributes' files; with none of these it is read from standard input and written to
 * standard output.
 *
 * <p>The YamlChan attributes are YamlEncoding, VerboseRead and PreserveName, and its default for the
 * Channel attribute Indent is 2, with only values from 1 to 10 accepted. A YamlChan is saved in the
 * Native encoding with its attributes, as any Object is.
 *
 * <p>In the NATIVE encoding any Object can be written, and read back without loss. In the
 * ASDF encoding a FrameSet is written as a GWCS object, and read from one. ASDF cannot hold every Frame
 * and Mapping, and does not keep the attributes of those it can.
 *
 * @see <a href='http://star-www.rl.ac.uk/cgi-bin/htxserver/sun211.htx/?xref_YamlChan'>AST YamlChan</a>
 */
public class YamlChan extends Channel {

    /** The values of the YamlEncoding attribute: the schemas by which an Object is written as YAML. */
    enum Encoding {
        /** The ASDF schemas, which GWCS uses to describe the WCS of an ASDF file. */
        ASDF,
        /** The YAML form of the Native text. */
        NATIVE;

        /** The encoding whose name is {@code name} in any case, or null if there is none. */
        // C: yamlchan.c FindString.
        static Encoding named(String name) {
            for (Encoding e : values()) {
                if (FitsCard.equalsIgnoreAsciiCase(e.name(), name)) {
                    return e;
                }
            }
            return null;
        }
    }

    /** The name a Native dump gives an unset YamlEncoding. */
    private static final String UNKNOWN = "UNKNOWN";

    /** The YamlEncoding attribute, or null when unset. */
    private Encoding yamlEncoding;

    /** The VerboseRead attribute, or null when unset. */
    private Boolean verboseRead;

    /** The PreserveName attribute, or null when unset. */
    private Boolean preserveName;

    /**
     * Creates a YamlChan whose source is {@code in} and whose sink is {@code out}, each read or
     * written as UTF-8 text.
     *
     * @param in where Objects' descriptions are read from, or null for standard input
     * @param out where Objects' descriptions are written to, or null for standard output
     */
    public YamlChan(InputStream in, OutputStream out) {
        super(in, out);
    }

    /**
     * Creates a YamlChan whose text comes from the {@link #source} and goes to the {@link #sink} of
     * a subclass. A subclass that does not override one of them reads standard input, or writes
     * standard output, in its place.
     */
    protected YamlChan() {
        super();
    }

    /**
     * Constructs a YamlChan from its description, as C's {@code astLoadYamlChan} does. It has no
     * source or sink, so reads standard input and writes standard output. Any Indent is accepted.
     * {@code YamlEnc} is an encoding's name in any case, or exactly {@code UNKNOWN} for an unset
     * YamlEncoding.
     *
     * @throws AstException with status {@code AST__RDERR} if {@code YamlEnc} is not one of these
     */
    YamlChan(NativeNode node) {
        super(node);
        NativeNode part = node.section("YamlChan");
        Long verbose = part.getIntIfSet("VerboseRead");
        verboseRead = verbose == null ? null : verbose != 0;
        Long preserve = part.getIntIfSet("PreserveName");
        preserveName = preserve == null ? null : preserve != 0;
        String name = part.readString("YamlEnc", UNKNOWN);
        if (!UNKNOWN.equals(name)) {
            yamlEncoding = Encoding.named(name);
            if (yamlEncoding == null) {
                throw Ast.err(
                        AstException.AST__RDERR,
                        "astRead(" + part.channelClass + "): Illegal value '" + name
                                + "' supplied for the YamlChan component 'YamlEnc'.");
            }
        }
    }

    /** The YamlEncoding attribute. */
    Encoding encoding() {
        return yamlEncoding == null ? Encoding.ASDF : yamlEncoding;
    }

    /**
     * Gets the YamlEncoding attribute: the schema Objects are read and written in, {@code "ASDF"}
     * or {@code "NATIVE"}.
     *
     * <p>ASDF is the set of schemas of the Space Telescope Science Institute, which GWCS uses to
     * describe the WCS of an ASDF file. NATIVE is a YAML form of the text a basic Channel writes,
     * in which any Object can be written.
     *
     * <p>The default is ASDF. A read with the attribute unset sets it to the encoding that the tags
     * of the document show.
     *
     * @return the YamlEncoding attribute
     */
    public String getYamlEncoding() {
        return getC("YamlEncoding");
    }

    /**
     * Sets the YamlEncoding attribute. The name is case insensitive and may be abbreviated.
     *
     * @param yamlEncoding the schema, {@code "ASDF"} or {@code "NATIVE"}
     * @throws AstException with status {@code AST__BADAT} if it is not the name of an encoding
     */
    public void setYamlEncoding(String yamlEncoding) {
        setC("YamlEncoding", yamlEncoding);
    }

    /**
     * Gets the VerboseRead attribute: whether YAML text is copied to standard output as it is read
     * (default false), which can help to find the place of a syntax error.
     *
     * @return the VerboseRead attribute
     */
    public boolean getVerboseRead() {
        return verboseRead != null && verboseRead;
    }

    /**
     * Sets the VerboseRead attribute.
     *
     * @param verboseRead whether to copy YAML text to standard output as it is read
     */
    public void setVerboseRead(boolean verboseRead) {
        setB("VerboseRead", verboseRead);
    }

    /**
     * Gets the PreserveName attribute: whether reading ASDF stores the {@code name} property of a
     * transform as the Ident attribute of the Mapping made from it, rather than as its ID (the
     * default, false). Unlike an ID, an Ident is copied with the Mapping, but a Mapping whose Ident
     * is set cannot be simplified.
     *
     * @return the PreserveName attribute
     */
    public boolean getPreserveName() {
        return preserveName != null && preserveName;
    }

    /**
     * Sets the PreserveName attribute.
     *
     * @param preserveName whether to store ASDF names as Ident values
     */
    public void setPreserveName(boolean preserveName) {
        setB("PreserveName", preserveName);
    }

    /**
     * Reads an Object from this YamlChan. The warnings of the previous read or write are discarded.
     *
     * <p>The source must hold one YAML document, whose top level is a mapping. In the NATIVE encoding the
     * Object is the first entry of that mapping tagged with an AST class.
     *
     * <p>In the ASDF encoding it is a FrameSet made from the first entry that is a GWCS {@code wcs}, or
     * from the first element that is one of an entry that is a sequence. A {@code wcs} nested deeper is
     * not found. The FrameSet has a Frame for each step, a celestial frame giving a SkyFrame, and the
     * last is its current Frame. Reading stops at the end of the {@code wcs}, so what follows it, such as
     * the binary blocks of an ASDF file, is not read. The values of arrays must be in the document
     * itself, not in those blocks. A frame or transform of a kind AST does not support is an error, as is
     * one of a version of its schema that is later than those AST knows.
     *
     * <p>If the YamlEncoding attribute is not set, the read sets it to the encoding that the tags of
     * the document show, and it stays set for later reads and writes, even if the read then fails.
     *
     * <p>An Object that implements {@link NeedsChannelizing} has its {@code unChannelize} method
     * called after it is read, as for a Channel.
     *
     * @return the Object read, never null
     * @throws IOException if {@link #source} throws it
     * @throws AstException with status {@code AST__LYAML} if the text is not YAML; {@code AST__YAML}
     *     if it is not a single document whose top level is a mapping, or nests more than 131 deep, or
     *     has anchors and aliases that copy more than 100000 values; {@code AST__BASDF} for an alias to
     *     an anchor that names no entry; {@code AST__BADAT} if YamlEncoding is not set and no tag
     *     shows an encoding; {@code AST__NOTMP} if the document holds no Object; {@code AST__BADIN} for an item
     *     holding a mapping or sequence that is not tagged with an AST class; or an error that a
     *     Channel gives in reading the Object's description. In the ASDF encoding, also {@code
     *     AST__BASDF} or {@code AST__BYAML} for an object of an unsupported class, version or form;
     *     {@code AST__YAML} for transforms nested more than 129 deep, a Mapping that would combine more
     *     than 129, simplifications of more than 20000 values or a frame of more than 10000 axes; or the
     *     error of creating a Mapping or Frame from the values given
     */
    // C: yamlchan.c Read (:1729) and YamlToAst (:21249).
    @Override
    public AstObject read() throws IOException {
        clearWarnings();
        YamlTree tree = new YamlTree(new YamlEventReader(this::readLine, getVerboseRead()));
        KeyMap km = tree.build();
        if (yamlEncoding == null) {
            Encoding shown = tree.defaultEncoding();
            if (shown == null) {
                // C sets the attribute to its unknown encoding, which the setter refuses.
                throw Ast.err(
                        AstException.AST__BADAT, "astSetYamlEncoding: Unknown YAML formatting system -1 supplied.");
            }
            yamlEncoding = shown;
        }
        for (String key : km.sortedKeys()) {
            // A kept text is not an entry of the document.
            if (km.mapType(key) == KeyMap.AST__OBJECTTYPE && !YamlTree.SOURCE_TEXT.equals(key)) {
                for (AstObject entry : km.mapGet1A(key)) {
                    AstObject obj =
                            yamlEncoding == Encoding.ASDF ? readAsdf((KeyMap) entry) : readNative((KeyMap) entry);
                    if (obj != null) {
                        unChannelize(obj);
                        return obj;
                    }
                }
            }
        }
        throw Ast.err(
                AstException.AST__NOTMP, "astRead(YamlChan): No suitable object was found in the supplied YAML text");
    }

    /** The FrameSet the mapping {@code km} describes, or null if it is not a GWCS {@code wcs}. */
    private AstObject readAsdf(KeyMap km) {
        return YamlAsdfClass.isA(km, "wcs") ? YamlAsdfFrames.readWcs(new YamlAsdfReader(getPreserveName()), km) : null;
    }

    /** The Object the mapping {@code km} describes, or null if it is not tagged with an AST class. */
    // C: yamlchan.c ReadNative (:9428).
    private AstObject readNative(KeyMap km) throws IOException {
        try {
            String cls = YamlNativeReader.nativeClass(km);
            if (cls == null) {
                return null;
            }
            NativeStream reader =
                    new NativeStream(new YamlNativeReader(km, cls), "YamlChan", getStrict(), getReportLevel());
            try {
                return readObject(reader, mark -> {});
            } finally {
                for (String w : reader.warnings) {
                    addWarning(w);
                }
            }
        } catch (AstException e) {
            throw Ast.withContext(e, "Error occurred when reading a native AST object.");
        }
    }

    /**
     * Writes an Object to this YamlChan as a YAML document, after any written before. The warnings of
     * the previous read or write are discarded.
     *
     * <p>In the NATIVE encoding the document holds what a basic Channel with the same Full writes for
     * the Object, less its comments and the unset values it writes as comments. Each level of nesting
     * is indented by Indent, taken to be 2 if it is 1 or 10. Lines written before an error stay in
     * the sink.
     *
     * <p>An Object that implements {@link NeedsChannelizing} has its {@code channelize} method
     * called before it is written, and its {@code unChannelize} method after, as for a Channel.
     *
     * <p>In the ASDF encoding the document holds a FrameSet as a GWCS {@code wcs}, any other Frame as a
     * GWCS {@code frame} and any other Mapping as a {@code transform}. Of a FrameSet, only the Frames on
     * the path from its base to its current Frame are written. Nothing is written, and 0 is returned, for
     * an Object that is none of these, or has a part that ASDF cannot hold: a Frame other than a
     * SkyFrame and a basic Frame, a SkyFrame whose System has no equivalent in astropy, and a Mapping
     * whose class, or whose inverse, has none in ASDF.
     *
     * <p>Mappings nested more deeply than {@link #read} allows can be written as ASDF: a CmpMap made by
     * joining more than 64 Mappings in series one at a time is written, but its document is not read back.
     *
     * @param obj the Object to write
     * @return the number of Objects written: 1, or 0 if ASDF cannot hold the Object
     * @throws IOException if {@link #sink} throws it
     * @throws AstException with status {@code AST__WRERR} if the SinkFile cannot be opened; and in the
     *     ASDF encoding with status {@code AST__YAML} for Mappings nested too deeply, or a polynomial
     *     whose table of coefficients would be too large
     */
    // C: yamlchan.c Write (:2333).
    @Override
    public int write(AstObject obj) throws IOException {
        channelize(obj);
        clearWarnings();
        YamlEmitter out = new YamlEmitter(this::writeLine, getIndent());
        int written = 1;
        if (encoding() == Encoding.ASDF) {
            KeyMap tree = new YamlAsdfWriter(getPreserveName()).tree(obj);
            if (tree == null) {
                written = 0;
            } else {
                YamlAsdfEmitter.write(out, YamlAsdfWriter.rootKey(obj), tree);
            }
        } else {
            YamlNativeWriter.write(NativeNode.of(obj), out, getFull());
        }
        flushSinkFile();
        unChannelize(obj);
        return written;
    }

    /** The Indent attribute, whose default for a YamlChan is 2 (yamlchan.c {@code GetIndent}). */
    @Override
    int getIndent() {
        return testAttrib("indent") ? super.getIndent() : 2;
    }

    /**
     * Sets the Indent attribute.
     *
     * @throws AstException with status {@code AST__ATSER} if it is not from 1 to 10
     */
    // C: yamlchan.c SetIndent (:1940).
    @Override
    void setIndent(int indent) {
        if (indent < 1 || indent > 10) {
            String cls = astClass();
            throw Ast.withContext(
                    Ast.err(
                            AstException.AST__ATSER,
                            "astSetIndent(" + cls + "): Supplied Indent value (" + indent + ") is illegal for a " + cls
                                    + "."),
                    "Indent must be in the range 1 to 10 inclusive.");
        }
        super.setIndent(indent);
    }

    @Override
    String dumpComment() {
        return "YAML I/O Channel";
    }

    /**
     * Writes the description of this YamlChan, as yamlchan.c {@code Dump} does: the Object and
     * Channel parts, then VerboseRead, PreserveName and YamlEnc (which is written as a comment if
     * unset).
     */
    @Override
    void dump(NativeNode node) {
        super.dump(node);
        node.writeIsA("Channel", "Basic I/O Channel");
        boolean verbose = getVerboseRead();
        node.writeInt(
                "VerboseRead",
                verboseRead != null,
                false,
                verbose ? 1 : 0,
                verbose ? "Echo YAML as it is read" : "Do not echo YAML as it is read");
        boolean preserve = getPreserveName();
        node.writeInt(
                "PreserveName",
                preserveName != null,
                false,
                preserve ? 1 : 0,
                preserve ? "Store ASDF 'name' as AST 'Ident'" : "Store ASDF 'name' as AST 'Id'");
        node.writeString("YamlEnc", yamlEncoding != null, true, encoding().name(), "Encoding system");
    }

    @Override
    String getAttrib(String attrib) {
        switch (attrib) {
            case "verboseread":
                return getVerboseRead() ? "1" : "0";
            case "preservename":
                return getPreserveName() ? "1" : "0";
            case "yamlencoding":
                return encoding().name();
            default:
                return super.getAttrib(attrib);
        }
    }

    @Override
    void setAttrib(String attrib, String value) {
        Integer ival = CScan.scanInt(value);
        if ("verboseread".equals(attrib) && ival != null) {
            verboseRead = ival != 0;
        } else if ("preservename".equals(attrib) && ival != null) {
            preserveName = ival != 0;
        } else if ("yamlencoding".equals(attrib) && value.indexOf('\n') < 0 && !value.isEmpty()) {
            // C compares as many characters as the value has, so an abbreviation matches; the
            // message shows the value as given.
            String name = value.substring(0, FitsCard.chrLen(value));
            Encoding found = null;
            for (Encoding e : Encoding.values()) {
                if (found == null
                        && name.length() <= e.name().length()
                        && FitsCard.equalsIgnoreAsciiCase(e.name().substring(0, name.length()), name)) {
                    found = e;
                }
            }
            if (found == null) {
                throw Ast.err(
                        AstException.AST__BADAT,
                        "astSet(" + astClass() + "): Unknown YAML encoding '" + value + "' requested for a "
                                + astClass() + ".");
            }
            yamlEncoding = found;
        } else {
            super.setAttrib(attrib, value);
        }
    }

    @Override
    boolean testAttrib(String attrib) {
        switch (attrib) {
            case "verboseread":
                return verboseRead != null;
            case "preservename":
                return preserveName != null;
            case "yamlencoding":
                return yamlEncoding != null;
            default:
                return super.testAttrib(attrib);
        }
    }

    @Override
    void clearAttrib(String attrib) {
        switch (attrib) {
            case "verboseread":
                verboseRead = null;
                break;
            case "preservename":
                preserveName = null;
                break;
            case "yamlencoding":
                yamlEncoding = null;
                break;
            default:
                super.clearAttrib(attrib);
        }
    }
}
