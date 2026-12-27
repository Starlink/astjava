package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * The Moc class against the HEALPix and MOC libraries of the CDS, with the tables of C {@code
 * ast_tester/testmoccds.c} ({@code oracle/moc_cds.json}): the cells that hold positions, many of
 * which are on the boundary of a cell, those whose centres are in Circles and Polygons, and the
 * text of a MOC.
 */
class MocCdsTest {

    private static final JsonNode DATA = ProbeData.load("moc_cds");

    private static final double D2R = 0.017453292519943295;

    private static Moc fromString(int order, String text, boolean negate) {
        Moc moc = MocAddTest.ordered(order, -1);
        assertFalse(moc.addMocString(Moc.AST__OR, negate, order, text));
        return moc;
    }

    private static boolean contains(Moc moc, double lon, double lat) {
        double[][] out = moc.tran2(1, new double[] {lon * D2R}, new double[] {lat * D2R}, true);
        return out[0][0] != AstObject.AST__BAD && out[1][0] != AstObject.AST__BAD;
    }

    /** cdshealpix may put a position on a boundary in any of the cells listed for it. */
    @Test
    void eachPositionIsInACellThatHoldsIt() {
        assertEquals(120, DATA.get("POSITIONS").size());
        for (JsonNode p : DATA.get("POSITIONS")) {
            int order = p.get(0).intValue();
            StringBuilder text = new StringBuilder().append(order).append('/');
            for (JsonNode cell : p.get(3)) {
                text.append(cell.longValue()).append(' ');
            }
            double lon = p.get(1).doubleValue();
            double lat = p.get(2).doubleValue();
            assertTrue(contains(fromString(order, text.toString(), false), lon, lat), p.toString());
            assertFalse(contains(fromString(order, text.toString(), true), lon, lat), p.toString());
        }
    }

    private static void assertCells(Region region, JsonNode c, int text) {
        int order = c.get(0).intValue();
        Moc moc = MocAddTest.ordered(order, order);
        moc.addRegion(Moc.AST__OR, region);
        Moc want = fromString(order, c.get(text).textValue(), false);
        assertTrue(moc.astEqual(want), () -> c + " expected, not " + moc.getMocString(false));
    }

    @Test
    void circlesHoldTheCellsWhoseCentresAreInThem() {
        assertEquals(65, DATA.get("CONES").size());
        for (JsonNode c : DATA.get("CONES")) {
            Circle circle = MocAddTest.circle(
                    c.get(1).doubleValue() * D2R,
                    c.get(2).doubleValue() * D2R,
                    c.get(3).doubleValue() * D2R);
            assertCells(circle, c, 4);
        }
    }

    @Test
    void polygonsHoldTheCellsWhoseCentresAreInThem() {
        assertEquals(12, DATA.get("POLYGONS").size());
        for (JsonNode c : DATA.get("POLYGONS")) {
            int n = c.get(1).size() / 2;
            double[] x = new double[n];
            double[] y = new double[n];
            for (int i = 0; i < n; i++) {
                x[i] = c.get(1).get(2 * i).doubleValue() * D2R;
                y[i] = c.get(1).get(2 * i + 1).doubleValue() * D2R;
            }
            assertCells(new Polygon(MocAddTest.sky("ICRS"), n, x, y, null), c, 2);
        }
    }

    @Test
    void theTextOfCdsMocIsTheMocOfTheCircle() {
        Moc moc = MocAddTest.ordered(3, 3);
        moc.addRegion(Moc.AST__OR, MocAddTest.circle(123.4 * D2R, -56.7 * D2R, 25.0 * D2R));
        assertNotEquals(0, moc.getMocLength());
        Moc read = new Moc();
        assertFalse(read.addMocString(Moc.AST__OR, false, -1, DATA.get("ASCII").textValue()));
        assertTrue(moc.astEqual(read));
        read = new Moc();
        assertTrue(read.addMocString(Moc.AST__OR, false, -1, DATA.get("JSON").textValue()));
        assertTrue(moc.astEqual(read));
        String text = moc.getMocString(false);
        assertFalse(text.contains(","), text);
        read = new Moc();
        read.addMocString(Moc.AST__OR, false, -1, text);
        assertTrue(moc.astEqual(read));
    }
}
