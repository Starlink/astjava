package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletionService;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * The program {@link ClassInitTest} runs in new JVMs. Eight threads each make and use Objects of their
 * own, from a wide range of classes, as soon as all are running. The main thread, which has used no
 * class of the library until they finish, then does the same work alone, and all must have the same
 * results.
 */
final class ClassInitChild {

    /** Every thread does the same work in the same order, and they wait for each other after each step. */
    static final String TOGETHER = "together";

    /** Each thread starts at a different part of the work. */
    static final String APART = "apart";

    /** What the program prints if every thread has the results of the main thread. */
    static final String PASSED = "All class initialisation tests passed";

    /**
     * A thread that has given no results after this many seconds waits for ever. It is far longer than
     * the work takes.
     */
    static final long LIMIT = 60;

    private static final int NTHREAD = 8;

    /** What each step gave, by its name: numbers as their bits, or text. */
    private final Map<String, List<String>> values = new TreeMap<>();

    /** Where the threads wait for each other after each step, or null if they do not. */
    private final CyclicBarrier gate;

    private ClassInitChild(CyclicBarrier gate) {
        this.gate = gate;
    }

    /** One part of the work. */
    @FunctionalInterface
    private interface Part {
        void run() throws Exception;
    }

    private void store(String name, String value) {
        values.computeIfAbsent(name, k -> new ArrayList<>()).add(value);
    }

    private void storeBits(String name, double... results) {
        StringBuilder sb = new StringBuilder();
        for (double v : results) {
            sb.append(Long.toHexString(Double.doubleToRawLongBits(v))).append(' ');
        }
        store(name, sb.toString());
    }

    private void endStep() throws Exception {
        if (gate != null) {
            gate.await(LIMIT, TimeUnit.SECONDS);
        }
    }

    /**
     * Simplifies a 2-D Mapping and transforms three positions with it, in the directions that are
     * defined.
     */
    private void useMapping(Mapping map) throws Exception {
        useMapping(map.astClass(), map);
    }

    private void useMapping(String name, Mapping map) throws Exception {
        double[] x = {0.3, 0.5, 0.7};
        double[] y = {0.2, 0.4, 0.6};
        Mapping simple = map.simplify();
        for (boolean forward : new boolean[] {false, true}) {
            if (forward ? simple.getTranForward() : simple.getTranInverse()) {
                for (double[] axis : simple.tran2(3, x, y, forward)) {
                    storeBits(name, axis);
                }
            }
        }
        endStep();
    }

    /** The distance between two positions in a 2-D Frame, and its title. */
    private void useFrame(Frame frame) throws Exception {
        storeBits(frame.astClass(), frame.distance(new double[] {0.1, 0.2}, new double[] {0.3, 0.5}));
        store(frame.astClass(), frame.getTitle());
        endStep();
    }

    private void useMappings() throws Exception {
        double[] shift = {1.0, 2.0};
        double[] zero = {0.0, 0.0};
        double[] one = {1.0, 1.0};
        double[] poly = {1.0, 1.0, 1.0, 0.0, 2.0, 2.0, 0.0, 1.0};
        int[] perm = {2, 1};
        useMapping(new UnitMap(2));
        useMapping(new ZoomMap(2, 1.5));
        useMapping(new ShiftMap(shift));
        useMapping(new WinMap(2, zero, one, shift, new double[] {3.0, 5.0}));
        useMapping(new MatrixMap(2, 2, new double[][] {{1.0, 0.5}, {-0.5, 1.0}}));
        useMapping(new PermMap(2, perm, 2, perm, null));
        useMapping(new PolyMap(2, 2, 2, poly, 0, null));
        useMapping(new ChebyMap(2, 2, 2, poly, 0, null, new double[] {-1.0, -1.0}, one, null, null));
        useMapping(new PcdMap(0.1, zero));
        useMapping(new WcsMap(2, WcsMap.AST__TAN, 1, 2));
        useMapping(new MathMap(2, 2, new String[] {"u=asinh(x)", "v=y*y"}, new String[] {"x=sinh(u)", "y=sqrt(v)"}));
        useMapping(new SlaMap());
        useMapping(
                "LutMap and SpecMap",
                new CmpMap(new LutMap(new double[] {0.0, 1.0, 4.0}, 0.0, 1.0), new SpecMap(1, 0), false));
        useMapping(new TranMap(new ZoomMap(2, 2.0), new NormMap(new Frame(2))));
        useMapping("TimeMap and RateMap", new CmpMap(new TimeMap(), new RateMap(new ZoomMap(1, 3.0), 1, 1), false));
        useMapping(new CmpMap(new ZoomMap(2, 2.0), new ShiftMap(shift), true));
    }

    private static SkyFrame sky(String system) {
        SkyFrame sky = new SkyFrame();
        sky.setSystem(system);
        return sky;
    }

    private void useFrames() throws Exception {
        SpecFrame freq = new SpecFrame();
        freq.setSystem("FREQ");
        useFrame(new Frame(2));
        useFrame(sky("GALACTIC"));
        useFrame(new CmpFrame(freq, new TimeFrame()));
        useFrame(new CmpFrame(new DSBSpecFrame(), new FluxFrame()));
        useFrame(new SpecFluxFrame(new SpecFrame(), new FluxFrame()));
    }

    private static Frame withUnit(String unit) {
        Frame frame = new Frame(1);
        frame.setUnit(1, unit);
        frame.setActiveUnit(true);
        return frame;
    }

    private void useUnits() throws Exception {
        String[][] pairs = {{"J", "erg"}, {"mJy", "W/m**2/Hz"}, {"km/s", "m/s"}, {"log(Hz)", "GHz"}};
        for (String[] pair : pairs) {
            FrameSet map = withUnit(pair[0]).convert(withUnit(pair[1]), "");
            storeBits(pair[0] + " to " + pair[1], map.tran1(2, new double[] {0.5, 2.0}, true));
            endStep();
        }
    }

    /** Tests positions against some Regions. */
    private void useRegions() throws Exception {
        double[] centre = {0.4, 0.4};
        double[] corner = {0.6, 0.5};
        Frame frame = new Frame(2);
        Region box = new Box(frame, 0, centre, corner, null);
        Region circle = new Circle(frame, centre, 0.25, null);
        store("overlap", String.valueOf(box.overlap(circle)));
        useMapping(new CmpRegion(box, circle, CmpRegion.AST__AND));
        useMapping(new Ellipse(frame, 1, centre, new double[] {0.3, 0.2}, new double[] {0.2, 0.0}, null));
        useMapping(new Polygon(frame, 3, new double[] {0.1, 0.8, 0.4}, new double[] {0.2, 0.2, 0.9}, null));
        useMapping(new Interval(frame, centre, corner, null));
        useMapping(new NullRegion(frame, null));
    }

    /**
     * Reads a WCS from a FITS header, writes it out in other forms, and converts it to other coordinate
     * systems.
     */
    private void useChannels() throws Exception {
        FitsChan fits = new FitsChan();
        for (String card : new String[] {
            "CTYPE1  = 'RA---TAN'",
            "CTYPE2  = 'DEC--TAN'",
            "CRVAL1  =                 10.0",
            "CRVAL2  =                 20.0",
            "CRPIX1  =                  1.0",
            "CRPIX2  =                  1.0",
            "CDELT1  =                -0.01",
            "CDELT2  =                 0.01"
        }) {
            fits.putFits(card, false);
        }
        fits.clear("Card");
        FrameSet wcs = (FrameSet) fits.read();
        String text = ChannelText.dump(wcs);
        store("Native", text);
        FrameSet copy = (FrameSet) ChannelText.read(text);
        KeyMap map = new KeyMap();
        map.mapPut0A("WCS", copy.copy(), null);
        store("KeyMap", ChannelText.dump(map));
        for (String encoding : new String[] {"ASDF", "NATIVE"}) {
            MemoryYamlChan chan = new MemoryYamlChan();
            chan.set("YamlEncoding=" + encoding);
            store("YAML", String.valueOf(chan.write(wcs)));
            store("YAML", chan.text());
            endStep();
        }
        useMapping(copy);
        useMapping("to Galactic", wcs.convert(sky("GALACTIC"), ""));
        copy.set("System=FK4");
        useMapping("FK4", copy);
    }

    /** Resamples an image with each of the interpolation kernels that C computes constants for. */
    private void useKernels() {
        int npix = 12;
        double[] in = new double[npix];
        for (int i = 0; i < npix; i++) {
            in[i] = i * i % 7;
        }
        int[] lbnd = {1};
        int[] ubnd = {npix};
        Mapping.Interpolator[] kernels = {
            Mapping.Interpolator.sinc(2),
            Mapping.Interpolator.sincCos(2, 2.0),
            Mapping.Interpolator.sincGauss(2, 2.0),
            Mapping.Interpolator.sincSinc(2, 2.0),
            Mapping.Interpolator.somb(2),
            Mapping.Interpolator.sombCos(2, 2.0),
        };
        ShiftMap map = new ShiftMap(new double[] {0.3});
        for (Mapping.Interpolator kernel : kernels) {
            double[] out = new double[npix];
            map.resampleD(
                    1,
                    lbnd,
                    ubnd,
                    in,
                    null,
                    kernel,
                    new ResampleFlags(),
                    0.0,
                    100,
                    AstObject.AST__BAD,
                    1,
                    lbnd,
                    ubnd,
                    lbnd,
                    ubnd,
                    out,
                    null);
            storeBits("resample", out);
        }
    }

    /**
     * Does the work, from its part {@code first} on and then the parts before that, and gives what each
     * step gave. The order does not change the results: only a conversion to or from AZEL depends on
     * those the thread made before, through the sidereal times it keeps, and there is none here.
     */
    private Map<String, List<String>> work(int first) throws Exception {
        List<Part> parts = Arrays.asList(
                this::useKernels,
                this::useMappings,
                this::useFrames,
                this::useUnits,
                this::useRegions,
                this::useChannels);
        Collections.rotate(parts, -first);
        for (Part part : parts) {
            part.run();
        }
        return values;
    }

    /** The stack of every thread, which shows what a thread that has given no results waits for. */
    private static String stacks() {
        StringBuilder sb = new StringBuilder();
        Thread.getAllStackTraces().forEach((thread, stack) -> {
            sb.append(thread).append('\n');
            for (StackTraceElement at : stack) {
                sb.append("    ").append(at).append('\n');
            }
        });
        return sb.toString();
    }

    /**
     * Runs the threads and compares their results with those of the main thread.
     *
     * @param args {@link #TOGETHER} or {@link #APART}
     * @throws Exception if a thread fails, waits for ever or has other results
     */
    // The parent process reads the outcome from standard output. The threads are daemons, so that one that
    // waits for ever does not keep the program from ending.
    @SuppressWarnings({"PMD.SystemPrintln", "PMD.CloseResource"})
    public static void main(String[] args) throws Exception {
        boolean together = TOGETHER.equals(args[0]);
        CyclicBarrier start = new CyclicBarrier(NTHREAD);
        // MODERN-JAVA(19): try-with-resources on the ExecutorService
        ExecutorService pool = Executors.newFixedThreadPool(NTHREAD, body -> {
            Thread thread = new Thread(body);
            thread.setDaemon(true);
            return thread;
        });
        // A thread that fails is seen first, though the others may be waiting for it.
        CompletionService<Map<String, List<String>>> runs = new ExecutorCompletionService<>(pool);
        for (int i = 0; i < NTHREAD; i++) {
            int first = together ? 0 : i;
            runs.submit(() -> {
                start.await();
                return new ClassInitChild(together ? start : null).work(first);
            });
        }
        List<Map<String, List<String>>> got = new ArrayList<>();
        for (int i = 0; i < NTHREAD; i++) {
            Future<Map<String, List<String>>> run = runs.poll(LIMIT, TimeUnit.SECONDS);
            if (run == null) {
                throw new IllegalStateException("a thread waits for ever\n" + stacks());
            }
            got.add(run.get());
        }
        Map<String, List<String>> want = new ClassInitChild(null).work(0);
        for (Map<String, List<String>> results : got) {
            if (!results.equals(want)) {
                throw new IllegalStateException("a thread has " + results + "\nand the main thread " + want);
            }
        }
        System.out.println(PASSED + ": " + want.size() + " steps");
    }
}
