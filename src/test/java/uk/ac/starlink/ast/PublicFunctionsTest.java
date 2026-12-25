package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Rectangle;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * Tests of the arguments of the public methods that jniast lacks and C has: that a wrong one is
 * refused with a status, and that what a method returns is the caller's own.
 */
class PublicFunctionsTest {

    private static void assertStatus(int status, Executable call) {
        AstException e = assertThrows(AstException.class, call);
        assertEquals(status, e.getStatus(), e.getMessage());
    }

    private static PolyMap cubic() {
        return new PolyMap(1, 1, 2, new double[] {1.0, 1.0, 1.0, 0.1, 1.0, 3.0}, 0, null);
    }

    @Test
    void aPointWithTooFewCoordinatesIsRefused() {
        Circle circle = new Circle(new Frame(2), new double[] {0.0, 0.0}, 1.0, null);
        assertTrue(circle.pointInRegion(new double[] {0.1, 0.1}));
        assertFalse(circle.pointInRegion(new double[] {2.0, 0.1}));
        assertStatus(AstException.AST__DIMIN, () -> circle.pointInRegion(new double[1]));
    }

    @Test
    void normPointsChecksItsCounts() {
        Frame frame = new Frame(2);
        double[][] in = {{1.0, 2.0}, {3.0, 4.0}};
        assertArrayEquals(in, frame.normPoints(2, 2, in, false, 2));
        assertStatus(AstException.AST__DIMIN, () -> frame.normPoints(2, 1, in, false, 2));
        assertStatus(AstException.AST__DIMIN, () -> frame.normPoints(2, 2, in, false, 1));
        assertStatus(AstException.AST__DIMIN, () -> frame.normPoints(3, 2, in, false, 2));
        assertStatus(AstException.AST__DIMIN, () -> frame.normPoints(2, 2, new double[1][2], false, 2));
        assertStatus(AstException.AST__NPTIN, () -> frame.normPoints(0, 2, in, false, 2));
    }

    @Test
    void aCommentCardWithNoTextIsBlank() {
        FitsChan fc = new FitsChan();
        fc.setFitsCM(null, false);
        fc.setFitsU("KEY", null, false);
        fc.setCard(1);
        char[] blank = new char[80];
        Arrays.fill(blank, ' ');
        assertEquals(new String(blank), fc.findFits("%f", true));
        assertTrue(fc.findFits("%f", false).startsWith("KEY     "));
        assertFalse(fc.testFits("KEY"));
    }

    @Test
    void anAbsentKeywordIsNullAndANullNameIsTheCurrentCard() {
        FitsChan fc = new FitsChan();
        fc.setFitsK("BIG", 1L << 40, null, false);
        assertNull(fc.getFitsI("ABSENT"));
        assertNull(fc.getFitsCF("ABSENT"));
        fc.setCard(1);
        assertEquals(1L << 40, (long) fc.getFitsK(null));
    }

    @Test
    void stripEscapesObeysTheSwitch() {
        assertEquals("ab", Escapes.stripEscapes("a%+b"));
        boolean old = Escapes.setEscapes(true);
        try {
            assertEquals("a%+b", Escapes.stripEscapes("a%+b"));
        } finally {
            Escapes.setEscapes(old);
        }
    }

    @Test
    void theCoefficientsReturnedAreACopy() {
        PolyMap map = cubic();
        double[] first = map.polyCoeffs(true);
        double[] want = first.clone();
        first[0] = 99.0;
        assertArrayEquals(want, map.polyCoeffs(true));
    }

    @Test
    void aFitThatMissesItsAccuracyIsNull() {
        PolyMap map = cubic();
        double[] lo = {-1.0};
        double[] hi = {1.0};
        assertNull(map.polyTran(false, 0.0, 0.0, 2, lo, hi));
        assertStatus(AstException.AST__NODEF, () -> map.polyTran(false, 0.01, 0.01, 4, null, null));
    }

    @Test
    void aSetterGivenNoNameFailsAsSetFitsDoes() {
        FitsChan fc = new FitsChan();
        Class<?> want = assertThrows(RuntimeException.class, () -> fc.setFits(null, 1, "", false))
                .getClass();
        assertEquals(
                want,
                assertThrows(RuntimeException.class, () -> fc.setFitsK(null, 1L, "", false))
                        .getClass());
        assertEquals(
                want,
                assertThrows(RuntimeException.class, () -> fc.setFitsU(null, "", false))
                        .getClass());
    }

    @Test
    void theFrameSetOfARegionIsACopy() {
        Circle circle = new Circle(new SkyFrame(), new double[] {1.0, 0.5}, 0.1, null);
        circle.set("System=FK5");
        FrameSet fs = circle.getRegionFrameSet();
        assertEquals("ICRS", fs.getFrame(FrameSet.AST__BASE).getC("System"));
        assertEquals("FK5", fs.getFrame(FrameSet.AST__CURRENT).getC("System"));
        fs.set("System=GALACTIC");
        assertEquals("FK5", circle.getC("System"));
    }

    /** A Grf that records the names of its buffering calls, and fails the call named {@code failing}. */
    private static Grf bufferingGrf(List<String> calls, String failing) {
        return (Grf) Proxy.newProxyInstance(
                Thread.currentThread().getContextClassLoader(), new Class<?>[] {Grf.class}, (proxy, method, args) -> {
                    String name = method.getName();
                    if (name.equals(failing)) {
                        throw new IOException("no buffer");
                    }
                    calls.add(name);
                    return null;
                });
    }

    @Test
    void bufferingCallsTheGrf() {
        Plot plot = new Plot(new Frame(2), new Rectangle(0, 0, 100, 100), new double[] {0.0, 0.0, 1.0, 1.0});
        List<String> calls = new ArrayList<>();
        plot.setGrf(bufferingGrf(calls, null));
        plot.bBuf();
        plot.bBuf();
        plot.eBuf();
        plot.eBuf();
        assertEquals(Arrays.asList("bBuf", "bBuf", "eBuf", "eBuf"), calls);

        plot.setGrf(bufferingGrf(calls, "eBuf"));
        plot.bBuf();
        AstException e = assertThrows(AstException.class, plot::eBuf);
        assertEquals(AstException.AST__GRFER, e.getStatus());
        assertTrue(e.getMessage().contains("astEBuf(Plot): Graphics error in astGEBuf."), e.getMessage());

        // A Grf that does not define them.
        plot.setGrf(new PlotDrawTest.FailingGrf());
        plot.bBuf();
        plot.eBuf();
    }
}
