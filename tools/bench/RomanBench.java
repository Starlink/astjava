package uk.ac.starlink.ast;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Locale;

/**
 * Times Java transforms on the maps and positions of the C library's {@code
 * perf/bench_transform.c}, read from the Rust port's dumps of them, under C's names for them.
 *
 * <p>The positions are C's: {@code drand48} from seed 42, over the sphere for a SphMap and over an
 * image of 4096 pixels a side for the rest, and an inverse starts from the forward transform of
 * them. The call timed is the public {@code Mapping.tranP}. For each transform and number of points the call is repeated for 400 ms, so that
 * the JIT has compiled it, and then the fastest of 12 batches of about 65,536 points is reported,
 * in nanoseconds a point. A run takes about a minute.
 *
 * <p>Arguments: the directory of dumps, then the names of the transforms to time (default all).
 * {@code tools/bench/run.sh roman} supplies the first.
 */
public final class RomanBench {

    private static final String[] TRANSFORMS = {
        "sphmap_fwd",
        "sphmap_inv",
        "poly2_fwd",
        "poly2_inv",
        "poly1_fwd",
        "poly5_fwd",
        "cheby3_fwd",
        "cheby3_inv",
        "matdiag2_fwd",
        "matfull2_fwd",
        "matfull3_fwd",
        "pipe_fwd"
    };
    private static final int[] NPOINTS = {1, 16, 256, 65_536};
    private static final long WARMUP_NS = 400_000_000L;
    private static final int BATCHES = 12;
    private static final int BATCH_POINTS = 65_536;

    /** The state after {@code srand48(42)}. */
    private static final long SEED = (42L << 16) | 0x330eL;

    private static volatile double sink;

    /** The state of {@code drand48}. */
    private static long state;

    private RomanBench() {}

    private static double drand48() {
        state = (0x5deece66dL * state + 0xbL) & ((1L << 48) - 1);
        return state / (double) (1L << 48);
    }

    /**
     * Positions from the seed 42: on the unit sphere for a SphMap, and otherwise two axes over the
     * image, with the third of the sphere's for a Mapping of three.
     */
    private static double[][] positions(boolean sphere, int nin, int n) {
        double[][] in = new double[Math.max(nin, 3)][n];
        state = SEED;
        for (int i = 0; i < n; i++) {
            double lon = drand48() * 2.0 * Math.PI;
            double lat = (drand48() - 0.5) * Math.PI;
            in[0][i] = Math.cos(lon) * Math.cos(lat);
            in[1][i] = Math.sin(lon) * Math.cos(lat);
            in[2][i] = Math.sin(lat);
        }
        if (!sphere) {
            state = SEED;
            for (int i = 0; i < n; i++) {
                in[0][i] = (drand48() - 0.5) * 4096.0;
                in[1][i] = (drand48() - 0.5) * 4096.0;
            }
        }
        return Arrays.copyOf(in, nin);
    }

    private static double time(Mapping map, String name, int n) {
        boolean forward = name.endsWith("_fwd");
        double[][] first = positions(name.startsWith("sphmap"), map.getNin(), n);
        double[][] in = forward ? first : map.tranP(n, map.getNin(), first, true, map.getNout());
        int nout = forward ? map.getNout() : map.getNin();
        long start = System.nanoTime();
        while (System.nanoTime() - start < WARMUP_NS) {
            sink = map.tranP(n, in.length, in, forward, nout)[0][0];
        }
        int calls = Math.max(1, BATCH_POINTS / n);
        long best = Long.MAX_VALUE;
        for (int batch = 0; batch < BATCHES; batch++) {
            long t = System.nanoTime();
            for (int i = 0; i < calls; i++) {
                sink = map.tranP(n, in.length, in, forward, nout)[0][0];
            }
            best = Math.min(best, System.nanoTime() - t);
        }
        return (double) best / calls / n;
    }

    public static void main(String[] args) throws Exception {
        Path dir = Paths.get(args[0]);
        String[] names = args.length > 1 ? Arrays.copyOfRange(args, 1, args.length) : TRANSFORMS;
        StringBuilder head = new StringBuilder("transform");
        for (int n : NPOINTS) {
            head.append('\t').append(n);
        }
        System.out.println(head);
        for (String name : names) {
            Path file = dir.resolve(name.substring(0, name.lastIndexOf('_')) + ".map");
            Mapping map = (Mapping) ChannelText.read(new String(Files.readAllBytes(file), StandardCharsets.US_ASCII));
            StringBuilder row = new StringBuilder(name);
            for (int n : NPOINTS) {
                row.append(String.format(Locale.ROOT, "\t%.2f", time(map, name, n)));
            }
            System.out.println(row);
        }
    }
}
