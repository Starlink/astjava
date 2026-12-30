package uk.ac.starlink.ast;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Times the cases of the Rust port's {@code crates/ast-bench/engines.txt} by the method of its
 * {@code ast-bench engines} and {@code js/bench/engines.mjs}, and prints the same lines: case,
 * direction, points in a call, engine, and seconds per call.
 *
 * <p>Two engines are timed. {@code java} is the public {@code Mapping.tranP}, which returns new
 * arrays, as a Java caller of the library uses it. {@code java-into} is the transform into arrays
 * made once, which is what is timed in C and Rust.
 *
 * <p>Arguments: the {@code crates} directory of the Rust port, then any of {@code --only
 * name,...}, {@code --sides S,...} and {@code --values dir}. {@code --values} times nothing: it
 * writes the results of a 256 by 256 grid as {@code ast-bench engines --values} does, which has to
 * write its own there first.
 */
public final class EnginesBench {

    /** The shortest a timed batch may be. */
    private static final double MIN_BATCH = 0.01;

    /** How long each transform runs before it is timed, so that the JIT has compiled it. */
    private static final double WARM_UP = 0.3;

    private static final int WARM_UP_SIDE = 64;
    private static final int VALUES_SIDE = 256;

    private static volatile double sink;

    private EnginesBench() {}

    /** One line of the case list, whose header describes it. */
    private static final class Case {
        final String name;
        final boolean image;
        final Path file;
        final double[][] ranges;
        final boolean forward;

        Case(Path crates, String line) {
            String[] fields = line.trim().split("\\s+");
            name = fields[0];
            image = fields[1].equals("image");
            file = crates.resolve(fields[2]);
            String[] axes = fields[3].split(",");
            ranges = new double[axes.length][];
            for (int i = 0; i < axes.length; i++) {
                String[] ends = axes[i].split(":");
                ranges[i] = new double[] {Double.parseDouble(ends[0]), Double.parseDouble(ends[1])};
            }
            forward = fields[4].equals("forward");
        }

        /** Reads the file and, for an image, simplifies its Mapping from pixels to sky. */
        Mapping load() {
            String text;
            try {
                text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            AstObject object;
            if (file.toString().endsWith(".head")) {
                FitsChan chan = new FitsChan();
                for (String card : text.split("\n")) {
                    if (!card.isEmpty()) {
                        chan.putFits(card, false);
                    }
                }
                chan.setCard(1);
                object = chan.read();
            } else {
                object = ChannelText.read(text);
            }
            if (!image) {
                return (Mapping) object;
            }
            FrameSet frameSet = (FrameSet) object;
            return frameSet.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT)
                    .simplify();
        }
    }

    public static void main(String[] args) throws IOException {
        Path crates = Paths.get(args[0]);
        List<String> only = new ArrayList<>();
        int[] sides = {1, 16, 256};
        Path values = null;
        for (int i = 1; i < args.length; i += 2) {
            switch (args[i]) {
                case "--only":
                    only = Arrays.asList(args[i + 1].split(","));
                    break;
                case "--sides":
                    sides = Arrays.stream(args[i + 1].split(","))
                            .mapToInt(Integer::parseInt)
                            .toArray();
                    break;
                case "--values":
                    values = Paths.get(args[i + 1]);
                    break;
                default:
                    throw new IllegalArgumentException("unknown option " + args[i]);
            }
        }
        for (String line : Files.readAllLines(crates.resolve("ast-bench/engines.txt"), StandardCharsets.UTF_8)) {
            if (line.trim().isEmpty() || line.startsWith("#")) {
                continue;
            }
            Case entry = new Case(crates, line);
            if (!only.isEmpty() && !only.contains(entry.name)) {
                continue;
            }
            if (values == null) {
                timeCase(entry, sides);
            } else {
                writeValues(entry, values);
            }
        }
    }

    private static void timeCase(Case entry, int... sides) {
        Mapping map = entry.load();
        if (entry.image) {
            Runnable read = () -> sink = entry.load().getNin();
            warmUp(read);
            time(entry.name, "load", 1, "java", read);
        }
        boolean[] ways = {entry.forward, !entry.forward};
        double[][] in = grid(entry.ranges, WARM_UP_SIDE);
        for (boolean forward : ways) {
            double[][] out = newArrays(map, forward, in[0].length);
            warmUp(call(map, in, forward));
            warmUp(callInto(map, in, forward, out));
            in = goodPoints(out);
        }
        for (int side : sides) {
            in = grid(entry.ranges, side);
            for (boolean forward : ways) {
                String way = forward ? "forward" : "inverse";
                int n = in[0].length;
                double[][] out = newArrays(map, forward, n);
                time(entry.name, way, n, "java", call(map, in, forward));
                time(entry.name, way, n, "java-into", callInto(map, in, forward, out));
                in = goodPoints(out);
            }
        }
    }

    private static Runnable call(Mapping map, double[][] in, boolean forward) {
        int nout = forward ? map.getNout() : map.getNin();
        return () -> sink = map.tranP(in[0].length, in.length, in, forward, nout)[0][0];
    }

    private static Runnable callInto(Mapping map, double[][] in, boolean forward, double[][] out) {
        return () -> {
            map.transformInto(in, in[0].length, forward, out);
            sink = out[0][0];
        };
    }

    private static double[][] newArrays(Mapping map, boolean forward, int n) {
        return new double[forward ? map.getNout() : map.getNin()][n];
    }

    /**
     * A grid over the first two ranges, the first varying fastest, with any other axis at the
     * middle of its range: one array per axis.
     */
    private static double[][] grid(double[][] ranges, int side) {
        double[][] axes = new double[ranges.length][side * side];
        for (int axis = 0; axis < ranges.length; axis++) {
            double lo = ranges[axis][0];
            double hi = ranges[axis][1];
            for (int i = 0; i < side * side; i++) {
                double along = axis == 0 ? i % side + 0.5 : axis == 1 ? i / side + 0.5 : 0.5 * side;
                axes[axis][i] = lo + (hi - lo) * along / side;
            }
        }
        return axes;
    }

    /** The points with a value on every axis. */
    private static double[][] goodPoints(double[][] axes) {
        int n = axes[0].length;
        double[][] good = new double[axes.length][n];
        int count = 0;
        for (int i = 0; i < n; i++) {
            boolean ok = true;
            for (double[] axis : axes) {
                ok &= axis[i] != AstObject.AST__BAD && Math.abs(axis[i]) <= Double.MAX_VALUE;
            }
            if (ok) {
                for (int j = 0; j < axes.length; j++) {
                    good[j][count] = axes[j][i];
                }
                count++;
            }
        }
        for (int j = 0; j < axes.length; j++) {
            good[j] = Arrays.copyOf(good[j], count);
        }
        return good;
    }

    private static void warmUp(Runnable call) {
        long start = System.nanoTime();
        while ((System.nanoTime() - start) * 1e-9 < WARM_UP) {
            call.run();
        }
    }

    private static double timeBatch(int ncall, Runnable call) {
        long start = System.nanoTime();
        for (int i = 0; i < ncall; i++) {
            call.run();
        }
        return (System.nanoTime() - start) * 1e-9;
    }

    private static void time(String name, String way, int n, String engine, Runnable call) {
        int ncall = 1;
        while (timeBatch(ncall, call) < MIN_BATCH && ncall < 1 << 20) {
            ncall *= 2;
        }
        System.out.println(name + "\t" + way + "\t" + n + "\t" + engine + "\t" + timeBatch(ncall, call) / ncall);
    }

    private static void writeValues(Case entry, Path dir) throws IOException {
        Mapping map = entry.load();
        double[][] in = grid(entry.ranges, VALUES_SIDE);
        for (boolean forward : new boolean[] {entry.forward, !entry.forward}) {
            String stem = entry.name + (forward ? "-forward-" : "-inverse-");
            double[][] out = newArrays(map, forward, in[0].length);
            map.transformInto(in, in[0].length, forward, out);
            ByteBuffer bytes =
                    ByteBuffer.allocate(8 * out.length * in[0].length).order(ByteOrder.LITTLE_ENDIAN);
            for (double[] axis : out) {
                bytes.asDoubleBuffer().put(axis);
                bytes.position(bytes.position() + 8 * axis.length);
            }
            Files.write(dir.resolve(stem + "java.f64"), bytes.array());
            // The other direction starts from the Rust port's results, as every engine's does.
            ByteBuffer rust = ByteBuffer.wrap(Files.readAllBytes(dir.resolve(stem + "rust.f64")))
                    .order(ByteOrder.LITTLE_ENDIAN);
            double[][] axes = new double[out.length][rust.capacity() / 8 / out.length];
            for (double[] axis : axes) {
                rust.asDoubleBuffer().get(axis);
                rust.position(rust.position() + 8 * axis.length);
            }
            in = goodPoints(axes);
        }
    }
}
