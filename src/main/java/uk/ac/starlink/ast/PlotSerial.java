package uk.ac.starlink.ast;

import java.util.Arrays;
import uk.ac.starlink.ast.PlotAttrs.AxisAttr;
import uk.ac.starlink.ast.PlotAttrs.Scalar;
import uk.ac.starlink.ast.PlotAttrs.StyleAttr;

/**
 * A Plot's Native description: its FrameSet's, then its own attributes, clipping region, graphics
 * box and tick values (C's {@code Dump} and {@code astLoadPlot}, plot.c).
 *
 * <p>Dump writes an attribute that is set with its value, and one that is not with the value its
 * getter gives, which a reader ignores. Three things it does decide what a dump holds:
 *
 * <ul>
 *   <li>Gap and LogGap are written only when set, but with the set flag that the Centre loop before
 *       them left behind, that of the last axis's Centre; when that Centre is unset, a Gap or LogGap
 *       that is set is written as a default, which is neither shown at Full 0 nor read back.
 *   <li>LabelAt, Centre and the Width, Size and gap attributes are written only when their value is
 *       not bad.
 *   <li>Style, Font, Colour, Width and Size are written for each element whose axis the Plot has.
 * </ul>
 *
 * <p>The loader reads each attribute and validates it through its setter, as C's does, except
 * LogPlot, which it stores as read: the Mapping it implies is already in the FrameSet, so C's
 * {@code SetLogPlot}, finding the value unchanged, toggles nothing.
 *
 * <p>Ported from Rust {@code plot/serial.rs}.
 */
final class PlotSerial {

    /** The names C writes for Edge, in the order of C's codes. */
    private static final String[] EDGES = {"left", "top", "right", "bottom"};

    private static final String[] LABELLINGS = {"exterior", "interior"};

    private static final String[] TEXT_GAP_TYPES = {"box", "plot"};

    private PlotSerial() {}

    // ------------------------------------------------------------------
    // Dump
    // ------------------------------------------------------------------

    private static void flag(NativeNode node, String key, PlotAttrs a, Scalar s, boolean helpful, String comment) {
        node.writeInt(key, a.test(s), helpful, a.get(s) != 0 ? 1 : 0, comment);
    }

    private static void axisFlag(
            Plot p, NativeNode node, String key, AxisAttr a, int nax, boolean helpful, String comment) {
        for (int axis = 1; axis <= nax; axis++) {
            node.writeInt(key + axis, p.attrs.test(a, axis - 1), helpful, p.axisValue(a, axis) != 0 ? 1 : 0, comment);
        }
    }

    /** Writes a per-axis floating-point attribute for each axis, but for the axes whose value is bad. */
    private static void axisReal(
            Plot p, NativeNode node, String key, AxisAttr a, int nax, boolean helpful, String comment) {
        for (int axis = 1; axis <= nax; axis++) {
            double value = p.axisValue(a, axis);
            if (value != AstObject.AST__BAD) {
                node.writeDouble(key + axis, p.attrs.test(a, axis - 1), helpful, value, comment);
            }
        }
    }

    /**
     * Writes the Plot class's part of a description, after the FrameSet class's part.
     */
    static void dump(Plot p, NativeNode node) {
        node.writeIsA("FrameSet", "Set of inter-related coordinate systems");
        PlotAttrs a = p.attrs;
        // C writes an axis attribute for every input, reading past its arrays of three for a Plot
        // with more.
        int nax = Math.min(p.getNin(), PlotAttrs.NAX);

        node.writeDouble("Tol", a.test(Scalar.TOL), false, p.scalar(Scalar.TOL), "Plotting tolerance");
        flag(node, "Grid", a, Scalar.GRID, false, "Is a grid required?");
        flag(node, "TckAll", a, Scalar.TICKALL, true, "Put ticks on all edges?");
        flag(node, "FrcExt", a, Scalar.FORCEEXTERIOR, true, "Force exterior labelling?");
        flag(node, "Invsbl", a, Scalar.INVISIBLE, true, "Use invisible ink?");
        flag(node, "Border", a, Scalar.BORDER, false, "Draw a border round the grid?");
        flag(node, "ClpOp", a, Scalar.CLIPOP, false, "Clip using logical OR?");
        int clip = (int) p.scalar(Scalar.CLIP);
        String clipComment;
        switch (clip) {
            case 0:
                clipComment = "Do not clip at plot edges";
                break;
            case 1:
                clipComment = "Clip curves at plot edges";
                break;
            case 2:
                clipComment = "Clip markers at plot edges";
                break;
            default:
                clipComment = "Clip markers and curves at plot edges";
                break;
        }
        node.writeInt("Clip", a.test(Scalar.CLIP), false, clip, clipComment);
        flag(node, "DrwTtl", a, Scalar.DRAWTITLE, true, "Add a title to the grid?");
        axisFlag(p, node, "DrwAxs", AxisAttr.DRAWAXES, nax, false, "Draw axis through ticks?");
        axisFlag(p, node, "Abbrv", AxisAttr.ABBREV, nax, false, "Abbreviate numerical axis labels?");
        flag(node, "Escape", a, Scalar.ESCAPE, true, "Interpret escape sequences?");
        axisReal(p, node, "LblAt", AxisAttr.LABELAT, nax, false, "Put numerical labels at");
        axisReal(p, node, "Cen", AxisAttr.CENTRE, nax, false, "Tick mark origin");
        // C writes Gap and LogGap with the set flag the Centre loop left.
        boolean staleSet = a.test(AxisAttr.CENTRE, nax - 1);
        for (int axis = 1; axis <= nax; axis++) {
            if (a.test(AxisAttr.GAP, axis - 1)) {
                double value = p.axisValue(AxisAttr.GAP, axis);
                if (value != AstObject.AST__BAD) {
                    node.writeDouble("Gap" + axis, staleSet, false, value, "Difference between ticks");
                }
            }
        }
        for (int axis = 1; axis <= nax; axis++) {
            if (a.test(AxisAttr.LOGGAP, axis - 1)) {
                double value = p.axisValue(AxisAttr.LOGGAP, axis);
                if (value != AstObject.AST__BAD) {
                    node.writeDouble("LgGap" + axis, staleSet, false, value, "Ratio between ticks");
                }
            }
        }
        axisReal(p, node, "NmGap", AxisAttr.NUMLABGAP, nax, true, "Spacing of numerical labels");
        axisReal(p, node, "TxGap", AxisAttr.TEXTLABGAP, nax, true, "Spacing of descriptive labels");
        axisFlag(p, node, "LblUp", AxisAttr.LABELUP, nax, true, "Draw numerical labels upright?");
        for (int axis = 1; axis <= nax; axis++) {
            // C writes the integer it holds.
            node.writeInt(
                    "LgPlt" + axis,
                    a.test(AxisAttr.LOGPLOT, axis - 1),
                    true,
                    (int) a.get(AxisAttr.LOGPLOT, axis - 1),
                    "Map plot axis logarithmically?");
        }
        axisFlag(p, node, "LgTck", AxisAttr.LOGTICKS, nax, true, "Space ticks logarithmically?");
        axisFlag(p, node, "LgLbl", AxisAttr.LOGLABEL, nax, true, "Scientific notation for labels?");
        axisFlag(p, node, "NmLbl", AxisAttr.NUMLAB, nax, true, "Draw numerical labels?");
        for (int axis = 1; axis <= nax; axis++) {
            node.writeInt(
                    "MnTks" + axis,
                    a.test(AxisAttr.MINTICK, axis - 1),
                    false,
                    (int) p.axisValue(AxisAttr.MINTICK, axis),
                    "No. of sub-divisions between major tick marks");
        }
        axisFlag(p, node, "TxLbl", AxisAttr.TEXTLAB, nax, false, "Draw textual label?");
        axisFlag(p, node, "LbUnt", AxisAttr.LABELUNITS, nax, false, "Add units to axis label?");

        // The style of each element whose axis the Plot has.
        for (StyleAttr sa : new StyleAttr[] {StyleAttr.STYLE, StyleAttr.FONT, StyleAttr.COLOUR}) {
            for (int id = 0; id < PlotElement.NPID; id++) {
                if (shown(id, nax)) {
                    node.writeInt(
                            sa.key + (id + 1),
                            a.test(sa, id),
                            false,
                            (int) p.styleValue(sa, PlotElement.at(id)),
                            PlotElement.at(id).item() + " " + sa.comment);
                }
            }
        }
        for (StyleAttr sa : new StyleAttr[] {StyleAttr.WIDTH, StyleAttr.SIZE}) {
            for (int id = 0; id < PlotElement.NPID; id++) {
                if (shown(id, nax)) {
                    double value = p.styleValue(sa, PlotElement.at(id));
                    if (value != AstObject.AST__BAD) {
                        node.writeDouble(
                                sa.key + (id + 1),
                                a.test(sa, id),
                                false,
                                value,
                                PlotElement.at(id).item() + " " + sa.comment);
                    }
                }
            }
        }

        double titleGap = p.scalar(Scalar.TITLEGAP);
        if (titleGap != AstObject.AST__BAD) {
            node.writeDouble("TtlGap", a.test(Scalar.TITLEGAP), true, titleGap, "Gap between title and edge");
        }
        axisReal(p, node, "MjTkLn", AxisAttr.MAJTICKLEN, nax, false, "Major tick length");
        axisReal(p, node, "MnTkLn", AxisAttr.MINTICKLEN, nax, true, "Minor tick length");
        node.writeString(
                "Lbling",
                a.test(Scalar.LABELLING),
                false,
                LABELLINGS[(int) p.scalar(Scalar.LABELLING)],
                "Labelling scheme");
        node.writeString(
                "TGapTyp",
                a.test(Scalar.TEXTGAPTYPE),
                false,
                TEXT_GAP_TYPES[(int) p.scalar(Scalar.TEXTGAPTYPE)],
                "Text gap reference position");
        for (int axis = 1; axis <= nax; axis++) {
            node.writeString(
                    "Edge" + axis,
                    a.test(AxisAttr.EDGE, axis - 1),
                    false,
                    EDGES[(int) p.axisValue(AxisAttr.EDGE, axis)],
                    "Edge used to label an axis");
        }

        Plot.ClipRegion cr = p.clipRegion;
        if (cr != null) {
            for (int i = 0; i < cr.lbnd.length; i++) {
                if (cr.lbnd[i] != AstObject.AST__BAD) {
                    node.writeDouble("ClpLb" + (i + 1), true, false, cr.lbnd[i], "Lower bound of clipping region");
                }
            }
            for (int i = 0; i < cr.ubnd.length; i++) {
                if (cr.ubnd[i] != AstObject.AST__BAD) {
                    node.writeDouble("ClpUb" + (i + 1), true, false, cr.ubnd[i], "Upper bound of clipping region");
                }
            }
            node.writeInt("ClpAxs", true, false, cr.lbnd.length, "No. of bounds for clipping region");
            node.writeInt("ClpFrm", true, false, cr.frame, "Index of clipping Frame");
        }

        node.writeDouble("Xlo", true, true, p.xlo, "Lower X bound of plotting area");
        node.writeDouble("Ylo", true, true, p.ylo, "Lower Y bound of plotting area");
        node.writeDouble("Xhi", true, true, p.xhi, "Upper X bound of plotting area");
        node.writeDouble("Yhi", true, true, p.yhi, "Upper Y bound of plotting area");
        node.writeInt("Xrev", true, false, p.xrev ? 1 : 0, "X axis reversed?");
        node.writeInt("Yrev", true, false, p.yrev ? 1 : 0, "Y axis reversed?");
        node.writeDouble("Xb1", true, true, p.bbox[0], "Lower X bound of supplied base Frame");
        node.writeDouble("Yb1", true, true, p.bbox[1], "Lower Y bound of supplied base Frame");
        node.writeDouble("Xb2", true, true, p.bbox[2], "Upper X bound of supplied base Frame");
        node.writeDouble("Yb2", true, true, p.bbox[3], "Upper Y bound of supplied base Frame");

        for (int i = 0; i < PlotAttrs.NAX; i++) {
            int axis = i + 1;
            double[] major = p.majorTicks[i];
            if (major.length > 0) {
                node.writeInt("NMjTk" + axis, true, true, major.length, "");
                for (int k = 0; k < major.length; k++) {
                    node.writeDouble("MjTk" + axis + "_" + (k + 1), true, true, major[k], "");
                }
            }
            double[] minor = p.minorTicks[i];
            if (minor.length > 0) {
                node.writeInt("NMnTk" + axis, true, true, minor.length, "");
                for (int k = 0; k < minor.length; k++) {
                    node.writeDouble("MnTk" + axis + "_" + (k + 1), true, true, minor[k], "");
                }
            }
        }
    }

    /** Whether the single element {@code id} belongs to an axis the Plot has, or to none. */
    private static boolean shown(int id, int nax) {
        int axis = PlotElement.at(id).axis();
        return axis < 0 || axis < nax;
    }

    // ------------------------------------------------------------------
    // Load
    // ------------------------------------------------------------------

    /** C's {@code FindString}: the position in {@code list} of {@code text}, compared ignoring case. */
    private static int findString(String[] list, String text, String component) {
        for (int i = 0; i < list.length; i++) {
            if (list[i].equalsIgnoreCase(text)) {
                return i;
            }
        }
        throw Ast.err(
                AstException.AST__OPT,
                "astRead(Channel): Illegal value '" + text + "' supplied for the Plot component '" + component + "'.");
    }

    /** An integer item as C's loader reads it, with -1 meaning unset: null if unset. */
    private static Integer readSetInt(NativeNode node, String key) {
        int value = node.readInt(key, -1);
        if (value == -1) {
            return null;
        }
        return value;
    }

    /** A flag item as C's loader reads it: unset when absent or -1, otherwise 1 or 0. */
    private static void readFlag(Plot p, NativeNode node, Scalar s) {
        Integer v = readSetInt(node, dumpKey(s));
        if (v != null) {
            p.attrs.set(s, v != 0 ? 1 : 0);
        }
    }

    /** The key a Plot-wide flag is written under. */
    private static String dumpKey(Scalar s) {
        switch (s) {
            case GRID:
                return "grid";
            case TICKALL:
                return "tckall";
            case FORCEEXTERIOR:
                return "frcext";
            case INVISIBLE:
                return "invsbl";
            case BORDER:
                return "border";
            case CLIPOP:
                return "clpop";
            case DRAWTITLE:
                return "drwttl";
            case ESCAPE:
                return "escape";
            default:
                throw Ast.err(AstException.AST__INTER, "astLoadPlot(Plot): no dump key for " + s + ".");
        }
    }

    /** A floating-point item as C's loader reads it, with the bad value meaning unset: null if unset. */
    private static Double readSetDouble(NativeNode node, String key) {
        double value = node.readDouble(key, AstObject.AST__BAD);
        if (value == AstObject.AST__BAD) {
            return null;
        }
        return value;
    }

    private static void readAxisFlags(Plot p, NativeNode node, AxisAttr a, String key, int nax) {
        for (int axis = 0; axis < nax; axis++) {
            Integer v = readSetInt(node, key + (axis + 1));
            if (v != null) {
                p.attrs.set(a, axis, v != 0 ? 1 : 0);
            }
        }
    }

    private static void readAxisDoubles(Plot p, NativeNode node, AxisAttr a, String key, int nax) {
        for (int axis = 0; axis < nax; axis++) {
            Double v = readSetDouble(node, key + (axis + 1));
            if (v != null) {
                p.attrs.set(a, axis, v);
            }
        }
    }

    /**
     * A per-axis item that an older Plot wrote once for both axes: read for both axes if that
     * item is there, and otherwise as the key followed by the axis number for each axis.
     */
    private static void readFlagsOrBoth(Plot p, NativeNode node, AxisAttr a, String key, int nax) {
        Integer both = readSetInt(node, key);
        if (both != null) {
            p.attrs.set(a, 0, both != 0 ? 1 : 0);
            p.attrs.set(a, 1, both != 0 ? 1 : 0);
        } else {
            readAxisFlags(p, node, a, key, nax);
        }
    }

    private static void readDoublesOrBoth(Plot p, NativeNode node, AxisAttr a, String key, int nax) {
        Double both = readSetDouble(node, key);
        if (both != null) {
            p.attrs.set(a, 0, both);
            p.attrs.set(a, 1, both);
        } else {
            readAxisDoubles(p, node, a, key, nax);
        }
    }

    /**
     * Reads the Plot class's part of a description into {@code p}, whose FrameSet part has been
     * loaded.
     *
     * @throws AstException with status {@code AST__NAXIN} if the base Frame has more than three
     *     axes, or {@code AST__LDERR} if the clipping region or the tick values are invalid
     */
    static void load(Plot p, NativeNode whole) {
        String cls = whole.className;
        NativeNode node = whole.section("Plot");
        // The per-axis attributes have room for three axes, as for a Plot3D.
        int nax = p.getNin();
        if (nax > PlotAttrs.NAX) {
            throw Ast.err(
                    AstException.AST__NAXIN,
                    "astLoadPlot(" + cls + "): The base Frame of the " + cls + " read from the dump has too many axes ("
                            + nax + ").");
        }
        p.xlo = 0.0;
        p.ylo = 0.0;
        p.xhi = 1.0;
        p.yhi = 1.0;
        p.xrev = false;
        p.yrev = false;
        Arrays.fill(p.bbox, AstObject.AST__BAD);

        double tol = node.readDouble("tol", -1.0);
        if (tol != -1.0) {
            p.setScalar(Scalar.TOL, tol);
        }
        PlotAttrs a = p.attrs;
        readFlag(p, node, Scalar.GRID);
        readFlag(p, node, Scalar.TICKALL);
        readFlag(p, node, Scalar.FORCEEXTERIOR);
        readFlag(p, node, Scalar.INVISIBLE);
        readFlag(p, node, Scalar.BORDER);
        readFlag(p, node, Scalar.CLIPOP);
        Integer clip = readSetInt(node, "clip");
        if (clip != null) {
            p.setScalar(Scalar.CLIP, clip);
        }
        readFlag(p, node, Scalar.DRAWTITLE);
        readAxisFlags(p, node, AxisAttr.LABELUP, "lblup", nax);
        for (int axis = 0; axis < nax; axis++) {
            Integer v = readSetInt(node, "lgplt" + (axis + 1));
            if (v != null) {
                a.set(AxisAttr.LOGPLOT, axis, v);
            }
        }
        readAxisFlags(p, node, AxisAttr.LOGTICKS, "lgtck", nax);
        readAxisFlags(p, node, AxisAttr.LOGLABEL, "lglbl", nax);
        // A Plot written before DrawAxes and Abbrev took an axis gives one value for both axes.
        readFlagsOrBoth(p, node, AxisAttr.DRAWAXES, "drwaxs", nax);
        readFlagsOrBoth(p, node, AxisAttr.ABBREV, "abbrv", nax);
        readFlag(p, node, Scalar.ESCAPE);
        readAxisDoubles(p, node, AxisAttr.LABELAT, "lblat", nax);
        readAxisDoubles(p, node, AxisAttr.CENTRE, "cen", nax);
        readAxisDoubles(p, node, AxisAttr.GAP, "gap", nax);
        readAxisDoubles(p, node, AxisAttr.LOGGAP, "lggap", nax);
        readAxisDoubles(p, node, AxisAttr.NUMLABGAP, "nmgap", nax);
        readAxisDoubles(p, node, AxisAttr.TEXTLABGAP, "txgap", nax);
        readAxisFlags(p, node, AxisAttr.NUMLAB, "nmlbl", nax);
        for (int axis = 0; axis < nax; axis++) {
            Integer v = readSetInt(node, "mntks" + (axis + 1));
            if (v != null) {
                a.set(AxisAttr.MINTICK, axis, Math.max(v, 1));
            }
        }
        readAxisFlags(p, node, AxisAttr.TEXTLAB, "txlbl", nax);
        readAxisFlags(p, node, AxisAttr.LABELUNITS, "lbunt", nax);
        for (StyleAttr sa : new StyleAttr[] {StyleAttr.STYLE, StyleAttr.FONT, StyleAttr.COLOUR}) {
            for (int id = 0; id < PlotElement.NPID; id++) {
                Integer v = readSetInt(node, sa.key + (id + 1));
                if (v != null) {
                    a.set(sa, id, v);
                }
            }
        }
        for (StyleAttr sa : new StyleAttr[] {StyleAttr.WIDTH, StyleAttr.SIZE}) {
            for (int id = 0; id < PlotElement.NPID; id++) {
                Double v = readSetDouble(node, sa.key + (id + 1));
                if (v != null) {
                    p.setStyle(sa, PlotElement.at(id), v);
                }
            }
        }
        Double titleGap = readSetDouble(node, "ttlgap");
        if (titleGap != null) {
            a.set(Scalar.TITLEGAP, titleGap);
        }
        // A Plot written before the tick lengths took an axis gives one value for both axes.
        readDoublesOrBoth(p, node, AxisAttr.MAJTICKLEN, "mjtkln", nax);
        readDoublesOrBoth(p, node, AxisAttr.MINTICKLEN, "mntkln", nax);
        String text = node.readString("lbling", " ");
        if (!" ".equals(text)) {
            a.set(Scalar.LABELLING, findString(LABELLINGS, text, "Lbling"));
        }
        text = node.readString("tgaptyp", " ");
        if (!" ".equals(text)) {
            a.set(Scalar.TEXTGAPTYPE, findString(TEXT_GAP_TYPES, text, "TGapTyp"));
        }
        for (int axis = 0; axis < nax; axis++) {
            text = node.readString("edge" + (axis + 1), " ");
            if (!" ".equals(text)) {
                a.set(AxisAttr.EDGE, axis, findString(EDGES, text, "Edge"));
            }
        }

        loadClip(p, node, cls);
        p.xlo = node.readDouble("xlo", 0.0);
        p.xhi = node.readDouble("xhi", 1.0);
        p.ylo = node.readDouble("ylo", 0.0);
        p.yhi = node.readDouble("yhi", 1.0);
        p.xrev = node.readInt("xrev", 0) != 0;
        p.yrev = node.readInt("yrev", 0) != 0;
        String[] boxKeys = {"xb1", "yb1", "xb2", "yb2"};
        for (int i = 0; i < 4; i++) {
            p.bbox[i] = node.readDouble(boxKeys[i], AstObject.AST__BAD);
        }
        for (int i = 0; i < PlotAttrs.NAX; i++) {
            p.majorTicks[i] = readTicks(node, cls, "mjtk", "nmjtk", "major", i + 1);
            p.minorTicks[i] = readTicks(node, cls, "mntk", "nmntk", "minor", i + 1);
        }
    }

    /**
     * Reads the clipping region. The clipping Frame is one of the Plot's, with a pair of bounds for
     * each of its axes, as {@code astClip} makes it.
     */
    private static void loadClip(Plot p, NativeNode node, String cls) {
        int clipAxes = Math.max(node.readInt("clpaxs", 0), 0);
        int clipFrame = node.readInt("clpfrm", FrameSet.AST__NOFRAME);
        if (clipAxes <= 0) {
            return;
        }
        int nframe = p.getNframe();
        if (clipFrame < 1 || clipFrame > nframe) {
            throw Ast.err(
                    AstException.AST__LDERR,
                    "astLoadPlot(" + cls + "): Invalid clipping Frame index (" + clipFrame + ") read for a " + cls
                            + " containing " + nframe + " Frames.");
        }
        int nclip = p.getFrame(clipFrame).getNaxes();
        if (nclip != clipAxes) {
            throw Ast.err(
                    AstException.AST__LDERR,
                    "astLoadPlot(" + cls + "): Clipping bounds were read for " + clipAxes
                            + " axes, but the clipping Frame has " + nclip + " axes.");
        }
        double[] lbnd = new double[clipAxes];
        double[] ubnd = new double[clipAxes];
        for (int axis = 1; axis <= clipAxes; axis++) {
            lbnd[axis - 1] = node.readDouble("clplb" + axis, -Double.MAX_VALUE);
            ubnd[axis - 1] = node.readDouble("clpub" + axis, Double.MAX_VALUE);
        }
        p.clipRegion = new Plot.ClipRegion(clipFrame, lbnd, ubnd);
    }

    /**
     * Reads the major or minor tick values of an axis. Their number must not be negative and a
     * dump cannot hold more than {@link NativeNode#MXLOADEL} of them, since they are named
     * {@code mjtk<axis>_1} or {@code mntk<axis>_1} onward.
     */
    private static double[] readTicks(
            NativeNode node, String cls, String key, String countKey, String which, int axis) {
        int n = node.readInt(countKey + axis, 0);
        if (n < 0) {
            throw Ast.err(
                    AstException.AST__LDERR,
                    "astLoadPlot(" + cls + "): Invalid number of " + which + " tick mark values (" + n
                            + ") read for axis " + axis + ".");
        }
        if (n > NativeNode.MXLOADEL) {
            throw NativeNode.tooManyValues(
                    "astLoadPlot", cls, "The Plot read has " + n + " " + which + " tick mark values for axis " + axis);
        }
        double[] out = new double[n];
        for (int i = 1; i <= n; i++) {
            out[i - 1] = node.readDouble(key + axis + "_" + i, AstObject.AST__BAD);
        }
        return out;
    }
}
