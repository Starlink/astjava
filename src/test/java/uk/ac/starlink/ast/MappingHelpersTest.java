package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Translation of the unit tests in Rust {@code src/mappings/helpers/mod.rs}. */
class MappingHelpersTest {

    private static final double BAD = AstObject.AST__BAD;

    @Test
    void astEqualDoesNotOverflowNearTheTopOfTheRange() {
        // Scaling by the tolerance multiplier first would make the tolerance infinite.
        assertFalse(MappingHelpers.astEqual(Double.MAX_VALUE, 0.0));
        assertFalse(MappingHelpers.astEqual(-Double.MAX_VALUE, 0.0));
        assertFalse(MappingHelpers.astEqual(Double.MAX_VALUE, -Double.MAX_VALUE));
        assertTrue(MappingHelpers.astEqual(Double.MAX_VALUE, Double.MAX_VALUE));
    }

    @Test
    void astEqualsKeepsItsRelativeTolerance() {
        double a = 1.4204e9;
        assertTrue(MappingHelpers.astEqual(a, a * (1.0 + 1.0e-13)));
        assertFalse(MappingHelpers.astEqual(a, a * (1.0 + 1.0e-9)));
    }

    @Test
    void astEqualsKeepsItsNearZeroFloor() {
        assertTrue(MappingHelpers.astEqual(0.0, 1.0e-13));
        assertFalse(MappingHelpers.astEqual(0.0, 1.0e-11));
    }

    @Test
    void astEqualsBadHandling() {
        assertTrue(MappingHelpers.astEqual(BAD, BAD));
        assertFalse(MappingHelpers.astEqual(BAD, 0.0));
        assertFalse(MappingHelpers.astEqual(0.0, BAD));
    }

    /**
     * Terms that carry the units of an axis can be far below 1e-12 and still differ: shifts of
     * 1e-14 and 5e-14, or scales of 1e-26 and 3e-26 (testwinmap.c), are distinct values; the
     * relative part is astEQUAL's.
     */
    @Test
    void astEqualRelHasNoAbsoluteFloor() {
        assertFalse(MappingHelpers.astEqualRel(1.0e-14, 5.0e-14));
        assertFalse(MappingHelpers.astEqualRel(1.0e-26, 3.0e-26));
        assertFalse(MappingHelpers.astEqualRel(0.0, 1.0e-13));
        double a = 1.4204e9;
        assertTrue(MappingHelpers.astEqualRel(a, a * (1.0 + 1.0e-13)));
        assertFalse(MappingHelpers.astEqualRel(a, a * (1.0 + 1.0e-9)));
        double b = 1.0e-26;
        assertTrue(MappingHelpers.astEqualRel(b, b * (1.0 + 1.0e-13)));
    }

    @Test
    void astEqualRelIdenticalNanAndBad() {
        assertTrue(MappingHelpers.astEqualRel(Double.NaN, Double.NaN));
        assertFalse(MappingHelpers.astEqualRel(Double.NaN, 0.0));
        assertTrue(MappingHelpers.astEqualRel(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY));
        assertTrue(MappingHelpers.astEqualRel(BAD, BAD));
        assertFalse(MappingHelpers.astEqualRel(BAD, 0.0));
        assertFalse(MappingHelpers.astEqualRel(0.0, BAD));
        assertFalse(MappingHelpers.astEqualRel(Double.MAX_VALUE, -Double.MAX_VALUE));
        assertFalse(MappingHelpers.astEqualRel(Double.MAX_VALUE, 0.0));
        assertFalse(MappingHelpers.astEqualRel(Double.POSITIVE_INFINITY, 1.0));
    }
}
