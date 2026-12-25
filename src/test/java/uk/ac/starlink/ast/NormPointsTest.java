package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Translation of Rust {@code tests/test_norm_points.rs}: normalising a set of points, as C's
 * {@code astNormPoints} does through each class's {@code astNormalPoints}. A SkyFrame asked for
 * contiguous values keeps its longitudes on one side of the widest gap between them, a CmpFrame
 * hands each component its own axes, and a FrameSet hands the points to its current Frame. The expected values come from C ({@code
 * oracle/norm_points.json}, from {@code tools/oracle_fixtures/norm_points_probe.c}).
 *
 * <p>{@code a_circle_mesh_is_normalised_as_c_does} normalises the boundary mesh of a Circle in
 * its Frame, as C's {@code astGetRegionMesh} (not in jniast) does, through the package-private
 * {@code regMesh} and {@code normalPoints}.
 */
class NormPointsTest {

    private static final JsonNode CONSTS = ProbeData.load("norm_points");

    private static final double D2R = Math.PI / 180.0;

    /**
     * The probe's points as {@code [ncoord][npoint]}, longitude on axis {@code lonAxis + 1} and
     * latitude on the other of the first two, with a third value of 7.5 when {@code ncoord} is 3.
     */
    private static double[][] points(int ncoord, int lonAxis) {
        JsonNode lon = CONSTS.get("LON");
        JsonNode lat = CONSTS.get("LAT");
        int npoint = lon.size();
        double[][] out = new double[ncoord][npoint];
        for (int i = 0; i < npoint; i++) {
            out[lonAxis][i] = ProbeData.toDouble(lon.get(i)) * D2R;
            out[1 - lonAxis][i] = ProbeData.toDouble(lat.get(i)) * D2R;
            if (ncoord == 3) {
                out[2][i] = 7.5;
            }
        }
        return out;
    }

    @Test
    void normPointsFollowsTheCLibrary() {
        SkyFrame sky = new SkyFrame();
        SkyFrame swapped = (SkyFrame) sky.copy();
        swapped.permAxes(new int[] {2, 1});
        CmpFrame cmp = new CmpFrame((SkyFrame) sky.copy(), new Frame(1));
        FrameSet fs = new FrameSet((SkyFrame) sky.copy());
        int npoint = CONSTS.get("LON").size();

        List<String> failures = new ArrayList<>();
        int ran = 0;
        for (JsonNode c : CONSTS.get("CASES")) {
            String name = c.get(0).asText();
            double[][] got;
            switch (name) {
                case "sky":
                    got = sky.normPoints(npoint, 2, points(2, 0), false, 2);
                    break;
                case "sky_contig":
                    got = sky.normPoints(npoint, 2, points(2, 0), true, 2);
                    break;
                case "sky_swapped_contig":
                    got = swapped.normPoints(npoint, 2, points(2, 1), true, 2);
                    break;
                case "frameset_contig":
                    got = fs.normPoints(npoint, 2, points(2, 0), true, 2);
                    break;
                case "cmpframe_contig":
                    got = cmp.normPoints(npoint, 3, points(3, 0), true, 3);
                    break;
                default:
                    throw new IllegalStateException("unexpected case " + name);
            }
            ran++;
            JsonNode want = c.get(1);
            assertEquals(npoint, want.size(), name + ": number of points");
            for (int i = 0; i < npoint; i++) {
                JsonNode w = want.get(i);
                double[] wantRow = new double[w.size()];
                double[] gotRow = new double[got.length];
                for (int k = 0; k < wantRow.length; k++) {
                    wantRow[k] = ProbeData.toDouble(w.get(k));
                }
                for (int k = 0; k < gotRow.length; k++) {
                    gotRow[k] = got[k][i];
                }
                if (!CValues.cValuesEq(gotRow, wantRow)) {
                    failures.add(name + " point " + i + ": got " + Arrays.toString(gotRow) + ", C gives "
                            + Arrays.toString(wantRow));
                }
            }
        }
        assertEquals(5, ran, "the cases the C probe recorded");
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    @Test
    void aCircleMeshIsNormalisedAsCDoes() {
        Circle circle = new Circle(new SkyFrame(), new double[] {0.0, 0.0}, 5.0 * D2R, null);
        double[][] mesh = circle.regMesh();
        int np = mesh[0].length;
        double[][] got = circle.normalPoints(mesh, np, true);
        JsonNode want = CONSTS.get("CIRCLE_MESH");
        assertEquals(want.size(), np, "number of points");
        List<String> failures = new ArrayList<>();
        for (int i = 0; i < np; i++) {
            double[] wantRow = {
                ProbeData.toDouble(want.get(i).get(0)),
                ProbeData.toDouble(want.get(i).get(1))
            };
            double[] gotRow = {got[0][i], got[1][i]};
            if (!CValues.cValuesEq(gotRow, wantRow)) {
                failures.add(
                        "point " + i + ": got " + Arrays.toString(gotRow) + ", C gives " + Arrays.toString(wantRow));
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    /**
     * A coordinate count other than the Frame's axis count is {@code AST__DIMIN} (frame.c:7994),
     * whichever class normalises the points.
     */
    @Test
    void normPointsRejectsAWrongCoordinateCount() {
        SkyFrame sky = new SkyFrame();
        Frame[] frames = {
            new Frame(2),
            sky,
            new CmpFrame((SkyFrame) sky.copy(), new Frame(1)),
            new FrameSet((SkyFrame) sky.copy()),
            new Circle((SkyFrame) sky.copy(), new double[] {0.0, 0.0}, 0.1, null)
        };
        // The class names C's message gives.
        String[] classes = {"Frame", "SkyFrame", "CmpFrame", "FrameSet", "Circle"};
        for (int i = 0; i < frames.length; i++) {
            Frame frame = frames[i];
            String cls = classes[i];
            for (int ncoord : new int[] {1, 4}) {
                double[][] in = new double[ncoord][1];
                for (double[] row : in) {
                    Arrays.fill(row, 0.5);
                }
                for (boolean contig : new boolean[] {false, true}) {
                    AstException e = assertThrows(
                            AstException.class, () -> frame.normPoints(1, ncoord, in, contig, frame.getNaxes()));
                    assertEquals(AstException.AST__DIMIN, e.getStatus(), cls + ", " + ncoord + " coordinates");
                    String want = "astNormPoints(" + cls + "): The number of input axes (" + ncoord
                            + ") is not the same as the number of axes in the " + cls + " (" + frame.getNaxes()
                            + ").";
                    assertTrue(e.getMessage().contains(want), e.getMessage());
                }
            }
        }
    }
}
