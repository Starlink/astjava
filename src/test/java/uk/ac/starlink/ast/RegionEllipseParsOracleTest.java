package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Translation of Rust {@code tests/test_region_ellipsepars_oracle.rs}: {@link
 * Ellipse#ellipsePars} against C's {@code astEllipsePars} ({@code oracle/region_ellipsepars.json},
 * from {@code tools/oracle_fixtures/region_ellipsepars_probe.c}). The Ellipse {@code form0} is
 * read from C's dump of it in {@code oracle/region_ellipse.json}.
 */
class RegionEllipseParsOracleTest {

    private static Ellipse form1(Frame frame, double[] centre, double[] axes) {
        return new Ellipse(frame, 1, centre, axes, new double[] {0.3}, null);
    }

    private static Ellipse ellipse(String name) {
        switch (name) {
            case "cartesian":
                return form1(new Frame(2), new double[] {1.0, 2.0}, new double[] {2.0, 1.0});
            case "sky":
                return form1(new SkyFrame(), new double[] {1.0, 0.8}, new double[] {0.2, 0.1});
            case "form0":
                for (JsonNode c : ProbeData.load("region_ellipse").get("CASES")) {
                    if (name.equals(c.get(0).textValue())) {
                        return (Ellipse) ChannelText.read(c.get(1).textValue());
                    }
                }
                throw new IllegalStateException("no dump of form0");
            case "zoomed":
                return (Ellipse) ellipse("cartesian").mapRegionInto(new ZoomMap(2, 3.0), new Frame(2));
            default:
                throw new IllegalArgumentException(name);
        }
    }

    private static double[] flat(double[][] p) {
        assertEquals(4, p.length);
        return new double[] {p[0][0], p[0][1], p[1][0], p[1][1], p[1][2], p[2][0], p[2][1], p[3][0], p[3][1]};
    }

    @Test
    void ellipseParsMatchTheCLibrary() {
        int run = 0;
        for (JsonNode c : ProbeData.load("region_ellipsepars").get("CASES")) {
            String name = c.get(0).textValue();
            double[] want = RegionDiscOracleTest.doubles(c.get(1));
            Ellipse e = ellipse(name);
            String dump = ChannelText.dump(e);
            double[][] got = e.ellipsePars();
            CValues.assertCValues(flat(got), want, name);
            for (double[] row : got) {
                row[0] = -99.0;
            }
            CValues.assertCValues(flat(e.ellipsePars()), want, name);
            assertEquals(dump, ChannelText.dump(e), name);
            run++;
        }
        assertEquals(4, run);
    }
}
