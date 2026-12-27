package uk.ac.starlink.ast;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * A Channel that reads and writes STC-S, the text form of the IVOA's Space-Time Coordinate metadata,
 * such as {@code Circle ICRS 148.9 69.1 2.0}. A description may have sub-phrases for time, space,
 * velocity, spectrum and redshift, in that order.
 *
 * <p>What a {@link #read} gives is chosen by the attributes StcsArea, StcsCoords and StcsProps: the
 * area of coordinate space described, as a Region; a single position of interest, as a PointList;
 * the properties in the text, uninterpreted, as a KeyMap; or a KeyMap of those of these that are
 * wanted. Anything a read gives can be written by {@link #write}.
 *
 * <p>The text is read from the {@link #source} and written to the {@link #sink}, or to and from the
 * SourceFile and SinkFile attributes' files; with none of these it is read from standard input and
 * written to standard output.
 *
 * <p>Version 1.30 of the STC-S document is supported, with these exceptions:
 *
 * <ul>
 *   <li>Case is ignored on reading, but for units.
 *   <li>An interval sub-phrase may have only one interval.
 *   <li>The time scales ET and TEB are read as TT and TDB, and LOCAL is not supported.
 *   <li>A reference position in a time or space sub-phrase is taken as {@code TOPOCENTER}.
 *   <li>The shape {@code Convex}, the space frames {@code GEO_C} and {@code GEO_D}, and the flavours
 *       {@code UNITSPHER} and {@code SPHER3} are not supported.
 *   <li>The Error values of a space sub-phrase describe a box, so there should be one for each axis.
 *   <li>Of the reference positions of spectral and redshift sub-phrases, the local group's centre,
 *       the Earth-Moon barycentre, the Moon and the planets are not supported.
 *   <li>A range of Error values is replaced by the value in the middle.
 *   <li>Resolution, PixSize and Size values, and velocity sub-phrases, are kept only as properties.
 *   <li>Compound regions may be nested 100 deep.
 * </ul>
 *
 * <p>Where something is replaced or ignored there is a warning, which {@link #warnings} gives.
 *
 * <p>The StcsChan attributes are StcsArea, StcsCoords, StcsProps and StcsLength. It has those of a
 * Channel too, with a default for Indent of 0, but Comment and Skip have no effect. If Full is
 * greater than zero, properties that have their default values are written too. A StcsChan is saved in
 * the Native encoding with its attributes, as any Object is; but a description with StcsCoords or
 * StcsProps set cannot be read again, since those names are longer than C can read.
 *
 * @see <a href='http://star-www.rl.ac.uk/cgi-bin/htxserver/sun211.htx/?xref_StcsChan'>AST StcsChan</a>
 */
// Ported from C stcschan.c, with Rust channel/stcschan/mod.rs.
public class StcsChan extends Channel {

    /** The StcsLength attribute when unset. */
    private static final int DEFAULT_LENGTH = 70;

    /** The StcsArea attribute, or null when unset. */
    private Boolean stcsArea;

    /** The StcsCoords attribute, or null when unset. */
    private Boolean stcsCoords;

    /** The StcsProps attribute, or null when unset. */
    private Boolean stcsProps;

    /** The StcsLength attribute, or null when unset. */
    private Integer stcsLength;

    /**
     * Creates a StcsChan whose source is {@code in} and whose sink is {@code out}, each read or
     * written as UTF-8 text.
     *
     * @param in where descriptions are read from, or null for standard input
     * @param out where descriptions are written to, or null for standard output
     */
    public StcsChan(InputStream in, OutputStream out) {
        super(in, out);
    }

    /**
     * Creates a StcsChan whose text comes from the {@link #source} and goes to the {@link #sink} of
     * a subclass. A subclass that does not override one of them reads standard input, or writes
     * standard output, in its place.
     */
    protected StcsChan() {
        super();
    }

    /**
     * Constructs a StcsChan from its description, as C's {@code astLoadStcsChan} does. It has no
     * source or sink, so reads standard input and writes standard output.
     */
    // C's loader stores StcsLen as it is read, so that a negative length stays so.
    StcsChan(NativeNode node) {
        super(node);
        NativeNode part = node.section("StcsChan");
        stcsArea = flag(part, "StcsArea");
        stcsCoords = flag(part, "StcsCoords");
        stcsProps = flag(part, "StcsProps");
        int len = part.readInt("StcsLen", -Integer.MAX_VALUE);
        if (len != -Integer.MAX_VALUE) {
            stcsLength = len;
        }
    }

    private static Boolean flag(NativeNode part, String name) {
        int value = part.readInt(name, -Integer.MAX_VALUE);
        if (value == -Integer.MAX_VALUE) {
            return null;
        }
        return value != 0;
    }

    // ------------------------------------------------------------------
    // Attributes
    // ------------------------------------------------------------------

    /**
     * Gets the StcsArea attribute: whether {@link #read} gives the area the text describes, as a
     * Region (default true).
     *
     * @return the StcsArea attribute
     */
    public boolean getStcsArea() {
        return stcsArea == null || stcsArea;
    }

    /**
     * Sets the StcsArea attribute.
     *
     * @param stcsArea whether a read gives the area
     */
    public void setStcsArea(boolean stcsArea) {
        setB("StcsArea", stcsArea);
    }

    /**
     * Gets the StcsCoords attribute: whether {@link #read} gives the position the text describes, as
     * a PointList (default false).
     *
     * @return the StcsCoords attribute
     */
    public boolean getStcsCoords() {
        return stcsCoords != null && stcsCoords;
    }

    /**
     * Sets the StcsCoords attribute.
     *
     * @param stcsCoords whether a read gives the position
     */
    public void setStcsCoords(boolean stcsCoords) {
        setB("StcsCoords", stcsCoords);
    }

    /**
     * Gets the StcsProps attribute: whether {@link #read} gives the properties in the text, as a
     * KeyMap (default false).
     *
     * @return the StcsProps attribute
     */
    public boolean getStcsProps() {
        return stcsProps != null && stcsProps;
    }

    /**
     * Sets the StcsProps attribute.
     *
     * @param stcsProps whether a read gives the properties
     */
    public void setStcsProps(boolean stcsProps) {
        setB("StcsProps", stcsProps);
    }

    /**
     * Gets the StcsLength attribute: the most characters in a line of the text written when Indent
     * is not zero (default 70). A single word that is longer still makes a longer line. When Indent
     * is zero a description is one line, however long.
     *
     * @return the StcsLength attribute
     */
    public int getStcsLength() {
        return stcsLength == null ? DEFAULT_LENGTH : stcsLength;
    }

    /**
     * Sets the StcsLength attribute.
     *
     * @param stcsLength the most characters in a line; a negative value is stored as 0
     */
    public void setStcsLength(int stcsLength) {
        setI("StcsLength", stcsLength);
    }

    // C: stcschan.c GetIndent.
    @Override
    int getIndent() {
        return super.testAttrib("indent") ? super.getIndent() : 0;
    }

    @Override
    String getAttrib(String attrib) {
        switch (attrib) {
            case "stcsarea":
                return getStcsArea() ? "1" : "0";
            case "stcscoords":
                return getStcsCoords() ? "1" : "0";
            case "stcsprops":
                return getStcsProps() ? "1" : "0";
            case "stcslength":
                return String.valueOf(getStcsLength());
            default:
                return super.getAttrib(attrib);
        }
    }

    @Override
    void setAttrib(String attrib, String value) {
        Integer ival = attrib.startsWith("stcs") ? CScan.scanInt(value) : null;
        if ("stcsarea".equals(attrib) && ival != null) {
            stcsArea = ival != 0;
        } else if ("stcscoords".equals(attrib) && ival != null) {
            stcsCoords = ival != 0;
        } else if ("stcsprops".equals(attrib) && ival != null) {
            stcsProps = ival != 0;
        } else if ("stcslength".equals(attrib) && ival != null) {
            stcsLength = Math.max(0, ival);
        } else {
            super.setAttrib(attrib, value);
        }
    }

    @Override
    boolean testAttrib(String attrib) {
        switch (attrib) {
            case "stcsarea":
                return stcsArea != null;
            case "stcscoords":
                return stcsCoords != null;
            case "stcsprops":
                return stcsProps != null;
            case "stcslength":
                return stcsLength != null;
            default:
                return super.testAttrib(attrib);
        }
    }

    @Override
    void clearAttrib(String attrib) {
        switch (attrib) {
            case "stcsarea":
                stcsArea = null;
                break;
            case "stcscoords":
                stcsCoords = null;
                break;
            case "stcsprops":
                stcsProps = null;
                break;
            case "stcslength":
                stcsLength = null;
                break;
            default:
                super.clearAttrib(attrib);
        }
    }

    // ------------------------------------------------------------------
    // Reading and writing
    // ------------------------------------------------------------------

    /**
     * Reads a description from this StcsChan. The warnings of the previous read or write are
     * discarded.
     *
     * <p>Of the attributes StcsArea, StcsCoords and StcsProps, if one is set, what it chooses is
     * given: the area as a Region, the position as a PointList (or a Prism of them), or the properties
     * as a KeyMap. If more are, they are given in a KeyMap, under the keys {@code AREA}, {@code
     * COORDS} and {@code PROPS}, without those the description does not have. An area with sub-phrases
     * for more than one of time, space, spectrum and redshift is a Prism, simplified, and a sub-phrase
     * with only a position has that for its area.
     *
     * <p>A description uses the source up, unless it ends with a redshift sub-phrase: only then may
     * another follow, and it must start on a line of its own, after the next one.
     *
     * @return what was read, or null if the description does not have the one thing asked for, as when
     *     there is no more text; the properties, asked for alone, are then an empty KeyMap
     * @throws IOException if {@link #source} throws it
     * @throws AstException with status {@code AST__BADIN} if the text is not STC-S, uses a part of it
     *     that is not supported, nests compound regions more than 100 deep, or, with the Strict
     *     attribute set, gives rise to a warning; {@code AST__BGWRD} for a word of more than 50
     *     characters; {@code AST__ATTIN} if none of the three attributes is set; or the error of
     *     creating a Region from the values given
     */
    @Override
    public AstObject read() throws IOException {
        clearWarnings();
        return StcsReader.read(this);
    }

    /**
     * Writes a Region as an STC-S description. The Object may be a Region, or a {@link KeyMap} such as
     * {@link #read} gives: of a Region that is the area under {@code AREA}, one that is the position
     * under {@code COORDS} and a KeyMap of properties under {@code PROPS}, each of which may be left
     * out, or of the properties themselves. The properties give what a Region does not have, such as
     * a resolution, and the units and number of digits of what it has. The description is one line
     * unless Indent is set, when each line has up to StcsLength characters. The Object is not changed.
     *
     * <p>A Region that STC-S cannot describe is not written, and a warning ({@link #warnings}) says
     * why. An Object that is neither a Region nor a KeyMap, or a KeyMap with nothing to write, also
     * gives a warning, but is counted as written, as in the C library.
     *
     * <p>An Object that implements {@link NeedsChannelizing} has its {@code channelize} method
     * called before it is written, and its {@code unChannelize} method after, as for a Channel.
     *
     * @param obj the Region or KeyMap
     * @return the number of Objects written, 0 or 1
     * @throws IOException if the sink fails
     * @throws AstException with status {@code AST__BADIN} for a warning if Strict is set, {@code
     *     AST__MPKER} if a KeyMap lacks a property its shape needs, or another status if the Region
     *     cannot be converted to the units of the properties
     */
    @Override
    public int write(AstObject obj) throws IOException {
        clearWarnings();
        channelize(obj);
        int nobj = StcsWriter.write(this, obj);
        unChannelize(obj);
        return nobj;
    }

    // ------------------------------------------------------------------
    // Dumps
    // ------------------------------------------------------------------

    @Override
    String dumpComment() {
        return "STC-S I/O Channel";
    }

    /**
     * Writes the description of this StcsChan, as stcschan.c {@code Dump} does: the Object and
     * Channel parts, then its own attributes.
     */
    @Override
    void dump(NativeNode node) {
        super.dump(node);
        node.writeIsA("Channel", "Basic I/O Channel");
        dumpFlag(node, "StcsArea", stcsArea, getStcsArea(), "STC CoordinatesArea component");
        dumpFlag(node, "StcsCoords", stcsCoords, getStcsCoords(), "STC Coordinates component");
        dumpFlag(node, "StcsProps", stcsProps, getStcsProps(), "STC-S properties");
        node.writeInt("StcsLen", stcsLength != null, false, getStcsLength(), "STC-S buffer length");
    }

    private static void dumpFlag(NativeNode node, String name, Boolean set, boolean value, String what) {
        node.writeInt(name, set != null, false, value ? 1 : 0, (value ? "Read the " : "Do not read the ") + what);
    }
}
