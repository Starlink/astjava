package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/**
 * The work arrays a thread keeps for its Mappings: the tests of Rust {@code coords/scratch.rs}, and
 * chains of Mappings that use them inside one another.
 */
class ScratchTest {

    /** The most points that a series CmpMap transforms at once. */
    private static final int BATCH = 8192;

    /** Runs {@code body} in a thread of its own, whose work arrays no other test has used. */
    private static void inNewThread(Runnable body) {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(body);
        thread.setUncaughtExceptionHandler((t, e) -> failure.set(e));
        thread.start();
        try {
            thread.join();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
    }

    @Test
    void anArrayGivenBackIsUsedAgain() {
        inNewThread(() -> {
            Scratch scratch = Scratch.own();
            double[][] first = scratch.take(1, 10);
            double[] row = first[0];
            assertEquals(10, row.length);
            scratch.give(first);
            assertEquals(1, scratch.countFree());
            assertSame(row, scratch.take(1, 10)[0]);
            assertEquals(0, scratch.countFree());
        });
    }

    @Test
    void arraysInUseTogetherAreDistinct() {
        inNewThread(() -> {
            Scratch scratch = Scratch.own();
            double[][] outer = scratch.take(2, 10);
            Arrays.fill(outer[0], 1.0);
            Arrays.fill(outer[1], 2.0);
            double[][] inner = scratch.take(1, 10);
            assertNotSame(outer[0], outer[1]);
            Arrays.fill(inner[0], 3.0);
            assertEquals(1.0, outer[0][5]);
            assertEquals(2.0, outer[1][5]);
            scratch.give(inner);
            scratch.give(outer);
            assertEquals(3, scratch.countFree());
        });
    }

    @Test
    void anArrayTooShortIsReplacedByOneOfTheLengthAskedFor() {
        inNewThread(() -> {
            Scratch scratch = Scratch.own();
            scratch.give(scratch.take(1, 10));
            double[][] longer = scratch.take(1, 20);
            assertEquals(20, longer[0].length);
            assertEquals(0, scratch.countFree());
            scratch.give(longer);
            assertSame(longer[0], scratch.take(1, 5)[0]);
        });
    }

    @Test
    void aThreadKeepsABoundedAmount() {
        inNewThread(() -> {
            Scratch scratch = Scratch.own();
            scratch.give(new double[0][]);
            scratch.give(new double[1][Scratch.MAX_KEPT]);
            assertEquals(0, scratch.countFree());
            scratch.give(new double[1000][8192]);
            assertEquals(Scratch.MAX_KEPT / (8192 + Scratch.OVERHEAD), scratch.countFree());
        });
        inNewThread(() -> {
            // Many short arrays are limited by the memory they take, not by their values.
            Scratch scratch = Scratch.own();
            scratch.give(new double[Scratch.MAX_KEPT][1]);
            assertEquals(Scratch.MAX_KEPT / (1 + Scratch.OVERHEAD), scratch.countFree());
        });
    }

    /** One point of a series with very many axes takes memory for one point. */
    @Test
    void aSeriesOfManyAxesTakesNoMoreThanItsPointsNeed() {
        inNewThread(() -> {
            int naxes = 20000;
            Mapping series = new CmpMap(new ZoomMap(naxes, 2.0), new ZoomMap(naxes, 3.0), true);
            double[][] in = new double[naxes][1];
            in[naxes - 1][0] = 1.5;
            assertEquals(9.0, series.transform(in, 1, true)[naxes - 1][0]);
            for (double[] row : Scratch.own().take(naxes, 0)) {
                assertEquals(1, row.length);
            }
        });
    }

    /**
     * CmpMaps nested on either side, and one Mapping held twice, give what their components give one
     * after another, for calls below, at and above the size of a batch.
     */
    @Test
    void nestedSeriesDoNotShareWorkArrays() {
        Mapping zoom = new ZoomMap(2, 3.0);
        Mapping shift = new ShiftMap(new double[] {1.0, -2.0});
        Mapping perm = new PermMap(2, new int[] {2, 1}, 2, new int[] {2, 1}, null);
        Mapping left = new CmpMap(new CmpMap(new CmpMap(zoom, shift, true), perm, true), shift, true);
        Mapping pair = new CmpMap(zoom, shift, true);
        Mapping right = new CmpMap(perm, new CmpMap(pair, new CmpMap(pair, zoom, true), true), true);
        Mapping whole = new CmpMap(left, right, true);
        Mapping[] parts = {zoom, shift, perm, shift, perm, zoom, shift, zoom, shift, zoom};
        for (int npoint : new int[] {1, 7, BATCH, BATCH + 1, 3 * BATCH - 5}) {
            double[][] in = new double[2][npoint];
            for (int p = 0; p < npoint; p++) {
                in[0][p] = p;
                in[1][p] = 0.5 - 2.0 * p;
            }
            double[][] want = in;
            for (Mapping part : parts) {
                want = part.transform(want, npoint, true);
            }
            double[][] got = whole.transform(in, npoint, true);
            assertArrayEquals(want[0], got[0]);
            assertArrayEquals(want[1], got[1]);
        }
    }

    /** An error in a component does not spoil the work arrays of the transformations after it. */
    @Test
    void anErrorInAComponentLeavesTheRestUsable() {
        inNewThread(() -> {
            Mapping bad = new CmpMap(new ZoomMap(1, 2.0), new NoInverseMap(), true);
            Mapping good = new CmpMap(new ZoomMap(1, 2.0), new ShiftMap(new double[] {1.0}), true);
            double[][] in = {{4.0}};
            for (int i = 0; i < 3; i++) {
                try {
                    bad.transformInto(in, 1, false, new double[1][1]);
                } catch (AstException e) {
                    assertEquals(AstException.AST__TRNND, e.getStatus());
                }
                assertEquals(9.0, good.transform(in, 1, true)[0][0]);
            }
        });
    }
}
