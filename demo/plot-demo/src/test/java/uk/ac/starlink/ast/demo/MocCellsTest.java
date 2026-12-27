package uk.ac.starlink.ast.demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.geom.Rectangle2D;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.FrameSet;
import uk.ac.starlink.ast.Moc;

/** The cells of a Moc as shapes, and the comparison with the CDS's Mocs. */
class MocCellsTest {

    private static List<StcsCase> cases;

    @BeforeAll
    static void load() throws Exception {
        cases = StcsCases.load(Fixtures.locate());
    }

    private static SkyDocument doc(String name) throws DrawException {
        return SkyDocument.read(StcsCases.named(cases, name).text());
    }

    private static FrameSet grid(SkyDocument d) throws DrawException {
        return SkyPlots.grid(SkyPlots.extent(d.region()));
    }

    private static Moc moc(String text) {
        return MocCells.parse(text);
    }

    @Test
    void anEdgeHasFromTwoToSixteenParts() {
        assertEquals(2, MocCells.subdivision(8, 8));
        assertEquals(4, MocCells.subdivision(8, 6));
        assertEquals(16, MocCells.subdivision(8, 0));
        assertEquals(2, MocCells.subdivision(3, 5));
    }

    @Test
    void everyCellOfADocumentIsThere() throws Exception {
        for (StcsCase c : cases) {
            SkyDocument d = doc(c.name());
            Moc moc = MocCells.build(d.region(), 8, true);
            List<MocCells.Cell> cells = MocCells.of(grid(d), moc, 8);
            assertEquals(moc.getMocLength(), cells.size(), c.name());
            if ("polygon".equals(c.name())) {
                assertEquals(154, cells.size());
            } else if ("adass2010-figure1-nobox".equals(c.name())) {
                assertEquals(1525, cells.size());
            }
        }
    }

    @Test
    void everyCellOfASmallCircleInThePictureIsFilled() throws Exception {
        for (String name : new String[] {"stcs-ex1", "teb-timescale"}) {
            SkyDocument d = doc(name);
            FrameSet grid = grid(d);
            List<MocCells.Cell> cells = MocCells.of(grid, MocCells.build(d.region(), 8, true), 8);
            assertTrue(cells.stream().anyMatch(c -> c.order() < 8), name);
            for (MocCells.Cell c : cells) {
                double[][] at = grid.tranP(c.sky()[0].length, 2, c.sky(), false, 2);
                boolean inside = true;
                for (int i = 0; i < at[0].length; i++) {
                    inside &= SkyPlots.IMAGE.contains(at[0][i], at[1][i]);
                }
                assertTrue(c.outline() != null || (c.order() == 8 && !inside), name + " " + c.order() + "/" + c.npix());
            }
        }
    }

    @Test
    void theWholeSkyIsTwelveCellsSomeCutByTheEdge() throws Exception {
        Moc sky = moc(StcsCases.named(cases, "allsky").cdsOverlap());
        List<MocCells.Cell> cells = MocCells.of(grid(doc("allsky")), sky, 8);
        assertEquals(12, cells.size());
        long cut = cells.stream().filter(c -> c.outline() == null).count();
        assertTrue(cut > 0 && cut < 12, cut + " cut");
        for (MocCells.Cell c : cells) {
            assertEquals(64, c.sky()[0].length);
        }
        // On the picture of a small region the same cells all reach beyond it.
        for (MocCells.Cell c : MocCells.of(grid(doc("ellipse")), sky, 8)) {
            assertNull(c.outline());
        }
    }

    @Test
    void anOutlineIsInThePicture() throws Exception {
        SkyDocument d = doc("polygon");
        for (MocCells.Cell c : MocCells.of(grid(d), MocCells.build(d.region(), 8, true), 8)) {
            if (c.outline() != null) {
                Rectangle2D b = c.outline().getBounds2D();
                assertTrue(SkyPlots.IMAGE.contains(b), b.toString());
            }
        }
    }

    @Test
    void anEmptyMocHasAReason() throws Exception {
        Object[][] expected = {
            {"position", 8, true, "point"},
            {"allsky", 8, true, "whole sky"},
            {"timeinterval-allsky", 8, true, "whole sky"},
            {"circle-error-range", 4, false, "at this order"},
        };
        for (Object[] e : expected) {
            SkyDocument d = doc((String) e[0]);
            Moc moc = MocCells.build(d.region(), (Integer) e[1], (Boolean) e[2]);
            assertEquals(0, moc.getMocLength(), (String) e[0]);
            String reason = MocCells.emptyReason(d.region(), moc);
            assertTrue(reason.contains((String) e[3]), reason);
        }
        SkyDocument d = doc("circle-error-range");
        Moc moc = MocCells.build(d.region(), 8, false);
        assertEquals(25, moc.getMocLength());
        assertEquals("", MocCells.emptyReason(d.region(), moc));
    }

    private static void assertOutside(String ast, String fullin, String overlap, String missing, String beyond) {
        Moc[] got = MocCells.outside(moc(ast), moc(fullin), moc(overlap));
        assertEquals(missing, got[0].getMocLength() == 0 ? "" : got[0].getMocString(false).trim());
        assertEquals(beyond, got[1].getMocLength() == 0 ? "" : got[1].getMocString(false).trim());
    }

    @Test
    void theCellsOutsideTheLimitsAreFound() {
        assertOutside("8/100", "8/100", "8/100-102", "", "");
        assertOutside("8/100 200", "8/100 101", "8/100-102", "8/101", "8/200");
        // No cell need be inside a small region.
        assertOutside("8/100", "8/", "8/100-102", "", "");
        assertOutside("8/", "8/100", "8/100-102", "8/100", "");
    }

    @Test
    void everyMocIsWithinTheLimitsButThoseOfTheWholeSky() throws Exception {
        int checked = 0;
        for (StcsCase c : cases) {
            if (c.mocOrder() >= 0) {
                SkyDocument d = doc(c.name());
                Moc ast = MocCells.build(d.region(), c.mocOrder(), true);
                Moc[] outside = MocCells.outside(ast, moc(c.cdsFullin()), moc(c.cdsOverlap()));
                assertEquals(SkyPlots.isWholeSky(d.region()) ? 12 : 0, outside[0].getMocLength(), c.name());
                assertEquals(0, outside[1].getMocLength(), c.name());
                checked++;
            }
        }
        assertEquals(20, checked);
    }

    private static String[] run(String... args) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = PlotDemo.command(args, new PrintStream(out, true, "UTF-8"), new PrintStream(err, true, "UTF-8"));
        return new String[] {String.valueOf(code), out.toString("UTF-8"), err.toString("UTF-8")};
    }

    @Test
    void theCommandPrintsAMoc() throws Exception {
        String[] got = run("moc", "polygon", "8");
        assertEquals("0", got[0], got[2]);
        assertEquals(MocCells.build(doc("polygon").region(), 8, true).getMocString(false), got[1].trim());
        got = run("moc", "nosuch", "8");
        assertEquals("1", got[0]);
        assertTrue(got[2].contains("nosuch") && got[2].contains("polygon"), got[2]);
        assertEquals("1", run("moc", "polygon", "99")[0]);
        assertEquals("1", run("moc", "polygon", "x")[0]);
        assertEquals("1", run("moc")[0]);
    }
}
