package uk.ac.starlink.ast;

import java.util.Arrays;

/**
 * Work arrays that a thread keeps between uses, so that a chain of Mappings need not allocate and
 * clear one for each batch of points.
 *
 * <p>{@link #take} gives arrays that nothing else is using, and {@link #give} makes them free
 * again. A use inside another, as when one compound Mapping holds another, is given different
 * arrays. If an error prevents a call of {@link #give}, the arrays are left to the garbage
 * collector.
 */
final class Scratch {

    /** The most a thread keeps in free arrays, in values: 8 MB. */
    static final int MAX_KEPT = 1 << 20;

    /** The memory an array takes besides its values, as a number of values. */
    static final int OVERHEAD = 2;

    // The last array given back is the first taken, so that a chain of Mappings finds the same arrays,
    // which are still in the processor's cache, at each batch.
    private static final ThreadLocal<Scratch> ARRAYS = ThreadLocal.withInitial(Scratch::new);

    private double[][] free = new double[16][];
    private int nfree;
    private int kept;

    private Scratch() {}

    /** The number of free arrays, for tests. */
    int countFree() {
        return nfree;
    }

    /** The work arrays of the current thread. */
    static Scratch own() {
        return ARRAYS.get();
    }

    /**
     * {@code count} arrays of {@code npoint} values or more, which hold whatever was last put in
     * them. A free array that is too short is replaced by a new one of the length asked for.
     */
    double[][] take(int count, int npoint) {
        double[][] rows = new double[count][];
        for (int i = 0; i < count; i++) {
            double[] row = null;
            if (nfree > 0) {
                nfree--;
                row = free[nfree];
                free[nfree] = null;
                kept -= row.length + OVERHEAD;
            }
            rows[i] = row != null && row.length >= npoint ? row : new double[npoint];
        }
        return rows;
    }

    /** Makes free the arrays that {@link #take} gave, which the caller must not use again. */
    void give(double[][] rows) {
        for (double[] row : rows) {
            if (row.length + OVERHEAD <= MAX_KEPT - kept) {
                if (nfree == free.length) {
                    free = Arrays.copyOf(free, 2 * nfree);
                }
                free[nfree] = row;
                nfree++;
                kept += row.length + OVERHEAD;
            }
        }
    }
}
