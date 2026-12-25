package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * {@link Region#getRegionMesh} and {@link Circle#circlePars} against C ({@code
 * probes/region_mesh_circle_pars_probe}), and C's test of the grid of a Box in a CmpFrame ({@code
 * check_frame_grid}, testcmpframe.c).
 */
class RegionMeshProbeTest {

    private static final double BAD = AstObject.AST__BAD;

    private static final Map<String, String> PROBE = ProbeOutput.load("region_mesh_circle_pars_probe");

    private static final double[] LO = {1.0, 2.0, 3.0};

    private static final double[] HI = {3.0, 5.0, 7.0};

    private static Region meshSize(Region reg, int size) {
        reg.setMeshSize(size);
        return reg;
    }

    private static Circle circle() {
        return new Circle(new Frame(2), new double[] {1.0, 2.0}, 2.0, null);
    }

    private static Circle skyCircle() {
        return new Circle(new SkyFrame(), new double[] {0.0, 0.5}, 0.1, null);
    }

    private static Region region(String name) {
        switch (name) {
            case "box":
                return meshSize(new Box(new Frame(2), 1, LO, HI, null), 20);
            case "box3":
                return meshSize(new Box(new Frame(3), 1, LO, HI, null), 50);
            case "sky_circle":
                return meshSize(skyCircle(), 20);
            case "zoomed":
                return meshSize(circle(), 20).mapRegion(new ZoomMap(2, 3.0), new Frame(2));
            case "unbounded":
                return new Interval(new Frame(1), new double[] {BAD}, new double[] {1.0}, null);
            case "remapped":
                Region remapped = region("sky_circle");
                remapped.set("System=GALACTIC");
                return remapped;
            case "negated":
                Region negated = meshSize(circle(), 20);
                negated.negate();
                return negated;
            default:
                throw new IllegalArgumentException(name);
        }
    }

    private static double[] numbers(String line) {
        String[] words = line.split(" ", -1);
        double[] out = new double[words.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = Double.parseDouble(words[i]);
        }
        return out;
    }

    private static void checkMesh(double[][] mesh, String[] lines, String what) {
        assertEquals(lines.length, mesh[0].length, what);
        for (int i = 0; i < lines.length; i++) {
            double[] got = new double[mesh.length];
            for (int j = 0; j < got.length; j++) {
                got[j] = mesh[j][i];
            }
            CValues.assertCValues(got, numbers(lines[i]), what + " point " + i);
        }
    }

    @Test
    void meshesMatchC() {
        int run = 0;
        for (Map.Entry<String, String> c : PROBE.entrySet()) {
            String what = c.getKey();
            if (what.startsWith("pars_")) {
                continue;
            }
            Region reg = region(what.substring(0, what.indexOf(' ')));
            boolean surface = what.endsWith(" surface");
            String dump = ChannelText.dump(reg);
            if (c.getValue().startsWith("status ")) {
                AstException e = assertThrows(AstException.class, () -> reg.getRegionMesh(surface), what);
                assertEquals(c.getValue().trim(), "status " + e.getStatusName(), what);
            } else {
                String[] lines = c.getValue().trim().split("\n", -1);
                double[][] mesh = reg.getRegionMesh(surface);
                checkMesh(mesh, lines, what);
                for (double[] row : mesh) {
                    row[0] = -99.0;
                }
                checkMesh(reg.getRegionMesh(surface), lines, what);
            }
            assertEquals(dump, ChannelText.dump(reg), what);
            run++;
        }
        assertEquals(14, run);
    }

    @Test
    void circleParsMatchC() {
        Circle remapped = skyCircle();
        remapped.set("System=GALACTIC");
        Circle negated = circle();
        negated.negate();
        checkPars("pars_2d", circle());
        checkPars("pars_1d", new Circle(new Frame(1), new double[] {1.0}, 2.0, null));
        checkPars("pars_3d", new Circle(new Frame(3), LO, 2.0, null));
        checkPars("pars_sky", skyCircle());
        checkPars("pars_remapped", remapped);
        checkPars("pars_negated", negated);
    }

    private static void checkPars(String name, Circle circle) {
        String[] want = PROBE.get(name).trim().split("\n", -1);
        String dump = ChannelText.dump(circle);
        for (int n = 0; n < 2; n++) {
            double[][] got = circle.circlePars();
            assertEquals(3, got.length, name);
            for (int i = 0; i < 3; i++) {
                CValues.assertCValues(got[i], numbers(want[i]), name);
                got[i][0] = -99.0;
            }
        }
        assertEquals(dump, ChannelText.dump(circle), name);
    }

    /** {@code check_frame_grid}: 3 values on the first axis, each with the 4 values of the second. */
    @Test
    void theGridOfABoxInACmpFrameIsACrossProduct() {
        Box box = new Box(
                new CmpFrame(new Frame(1), new Frame(1)), 1, new double[] {0.0, 0.0}, new double[] {1.0, 2.0}, null);
        box.setMeshSize(12);
        double[][] pts = box.getRegionMesh(false);
        assertEquals(12, pts[0].length, "check 14");
        for (int i = 0; i < 12; i++) {
            int first = i / 4;
            assertEquals(0.5 * first, pts[0][i], 1.0e-12, "check 15");
            assertEquals(2.0 / 3.0 * (i % 4), pts[1][i], 1.0e-12, "check 15");
        }
    }

    /** {@code checkSinglePointBoxMesh} (testregions.c): the mesh of a Box that is a point is that point. */
    @Test
    void theMeshOfASinglePointBoxIsThatPoint() {
        Box box = new Box(new Frame(2), 1, new double[] {1.0, 3.0}, new double[] {1.0, 3.0}, null);
        double[][] mesh = box.getRegionMesh(true);
        assertEquals(1, mesh[0].length);
        assertEquals(1.0, mesh[0][0]);
        assertEquals(3.0, mesh[1][0]);
    }
}
