package uk.ac.starlink.ast;

/**
 * The attributes of a Plot3D read, set, tested and cleared by name, as C's {@code GetAttrib}, {@code
 * SetAttrib}, {@code TestAttrib} and {@code ClearAttrib} (plot3d.c) do. Each method deals with the
 * names of the Plot3D class only and tells its caller when a name is not one of them, so that the
 * caller passes it on to the Plot class.
 *
 * <p>The names are Norm and RootCorner, and any name followed by an underscore and the two letters
 * of a plane, in either order and case, such as {@code Grid_XY} or {@code Colour_ZY(Axes)}: that is
 * the name before the underscore, given to the Plot of that plane alone.
 *
 * <p>Ported from Rust {@code attributes/plot3d.rs}.
 */
final class Plot3DStrings {

    /**
     * The longest name before a plane, and the longest name passed on, in a get, test or clear: the
     * buffers C reads them into hold 49 characters.
     */
    private static final int NAME_MAX = 49;

    /** The most letters read after the underscore. */
    private static final int SPEC_MAX = 9;

    private Plot3DStrings() {}

    /** A name split at the plane it ends with, if it ends with one. */
    private static final class Suffixed {
        /** The plane, numbered as {@link Plot3D#plane} does. */
        final int plane;

        /** The underscore and the letters after it. */
        final String suffix;

        /** The name before the underscore. */
        final String name;

        /** What follows the suffix. */
        final String rest;

        Suffixed(int plane, String suffix, String name, String rest) {
            this.plane = plane;
            this.suffix = suffix;
            this.name = name;
            this.rest = rest;
        }
    }

    /** The plane two letters name, or 0 if they name none. */
    private static int planeOf(String spec) {
        switch (spec) {
            case "xy":
            case "yx":
                return Plot3D.XY;
            case "xz":
            case "zx":
                return Plot3D.XZ;
            case "yz":
            case "zy":
                return Plot3D.YZ;
            default:
                return 0;
        }
    }

    /** The end of the run of characters {@code lo} to {@code hi} in {@code s} from {@code start}, at most {@code max}. */
    private static int runEnd(String s, int start, int max, char lo, char hi) {
        int i = start;
        while (i < s.length() && i - start < max && s.charAt(i) >= lo && s.charAt(i) <= hi) {
            i++;
        }
        return i;
    }

    /**
     * Splits a name as C's {@code "%49[a-z]_%9[xyz]%n"} reads it, with {@code max} for the 49.
     *
     * @return the parts, or null if the name does not end with a plane
     */
    private static Suffixed split(String attrib, int max) {
        int n = runEnd(attrib, 0, max, 'a', 'z');
        if (n == 0 || n >= attrib.length() || attrib.charAt(n) != '_') {
            return null;
        }
        int end = runEnd(attrib, n + 1, SPEC_MAX, 'x', 'z');
        int plane = planeOf(attrib.substring(n + 1, end));
        return plane == 0
                ? null
                : new Suffixed(plane, attrib.substring(n, end), attrib.substring(0, n), attrib.substring(end));
    }

    /** The name a get, test or clear passes on to a Plot, cut as C's buffer cuts it. */
    private static String passedOn(Suffixed s) {
        String name = s.name + s.rest;
        return name.length() > NAME_MAX ? name.substring(0, NAME_MAX) : name;
    }

    /**
     * C's {@code GetAttrib} (plot3d.c) for the Plot3D's own attributes.
     *
     * @return the value, or null if {@code name} is not one of them
     */
    static String get(Plot3D p, String name) {
        Integer axis = Frame.axisArg(name, "norm");
        if (axis != null) {
            return CFormat.format("%.17g", p.getNorm(axis));
        }
        if ("rootcorner".equals(name)) {
            return p.getRootCorner();
        }
        Suffixed s = split(name, NAME_MAX);
        return s == null ? null : p.plane(s.plane).getAttrib(passedOn(s));
    }

    /**
     * C's {@code SetAttrib} (plot3d.c) for the Plot3D's own attributes. The three Plots are left to be
     * brought up to date once all the settings have been made.
     *
     * @return whether {@code attrib} is one of them with a value they can read
     */
    static boolean set(Plot3D p, String attrib, String value) {
        Integer axis = Frame.axisArg(attrib, "norm");
        Double norm = axis == null ? null : CScan.scanDouble(value);
        if (norm != null) {
            p.changeNorm(axis, norm);
            return true;
        }
        if ("rootcorner".equals(attrib)) {
            p.changeRootCorner(value);
            return true;
        }
        Suffixed s = split(attrib, Integer.MAX_VALUE);
        if (s == null) {
            return false;
        }
        // C removes the last underscore and letters in the whole setting, which are those of the value
        // if it holds the same ones.
        int at = value.lastIndexOf(s.suffix);
        if (at >= 0) {
            p.plane(s.plane).setAttrib(attrib, value.substring(0, at) + value.substring(at + s.suffix.length()));
        } else {
            at = attrib.lastIndexOf(s.suffix);
            p.plane(s.plane).setAttrib(attrib.substring(0, at) + attrib.substring(at + s.suffix.length()), value);
        }
        return true;
    }

    /**
     * C's {@code TestAttrib} (plot3d.c) for the Plot3D's own attributes.
     *
     * @return 1 or 0 for whether the attribute is set, or {@link PlotStrings#NOT_PLOT}
     */
    static int test(Plot3D p, String name) {
        if ("norm".equals(name)) {
            return p.testNorm(1) || p.testNorm(2) || p.testNorm(3) ? 1 : 0;
        }
        Integer axis = Frame.axisArg(name, "norm");
        if (axis != null) {
            return p.testNorm(axis) ? 1 : 0;
        }
        if ("rootcorner".equals(name)) {
            return p.testRootCorner() ? 1 : 0;
        }
        Suffixed s = split(name, NAME_MAX);
        if (s == null) {
            return PlotStrings.NOT_PLOT;
        }
        return p.plane(s.plane).testAttrib(passedOn(s)) ? 1 : 0;
    }

    /**
     * C's {@code ClearAttrib} (plot3d.c) for the Plot3D's own attributes.
     *
     * @return whether {@code name} is one of them
     */
    static boolean clear(Plot3D p, String name) {
        Integer axis = Frame.axisArg(name, "norm");
        if ("norm".equals(name)) {
            for (int i = 1; i <= 3; i++) {
                p.clearNorm(i);
            }
        } else if (axis != null) {
            p.clearNorm(axis);
        } else if ("rootcorner".equals(name)) {
            p.clearRootCorner();
        } else {
            Suffixed s = split(name, NAME_MAX);
            if (s == null) {
                return false;
            }
            p.plane(s.plane).clearAttrib(passedOn(s));
        }
        return true;
    }
}
