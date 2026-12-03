package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Translation of Rust {@code tests/test_nan_outputs.rs}: no transformation gives a NaN output; a
 * NaN input is taken to be bad. Each Mapping is given points with a NaN on one input axis at a
 * time, and transformed in each direction it defines.
 *
 * <p>A DssMap, which the Rust test lacks (its
 * constructor is crate-private, as C's is protected), is read from the C fixture.
 */
class NanOutputsTest {

    private static Map<String, Mapping> mappings() {
        Map<String, Mapping> m = new LinkedHashMap<>();
        m.put("UnitMap", new UnitMap(2));
        m.put("ZoomMap", new ZoomMap(2, 2.0));
        m.put("ShiftMap", new ShiftMap(new double[] {1.0, 2.0}));
        m.put("WinMap", new WinMap(new double[] {1.0, -2.0}, new double[] {2.0, 3.0}));
        m.put("PermMap", new PermMap(2, new int[] {2, 1}, 2, new int[] {2, 1}, null));
        m.put("MatrixMap diagonal", new MatrixMap(2, 2, new double[][] {{2.0, 0.0}, {0.0, 3.0}}));
        m.put("MatrixMap full", new MatrixMap(2, 2, new double[][] {{1.0, 0.5}, {0.25, 2.0}}));
        m.put("CmpMap", new CmpMap(new ZoomMap(1, 2.0), new UnitMap(1), false));
        SlaMap sla = new SlaMap();
        sla.add("EQGAL", new double[0]);
        m.put("SlaMap", sla);
        SpecMap spec = new SpecMap(1, 0);
        spec.specAdd("FRTOWV", new double[0]);
        m.put("SpecMap", spec);
        m.put("SphMap", new SphMap());
        TimeMap time = new TimeMap();
        time.timeAdd("MJDTOJD", new double[] {0.0, 0.0});
        m.put("TimeMap", time);
        m.put("PcdMap", new PcdMap(1.0e-3, new double[] {0.5, 0.5}));
        GrismMap grism = new GrismMap();
        grism.set("GrismNR=1.5,GrismNRP=-1.0E-6,GrismWaveR=5000,GrismAlpha=0.1,GrismG=2.0E-4,GrismM=1,"
                + "GrismEps=0.02,GrismTheta=0.03");
        m.put("GrismMap", grism);
        m.put("DssMap", DssMapTest.dss());
        m.put("WcsMap", new WcsMap(2, WcsMap.AST__TAN, 1, 2));
        m.put("LutMap", new LutMap(new double[] {1.0, 2.0, 4.0}, 0.0, 1.0));
        m.put("MathMap", new MathMap(2, 2, new String[] {"y1=x1", "y2=x2*2"}, new String[] {"x1=y1", "x2=y2/2"}));
        m.put("TranMap", new TranMap(new ZoomMap(2, 2.0), new UnitMap(2)));
        m.put("PolyMap", new PolyMap(2, 2, 2, new double[] {1.0, 1.0, 1.0, 0.0, 2.0, 2.0, 0.0, 1.0}, 0, null));
        m.put("UnitNormMap", new UnitNormMap(2, new double[] {0.5, 0.5}));
        return m;
    }

    @Test
    void noTransformationGivesNan() {
        List<String> failures = new ArrayList<>();
        for (Map.Entry<String, Mapping> e : mappings().entrySet()) {
            Mapping map = e.getValue();
            for (boolean forward : new boolean[] {true, false}) {
                if (!(forward ? map.getTranForward() : map.getTranInverse())) {
                    continue;
                }
                int n = forward ? map.getNin() : map.getNout();
                for (int axis = 0; axis < n; axis++) {
                    double[][] in = new double[n][1];
                    for (int i = 0; i < n; i++) {
                        in[i][0] = 0.1 + 0.2 * i;
                    }
                    in[axis][0] = Double.NaN;
                    double[][] out = map.transform(in, 1, forward);
                    for (double[] o : out) {
                        if (Double.isNaN(o[0])) {
                            failures.add(e.getKey() + " forward=" + forward + " NaN on axis " + (axis + 1) + ": "
                                    + Arrays.deepToString(out));
                            break;
                        }
                    }
                }
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }
}
