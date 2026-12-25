package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * {@link MtrSolve} against C's {@code astMtrSolve} and {@code astMtrSolveVec}, bit for bit, from
 * {@code oracle/mtr_solve.json}, a translation of the test in Rust's {@code mappings/mtr_solve.rs}: known
 * matrices at several scales, rows and columns scaled by powers of ten, matrices singular but for
 * rounding, special values, matrices of blocks, and elements near the limits of a double.
 */
class MtrSolveOracleTest {

    private static double[] values(JsonNode bits) {
        double[] v = new double[bits.size()];
        for (int i = 0; i < v.length; i++) {
            v[i] = Double.longBitsToDouble(bits.get(i).bigIntegerValue().longValue());
        }
        return v;
    }

    /** The bits of each value, every NaN being the same one. */
    private static long[] bits(double... v) {
        long[] b = new long[v.length];
        for (int i = 0; i < v.length; i++) {
            b[i] = Double.doubleToLongBits(v[i]);
        }
        return b;
    }

    @Test
    void theSolversMatchTheCLibraryBitForBit() {
        int ran = 0;
        for (JsonNode c : ProbeData.load("mtr_solve").get("CASES")) {
            String name = c.get(0).asText();
            int n = c.get(1).asInt();
            JsonNode solved = c.get(4);
            JsonNode solvedVec = c.get(5);

            double[] a = values(c.get(2));
            double[] y = values(c.get(3));
            double det = MtrSolve.mtrSolve(n, a, y);
            double[] a2 = values(c.get(2));
            double det2 = MtrSolve.mtrSolve(n, a2, null);
            if (solved.isNull()) {
                assertEquals(AstObject.AST__BAD, det, name);
                assertEquals(AstObject.AST__BAD, det2, name);
            } else {
                assertNotEquals(AstObject.AST__BAD, det, name);
                long want = solved.get(0).bigIntegerValue().longValue();
                assertEquals(want, Double.doubleToLongBits(det), name + ": determinant");
                assertArrayEquals(bits(values(solved.get(1))), bits(a), name + ": inverse");
                assertArrayEquals(bits(values(solved.get(2))), bits(y), name + ": solution");
                assertEquals(want, Double.doubleToLongBits(det2), name + ": determinant with no vector");
                assertArrayEquals(bits(a), bits(a2), name + ": inverse with no vector");
            }

            a = values(c.get(2));
            y = values(c.get(3));
            boolean ok = MtrSolve.mtrSolveVec(n, a, y);
            if (solvedVec.isNull()) {
                assertFalse(ok, name + ": mtrSolveVec");
            } else {
                assertTrue(ok, name + ": mtrSolveVec");
                assertArrayEquals(bits(values(solvedVec)), bits(y), name + ": mtrSolveVec");
            }
            ran++;
        }
        assertEquals(190, ran, "cases run");
    }
}
