package uk.ac.starlink.ast;

/**
 * Utilities shared by the Mapping classes.
 *
 * <p>Ported from Rust {@code mappings/helpers/mod.rs}.
 */
final class MappingHelpers {

    /** C's {@code DBL_EPSILON}. */
    private static final double DBL_EPSILON = Math.ulp(1.0);

    private MappingHelpers() {}

    /**
     * Whether two values are equal to within a tolerance that scales with them, as C's {@code
     * astEQUALS(a, b, tol)} macro tests: {@code |a - b| <= max(tol * ((|a| + |b|) * DBL_EPSILON),
     * 1e-12)}. The operands are scaled by {@code DBL_EPSILON} before the multiplier is applied, so
     * that operands near the top of the double range do not make the tolerance infinite. Two
     * identical values are equal, as are two NaNs, before the tolerance is applied; this matters
     * for infinite and NaN values, whose difference is a NaN and so within no tolerance. Two bad
     * values are equal; a bad value and a good one are not.
     */
    static boolean astEquals(double a, double b, double tol) {
        if (a == b || (Double.isNaN(a) && Double.isNaN(b))) {
            return true;
        }
        if (a == AstObject.AST__BAD) {
            return b == AstObject.AST__BAD;
        }
        if (b == AstObject.AST__BAD) {
            return false;
        }
        double eps = Math.max(tol * ((Math.abs(a) + Math.abs(b)) * DBL_EPSILON), 1.0e-12);
        return Math.abs(a - b) <= eps;
    }

    /** {@link #astEquals} with AST's standard multiplier, 1e5, as C's {@code astEQUAL} macro. */
    static boolean astEqual(double a, double b) {
        return astEquals(a, b, 1.0e5);
    }

    /**
     * Whether two values that carry the units of a coordinate axis, such as the terms of a WinMap
     * or the factor of a ZoomMap, are equal, as C's {@code astEQUALREL} macro (object.h) tests:
     * {@code |a - b| <= 1e5 * ((|a| + |b|) * DBL_EPSILON)}, astEQUAL's relative tolerance without
     * its absolute floor of 1e-12, so zero is equal only to zero. Two identical values are equal
     * (two bad values included), as are two NaNs; a bad value and any other value are not, and
     * neither is a value that is not finite and any other value, their difference not being
     * finite.
     */
    static boolean astEqualRel(double a, double b) {
        if (a == b || (Double.isNaN(a) && Double.isNaN(b))) {
            return true;
        }
        if (a == AstObject.AST__BAD || b == AstObject.AST__BAD) {
            return false;
        }
        double diff = Math.abs(a - b);
        // C: astEQUALREL, (fabs(aa-bb) <= DBL_MAX) && (fabs(aa-bb) <= 1.0E5*((fabs(aa)+fabs(bb))*DBL_EPSILON)).
        return diff <= Double.MAX_VALUE && diff <= 1.0e5 * ((Math.abs(a) + Math.abs(b)) * DBL_EPSILON);
    }
}
