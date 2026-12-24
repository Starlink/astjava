package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests of {@link YamlAsdfLeaf} and {@link YamlAsdfMappings} beyond what the write oracle shows,
 * translated from Rust's {@code yamlchan/asdf/write/leaf/tests.rs}.
 */
class YamlAsdfLeafTest {

    /** A Mapping that ASDF cannot hold. */
    private static YamlAsdfWriter.MapRef unwritable() {
        return new YamlAsdfWriter.MapRef(new LutMap(new double[] {1.0, 2.0, 4.0}, 0.0, 1.0));
    }

    private static YamlAsdfWriter writer() {
        return new YamlAsdfWriter(false);
    }

    private static KeyMap scale() {
        return YamlAsdfLeaf.scale(writer(), 1.0, null, null);
    }

    private static String name(KeyMap transform, int i) {
        KeyMap held = (KeyMap) transform.mapGet1A("forward")[i];
        return held.mapHasKey("name") ? held.mapGet0C("name") : null;
    }

    /** The bucket of C's KeyMap that holds {@code key}: its djb2 hash, modulo 16 (keymap.c HashFun). */
    private static int bucket(String key) {
        long hash = 5381;
        for (byte b : key.getBytes(StandardCharsets.UTF_8)) {
            hash = hash * 33 + b;
        }
        return (int) (hash & 15);
    }

    /** {@code keys}, in the order C stores them, come out by bucket, the last stored first in each. */
    private static void assertOrder(int type, String[] keys, int... m) {
        List<Integer> order = new ArrayList<>();
        for (int i = keys.length - 1; i >= 0; i--) {
            order.add(i);
        }
        order.sort(Comparator.comparingInt(i -> bucket(keys[i])));
        YamlAsdfLeaf.Projection proj = YamlAsdfLeaf.projection(type);
        assertArrayEquals(order.stream().map(i -> keys[i]).toArray(), proj.keys);
        assertArrayEquals(order.stream().mapToInt(i -> m[i]).toArray(), proj.m);
    }

    @Test
    void projectionParametersAreInTheOrderOfCsHashTable() {
        assertOrder(WcsMap.AST__AIR, new String[] {"theta_b"}, 1);
        assertOrder(WcsMap.AST__SIN, new String[] {"xi", "eta"}, 1, 2);
        assertOrder(WcsMap.AST__SZP, new String[] {"mu", "phi0", "theta0"}, 1, 2, 3);
        assertOrder(WcsMap.AST__AZP, new String[] {"mu", "gamma"}, 1, 2);
        assertOrder(WcsMap.AST__HPX, new String[] {"H", "X"}, 1, 2);
        for (int conic : new int[] {WcsMap.AST__COE, WcsMap.AST__COD, WcsMap.AST__COO, WcsMap.AST__COP}) {
            assertOrder(conic, new String[] {"sigma", "delta"}, 1, 2);
        }
        assertOrder(WcsMap.AST__CEA, new String[] {"lambda"}, 1);
        assertOrder(WcsMap.AST__CYP, new String[] {"mu", "lambda"}, 1, 2);
        assertOrder(WcsMap.AST__BON, new String[] {"theta1"}, 1);
        for (int none : new int[] {WcsMap.AST__ZPN, WcsMap.AST__NCP, WcsMap.AST__GLS, WcsMap.AST__TPN}) {
            assertNull(YamlAsdfLeaf.projection(none));
        }
    }

    @Test
    void anOutputWithNoCoefficients() {
        assertNull(YamlAsdfLeaf.polynomial(writer(), 2, 1, new double[] {2.0, 1.0, 1.0, 0.0}, null, null, null));
        KeyMap zeros = YamlAsdfLeaf.polynomial(writer(), 1, 1, new double[0], null, null, null);
        assertArrayEquals(new double[2], ((KeyMap) zeros.mapGet0A("coefficients")).mapGet1D("data"));
    }

    /** A power too large for a table is refused before the table is made. */
    @Test
    void aPolynomialWithTooLargeATableIsRefused() {
        double[] largest = {1.0, 1.0, 499_999.0, 1.0};
        KeyMap km = YamlAsdfLeaf.polynomial(writer(), 2, 0, largest, null, null, null);
        assertEquals(500_000, ((KeyMap) ((KeyMap) km.mapGet0A("coefficients")).mapGet0A("data")).mapSize() - 1);
        for (double[] powers : new double[][] {{500_000.0, 1.0}, {0.0, 1.0E6}, {2.147483647E9, 2.147483647E9}}) {
            double[] coeffs = {1.0, 1.0, powers[0], powers[1]};
            AstException e = assertThrows(
                    AstException.class, () -> YamlAsdfLeaf.polynomial(writer(), 2, 0, coeffs, null, null, null));
            assertEquals(AstException.AST__YAML, e.getStatus());
            assertEquals(
                    "astWrite(YamlChan): A polynomial whose table of coefficients would hold more than 1000000 "
                            + "values cannot be written.",
                    e.getMsgText());
        }
    }

    @Test
    void onlyANameOfAScalingIsPassedOnByAConcatenate() {
        YamlAsdfWriter.MapRef plain = new YamlAsdfWriter.MapRef(new ZoomMap(1, 3.0));
        KeyMap scaling = YamlAsdfLeaf.concatenate(writer(), plain, plain, null, "AST__DD2R");
        assertEquals(Arrays.asList("AST__DD2R", "AST__DD2R"), Arrays.asList(name(scaling, 0), name(scaling, 1)));
        KeyMap other = YamlAsdfLeaf.concatenate(writer(), plain, scale(), null, "other");
        assertEquals(Arrays.asList(null, null), Arrays.asList(name(other, 0), name(other, 1)));
        assertEquals("other", other.mapGet0C("name"));
    }

    /** What is not written makes what would hold it null too. */
    @Test
    void aTransformHoldingWhatCannotBeWrittenIsNull() {
        for (Object[] p : new Object[][] {
            {scale(), unwritable(), null}, {unwritable(), scale(), null}, {scale(), scale(), unwritable()}
        }) {
            assertNull(YamlAsdfLeaf.compose(writer(), p[0], p[1], p[2], null));
            assertNull(YamlAsdfLeaf.concatenate(writer(), p[0], p[1], p[2], null));
        }
        YamlAsdfWriter.MapRef unit = new YamlAsdfWriter.MapRef(new UnitMap(1));
        assertNull(YamlAsdfLeaf.divide(writer(), unit, unwritable(), null, "d"));
        assertNull(YamlAsdfLeaf.divide(writer(), unwritable(), unit, null, "d"));
        assertNull(YamlAsdfLeaf.divide(writer(), unit, unit, unwritable(), null));
        assertNotNull(YamlAsdfLeaf.divide(writer(), unit, unit, null, null));
    }

    /** C gives the scaling of a null KeyMap its own error for a null pointer. */
    @Test
    void aScaledTransformWithAnUnwritableInverseIsAnError() {
        YamlAsdfWriter.MapRef map = new YamlAsdfWriter.MapRef(new SphMap());
        AstException e = assertThrows(AstException.class, () -> writer().writeMapping(map, unwritable(), null));
        assertEquals(AstException.AST__OBJIN, e.getStatus());
    }

    @Test
    void aProjectionAsdfDoesNotHaveIsGivenNoTag() {
        WcsMap zpn = new WcsMap(2, WcsMap.AST__ZPN, 1, 2);
        KeyMap km = YamlAsdfLeaf.projection(writer(), zpn, null, null);
        assertFalse(km.mapHasKey("YAMLTAG"));
        assertEquals("sky2pix", km.mapGet0C("direction"));
    }

    @Test
    void anUnknownKindOfStandInIsAnInternalError() {
        ZoomMap map = new ZoomMap(1, 2.0);
        map.assocKeyMap().mapPut0C(YamlAsdfCompound.PROXY_TYPE, "other", null);
        AstException e = assertThrows(AstException.class, () -> writer().tree(map));
        assertEquals(AstException.AST__INTER, e.getStatus());
        assertEquals(
                "WriteProxy(YamlChan): KeyMap has unrecognised PROXY_TYPE \"other\" -- was it added to the "
                        + "proxy_writers table? (internal AST programming error)",
                e.getMsgText());
    }
}
