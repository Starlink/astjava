package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * {@link Moc#cellBoundary} against the C library ({@code probes/moc_cell_boundary_probe.c}), which
 * has no such function: the probe transforms the same points of the grid by the Mapping C uses for
 * the boundary of a Moc.
 */
class MocCellBoundaryTest {

    private static final Map<String, String> C = ProbeOutput.load("moc_cell_boundary_probe");

    /** The points of a case's text, one array to an axis. */
    private static double[][] points(String text) {
        String[] lines = text.trim().split("\n", -1);
        double[][] out = new double[2][lines.length];
        for (int i = 0; i < lines.length; i++) {
            String[] words = lines[i].split(" ", -1);
            out[0][i] = Double.parseDouble(words[0]);
            out[1][i] = Double.parseDouble(words[1]);
        }
        return out;
    }

    private static void assertPoints(double[][] want, double[][] got, String what) {
        assertEquals(want[0].length, got[0].length, what);
        for (int axis = 0; axis < 2; axis++) {
            for (int i = 0; i < want[0].length; i++) {
                assertTrue(
                        CValues.cValueEq(got[axis][i], want[axis][i]),
                        what + ": point " + i + " axis " + axis + ": " + got[axis][i] + ", C " + want[axis][i]);
            }
        }
    }

    @Test
    void boundariesMatchTheCLibrary() {
        int checked = 0;
        for (Map.Entry<String, String> e : C.entrySet()) {
            String[] words = e.getKey().split(" ", -1);
            int order = Integer.parseInt(words[1]);
            long npix = Long.parseLong(words[2]);
            double[][] want = points(e.getValue());
            Moc moc = new Moc();
            if ("points".equals(words[0])) {
                assertPoints(want, moc.cellBoundary(order, npix, Integer.parseInt(words[3])), e.getKey());
            } else {
                moc.addCell(Moc.AST__OR, order, npix);
                assertPoints(want, moc.getRegionMesh(true), e.getKey());
            }
            checked++;
        }
        assertEquals(36, checked);
    }

    @Test
    void theCornersAreThoseOfAMocOfTheCell() {
        for (long[] cell : new long[][] {{0, 0}, {3, 500}, {8, 700_000}}) {
            Moc moc = new Moc();
            moc.addCell(Moc.AST__OR, (int) cell[0], cell[1]);
            double[][] mesh = moc.regMesh();
            double[][] corners = moc.cellBoundary((int) cell[0], cell[1], 1);
            assertEquals(4, mesh[0].length);
            for (int k = 0; k < 4; k++) {
                boolean hit = false;
                for (int i = 0; i < 4; i++) {
                    hit |= mesh[0][i] == corners[0][k] && mesh[1][i] == corners[1][k];
                }
                assertTrue(hit, cell[0] + "/" + cell[1] + " corner " + k);
            }
        }
    }

    @Test
    void everyEdgeBeginsAtACorner() {
        Moc moc = new Moc();
        for (int order = 0; order <= 27; order += 9) {
            long n = 1L << (2 * order);
            for (int facet = 0; facet < 12; facet++) {
                for (long k : new long[] {0, n / 3, n / 2, n - 1}) {
                    double[][] corners = moc.cellBoundary(order, facet * n + k, 1);
                    double[][] fine = moc.cellBoundary(order, facet * n + k, 3);
                    assertEquals(12, fine[0].length);
                    for (int i = 0; i < 4; i++) {
                        assertEquals(corners[0][i], fine[0][3 * i]);
                        assertEquals(corners[1][i], fine[1][3 * i]);
                    }
                    for (double ra : fine[0]) {
                        assertTrue(ra >= 0.0 && ra < 2.0 * Math.PI, "RA " + ra);
                    }
                }
            }
        }
    }

    @Test
    void whatIsNotACellIsRefused() {
        Moc moc = new Moc();
        moc.addCell(Moc.AST__OR, 1, 7);
        for (long[] args : new long[][] {{-1, 0, 1}, {28, 0, 1}, {2, -1, 1}, {2, 192, 1}, {2, 0, 0}, {2, 0, -4}}) {
            AstException e =
                    assertThrows(AstException.class, () -> moc.cellBoundary((int) args[0], args[1], (int) args[2]));
            assertEquals(AstException.AST__INVAR, e.getStatus());
        }
        moc.cellBoundary(2, 191, 1);
        assertEquals(1, moc.getMocLength());
        assertArrayEquals(new long[] {1, 7}, moc.getCell(0));
    }
}
