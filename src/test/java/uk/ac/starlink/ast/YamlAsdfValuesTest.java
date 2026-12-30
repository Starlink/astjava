package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static uk.ac.starlink.ast.YamlAsdfClassTest.sub;
import static uk.ac.starlink.ast.YamlAsdfClassTest.tree;

import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** Tests of {@link YamlAsdfValues}, translated from Rust's {@code yamlchan/asdf/values.rs}. */
class YamlAsdfValuesTest {

    private static final String NDARRAY_TAG = "a: !s!asdf/core/ndarray-1.0.0 ";

    private static final String TIME_TAG = "!s!asdf/time/time-1.1.0 ";

    private static YamlAsdfValues.NdArray ndarray(String body) {
        return YamlAsdfValues.readNdArray(sub(tree(NDARRAY_TAG + body), "a"), 2);
    }

    private static void assertArray(YamlAsdfValues.NdArray got, double[] values, int... dims) {
        assertArrayEquals(values, got.values);
        assertArrayEquals(dims, got.dims);
    }

    private static void assertRefused(int status, String text, Executable call) {
        AstException e = assertThrows(AstException.class, call);
        assertEquals("astRead(YamlChan): " + text, e.getMsgText());
        assertEquals(status, e.getStatus());
    }

    private static void assertByaml(String text, Executable call) {
        assertRefused(AstException.AST__BYAML, text, call);
    }

    private static final String NDARRAY_CONTEXT = "\nError occurred when reading an ASDF 'ndarray' object.";

    private static final String SEQUENCE_CONTEXT = "\nastRead(YamlChan): Failed to read a sequence.";

    @Test
    void aNestedNdarrayVariesItsFirstAxisFastest() {
        assertArray(ndarray("{data: [[1, 2, 3], [4, 5, 6]]}"), new double[] {1, 2, 3, 4, 5, 6}, 3, 2);
    }

    @Test
    void moreThanTenRowsKeepTheirOrder() {
        double[] values = new double[24];
        StringBuilder rows = new StringBuilder();
        for (int i = 0; i < values.length; i += 2) {
            values[i] = i;
            values[i + 1] = i + 1;
            rows.append(i == 0 ? "[" : ", [")
                    .append(i)
                    .append(", ")
                    .append(i + 1)
                    .append(']');
        }
        assertArray(ndarray("{data: [" + rows + "]}"), values, 2, 12);
    }

    @Test
    void aFlatNdarrayHasOneAxis() {
        assertArray(ndarray("{data: [1, 2, 3]}"), new double[] {1, 2, 3}, 3);
    }

    @Test
    void anNdarrayOfTooManyAxesIsRefused() {
        assertByaml(
                "The array has 3 axes - no more than 2 are allowed." + SEQUENCE_CONTEXT + NDARRAY_CONTEXT,
                () -> ndarray("{data: [[[1, 2], [3, 4]], [[5, 6], [7, 8]]]}"));
    }

    /** Indices whose array would hold more elements than 64 bits count give the count C's arithmetic wraps to. */
    @Test
    void indicesTooLargeToCountAreRefusedAsCCountsThem() {
        KeyMap km = new KeyMap();
        km.mapPut0C(YamlTree.ASDF_CLASS, YamlTree.SEQ_TYPE, null);
        km.mapPut1D("data_2000000000_2000000000_2000000000", new double[] {1.0}, null);
        assertByaml(
                "The number of elements in the array should be 11893041607572765697, but 1 were found."
                        + SEQUENCE_CONTEXT,
                () -> YamlAsdfValues.readSequence(km, "data", 4));
    }

    @Test
    void aRaggedNdarrayIsRefused() {
        assertByaml(
                "Key 'data_1' has wrong length: expected 2 but found 1." + SEQUENCE_CONTEXT + NDARRAY_CONTEXT,
                () -> ndarray("{data: [[1, 2], [3]]}"));
    }

    @Test
    void anNdarrayMustBeInline() {
        assertByaml(
                "ndarray is not defined inline - AST can only handle ndarrays that are defined inline."
                        + NDARRAY_CONTEXT,
                () -> ndarray("{source: 0}"));
        assertByaml(
                "ndarray has no 'data' entry - AST can only handle ndarrays that are defined inline." + NDARRAY_CONTEXT,
                () -> ndarray("{shape: [2]}"));
    }

    @Test
    void aSequenceIsReadAsItsAxesAre() {
        KeyMap km = tree("s: [[1, 2], [3, 4]]\nv: [5, 6]\nn: 7");
        assertArray(YamlAsdfValues.getSequence(km, "s", false, 2), new double[] {1, 2, 3, 4}, 2, 2);
        assertArray(YamlAsdfValues.getSequence(km, "v", false, 2), new double[] {5, 6}, 2);
        assertArray(YamlAsdfValues.getSequence(km, "n", false, 0), new double[] {7});
        assertNull(YamlAsdfValues.getSequence(km, "z", true, 2));
        assertByaml(
                "Expected a scalar - found a vector of length 2.\n"
                        + "astRead(YamlChan): Failed to get a sequence from property 'v' in a '(null)'.",
                () -> YamlAsdfValues.getSequence(km, "v", false, 0));
        assertByaml(
                "Failed to find property 'z'.\n"
                        + "astRead(YamlChan): Failed to get a sequence from property 'z' in a '(null)'.",
                () -> YamlAsdfValues.getSequence(km, "z", false, 1));
    }

    @Test
    void aQuantityIsConvertedToTheUnitAskedFor() {
        KeyMap km = tree("x: !s!asdf/unit/quantity-1.1.0 {value: 2.0, unit: km}\n"
                + "v: !s!asdf/unit/quantity-1.1.0 {value: !s!asdf/core/ndarray-1.0.0 {data: [1, 2]}, unit: km}");
        assertEquals(2000.0, YamlAsdfValues.getQuantity(km, "x", "m", false, 0.0));
        assertEquals(2.0, YamlAsdfValues.getQuantity(km, "x", null, false, 0.0));
        assertEquals(2.0, YamlAsdfGet.get0D(km, "x", false, 0.0));
        assertEquals(5.0, YamlAsdfValues.getQuantity(km, "z", "m", true, 5.0));
        assertByaml(
                "Failed to convert Quantity 'x' from 'km' to 's'.",
                () -> YamlAsdfValues.getQuantity(km, "x", "s", false, 0.0));
        assertArray(YamlAsdfValues.getQuantityV(km, "v", "m", false, 1), new double[] {1000.0, 2000.0}, 2);
        assertArray(YamlAsdfValues.getQuantityV(km, "x", null, false, 1), new double[] {2.0});
        assertNull(YamlAsdfValues.getQuantityV(km, "z", null, true, 1));
    }

    /** The TDB MJD of the time {@code text} of the YAML. */
    private static double time(String text) {
        return YamlAsdfValues.getTime(tree("t: " + text), "t", new SkyFrame());
    }

    @Test
    void timesAreReadAsATimeFrameReadsThem() {
        assertEquals(51544.5, time(TIME_TAG + "{value: '2000-01-01T12:00:00', scale: tdb}"), 1e-9);
        assertEquals(51544.5, time("'2000-01-01T12:00:00'"), 0.001);
        assertEquals(33281.923, time(TIME_TAG + "{value: B1950.0, scale: tdb}"), 0.001);
    }

    @Test
    void aFormatGivesTheValueThePrefixItLacks() {
        String[][] cases = {
            {"jyear", "2000.0", "J2000.0"},
            {"jyear_str", "2000.0", "j2000.0"},
            {"byear", "1950.0", "B1950.0"},
            {"byear_str", "1950.0", "b1950.0"},
            {"jd", "2451545.0", "JD 2451545.0"},
            {"mjd", "51544.5", "MJD 51544.5"}
        };
        for (String[] c : cases) {
            double mjd = c[0].startsWith("b") ? 33281.923 : 51544.5;
            for (int i = 1; i < c.length; i++) {
                String text = "{value: '" + c[i] + "', format: " + c[0] + ", scale: tdb}";
                assertEquals(mjd, time(TIME_TAG + text), 0.001, text);
            }
        }
    }

    /** C reads this as 2010.5, since it looks at no more than 199 characters. */
    @Test
    void aLongTimeIsReadWhole() {
        String value = "2010.5" + String.join("", Collections.nCopies(200, " ")) + "BC";
        assertByaml(
                "The format of the Time object 't' ('J" + value + "') is not supported by AST.",
                () -> time(TIME_TAG + "{value: '" + value + "', format: jyear, scale: tt}"));
    }

    @Test
    void timeErrorsHaveCMessages() {
        assertByaml(
                "Supplied ASDF Time uses unsupported format 'unix'.",
                () -> time(TIME_TAG + "{value: '1.0', format: unix, scale: tdb}"));
        AstException e = assertThrows(AstException.class, () -> time(TIME_TAG + "{value: B1950.0, scale: bogus}"));
        assertEquals(AstException.AST__ATTIN, e.getStatus());
        assertEquals("astSetAttrib(TimeFrame): Invalid time scale description \"bogus\".", e.getMsgText());
        assertByaml(
                "The format of the Time object 't' ('B1950.0 x') is not supported by AST.",
                () -> time(TIME_TAG + "{value: 'B1950.0 x', scale: tdb}"));
        assertByaml("The format of the Time object 't' is not supported by AST.", () -> time("[1, 2]"));
    }

    @Test
    void anEarthLocationSetsTheObserver() {
        KeyMap km = tree("l: !a!astropy/coordinates/earthlocation-1.0.0 {"
                + "x: !s!asdf/unit/quantity-1.1.0 {value: 6378137.0, unit: m}, "
                + "y: !s!asdf/unit/quantity-1.1.0 {value: 0.0, unit: m}, "
                + "z: !s!asdf/unit/quantity-1.1.0 {value: 0.0, unit: km}}");
        SkyFrame frm = new SkyFrame();
        frm.setObsLatValue(1.0);
        frm.setObsLonValue(1.0);
        YamlAsdfValues.readEarthLocation(sub(km, "l"), frm);
        assertEquals(0.0, frm.getObsLatValue(), 1e-12);
        assertEquals(0.0, frm.getObsLonValue(), 1e-12);
        assertEquals(0.0, frm.getObsAlt(), 1e-6);
    }

    @Test
    void anotherEllipsoidIsRefused() {
        KeyMap km = tree("l: !a!astropy/coordinates/earthlocation-1.0.0 {ellipsoid: GRS80}");
        assertByaml(
                "Earth locations with respect to the GRS80 ellipsoid are not supported by AST.\n"
                        + "Error occurred when reading an ASDF 'earth_location' object.",
                () -> YamlAsdfValues.readEarthLocation(sub(km, "l"), new SkyFrame()));
    }
}
