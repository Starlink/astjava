package uk.ac.starlink.ast;

/**
 * The getters that read one property of a mapping of an ASDF document, each with what to do when the
 * property is absent: give a default, or report that it was not found.
 *
 * <p>A property of the wrong type is reported by the KeyMap that holds it, and one of the wrong class
 * by the getter.
 */
// C: yamlchan.c Get0A, Get0C, Get0D, Get0I, Get1A, Get1C, Get1D and Get1I.
final class YamlAsdfGet {

    private YamlAsdfGet() {}

    /** The mapping held as the property {@code name} of {@code km}, or null if there is none. */
    // C: astMapGet0A.
    static KeyMap mapGet0A(KeyMap km, String name) {
        return keyMap(km.mapGet0A(name));
    }

    /** {@code obj} as the KeyMap that every Object in the tree of a document is. */
    private static KeyMap keyMap(AstObject obj) {
        if (obj == null || obj instanceof KeyMap) {
            return (KeyMap) obj;
        } else {
            throw Ast.err(AstException.AST__INTER, "YamlChan: the tree of a document holds a " + obj.astClass() + ".");
        }
    }

    private static String notFoundText(String name, String cls) {
        return "Failed to find property '" + name + "' in a '" + cls + "'.";
    }

    /** The error for the absent property {@code name} of {@code km}. */
    static AstException notFound(KeyMap km, String name) {
        return YamlAsdfClass.error(km, AstException.AST__BYAML, cls -> notFoundText(name, cls));
    }

    /** The error C gives when {@code e} left a property that is required without a value. */
    private static AstException notFoundAfter(AstException e, String name) {
        return Ast.reportAfter(
                e, AstException.AST__BYAML, "astRead(YamlChan): " + notFoundText(name, YamlAsdfClass.NULL_TEXT));
    }

    /**
     * The mapping held as the property {@code name} of {@code km}, which must be of the class {@code
     * cls} if that is not null; null if there is none and {@code usedef} is true.
     */
    // C: yamlchan.c Get0A, whose default is NULL wherever a read calls it.
    static KeyMap get0A(KeyMap km, String name, boolean usedef, String cls) {
        KeyMap result = mapGet0A(km, name);
        if (result == null) {
            if (usedef) {
                return null;
            }
            throw notFound(km, name);
        }
        if (cls != null && !YamlAsdfClass.isA(result, cls)) {
            throw wrongClass(km, name, result, cls);
        }
        return result;
    }

    /** The error for the property {@code name} of {@code km}, {@code value}, which is not of the class {@code cls}. */
    // C asks for the class of km and then for that of the value, and an error in finding either leaves
    // both, and what comes after, a null string.
    private static AstException wrongClass(KeyMap km, String name, KeyMap value, String cls) {
        String in = "";
        String found = YamlAsdfClass.NULL_TEXT;
        AstException failed = null;
        try {
            in = YamlAsdfClass.of(km);
            found = YamlAsdfClass.of(value);
        } catch (AstException e) {
            failed = e;
        }
        String text = "astRead(YamlChan): Property '" + name + "'"
                + (FitsCard.chrLen(in) > 0 ? " in a '" + in + "'" : "") + " has class '" + found
                + "' which is not of the required class '" + cls + "'.";
        return failed == null
                ? Ast.err(AstException.AST__BYAML, text)
                : Ast.reportAfter(failed, AstException.AST__BYAML, text);
    }

    /** The string held as the property {@code name} of {@code km}, or {@code def}. */
    // C: yamlchan.c Get0C, whose error for an absent property does not depend on the status.
    static String get0C(KeyMap km, String name, boolean usedef, String def) {
        String value;
        try {
            value = km.mapGet0C(name);
        } catch (AstException e) {
            throw usedef ? e : notFoundAfter(e, name);
        }
        if (value != null) {
            return value;
        }
        if (usedef) {
            return def;
        }
        throw notFound(km, name);
    }

    /** The number held as the property {@code name} of {@code km}, a number or a quantity, or {@code def}. */
    // C: yamlchan.c Get0D.
    static double get0D(KeyMap km, String name, boolean usedef, double def) {
        if (km.mapType(name) == KeyMap.AST__OBJECTTYPE) {
            return YamlAsdfValues.getQuantity(km, name, null, usedef, def);
        }
        Double value;
        try {
            value = km.mapGet0D(name);
        } catch (AstException e) {
            throw usedef ? e : notFoundAfter(e, name);
        }
        if (value != null) {
            return value;
        }
        if (usedef) {
            return def;
        }
        throw notFound(km, name);
    }

    /** The integer held as the property {@code name} of {@code km}, or {@code def}. */
    // C: yamlchan.c Get0I.
    static int get0I(KeyMap km, String name, boolean usedef, int def) {
        Integer value = km.mapGet0I(name);
        if (value != null) {
            return value;
        }
        if (usedef) {
            return def;
        }
        throw notFound(km, name);
    }

    /**
     * Checks a vector of {@code n} values, or -1 if the property is absent, and gives whether there is
     * one.
     */
    // C's message gives the two lengths the wrong way round.
    private static boolean found(KeyMap km, String name, boolean usedef, int mxval, int n) {
        if (n < 0) {
            if (usedef) {
                return false;
            }
            throw notFound(km, name);
        }
        if (mxval < 0 && n != -mxval) {
            throw YamlAsdfClass.error(
                    km,
                    AstException.AST__BYAML,
                    cls -> "Property '" + name + "' in a '" + cls + "' has wrong length (is " + -mxval + ", should be "
                            + n + ").");
        }
        return true;
    }

    /**
     * The first {@code mxval} of the mappings held as the property {@code name} of {@code km}, or null
     * if there is none and {@code usedef} is true. A negative {@code mxval} asks for exactly that many.
     */
    // C: yamlchan.c Get1A.
    static KeyMap[] get1A(KeyMap km, String name, boolean usedef, int mxval) {
        AstObject[] all = km.mapGet1A(name);
        KeyMap[] values = new KeyMap[all == null ? 0 : Math.min(all.length, Math.abs(mxval))];
        for (int i = 0; i < values.length; i++) {
            values[i] = keyMap(all[i]);
        }
        return found(km, name, usedef, mxval, all == null ? -1 : values.length) ? values : null;
    }

    /** {@link #get1A} for strings, where strings of no characters count as absent. */
    // C: yamlchan.c Get1C.
    static String[] get1C(KeyMap km, String name, boolean usedef, int mxval) {
        String[] values = km.mapLenC(name) == 0 ? null : km.mapGet1CMax(name, Math.abs(mxval));
        return found(km, name, usedef, mxval, values == null ? -1 : values.length) ? values : null;
    }

    /** {@link #get1A} for numbers. */
    // C: yamlchan.c Get1D.
    static double[] get1D(KeyMap km, String name, boolean usedef, int mxval) {
        double[] values = km.mapGet1D(name, Math.abs(mxval));
        return found(km, name, usedef, mxval, values == null ? -1 : values.length) ? values : null;
    }

    /** {@link #get1A} for integers. */
    // C: yamlchan.c Get1I.
    static int[] get1I(KeyMap km, String name, boolean usedef, int mxval) {
        int[] values = km.mapGet1I(name, Math.abs(mxval));
        return found(km, name, usedef, mxval, values == null ? -1 : values.length) ? values : null;
    }
}
