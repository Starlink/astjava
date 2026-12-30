package uk.ac.starlink.ast;

/** Functions of the C library that {@code java.lang.Math} lacks or defines differently. */
final class CMath {

    private CMath() {}

    /**
     * C's {@code round}: to the nearest integer, halfway cases away from zero. The fraction is
     * found as the difference of the magnitude and its floor, which is exact, so a value just
     * below a half is not rounded up; infinities, NaN and signed zeros are returned as given.
     */
    static double roundHalfAway(double x) {
        double a = Math.abs(x);
        double fl = Math.floor(a);
        return Math.copySign(a - fl >= 0.5 ? fl + 1.0 : fl, x);
    }

    /**
     * C's {@code pow}: 1 to any power is 1, and -1 to an infinite power is 1, where {@link Math#pow}
     * gives NaN for an infinite power of either.
     */
    static double pow(double x, double y) {
        if (x == 1.0 || (x == -1.0 && Double.isInfinite(y))) {
            return 1.0;
        }
        return Math.pow(x, y);
    }

    /**
     * C's {@code pow( 10.0, x )}. For a whole number {@code x} the correctly rounded power of ten
     * is the nearest double to the decimal {@code 1e<x>}, which the C library's {@code pow} gives
     * for the powers of ten that matter here and {@link Math#pow} does not always (it is 1 ulp out
     * for {@code 1e-5}).
     */
    static double powTen(double x) {
        if (x == Math.rint(x) && Math.abs(x) <= 400.0) {
            return Double.parseDouble("1e" + (int) x);
        }
        return Math.pow(10.0, x);
    }
}
