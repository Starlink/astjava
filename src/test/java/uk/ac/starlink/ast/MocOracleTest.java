package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Translation of Rust {@code tests/test_region_moc_oracle.rs}: Mocs built cell by cell, one whose
 * MaxOrder needs 8 byte values, one in Galactic coordinates and an empty one, against C ({@code
 * oracle/region_moc.json}, from {@code tools/oracle_fixtures/region_moc_probe.c}).
 */
class MocOracleTest {

    private static final JsonNode DATA = ProbeData.load("region_moc");

    /** The Moc the probe builds from cells at orders 0 to 2, by each way of combining them. */
    static Moc low() {
        Moc moc = new Moc();
        moc.addCell(Moc.AST__OR, 2, 37);
        moc.addCell(Moc.AST__OR, 1, 3);
        moc.addCell(Moc.AST__OR, 2, 100);
        moc.addCell(Moc.AST__XOR, 1, 25);
        moc.addCell(Moc.AST__XOR, 2, 101);
        moc.addCell(Moc.AST__AND, 2, 13);
        moc.addCell(Moc.AST__OR, 0, 7);
        moc.addCell(Moc.AST__AND, 2, 30);
        return moc;
    }

    /** The Moc the probe builds for {@code name}. */
    private static Moc built(String name) {
        Moc moc;
        switch (name) {
            case "low":
                return low();
            case "high":
                moc = new Moc();
                moc.addCell(Moc.AST__OR, 15, 1234567890L);
                moc.addCell(Moc.AST__OR, 10, 5);
                moc.addCell(Moc.AST__OR, 3, 700);
                return moc;
            case "galactic":
                moc = low();
                moc.set("System=Galactic");
                return moc;
            case "empty":
                return new Moc();
            default:
                throw new IllegalArgumentException("no case " + name);
        }
    }

    @Test
    void cellsMatchC() {
        int checked = 0;
        for (JsonNode c : DATA.get("CASES")) {
            String name = c.get(0).textValue();
            Moc moc = built(name);
            assertEquals(c.get(3).intValue(), moc.getMocLength(), name + ": MocLength");
            assertEquals(c.get(4).intValue(), moc.getMocType(), name + ": MocType");
            assertEquals(ProbeData.toDouble(c.get(5)), moc.getMocArea(), name + ": MocArea");
            JsonNode cells = c.get(6);
            for (int i = 0; i < cells.size(); i++) {
                long[] want = {
                    cells.get(i).get(0).longValue(), cells.get(i).get(1).longValue()
                };
                assertArrayEquals(want, moc.getCell(i), name + ": cell " + i);
            }
            checked++;
        }
        assertEquals(4, checked);
    }

    /** Checks points, each a pair in {@code want}, one array to an axis in {@code got}. */
    private static void assertPoints(JsonNode want, double[][] got, String what) {
        assertEquals(want.size(), got[0].length, what + ": number of points");
        for (int i = 0; i < want.size(); i++) {
            for (int axis = 0; axis < 2; axis++) {
                double w = ProbeData.toDouble(want.get(i).get(axis));
                double g = got[axis][i];
                assertTrue(CValues.cValueEq(g, w), what + ": point " + i + " axis " + axis + ": " + g + ", C " + w);
            }
        }
    }

    @Test
    void positionsAndBoundariesMatchC() {
        JsonNode grid = DATA.get("GRID");
        double[] x = new double[grid.size()];
        double[] y = new double[grid.size()];
        for (int i = 0; i < x.length; i++) {
            x[i] = ProbeData.toDouble(grid.get(i).get(0));
            y[i] = ProbeData.toDouble(grid.get(i).get(1));
        }
        for (JsonNode c : DATA.get("CASES")) {
            String name = c.get(0).textValue();
            Moc moc = built(name);
            assertPoints(c.get(7), moc.tran2(x.length, x, y, true), name + ": grid");
            assertPoints(c.get(9), moc.getRegionMesh(true), name + ": mesh");
            double[][] bounds = moc.getRegionBounds();
            for (int i = 0; i < 4; i++) {
                double w = ProbeData.toDouble(c.get(10).get(i));
                assertTrue(CValues.cValueEq(bounds[i / 2][i % 2], w), name + ": bound " + i);
            }
            moc.negate();
            assertPoints(c.get(8), moc.tran2(x.length, x, y, true), name + ": negated grid");
        }
    }

    @Test
    void overlapWithACircleMatchesC() {
        SkyFrame icrs = new SkyFrame();
        icrs.setSystem("ICRS");
        Moc moc = low();
        Circle circle = new Circle(icrs, 1, new double[] {1.2, 0.3}, new double[] {0.6}, null);
        assertEquals(DATA.get("OVERLAP_MOC_CIRCLE").intValue(), moc.overlap(circle));
        assertEquals(DATA.get("OVERLAP_CIRCLE_MOC").intValue(), circle.overlap(moc));
    }

    @Test
    void pinsMatchC() {
        Moc moc = low();
        double[][] mesh = moc.regMesh();
        int n = mesh[0].length;
        double[][] pins = new double[2][n + 1];
        for (int i = 0; i < n; i++) {
            pins[0][i] = mesh[0][n - 1 - i];
            pins[1][i] = mesh[1][n - 1 - i];
        }
        pins[0][n] = 3.0;
        pins[1][n] = -1.4;
        boolean[] mask = new boolean[n + 1];
        assertEquals(DATA.get("PINS_RESULT").booleanValue(), moc.regPins(pins, null, mask));
        JsonNode want = DATA.get("PINS_MASK");
        assertEquals(want.size(), mask.length);
        for (int i = 0; i < mask.length; i++) {
            assertEquals(want.get(i).booleanValue(), mask[i], "pin " + i);
        }
    }

    @Test
    void dumpsMatchC() {
        for (JsonNode c : DATA.get("CASES")) {
            String name = c.get(0).textValue();
            assertEquals(c.get(1).textValue(), ChannelText.dump(built(name)), name);
            assertEquals(
                    c.get(2).textValue(),
                    ChannelText.dump(ChannelText.read(c.get(1).textValue())),
                    name + ": read back");
        }
    }

    @Test
    void fullDumpsMatchC() throws IOException {
        for (JsonNode c : DATA.get("FULL_DUMPS")) {
            String name = c.get(0).textValue();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Channel ch = new Channel(null, out);
            ch.setFull(1);
            ch.write(built(name));
            assertEquals(c.get(1).textValue(), new String(out.toByteArray(), StandardCharsets.UTF_8), name);
        }
    }

    @Test
    void testCellMatchesC() {
        Moc moc = low();
        for (JsonNode c : DATA.get("TEST_CELLS")) {
            assertEquals(
                    c.get(3).booleanValue(),
                    moc.testCell(
                            c.get(0).intValue(), c.get(1).longValue(), c.get(2).booleanValue()),
                    c.toString());
        }
    }

    @Test
    void errorsMatchC() {
        Moc moc = low();
        AstException e = assertThrows(AstException.class, () -> moc.addCell(Moc.AST__OR, 3, 5));
        assertEquals(DATA.get("CELL_ORDER").intValue(), e.getStatus());
        e = assertThrows(AstException.class, () -> moc.setMaxOrder(3));
        assertEquals(DATA.get("MAX_ORDER_SET").intValue(), e.getStatus());
    }

    /** What moc.c {@code astLoadMoc} refuses. */
    @Test
    void anIllFormedDescriptionIsRefused() {
        String good = DATA.get("CASES").get(0).get(1).textValue();
        String[][] changes = {
            {"NRange = 5", "NRange = -1"},
            {"    MaxOrder = 2 \t# Maximum HEALPix order\n", ""},
            {"NRange = 5", "NRange = 6"},
            {"I0 = 12", "J0 = -1"},
            {"K4 = 127", "K4 = 192"},
            {"I4 = 112", "I4 = 128"},
            {"I1 = 14", "I1 = 12"},
        };
        for (String[] change : changes) {
            String text = good.replace(change[0], change[1]);
            AstException e = assertThrows(AstException.class, () -> ChannelText.read(text), change[1]);
            assertEquals(AstException.AST__LDERR, e.getStatus(), change[1]);
        }
        AstException e =
                assertThrows(AstException.class, () -> ChannelText.read(good.replace("MaxOrder = 2", "MaxOrder = 28")));
        assertEquals(AstException.AST__INVAR, e.getStatus());
    }
}
