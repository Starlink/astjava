package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * {@link Mapping#transformInto} and {@link Mapping#transformIntoNan} give the same bits for every
 * Mapping of the fixtures, but for the bad value, which is {@code AST__BAD} for one and NaN for the
 * other.
 *
 * <p>Each Mapping, and each Mapping of which it is made, is given points whose coordinates are
 * good, bad, NaN and infinite, in calls of a few points and of enough for the classes that work
 * on blocks of points.
 */
class KernelPathsTest {

    private static final double BAD = AstObject.AST__BAD;

    private static final int[] SIZES = {1, 5, 90};

    private static final double[] SCALES = {1.0, 700.0, 1.0E4};

    /** The classes that no fixture holds, or that only a test can make. */
    private static List<Mapping> others() {
        List<Mapping> maps = new ArrayList<>();
        SphMap sph = new SphMap();
        sph.setPolarLong(BAD);
        maps.add(sph);
        maps.add(new SelectorMap(
                new Region[] {new Circle(new Frame(2), 1, new double[] {0.0, 0.0}, new double[] {1.0}, null)}, 5.0));
        maps.add(new SelectorMap(
                new Region[] {new Circle(new Frame(2), 1, new double[] {0.0, 0.0}, new double[] {1.0}, null)}, BAD));
        maps.add(new IntraMap(new ResampleArgumentsTest.ShiftUpToFive(Double.NaN)));
        maps.add(new NormMap(new SkyFrame()));
        maps.add(new RateMap(new ZoomMap(2, 3.0), 1, 1));
        maps.add(new LutMap(new double[] {1.0, BAD, 4.0, 5.0, 5.5}, 0.0, 1.0));
        maps.add(new PermMap(2, new int[] {-1, -2}, 2, new int[] {1, -2}, new double[] {BAD, Double.NaN}));
        maps.add(new NoInverseMap());
        return maps;
    }

    /** {@code map} and every Mapping of which it is made. */
    private static void collect(Mapping map, List<Mapping> into) {
        into.add(map);
        Mapping[] parts = map.decompose(null, null);
        if (parts.length == 2 && parts[1] != null) {
            collect(parts[0], into);
            collect(parts[1], into);
        }
        if (map instanceof FrameSet) {
            collect(((FrameSet) map).getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT), into);
        }
    }

    /** Coordinates about the size of {@code scale}, some of them bad, NaN or infinite. */
    private static double[][] points(int naxes, int npoint, double scale) {
        double[][] in = new double[naxes][npoint];
        for (int c = 0; c < naxes; c++) {
            for (int p = 0; p < npoint; p++) {
                switch ((p * 7 + c * 11) % 23) {
                    case 3:
                        in[c][p] = BAD;
                        break;
                    case 8:
                        in[c][p] = Double.NaN;
                        break;
                    case 13:
                        in[c][p] = Double.POSITIVE_INFINITY;
                        break;
                    case 17:
                        in[c][p] = Double.NEGATIVE_INFINITY;
                        break;
                    case 20:
                        in[c][p] = 0.0;
                        break;
                    default:
                        in[c][p] = scale * (0.37 * p / npoint + 0.11 * (c + 1) - 0.2);
                }
            }
        }
        return in;
    }

    /** The outputs of one of the two methods, or the status of the error it gives. */
    private static Object run(Mapping original, double[][] in, int npoint, boolean forward, boolean nan) {
        // A copy, since a MathMap can use random numbers, of which a copy starts the same sequence.
        Mapping map = (Mapping) original.copy();
        double[][] out = new double[forward ? map.getNout() : map.getNin()][npoint];
        try {
            if (nan) {
                // Work arrays hold old values, so a kernel must write every output.
                for (double[] axis : out) {
                    Arrays.fill(axis, -77.25);
                }
                map.transformIntoNan(in, npoint, forward, out);
            } else {
                map.transformInto(in, npoint, forward, out);
            }
        } catch (AstException e) {
            return e.getStatus();
        }
        return out;
    }

    /** What is wrong between the outputs of the two methods, or null. */
    private static String compare(Object ordinary, Object nan) {
        if (!(ordinary instanceof double[][]) || !(nan instanceof double[][])) {
            return ordinary.equals(nan) ? null : "one gives an error and the other does not";
        }
        double[][] a = (double[][]) ordinary;
        double[][] b = (double[][]) nan;
        for (int c = 0; c < a.length; c++) {
            for (int p = 0; p < a[c].length; p++) {
                boolean same = a[c][p] == BAD
                        ? Double.isNaN(b[c][p])
                        : Double.doubleToRawLongBits(a[c][p]) == Double.doubleToRawLongBits(b[c][p]);
                if (Double.isNaN(a[c][p]) || b[c][p] == BAD || !same) {
                    return "output " + c + " of point " + p + ": " + a[c][p] + " and " + b[c][p];
                }
            }
        }
        return null;
    }

    private static void check(Mapping map, String what, Map<String, Integer> seen, List<String> failures) {
        seen.merge(map.astClass(), 1, Integer::sum);
        for (boolean forward : new boolean[] {true, false}) {
            if (!(forward ? map.getTranForward() : map.getTranInverse())) {
                continue;
            }
            for (int npoint : SIZES) {
                for (double scale : SCALES) {
                    double[][] in = points(forward ? map.getNin() : map.getNout(), npoint, scale);
                    double[][] kept = new double[in.length][];
                    for (int c = 0; c < in.length; c++) {
                        kept[c] = in[c].clone();
                    }
                    String problem = compare(run(map, in, npoint, forward, false), run(map, in, npoint, forward, true));
                    if (problem != null) {
                        failures.add(map.astClass() + " of " + what + " forward=" + forward + " npoint=" + npoint
                                + " scale=" + scale + ": " + problem);
                    }
                    for (int c = 0; c < in.length; c++) {
                        for (int p = 0; p < npoint; p++) {
                            if (Double.compare(kept[c][p], in[c][p]) != 0) {
                                failures.add(map.astClass() + " of " + what + " changes its input");
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    void bothPathsGiveTheSameBits() {
        List<String> names = new ArrayList<>(SerialisationCorpusTest.simplifyFixtures());
        names.addAll(SerialisationCorpusTest.framesetFixtures());
        names.addAll(SerialisationCorpusTest.serialisationFixtures());
        Map<String, Integer> seen = Collections.synchronizedMap(new TreeMap<>());
        List<String> failures = Collections.synchronizedList(new ArrayList<>());
        names.parallelStream().forEach(name -> {
            AstObject obj;
            try {
                obj = ChannelText.read(Fixtures.read(name));
            } catch (AstException e) {
                // A fixture that C refuses too: other tests hold its error.
                return;
            }
            if (obj instanceof Mapping) {
                List<Mapping> maps = new ArrayList<>();
                collect((Mapping) obj, maps);
                for (Mapping map : maps) {
                    check(map, name, seen, failures);
                }
            }
        });
        for (Mapping map : others()) {
            check(map, "others", seen, failures);
        }
        Collections.sort(failures);
        assertTrue(failures.isEmpty(), failures.size() + " differ:\n" + String.join("\n", failures));
        List<String> missing = new ArrayList<>();
        for (String cls : CLASSES) {
            if (!seen.containsKey(cls)) {
                missing.add(cls);
            }
        }
        assertEquals(Collections.emptyList(), missing, "classes with no Mapping tested; tested " + seen);
    }

    /** The classes with a kernel of their own, but for the Plots and the Region classes. */
    private static final String[] CLASSES = {
        "ChebyMap", "CmpFrame", "CmpMap", "DssMap", "Frame", "FrameSet", "GrismMap", "IntraMap", "LutMap",
        "MathMap", "MatrixMap", "NormMap", "PcdMap", "PermMap", "PolyMap", "RateMap", "SelectorMap", "ShiftMap",
        "SlaMap", "SpecMap", "SphMap", "SplineMap", "SwitchMap", "TimeMap", "TranMap", "UnitMap", "UnitNormMap",
        "WcsMap", "WinMap", "XphMap", "ZoomMap"
    };
}
