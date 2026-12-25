package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Translation of Rust {@code tests/test_region_disc_oracle.rs}: {@link Region#getRegionDisc}
 * against C's {@code astGetRegionDisc} ({@code oracle/region_disc.json}, from {@code
 * tools/oracle_fixtures/region_disc_probe.c}). C leaves the centre it is given as it was when the
 * Region is unbounded; here it is bad.
 */
class RegionDiscOracleTest {

    private static final double BAD = AstObject.AST__BAD;

    private static final JsonNode DATA = ProbeData.load("region_disc");

    private static Region region(String name) {
        Frame f2 = new Frame(2);
        switch (name) {
            case "box":
            case "negated_box":
                Box box = new Box(f2, 1, new double[] {0.0, 0.0}, new double[] {20.0, 10.0}, null);
                if ("negated_box".equals(name)) {
                    box.negate();
                }
                return box;
            case "sky_circle":
                return new Circle(new SkyFrame(), new double[] {1.0, 1.2}, 0.01, null);
            case "box_6_8":
                return new Box(f2, 1, new double[] {0.0, 0.0}, new double[] {6.0, 8.0}, null);
            case "circle_7":
                return new Circle(f2, new double[] {3.0, 4.0}, 7.0, null);
            case "pointlist_3":
                return new PointList(f2, 3, new double[][] {{0.0, 3.0, 0.0}, {0.0, 0.0, 4.0}}, null);
            case "sky_polygon":
                return PolygonTest.poly(new SkyFrame(), null, 0.0, 0.2, 1.0, 0.2, 1.0, 0.8, 0.0, 0.8);
            case "null_region":
                return new NullRegion(f2, null);
            case "sky_ellipse":
                return (Region) ChannelText.read(DATA.get("SKY_ELLIPSE").textValue());
            case "half_plane":
                return new Interval(f2, new double[] {0.0, BAD}, new double[] {BAD, BAD}, null);
            case "three_d_box":
                return new Box(new Frame(3), 1, new double[3], new double[] {1.0, 1.0, 1.0}, null);
            default:
                throw new IllegalArgumentException(name);
        }
    }

    @Test
    void discsMatchTheCLibrary() {
        int run = 0;
        for (JsonNode c : DATA.get("CASES")) {
            String name = c.get(0).textValue();
            JsonNode want = c.get(1).get("value");
            Region reg = region(name);
            String dump = ChannelText.dump(reg);
            if ("Err".equals(c.get(1).get("variant").textValue())) {
                AstException e = assertThrows(AstException.class, reg::getRegionDisc, name);
                assertEquals("AST__" + want.textValue().toUpperCase(Locale.ROOT), e.getStatusName(), name);
            } else {
                double[][] disc = reg.getRegionDisc();
                assertEquals(2, disc.length, name);
                CValues.assertCValues(new double[] {disc[0][0], disc[0][1], disc[1][0]}, doubles(want), name);
                disc[0][0] = -99.0;
                disc[1][0] = -99.0;
                double[][] again = reg.getRegionDisc();
                CValues.assertCValues(new double[] {again[0][0], again[0][1], again[1][0]}, doubles(want), name);
            }
            assertEquals(dump, ChannelText.dump(reg), name);
            run++;
        }
        assertEquals(11, run);
    }

    @Test
    void aHalfPlaneHasNoDisc() {
        double[][] disc = region("half_plane").getRegionDisc();
        assertArrayEquals(new double[] {BAD, BAD}, disc[0]);
        assertArrayEquals(new double[] {BAD}, disc[1]);
    }

    static double[] doubles(JsonNode n) {
        double[] out = new double[n.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = ProbeData.toDouble(n.get(i));
        }
        return out;
    }

    /** The disc of a negated NullRegion is C's error, but the Region stays negated, which C's does not. */
    @Test
    void aFailedDiscLeavesTheRegionNegated() {
        Region reg = new NullRegion(new Frame(2), null);
        reg.setNegated(true);
        AstException e = assertThrows(AstException.class, reg::getRegionDisc);
        assertEquals(AstException.AST__INTER, e.getStatus());
        assertTrue(reg.getNegated());
    }
}
