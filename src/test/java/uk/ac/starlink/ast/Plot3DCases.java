package uk.ac.starlink.ast;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import uk.ac.starlink.ast.testsupport.Fixtures;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * The Frames, Plot3Ds and changes that the cases of the C probes of Plot3D name, built as the
 * probes ({@code tools/oracle_fixtures/plot3d_*_probe.c}) and Rust {@code tests/test_plot3d.rs}
 * build them.
 */
public final class Plot3DCases {

    /** The planes in the order in which the probes give them. */
    static final int[] PLANES = {Plot3D.XY, Plot3D.XZ, Plot3D.YZ};

    static final float[] UNIT_BOX = {-1f, -1f, -1f, 1f, 1f, 1f};

    static final double[] TEST1_BOX = {0.5, 0.5, 0.5, 155.5, 107.5, 1640.5};

    /** A row of the fixtures' {@code plot3d/cases.txt}. */
    public static final class Row {
        public final String name;

        final String input;

        final String attributes;

        public final float[] graphbox;

        final double[] basebox;

        /** Millimetres for each world unit, by which text is sized. */
        final double mm;

        /** What to do with the Plot3D, in turn. */
        public final List<String> actions;

        /** The camera: {@code auto}, ten numbers (eye, target, up vector and screen distance), or nothing. */
        public final String camera;

        private Row(String line) {
            String[] f = line.trim().split("\\s*\\|\\s*", -1);
            if (f.length != 9) {
                throw new IllegalArgumentException(line);
            }
            name = f[0];
            input = f[1];
            attributes = f[2];
            double[] box = numbers(f[3]);
            graphbox = new float[box.length];
            for (int i = 0; i < box.length; i++) {
                graphbox[i] = (float) box[i];
            }
            basebox = numbers(f[4]);
            mm = f[5].isEmpty() ? 200.0 : Double.parseDouble(f[5]);
            actions = Collections.unmodifiableList(Arrays.asList(f[6].split("\\s+", -1)));
            camera = f[7];
        }

        private static double[] numbers(String text) {
            return Arrays.stream(text.split("\\s+", -1))
                    .mapToDouble(Double::parseDouble)
                    .toArray();
        }

        private Frame frame() {
            return input.endsWith(".head") ? readHeader(input) : readDump(input);
        }

        /** The Plot3D, before any of the actions. */
        Plot3D build() {
            return withAttributes(new Plot3D(frame(), graphbox, basebox));
        }

        /** The Plot3D made with a Grf3D, before any of the actions. */
        public Plot3D build(Grf3D grf) {
            return withAttributes(new Plot3D(frame(), graphbox, basebox, grf));
        }

        private Plot3D withAttributes(Plot3D p) {
            if (!attributes.isEmpty()) {
                p.set(attributes);
            }
            return p;
        }
    }

    private Plot3DCases() {}

    /** The rows of {@code plot3d/cases.txt}. */
    public static List<Row> rows() {
        List<Row> out = new ArrayList<>();
        for (String line : Fixtures.read("plot3d/cases.txt").split("\n", -1)) {
            if (line.indexOf('|') >= 0 && line.charAt(0) != '#') {
                out.add(new Row(line));
            }
        }
        return out;
    }

    /** The object in the Native dump {@code rel} of the fixtures. */
    static Frame readDump(String rel) {
        return (Frame) ChannelText.read(Fixtures.read(rel));
    }

    /** The FrameSet the FITS header {@code rel} of the fixtures describes. */
    static FrameSet readHeader(String rel) {
        FitsChan fc = new FitsChan();
        try {
            for (String card : Files.readAllLines(Fixtures.root().resolve(rel), StandardCharsets.ISO_8859_1)) {
                fc.putFits(card, false);
            }
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        fc.clear("Card");
        return (FrameSet) fc.read();
    }

    static Frame basic(int naxes, String domain) {
        Frame f = new Frame(naxes);
        if (!domain.isEmpty()) {
            f.setDomain(domain);
        }
        return f;
    }

    private static FrameSet joined(Mapping map, Frame frame) {
        FrameSet fs = new FrameSet(basic(3, "PIX"));
        fs.addFrame(FrameSet.AST__BASE, map, frame);
        return fs;
    }

    private static CmpFrame galacticAndExtra() {
        SkyFrame sky = new SkyFrame();
        sky.setSystem("Galactic");
        return new CmpFrame(sky, basic(1, "EXTRA"));
    }

    /** The Frame a case id names; null for the id {@code null}. */
    static Frame frame(String id) {
        switch (id) {
            case "null":
                return null;
            case "frame2":
                return basic(2, "");
            case "frame3":
                return basic(3, "CUBE");
            case "frame4":
                return basic(4, "HYPER");
            case "test1":
                return readDump("programs/testplot3d/plot3d-test1.ast");
            case "cube":
                return readHeader("wcsconv/inputs/skyspec3d.head");
            case "cube_perm":
                // The spectral axis first, then RA and Dec, in both the pixel and the world Frames.
                FrameSet fs = readHeader("wcsconv/inputs/skyspec3d.head");
                int ci = fs.getCurrent();
                fs.setCurrent(fs.getBase());
                fs.permAxes(new int[] {3, 1, 2});
                fs.setCurrent(ci);
                fs.permAxes(new int[] {3, 1, 2});
                return fs;
            case "skywrap":
                return joined(new UnitMap(3), new CmpFrame(new SkyFrame(), basic(1, "EXTRA")));
            case "matrix":
                return joined(
                        new MatrixMap(3, 3, new double[][] {{1.0, 0.5, 0.25}, {0.5, 1.0, 0.5}, {0.25, 0.5, 1.0}}),
                        basic(3, "WORLD"));
            case "plot3d_of_plot3d":
                return new Plot3D(frame("test1"), UNIT_BOX, TEST1_BOX);
            case "region":
                return readDump("plot3d/inputs/box3d.ast");
            default:
                throw new IllegalArgumentException("unknown frame id " + id);
        }
    }

    /** The Plot3D of a case with an id, a graphics box and a base box. */
    static Plot3D build(JsonNode c) {
        return new Plot3D(frame(c.get("id").asText()), floats(c.get("graphbox")), doubles(c.get("basebox")));
    }

    /** The Plot3D an attribute case starts from. */
    static Plot3D attrsStart(String id) {
        switch (id) {
            case "test1":
                return new Plot3D(frame("test1"), UNIT_BOX, TEST1_BOX);
            case "null":
                return new Plot3D(null, new float[] {0f, 0f, 0f, 1f, 1f, 1f}, new double[] {0, 0, 0, 10, 20, 30});
            default:
                throw new IllegalArgumentException("unknown Plot3D " + id);
        }
    }

    /** Applies a change's operations, separated by semicolons, in turn. */
    static void change(Plot3D p, String ops) {
        for (String op : ops.split(";", -1)) {
            applyOp(p, op);
        }
    }

    private static void applyOp(Plot3D p, String op) {
        String[] parts = op.split(":", 3);
        switch (parts[0]) {
            case "set_current":
                p.setCurrent(Integer.parseInt(parts[1]));
                break;
            case "clear_current":
                p.clearCurrent();
                break;
            case "add_galactic":
                p.addFrame(FrameSet.AST__CURRENT, new UnitMap(3), galacticAndExtra());
                p.setCurrent(p.getNframe());
                break;
            case "add_frameset":
                FrameSet other = new FrameSet(basic(3, "MERGED"));
                other.addFrame(FrameSet.AST__BASE, new UnitMap(3), galacticAndExtra());
                p.addFrame(FrameSet.AST__CURRENT, new UnitMap(3), other);
                break;
            case "remap_zoom":
                int n = Integer.parseInt(parts[1]);
                p.remapFrame(n, new ZoomMap(p.getFrame(n).getNaxes(), 2.0));
                break;
            case "add_perm":
                p.addFrame(
                        FrameSet.AST__CURRENT,
                        new PermMap(3, new int[] {2, 3, 1}, 3, new int[] {3, 1, 2}, null),
                        basic(3, "PERM"));
                break;
            case "perm_axes":
                String[] axes = parts[1].split(",", -1);
                int[] perm = new int[axes.length];
                for (int i = 0; i < perm.length; i++) {
                    perm[i] = Integer.parseInt(axes[i]);
                }
                p.permAxes(perm);
                break;
            case "set_unit":
                p.setUnit(Integer.parseInt(parts[1]), parts[2]);
                break;
            case "set_label":
                p.setLabel(Integer.parseInt(parts[1]), parts[2]);
                break;
            case "clear_label":
                p.clear("Label(" + parts[1] + ")");
                break;
            case "set_title":
                p.setTitle(parts[1]);
                break;
            case "set_digits":
                p.setDigits(Integer.parseInt(parts[1]));
                break;
            case "set_epoch_mjd":
                p.set("Epoch=MJD " + parts[1]);
                break;
            case "remove_frame":
                p.removeFrame("current".equals(parts[1]) ? FrameSet.AST__CURRENT : Integer.parseInt(parts[1]));
                break;
            case "find_frame":
                // Only the Frame of the Domain matches a Frame with it.
                if (p.findFrame(basic(3, parts[1]), parts[1]) == null) {
                    throw new AssertionError("no Frame " + parts[1]);
                }
                break;
            default:
                throw new IllegalArgumentException("unknown operation " + op);
        }
    }

    static double[] doubles(JsonNode arr) {
        double[] out = new double[arr.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = ProbeData.toDouble(arr.get(i));
        }
        return out;
    }

    static float[] floats(JsonNode arr) {
        float[] out = new float[arr.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = (float) ProbeData.toDouble(arr.get(i));
        }
        return out;
    }

    /** The status an error code of a capture, such as {@code Badbx}, stands for. */
    static int status(String code) {
        String name = "Threedfset".equals(code) ? "AST__3DFSET" : "AST__" + code.toUpperCase(Locale.ROOT);
        try {
            return AstException.class.getField(name).getInt(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalArgumentException(name, e);
        }
    }

    /** The dump of a Plot3D's FrameSet part and of each of its three Plots. */
    static List<String> dumps(Plot3D p) {
        List<String> out = new ArrayList<>();
        out.add(ChannelText.dump(new FrameSet(p).copy()));
        for (int plane : PLANES) {
            out.add(ChannelText.dump(p.plane(plane)));
        }
        return out;
    }
}
