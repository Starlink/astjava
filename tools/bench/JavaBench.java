package uk.ac.starlink.ast;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import uk.ac.starlink.ast.testsupport.OracleFile;
import uk.ac.starlink.ast.testsupport.OracleSection;

/**
 * Times Java transforms on the cases of an ast-bench set (the Rust port's {@code crates/ast-bench}),
 * by ast-bench's method: the same oracle rows as inputs (only rows good in inputs and outputs at N
 * of 100 or less, all rows repeated above), calls repeated until a sample takes at least 1 ms,
 * samples until the budget (1 s at N=1 000 000, 200 ms otherwise) has passed and at least 7 were
 * taken, and the median and fastest time per point reported. Each case is first run for 300 ms so
 * that the JIT has compiled it. The call timed is the public {@code Mapping.tranP}, per-axis arrays
 * in and a new output array out, which is what a Java caller of the library does; with {@code
 * -Dbench.into=true} it is the transform into an output array made once, which leaves out the
 * public call's checks and allocation.
 *
 * <p>Arguments: set file, C fixtures root, ast-bench fixtures directory, output TSV. {@code
 * tools/bench/run.sh} supplies them.
 */
public final class JavaBench {

    private static final int[] NPOINTS = {1, 10, 100, 100_000, 1_000_000};
    private static final long MIN_SAMPLE_NS = 1_000_000L;
    private static final int MIN_SAMPLES = 7;
    private static final long WARMUP_NS = 300_000_000L;
    private static volatile double sink;

    private JavaBench() {}

    public static void main(String[] args) throws Exception {
        Path setFile = Paths.get(args[0]);
        Path cRoot = Paths.get(args[1]);
        Path benchRoot = Paths.get(args[2]);
        try (PrintStream out = new PrintStream(Files.newOutputStream(Paths.get(args[3])), true, "UTF-8")) {
            out.println("# engine=java java.version=" + System.getProperty("java.version") + " vm="
                    + System.getProperty("java.vm.name") + " " + System.getProperty("java.vm.version"));
            out.println("case\tdir\tn\tengine\tmedian_ns\tmin_ns\tsamples");
            for (String line : Files.readAllLines(setFile, StandardCharsets.UTF_8)) {
                String l = line.replaceAll("#.*", "").trim();
                if (l.isEmpty()) {
                    continue;
                }
                String[] f = l.split("\\s+");
                String oracle = f[0];
                String rel = f[1];
                Path oraclePath;
                Path fixture;
                if (oracle.equals("bench")) {
                    oraclePath = benchRoot.resolve("bench.oracle");
                    fixture = benchRoot.resolve(rel);
                } else {
                    oraclePath = cRoot.resolve("oracle").resolve(oracle + ".oracle");
                    fixture = cRoot.resolve(rel);
                }
                Mapping map;
                try {
                    map = (Mapping) ChannelText.read(new String(Files.readAllBytes(fixture), StandardCharsets.UTF_8));
                } catch (RuntimeException e) {
                    System.err.println("load failed " + rel + ": " + e);
                    continue;
                }
                for (OracleSection s : OracleFile.parse(oraclePath)) {
                    if (!s.path.equals(rel)) {
                        continue;
                    }
                    String dir = s.forward ? "forward" : "inverse";
                    for (int n : NPOINTS) {
                        try {
                            double[] st = time(map, s, n);
                            out.printf(
                                    "%s\t%s\t%d\t" + (Boolean.getBoolean("bench.into") ? "java-into" : "java")
                                            + "\t%s\t%s\t%d%n",
                                    rel,
                                    dir,
                                    n,
                                    st[0],
                                    st[1],
                                    (int) st[2]);
                            System.err.printf("%s %s %d %.3f%n", rel, dir, n, st[0]);
                        } catch (RuntimeException e) {
                            System.err.println("time failed " + rel + " " + dir + " " + n + ": " + e);
                        }
                    }
                }
            }
        }
    }

    private static double[] time(Mapping map, OracleSection s, int n) {
        List<Integer> cand = new ArrayList<>();
        for (int r = 0; r < s.npoint(); r++) {
            boolean good = true;
            if (n <= 100) {
                for (double v : s.rows[r]) {
                    if (v == AstObject.AST__BAD) {
                        good = false;
                        break;
                    }
                }
            }
            if (good) {
                cand.add(r);
            }
        }
        if (cand.isEmpty()) {
            throw new IllegalStateException("no non-BAD row");
        }
        double[][] in = new double[s.nin][n];
        for (int i = 0; i < n; i++) {
            double[] row = s.rows[cand.get(i % cand.size())];
            for (int k = 0; k < s.nin; k++) {
                in[k][i] = row[k];
            }
        }
        double[][] reuse = new double[s.nout][n];
        Runnable op = Boolean.getBoolean("bench.into")
                ? () -> {
                    map.transformInto(in, n, s.forward, reuse);
                    sink += reuse[0][0];
                }
                : () -> {
                    double[][] o = map.tranP(n, s.nin, in, s.forward, s.nout);
                    sink += o[0][0];
                };
        long t0 = System.nanoTime();
        do {
            op.run();
        } while (System.nanoTime() - t0 < WARMUP_NS);
        long reps = 1;
        while (true) {
            long t = System.nanoTime();
            for (long i = 0; i < reps; i++) {
                op.run();
            }
            if (System.nanoTime() - t >= MIN_SAMPLE_NS || reps >= (1L << 24)) {
                break;
            }
            reps *= 2;
        }
        long budget = n >= 1_000_000 ? 1_000_000_000L : 200_000_000L;
        List<Double> samples = new ArrayList<>();
        long start = System.nanoTime();
        while (samples.size() < MIN_SAMPLES || System.nanoTime() - start < budget) {
            long t = System.nanoTime();
            for (long i = 0; i < reps; i++) {
                op.run();
            }
            samples.add((System.nanoTime() - t) / (double) (reps * Math.max(n, 1)));
        }
        double[] a = new double[samples.size()];
        for (int i = 0; i < a.length; i++) {
            a[i] = samples.get(i);
        }
        Arrays.sort(a);
        return new double[] {a[a.length / 2], a[0], a.length};
    }
}
