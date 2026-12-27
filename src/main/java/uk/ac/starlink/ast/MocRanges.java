package uk.ac.starlink.ast;

import java.util.Arrays;

/**
 * The cells of a {@link Moc}: ranges of nested HEALPix index at its MaxOrder, each given by its
 * first and last index. Ranges just added may be in any order and overlap; {@link #merge}, {@link
 * #negate} and {@link #combine} put them in increasing order, with a gap between each and the next.
 *
 * <p>Ported from C {@code moc.c}, with Rust {@code regions/moc.rs}.
 */
final class MocRanges {

    /** The first and last index of each range in turn. */
    private long[] bounds;

    /** The number of ranges. */
    private int count;

    MocRanges() {
        bounds = new long[2];
    }

    private MocRanges(MocRanges that) {
        bounds = Arrays.copyOf(that.bounds, Math.max(2, 2 * that.count));
        count = that.count;
    }

    MocRanges copy() {
        return new MocRanges(this);
    }

    int size() {
        return count;
    }

    long first(int i) {
        return bounds[2 * i];
    }

    long last(int i) {
        return bounds[2 * i + 1];
    }

    /** Adds a range after the others. */
    void add(long first, long last) {
        if (2 * count == bounds.length) {
            bounds = Arrays.copyOf(bounds, Math.multiplyExact(2, bounds.length));
        }
        bounds[2 * count] = first;
        bounds[2 * count + 1] = last;
        count++;
    }

    /** Discards ranges {@code n} onwards. */
    void truncate(int n) {
        count = n;
    }

    boolean sameAs(MocRanges that) {
        if (count != that.count) {
            return false;
        }
        for (int i = 0; i < 2 * count; i++) {
            if (bounds[i] != that.bounds[i]) {
                return false;
            }
        }
        return true;
    }

    /** The number of cells in the ranges. */
    long cells() {
        long n = 0;
        for (int i = 0; i < count; i++) {
            n += last(i) - first(i) + 1;
        }
        return n;
    }

    /** Whether one range, of ranges in order, holds every index from {@code low} to {@code high}. */
    boolean covers(long low, long high) {
        int lo = 0;
        int hi = count;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (last(mid) < high) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo < count && first(lo) <= low;
    }

    /**
     * Puts ranges {@code start} onwards in order, and merges those that touch or overlap (C's
     * {@code MergeRanges}).
     */
    void merge(int start) {
        int n = count - start;
        if (n < 2) {
            return;
        }
        // The first and last indices are sorted apart from each other. The union of the ranges is
        // the same however first and last indices are paired, as a gap follows a last index only
        // where every range begun has ended.
        long[] firsts = new long[n];
        long[] lasts = new long[n];
        for (int i = 0; i < n; i++) {
            firsts[i] = first(start + i);
            lasts[i] = last(start + i);
        }
        Arrays.sort(firsts);
        Arrays.sort(lasts);
        count = start;
        long first = firsts[0];
        long last = lasts[0];
        for (int i = 1; i < n; i++) {
            if (firsts[i] > last + 1) {
                add(first, last);
                first = firsts[i];
            }
            last = lasts[i];
        }
        add(first, last);
    }

    /**
     * Replaces ranges {@code start} onwards, which are in order, with the gaps between them at
     * {@code order} (C's {@code NegateRanges}). With no such range nothing is done, though the gap
     * is then the whole sky.
     */
    void negate(int start, int order) {
        if (start >= count) {
            return;
        }
        long end = MocCells.maxNpix(order);
        long[] old = Arrays.copyOfRange(bounds, 2 * start, 2 * count);
        count = start;
        long next = 0;
        for (int i = 0; i < old.length; i += 2) {
            if (old[i] > next) {
                add(next, old[i] - 1);
            }
            next = old[i + 1] + 1;
        }
        if (next <= end) {
            add(next, end);
        }
    }

    /**
     * Combines two sets of ranges, held one after the other and each in order, by {@code cmode}
     * (C's {@code CombineRanges}). Fewer than two ranges in all are left as they are, whatever
     * {@code cmode} is, as in C, though the intersection of one range and nothing is empty.
     *
     * @throws AstException with status {@code AST__INTER} if a set holds ranges that overlap
     */
    void combine(int cmode) {
        if (count < 2) {
            return;
        }
        // The end points in order, each made odd if it ends a range, so that at the same index
        // starts come before ends.
        long[] points = new long[2 * count];
        for (int i = 0; i < points.length; i++) {
            points[i] = 2 * bounds[i] + (i & 1);
        }
        Arrays.sort(points);
        MocRanges result = new MocRanges();
        int depth = 0;
        long first = 0;
        for (long point : points) {
            boolean start = (point & 1) == 0;
            long value = point >> 1;
            int was = depth;
            depth += start ? 1 : -1;
            if (depth < 0 || (depth > 2 && cmode != Moc.AST__OR)) {
                throw Ast.err(
                        AstException.AST__INTER,
                        "CombineRanges(Moc): " + (depth < 0 ? "Negative depth" : "More than 2 active ranges") + " at "
                                + value + " (internal programming error).");
            }
            boolean wasIn = isIn(was, cmode);
            boolean in = isIn(depth, cmode);
            if (in && !wasIn) {
                first = start ? value : value + 1;
            } else if (wasIn && !in) {
                result.addJoined(first, start ? value - 1 : value);
            }
        }
        bounds = result.bounds;
        count = result.count;
    }

    /** Whether an index in {@code depth} of the two sets is in their combination. */
    private static boolean isIn(int depth, int cmode) {
        switch (cmode) {
            case Moc.AST__AND:
                return depth == 2;
            case Moc.AST__OR:
                return depth > 0;
            case Moc.AST__XOR:
                return depth == 1;
            default:
                throw Ast.err(AstException.AST__INTER, "CombineRanges(Moc): Bad value (" + cmode + ") for cmode.");
        }
    }

    /** Adds a range that follows the others, unless it is empty, joining it to the last if they touch. */
    private void addJoined(long first, long last) {
        if (last < first) {
            return;
        }
        if (count > 0 && last(count - 1) == first - 1) {
            bounds[2 * count - 1] = last;
        } else {
            add(first, last);
        }
    }

    /**
     * The normal form of the ranges, which are at {@code maxorder}: the NUNIQ values of the fewest
     * whole cells that make them up, in increasing order (C's {@code GetNorm}, the algorithm of the
     * MOC recommendation).
     *
     * @param method the method that needs it, for the message
     * @throws AstException with status {@code AST__BGMOC} if there are too many cells for an
     *     {@code int} to count
     */
    long[] norm(int maxorder, String method) {
        long[] norm = new long[16];
        int n = 0;
        MocRanges ranges = this;
        for (int order = 0; order <= maxorder && ranges.count > 0; order++) {
            long nuniq = 1L << (2 * (order + 1));
            int shift = 2 * (maxorder - order);
            long offset = (1L << shift) - 1;
            MocRanges rest = new MocRanges();
            for (int i = 0; i < ranges.count; i++) {
                long min = ranges.first(i);
                long max = ranges.last(i);
                long m1 = (min + offset) >> shift;
                long m2 = (max + 1) >> shift;
                if (m2 <= m1) {
                    rest.add(min, max);
                    continue;
                }
                if (Integer.MAX_VALUE - n < m2 - m1 + 2) {
                    throw Ast.err(AstException.AST__BGMOC, method + "(Moc): The normalised MOC has too many elements.");
                }
                int more = n + (int) (m2 - m1);
                if (more > norm.length) {
                    norm = Arrays.copyOf(norm, (int) Math.max(more, Math.min(2L * norm.length, Integer.MAX_VALUE - 8)));
                }
                for (long npix = m1; npix < m2; npix++) {
                    norm[n++] = nuniq + npix;
                }
                if (m1 << shift > min) {
                    rest.add(min, (m1 << shift) - 1);
                }
                if ((m2 << shift) - 1 < max) {
                    rest.add(m2 << shift, max);
                }
            }
            ranges = rest;
        }
        return Arrays.copyOf(norm, n);
    }
}
