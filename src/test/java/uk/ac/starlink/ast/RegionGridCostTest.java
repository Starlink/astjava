package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;

/**
 * The cost of making a Region's grid grows in proportion to the grid, as C's does: the grid is
 * transformed a block at a time, and preparing a block costs no more than what a transformation
 * moves ({@code Region.gridInside}), not a copy of the whole Region, whose kept boundary mesh,
 * MeshSize points for an Ellipse, would make the cost grow with the square of MeshSize.
 *
 * <p>The comparison is of two sizes, so that it does not depend on the speed of the machine: four
 * times the points cost about four times as much, and a cost growing with the square would cost
 * sixteen times. The bytes the thread allocates are compared where the JVM counts them, which
 * does not depend on the load of the machine; the thread's CPU time is compared always, the
 * least of three interleaved runs of each size.
 */
class RegionGridCostTest {

    private static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();

    /** The cost of one grid: CPU nanoseconds of this thread, and bytes allocated (or -1). */
    private static long[] ellipseGridCost(int mesh) {
        Ellipse e = new Ellipse(
                new Frame(2), 1, new double[] {0.0, 0.0}, new double[] {2.0, 1.0}, new double[] {0.3}, null);
        e.setMeshSize(mesh);
        long b0 = allocatedBytes();
        long t0 = cpuNanos();
        double[][] grid = e.regGrid();
        long t = cpuNanos() - t0;
        long b = b0 < 0 ? -1 : allocatedBytes() - b0;
        assertTrue(grid[0].length > mesh / 2, "grid of " + grid[0].length + " points");
        return new long[] {t, b};
    }

    /** The thread's CPU time where the JVM measures it, and the time otherwise. */
    private static long cpuNanos() {
        return THREADS.isCurrentThreadCpuTimeSupported() && THREADS.isThreadCpuTimeEnabled()
                ? THREADS.getCurrentThreadCpuTime()
                : System.nanoTime();
    }

    /**
     * {@code com.sun.management.ThreadMXBean.getThreadAllocatedBytes}, where the JVM has that
     * interface and counts the bytes, or null. It is looked up by name, so that a JVM without it
     * gives null rather than failing to link this class.
     */
    private static final Method ALLOCATED = allocatedBytesMethod();

    private static Method allocatedBytesMethod() {
        try {
            Class<?> sun = Class.forName("com.sun.management.ThreadMXBean");
            if (!sun.isInstance(THREADS)
                    || !(Boolean)
                            sun.getMethod("isThreadAllocatedMemorySupported").invoke(THREADS)
                    || !(Boolean)
                            sun.getMethod("isThreadAllocatedMemoryEnabled").invoke(THREADS)) {
                return null;
            }
            return sun.getMethod("getThreadAllocatedBytes", long.class);
        } catch (ReflectiveOperationException | SecurityException e) {
            return null;
        }
    }

    /** The bytes this thread has allocated, where the JVM counts them, or -1. */
    private static long allocatedBytes() {
        if (ALLOCATED == null) {
            return -1;
        }
        try {
            return (Long) ALLOCATED.invoke(THREADS, Thread.currentThread().getId());
        } catch (ReflectiveOperationException e) {
            return -1;
        }
    }

    @Test
    void ellipseGridCostGrowsInProportionToItsSize() {
        ellipseGridCost(250_000);
        long[] small = {Long.MAX_VALUE, Long.MAX_VALUE};
        long[] large = {Long.MAX_VALUE, Long.MAX_VALUE};
        for (int i = 0; i < 3; i++) {
            long[] s = ellipseGridCost(1_000_000);
            long[] l = ellipseGridCost(4_000_000);
            for (int k = 0; k < 2; k++) {
                small[k] = Math.min(small[k], s[k]);
                large[k] = Math.min(large[k], l[k]);
            }
        }
        double time = (double) large[0] / small[0];
        assertTrue(time < 8.0, "four times the points took " + time + " times the CPU time");
        if (small[1] > 0 && large[1] > 0) {
            double bytes = (double) large[1] / small[1];
            assertTrue(bytes < 6.0, "four times the points allocated " + bytes + " times the bytes");
        }
    }
}
