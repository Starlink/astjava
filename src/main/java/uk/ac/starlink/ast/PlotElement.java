package uk.ac.starlink.ast;

/**
 * A kind of graphics a Plot draws, whose style attributes (Style, Font, Colour, Width and Size)
 * can be set on its own, and the groups of such elements.
 *
 * <p>The constants up to {@link #GRID3} are single elements, numbered as C's graphical item
 * identifiers are; the last five name the group of an element's members on the axes the Plot has.
 * Setting or clearing a group sets or clears each member, a group is set when every member is, and
 * a group's value is that of its first member that is set, else its first member's.
 *
 * <p>Ported from Rust {@code plot/elements.rs} and C {@code plot.c} ({@code IdFind}, {@code
 * GrfItem}).
 */
enum PlotElement {
    /** The border round the regions of valid coordinates. */
    BORDER(0, "Border", "Border", -1),
    /** Curves drawn by the curve-drawing methods. */
    CURVES(1, "Curves", "Curve", -1),
    /** The title of a grid. */
    TITLE(2, "Title", "Title", -1),
    /** Markers. */
    MARKERS(3, "Markers", "Markers", -1),
    /** Text strings drawn by the text-drawing method. */
    STRINGS(4, "Strings", "Text string", -1),
    /** The curve through the tick marks of axis 1. */
    AXIS1(5, "Axis1", "Axis 1", 0),
    /** The curve through the tick marks of axis 2. */
    AXIS2(6, "Axis2", "Axis 2", 1),
    /** The curve through the tick marks of axis 3. */
    AXIS3(7, "Axis3", "Axis 3", 2),
    /** The numerical labels of axis 1. */
    NUMLAB1(8, "NumLab1", "Axis 1 numerical labels", 0),
    /** The numerical labels of axis 2. */
    NUMLAB2(9, "NumLab2", "Axis 2 numerical labels", 1),
    /** The numerical labels of axis 3. */
    NUMLAB3(10, "NumLab3", "Axis 3 numerical labels", 2),
    /** The descriptive label of axis 1. */
    TEXTLAB1(11, "TextLab1", "Axis 1 textual label", 0),
    /** The descriptive label of axis 2. */
    TEXTLAB2(12, "TextLab2", "Axis 2 textual label", 1),
    /** The descriptive label of axis 3. */
    TEXTLAB3(13, "TextLab3", "Axis 3 textual label", 2),
    /** The tick marks of axis 1. */
    TICKS1(14, "Ticks1", "Axis 1 tick marks", 0),
    /** The tick marks of axis 2. */
    TICKS2(15, "Ticks2", "Axis 2 tick marks", 1),
    /** The tick marks of axis 3. */
    TICKS3(16, "Ticks3", "Axis 3 tick marks", 2),
    /** The grid lines of constant axis 1 value. */
    GRID1(17, "Grid1", "Axis 1 gridline", 0),
    /** The grid lines of constant axis 2 value. */
    GRID2(18, "Grid2", "Axis 2 gridline", 1),
    /** The grid lines of constant axis 3 value. */
    GRID3(19, "Grid3", "Axis 3 gridline", 2),
    /** {@link #AXIS1} to {@link #AXIS3}. */
    AXES(20, "Axes", null, -1),
    /** {@link #NUMLAB1} to {@link #NUMLAB3}. */
    NUMLAB(21, "NumLab", null, -1),
    /** {@link #TEXTLAB1} to {@link #TEXTLAB3}. */
    TEXTLAB(22, "TextLab", null, -1),
    /** {@link #GRID1} to {@link #GRID3}. */
    GRID(23, "Grid", null, -1),
    /** {@link #TICKS1} to {@link #TICKS3}. */
    TICKS(24, "Ticks", null, -1);

    /** The number of single elements, which come first (C's {@code AST__NPID}). */
    static final int NPID = 20;

    /**
     * The element names as C spells them in attribute names such as {@code Colour(Grid1)}, in
     * order, separated by spaces (C's {@code GrfLabels}).
     */
    static final String LABELS = "Border Curves Title Markers Strings Axis1 Axis2 Axis3 NumLab1 NumLab2 NumLab3"
            + " TextLab1 TextLab2 TextLab3 Ticks1 Ticks2 Ticks3 Grid1 Grid2 Grid3 Axes NumLab TextLab Grid Ticks";

    private static final PlotElement[] VALUES = values();

    private final int number;

    private final String attrName;

    private final String description;

    private final int axisNo;

    PlotElement(int index, String label, String item, int axis) {
        this.number = index;
        this.attrName = label;
        this.description = item;
        this.axisNo = axis;
    }

    /** The element with number {@code index} in {@link #LABELS}. */
    static PlotElement at(int index) {
        return VALUES[index];
    }

    /** The element's number, as C numbers its graphical items. */
    int index() {
        return number;
    }

    /** The element's name, as C spells it in attribute names. */
    String label() {
        return attrName;
    }

    /**
     * The description C gives a single element in error messages and saved Plots (C's {@code
     * GrfItem}).
     */
    String item() {
        return description;
    }

    /** The axis a single element belongs to, numbered from 0, or -1 if it belongs to none. */
    int axis() {
        return axisNo;
    }

    /**
     * The numbers of the single elements this element stands for in a Plot with {@code nax} axes:
     * itself, or a group's members on axes 1 to {@code nax} (C's {@code IdFind}).
     */
    int[] members(int nax) {
        PlotElement first;
        switch (this) {
            case AXES:
                first = AXIS1;
                break;
            case NUMLAB:
                first = NUMLAB1;
                break;
            case TEXTLAB:
                first = TEXTLAB1;
                break;
            case GRID:
                first = GRID1;
                break;
            case TICKS:
                first = TICKS1;
                break;
            default:
                return new int[] {number};
        }
        int n = Math.min(nax, 3);
        int[] out = new int[n];
        for (int k = 0; k < n; k++) {
            out[k] = first.number + k;
        }
        return out;
    }
}
