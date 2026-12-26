package uk.ac.starlink.ast.testsupport;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class OracleFileTest {

    private static List<OracleSection> load(String name) {
        return OracleFile.parse(Fixtures.root().resolve("oracle").resolve(name));
    }

    /** The forward section of {@code headers.oracle} for the header {@code path}. */
    private static OracleSection forwardSection(String path) {
        return load("headers.oracle").stream()
                .filter(s -> s.forward && path.equals(s.path))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no forward section for " + path));
    }

    @Test
    void sectionCounts() {
        assertEquals(454, load("headers.oracle").size());
        assertEquals(402, load("framesets.oracle").size());
        assertEquals(1726, load("simplify_fixtures.oracle").size());
    }

    @Test
    void aCelestialHeaderSection() {
        OracleSection s = forwardSection("plot/proj/air-oblique.head");
        assertEquals(2, s.nin);
        assertEquals(2, s.nout);
        assertTrue(s.forward);
        assertArrayEquals(new double[] {1, 1, 2.9762359972522154, -0.427762010016122}, s.rows[0], 0.0);
        assertEquals(1e-7, s.rtol, 0.0);
        assertEquals(1e-7, s.atol, 0.0);
        assertEquals(1e-9, s.equivRtol, 0.0);
        assertEquals(1e-9, s.equivAtol, 0.0);
        assertEquals(1e-6, s.rtripRtol, 0.0);
        assertEquals(0.05, s.rtripAtol, 0.0);
    }

    @Test
    void badTokenAndDirection() {
        List<OracleSection> secs = OracleFile.parseText(
                "# tol: rtol=1e-07 atol=1e-07  equiv_rtol=1e-09 equiv_atol=1e-09  rtrip_rtol=1e-06 rtrip_atol=0.05\n"
                        + "[a.map  nin=1 nout=2 dir=inverse]\n"
                        + " 4 5  BAD\n",
                "test");
        assertEquals(1, secs.size());
        assertFalse(secs.get(0).forward);
        assertEquals(CValues.BAD, secs.get(0).rows[0][2], 0.0);
    }

    @Test
    void malformedRowIsAnError() {
        assertThrows(
                IllegalArgumentException.class,
                () -> OracleFile.parseText(
                        "# tol: rtol=1 atol=1 equiv_rtol=1 equiv_atol=1 rtrip_rtol=1 rtrip_atol=1\n"
                                + "[a.map  nin=1 nout=2 dir=forward]\n 4 5\n",
                        "test"));
    }

    /**
     * The {@code # axes:} line C writes straight after the header of a FrameSet's forward section
     * gives the kind and unit of each output axis; a section without one has none.
     */
    @Test
    void anAxesLineAfterASectionIsReadAsItsAxisKinds() {
        List<OracleSection> secs = OracleFile.parseText(
                "# tol: rtol=1 atol=1 equiv_rtol=1 equiv_atol=1 rtrip_rtol=1 rtrip_atol=1\n"
                        + "[a.head  nin=2 nout=3 dir=forward]\n"
                        + "# axes: lonoff|rad latoff|rad other|um______\n"
                        + " 1 2  3 4 5\n"
                        + "[a.head  nin=3 nout=2 dir=inverse]\n"
                        + " 3 4 5  1 2\n",
                "test");
        assertEquals(2, secs.size());
        assertEquals(Arrays.asList("lonoff", "latoff", "other"), secs.get(0).axisKinds);
        assertEquals(Arrays.asList("rad", "rad", "um______"), secs.get(0).axisUnits);
        assertEquals(1, secs.get(0).npoint());
        assertTrue(secs.get(1).axisKinds.isEmpty());
        assertTrue(secs.get(1).axisUnits.isEmpty());

        // The committed oracles: the section of a celestial header.
        OracleSection sky = forwardSection("plot/proj/air-oblique.head");
        assertEquals(Arrays.asList("lon", "lat"), sky.axisKinds);
        assertEquals(Arrays.asList("rad", "rad"), sky.axisUnits);
        // C writes the line for the forward section of every fixture that loads as a FrameSet.
        int withAxes = 0;
        for (String name : Arrays.asList("headers.oracle", "framesets.oracle", "simplify_fixtures.oracle")) {
            for (OracleSection s : load(name)) {
                if (!s.axisKinds.isEmpty()) {
                    assertTrue(s.forward, s.toString());
                    assertEquals(s.nout, s.axisKinds.size(), s.toString());
                    withAxes++;
                }
            }
        }
        assertEquals(227 + 176 + 4, withAxes);
    }

    @Test
    void misplacedOrMalformedAxesLinesAreErrors() {
        String tol = "# tol: rtol=1 atol=1 equiv_rtol=1 equiv_atol=1 rtrip_rtol=1 rtrip_atol=1\n";
        for (String body : Arrays.asList(
                "# axes: lon|rad\n[a.head  nin=1 nout=1 dir=forward]\n 1 2\n",
                "[a.head  nin=1 nout=1 dir=forward]\n 1 2\n# axes: lon|rad\n",
                "[a.head  nin=1 nout=2 dir=forward]\n# axes: lon|rad\n",
                "[a.head  nin=1 nout=1 dir=forward]\n# axes: lon\n",
                "[a.head  nin=1 nout=1 dir=forward]\n# axes: lon|\n",
                "[a.head  nin=1 nout=1 dir=forward]\n# axes: lon|rad\n# axes: lon|rad\n")) {
            assertThrows(IllegalArgumentException.class, () -> OracleFile.parseText(tol + body, "test"), body);
        }
    }

    @Test
    void fixturesReadReturnsText() {
        assertTrue(Fixtures.read("oracle/headers.oracle").startsWith("# transform oracle"));
    }
}
