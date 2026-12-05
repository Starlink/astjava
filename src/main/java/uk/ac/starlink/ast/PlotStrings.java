package uk.ac.starlink.ast;

import uk.ac.starlink.ast.PlotAttrs.AxisAttr;
import uk.ac.starlink.ast.PlotAttrs.Kind;
import uk.ac.starlink.ast.PlotAttrs.Scalar;
import uk.ac.starlink.ast.PlotAttrs.StyleAttr;

/**
 * The attributes of a Plot read, set, tested and cleared by name, as C's {@code GetAttrib}, {@code
 * SetAttrib}, {@code TestAttrib} and {@code ClearAttrib} (plot.c) do. Each method deals with the
 * names of the Plot class only and tells its caller when a name is not one of them, so that the
 * caller passes it on to the FrameSet class.
 *
 * <p>A per-axis attribute given without an index is set or cleared on every axis and read or
 * tested on the first. A per-element attribute names its element by any unambiguous abbreviation
 * ({@code Colour(Axes)}), and a group of elements ({@code Axes}) sets each member; without an
 * element it is set on every single element, and read from the border (Style, Width) or the axis
 * labels (Font, Colour, Size).
 *
 * <p>Ported from Rust {@code attributes/plot.rs}.
 */
final class PlotStrings {

    /** The result of a test of a name that is not a Plot attribute. */
    static final int NOT_PLOT = -1;

    /** The names of the single edges, in the order {@code SetAttrib} lists them. */
    private static final String EDGE_NAMES = "left right top bottom";

    /** C's codes for the edges named in {@link #EDGE_NAMES}: left 0, right 2, top 1, bottom 3. */
    private static final int[] EDGE_CODES = {0, 2, 1, 3};

    /** The edge names in the order of C's codes, which a dump and a get write. */
    private static final String[] EDGE_OF_CODE = {"left", "top", "right", "bottom"};

    private static final String[] LABELLINGS = {"exterior", "interior"};

    private static final String[] TEXT_GAP_TYPES = {"box", "plot"};

    private PlotStrings() {}

    // ------------------------------------------------------------------
    // Reading names
    // ------------------------------------------------------------------

    /** The length of {@code s} without trailing white space, as C's {@code astChrLen}. */
    private static int chrLen(String s) {
        int n = s.length();
        while (n > 0 && CScan.isCSpace(s.charAt(n - 1))) {
            n--;
        }
        return n;
    }

    /**
     * C's {@code Ustrncmp( a, b, n ) == 0} in plot.c: the first {@code n} characters of {@code a}
     * and {@code b} agree, ignoring case, where a string that ends before {@code n} agrees only
     * with another that ends at the same place.
     */
    private static boolean ustrnEq(String a, String b, int n) {
        for (int i = 0; i < n; i++) {
            boolean ea = i >= a.length();
            boolean eb = i >= b.length();
            if (ea && eb) {
                return true;
            }
            if (ea || eb || CScan.toLower(a.charAt(i)) != CScan.toLower(b.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * C's {@code FullForm} (plot.c): the index in the space-separated {@code list} of the option
     * that {@code test} names, by a unique abbreviation or in full.
     *
     * @param text the setting or name, for the message
     * @param method the method named in the message
     * @param cls the class named in the message
     * @throws AstException with status {@code AST__OPT} if {@code test} names none or several
     */
    static int fullForm(String list, String test, String text, String method, String cls) {
        int len = chrLen(test);
        int found = -1;
        int nmatch = 0;
        int i = 0;
        for (String option : list.split(" ", -1)) {
            if (option.isEmpty()) {
                continue;
            }
            if (ustrnEq(test, option, len)) {
                found = i;
                if (chrLen(option) == len) {
                    nmatch = 1;
                    break;
                }
                nmatch++;
            }
            i++;
        }
        if (nmatch == 1 && found >= 0) {
            return found;
        }
        String shownTest = test.substring(0, len);
        String shownText = text.substring(0, chrLen(text));
        throw Ast.err(
                AstException.AST__OPT,
                method + "(" + cls + "): Option '" + shownTest + "' is "
                        + (nmatch == 0 || found < 0 ? "unknown" : "ambiguous") + " in '" + shownText + "'.");
    }

    /**
     * The value from its first character that is not white space, if it is one word with white
     * space around it, as C's {@code "%n%*s %n"} reads all of it; otherwise null.
     */
    private static String wordFrom(String value) {
        if (Frame.oneWord(value) == null) {
            return null;
        }
        int i = 0;
        while (CScan.isCSpace(value.charAt(i))) {
            i++;
        }
        return value.substring(i);
    }

    /** The edge's name for a recorded code, {@code <bad>} for a code that is no edge. */
    private static String usedEdgeName(int code) {
        return code >= 0 && code < EDGE_OF_CODE.length ? EDGE_OF_CODE[code] : "<bad>";
    }

    private static String fmtInt(double v) {
        return Integer.toString((int) v);
    }

    private static String fmtDouble(double v) {
        return CFormat.format("%.17g", v);
    }

    private static String flag(double v) {
        return v != 0 ? "1" : "0";
    }

    /** The style attribute a name is, or null. */
    private static StyleAttr styleOf(String name) {
        switch (name) {
            case "style":
                return StyleAttr.STYLE;
            case "font":
                return StyleAttr.FONT;
            case "colour":
            case "color":
                return StyleAttr.COLOUR;
            case "width":
                return StyleAttr.WIDTH;
            case "size":
                return StyleAttr.SIZE;
            default:
                return null;
        }
    }

    /**
     * The name as C quotes it in the error for an unknown element in a setting: Colour and Color
     * as given.
     */
    private static String quotedName(String name) {
        return "color".equals(name) ? "Color" : styleOf(name).cName;
    }

    /**
     * The element label of a name {@code attr(label)}, as C's {@code "attr(%20[^()])"} reads it
     * when it reads all of the name: one to 20 characters other than parentheses.
     */
    private static String elementLabel(String full, String attrName) {
        int n = attrName.length();
        if (full.length() < n + 3
                || !full.startsWith(attrName)
                || full.charAt(n) != '('
                || full.charAt(full.length() - 1) != ')') {
            return null;
        }
        String label = full.substring(n + 1, full.length() - 1);
        if (label.length() > 20 || label.indexOf('(') >= 0 || label.indexOf(')') >= 0) {
            return null;
        }
        return label;
    }

    /** The element a label names, by {@link #fullForm} over C's element names. */
    private static PlotElement element(String label, String text, String method, String cls) {
        return PlotElement.at(fullForm(PlotElement.LABELS, label, text, method, cls));
    }

    /** A name that is a per-axis attribute: which one, the axis, and whether it was given without an index. */
    private static final class AxisMatch {
        final AxisAttr attr;

        final int axis;

        final boolean bare;

        AxisMatch(AxisAttr attr, int axis, boolean bare) {
            this.attr = attr;
            this.axis = axis;
            this.bare = bare;
        }
    }

    /**
     * The per-axis attribute {@code name} is, other than {@code skip}: the bare name of an attribute
     * that may be given without an axis index (the first axis), or the name with an index in
     * parentheses; null if it is none.
     */
    private static AxisMatch matchAxis(String name, AxisAttr skip) {
        for (AxisAttr a : AxisAttr.values()) {
            if (a != skip) {
                boolean bare = a.unindexed && a.lower.equals(name);
                if (bare) {
                    return new AxisMatch(a, 1, true);
                }
                Integer axis = Frame.axisArg(name, a.lower);
                if (axis != null) {
                    return new AxisMatch(a, axis, false);
                }
            }
        }
        return null;
    }

    /** Whether {@code name} is the bare name of a Plot-wide attribute. */
    private static Scalar scalarOf(String name) {
        for (Scalar s : Scalar.values()) {
            if (s.lower.equals(name)) {
                return s;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Get
    // ------------------------------------------------------------------

    /**
     * The value of a used-value attribute that is not set, as a grid records it.
     *
     * @param i the axis, from 0
     */
    private static double usedValue(PlotUsed u, AxisAttr a, int i) {
        switch (a) {
            case TEXTLAB:
                return u.textLab[i];
            case LABELUNITS:
                return u.labelUnits[i];
            case LOGTICKS:
                return u.logTicks[i];
            case LOGLABEL:
                return u.logLabel[i];
            case MINTICK:
                return u.minTick[i];
            case LABELAT:
                return u.labelAt[i];
            case CENTRE:
                return u.centre[i];
            case GAP:
                return u.gap[i];
            case LOGGAP:
                return u.logGap[i];
            case MAJTICKLEN:
                return u.majTickLen[i];
            case EDGE:
                return u.edge[i];
            default:
                throw Ast.err(AstException.AST__INTER, "astGet: " + a.cName + " is not recorded by a grid.");
        }
    }

    /** A value that is set, as text. */
    private static String format(AxisAttr a, double v) {
        switch (a.kind) {
            case FLAG:
                return flag(v);
            case INT:
                return fmtInt(v);
            case DOUBLE:
                return fmtDouble(v);
            case NAME:
                return EDGE_OF_CODE[(int) v];
            default:
                throw Ast.err(AstException.AST__INTER, "astGet: unexpected kind " + a.kind + ".");
        }
    }

    /** A value a grid recorded, as text. */
    private static String formatUsed(AxisAttr a, double v) {
        switch (a.kind) {
            case FLAG:
            case INT:
                return fmtInt(v);
            case DOUBLE:
                return fmtDouble(v);
            case NAME:
                return usedEdgeName((int) v);
            default:
                throw Ast.err(AstException.AST__INTER, "astGet: unexpected kind " + a.kind + ".");
        }
    }

    /** The axis index C's {@code GetUsed*} functions accept, numbered from 1. */
    private static int usedAxisIndex(Plot p, int axis, String name) {
        int nin = Math.min(p.getNin(), PlotAttrs.NAX);
        if (axis < 1 || axis > nin) {
            throw Ast.err(
                    AstException.AST__AXIIN,
                    "astGetUsed" + name + "(" + p.astClass() + "): Index (" + axis + ") is invalid for attribute "
                            + name + " - it should be in the range 1 to " + nin + ".");
        }
        return axis;
    }

    /**
     * C's {@code GetAttrib} (plot.c) for the Plot's own attributes.
     *
     * @return the value, or null if {@code name} is not one of them
     */
    static String get(Plot p, String name) {
        Scalar s = scalarOf(name);
        if (s != null) {
            return getScalar(p, s);
        }
        AxisMatch m = matchAxis(name, null);
        if (m != null) {
            AxisAttr a = m.attr;
            if (a.used) {
                int ax = usedAxisIndex(p, m.axis, a.cName);
                if (p.testAxisValue(a, ax)) {
                    return format(a, p.axisValue(a, ax));
                }
                return formatUsed(a, usedValue(p.usedValues(), a, ax - 1));
            }
            return format(a, p.axisValue(a, m.axis));
        }
        StyleAttr sa = styleOf(name);
        if (sa != null) {
            return formatStyle(sa, p.styleValue(sa, defaultElement(sa)));
        }
        int open = name.indexOf('(');
        if (open > 0) {
            sa = styleOf(name.substring(0, open));
            if (sa != null) {
                String label = elementLabel(name, name.substring(0, open));
                if (label != null) {
                    return formatStyle(sa, p.styleValue(sa, element(label, name, "astGet", p.astClass())));
                }
            }
        }
        return null;
    }

    private static String getScalar(Plot p, Scalar s) {
        switch (s) {
            case GRID:
                return p.testScalar(s) ? flag(p.scalar(s)) : fmtInt(p.usedValues().grid);
            case BORDER:
                return p.testScalar(s) ? flag(p.scalar(s)) : fmtInt(p.usedValues().border);
            case LABELLING:
                if (p.testScalar(s)) {
                    return LABELLINGS[(int) p.scalar(s)];
                }
                // C reads any recorded value but 0 as interior.
                return p.usedValues().labelling != 0 ? LABELLINGS[1] : LABELLINGS[0];
            case TEXTGAPTYPE:
                return TEXT_GAP_TYPES[(int) p.scalar(s)];
            default:
                switch (s.kind) {
                    case FLAG:
                        return flag(p.scalar(s));
                    case INT:
                        return fmtInt(p.scalar(s));
                    case DOUBLE:
                        return fmtDouble(p.scalar(s));
                    default:
                        throw Ast.err(AstException.AST__INTER, "astGet: unexpected kind " + s.kind + ".");
                }
        }
    }

    private static String formatStyle(StyleAttr a, double v) {
        return a.real ? fmtDouble(v) : fmtInt(v);
    }

    /** The element an attribute given without an element is read from. */
    private static PlotElement defaultElement(StyleAttr a) {
        return a == StyleAttr.STYLE || a == StyleAttr.WIDTH ? PlotElement.BORDER : PlotElement.TEXTLAB;
    }

    // ------------------------------------------------------------------
    // Set
    // ------------------------------------------------------------------

    /**
     * C's {@code SetAttrib} (plot.c) for the Plot's own attributes.
     *
     * @return whether {@code attrib} is one of them with a value they can read
     */
    static boolean set(Plot p, String attrib, String value) {
        Scalar s = scalarOf(attrib);
        if (s != null && s.kind != Kind.NAME) {
            Double v = readScalar(s, value);
            if (v == null) {
                return false;
            }
            p.setScalar(s, v);
            return true;
        }
        AxisMatch m = matchAxis(attrib, AxisAttr.EDGE);
        if (m != null) {
            AxisAttr a = m.attr;
            Double v = a.kind == Kind.DOUBLE ? CScan.scanDouble(value) : intOrNull(CScan.scanInt(value));
            if (v == null) {
                return false;
            }
            if (m.bare) {
                for (int ax = 1; ax <= p.getNin(); ax++) {
                    p.setAxisValue(a, ax, v);
                }
            } else {
                p.setAxisValue(a, m.axis, v);
            }
            return true;
        }
        Integer edgeAxis = Frame.axisArg(attrib, "edge");
        if (edgeAxis != null) {
            String word = wordFrom(value);
            if (word == null) {
                return false;
            }
            int which = fullForm(EDGE_NAMES, word, attrib + "=" + value, "astSet", p.astClass());
            p.setAxisValue(AxisAttr.EDGE, edgeAxis, EDGE_CODES[which]);
            return true;
        }
        return setStyle(p, attrib, value);
    }

    private static Double intOrNull(Integer i) {
        return i == null ? null : Double.valueOf(i);
    }

    private static Double readScalar(Scalar s, String value) {
        switch (s.kind) {
            case DOUBLE:
                return CScan.scanDouble(value);
            case FLAG:
            case INT:
                return intOrNull(CScan.scanInt(value));
            default:
                throw Ast.err(AstException.AST__INTER, "astSet: unexpected kind " + s.kind + ".");
        }
    }

    private static boolean setStyle(Plot p, String attrib, String value) {
        String setting = attrib + "=" + value;
        for (String name : new String[] {"style", "font", "colour", "color", "width", "size"}) {
            StyleAttr a = styleOf(name);
            if (name.equals(attrib)) {
                Double v = a.real ? CScan.scanDouble(value) : intOrNull(CScan.scanInt(value));
                if (v == null) {
                    return false;
                }
                for (int id = 0; id < PlotElement.NPID; id++) {
                    p.setStyle(a, PlotElement.at(id), v);
                }
                return true;
            }
            String label = elementLabel(attrib, name);
            if (label != null) {
                Double v = a.real ? CScan.scanDouble(value) : intOrNull(CScan.scanInt(value));
                if (v == null) {
                    return false;
                }
                p.setStyle(a, element(label, quotedName(name), "astSet", p.astClass()), v);
                return true;
            }
        }
        String word = wordFrom(value);
        if (word == null) {
            return false;
        }
        if ("labelling".equals(attrib)) {
            p.setScalar(Scalar.LABELLING, fullForm("exterior interior", word, setting, "astSet", p.astClass()));
            return true;
        }
        if ("textgaptype".equals(attrib)) {
            p.setScalar(Scalar.TEXTGAPTYPE, fullForm("box plot", word, setting, "astSet", p.astClass()));
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------
    // Test
    // ------------------------------------------------------------------

    /**
     * C's {@code TestAttrib} (plot.c) for the Plot's own attributes. C has no arm for Centre, which
     * goes on to the FrameSet class.
     *
     * @return 1 or 0 for whether the attribute is set, or {@link #NOT_PLOT}
     */
    static int test(Plot p, String name) {
        Scalar s = scalarOf(name);
        if (s != null) {
            return p.testScalar(s) ? 1 : 0;
        }
        AxisMatch m = matchAxis(name, AxisAttr.CENTRE);
        if (m != null) {
            return p.testAxisValue(m.attr, m.axis) ? 1 : 0;
        }
        StyleAttr sa = styleOf(name);
        if (sa != null) {
            return p.testStyle(sa, defaultElement(sa)) ? 1 : 0;
        }
        int open = name.indexOf('(');
        if (open > 0) {
            sa = styleOf(name.substring(0, open));
            if (sa != null) {
                String label = elementLabel(name, name.substring(0, open));
                if (label != null) {
                    return p.testStyle(sa, element(label, name, "astTest", p.astClass())) ? 1 : 0;
                }
            }
        }
        return NOT_PLOT;
    }

    // ------------------------------------------------------------------
    // Clear
    // ------------------------------------------------------------------

    /**
     * C's {@code ClearAttrib} (plot.c) for the Plot's own attributes.
     *
     * @return whether {@code name} is one of them
     */
    static boolean clear(Plot p, String name) {
        Scalar s = scalarOf(name);
        if (s != null) {
            p.clearScalar(s);
            return true;
        }
        AxisMatch m = matchAxis(name, null);
        if (m != null) {
            if (m.bare) {
                for (int ax = 1; ax <= p.getNin(); ax++) {
                    p.clearAxisValue(m.attr, ax);
                }
            } else {
                p.clearAxisValue(m.attr, m.axis);
            }
            return true;
        }
        StyleAttr sa = styleOf(name);
        if (sa != null) {
            for (int id = 0; id < PlotElement.NPID; id++) {
                p.clearStyle(sa, PlotElement.at(id));
            }
            return true;
        }
        int open = name.indexOf('(');
        if (open > 0) {
            sa = styleOf(name.substring(0, open));
            if (sa != null) {
                String label = elementLabel(name, name.substring(0, open));
                if (label != null) {
                    p.clearStyle(sa, element(label, name, "astClear", p.astClass()));
                    return true;
                }
            }
        }
        return false;
    }
}
