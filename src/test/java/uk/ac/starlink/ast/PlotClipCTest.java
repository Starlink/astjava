package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.StringWriter;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.grf.LogGrf;

/**
 * Translation of C {@code ast_tester/testplotclip.c} and Rust {@code tests/test_plotclip.rs}: a
 * Plot clipped in a Frame it reaches through an IntraMap whose transformation can be told to fail
 * works while the transformation succeeds, reports the error from transforming and drawing while
 * it fails, and gives the same results once it succeeds again.
 * Divergences from the C: the transformation fails through a flag it owns, by throwing, and the
 * error's message names the registered function, which is the Transformer's class; a function
 * that reports a message of its own before failing has no counterpart, since a Transformer can
 * only throw.
 */
class PlotClipCTest {

    private static final double BAD = AstObject.AST__BAD;

    /** Copies its inputs to its outputs, or throws while {@code fail} is set. */
    static final class CopyOrFail extends Transformer2 {
        final AtomicBoolean fail = new AtomicBoolean();

        @Override
        public String getPurpose() {
            return "Copy positions, or fail on request";
        }

        @Override
        public String getAuthor() {
            return "AST test suite";
        }

        @Override
        public String getContact() {
            return "";
        }

        @Override
        public double[][] tran2(int npoint, double[] xin, double[] yin, boolean forward) {
            if (fail.get()) {
                throw new IllegalStateException("told to fail");
            }
            return new double[][] {xin.clone(), yin.clone()};
        }
    }

    private static Frame frame(String domain) {
        Frame f = new Frame(2);
        f.setDomain(domain);
        return f;
    }

    /** A Plot whose clipping Frame, the third, is reached from the base Frame through the IntraMap. */
    private static Plot clippedPlot(CopyOrFail transform) {
        FrameSet fset = new FrameSet(frame("GRID"));
        fset.addFrame(FrameSet.AST__BASE, new IntraMap(transform), frame("CLIP"));
        fset.addFrame(FrameSet.AST__BASE, new UnitMap(2), frame("SKY"));
        Plot plot = new Plot(fset, new float[] {0.0f, 0.0f, 1.0f, 1.0f}, new double[] {0.0, 0.0, 1.0, 1.0});
        plot.clip(3, new double[] {0.1, 0.1}, new double[] {0.9, 0.9});
        return plot;
    }

    /** The first position is inside the clipping box and unchanged; the second is outside it and bad. */
    private static void checkClipping(String when, Plot plot) {
        double[][] out = plot.tran2(2, new double[] {0.5, 0.95}, new double[] {0.5, 0.5}, true);
        assertArrayEquals(new double[] {0.5, BAD}, out[0], when);
        assertArrayEquals(new double[] {0.5, BAD}, out[1], when);
    }

    private static void checkFailed(String what, CopyOrFail transform, Runnable operation) {
        AstException err = assertThrows(AstException.class, operation::run, what);
        assertEquals(AstException.AST__ITFER, err.getStatus(), what);
        // The function is registered under its class and identity, which the message names.
        String name = transform.getClass().getName() + "#" + Integer.toHexString(System.identityHashCode(transform));
        assertEquals(
                "astTransform(IntraMap): Error signalled by \"" + name + "\" transformation function.",
                err.getMsgText(),
                what);
    }

    @Test
    void clippingSurvivesAnError() {
        CopyOrFail transform = new CopyOrFail();
        Plot plot = clippedPlot(transform);
        checkClipping("before the error", plot);

        // While the transformation fails, each operation that clips reports it.
        transform.fail.set(true);
        checkFailed("tran2", transform, () -> plot.tran2(1, new double[] {0.5}, new double[] {0.5}, true));
        checkFailed("border", transform, () -> drawWith(plot, Plot::border));
        checkFailed("grid", transform, () -> drawWith(plot, Plot::grid));
        transform.fail.set(false);

        // The Plot is unharmed.
        checkClipping("after the error", plot);
    }

    private static void drawWith(Plot plot, java.util.function.Consumer<Plot> draw) {
        try (LogGrf grf = new LogGrf(new StringWriter())) {
            plot.setGrf(grf);
            draw.accept(plot);
        }
    }
}
