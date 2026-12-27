package uk.ac.starlink.ast.demo;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** The cases of the 3-D tab. */
class Cases3DTest {

    @Test
    void theCasesAreTheGridsOfTheFixtures() throws Exception {
        List<Case3D> cases = Cases3D.load(Fixtures.locate());
        assertEquals(
                Arrays.asList(
                        "test1", "rootcorner0", "rootcorner1", "rootcorner2", "rootcorner3", "rootcorner4",
                        "rootcorner5", "rootcorner6", "rootcorner7", "planes", "ignored", "ticks", "ticks_interior",
                        "cube", "bigbox"),
                cases.stream().map(Case3D::name).collect(Collectors.toList()));
        for (Case3D c : cases) {
            assertTrue(c.cSvg().startsWith("<?xml"), c.name());
            assertTrue(c.cSvg().trim().endsWith("</svg>"), c.name());
            // The colours of C's module are changed to PGPLOT's: 1 is white and 2 red.
            assertTrue(c.cSvg().contains("fill=\"#ffffff\""), c.name());
            assertFalse(c.cSvg().contains("#ffff00"), c.name());
            assertEquals("planes".equals(c.name()), c.cSvg().contains("#ff0000"), c.name());
            assertTrue(c.frame().getNaxes() > 2, c.name());
        }
        Case3D big = Cases3D.named(cases, "bigbox");
        assertArrayEquals(new float[] {0, 0, 0, 100, 100, 100}, big.graphicsBox());
        assertArrayEquals(new double[] {0, 0, 0, 200, 100, 1600}, big.baseBox());
        assertTrue(Cases3D.named(cases, "cube").cSvg().contains(">Right ascension</text>"));
        assertEquals("RootCorner=ULU", Cases3D.named(cases, "rootcorner5").attributes());
    }

    @Test
    void anUnknownNameListsTheCases() throws Exception {
        List<Case3D> cases = Cases3D.load(Fixtures.locate());
        DrawException e = assertThrows(DrawException.class, () -> Cases3D.named(cases, "nosuch"));
        assertTrue(e.getMessage().contains("nosuch") && e.getMessage().contains("ticks_interior"), e.getMessage());
    }
}
