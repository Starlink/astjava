package uk.ac.starlink.ast;

import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.Objects;

/**
 * An arbitrary region of the sky, made up of HEALPix cells.
 *
 * <p>A Moc describes a region of the sky as the IVOA's MOC (Multi-Order Coverage) recommendation
 * does: as a collection of cells from the HEALPix tessellation of the sky. It can describe any area
 * whose edges are edges of cells, where the other Regions are exact geometric shapes in any
 * coordinate system.
 *
 * <p>The recommendation requires a MOC to describe its area in ICRS. A Moc, like any Region, can
 * be given another celestial coordinate system by setting an attribute such as System, and then
 * describes the same area in that system (see the Adaptive attribute).
 *
 * <p>A Moc is made empty, and areas of the sky are then combined with it, such as by {@link
 * #addCell}. The way in which each is combined is one of {@link #AST__AND}, {@link #AST__OR} and
 * {@link #AST__XOR}. An area combined with an empty Moc by {@code AST__OR} or {@code AST__XOR}
 * becomes the Moc.
 *
 * <p>As in the C library, {@code AST__AND} does nothing unless the Moc and the area have at least
 * two separate runs of consecutive cells between them. So an area of one run combined with an empty
 * Moc by {@code AST__AND} becomes the Moc, and a Moc of one run combined with an empty area is
 * unchanged, where the intersection is empty. Check that {@link #getMocLength} is not zero before
 * combining more areas by {@code AST__AND}.
 *
 * <p>The MaxOrder attribute is the HEALPix order of the smallest cells in the Moc, which every
 * area added is made up of. A Moc is limited to 2147483647 cells in its normal form, in which each
 * area is held in the largest cells that fit it.
 *
 * <p>Finding the boundary of a Moc, which {@link #getRegionBounds}, {@link #getRegionMesh} and
 * {@link #overlap} do, can need a great deal of memory if MaxOrder is above about 18 and the Moc
 * has cells more than 12 orders below it: about 1 gigabyte at 19, and four times as much for each
 * order above that.
 *
 * <p>A Moc has no defining points, so {@link #getRegionPoints} gives none.
 *
 * @see <a href='http://star-www.rl.ac.uk/cgi-bin/htxserver/sun211.htx/?xref_Moc'>AST Moc</a>
 */
// Ported from C moc.c, with Rust regions/moc.rs.
public class Moc extends Region {

    /** Combine a Moc and an area by keeping only what is in both. */
    public static final int AST__AND = 1;

    /** Combine a Moc and an area by keeping what is in either. */
    public static final int AST__OR = 2;

    /** Combine a Moc and an area by keeping what is in one of them but not in both. */
    public static final int AST__XOR = 3;

    /** The value of an attribute that is not set. */
    private static final int UNSET = -Integer.MAX_VALUE;

    /** The highest MaxOrder for which the values of the FITS form have 4 bytes. */
    private static final int MAX_ORDER_INT = 13;

    /** The MaxOrder attribute, or {@link #UNSET}. */
    private int maxOrderValue = UNSET;

    /** The MinOrder attribute, or {@link #UNSET}. */
    private int minOrder = UNSET;

    /** The cells, at MaxOrder. */
    private MocRanges cells = new MocRanges();

    /** The NUNIQ value of each cell of the normal form, kept until the Moc changes (C's {@code inorm} or {@code knorm}). */
    private long[] normCells;

    /** The boundary, kept until the Moc changes, as are its bounds (lower RA and Dec, upper RA and Dec). */
    private MocMesh boundary;

    private double[] bounds;

    /** The Mapping from ICRS to the HPX12 grid at each order, made when first needed. */
    private Mapping[] hpxMaps = new Mapping[MocCells.MAX_ORDER + 1];

    /** Creates an empty Moc, which describes no area of the sky, with none of its attributes set. */
    public Moc() {
        super(icrs(), null, null);
    }

    private static SkyFrame icrs() {
        SkyFrame frame = new SkyFrame();
        frame.setSystem("ICRS");
        return frame;
    }

    /**
     * Loads a Moc from its description, as C's {@code astLoadMoc} does: MaxOrder and MinOrder, each
     * passed through its setter, and the ranges of cells. The ranges are read in turn, whatever
     * number the description says there are, so that one that says too many is refused at the first
     * it lacks.
     *
     * @throws AstException with status {@code AST__LDERR} if there are ranges but no MaxOrder, or
     *     the ranges are not in order or are of cells there cannot be; or {@code AST__INVAR} if
     *     MaxOrder is out of range
     */
    Moc(NativeNode node) {
        super(node);
        NativeNode part = node.section("Moc");
        int ival = part.readInt("MaxOrder", UNSET);
        if (ival != UNSET) {
            storeMaxOrder(ival);
        }
        ival = part.readInt("MinOrder", UNSET);
        if (ival != UNSET) {
            minOrder = limitedOrder(ival);
        }
        int nrange = part.readInt("NRange", 0);
        if (nrange < 0) {
            throw illFormed("Invalid number of ranges (" + nrange + ").");
        }
        if (nrange > 0 && maxOrderValue == UNSET) {
            throw illFormed("Missing or invalid MaxOrder (" + maxOrderValue + ") for a Moc containing " + nrange
                    + " range(s).");
        }
        long lowerLast = 0;
        long upperLast = 0;
        for (int i = 0; i < nrange; i++) {
            long lower = join(part.readInt("I" + i, 0), part.readInt("J" + i, 0));
            long upper = join(part.readInt("K" + i, 0), part.readInt("L" + i, 0));
            if (upper <= 0) {
                upper = lower;
            }
            if (lower < 0) {
                throw illFormed("Lower bound (" + lower + ") is negative.");
            } else if (upper > MocCells.maxNpix(maxOrderValue)) {
                throw illFormed("Upper bound (" + upper + ") is too high for order " + maxOrderValue + ".");
            } else if (lower > upper) {
                throw illFormed("Upper bound (" + upper + ") lower than lower bound (" + lower + ").");
            } else if (lower <= upperLast && i != 0) {
                throw illFormed(
                        "Range [" + lower + ":" + upper + "] overlaps range [" + lowerLast + ":" + upperLast + "].");
            } else {
                cells.add(lower, upper);
            }
            lowerLast = lower;
            upperLast = upper;
        }
    }

    /** A 64-bit index from the halves a description holds it in. */
    private static long join(int low, int high) {
        return ((long) high << 32) | (low & 0xFFFFFFFFL);
    }

    private static AstException illFormed(String detail) {
        return Ast.err(AstException.AST__LDERR, "astLoadMoc(Moc): Ill-formed Moc.\n" + detail);
    }

    @Override
    String dumpComment() {
        return "IVOA Multi-Order Coverage map";
    }

    /**
     * Writes the Moc class's part of a description, as C's {@code Dump} (moc.c) does: MaxOrder and
     * MinOrder, the number of ranges, and the first and last index of each range, each in two halves
     * written only when they are not zero, and the last only when it is not also the first.
     */
    @Override
    void dump(NativeNode node) {
        super.dump(node);
        node.writeIsA("Region", "An area within a coordinate system");
        node.writeInt("MaxOrder", maxOrderValue != UNSET, false, getMaxOrder(), "Maximum HEALPix order");
        node.writeInt("MinOrder", minOrder != UNSET, false, getMinOrder(), "Minimum HEALPix order");
        node.writeInt("NRange", true, false, cells.size(), "Number of ranges");
        for (int i = 0; i < cells.size(); i++) {
            writeHalves(node, "I" + i, "J" + i, cells.first(i));
            if (cells.last(i) != cells.first(i)) {
                writeHalves(node, "K" + i, "L" + i, cells.last(i));
            }
        }
    }

    private static void writeHalves(NativeNode node, String lowKey, String highKey, long value) {
        int low = (int) value;
        int high = (int) (value >>> 32);
        if (low != 0) {
            node.writeInt(lowKey, true, false, low, "");
        }
        if (high != 0) {
            node.writeInt(highKey, true, false, high, "");
        }
    }

    /** Completes a copy as C's {@code Copy} (moc.c) does: the Mappings kept are not copied. */
    @Override
    void deepCopy() {
        super.deepCopy();
        cells = cells.copy();
        normCells = normCells == null ? null : normCells.clone();
        hpxMaps = new Mapping[hpxMaps.length];
    }

    /** moc.c {@code Equal}: region.c's, and the same MaxOrder and cells. */
    @Override
    boolean equalTo(AstObject that) {
        if (!super.equalTo(that)) {
            return false;
        }
        Moc other = (Moc) that;
        return getMaxOrder() == other.getMaxOrder() && cells.sameAs(other.cells);
    }

    // ------------------------------------------------------------------
    // Attributes
    // ------------------------------------------------------------------

    /**
     * Gets the MaxOrder attribute: the highest HEALPix order used in the Moc, from 0 to 27, which
     * fixes its best resolution. Each order halves the size of the cells: they are about 0.8
     * arc-seconds across at order 18, and 0.4 at order 19.
     *
     * <p>If it is not set when the first area is added to the Moc, the method that adds the area
     * sets it. {@link #addCell} sets it to the order of the cell.
     *
     * @return the MaxOrder attribute, or -1 if it is not set
     */
    public int getMaxOrder() {
        return maxOrderValue == UNSET ? -1 : maxOrderValue;
    }

    /**
     * Sets the MaxOrder attribute, which can be set only once.
     *
     * @param maxOrder the MaxOrder attribute, 0 to 27
     * @throws AstException with status {@code AST__NOWRT} if MaxOrder is set already, or {@code
     *     AST__INVAR} if the value is out of range
     */
    public void setMaxOrder(int maxOrder) {
        setI("MaxOrder", maxOrder);
    }

    /**
     * Gets the MaxRes attribute: the best resolution of the Moc, in arc-seconds. This is another
     * form of the MaxOrder attribute.
     *
     * @return the MaxRes attribute, or 0 if MaxOrder is not set
     */
    public double getMaxRes() {
        return MocCells.orderToRes(getMaxOrder());
    }

    /**
     * Sets the MaxRes attribute, which sets MaxOrder to the order whose resolution is nearest to
     * the value. It can be set only once.
     *
     * @param maxRes the resolution, in arc-seconds
     * @throws AstException with status {@code AST__NOWRT} if MaxOrder is set already, or {@code
     *     AST__INVAR} if the resolution is finer than that of order 27
     */
    public void setMaxRes(double maxRes) {
        setD("MaxRes", maxRes);
    }

    /**
     * Gets the MinOrder attribute: the HEALPix order, from 0 to 27, of the grid of cells with which
     * a search for the cells of an area begins.
     *
     * @return the MinOrder attribute; if it is not set, five less than MaxOrder, but not less than 0
     */
    public int getMinOrder() {
        return minOrderFor(getMaxOrder());
    }

    /** The MinOrder attribute that the Moc has if MaxOrder is {@code maxOrder}. */
    final int minOrderFor(int maxOrder) {
        return minOrder == UNSET ? Math.max(0, maxOrder - 5) : minOrder;
    }

    /** Whether MaxOrder is set. */
    final boolean testMaxOrder() {
        return maxOrderValue != UNSET;
    }

    /** Whether MinOrder is set. */
    final boolean testMinOrder() {
        return minOrder != UNSET;
    }

    /**
     * Sets the MinOrder attribute.
     *
     * @param minOrder the MinOrder attribute; a value below 0 is taken as 0, and one above 27 as 27
     */
    public void setMinOrder(int minOrder) {
        setI("MinOrder", minOrder);
    }

    /**
     * Gets the MinRes attribute: the resolution of the grid of cells with which a search for the
     * cells of an area begins, in arc-seconds. This is another form of the MinOrder attribute.
     *
     * @return the MinRes attribute
     */
    public double getMinRes() {
        return MocCells.orderToRes(getMinOrder());
    }

    /**
     * Sets the MinRes attribute, which sets MinOrder to the order whose resolution is nearest to
     * the value.
     *
     * @param minRes the resolution, in arc-seconds
     */
    public void setMinRes(double minRes) {
        setD("MinRes", minRes);
    }

    /**
     * Gets the MocArea attribute: the area the Moc covers.
     *
     * @return the area, in square arc-minutes
     */
    public double getMocArea() {
        double res = getMaxRes() / 60.0;
        return res * res * cells.cells();
    }

    /**
     * Gets the MocLength attribute: the number of cells in the normal form of the Moc, in which each
     * area is held in the largest cells that fit it. It is the number of rows needed to describe the
     * Moc in a FITS binary table.
     *
     * @return the MocLength attribute
     * @throws AstException with status {@code AST__BGMOC} if there are too many cells for an {@code
     *     int} to count
     */
    public int getMocLength() {
        return norm("astGetMocLength").length;
    }

    /**
     * Gets the MocType attribute: the number of bytes, 4 or 8, in each of the integers that
     * describe the Moc in a FITS binary table. It is 4 for a MaxOrder below 14, unless the Moc is
     * empty.
     *
     * @return the MocType attribute
     * @throws AstException with status {@code AST__BGMOC} if the Moc has too many cells for an
     *     {@code int} to count
     */
    public int getMocType() {
        return norm("astGetMocType").length == 0 || getMaxOrder() > MAX_ORDER_INT ? 8 : 4;
    }

    private static int limitedOrder(int order) {
        return Math.min(Math.max(order, 0), MocCells.MAX_ORDER);
    }

    /** Whether {@code attrib} is a read-only attribute of a Moc. */
    private static boolean isReadOnly(String attrib) {
        return "moctype".equals(attrib) || "moclength".equals(attrib) || "mocarea".equals(attrib);
    }

    @Override
    String getAttrib(String attrib) {
        switch (attrib) {
            case "maxorder":
                return Integer.toString(getMaxOrder());
            case "maxres":
                return real(getMaxRes());
            case "minorder":
                return Integer.toString(getMinOrder());
            case "minres":
                return real(getMinRes());
            case "mocarea":
                return real(getMocArea());
            case "moctype":
                return Integer.toString(getMocType());
            case "moclength":
                return Integer.toString(getMocLength());
            default:
                return super.getAttrib(attrib);
        }
    }

    private static String real(double value) {
        return CFormat.format("%." + NativeWriter.DBL_DIG + "g", value);
    }

    @Override
    void setAttrib(String attrib, String value) {
        Integer ival = CScan.scanInt(value);
        Double dval = CScan.scanDouble(value);
        if ("maxorder".equals(attrib) && ival != null) {
            checkMaxOrderUnset("MaxOrder", attrib, value);
            storeMaxOrder(ival);
        } else if ("maxres".equals(attrib) && dval != null) {
            checkMaxOrderUnset("MaxRes", attrib, value);
            storeMaxOrder(MocCells.resToOrder(dval));
        } else if ("minorder".equals(attrib) && ival != null) {
            minOrder = limitedOrder(ival);
        } else if ("minres".equals(attrib) && dval != null) {
            minOrder = limitedOrder(MocCells.resToOrder(dval));
        } else if (isReadOnly(attrib)) {
            throw Ast.err(
                    AstException.AST__NOWRT,
                    "astSet: The setting \"" + attrib + "=" + value
                            + "\" is invalid for a Moc.\nThis is a read-only attribute.");
        } else {
            super.setAttrib(attrib, value);
        }
    }

    private void checkMaxOrderUnset(String name, String attrib, String value) {
        if (maxOrderValue != UNSET) {
            throw Ast.err(
                    AstException.AST__NOWRT,
                    "astSet: The setting \"" + attrib + "=" + value
                            + "\" is invalid for a Moc.\nThe previously set \"" + name
                            + "\" value cannot be changed.");
        }
    }

    @Override
    boolean testAttrib(String attrib) {
        switch (attrib) {
            case "maxorder":
            case "maxres":
                return maxOrderValue != UNSET;
            case "minorder":
            case "minres":
                return minOrder != UNSET;
            default:
                return !isReadOnly(attrib) && super.testAttrib(attrib);
        }
    }

    @Override
    void clearAttrib(String attrib) {
        if ("maxorder".equals(attrib) || "maxres".equals(attrib)) {
            if (maxOrderValue != UNSET) {
                throw Ast.err(
                        AstException.AST__NOWRT,
                        "astClear: Invalid attempt to clear the \"" + attrib
                                + "\" value for a Moc.\nThe previously set value cannot be changed.");
            }
        } else if ("minorder".equals(attrib) || "minres".equals(attrib)) {
            minOrder = UNSET;
        } else if (isReadOnly(attrib)) {
            throw Ast.err(
                    AstException.AST__NOWRT,
                    "astClear: Invalid attempt to clear the \"" + attrib
                            + "\" value for a Moc.\nThis is a read-only attribute.");
        } else {
            super.clearAttrib(attrib);
        }
    }

    // ------------------------------------------------------------------
    // Cells
    // ------------------------------------------------------------------

    /**
     * Combines a single HEALPix cell with the Moc. If MaxOrder is not set, it is set to {@code
     * order}, so the cells of the highest order should usually be added first.
     *
     * @param cmode how to combine them: {@link #AST__OR} adds the cell to the Moc, {@link
     *     #AST__AND} removes it, and {@link #AST__XOR} removes it if it is in the Moc and adds it if
     *     it is not. Removing a cell from an empty Moc leaves it empty, unless the cell is the first
     *     or the last of its order, when it leaves the whole sky but for the cell, as in the C
     *     library
     * @param order the HEALPix order of the cell, no higher than MaxOrder
     * @param npix the index of the cell in its order, in the nested scheme, from 0
     * @throws AstException with status {@code AST__INVAR} if there is no such cell or the order is
     *     above MaxOrder, or {@code AST__BDPAR} if {@code cmode} is none of these
     */
    public void addCell(int cmode, int order, long npix) {
        checkCell("astAddCell", order, npix);
        checkMode("astAddCell", cmode);
        if (maxOrderValue == UNSET) {
            storeMaxOrder(order);
        } else if (order > maxOrderValue) {
            throw Ast.err(
                    AstException.AST__INVAR,
                    "astAddCell(Moc): Invalid value (" + order + ") supplied for parameter 'order' - must be no "
                            + "greater than the Moc's MaxOrder attribute (" + maxOrderValue + ").");
        }
        int nold = cells.size();
        addRange(maxOrderValue, order, npix, npix);
        mocNorm(cmode == AST__AND, cmode, nold);
    }

    /**
     * Combines a MOC read from a FITS binary table with the Moc.
     *
     * <p>The table has one column, of 4-byte or 8-byte integers, each of which is the NUNIQ value of a
     * cell, as the MOC recommendation describes. If MaxOrder is set, cells at a higher order are
     * degraded to it.
     *
     * @param cmode how to combine them: {@link #AST__AND}, {@link #AST__OR} or {@link #AST__XOR}
     * @param negate whether to combine the cells that the data do not include, in place of those they
     *     do
     * @param maxorder the value to give MaxOrder if it is not set, or a negative value to give it the
     *     highest order in the data, which takes longer to find
     * @param data the values; if there are none, {@link #AST__AND} empties the Moc and the others
     *     leave it as it is
     * @throws AstException with status {@code AST__INVAR} if {@code maxorder} is above 27, {@code
     *     AST__BDPAR} if {@code cmode} is none of these, or {@code AST__INMOC} if a value is that of no
     *     cell, which leaves the Moc unchanged
     * @throws NullPointerException if {@code data} is null
     */
    public void addMocData(int cmode, boolean negate, int maxorder, int[] data) {
        addMocData(cmode, negate, maxorder, Arrays.stream(data).asLongStream().toArray());
    }

    /**
     * Combines a MOC read from a FITS binary table of 8-byte integers with the Moc, as {@link
     * #addMocData(int, boolean, int, int[])} does one of 4-byte integers.
     *
     * @param cmode how to combine them
     * @param negate whether to combine the cells that the data do not include
     * @param maxorder the value to give MaxOrder if it is not set, or a negative value
     * @param data the values
     * @throws AstException as for 4-byte integers
     * @throws NullPointerException if {@code data} is null
     */
    public void addMocData(int cmode, boolean negate, int maxorder, long[] data) {
        checkMode("astAddMocData", cmode);
        checkMaxOrder("astAddMocData", maxorder);
        if (data.length == 0) {
            combineNothing(cmode);
            return;
        }
        int highest = 0;
        for (int i = 0; i < data.length; i++) {
            if (data[i] < 4) {
                throw Ast.err(
                        AstException.AST__INMOC,
                        "astAddMocData(Moc): Invalid NUNIQ value (" + data[i] + ") at element " + i
                                + " of the supplied data - must be at least 4.");
            }
            highest = Math.max(highest, MocCells.nuniqOrder(data[i]));
        }
        if (maxOrderValue == UNSET) {
            storeMaxOrder(maxorder < 0 ? highest : maxorder);
        }
        int nold = cells.size();
        for (long nuniq : data) {
            long npix = MocCells.nuniqNpix(nuniq);
            addRange(maxOrderValue, MocCells.nuniqOrder(nuniq), npix, npix);
        }
        mocNorm(negate, cmode, nold);
    }

    /**
     * Gets the values of the FITS binary table that describes the Moc: the NUNIQ value of each cell of
     * its normal form. {@link #getMocHeader} gives the headers of the table.
     *
     * @return the values, MocLength of them, as an {@code int[]} if MocType is 4, or a {@code long[]}
     *     if it is 8
     * @throws AstException with status {@code AST__BGMOC} if the Moc has too many cells for an {@code
     *     int} to count
     */
    public Object getMocData() {
        long[] nuniq = norm("astGetMocData");
        if (getMocType() == 8) {
            return nuniq.clone();
        }
        return Arrays.stream(nuniq).mapToInt(v -> (int) v).toArray();
    }

    /**
     * Gets the headers of the FITS binary table that describes the Moc, as the MOC recommendation
     * gives them. {@link #getMocData} gives the values of the table.
     *
     * @return a new FitsChan holding the headers
     * @throws AstException with status {@code AST__BGMOC} if the Moc has too many cells for an {@code
     *     int} to count
     */
    public FitsChan getMocHeader() {
        int type = getMocType();
        FitsChan header = new FitsChan();
        header.setFits("XTENSION", "BINTABLE", "HEALPix Multi Order Coverage map", true);
        header.setFits("BITPIX", 8, null, true);
        header.setFits("NAXIS", 2, null, true);
        header.setFits("NAXIS1", type, "Bytes per row", true);
        header.setFits("NAXIS2", getMocLength(), "No. of rows", true);
        header.setFits("PCOUNT", 0, null, true);
        header.setFits("GCOUNT", 1, null, true);
        header.setFits("TFIELDS", 1, null, true);
        header.setFits("TFORM1", type == 4 ? "1J" : "1K", null, true);
        header.setFits("TTYPE1", "UNIQ", "HEALPix UNIQ pixel number", true);
        header.setFits("PIXTYPE", "HEALPIX", "HEALPix magic code", true);
        header.setFits("ORDERING", "NUNIQ", "NUNIQ coding method", true);
        header.setFits("COORDSYS", "C", "ICRS coordinates", true);
        header.setFits("MOCORDER", getMaxOrder(), "MOC resolution (best order)", true);
        header.setFits("MOCTOOL", packageString(), "Name of the MOC generator", true);
        return header;
    }

    /**
     * Combines a MOC in the string or JSON form of the MOC recommendation with the Moc, such as
     * {@code 1/3 2/5-7 9} or {@code {"1":[3],"2":[5,6,7,9]}}. The first character that is not white
     * space shows which form it is. If MaxOrder is set, cells at a higher order are degraded to it.
     *
     * @param cmode how to combine them: {@link #AST__AND}, {@link #AST__OR} or {@link #AST__XOR}
     * @param negate whether to combine the cells that the text does not include, in place of those it
     *     does
     * @param maxorder the value to give MaxOrder if it is not set, or a negative value to give it the
     *     highest order in the text
     * @param text the text, up to its first null character if it has one; if it is empty, {@link
     *     #AST__AND} empties the Moc and the others leave it as it is
     * @return whether the text was JSON
     * @throws AstException with status {@code AST__INVAR} if {@code maxorder} is above 27, {@code
     *     AST__BDPAR} if {@code cmode} is none of these, or {@code AST__INMOC} if the text is not a
     *     MOC, which leaves the Moc unchanged
     * @throws NullPointerException if {@code text} is null
     */
    public boolean addMocString(int cmode, boolean negate, int maxorder, String text) {
        checkMode("astAddMocString", cmode);
        checkMaxOrder("astAddMocString", maxorder);
        if (text.isEmpty()) {
            combineNothing(cmode);
            return false;
        }
        int nold = cells.size();
        Iterator<String> pieces = Collections.singleton(text).iterator();
        boolean json = MocText.read(this, maxorder, () -> pieces.hasNext() ? pieces.next() : null, "astAddMocString");
        mocNorm(negate, cmode, nold);
        return json;
    }

    /**
     * Gets the string or JSON form of the Moc that the MOC recommendation describes.
     *
     * @param json whether to give JSON, or else the string form
     * @return the text
     * @throws AstException with status {@code AST__BGMOC} if the Moc has too many cells for an {@code
     *     int} to count
     */
    public String getMocString(boolean json) {
        StringBuilder out = new StringBuilder();
        MocText.write(this, json, 80, out::append, "astGetMocString");
        return out.toString();
    }

    /**
     * Whether the Moc holds a single HEALPix cell. No cell is held at an order above MaxOrder.
     *
     * @param order the HEALPix order of the cell
     * @param npix the index of the cell in its order, in the nested scheme, from 0
     * @param parent what to return if the Moc holds the cell only as part of a larger cell that it
     *     holds the whole of
     * @return whether the Moc holds the whole of the cell
     * @throws AstException with status {@code AST__INVAR} if there is no such cell
     */
    public boolean testCell(int order, long npix, boolean parent) {
        checkCell("astTestCell", order, npix);
        if (order > getMaxOrder()) {
            return false;
        }
        int shift = 2 * (maxOrderValue - order);
        return holds(npix, shift) && (parent || order == 0 || !holds(npix >> 2, shift + 2));
    }

    /** Whether the Moc holds the whole of the cell {@code npix} at the order {@code shift / 2} below MaxOrder. */
    private boolean holds(long npix, int shift) {
        return cells.covers(npix << shift, ((npix + 1) << shift) - 1);
    }

    /**
     * Gets one of the cells of the normal form of the Moc, in which each area is held in the largest
     * cells that fit it. The cells are in increasing order of HEALPix order and then of index.
     *
     * @param icell which cell, from 0 to one less than the MocLength attribute
     * @return the HEALPix order of the cell, and its index in that order in the nested scheme
     * @throws AstException with status {@code AST__INVAR} if there is no such cell, or {@code
     *     AST__BGMOC} if the Moc has too many cells for an {@code int} to count
     */
    public long[] getCell(int icell) {
        long[] nuniq = norm("astGetCell");
        if (icell < 0 || icell >= nuniq.length) {
            throw Ast.err(
                    AstException.AST__INVAR,
                    "astGetCell(Moc): Invalid value (" + icell
                            + " zero-based) supplied for parameter 'icell' - must be "
                            + (icell < 0 ? "greater than or equal to zero." : "less than " + nuniq.length + "."));
        }
        return new long[] {MocCells.nuniqOrder(nuniq[icell]), MocCells.nuniqNpix(nuniq[icell])};
    }

    /** Checks that there is a cell {@code npix} at {@code order}. */
    private static void checkCell(String method, int order, long npix) {
        if (order < 0 || order > MocCells.MAX_ORDER) {
            throw Ast.err(
                    AstException.AST__INVAR,
                    method + "(Moc): Invalid value (" + order + ") supplied for parameter 'order' - must be no "
                            + "greater than " + MocCells.MAX_ORDER + ".");
        }
        if (npix < 0 || npix > MocCells.maxNpix(order)) {
            throw Ast.err(
                    AstException.AST__INVAR,
                    method + "(Moc): Invalid value (" + npix + ") supplied for parameter 'npix' - must be greater "
                            + "than 0 and less than " + (MocCells.maxNpix(order) + 1) + ".");
        }
    }

    /**
     * Checks that {@code cmode} is a way of combining an area with a Moc. C finds that it is not
     * only once it has added the area, and only if the Moc then has more than one range.
     */
    private static void checkMode(String method, int cmode) {
        if (cmode != AST__AND && cmode != AST__OR && cmode != AST__XOR) {
            throw Ast.err(
                    AstException.AST__BDPAR,
                    method + "(Moc): Bad value (" + cmode + ") supplied for parameter 'cmode'.");
        }
    }

    /**
     * Gets the positions of points round the boundary of a single HEALPix cell, which need not be in
     * the Moc.
     *
     * <p>Element {@code k * pointsPerEdge} of each array returned is a corner of the cell, for {@code
     * k} from 0 to 3 its west, north, east and south corners. The points that follow it, up to the
     * next corner, are at equal steps along the edge between them, in the grid in which the cells are
     * squares; the last edge returns to the first corner. As in the boundary of a Moc, the corners are
     * a hundred-thousandth of a cell inside those of the cell itself.
     *
     * @param order the HEALPix order of the cell
     * @param npix the index of the cell in its order, in the nested scheme, from 0
     * @param pointsPerEdge how many points to give for each edge, counting the corner it starts at
     * @return the ICRS RA of the points, from 0 to 2 pi, and their Dec, both in radians
     * @throws AstException with status {@code AST__INVAR} if there is no such cell, or {@code
     *     pointsPerEdge} is less than 1
     */
    public double[][] cellBoundary(int order, long npix, int pointsPerEdge) {
        checkCell("cellBoundary", order, npix);
        if (pointsPerEdge < 1 || pointsPerEdge > Integer.MAX_VALUE / 4) {
            throw Ast.err(
                    AstException.AST__INVAR,
                    "cellBoundary(Moc): Invalid value (" + pointsPerEdge
                            + ") supplied for parameter 'pointsPerEdge' - must be from 1 to " + Integer.MAX_VALUE / 4
                            + ".");
        }
        int[] xy = MocCells.nestedToXy(npix, order);
        double[][] sky =
                cachedMapping(order).transform(MocMesh.edges(xy[0], xy[1], pointsPerEdge), 4 * pointsPerEdge, false);
        for (int i = 0; i < 4 * pointsPerEdge; i++) {
            if (sky[0][i] == AST__BAD || sky[1][i] == AST__BAD) {
                throw Ast.err(
                        AstException.AST__INTER,
                        "cellBoundary(Moc): Bad sky coords at cell boundary point (internal programming error).");
            }
            sky[0][i] = MocMesh.zeroToTwoPi(sky[0][i]);
        }
        return sky;
    }

    // ------------------------------------------------------------------
    // Regions and pixel masks
    // ------------------------------------------------------------------

    /**
     * Combines a Region with the Moc.
     *
     * <p>The Region must be in a SkyFrame or a CmpFrame that holds one. Only its sky axes are used,
     * and it is converted to ICRS. The area of a negated Region is that outside its boundary. If the
     * Region is itself a Moc, its cells are combined, those at a higher order than MaxOrder being
     * degraded to it. Otherwise the cells combined are those at MaxOrder whose centres are inside the
     * Region; a centre on its boundary is inside if the Region is closed, negated or not.
     *
     * <p>The cells are found by a search that starts with a grid of cells at order MinOrder over the
     * box that holds the Region, and divides those on its boundary, which it finds from a mesh of
     * points about a cell apart at MaxOrder. MinOrder changes only the time this takes. If it is at or
     * above MaxOrder, every cell in the box is tested at its centre, at order MinOrder, and those
     * inside are then degraded to MaxOrder. If it is not set, the search starts at a lower order than
     * its default if there would otherwise be more than about 260000 cells in the grid.
     *
     * <p>A Region with no such mesh, such as a NullRegion or an Interval without a limit, is searched
     * as {@link #addPixelMask} searches an array, which may miss a hole or island smaller than a cell
     * at MinOrder.
     *
     * <p>If MaxOrder is not set, it is set to that of a Region that is a Moc, or else to the order
     * whose cells are nearest to a thousandth of the radius of the disc that encloses the Region.
     *
     * <p>As in C, a negated Region of whose complement no cell has its centre inside, and so a Region
     * that covers the whole sky, combines no cells.
     *
     * @param cmode how to combine them: {@link #AST__AND}, {@link #AST__OR} or {@link #AST__XOR}
     * @param region the Region, which is not changed
     * @throws AstException with status {@code AST__NOSKY} if the Region has no sky axes, {@code
     *     AST__BDSKY} if they cannot be split from its other axes, {@code AST__NOCNV} if they cannot
     *     be converted to ICRS, {@code AST__NODEF} if the Region cannot be mapped to the HEALPix grid,
     *     {@code AST__INVAR} if MaxOrder is not set and the Region needs cells smaller than there are,
     *     {@code AST__BDPAR} if {@code cmode} is none of these, or {@code AST__BGMOC} if there are too
     *     many cells
     * @throws NullPointerException if {@code region} is null
     */
    public void addRegion(int cmode, Region region) {
        Objects.requireNonNull(region, "region");
        checkMode("astAddRegion", cmode);
        if (region instanceof Moc) {
            addMoc(cmode, (Moc) region);
        } else {
            MocSearch.addRegion(this, cmode, region);
        }
    }

    /** Combines the cells of another Moc, whatever coordinate system it represents, or of this one. */
    private void addMoc(int cmode, Moc that) {
        // The count is taken first, as that may be this Moc.
        int n = that.cells.size();
        if (n == 0) {
            combineNothing(cmode);
            return;
        }
        if (maxOrderValue == UNSET) {
            storeMaxOrder(that.maxOrderValue);
        }
        int nold = cells.size();
        for (int i = 0; i < n; i++) {
            addRange(maxOrderValue, that.maxOrderValue, that.cells.first(i), that.cells.last(i));
        }
        mocNorm(that.getNegated(), cmode, nold);
    }

    /**
     * Combines the pixels of a two-dimensional array whose values pass a test with the Moc (C's {@code
     * astAddPixelMask<X>}), calling the method of the type of {@code array}.
     *
     * <p>The cells combined are found by a search that starts with a grid of cells at order MinOrder
     * over the box that holds the pixels selected, and tests nine points of each: its corners, the
     * centres of its edges and its centre. A cell with all of them in pixels selected is inside, and
     * one with none is outside; any other is divided into its four cells at the next order, which are
     * tested in the same way. At MaxOrder a cell is inside if its centre is. So a hole or an island in
     * the pixels selected may be missed if it is smaller than a cell at MinOrder. If MinOrder is not
     * set, the search starts at a lower order than its default if there would otherwise be more than
     * about 260000 cells in the grid. If it is at or above MaxOrder, the search goes down to MinOrder,
     * and the cells it finds are degraded to MaxOrder.
     *
     * <p>If MaxOrder is not set, it is set to the lowest order whose cells are no more than half as
     * wide as the pixel at the centre of the array.
     *
     * @param cmode how to combine them: {@link #AST__AND}, {@link #AST__OR} or {@link #AST__XOR}. If no
     *     pixel is selected, {@link #AST__AND} empties the Moc and the others leave it as it is
     * @param wcs the coordinates of the array. The base Frame is grid coordinates, in which the centre
     *     of the first pixel is at 1 on each axis, and the current Frame a SkyFrame or a CmpFrame that
     *     holds one. The axes of the array are those of the base Frame, in the order they have there,
     *     on which the sky axes depend
     * @param value the value the pixels are compared with, of the {@code Number} class of the type of
     *     {@code array}
     * @param oper the test, one of Polygon's {@link Polygon#AST__LT}, {@link Polygon#AST__LE}, {@link
     *     Polygon#AST__EQ}, {@link Polygon#AST__GE}, {@link Polygon#AST__GT} and {@link
     *     Polygon#AST__NE}: a pixel is selected if it is less than the value, and so on
     * @param usebad whether a pixel equal to {@code badval} is never selected
     * @param badval the bad value, of the same class as {@code value}; it may be null if {@code usebad}
     *     is false
     * @param array the pixels, an array of {@code byte}, {@code short}, {@code int}, {@code long},
     *     {@code float} or {@code double}, with the index on the first axis varying fastest
     * @param dims the number of pixels on each of the two axes
     * @throws IllegalArgumentException if {@code array} is not an array of one of those types, or
     *     {@code value} or {@code badval} is not of its class
     * @throws AstException with status {@code AST__INVAR} if a dimension is less than 1, the array has
     *     too few pixels, or MaxOrder is not set and the pixels need cells smaller than there are;
     *     {@code AST__DIMIN} if {@code dims} has fewer than two elements, {@code AST__OPRIN} if {@code
     *     oper} is none of those, or as for {@link #addRegion}, for the current Frame of {@code wcs}
     */
    public void addPixelMask(
            int cmode, FrameSet wcs, Number value, int oper, boolean usebad, Number badval, Object array, int[] dims) {
        Number bad = usebad ? badval : value;
        if (array instanceof byte[] && value instanceof Byte && bad instanceof Byte) {
            addPixelMaskB(cmode, wcs, (Byte) value, oper, usebad, (Byte) bad, (byte[]) array, dims);
        } else if (array instanceof short[] && value instanceof Short && bad instanceof Short) {
            addPixelMaskS(cmode, wcs, (Short) value, oper, usebad, (Short) bad, (short[]) array, dims);
        } else if (array instanceof int[] && value instanceof Integer && bad instanceof Integer) {
            addPixelMaskI(cmode, wcs, (Integer) value, oper, usebad, (Integer) bad, (int[]) array, dims);
        } else if (array instanceof long[] && value instanceof Long && bad instanceof Long) {
            addPixelMaskL(cmode, wcs, (Long) value, oper, usebad, (Long) bad, (long[]) array, dims);
        } else if (array instanceof float[] && value instanceof Float && bad instanceof Float) {
            addPixelMaskF(cmode, wcs, (Float) value, oper, usebad, (Float) bad, (float[]) array, dims);
        } else if (array instanceof double[] && value instanceof Double && bad instanceof Double) {
            addPixelMaskD(cmode, wcs, (Double) value, oper, usebad, (Double) bad, (double[]) array, dims);
        } else {
            throw new IllegalArgumentException("Bad class " + (array == null ? null : array.getClass())
                    + " for 'array' param, or value or badval not of its type");
        }
    }

    /**
     * Combines the selected pixels of a {@code byte} array with the Moc (C's {@code
     * astAddPixelMaskB}), as {@link #addPixelMask} describes.
     *
     * @param cmode how to combine them, such as {@link #AST__OR}
     * @param wcs the coordinates of the array
     * @param value the value the pixels are compared with
     * @param oper the test, such as {@link Polygon#AST__EQ}
     * @param usebad whether a pixel equal to {@code badval} is never selected
     * @param badval the bad value
     * @param array the pixels
     * @param dims the number of pixels on each axis
     * @throws AstException as for {@link #addPixelMask}
     */
    public void addPixelMaskB(
            int cmode, FrameSet wcs, byte value, int oper, boolean usebad, byte badval, byte[] array, int[] dims) {
        addPixels(
                cmode,
                wcs,
                PixelTest.of(value, oper, array),
                usebad ? PixelTest.of(badval, Polygon.AST__EQ, array) : null,
                dims);
    }

    /**
     * Combines the selected pixels of a {@code short} array with the Moc (C's {@code
     * astAddPixelMaskS}), as {@link #addPixelMask} describes.
     *
     * @param cmode how to combine them, such as {@link #AST__OR}
     * @param wcs the coordinates of the array
     * @param value the value the pixels are compared with
     * @param oper the test, such as {@link Polygon#AST__EQ}
     * @param usebad whether a pixel equal to {@code badval} is never selected
     * @param badval the bad value
     * @param array the pixels
     * @param dims the number of pixels on each axis
     * @throws AstException as for {@link #addPixelMask}
     */
    public void addPixelMaskS(
            int cmode, FrameSet wcs, short value, int oper, boolean usebad, short badval, short[] array, int[] dims) {
        addPixels(
                cmode,
                wcs,
                PixelTest.of(value, oper, array),
                usebad ? PixelTest.of(badval, Polygon.AST__EQ, array) : null,
                dims);
    }

    /**
     * Combines the selected pixels of an {@code int} array with the Moc (C's {@code
     * astAddPixelMaskI}), as {@link #addPixelMask} describes.
     *
     * @param cmode how to combine them, such as {@link #AST__OR}
     * @param wcs the coordinates of the array
     * @param value the value the pixels are compared with
     * @param oper the test, such as {@link Polygon#AST__EQ}
     * @param usebad whether a pixel equal to {@code badval} is never selected
     * @param badval the bad value
     * @param array the pixels
     * @param dims the number of pixels on each axis
     * @throws AstException as for {@link #addPixelMask}
     */
    public void addPixelMaskI(
            int cmode, FrameSet wcs, int value, int oper, boolean usebad, int badval, int[] array, int[] dims) {
        addPixels(
                cmode,
                wcs,
                PixelTest.of(value, oper, array),
                usebad ? PixelTest.of(badval, Polygon.AST__EQ, array) : null,
                dims);
    }

    /**
     * Combines the selected pixels of a {@code long} array with the Moc (C's {@code
     * astAddPixelMaskL}), as {@link #addPixelMask} describes.
     *
     * @param cmode how to combine them, such as {@link #AST__OR}
     * @param wcs the coordinates of the array
     * @param value the value the pixels are compared with
     * @param oper the test, such as {@link Polygon#AST__EQ}
     * @param usebad whether a pixel equal to {@code badval} is never selected
     * @param badval the bad value
     * @param array the pixels
     * @param dims the number of pixels on each axis
     * @throws AstException as for {@link #addPixelMask}
     */
    public void addPixelMaskL(
            int cmode, FrameSet wcs, long value, int oper, boolean usebad, long badval, long[] array, int[] dims) {
        addPixels(
                cmode,
                wcs,
                PixelTest.of(value, oper, array),
                usebad ? PixelTest.of(badval, Polygon.AST__EQ, array) : null,
                dims);
    }

    /**
     * Combines the selected pixels of a {@code float} array with the Moc (C's {@code
     * astAddPixelMaskF}), as {@link #addPixelMask} describes.
     *
     * @param cmode how to combine them, such as {@link #AST__OR}
     * @param wcs the coordinates of the array
     * @param value the value the pixels are compared with
     * @param oper the test, such as {@link Polygon#AST__EQ}
     * @param usebad whether a pixel equal to {@code badval} is never selected
     * @param badval the bad value
     * @param array the pixels
     * @param dims the number of pixels on each axis
     * @throws AstException as for {@link #addPixelMask}
     */
    public void addPixelMaskF(
            int cmode, FrameSet wcs, float value, int oper, boolean usebad, float badval, float[] array, int[] dims) {
        addPixels(
                cmode,
                wcs,
                PixelTest.of(value, oper, array),
                usebad ? PixelTest.of(badval, Polygon.AST__EQ, array) : null,
                dims);
    }

    /**
     * Combines the selected pixels of a {@code double} array with the Moc (C's {@code
     * astAddPixelMaskD}), as {@link #addPixelMask} describes.
     *
     * @param cmode how to combine them, such as {@link #AST__OR}
     * @param wcs the coordinates of the array
     * @param value the value the pixels are compared with
     * @param oper the test, such as {@link Polygon#AST__EQ}
     * @param usebad whether a pixel equal to {@code badval} is never selected
     * @param badval the bad value
     * @param array the pixels
     * @param dims the number of pixels on each axis
     * @throws AstException as for {@link #addPixelMask}
     */
    public void addPixelMaskD(
            int cmode,
            FrameSet wcs,
            double value,
            int oper,
            boolean usebad,
            double badval,
            double[] array,
            int[] dims) {
        addPixels(
                cmode,
                wcs,
                PixelTest.of(value, oper, array),
                usebad ? PixelTest.of(badval, Polygon.AST__EQ, array) : null,
                dims);
    }

    private void addPixels(int cmode, FrameSet wcs, PixelTest pixels, PixelTest bad, int[] dims) {
        Objects.requireNonNull(wcs, "wcs");
        String method = "astAddPixelMask" + pixels.code;
        checkMode(method, cmode);
        checkDim(method, "dims", dims.length, 2);
        MocSearch.addPixels(this, cmode, wcs, pixels, bad, dims);
    }

    // ------------------------------------------------------------------
    // For the methods that add areas
    // ------------------------------------------------------------------

    /**
     * Sets MaxOrder, whether or not it is set already, and discards what depends on it (C's {@code
     * SetMaxOrder}).
     *
     * @throws AstException with status {@code AST__INVAR} if the value is out of range
     */
    final void storeMaxOrder(int value) {
        MocCells.checkMaxOrder(value);
        maxOrderValue = value;
        resetMoc();
    }

    /** Checks a value supplied for MaxOrder, which is negative for none. */
    static void checkMaxOrder(String method, int maxorder) {
        if (maxorder > MocCells.MAX_ORDER) {
            throw Ast.err(
                    AstException.AST__INVAR,
                    method + "(Moc): Invalid value (" + maxorder + ") supplied for parameter 'maxorder' - must be "
                            + "no greater than " + MocCells.MAX_ORDER + ".");
        }
    }

    /** Combines an area that holds nothing with the Moc: their intersection is empty. */
    final void combineNothing(int cmode) {
        if (cmode == AST__AND) {
            cells.truncate(0);
            resetMoc();
        }
    }

    /**
     * Adds to {@link #ranges} the cells from {@code first} to {@code last} at {@code order}, or, if
     * that is above {@code maxorder}, the cells at {@code maxorder} that they are in.
     */
    final void addRange(int maxorder, int order, long first, long last) {
        int shift = 2 * (maxorder - order);
        if (shift >= 0) {
            cells.add(first << shift, ((last + 1) << shift) - 1);
        } else {
            cells.add(first >> -shift, last >> -shift);
        }
    }

    /** The cells at MaxOrder, to which a method adds ranges before it calls {@link #mocNorm}. */
    final MocRanges ranges() {
        return cells;
    }

    /**
     * Combines the ranges added to {@link #ranges} after the first {@code nold} with those (C's
     * {@code astMocNorm}).
     *
     * @param negate whether to combine the cells that the ranges added do not hold, in place of
     *     those they do
     */
    final void mocNorm(boolean negate, int cmode, int nold) {
        cells.merge(nold);
        if (negate) {
            cells.negate(nold, maxOrderValue);
        }
        cells.combine(cmode);
        resetMoc();
    }

    /** Discards what is worked out from the cells (C's {@code ClearCache}). */
    private void resetMoc() {
        normCells = null;
        boundary = null;
        bounds = null;
        discardDefUnc();
        resetRegionCache();
    }

    /** The NUNIQ values of the cells of the normal form, in order, which the caller must not change. */
    final long[] norm(String method) {
        if (normCells == null) {
            normCells = cells.norm(getMaxOrder(), method);
        }
        return normCells;
    }

    /** The Mapping from ICRS to HPX12 grid coordinates at {@code order}, kept (C's {@code GetCachedMapping}). */
    final Mapping cachedMapping(int order) {
        if (hpxMaps[order] == null) {
            hpxMaps[order] = MocCells.hpx12Mapping(order);
        }
        return hpxMaps[order];
    }

    // ------------------------------------------------------------------
    // Membership and boundary
    // ------------------------------------------------------------------

    /**
     * Which positions are in cells of the Moc (C's {@code Transform}, moc.c). A Moc's boundary
     * belongs to the cells beside it, whatever Closed is.
     */
    @Override
    boolean[] regBaseInside(double[][] base, int npoint) {
        boolean[] inside = new boolean[npoint];
        // An empty Moc may have no MaxOrder.
        if (cells.size() == 0) {
            return inside;
        }
        double[][] grid = cachedMapping(maxOrderValue).transform(base, npoint, true);
        for (int i = 0; i < npoint; i++) {
            long nested = MocCells.posToNested(maxOrderValue, grid[0][i], grid[1][i]);
            inside[i] = cells.covers(nested, nested);
        }
        return inside;
    }

    /** Whether the Moc has no boundary, holding no cells or all of them. */
    final boolean isEmptyOrWholeSky() {
        return cells.size() == 0 || (cells.size() == 1 && cells.covers(0, MocCells.maxNpix(maxOrderValue)));
    }

    private MocMesh boundaryMesh() {
        if (boundary == null) {
            boundary = new MocMesh(this);
        }
        return boundary;
    }

    /**
     * The box round the boundary (C's {@code RegBaseBox}, moc.c), whose range of RA is the narrower
     * of those with RA taken from 0 to 2 pi and from -pi to pi. The bounds of an empty Moc are
     * reversed, and those of a Moc of the whole sky are the whole sky.
     */
    @Override
    void regBaseBox(double[] lbnd, double[] ubnd) {
        if (bounds == null) {
            if (cells.size() == 0) {
                bounds = new double[] {1.0, 1.0, -1.0, -1.0};
            } else if (isEmptyOrWholeSky()) {
                bounds = new double[] {0.0, -Math.PI / 2, 2.0 * Math.PI, Math.PI / 2};
            } else {
                bounds = boundsOf(boundaryMesh().corners());
            }
        }
        lbnd[0] = bounds[0];
        lbnd[1] = bounds[1];
        ubnd[0] = bounds[2];
        ubnd[1] = bounds[3];
    }

    /** The bounds of points whose RA is from 0 to 2 pi. */
    private static double[] boundsOf(double[][] points) {
        double[] dec = {Double.MAX_VALUE, -Double.MAX_VALUE};
        double[] ra12 = dec.clone();
        double[] ra0 = dec.clone();
        for (int i = 0; i < points[0].length; i++) {
            double ra = points[0][i];
            extend(dec, points[1][i]);
            extend(ra12, ra);
            extend(ra0, ra > Math.PI ? ra - 2.0 * Math.PI : ra);
        }
        double[] ra = ra0[1] - ra0[0] < ra12[1] - ra12[0] ? ra0 : ra12;
        return new double[] {ra[0], dec[0], ra[1], dec[1]};
    }

    private static void extend(double[] range, double value) {
        if (value < range[0]) {
            range[0] = value;
        }
        if (value > range[1]) {
            range[1] = value;
        }
    }

    /**
     * The corners of cells at MaxOrder that lie on the boundary (C's {@code RegBaseMesh}, moc.c),
     * sorted by Dec and then RA. MeshSize is not used. A Moc with no boundary has one bad point.
     */
    @Override
    double[][] regBaseMesh() {
        return boundaryMesh().corners();
    }

    /** moc.c {@code RegTrace}: positions between the corners on the boundary, going round each perimeter in turn. */
    @Override
    double[][] regTrace(double[] dist) {
        return dist.length == 0
                ? noTracedPositions()
                : tracedPositions(boundaryMesh().positions(dist));
    }

    /** moc.c {@code GetDefUnc}: a Circle with the radius of the Moc's best resolution. */
    @Override
    Region getDefUnc() {
        double[] radius = {resolution()};
        return Circle.internal(baseFrame(), 1, new double[] {0.0, 0.0}, radius, null);
    }

    /** The resolution of the Moc, in radians. */
    private double resolution() {
        return Math.PI / 180.0 * getMaxRes() / 3600.0;
    }

    /**
     * Whether every point is on the boundary (C's {@code RegPins}, moc.c): close to a corner on it,
     * to within the resolution of the Moc and the diagonal of the bounding box of the points'
     * uncertainty, in Dec and in RA. The points are taken in order of Dec and then RA, as the corners
     * are. One that is not a number is not on the boundary.
     *
     * @throws AstException with status {@code AST__INTER} if the points or the uncertainty do not
     *     have two axes
     */
    @Override
    boolean regPins(double[][] pset, Region pointUnc, boolean[] mask) {
        if (pset.length != 2) {
            throw Ast.err(
                    AstException.AST__INTER,
                    "astRegPins(Moc): Illegal number of axis values per point (" + pset.length
                            + ") in the supplied PointSet - should be 2 (internal AST programming error).");
        }
        if (pointUnc != null && pointUnc.getNaxes() != 2) {
            throw Ast.err(
                    AstException.AST__INTER,
                    "astRegPins(Moc): Illegal number of axes (" + pointUnc.getNaxes()
                            + ") in the supplied uncertainty Region - should be 2 (internal AST programming error).");
        }
        double border = resolution();
        if (pointUnc != null) {
            double[] lbnd = new double[2];
            double[] ubnd = new double[2];
            pointUnc.regionBounds(lbnd, ubnd);
            border += pointUnc.distance(lbnd, ubnd);
        }
        double[][] mesh = boundaryMesh().corners();
        double[] ra = pset[0];
        double[] dec = pset[1];
        int[] index = new int[ra.length];
        for (int i = 0; i < index.length; i++) {
            index[i] = i;
        }
        MocMesh.sort(index, (a, b) -> {
            int byDec = order(dec[a], dec[b]);
            return byDec == 0 ? order(ra[a], ra[b]) : byDec;
        });
        boolean result = true;
        int first = 0;
        for (int pin : index) {
            while (first < mesh[1].length && mesh[1][first] < dec[pin] - border) {
                first++;
            }
            boolean on = isNearCorner(mesh, first, ra[pin], dec[pin], border);
            result &= on;
            if (mask != null) {
                mask[pin] = on;
            }
        }
        return result;
    }

    /** Orders two values, with one that is not a number equal to any other. */
    private static int order(double a, double b) {
        if (a < b) {
            return -1;
        }
        return a > b ? 1 : 0;
    }

    /** Whether any corner from {@code first} on is within {@code border} of a position on each axis. */
    private static boolean isNearCorner(double[][] mesh, int first, double ra, double dec, double border) {
        double cosdec = Math.cos(dec);
        double low = cosdec > 0.0 ? ra - border / cosdec : -Double.MAX_VALUE;
        double high = cosdec > 0.0 ? ra + border / cosdec : Double.MAX_VALUE;
        for (int i = first; i < mesh[1].length && mesh[1][i] <= dec + border; i++) {
            double near = ra + MocMesh.aboutZero(mesh[0][i] - ra);
            if (near >= low && near <= high) {
                return true;
            }
        }
        return false;
    }
}
