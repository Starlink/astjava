package uk.ac.starlink.ast;

import java.util.TreeSet;
import uk.ac.starlink.ast.internal.erfa.Eform;
import uk.ac.starlink.ast.internal.erfa.Gc2gd;
import uk.ac.starlink.ast.internal.erfa.Gc2gde;

/**
 * The values of an ASDF document that are more than a number or a string: arrays (an ndarray, or a
 * sequence of sequences), quantities with units, times and positions on the Earth.
 */
// C: yamlchan.c GetQuantity, GetQuantityV, GetSequence, GetTime, ReadEarthLocation, ReadNDArray and
// ReadSequence.
final class YamlAsdfValues {

    /** The greatest number of axes of an array. */
    // C: MXDIM.
    static final int MXDIM = 10;

    private YamlAsdfValues() {}

    /**
     * An array of numbers: its values, the first axis varying fastest, and the length of each axis. A
     * scalar has no axes.
     */
    static final class NdArray {
        final double[] values;
        final int[] dims;

        NdArray(double[] values, int... dims) {
            this.values = values;
            this.dims = dims;
        }
    }

    private static AstException error(int status, String text) {
        return Ast.err(status, "astRead(YamlChan): " + text);
    }

    private static AstException byaml(String text) {
        return error(AstException.AST__BYAML, text);
    }

    /** The mapping held as the property {@code name}, or null if there is none and {@code usedef} is true. */
    private static KeyMap quantity(KeyMap km, String name, boolean usedef) {
        KeyMap quantity = YamlAsdfGet.mapGet0A(km, name);
        if (quantity == null && !usedef) {
            throw YamlAsdfGet.notFound(km, name);
        }
        return quantity;
    }

    /** {@code values} of the quantity {@code quantity}, the property {@code name}, converted to {@code unit}. */
    private static double[] convert(KeyMap quantity, String name, String unit, double[] values) {
        String qunit = YamlAsdfGet.get0C(quantity, "unit", false, null);
        Mapping map = Units.unitMapper(qunit, unit);
        if (map == null) {
            throw byaml("Failed to convert Quantity '" + name + "' from '" + qunit + "' to '" + unit + "'.");
        }
        return map.tran1(values.length, values, true);
    }

    /**
     * The number held as the property {@code name} of {@code km}, a quantity, converted to {@code unit}
     * if that is not null; {@code def} if the property is absent and {@code usedef} is true.
     */
    // C: yamlchan.c GetQuantity.
    static double getQuantity(KeyMap km, String name, String unit, boolean usedef, double def) {
        KeyMap quantity = quantity(km, name, usedef);
        if (quantity == null) {
            return def;
        }
        double result = YamlAsdfGet.get0D(quantity, "value", false, 0.0);
        return unit == null ? result : convert(quantity, name, unit, new double[] {result})[0];
    }

    /**
     * The numbers held as the property {@code name} of {@code km}, a quantity whose value is a number or
     * an ndarray of at most {@code mxdim} axes, converted to {@code unit} if that is not null; null if
     * the property is absent and {@code usedef} is true, or if the value is a bad number.
     */
    // C: yamlchan.c GetQuantityV, which converts the units of a bad number with a count it never set, for
    // no caller that asks for a unit; here there is nothing to convert.
    static NdArray getQuantityV(KeyMap km, String name, String unit, boolean usedef, int mxdim) {
        KeyMap quantity = quantity(km, name, usedef);
        if (quantity == null) {
            return null;
        }
        NdArray result;
        if (quantity.mapType("value") == KeyMap.AST__OBJECTTYPE) {
            result = readNdArray(YamlAsdfGet.get0A(quantity, "value", false, "ndarray"), mxdim);
        } else {
            double value = YamlAsdfGet.get0D(quantity, "value", false, AstObject.AST__BAD);
            result = value == AstObject.AST__BAD ? null : new NdArray(new double[] {value});
        }
        return unit == null || result == null
                ? result
                : new NdArray(convert(quantity, name, unit, result.values), result.dims);
    }

    /**
     * The array held by the ndarray {@code km}, which must hold its values inline under {@code data}, as
     * a sequence of at most {@code mxdim} axes or as a flat sequence of one axis.
     */
    // C: yamlchan.c ReadNDArray.
    static NdArray readNdArray(KeyMap km, int mxdim) {
        try {
            return ndarray(km, mxdim);
        } catch (AstException e) {
            throw Ast.withContext(e, "Error occurred when reading an ASDF 'ndarray' object.");
        }
    }

    private static NdArray ndarray(KeyMap km, int mxdim) {
        String noData = "ndarray has no 'data' entry - AST can only handle ndarrays that are defined inline.";
        YamlAsdfClass.Result result = YamlAsdfClass.test(km, "ndarray");
        if (result.passed && result.error != null) {
            // C carries on after an ndarray of a version it refuses, and finds no key once there is an error.
            throw Ast.reportAfter(result.error, AstException.AST__BYAML, "astRead(YamlChan): " + noData);
        }
        YamlAsdfClass.expect(km, "ndarray", cls -> "Expected KeyMap to hold an ASDF ndarray but got a " + cls);
        if (km.mapHasKey("source")) {
            throw byaml("ndarray is not defined inline - AST can only handle ndarrays that are defined inline.");
        }
        if (!km.mapHasKey("data")) {
            throw byaml(noData);
        }
        if (km.mapType("data") == KeyMap.AST__OBJECTTYPE) {
            return readSequence(YamlAsdfGet.get0A(km, "data", false, null), "data", mxdim);
        }
        double[] values = YamlAsdfGet.get1D(km, "data", false, km.mapLength("data"));
        return new NdArray(values, values.length);
    }

    /**
     * The array held by the sequence of sequences {@code km}, the item {@code name} of a mapping. Each
     * innermost sequence is held under a key {@code <name>_<i>_<j>...} that gives its indices on the
     * outer axes.
     */
    // C: yamlchan.c ReadSequence.
    static NdArray readSequence(KeyMap km, String name, int mxdim) {
        try {
            return sequence(km, name, mxdim);
        } catch (AstException e) {
            throw Ast.reportAfter(e, AstException.AST__BYAML, "astRead(YamlChan): Failed to read a sequence.");
        }
    }

    // The indices and lengths are ints and the elements are counted in 64 bits without a sign, as in C, so
    // that a document which claims more than they hold is refused with C's message.
    private static NdArray sequence(KeyMap km, String name, int mxdim) {
        checkMxdim(mxdim, "ReadSequence");
        String cls = YamlAsdfGet.get0C(km, YamlTree.ASDF_CLASS, false, null);
        if (!YamlTree.SEQ_TYPE.equals(cls)) {
            throw byaml("Expected type '" + YamlTree.SEQ_TYPE + "' - got type '" + cls + "'.");
        }
        int[] odims = new int[MXDIM];
        int ndim = 0;
        long nel = 0;
        for (String key : new TreeSet<>(km.sortedKeys())) {
            if (!key.startsWith(name)) {
                continue;
            }
            // The indices on each axis but the last, each after an underscore.
            int at = name.length();
            int idim = 0;
            while (idim < MXDIM && at < key.length() && key.charAt(at) == '_') {
                int[] index = CScan.scanIntAt(key, at + 1);
                if (index == null) {
                    break;
                }
                odims[idim] = Math.max(odims[idim], index[0]);
                at = index[1];
                idim++;
            }
            if (idim >= MXDIM) {
                throw byaml("Key '" + key + "' looks wrong: too many dimensions.");
            }
            int len = km.mapLength(key);
            if (ndim == 0) {
                ndim = idim;
                odims[idim] = len;
            } else if (ndim != idim) {
                throw byaml("Key '" + key + "' looks wrong: expected " + ndim + " dimensions but found " + idim + ".");
            }
            if (len != odims[idim]) {
                throw byaml("Key '" + key + "' has wrong length: expected " + odims[idim] + " but found " + len + ".");
            }
            nel += len;
        }
        ndim++;
        if (ndim > mxdim) {
            throw byaml("The array has " + ndim + " axes - no more than " + mxdim + " are allowed.");
        }
        int[] dims = new int[ndim];
        long expected = 1;
        for (int i = 0; i < ndim; i++) {
            int outer = ndim - i - 1;
            if (i > 0) {
                odims[outer]++;
            }
            dims[i] = odims[outer];
            expected *= dims[i];
        }
        if (expected != nel) {
            throw byaml("The number of elements in the array should be " + Long.toUnsignedString(expected) + ", but "
                    + Long.toUnsignedString(nel) + " were found.");
        }
        return new NdArray(rows(km, name, odims, ndim, (int) nel), dims);
    }

    /**
     * The {@code nel} values of the rows of an array, in the order of their indices, the last changing
     * fastest: the order the rows have in the document, where that of their keys is alphabetical.
     */
    private static double[] rows(KeyMap km, String name, int[] odims, int ndim, int nel) {
        double[] values = new double[nel];
        int rowlen = odims[ndim - 1];
        int[] index = new int[ndim];
        for (int at = 0; at < nel; at += rowlen) {
            StringBuilder key = new StringBuilder(name);
            for (int i = 0; i < ndim - 1; i++) {
                key.append('_').append(index[i]);
            }
            double[] row = km.mapGet1D(key.toString(), rowlen);
            if (row == null) {
                throw error(
                        AstException.AST__INTER,
                        "Row '" + key + "' of the array is missing (internal AST programming error).");
            }
            System.arraycopy(row, 0, values, at, row.length);
            for (int i = ndim - 2; i >= 0; i--) {
                index[i]++;
                if (index[i] < odims[i]) {
                    break;
                }
                index[i] = 0;
            }
        }
        return values;
    }

    private static void checkMxdim(int mxdim, String routine) {
        if (mxdim > MXDIM) {
            throw error(
                    AstException.AST__INTER,
                    "mxdim value (" + mxdim + ") passed to " + routine
                            + " is too large - (internal AST programming error).");
        }
    }

    /**
     * The array of numbers held as the property {@code name} of {@code km}: a sequence of sequences of at
     * most {@code mxdim} axes, or a flat sequence of numbers, an array of one axis or, for an {@code
     * mxdim} of zero, a scalar. Null if the property is absent or holds no values and {@code usedef} is
     * true.
     */
    // C: yamlchan.c GetSequence, which asks for the class that its last message names after the error it
    // follows, and so finds none.
    static NdArray getSequence(KeyMap km, String name, boolean usedef, int mxdim) {
        try {
            checkMxdim(mxdim, "GetSequence");
            if (km.mapType(name) == KeyMap.AST__OBJECTTYPE) {
                return readSequence(YamlAsdfGet.mapGet0A(km, name), name, mxdim);
            }
            double[] values = km.mapLength(name) > 0 ? km.mapGet1D(name) : null;
            if (values == null) {
                if (usedef) {
                    return null;
                }
                throw byaml("Failed to find property '" + name + "'.");
            }
            if (mxdim > 0) {
                return new NdArray(values, values.length);
            }
            if (values.length > 1) {
                throw byaml("Expected a scalar - found a vector of length " + values.length + ".");
            }
            return new NdArray(values);
        } catch (AstException e) {
            throw Ast.reportAfter(
                    e,
                    AstException.AST__BYAML,
                    "astRead(YamlChan): Failed to get a sequence from property '" + name + "' in a '"
                            + YamlAsdfClass.NULL_TEXT + "'.");
        }
    }

    /** {@code text} without the white space that begins it. */
    // C: astFandl.
    private static String skipSpace(String text) {
        int i = 0;
        while (i < text.length() && CScan.isCSpace(text.charAt(i))) {
            i++;
        }
        return text.substring(i);
    }

    /**
     * What a TimeFrame needs before a time of the ASDF format {@code format}, in either case and with or
     * without the space, to read it as one.
     *
     * @throws AstException with status {@code AST__BYAML} if the format is not supported
     */
    private static String timePrefix(String format) {
        switch (format) {
            case "iso":
                return "";
            case "byear":
            case "byear_str":
                return "B";
            case "jyear":
            case "jyear_str":
                return "J";
            case "jd":
                return "JD ";
            case "mjd":
                return "MJD ";
            default:
                throw byaml("Supplied ASDF Time uses unsupported format '" + format + "'.");
        }
    }

    /**
     * The time held as the property {@code name} of {@code km}, as a TDB MJD: a string, or an ASDF time
     * with a value, an optional format and a time scale. The value is read as a TimeFrame reads a time,
     * for an observer at the position {@code frm} has, after the prefix that a TimeFrame needs for the
     * format if the value does not have it.
     */
    // C: yamlchan.c GetTime. C makes a value with its prefix in a buffer of 200 characters, which cuts a
    // longer one short; it is read whole here.
    static double getTime(KeyMap km, String name, Frame frm) {
        String value;
        String prefix = "";
        String scale = "UTC";
        int type = km.mapType(name);
        if (type == KeyMap.AST__STRINGTYPE) {
            value = YamlAsdfGet.get0C(km, name, true, " ");
        } else if (type == KeyMap.AST__OBJECTTYPE) {
            KeyMap time;
            try {
                time = YamlAsdfGet.get0A(km, name, false, "time");
            } catch (AstException e) {
                throw Ast.reportAfter(
                        e,
                        AstException.AST__BYAML,
                        "astRead(YamlChan): Expected KeyMap to hold a time but got a " + YamlAsdfClass.NULL_TEXT);
            }
            value = skipSpace(YamlAsdfGet.get0C(time, "value", false, null));
            String format = skipSpace(YamlAsdfGet.get0C(time, "format", true, "iso"));
            scale = skipSpace(YamlAsdfGet.get0C(time, "scale", false, null));
            prefix = timePrefix(format);
        } else {
            throw byaml("The format of the Time object '" + name + "' is not supported by AST.");
        }

        String letters = prefix.trim();
        if (!value.regionMatches(true, 0, letters, 0, letters.length())) {
            value = prefix + value;
        }

        TimeFrame tfrm = new TimeFrame();
        tfrm.setC("TimeScale", scale);
        tfrm.setObsLatValue(frm.getObsLatValue());
        tfrm.setObsLonValue(frm.getObsLonValue());
        tfrm.setObsAlt(frm.getObsAlt());
        double[] result = {AstObject.AST__BAD};
        if (tfrm.unformat(1, value, result) != value.length()) {
            throw byaml("The format of the Time object '" + name + "' ('" + value + "') is not supported by AST.");
        }
        tfrm.setTimeOrigin(result[0]);
        boolean given = tfrm.testTimeOrigin();
        tfrm.setTimeScaleValue(TimeFrame.AST__TDB);
        // An infinite time, or an observer's position that is not finite, has no TDB: the conversion gives
        // a bad value, which would leave the TimeOrigin unset and so zero, where C has a NaN.
        return given && !tfrm.testTimeOrigin() ? Double.NaN : tfrm.getTimeOrigin();
    }

    /**
     * Sets the observer's position in {@code frm} from the earth location {@code km}, given as geocentric
     * Cartesian coordinates on the WGS84 ellipsoid.
     */
    // C: yamlchan.c ReadEarthLocation.
    static void readEarthLocation(KeyMap km, Frame frm) {
        try {
            YamlAsdfClass.expect(
                    km, "earthlocation", cls -> "Expected KeyMap to hold an earthlocation but got a " + cls);
            String ellipsoid = YamlAsdfGet.get0C(km, "ellipsoid", true, "WGS84");
            if (!"WGS84".equals(ellipsoid)) {
                throw byaml(
                        "Earth locations with respect to the " + ellipsoid + " ellipsoid are not supported by AST.");
            }
            double[] obsgeo = {
                getQuantity(km, "x", "m", false, 0.0),
                getQuantity(km, "y", "m", false, 0.0),
                getQuantity(km, "z", "m", false, 0.0)
            };
            Gc2gde.Result geo = Gc2gd.gc2gd(Eform.Ellipsoid.WGS84, obsgeo);
            frm.setObsLatValue(geo.phi);
            frm.setObsLonValue(geo.elong);
            frm.setObsAlt(geo.height);
        } catch (AstException e) {
            throw Ast.withContext(e, "Error occurred when reading an ASDF 'earth_location' object.");
        }
    }
}
