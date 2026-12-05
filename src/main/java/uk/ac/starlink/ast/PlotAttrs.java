package uk.ac.starlink.ast;

import java.util.EnumMap;
import java.util.Map;

/**
 * The storage of a Plot's own attributes: the value of each attribute of the Plot as a whole that
 * is set, of each attribute that has a value per axis, and of each style attribute of each
 * graphical element. An attribute that is not set reads as its default, which the Plot works out,
 * since some defaults depend on other attributes or on the Frames.
 *
 * <p>Every value is held as a {@code double}: a flag as 0 or 1, an integer as itself (an {@code
 * int} is exact in a {@code double}), and an Edge, Labelling or TextGapType as C's code for it.
 *
 * <p>Ported from the attribute fields of C's {@code AstPlot} ({@code plot.c}) and Rust {@code
 * plot/attrs.rs} ({@code PlotAttrs}).
 */
final class PlotAttrs {

    /** How an attribute's value is read from a setting and written to text. */
    enum Kind {
        /** A flag, shown as 0 or 1. */
        FLAG,
        /** An integer. */
        INT,
        /** A floating-point value. */
        DOUBLE,
        /** One of a list of names, held as the position in the list. */
        NAME
    }

    /** The attributes of a Plot as a whole. */
    enum Scalar {
        /** Plotting tolerance. */
        TOL("tol", "Tol", Kind.DOUBLE, 0.01),
        /** Whether a grid covers the plotting area. */
        GRID("grid", "Grid", Kind.FLAG, 0),
        /** Whether tick marks are put on all edges. */
        TICKALL("tickall", "TickAll", Kind.FLAG, 1),
        /** Whether exterior labelling is forced. */
        FORCEEXTERIOR("forceexterior", "ForceExterior", Kind.FLAG, 0),
        /** Whether graphics are drawn in invisible ink. */
        INVISIBLE("invisible", "Invisible", Kind.FLAG, 0),
        /** Whether a border is drawn. */
        BORDER("border", "Border", Kind.FLAG, 1),
        /** Whether clipping keeps a point within bounds on any axis. */
        CLIPOP("clipop", "ClipOp", Kind.FLAG, 0),
        /** Which graphics are clipped at the edge of the plotting area. */
        CLIP("clip", "Clip", Kind.INT, 1),
        /** Whether graphics functions registered by the application are used. */
        GRF("grf", "Grf", Kind.FLAG, 0),
        /** Whether the title is drawn. */
        DRAWTITLE("drawtitle", "DrawTitle", Kind.FLAG, 1),
        /** Whether escape sequences in text are interpreted. */
        ESCAPE("escape", "Escape", Kind.FLAG, 1),
        /** The gap between the grid and its title. */
        TITLEGAP("titlegap", "TitleGap", Kind.DOUBLE, 0.05),
        /** Where the numerical labels are put: 0 exterior, 1 interior. */
        LABELLING("labelling", "Labelling", Kind.NAME, 0),
        /** What label gaps are measured from: 0 box, 1 plot. */
        TEXTGAPTYPE("textgaptype", "TextGapType", Kind.NAME, 0);

        /** The name in lower case, as attribute names are normalised. */
        final String lower;

        /** The name as C spells it in messages. */
        final String cName;

        /** How the value is read and written. */
        final Kind kind;

        /** The value when not set, if it does not depend on anything else. */
        final double dflt;

        Scalar(String lower, String cName, Kind kind, double dflt) {
            this.lower = lower;
            this.cName = cName;
            this.kind = kind;
            this.dflt = dflt;
        }
    }

    /** The attributes that have a value for each axis. */
    enum AxisAttr {
        /** Whether a curve is drawn through the tick marks. */
        DRAWAXES("drawaxes", "DrawAxes", Kind.FLAG, 1, true, false),
        /** Whether numerical labels leave out the fields they share. */
        ABBREV("abbrev", "Abbrev", Kind.FLAG, 1, true, false),
        /** Whether numerical labels are drawn upright. */
        LABELUP("labelup", "LabelUp", Kind.FLAG, 0, true, false),
        /** Whether the axis has numerical labels. */
        NUMLAB("numlab", "NumLab", Kind.FLAG, 1, true, false),
        /** Whether the axis has a descriptive label. */
        TEXTLAB("textlab", "TextLab", Kind.FLAG, 1, true, true),
        /** Whether the descriptive label includes the units. */
        LABELUNITS("labelunits", "LabelUnits", Kind.FLAG, 1, true, true),
        /** Whether the axis is mapped logarithmically; C keeps the integer a dump gives. */
        LOGPLOT("logplot", "LogPlot", Kind.FLAG, 0, true, false),
        /** Whether ticks are spaced logarithmically. */
        LOGTICKS("logticks", "LogTicks", Kind.FLAG, 0, true, true),
        /** Whether numerical labels are in the form 10^x. */
        LOGLABEL("loglabel", "LogLabel", Kind.FLAG, 0, true, true),
        /** Where interior numerical labels are put. */
        LABELAT("labelat", "LabelAt", Kind.DOUBLE, AstObject.AST__BAD, false, true),
        /** The tick mark origin. */
        CENTRE("centre", "Centre", Kind.DOUBLE, AstObject.AST__BAD, false, true),
        /** The gap between major tick marks. */
        GAP("gap", "Gap", Kind.DOUBLE, AstObject.AST__BAD, true, true),
        /** The ratio between major tick marks of a logarithmic axis. */
        LOGGAP("loggap", "LogGap", Kind.DOUBLE, AstObject.AST__BAD, true, true),
        /** The gap between numerical labels and the axis. */
        NUMLABGAP("numlabgap", "NumLabGap", Kind.DOUBLE, 0.01, true, false),
        /** The gap between the descriptive label and the axis. */
        TEXTLABGAP("textlabgap", "TextLabGap", Kind.DOUBLE, 0.01, true, false),
        /** The length of major tick marks. */
        MAJTICKLEN("majticklen", "MajTickLen", Kind.DOUBLE, 0.015, true, true),
        /** The length of minor tick marks. */
        MINTICKLEN("minticklen", "MinTickLen", Kind.DOUBLE, 0.007, true, false),
        /** The number of divisions between major tick marks. */
        MINTICK("mintick", "MinTick", Kind.INT, 1, true, true),
        /** The edge the axis is labelled on: 0 left, 1 top, 2 right, 3 bottom. */
        EDGE("edge", "Edge", Kind.NAME, 3, false, true);

        /** The name in lower case, as attribute names are normalised. */
        final String lower;

        /** The name as C spells it in messages. */
        final String cName;

        /** How the value is read and written. */
        final Kind kind;

        /** The value when not set, if it does not depend on anything else. */
        final double dflt;

        /**
         * Whether the name may be given without an axis index: a setting or clear then applies to
         * every axis, and a get or test to the first.
         */
        final boolean unindexed;

        /** Whether reading it when it is not set reads what a grid records (C's {@code GetUsed*}). */
        final boolean used;

        AxisAttr(String lower, String cName, Kind kind, double dflt, boolean unindexed, boolean used) {
            this.lower = lower;
            this.cName = cName;
            this.kind = kind;
            this.dflt = dflt;
            this.unindexed = unindexed;
            this.used = used;
        }
    }

    /** The style attributes of a graphical element. */
    enum StyleAttr {
        /** Line style. */
        STYLE("style", "Style", "Style", false, "line style"),
        /** Character font. */
        FONT("font", "Font", "Font", false, "character font"),
        /** Colour index. */
        COLOUR("colour", "Colour", "Col", false, "colour index"),
        /** Line width. */
        WIDTH("width", "Width", "Width", true, "line width"),
        /** Character or marker size. */
        SIZE("size", "Size", "Size", true, "character size");

        /** The name in lower case. */
        final String lower;

        /** The name as C spells it in messages. */
        final String cName;

        /** The key of a dump, which a number follows. */
        final String key;

        /** Whether the value is floating-point rather than an integer. */
        final boolean real;

        /** The words that finish the comment of a dump item. */
        final String comment;

        StyleAttr(String lower, String cName, String key, boolean real, String comment) {
            this.lower = lower;
            this.cName = cName;
            this.key = key;
            this.real = real;
            this.comment = comment;
        }
    }

    /** The number of axes the per-axis arrays hold. */
    static final int NAX = 3;

    /** The values of the Plot-wide attributes that are set. */
    private final Map<Scalar, Double> scalar = new EnumMap<>(Scalar.class);

    /** For each per-axis attribute, the value on each axis, null where it is not set. */
    private final Map<AxisAttr, Double[]> axis = new EnumMap<>(AxisAttr.class);

    /** For each style attribute, the value of each single element, null where it is not set. */
    private final Map<StyleAttr, Double[]> style = new EnumMap<>(StyleAttr.class);

    PlotAttrs() {
        for (AxisAttr a : AxisAttr.values()) {
            axis.put(a, new Double[NAX]);
        }
        for (StyleAttr a : StyleAttr.values()) {
            style.put(a, new Double[PlotElement.NPID]);
        }
    }

    /** The stored value of a Plot-wide attribute, or its fixed default if it is not set. */
    double get(Scalar a) {
        Double v = scalar.get(a);
        return v != null ? v : a.dflt;
    }

    boolean test(Scalar a) {
        return scalar.containsKey(a);
    }

    void set(Scalar a, double value) {
        scalar.put(a, value);
    }

    void clear(Scalar a) {
        scalar.remove(a);
    }

    /** The stored value of a per-axis attribute (axis from 0), or its fixed default if it is not set. */
    double get(AxisAttr a, int ax) {
        Double v = axis.get(a)[ax];
        return v != null ? v : a.dflt;
    }

    boolean test(AxisAttr a, int ax) {
        return axis.get(a)[ax] != null;
    }

    void set(AxisAttr a, int ax, double value) {
        axis.get(a)[ax] = value;
    }

    void clear(AxisAttr a, int ax) {
        axis.get(a)[ax] = null;
    }

    /** The stored value of a style attribute of single element {@code id}, or null if it is not set. */
    Double get(StyleAttr a, int id) {
        return style.get(a)[id];
    }

    boolean test(StyleAttr a, int id) {
        return style.get(a)[id] != null;
    }

    void set(StyleAttr a, int id, double value) {
        style.get(a)[id] = value;
    }

    void clear(StyleAttr a, int id) {
        style.get(a)[id] = null;
    }

    /** A copy of these attributes. */
    PlotAttrs copy() {
        PlotAttrs c = new PlotAttrs();
        c.scalar.putAll(scalar);
        for (AxisAttr a : AxisAttr.values()) {
            System.arraycopy(axis.get(a), 0, c.axis.get(a), 0, NAX);
        }
        for (StyleAttr a : StyleAttr.values()) {
            System.arraycopy(style.get(a), 0, c.style.get(a), 0, PlotElement.NPID);
        }
        return c;
    }
}
