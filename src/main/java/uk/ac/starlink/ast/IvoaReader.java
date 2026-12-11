package uk.ac.starlink.ast;

/**
 * Reading Objects from the IVOA (STC-X) format of an XmlChan: which elements are IVOA, the STC-X
 * version their namespace names, the reader of each element that makes an Object, and the reporting
 * and value parsing the readers share (Rust {@code channel/xmlchan/ivoa/mod.rs}).
 *
 * <p>An element is IVOA when its namespace URI holds {@code STC}, {@code stc}, {@code IVOA} or
 * {@code ivoa}. Ten element names make an Object: {@code STCResourceProfile}, {@code
 * SearchLocation}, {@code CatalogEntryLocation}, {@code ObservationLocation}, {@code
 * ObsDataLocation}, {@code AstroCoordSystem}, {@code TimeFrame}, {@code SpaceFrame}, {@code
 * SpectralFrame} and {@code RedshiftFrame}.
 *
 * <p>A reader reports a condition it meets through {@link XmlChan#report}: a warning is kept with
 * the Channel's warnings, or is an error when Strict is set, and a failure is always an error.
 */
// C: xmlchan.c. FindIVOAClass (:4250-4373) is findIvoaClass; Report (:9017-9075) is
// XmlChan.report; ScanIVOAElement (:9077-9279) is scanIvoaElement, whose result is a Java object,
// so FreeIVOAScan (:4648) has no counterpart. The value helpers are FindElement (:4156), ElemValueD
// (:3663), ElemListD (:3525), AttrValueD (:2249), AttrValueI (:2329), AttrValueB (:2407) and
// FillAndLims (:3984).
//
// FindAttribute (:4045) and FindString (:4565) are not here: C calls FindAttribute only from the
// NATIVE loaders' Read<Type> functions (:7312, :7429, :7539, :7748), which XmlObjectReader reads
// through the Native description, and FindString only from the XmlChan loader (:14442), which
// XmlChan's own loading of XmlFmt ports. No IVOA reader calls either.
//
// C formats most report messages with snprintf into a 200-byte buffer, so a message is cut at 199
// bytes; cBuffer does that cut.
final class IvoaReader {

    private IvoaReader() {}

    /** The version of the STC-X schema an IVOA namespace URI names. */
    enum StcxVersion {
        /** The V1.20 draft, which the readers read. */
        V1_20,
        /** STC-X 1.30, the schema of the adopted standard (STC-X 1.33), which is refused. */
        V1_30
    }

    /** A function that makes an Object from an IVOA element. */
    // C: xmlchan.c IVOAReader.
    @FunctionalInterface
    interface Reader {
        /**
         * The Object made from {@code elem}.
         *
         * @param chan the XmlChan reading, which keeps the warnings
         * @param elem the element
         * @return the Object
         */
        AstObject read(XmlChan chan, XmlElement elem);
    }

    /** What {@link #findIvoaClass} finds out about an element. */
    static final class IvoaClass {

        /** Whether the element is in an IVOA namespace. */
        final boolean ivoa;

        /** The STC-X version the namespace names, null when it is not IVOA. */
        final StcxVersion version;

        /** The reader that makes an Object from the element, null when it is not IVOA or its name makes no Object. */
        final Reader reader;

        IvoaClass(boolean ivoa, StcxVersion version, Reader reader) {
            this.ivoa = ivoa;
            this.version = version;
            this.reader = reader;
        }
    }

    /** How serious a condition a reader reports is. */
    enum Severity {
        /** The element is read on; the condition is a warning, or an error when Strict is set. */
        WARNING,
        /** The element cannot be read; the condition is an error. */
        FAILURE
    }

    /** The size of C's buffer for a report message, which holds one byte fewer of text. */
    private static final int BUFF_LEN = 200;

    /**
     * The STC-X version {@code uri} names: {@link StcxVersion#V1_30} for a URI holding {@code
     * stc-v1.30}, {@link StcxVersion#V1_20} for any other IVOA namespace, and null for a namespace
     * that is not IVOA.
     */
    // The version is the port's own: C (xmlchan.c FindIVOAClass, :4314-4325) reads every IVOA
    // namespace with its V1.20 readers. stc-v1.20, STCcoords/v1.20 and STCregion/v1.20 name V1.20,
    // and so, as C's acceptance, does any other URI holding one of C's four substrings.
    static StcxVersion stcxVersion(String uri) {
        if (!isIvoaNamespace(uri)) {
            return null;
        } else if (uri.contains("stc-v1.30")) {
            return StcxVersion.V1_30;
        } else {
            return StcxVersion.V1_20;
        }
    }

    /**
     * Whether {@code uri} is the namespace of an IVOA (STC-X) element: one that holds {@code STC},
     * {@code stc}, {@code IVOA} or {@code ivoa}.
     */
    // C: xmlchan.c FindIVOAClass (:4314-4325).
    static boolean isIvoaNamespace(String uri) {
        return uri.contains("STC") || uri.contains("stc") || uri.contains("IVOA") || uri.contains("ivoa");
    }

    /**
     * Whether {@code elem} is in an IVOA namespace, the version that namespace names and, for an
     * IVOA element whose name makes an Object, its reader.
     */
    // C: xmlchan.c FindIVOAClass (:4250-4373). The names are compared with strcmp; C tests
    // RedshiftFrame twice (:4361-4366).
    static IvoaClass findIvoaClass(XmlElement elem) {
        String uri = elem.namespace;
        boolean ivoa = uri != null && isIvoaNamespace(uri);
        Reader reader = null;
        if (ivoa) {
            switch (elem.name) {
                case "STCResourceProfile":
                case "SearchLocation":
                case "CatalogEntryLocation":
                case "ObservationLocation":
                case "ObsDataLocation":
                    // A name whose reader this port does not have fails as C does for an IVOA
                    // class it has no reader for.
                    reader = (chan, e) -> {
                        throw noReader(e);
                    };
                    break;
                case "AstroCoordSystem":
                    reader = IvoaFrames::astroCoordSystemReader;
                    break;
                case "TimeFrame":
                    reader = IvoaFrames::timeFrameReader;
                    break;
                case "SpaceFrame":
                    reader = IvoaFrames::spaceFrameReader;
                    break;
                case "SpectralFrame":
                    reader = IvoaFrames::spectralFrameReader;
                    break;
                case "RedshiftFrame":
                    reader = IvoaFrames::redshiftFrameReader;
                    break;
                default:
                    reader = null;
                    break;
            }
        }
        return new IvoaClass(ivoa, uri == null ? null : stcxVersion(uri), reader);
    }

    /**
     * The error for an element read in the IVOA format that has no IVOA reader: the error C gives
     * for an IVOA element it has no reader for.
     */
    // C: xmlchan.c:5392-5396.
    static AstException noReader(XmlElement elem) {
        return Ast.err(
                AstException.AST__INTER,
                "astRead(XmlChan): MakeAstFromIVOA does not support IVOA class \"" + elem.name
                        + "\" (internal AST programming error).");
    }

    /** The error a read gives for an element in the namespace {@code uri} of STC-X 1.30. */
    // The refusal is the port's own (Rust ivoa/mod.rs v1_30_refusal); C reads such an element with
    // its V1.20 readers.
    static AstException v130Refusal(String uri) {
        return Ast.err(
                AstException.AST__BADIN,
                "astRead(XmlChan): The document's namespace \"" + uri
                        + "\" is STC-X 1.30; XmlChan reads only the V1.20 draft of STC-X.");
    }

    /**
     * The opening tag of {@code elem} as C's {@code astXmlGetTag} gives it: a tag longer than 200 bytes is cut to its
     * first 197 bytes and {@code ...}.
     */
    // C: xml.c astXmlGetTag (:2081), which copies FormatTag into a static buffer of
    // AST__XML_GETTAG_BUFF_LEN (200) bytes. The cut falls back to the start of a character it would
    // split.
    static String getTag(XmlElement elem) {
        final int len = 200;
        String tag = elem.tag();
        if (FitsCard.utf8Length(tag, 0, tag.length()) > len) {
            return truncateBytes(tag, len - 3) + "...";
        }
        return tag;
    }

    /**
     * {@code text} cut to at most {@code n} bytes of UTF-8, falling back to the start of a character the cut would
     * split.
     */
    static String truncateBytes(String text, int n) {
        int bytes = 0;
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            int len = FitsCard.utf8Length(text, i, i + Character.charCount(cp));
            if (bytes + len > n) {
                return text.substring(0, i);
            }
            bytes += len;
            i += Character.charCount(cp);
        }
        return text;
    }

    /**
     * {@code text} as C's {@code snprintf} leaves it in a buffer of {@code size} bytes: cut to at most {@code size - 1}
     * bytes.
     */
    static String cBuffer(String text, int size) {
        return truncateBytes(text, size - 1);
    }

    /** An item of content as a report quotes it: formatted as XML and cut to 30 bytes. */
    // C: xmlchan.c:3648-3649, :9238-9239 and :10704-10705, astXmlFormat then text[ 30 ] = 0.
    private static String quotedItem(XmlElement.Item item) {
        return truncateBytes(item.format(), 30);
    }

    /**
     * The sub-elements of {@code elem} under each of {@code names}, which it must hold at least
     * {@code min} and should hold at most {@code max} of.
     *
     * <p>Each name is one element name, or several separated by {@code |}, which then count
     * together. Content that is not one of the named elements, a comment or white space is reported
     * as a warning, and so is a name found more than {@code max} times; a name found fewer than
     * {@code min} times is a failure.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param names the names, or sets of names
     * @param min the fewest elements of each name the element must hold
     * @param max the most elements of each name it should hold
     * @return the elements found under each name
     * @throws AstException with status {@code AST__BADIN} from {@link XmlChan#report}
     */
    // C: xmlchan.c ScanIVOAElement (:9077-9279). A name is matched at the first place strstr finds
    // it in the string of names, as C matches it.
    static IvoaScan scanIvoaElement(XmlChan chan, XmlElement elem, String[] names, int[] min, int[] max) {
        if (names.length != min.length || names.length != max.length) {
            throw Ast.err(
                    AstException.AST__INTER,
                    "scanIvoaElement: " + names.length + " names with " + min.length + " minima and " + max.length
                            + " maxima (AST internal programming error).");
        }
        int n = names.length;
        IvoaScan result = new IvoaScan(n);
        for (int i = 0; i < elem.nitem(); i++) {
            XmlElement.Item item = elem.item(i);
            boolean known = false;
            if (item.kind == XmlElement.Item.Kind.ELEMENT) {
                XmlElement child = item.element;
                String name = child.name;
                int l = name.length();
                int j = 0;
                while (j < n) {
                    int at = names[j].indexOf(name);
                    if (at >= 0) {
                        boolean ends = at + l == names[j].length() || names[j].charAt(at + l) == '|';
                        if (at == 0) {
                            if (ends) {
                                known = true;
                                break;
                            }
                        } else if (names[j].charAt(at - 1) == '|' && ends) {
                            known = true;
                            break;
                        }
                    }
                    j++;
                }
                if (known) {
                    result.add(j, child);
                }
            }
            if (!known && item.kind != XmlElement.Item.Kind.COMMENT && !item.isWhite()) {
                String buff = cBuffer(
                        "contains the following which is being ignored: \"" + quotedItem(item) + "\"", BUFF_LEN);
                chan.report(elem, Severity.WARNING, buff);
            }
        }
        for (int j = 0; j < n; j++) {
            int count = result.count(j);
            if (count < min[j]) {
                String w1 = count == 1 ? "element" : "elements";
                String w2 = min[j] == 1 ? "is" : "are";
                String buff = cBuffer(
                        "contains " + count + " <" + names[j] + "> " + w1 + " but at least " + min[j] + " " + w2
                                + " needed",
                        BUFF_LEN);
                chan.report(elem, Severity.FAILURE, buff);
            } else if (count > max[j]) {
                String w1 = count == 1 ? "element" : "elements";
                String w2 = max[j] == 1 ? "is" : "are";
                String buff = cBuffer(
                        "contains " + count + " <" + names[j] + "> " + w1 + " but no more than " + max[j] + " " + w2
                                + " allowed (only the first will be used)",
                        BUFF_LEN);
                chan.report(elem, Severity.WARNING, buff);
            }
        }
        return result;
    }

    /**
     * The first element of {@code elem}'s content named {@code name}, or null; a second such
     * element is reported as a warning, once.
     *
     * @throws AstException with status {@code AST__BADIN} from {@link XmlChan#report}
     */
    // C: xmlchan.c FindElement (:4156-4248).
    static XmlElement findElement(XmlChan chan, XmlElement elem, String name) {
        XmlElement result = null;
        boolean warned = false;
        for (XmlElement.Item item : elem.items) {
            if (item.kind == XmlElement.Item.Kind.ELEMENT && item.element.name.equals(name)) {
                if (result == null) {
                    result = item.element;
                } else if (!warned) {
                    warned = true;
                    String buff = cBuffer(
                            "contains more than one " + name + " element. The second and subsequent such elements "
                                    + "will be ignored",
                            BUFF_LEN);
                    chan.report(elem, Severity.WARNING, buff);
                }
            }
        }
        return result;
    }

    /**
     * The number the attribute {@code name} of {@code elem} holds, or {@code def} when it has no
     * such attribute.
     *
     * <p>A value that does not read as a number from start to end is reported as a warning; the
     * number read from its start, if any, is still returned, and {@code def} otherwise.
     *
     * @throws AstException with status {@code AST__BADIN} from {@link XmlChan#report}
     */
    // C: xmlchan.c AttrValueD (:2249-2327), astSscanf( value, " %lf %n" ).
    static double attrValueD(XmlChan chan, XmlElement elem, String name, double def) {
        double result = def;
        String value = elem.attribute(name);
        if (value != null) {
            CScan.Num scan = scanDouble(value);
            if (scan != null) {
                result = scan.value;
            }
            if (scan == null || scan.end < value.length()) {
                badValue(chan, elem, name, value);
            }
        }
        return result;
    }

    /**
     * The integer the attribute {@code name} of {@code elem} holds, or {@code def} when it has no
     * such attribute.
     *
     * <p>A value that does not read as an integer from start to end is reported as a warning; the
     * integer read from its start, if any, is still returned, and {@code def} otherwise.
     *
     * @throws AstException with status {@code AST__BADIN} from {@link XmlChan#report}
     */
    // C: xmlchan.c AttrValueI (:2329-2405), astSscanf( value, " %d %n" ).
    static int attrValueI(XmlChan chan, XmlElement elem, String name, int def) {
        int result = def;
        String value = elem.attribute(name);
        if (value != null) {
            int[] scan = scanInt(value);
            if (scan != null) {
                result = scan[0];
            }
            if (scan == null || scan[1] < value.length()) {
                badValue(chan, elem, name, value);
            }
        }
        return result;
    }

    /**
     * The truth value the attribute {@code name} of {@code elem} holds, or {@code def} when it has
     * no such attribute.
     *
     * <p>A value is true when it is {@code true}, {@code TRUE}, {@code yes}, {@code YES} or {@code
     * 1}, or the start of one of them, and otherwise false when it is {@code false}, {@code FALSE},
     * {@code no}, {@code NO} or {@code 0}, or the start of one of them; any other value is reported
     * as a warning and gives {@code def}. An empty value is the start of {@code true}, so true.
     *
     * @throws AstException with status {@code AST__BADIN} from {@link XmlChan#report}
     */
    // C: xmlchan.c AttrValueB (:2407-2509); strstr( truestr[ i ], value ) == truestr[ i ] holds when
    // the value starts the string.
    static boolean attrValueB(XmlChan chan, XmlElement elem, String name, boolean def) {
        boolean result = def;
        String value = elem.attribute(name);
        if (value != null) {
            if (startsOneOf(value, "true", "TRUE", "yes", "YES", "1")) {
                result = true;
            } else if (startsOneOf(value, "false", "FALSE", "no", "NO", "0")) {
                result = false;
            } else {
                badValue(chan, elem, name, value);
            }
        }
        return result;
    }

    /** Whether {@code value} is the start of one of {@code words}. */
    private static boolean startsOneOf(String value, String... words) {
        for (String w : words) {
            if (w.startsWith(value)) {
                return true;
            }
        }
        return false;
    }

    /** Reports the bad value {@code value} of the attribute {@code name} of {@code elem} as a warning. */
    // C: xmlchan.c:2316-2318, :2394-2396 and :2498-2500.
    private static void badValue(XmlChan chan, XmlElement elem, String name, String value) {
        String buff = cBuffer("contains a bad <" + name + "> value: \"" + value + "\"", BUFF_LEN);
        chan.report(elem, Severity.WARNING, buff);
    }

    /**
     * The number {@code elem} holds as its one item of character data, white space around it
     * allowed.
     *
     * @throws AstException with status {@code AST__BADIN}, through {@link XmlChan#report}, when the
     *     element's content is not one number
     */
    // C: xmlchan.c ElemValueD (:3663-3734). C returns def after the failure, which is an error here.
    static double elemValueD(XmlChan chan, XmlElement elem, double def) {
        double result = def;
        boolean ok = false;
        String value = elem.text();
        if (value != null) {
            CScan.Num scan = scanDouble(value);
            if (scan != null) {
                result = scan.value;
            }
            ok = scan != null && scan.end >= value.length();
        }
        if (!ok) {
            chan.report(elem, Severity.FAILURE, "does not contain a floating point value");
            result = def;
        }
        return result;
    }

    /**
     * Reads up to {@code vals.length} numbers from the character data of {@code elem} into {@code
     * vals}, returning how many were read.
     *
     * <p>More numbers than {@code vals} holds are reported as a warning, once, and the rest ignored;
     * content that is neither character data, white space nor a comment is reported as a warning and
     * ignored.
     *
     * @throws AstException with status {@code AST__BADIN}, through {@link XmlChan#report}, for text
     *     that is not a number, and from the warnings
     */
    // C: xmlchan.c ElemListD (:3525-3661). astChrLen is the length without trailing white space.
    static int elemListD(XmlChan chan, XmlElement elem, double[] vals) {
        int n = vals.length;
        int result = 0;
        boolean rep = false;
        for (int i = 0; i < elem.nitem(); i++) {
            XmlElement.Item item = elem.item(i);
            if (item.isBlack()) {
                String value = item.text;
                int l = FitsCard.chrLen(value);
                int p = 0;
                while (p < l) {
                    CScan.Num scan = scanDouble(value.substring(p));
                    if (scan != null) {
                        if (result < n) {
                            vals[result] = scan.value;
                            result++;
                            p += scan.end;
                        } else {
                            if (!rep) {
                                rep = true;
                                String buff = n > 1
                                        ? "contains more than " + n + " values - extra values will be ignored"
                                        : "contains more than 1 value - extra values will be ignored";
                                chan.report(elem, Severity.WARNING, buff);
                            }
                            break;
                        }
                    } else {
                        chan.report(elem, Severity.FAILURE, "contains a non-numerical value");
                        break;
                    }
                }
            } else if (!item.isWhite() && item.kind != XmlElement.Item.Kind.COMMENT) {
                String buff = cBuffer(
                        "contains the following which is being ignored: \"" + quotedItem(item) + "\"", BUFF_LEN);
                chan.report(elem, Severity.WARNING, buff);
            }
        }
        return result;
    }

    /**
     * Gives {@code region} the fill factor of {@code elem}'s {@code fill_factor} attribute, and
     * makes it open when {@code elem}'s {@code lo_include} or {@code hi_include} is {@code false}.
     *
     * @throws AstException with status {@code AST__BADIN} from {@link XmlChan#report}, or {@code
     *     AST__ATSER} for a fill factor outside 0 to 1
     */
    // C: xmlchan.c FillAndLims (:3984-4043).
    static void fillAndLims(XmlChan chan, XmlElement elem, Region region) {
        double ff = attrValueD(chan, elem, "fill_factor", AstObject.AST__BAD);
        if (ff != AstObject.AST__BAD) {
            region.setFillFactorValue(ff);
        }
        if ("false".equals(elem.attribute("lo_include"))) {
            region.setClosed(false);
        }
        if ("false".equals(elem.attribute("hi_include"))) {
            region.setClosed(false);
        }
    }

    /**
     * C's {@code sscanf( s, " %lf %n" )}: the number read and, as {@link CScan.Num#end}, the count
     * {@code %n} stores, or null when no number is read.
     */
    private static CScan.Num scanDouble(String s) {
        CScan.Num num = CScan.strtod(s, skipSpace(s, 0));
        return num == null ? null : new CScan.Num(num.value, skipSpace(s, num.end));
    }

    /**
     * C's {@code sscanf( s, " %d %n" )}: the integer read and the count {@code %n} stores, or null
     * when no integer is read. A value beyond the 64-bit range saturates, as {@code strtol} does,
     * and is then narrowed to an {@code int} as C's assignment narrows it.
     */
    private static int[] scanInt(String s) {
        int start = skipSpace(s, 0);
        int i = start;
        if (i < s.length() && (s.charAt(i) == '-' || s.charAt(i) == '+')) {
            i++;
        }
        int digits = i;
        while (i < s.length() && s.charAt(i) >= '0' && s.charAt(i) <= '9') {
            i++;
        }
        if (i == digits) {
            return null;
        }
        Long exact = CScan.exactLong(s, start, i);
        long v = exact != null ? exact : s.charAt(start) == '-' ? Long.MIN_VALUE : Long.MAX_VALUE;
        return new int[] {(int) v, skipSpace(s, i)};
    }

    /** The index of the first character from {@code i} on that is not C white space. */
    private static int skipSpace(String s, int i) {
        int k = i;
        while (k < s.length() && CScan.isCSpace(s.charAt(k))) {
            k++;
        }
        return k;
    }
}
