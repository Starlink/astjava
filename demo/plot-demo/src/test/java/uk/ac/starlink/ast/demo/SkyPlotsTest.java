package uk.ac.starlink.ast.demo;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.Circle;
import uk.ac.starlink.ast.SkyFrame;

/** Where a region's picture is centred, its projection and scale, and its outline. */
class SkyPlotsTest {

    private static List<StcsCase> cases;

    @BeforeAll
    static void load() throws Exception {
        cases = StcsCases.load(Fixtures.locate());
    }

    static SkyDocument doc(String name) throws DrawException {
        return SkyDocument.read(StcsCases.named(cases, name).text());
    }

    private static Circle circle(double ra, double dec, double radius) {
        SkyFrame icrs = new SkyFrame();
        icrs.setSystem("ICRS");
        return new Circle(
                icrs,
                1,
                new double[] {Math.toRadians(ra), Math.toRadians(dec)},
                new double[] {Math.toRadians(radius)},
                null);
    }

    @Test
    void theProjectionFollowsTheExtent() {
        assertEquals("TAN", SkyPlots.projection(new double[] {0, 0, 5}));
        assertEquals("ZEA", SkyPlots.projection(new double[] {0, 0, 60}));
        assertEquals("AIT", SkyPlots.projection(new double[] {0, 0, 200}));
        assertEquals("AIT", SkyPlots.projection(null));
    }

    @Test
    void theExtentIsTwiceTheLargestRadiusAboutTheCentre() throws Exception {
        // Ellipse ICRS 10 20 4 2 30.
        double[] e = SkyPlots.extent(doc("ellipse").region());
        assertArrayEquals(new double[] {10, 20}, Arrays.copyOf(e, 2), 0.01);
        assertEquals(8.0, e[2], 0.05);
        // Circles spread over 70 degrees of right ascension.
        assertEquals(137.0, SkyPlots.extent(doc("compound-with-time").region())[2], 0.5);
        assertNull(SkyPlots.extent(doc("allsky").region()));
        assertNull(SkyPlots.extent(doc("timeinterval-allsky").region()));
    }

    @Test
    void aRegionAcrossZeroOrAPoleIsCentredOnItself() {
        double[] e = SkyPlots.extent(circle(1, 0, 3));
        assertEquals(0.0, Math.IEEEremainder(e[0] - 1, 360), 0.5);
        assertEquals(6.0, e[2], 0.5);
        e = SkyPlots.extent(circle(30, 89.5, 1));
        assertEquals(89.5, e[1], 0.01);
        assertEquals(2.0, e[2], 0.1);
        assertEquals("TAN", SkyPlots.projection(e));
    }

    @Test
    void aHemisphereHasNoCentre() throws Exception {
        assertFalse(SkyPlots.isWholeSky(circle(0, 0, 90)));
        assertNull(SkyPlots.extent(circle(0, 0, 90)));
        assertTrue(SkyPlots.isWholeSky(doc("allsky").region()));
    }

    @Test
    void theProjectionOfTheRegionsNearASwitch() throws Exception {
        for (String name : new String[] {"compound-union", "adass2010-figure1", "adass2010-figure1-nobox"}) {
            assertEquals("ZEA", SkyPlots.projection(SkyPlots.extent(doc(name).region())), name);
        }
        for (String name : new String[] {"two-axis-box", "position-interval", "position-interval-fillfactor"}) {
            assertEquals("TAN", SkyPlots.projection(SkyPlots.extent(doc(name).region())), name);
        }
    }

    private static double card(double[] extent, String key) {
        for (String card : SkyPlots.header(extent)) {
            if (card.startsWith(key)) {
                return Double.parseDouble(card.substring(10).trim());
            }
        }
        throw new AssertionError(key);
    }

    @Test
    void theHeaderHoldsTheRegionInFourFifthsOfItsWidth() throws Exception {
        assertEquals(0.36, card(null, "CDELT2"), 0.0);
        assertEquals(0.0, card(null, "CRVAL1"), 0.0);
        assertEquals(0.075, card(new double[] {0, 0, 60}, "CDELT2"), 1e-15);
        assertEquals(-0.075, card(new double[] {0, 0, 60}, "CDELT1"), 1e-15);
        for (String name : new String[] {"circle-arcsec", "position"}) {
            double[] e = SkyPlots.extent(doc(name).region());
            assertTrue(e[2] < SkyPlots.MIN_EXTENT, name);
            assertEquals(SkyPlots.MIN_EXTENT / 0.8 / SkyPlots.IMAGE_SIZE, card(e, "CDELT2"), 1e-12, name);
        }
    }

    @Test
    void everyDocumentHasAnOutlineOrAMarkUnlessItIsTheWholeSky() throws Exception {
        for (StcsCase c : cases) {
            SkyDocument d = SkyDocument.read(c.text());
            SkyPicture picture = new SkyPicture(c, d);
            SkyPicture.Layers layers = picture.layers(SkyPicture.Settings.NONE);
            assertEquals("", layers.message(), c.name());
            if ("position".equals(c.name())) {
                assertEquals(1, layers.marks().size());
                assertNull(layers.outline().getCurrentPoint());
            } else {
                boolean whole = SkyPlots.extent(d.region()) == null;
                assertEquals(whole, layers.outline().getCurrentPoint() == null, c.name());
                assertTrue(layers.marks().isEmpty(), c.name());
            }
            assertNotNull(picture.grid());
        }
    }
}
