package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static uk.ac.starlink.ast.MappingTestData.fromRows;
import static uk.ac.starlink.ast.MappingTestData.point;
import static uk.ac.starlink.ast.MappingTestData.transformRows;

import org.junit.jupiter.api.Test;

/**
 * Translation of Rust {@code tests/test_normmap.rs} (C's {@code normmap.c} and {@code
 * testnormmap.c}): a NormMap normalises with its Frame in both directions, passes bad values to the
 * Frame, cancels with its inverse, merges with an equal NormMap, becomes a UnitMap when its Frame
 * is a plain Frame, has unit rates, and is written and read back. {@code NormMapProbeTest} holds
 * the values C gives.
 */
class NormMapTest {

    private static final double BAD = AstObject.AST__BAD;

    @Test
    void normmapBasicConstruction() {
        NormMap nm = new NormMap(new SkyFrame());
        assertEquals(2, nm.getNin());
        assertEquals(2, nm.getNout());
        assertTrue(nm.getTranForward());
        assertTrue(nm.getTranInverse());
        assertFalse(nm.getInvert());
    }

    @Test
    void normmapSkyframeNormalisation() {
        NormMap nm = new NormMap(new SkyFrame());
        double[] out = point(transformRows(nm, true, new double[] {3.0 * Math.PI, 0.25}), 0);
        assertTrue(out[0] >= 0.0 && out[0] <= 2.0 * Math.PI, "lon = " + out[0]);
        assertEquals(Math.PI, out[0], 1e-10);
        assertEquals(0.25, out[1], 1e-10);
    }

    @Test
    void normmapForwardEqualsInverse() {
        NormMap nm = new NormMap(new SkyFrame());
        double[] fwd = point(transformRows(nm, true, new double[] {-0.5, 0.3}), 0);
        double[] inv = point(transformRows(nm, false, new double[] {-0.5, 0.3}), 0);
        assertEquals(fwd[0], inv[0], 1e-15);
        assertEquals(fwd[1], inv[1], 1e-15);
    }

    @Test
    void normmapBadValuePropagation() {
        NormMap nm = new NormMap(new SkyFrame());
        double[][] out =
                transformRows(nm, true, new double[] {BAD, 0.5}, new double[] {1.0, BAD}, new double[] {BAD, BAD});
        assertEquals(BAD, point(out, 0)[0]);
        assertEquals(BAD, point(out, 1)[1]);
        assertEquals(BAD, point(out, 2)[0]);
        assertEquals(BAD, point(out, 2)[1]);
    }

    @Test
    void normmapBasicFrameSimplifiesToUnit() {
        Mapping simplified = new NormMap(new Frame(3)).simplify();
        assertInstanceOf(UnitMap.class, simplified);
        assertEquals(3, simplified.getNin());
        assertEquals(3, simplified.getNout());
    }

    @Test
    void normmapInverseCancel() {
        NormMap nm1 = new NormMap(new SkyFrame());
        NormMap nm2 = new NormMap(new SkyFrame());
        nm2.invert();
        assertInstanceOf(UnitMap.class, new CmpMap(nm1, nm2, true).simplify());
    }

    @Test
    void normmapDuplicateElimination() {
        NormMap nm1 = new NormMap(new SkyFrame());
        NormMap nm2 = new NormMap(new SkyFrame());
        assertInstanceOf(NormMap.class, new CmpMap(nm1, nm2, true).simplify());
    }

    @Test
    void normmapEqual() {
        NormMap nm1 = new NormMap(new SkyFrame());
        NormMap nm2 = new NormMap(new SkyFrame());
        assertTrue(nm1.astEqual(nm2));
        NormMap nm3 = new NormMap(new SkyFrame());
        nm3.invert();
        assertFalse(nm1.astEqual(nm3));
        assertFalse(nm1.astEqual(new NormMap(new Frame(2))));
    }

    @Test
    void normmapSerializationRoundtrip() {
        NormMap nm = new NormMap(new SkyFrame());
        String text = ChannelText.dump(nm);
        assertTrue(text.contains("NormMap"));
        assertTrue(text.contains("SkyFrame"));
        Mapping back = (Mapping) ChannelText.read(text);
        assertTrue(nm.astEqual(back));
    }

    @Test
    void normmapRate() {
        NormMap nm = new NormMap(new SkyFrame());
        double[] at = {1.0, 0.5};
        assertEquals(1.0, nm.rate(at, 1, 1));
        assertEquals(1.0, nm.rate(at, 2, 2));
        assertEquals(0.0, nm.rate(at, 1, 2));
        assertEquals(0.0, nm.rate(at, 2, 1));
    }

    @Test
    void normmapInvertedTransform() {
        NormMap nm = new NormMap(new SkyFrame());
        nm.invert();
        assertEquals(Math.PI, point(transformRows(nm, true, new double[] {3.0 * Math.PI, 0.1}), 0)[0], 1e-10);
        assertEquals(Math.PI, point(transformRows(nm, false, new double[] {3.0 * Math.PI, 0.1}), 0)[0], 1e-10);
    }

    @Test
    void normmapMultiplePoints() {
        NormMap nm = new NormMap(new SkyFrame());
        double[][] out = transformRows(
                nm,
                true,
                new double[] {0.0, 0.0},
                new double[] {Math.PI, 0.5},
                new double[] {2.0 * Math.PI + 0.1, -0.3},
                new double[] {-0.1, 0.0});
        assertEquals(0.0, point(out, 0)[0], 1e-10);
        assertEquals(Math.PI, point(out, 1)[0], 1e-10);
        assertEquals(0.1, point(out, 2)[0], 1e-10);
        assertEquals(2.0 * Math.PI - 0.1, point(out, 3)[0], 1e-10);
    }

    /**
     * The NormMap testnormmap.c builds: on a CmpFrame of a SpecFrame and a SkyFrame (C's defaults,
     * wavelength and ICRS), with its axes permuted to the order 3, 1, 2: sky latitude, wavelength,
     * sky longitude.
     */
    static NormMap permutedCmpframeNormmap() {
        CmpFrame f = new CmpFrame(new SpecFrame(), new SkyFrame());
        f.permAxes(new int[] {3, 1, 2});
        return new NormMap(f);
    }

    /**
     * testnormmap.c Errors 1-9: dimensions, both directions defined, cancellation against the
     * inverse, normalisation of a latitude past the pole across the permuted axes, and four copies
     * in series reducing to one.
     */
    @Test
    void normmapOnAPermutedCmpframe() {
        NormMap m = permutedCmpframeNormmap();
        assertEquals(3, m.getNin(), "Error 1");
        assertEquals(3, m.getNout(), "Error 2");
        assertTrue(m.getTranForward(), "Error 3");
        assertTrue(m.getTranInverse(), "Error 4");

        Mapping m2 = (Mapping) m.copy();
        m2.invert();
        assertInstanceOf(UnitMap.class, new CmpMap(m, m2, true).simplify(), "Error 5");

        // Axis 1 is the sky latitude, 2 the wavelength and 3 the longitude: a latitude of 2 rad is
        // past the pole, so it folds to pi - 2 and the longitude moves round by pi.
        double[][] out = m.tranP(1, 3, fromRows(new double[] {2.0, 3.0e4, 1.0}), true, 3);
        assertEquals(1.14159265, out[0][0], 1.0e-6, "Error 6");
        assertEquals(3.0e4, out[1][0], "Error 7");
        assertEquals(4.14159265, out[2][0], 1.0e-6, "Error 8");

        Mapping four = new CmpMap(
                new CmpMap((Mapping) m.copy(), (Mapping) m.copy(), true),
                new CmpMap((Mapping) m.copy(), (Mapping) m.copy(), true),
                true);
        assertInstanceOf(NormMap.class, four.simplify(), "Error 9");
    }

    // ------------------------------------------------------------------
    // Loading (not in the Rust tests)
    // ------------------------------------------------------------------

    private static int loadError(String text) {
        return assertThrows(AstException.class, () -> ChannelText.read(text)).getStatus();
    }

    /**
     * A description without a Frame, or whose Frame has other than one axis per input and output,
     * is refused. The pinned C stores what it reads: without a Frame its transformation fails, and
     * with three inputs and outputs and a 2-axis Frame it transforms, normalising the Frame's two
     * axes, but its merge and split take the NormMap to have two.
     */
    @Test
    void loadingRefusesAMissingOrMismatchedFrame() {
        String noFrame = " Begin NormMap\n    Nin = 2\n IsA Mapping\n End NormMap\n";
        assertEquals(AstException.AST__LDERR, loadError(noFrame));
        String text = ChannelText.dump(new NormMap(new Frame(2)));
        assertEquals(AstException.AST__LDERR, loadError(text.replace("    Nin = 2", "    Nin = 3")));
        assertInstanceOf(NormMap.class, ChannelText.read(text));
    }
}
