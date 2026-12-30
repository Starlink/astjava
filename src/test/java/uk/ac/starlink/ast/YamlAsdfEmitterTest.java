package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Paths;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/**
 * Tests of {@link YamlAsdfEmitter}, translated from Rust's {@code yamlchan/emit.rs}: each tree is built
 * by hand as C's writers build it, and gives the document C wrote.
 */
class YamlAsdfEmitterTest {

    private static final String TRANSFORM_TAG = "tag:stsci.edu:asdf/transform/";
    private static final String GWCS = "tag:stsci.edu:gwcs/";
    private static final String UNIT = "tag:stsci.edu:asdf/unit/unit-1.0.0";
    private static final String NDARRAY_TAG = "tag:stsci.edu:asdf/core/ndarray-1.0.0";

    /** Values, by the name of their captures. */
    private static final Object[][] VALUES = {
        {"bad", AstObject.AST__BAD},
        {"nan", Double.NaN},
        {"inf", Double.POSITIVE_INFINITY},
        {"minus-inf", Double.NEGATIVE_INFINITY},
        {"minus-zero", -0.0},
        {"1e20", 1e20},
        {"1e-20", 1e-20},
        {"1e15", 1e15},
        {"1e16", 1e16},
        {"1e300", 1e300},
        {"denormal", Double.MIN_VALUE},
        {"0.1", 0.1},
        {"integer", 3.0},
        {"large-integer", 1.2345678901234568e17},
        {"third", 1.0 / 3.0},
        {"negative", -2.5},
        {"hundred-thousand", 100000.0},
    };

    /** Strings, by the name of their captures. */
    private static final String[][] STRINGS = {
        {"colon", "a:b"},
        {"colon-space", "a: b"},
        {"double-quote", "say \"hi\""},
        {"empty", " "},
        {"hash", "#a"},
        {"leading-spaces", "  lead"},
        {"long-word", "AVeryLongValueOfMoreThanEightyCharactersWrittenWithNoSpacesSoThatNoYAMLEmitterCanFoldIt"},
        {
            "long-words",
            "a long value of more than eighty characters, written with spaces so that a YAML "
                    + "emitter may fold it in two"
        },
        {"non-ascii", "\u00c5ngstr\u00f6m \u03bcm"},
        {"number", "12"},
        {"single-quote", "it's"},
        {"space-hash", "a #b"},
        {"trailing-spaces", "trail  "},
    };

    private static KeyMap node(String tag) {
        KeyMap km = new KeyMap();
        km.setSortBy(KeyMapSort.AGE_DOWN);
        if (tag != null) {
            km.mapPut0C(YamlAsdfEmitter.YAMLTAG, tag, null);
        }
        return km;
    }

    private static KeyMap seq() {
        KeyMap km = node(null);
        km.mapPut0I(YamlAsdfEmitter.YAMLSEQ, 1, null);
        return km;
    }

    private static KeyMap transform(String name) {
        return node(TRANSFORM_TAG + name);
    }

    private static void putString(KeyMap km, String key, String value, boolean quote, String tag) {
        km.mapPut0C(key, value, null);
        putAuxiliary(km, key, quote, tag);
    }

    private static void putAuxiliary(KeyMap km, String key, boolean quote, String tag) {
        if (quote) {
            km.mapPut0I(key + "_QUOTE", 1, null);
        }
        if (tag != null) {
            km.mapPut0C(key + "_TAG", tag, null);
        }
    }

    private static void markSequence(KeyMap km, String key, int nval) {
        if (nval == 1) {
            km.mapPut0I(key + "_SEQ", 1, null);
        }
    }

    private static void putStrings(KeyMap km, String key, String[] values, boolean quote, String tag) {
        km.mapPut1C(key, values, null);
        markSequence(km, key, values.length);
        putAuxiliary(km, key, quote, tag);
    }

    private static KeyMap ndarray(double[]... rows) {
        KeyMap array = node(NDARRAY_TAG);
        KeyMap data = seq();
        for (int i = 0; i < rows.length; i++) {
            data.mapPut1D("data_" + i, rows[i], null);
            markSequence(data, "data_" + i, rows[i].length);
        }
        array.mapPut0A("data", data, null);
        return array;
    }

    private static KeyMap ndarray1D(double... values) {
        KeyMap array = node(NDARRAY_TAG);
        array.mapPut1D("data", values, null);
        markSequence(array, "data", values.length);
        return array;
    }

    private static KeyMap compound(String kind, KeyMap... forward) {
        KeyMap km = transform(kind + "-1.2.0");
        km.mapPut1A("forward", forward, null);
        return km;
    }

    private static KeyMap scale(double factor) {
        KeyMap km = transform("scale-1.2.0");
        km.mapPut0D("factor", factor, null);
        return km;
    }

    private static KeyMap shift(double offset) {
        KeyMap km = transform("shift-1.2.0");
        km.mapPut0D("offset", offset, null);
        return km;
    }

    private static void putAxes(KeyMap frame, String[] names, String[] units, String[] types) {
        putStrings(frame, "axes_names", names, false, null);
        putStrings(frame, "unit", units, false, UNIT);
        putStrings(frame, "axis_physical_types", types, true, null);
    }

    private static KeyMap frame2D(String name, String[] names, String[] units, String[] types) {
        KeyMap frame = node(GWCS + "frame2d-1.0.0");
        putString(frame, "name", name, false, null);
        putAxes(frame, names, units, types);
        return frame;
    }

    private static KeyMap frame(String name) {
        KeyMap frame = node(GWCS + "frame-1.0.0");
        putString(frame, "name", name, false, null);
        return frame;
    }

    private static KeyMap frame1D(String name) {
        KeyMap frame = frame(name);
        frame.mapPut0I("naxes", 1, null);
        return frame;
    }

    private static KeyMap step(KeyMap frame, KeyMap transform) {
        KeyMap step = node(GWCS + "step-1.0.0");
        step.mapPut0A("frame", frame, null);
        if (transform != null) {
            step.mapPut0A("transform", transform, null);
        }
        return step;
    }

    private static KeyMap wcs(KeyMap... steps) {
        KeyMap wcs = node(GWCS + "wcs-1.0.0");
        putString(wcs, "name", "", true, null);
        wcs.mapPut1A("steps", steps, null);
        markSequence(wcs, "steps", steps.length);
        return wcs;
    }

    private static String written(int indent, String key, KeyMap tree) {
        StringBuilder text = new StringBuilder();
        try {
            YamlAsdfEmitter.write(new YamlEmitter(line -> text.append(line).append('\n'), indent), key, tree);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        return text.toString();
    }

    private static String oracle(String name) {
        return YamlCorpusTest.text(Paths.get("src/test/resources/yamlchan_write_oracle", name + ".asdf"));
    }

    private static void assertMatches(String name, int indent, String key, KeyMap tree) {
        assertEquals(oracle(name), written(indent, key, tree), name);
    }

    private static boolean hasLine(String text, String... parts) {
        for (String line : text.split("\n", -1)) {
            for (String part : parts) {
                if (line.contains(part)) {
                    return true;
                }
            }
        }
        return false;
    }

    @Test
    void fmtDoubleMatchesTheValueOracle() {
        for (Object[] row : VALUES) {
            double value = (Double) row[1];
            String shifted = "offset: " + YamlEmitter.fmtDouble(value, false);
            assertTrue(hasLine(oracle("value-" + row[0] + "-shift"), shifted), shifted);
            // A MatrixMap holds NaN and the infinities as bad values.
            boolean finite = !Double.isNaN(value) && !Double.isInfinite(value);
            String text = YamlEmitter.fmtDouble(finite ? value : AstObject.AST__BAD, false);
            assertTrue(hasLine(oracle("value-" + row[0] + "-matrix"), "[" + text + ", ", ", " + text + "]"), text);
        }
    }

    @Test
    void scaleMatchesTheOracle() {
        assertMatches("zoommap-1", 2, "transform", scale(2.5));
    }

    @Test
    void nestedConcatenatesMatchTheOracle() {
        KeyMap inner = compound("concatenate", scale(2.5), scale(2.5));
        assertMatches("zoommap-3", 2, "transform", compound("concatenate", scale(2.5), inner));
    }

    @Test
    void stringNamesMatchTheOracle() {
        for (String[] row : STRINGS) {
            KeyMap km = transform("scale-1.2.0");
            putString(km, "name", row[1], false, null);
            km.mapPut0D("factor", 2.0, null);
            assertMatches("string-" + row[0] + "-id", 2, "transform", km);
        }
    }

    @Test
    void stringLabelsAndUnitsMatchTheOracle() {
        String[] ab = {"a", "b"};
        for (String[] row : STRINGS) {
            KeyMap labels = frame2D("pixel", ab, ab, new String[] {row[1], "b"});
            assertMatches("string-" + row[0] + "-label", 2, "wcs", wcs(step(labels, null)));
            // A Frame's unit loses its trailing spaces.
            String unit = row[1].replaceAll(" +$", "");
            KeyMap units = frame2D("pixel", ab, new String[] {unit, "b"}, ab);
            assertMatches("string-" + row[0] + "-unit", 2, "wcs", wcs(step(units, null)));
        }
    }

    private static KeyMap chebyshev(double[]... rows) {
        KeyMap km = transform("ortho_polynomial-1.0.0");
        putString(km, "polynomial_type", "chebyshev", false, null);
        km.mapPut0A("coefficients", ndarray(rows), null);
        KeyMap domain = seq();
        domain.mapPut1D("DOMAIN_1", new double[] {-2.0, 1.5}, null);
        domain.mapPut1D("DOMAIN_2", new double[] {-2.5, 2.5}, null);
        km.mapPut0A("domain", domain, null);
        return km;
    }

    private static KeyMap imagingWcs() {
        KeyMap remap = transform("remap_axes-1.3.0");
        remap.mapPut0I("n_inputs", 2, null);
        remap.mapPut1I("mapping", new int[] {0, 1, 0, 1}, null);
        KeyMap distortion = compound(
                "compose",
                remap,
                compound(
                        "concatenate",
                        chebyshev(new double[] {-2.0, -0.2}, new double[] {0.11, 0.0}, new double[] {0.0, 0.001}),
                        chebyshev(new double[] {5.1, 0.13, 0.0}, new double[] {-0.55, 0.0, -0.002})));
        KeyMap affine = transform("affine-1.3.0");
        affine.mapPut0A(
                "matrix",
                ndarray(
                        new double[] {1.290551569736e-05, 5.952500786473201e-06},
                        new double[] {5.0226382102765e-06, -1.2644844123757e-05}),
                null);
        affine.mapPut0A("translation", ndarray1D(0.0, 0.0), null);
        KeyMap gnomonic = transform("gnomonic-1.2.0");
        putString(gnomonic, "direction", "pix2sky", false, null);
        KeyMap rotate = transform("rotate3d-1.2.0");
        rotate.mapPut0D("phi", 107.74366031214785, null);
        rotate.mapPut0D("theta", 161.21975751091983, null);
        rotate.mapPut0D("psi", -73.14608386549641, null);
        putString(rotate, "direction", "xzx", false, null);
        KeyMap shifts = compound("concatenate", shift(-2048.0), shift(-1024.0));
        KeyMap sky = compound("compose", compound("compose", compound("compose", shifts, affine), gnomonic), rotate);

        KeyMap icrs = node(GWCS + "celestial_frame-1.0.0");
        putString(icrs, "name", "icrs", false, null);
        putStrings(icrs, "axes_names", new String[] {"lon", "lat"}, false, null);
        KeyMap reference = node("tag:astropy.org:astropy/coordinates/frames/icrs-1.1.0");
        reference.mapPut0A("frame_attributes", node(null), null);
        icrs.mapPut0A("reference_frame", reference, null);
        putStrings(icrs, "unit", new String[] {"deg", "deg"}, false, UNIT);
        putStrings(icrs, "axis_physical_types", new String[] {"pos.eq.ra", "pos.eq.dec"}, true, null);

        String[] pixels = {"pixel", "pixel"};
        KeyMap detector = frame2D("detector", new String[] {"x", "y"}, pixels, new String[] {"custom:x", "custom:y"});
        KeyMap undistorted = frame2D("undistorted_frame", new String[] {"undist_x", "undist_y"}, pixels, new String[] {
            "custom:undist_x", "custom:undist_y"
        });
        return wcs(step(detector, distortion), step(undistorted, sky), step(icrs, null));
    }

    @Test
    void imagingWcsMatchesTheOracleAtEachIndent() {
        KeyMap tree = imagingWcs();
        for (int indent : new int[] {1, 2, 4, 9, 10}) {
            assertMatches("settings-indent-" + indent, indent, "wcs", tree);
        }
    }

    private static void checkPoly(String name, int ncoeff, String firstFrame) {
        double[] coeffs = new double[ncoeff];
        for (int i = 0; i < ncoeff; i++) {
            coeffs[i] = 0.25 + 1.5 * i;
        }
        KeyMap poly = transform("polynomial-1.2.0");
        poly.mapPut0A("coefficients", ndarray1D(coeffs), null);
        assertMatches(name, 2, "wcs", wcs(step(frame1D(firstFrame), poly), step(frame1D("world"), null)));
    }

    /** Documents about as long as libyaml's buffer, and longer. */
    @Test
    void documentsLongerThanTheBufferMatchTheOracle() {
        for (int ncoeff : new int[] {1639, 1640, 1641, 1642, 1700, 5000}) {
            checkPoly("size-poly-" + ncoeff, ncoeff, "pixel");
        }
        checkPoly("size-poly-1700-dom4", 1700, "pixelxxxx");
        checkPoly("size-poly-1650-dom7", 1650, "pixelxxxxxxx");
    }

    @Test
    void aDeepChainMatchesTheOracle() {
        KeyMap chain = shift(0.5);
        for (int j = 0; j < 60; j++) {
            if (j > 0) {
                chain = compound("compose", chain, shift(2.0 * j + 0.5));
            }
            chain = compound("compose", chain, scale(2.0 * j + 3.0));
        }
        assertMatches("size-chain-120", 2, "wcs", wcs(step(frame1D("pixel"), chain), step(frame1D("world"), null)));
    }

    @Test
    void anUnexpectedEntryTypeIsAnInternalError() {
        KeyMap km = transform("scale-1.2.0");
        km.mapPut0F("factor", 2.5f, null);
        AstException e = assertThrows(AstException.class, () -> written(2, "transform", km));
        assertEquals(AstException.AST__INTER, e.getStatus());
        assertEquals(
                "astWrite(YamlChan): Unexpected keymap data type (internal AST programming error).", e.getMsgText());
    }

    @Test
    void aStringInASequenceIsAnInternalError() {
        KeyMap list = seq();
        list.mapPut0C("ITEM_1", "a", null);
        KeyMap km = transform("scale-1.2.0");
        km.mapPut0A("list", list, null);
        AstException e = assertThrows(AstException.class, () -> written(2, "transform", km));
        assertEquals(AstException.AST__INTER, e.getStatus());
    }

    /** Only an entry named YAMLSEQ or YAMLTAG, or holding a suffix anywhere in its key, is not written. */
    @Test
    void metadataKeysAreMatchedAsCMatchesThem() {
        KeyMap km = node(null);
        for (String key : Arrays.asList("a_TAGGED", "b_QUOTED", "YAMLSEQX", "c", "d_SEQUENCE")) {
            km.mapPut0I(key, 1, null);
        }
        String text = written(2, "x", km);
        assertTrue(text.contains("\nx:\n  YAMLSEQX: 1\n  c: 1\n...\n"), text);
    }

    private static KeyMap remap(int nInputs, int... mapping) {
        KeyMap km = transform("remap_axes-1.3.0");
        km.mapPut0I("n_inputs", nInputs, null);
        km.mapPut1I("mapping", mapping, null);
        markSequence(km, "mapping", mapping.length);
        return km;
    }

    @Test
    void aVectorOfOneElementMatchesTheOracle() {
        KeyMap constant = transform("constant-1.4.0");
        constant.mapPut0D("value", AstObject.AST__BAD, null);
        constant.mapPut0I("dimensions", 1, null);
        KeyMap identity = transform("identity-1.2.0");
        identity.mapPut0I("n_dims", 1, null);
        KeyMap tree = transform("remap_axes-1.3.0");
        KeyMap inverse = compound("compose", remap(1, 0, 0), compound("concatenate", constant, identity));
        tree.mapPut0A("inverse", inverse, null);
        tree.mapPut0I("n_inputs", 2, null);
        tree.mapPut1I("mapping", new int[] {1}, null);
        markSequence(tree, "mapping", 1);
        assertMatches("permmap-one-output", 2, "transform", tree);

        // Without its mark, the one value is a scalar.
        tree.mapRemove("mapping_SEQ");
        String text = written(2, "transform", tree);
        assertTrue(text.contains("\n  mapping: 1\n"), text);
    }

    @Test
    void oneStringSequencesMatchTheOracle() {
        KeyMap pixel = frame("pixel");
        putAxes(pixel, new String[] {"x"}, new String[] {"pixel"}, new String[] {"custom:x"});
        KeyMap world = frame("world");
        putAxes(world, new String[] {"y"}, new String[] {"pixel"}, new String[] {"custom:y"});
        KeyMap doc = wcs(step(pixel, compound("compose", shift(4.0), shift(4.0))), step(world, null));
        assertMatches("corpus-alias", 2, "wcs", doc);
    }

    private static KeyMap small(int n) {
        KeyMap km = node(null);
        km.mapPut0I("n", n, null);
        return km;
    }

    /** What no document reaches; the text is libyaml's for the same events, as Rust's test records it. */
    @Test
    void sequencesShortTagsAndNodeKeysMatchLibyaml() {
        KeyMap x = node("asdf/transform/a-1.0.0");
        KeyMap astropy = node("astropy/b-1.0");
        astropy.mapPut0I("n", 1, null);
        x.mapPut0A("a: b", astropy, null);
        putString(x, "s", "pixel", false, "asdf/unit/unit-1.0.0");
        KeyMap list = seq();
        list.mapPut0C(YamlAsdfEmitter.YAMLTAG, "asdf/core/list-1.0.0", null);
        list.mapPut0D("ITEM_1", 2.5, null);
        list.mapPut0I("ITEM_2", 3, null);
        list.mapPut0A("ITEM_3", small(1), null);
        list.mapPut1I("ITEM_4", new int[] {7}, null);
        markSequence(list, "ITEM_4", 1);
        list.mapPut1A("ITEM_5", new AstObject[] {small(1), small(2)}, null);
        x.mapPut0A("list", list, null);
        KeyMap l2 = seq();
        l2.mapPut0C(YamlAsdfEmitter.YAMLTAG, "astropy/c", null);
        l2.mapPut0D("ITEM_1", 1.0, null);
        x.mapPut0A("l2", l2, null);
        assertEquals(
                String.join(
                        "\n",
                        "#ASDF 1.0.0",
                        "#ASDF_STANDARD 1.5.0",
                        "%YAML 1.1",
                        "%TAG ! tag:stsci.edu:asdf/",
                        "--- !core/asdf-1.1.0",
                        "x: !transform/a-1.0.0",
                        "  ! 'a: b': !<tag:astropy.org:astropy/b-1.0>",
                        "    n: 1",
                        "  s: !unit/unit-1.0.0 pixel",
                        "  list: !core/list-1.0.0",
                        "  - 2.5",
                        "  - 3",
                        "  - n: 1",
                        "  - [7]",
                        "  - - n: 1",
                        "    - n: 2",
                        "  l2: !<tag:stsci.edu:astropy/c>",
                        "  - 1.0",
                        "...",
                        ""),
                written(2, "x", x));
    }
}
