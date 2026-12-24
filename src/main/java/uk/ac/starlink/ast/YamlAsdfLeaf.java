package uk.ac.starlink.ast;

import java.util.Arrays;

/** The writers of the ASDF objects that hold no Mapping but those they are given. */
// C: the WriteAsdf... functions of yamlchan.c.
final class YamlAsdfLeaf {

    private YamlAsdfLeaf() {}

    /** An {@code ndarray} that is a list of numbers. */
    // C: yamlchan.c WriteAsdfNdArray, with ndim 1.
    static KeyMap ndArray(double... values) {
        KeyMap ret = YamlAsdfTree.startKeyMap(YamlAsdfTree.NDARRAY, false);
        YamlAsdfTree.store1D(ret, "data", values);
        return ret;
    }

    /** An {@code ndarray} that is a list of rows of {@code ncol} numbers, {@code values} being row by row. */
    // C: yamlchan.c WriteAsdfNdArray, with ndim 2.
    static KeyMap ndArray2D(int ncol, double[] values) {
        KeyMap rows = YamlAsdfTree.startKeyMap(null, true);
        for (int i = 0; i * ncol < values.length; i++) {
            YamlAsdfTree.store1D(rows, "data_" + i, Arrays.copyOfRange(values, i * ncol, (i + 1) * ncol));
        }
        KeyMap ret = YamlAsdfTree.startKeyMap(YamlAsdfTree.NDARRAY, false);
        return YamlAsdfTree.storeKeyMap(ret, "data", rows);
    }

    /** A {@code quantity}: a number with a unit. */
    // C: yamlchan.c WriteAsdfQuantity, with ndim 0.
    static KeyMap quantity(double value, String unit) {
        KeyMap ret = YamlAsdfTree.startKeyMap(YamlAsdfTree.QUANTITY, false);
        YamlAsdfTree.store0D(ret, "value", value);
        YamlAsdfTree.store0C(ret, "unit", false, unit, null);
        return ret;
    }

    /** Stores the place {@code obsgeo}, in metres from the centre of the Earth. */
    private static void storePlace(KeyMap km, double... obsgeo) {
        String[] keys = {"x", "y", "z"};
        for (int i = 0; i < keys.length; i++) {
            YamlAsdfTree.storeKeyMap(km, keys[i], quantity(obsgeo[i], "m"));
        }
    }

    /** An {@code earthlocation} at {@code obsgeo}, in metres from the centre of the Earth. */
    // C: yamlchan.c WriteAsdfEarthLocation.
    static KeyMap earthLocation(double... obsgeo) {
        KeyMap ret = YamlAsdfTree.startKeyMap(YamlAsdfTree.EARTH_LOCATION, false);
        YamlAsdfTree.store0C(ret, "ellipsoid", false, "WGS84", null);
        storePlace(ret, obsgeo);
        return ret;
    }

    /**
     * A {@code time}.
     *
     * @param mjd the time, a TDB Modified Julian Date
     * @param obsgeo the place of the observer, in metres from the centre of the Earth, or null
     */
    // C: yamlchan.c WriteAsdfTime.
    static KeyMap time(double mjd, double... obsgeo) {
        KeyMap ret = YamlAsdfTree.startKeyMap(YamlAsdfTree.TIME, false);
        YamlAsdfTree.store0D(ret, "value", mjd);
        YamlAsdfTree.store0C(ret, "format", false, "mjd", null);
        YamlAsdfTree.store0C(ret, "scale", false, "tdb", null);
        if (obsgeo != null) {
            storePlace(ret, obsgeo);
        }
        return ret;
    }
}
