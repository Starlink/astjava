package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.RecordingGrf;

/**
 * A grid finishes in bounded time and memory whatever the Mapping and the attributes: over a
 * Mapping that is bad across most of the plot box, and with extreme attributes.
 */
class GridBoundsTest {

    private static final Duration LIMIT = Duration.ofSeconds(60);

    /** A grid over a header with a plot box far larger than the sky it shows. */
    private static Plot widePlot(String head, double half, String attr) {
        return GridFixtures.fixturePlot(head, attr, "", new double[] {-half, -half, half, half});
    }

    /**
     * A grid over a Mapping that is bad across most of the plot box (an all-sky projection in a box
     * far larger than the sky, a projection with an invalid cap) finishes, draws only valid parts, and
     * fails only with an AstException.
     */
    @Test
    void aGridOverAMostlyBadMappingFinishes() {
        Object[][] cases = {
            {"wcsconv/inputs/aitoff.head", 3000.0},
            {"wcsconv/inputs/aitoff.head", 30000.0},
            {"plot/proj/sin.head", 4000.0},
            {"plot/proj/zea.head", 30000.0},
            {"plot/proj/hpx.head", 9000.0},
            {"plot/proj/cop-oblique.head", 9000.0},
            {"plot/proj/tan-oblique.head", 100000.0},
        };
        for (Object[] c : cases) {
            String name = c[0] + " in a box of half-width " + c[1];
            Plot plot = widePlot((String) c[0], (Double) c[1], "Border=0");
            RecordingGrf grf = new RecordingGrf();
            plot.setGrf(grf);
            boolean drew = assertTimeoutPreemptively(LIMIT, () -> {
                try {
                    plot.grid();
                    return true;
                } catch (AstException e) {
                    return false;
                }
            });
            if (drew) {
                int nv = 0;
                int bad = 0;
                for (double[][] poly : grf.polylines()) {
                    double[][] sky = plot.tran2(poly[0].length, poly[0], poly[1], true);
                    for (double v : sky[0]) {
                        nv++;
                        if (v == AstObject.AST__BAD) {
                            bad++;
                        }
                    }
                }
                // The ends of a curve are bisected to the edge of the valid region, so a few of its
                // vertices land just outside it.
                assertTrue(nv > 0, name + ": nothing was drawn");
                assertTrue(5 * bad <= nv, name + ": " + bad + " of " + nv + " vertices are not on the sky");
            }
        }
    }

    /**
     * Extreme attributes are refused or drawn with bounded time and memory: a tolerance far below
     * the least the Plot allows, a gap too small or too large for any grid line, a tick count that
     * would draw millions of marks, and sizes and lengths of the order of the largest numbers.
     */
    @Test
    void extremeAttributesStayBounded() {
        String[][] cases = {
            {"car3", "Tol=1e-30"},
            {"aitoff", "Tol=1e-30,Border=0"},
            {"car3", "MinTick=1000000"},
            {"aitoff", "MinTick=1000000"},
            {"car3", "MinTick=2000000000"},
            {"car3", "MinTick(2)=100000"},
            {"specflux", "MinTick=100000"},
            {"car3", "Gap(1)=1e-300"},
            {"car3", "Gap(1)=1e300"},
            {"car3", "Gap=1e-5"},
            {"car3", "Gap(2)=1e-8"},
            {"specflux", "LogGap(1)=1e-300"},
            {"car3", "Size=1e10"},
            {"aitoff", "Size=1e10"},
            {"car3", "MajTickLen=1e10"},
            {"car3", "MinTickLen=1e300"},
            {"car3", "NumLabGap=1e10"},
            {"car3", "TextLabGap=-1e300"},
            {"car3", "Width=1e10"},
            {"car3", "Digits=1000"},
            {"car3", "Format(1)=%.2000f"},
            {"car3", "LabelAt(1)=1e300,Labelling=interior"},
            {"car3", "Centre(1)=1e300"},
        };
        for (String[] c : cases) {
            Plot plot = PlotDrawTest.gridCasePlot(c[0]);
            plot.set(c[1]);
            plot.setGrf(new RecordingGrf());
            assertTimeoutPreemptively(LIMIT, () -> {
                try {
                    plot.grid();
                } catch (AstException e) {
                    // Refused.
                    assertNotEquals(0, e.getStatus(), c[0] + " " + c[1]);
                }
            });
        }
    }

    /** A MinTick that would draw more tick marks than a grid draws is refused with a message that says so. */
    @Test
    void aMinTickThatDrawsTooManyTicksIsRefused() {
        Plot plot = PlotDrawTest.gridCasePlot("car3");
        plot.set("MinTick=1000000");
        plot.setGrf(new RecordingGrf());
        AstException e = assertThrows(AstException.class, plot::grid);
        assertEquals(AstException.AST__ATTIN, e.getStatus());
        assertTrue(e.getMsgText().contains("tick marks would be drawn on axis 1"), e.getMsgText());
        // A large MinTick within the limit is drawn.
        Plot ok = PlotDrawTest.gridCasePlot("car3");
        ok.set("MinTick=500");
        ok.setGrf(new RecordingGrf());
        ok.grid();
    }
}
