package uk.ac.starlink.ast.internal.vmath;

/**
 * Sines, cosines and arctangents, and the conversion of points between Cartesian and spherical
 * coordinates, in arithmetic that a compiler can vectorise: a port of the AST library's {@code vmath.c}.
 *
 * <p>The functions derive from fdlibm's {@code s_atan.c}, {@code e_atan2.c}, {@code e_rem_pio2.c}, {@code
 * k_sin.c} and {@code k_cos.c}, but carry the rounding errors that fdlibm lets into its results, so that
 * each result is within one unit in the last place of the exact value. They use only additions,
 * multiplications, divisions and square roots, and so give the same bits on every platform, which {@link
 * Math} does not. They are the bits that C gives for a processor without a fused multiply-add, which Java 8
 * has no access to.
 *
 * <p>Each formula is written once, in a small function that gives one value. The functions of a point put
 * them together for one point, and the loops of a block take many points through one step after another. A
 * loop that is short, has no branches and no calls that are not inlined, and reads and writes arrays that
 * are its arguments, is one that HotSpot can vectorise. So where C selects between alternatives, the
 * functions here find the same value with arithmetic that is exact, or look it up in a table.
 *
 * <p>A coordinate that is AST__BAD or NaN is bad. The {@code bad} argument of a function is the value to
 * give a bad result, and an output that is not a number is also given that value.
 */
// The constants are written as fdlibm writes them, so that they can be checked against it digit for digit.
@SuppressWarnings("FloatingPointLiteralPrecision")
public final class VMath {

    /** The value of AST__BAD. */
    private static final double BAD = -Double.MAX_VALUE;

    /** The difference between one and the next double. */
    private static final double EPSILON = 2.220446049250313e-16;

    // Limits of the arguments of an arctangent: see atan2Covers.
    private static final double TWO_511 = 6.703903964971298549787012499102923e+153;
    private static final double TWO_M511 = 1.491668146240041348658193063092585e-154;
    private static final double TWO_M967 = 8.016673440035891e-292;

    /** pi, and what remains of it. */
    private static final double PI_HI = 3.14159265358979311600e+00;

    private static final double PI_LO = 1.2246467991473531772e-16;

    /** 1.5 * 2^52: adding and then subtracting it rounds to the nearest integer. */
    private static final double TOINT = 1.5 / EPSILON;

    /** 2/pi, and then pi/2 in three parts of 33 bits and what remains after them. */
    private static final double INVPIO2 = 6.36619772367581382433e-01;

    private static final double PIO2_1 = 1.57079632673412561417e+00;
    private static final double PIO2_2 = 6.07710050630396597660e-11;
    private static final double PIO2_3 = 2.02226624871116645580e-21;
    private static final double PIO2_3T = 8.47842766036889956997e-32;

    /**
     * The largest argument for a sine or cosine. fdlibm's medium-size reduction, in which the product of
     * the quadrant number and each part of pi/2 is exact, holds up to 2^20*pi/2.
     */
    private static final double MAX_ARG = 1.0e6;

    /** A little less than pi/4: an angle no larger than this is in quadrant 0. */
    private static final double SMALL_ANGLE = 0.785;

    // For each of fdlibm's five intervals of the argument of an arctangent, the numbers S and T for which
    // the reduced argument is (S*q - T)/(T*q + S), and the arctangent of T/S in two parts.
    private static final double[] REDUCE_S = {1.0, 2.0, 1.0, 1.0, 0.0};
    private static final double[] REDUCE_T = {0.0, 1.0, 1.0, 1.5, 1.0};
    private static final double[] ATAN_HI = {
        0.0,
        4.63647609000806093515e-01,
        7.85398163397448278999e-01,
        9.82793723247329054082e-01,
        1.57079632679489655800e+00
    };
    private static final double[] ATAN_LO = {
        0.0,
        2.26987774529616870924e-17,
        3.06161699786838301793e-17,
        1.39033110312309984516e-17,
        6.12323399573676603587e-17
    };

    /** The upper limit of the first of those intervals. */
    private static final double FIRST_INTERVAL = 0.4375;

    // The limits of margin: 2^-250, 2^250 and 2^-41.
    private static final double SMALL = 5.527147875260445e-76;
    private static final double LARGE = 1.8092513943330656e75;
    private static final double NEAR_POLE = 4.547473508864641e-13;

    /** The largest number of points taken through each step together. */
    static final int BLOCK = 128;

    /**
     * The least number of points for which steps are faster than one point after another. No loop over a
     * block is ever given fewer: HotSpot decides from the numbers of passes that it has seen whether to
     * vectorise a loop, and a few short ones would turn it against all of them.
     */
    static final int MIN_BLOCK = 16;

    private VMath() {}

    // ------------------------------------------------------------------
    // Arithmetic
    // ------------------------------------------------------------------

    private static boolean isBad(double v) {
        return v == BAD || Double.isNaN(v);
    }

    private static double nanToBad(double v, double bad) {
        return Double.isNaN(v) ? bad : v;
    }

    /** The exact rounding error of {@code s}, the rounded sum of {@code a} and {@code b} (Knuth). */
    private static double sumError(double a, double b, double s) {
        double bb = s - a;
        return (a - (s - bb)) + (b - bb);
    }

    /**
     * Returns {@code y - q*x}, rounded once, where {@code q} is the rounded quotient {@code y/x}. Dekker's
     * product gives {@code q*x} as {@code p + e} exactly, {@code y - p} is then exact, and {@code (y - p) -
     * e} is the one rounding of the exact residual, for arguments accepted by {@link #atan2Covers}.
     */
    // MODERN-JAVA(9): Math.fma(-q, x, y), which gives the same bits.
    static double residual(double y, double q, double x) {
        double cq = 134217729.0 * q; // 2^27 + 1
        double qh = cq - (cq - q);
        double ql = q - qh;
        double cx = 134217729.0 * x;
        double xh = cx - (cx - x);
        double xl = x - xh;
        double p = q * x;
        double e = ((qh * xh - p) + qh * xl + ql * xh) + ql * xl;
        return (y - p) - e;
    }

    // ------------------------------------------------------------------
    // The arctangent
    // ------------------------------------------------------------------

    /**
     * What the rounding error of the quotient {@code q = y/x} takes from its arctangent: {@code atan(q +
     * dq) - atan(q)} is {@code dq/(1 + q^2)} to far more than the precision of {@code dq}.
     */
    private static double correction(double y, double q, double x) {
        return residual(y, q, x) / x / (q * q + 1.0);
    }

    /**
     * Which of fdlibm's intervals a value that is not negative is in: the number of 0.4375, 0.6875, 1.1875
     * and 2.4375 that it is not below. Their last 32 bits are zero, so the first 32 of the value decide.
     */
    private static int interval(double q) {
        int high = (int) (Double.doubleToRawLongBits(q) >>> 32);
        return ((0x3fdbffff - high) >>> 31)
                + ((0x3fe5ffff - high) >>> 31)
                + ((0x3ff2ffff - high) >>> 31)
                + ((0x40037fff - high) >>> 31);
    }

    /** The numerator of the reduced argument. */
    private static double numerator(double q, int k) {
        return REDUCE_S[k] * q - REDUCE_T[k];
    }

    /** The denominator of the reduced argument. */
    private static double denominator(double q, int k) {
        return REDUCE_T[k] * q + REDUCE_S[k];
    }

    /** {@code atan(x) - x} for a reduced argument, by fdlibm's polynomial. */
    private static double atanSeries(double x) {
        double z = x * x;
        double w = z * z;
        double s1 = w * 1.62858201153657823623e-02 + 4.97687799461593236017e-02;
        s1 = w * s1 + 6.66107313738753120669e-02;
        s1 = w * s1 + 9.09088713343650656196e-02;
        s1 = w * s1 + 1.42857142725034663711e-01;
        s1 = z * (w * s1 + 3.33333333333329318027e-01);
        double s2 = w * -3.65315727442169155270e-02 + -5.83357013379057348645e-02;
        s2 = w * s2 + -7.69187620504482999495e-02;
        s2 = w * s2 + -1.11111104054623557880e-01;
        s2 = w * (w * s2 + -1.99999999998764832476e-01);
        return -x * (s1 + s2);
    }

    /**
     * What remains of an arctangent after its first part, {@code h}, the rounded sum of the arctangent
     * {@code hi + lo} of an interval and the reduced argument {@code r}. The caller's last addition is the
     * only one that rounds.
     */
    private static double atanTail(double hi, double r, double h, double series, double lo, double correction) {
        return sumError(hi, r, h) + (series + (lo + correction));
    }

    /**
     * The angle in the quadrant given by {@code sx} and {@code sy}, the signs of the coordinates as 1 or
     * -1, for which {@code h + t} is the arctangent of the magnitude of their quotient: {@code h + t} or
     * {@code pi - (h + t)}, with the sign of y.
     */
    private static double quadrant(double h, double t, double sx, double sy) {
        double left = 1.0 - sx;
        double ph = (0.5 * PI_HI) * left;
        double sh = sx * h;
        double s = ph + sh;
        return sy * (s + (sumError(ph, sh, s) + ((0.5 * PI_LO) * left + sx * t)));
    }

    /**
     * Returns the arctangent of {@code y/x} in the quadrant of (x,y), from -pi to +pi. It is within one
     * unit in the last place of the exact value, rounded, for arguments accepted by {@link #atan2Covers},
     * and is not specified for any others.
     *
     * <p>fdlibm lets the rounding of the quotient carry into the result, which takes it to two units. Here
     * the exact rounding error of the quotient is carried as a correction, and the final additions,
     * including that of pi, round once.
     */
    static double atan2(double y, double x) {
        double ay = Math.abs(y);
        double ax = Math.abs(x);
        double q = ay / ax;
        int k = interval(q);
        double r = numerator(q, k) / denominator(q, k);
        double h = ATAN_HI[k] + r;
        double t = atanTail(ATAN_HI[k], r, h, atanSeries(r), ATAN_LO[k], correction(ay, q, ax));
        return quadrant(h, t, Math.signum(x), Math.signum(y));
    }

    /**
     * Tests if {@link #atan2} is valid for these arguments. It corrects the quotient {@code q = y/x} by its
     * exact residual, which comes from Dekker's product. That is exact only if no partial product overflows
     * or underflows. The split of {@code x} and of {@code q} multiplies each by 2^27 + 1, so both must be
     * below 2^996. The smallest partial product is a multiple of ulp(q)*ulp(x), which is more than
     * 2^-106*|y|, and must be a multiple of the least subnormal, 2^-1074. So |y| must be at least 2^-967,
     * with a factor of two to spare for the rounding of {@code q}, and {@code q} must be a normal number,
     * and so at least 2^-1022.
     *
     * <p>{@code q} must also be below 2^511, which is lower than the split needs, so that its square does
     * not overflow. The limits on {@code q} are tested without a division, by scaling |y| and |x| by powers
     * of two. The scale factor for the lower limit is divided between the two sides, so that nothing can
     * overflow given that both arguments are below 2^511. That limit too is lower than the split needs, but
     * is the one above which the square of a coordinate may overflow.
     *
     * <p>Zeros, infinities and NaNs fail these tests.
     */
    static boolean atan2Covers(double y, double x) {
        double ay = Math.abs(y);
        double ax = Math.abs(x);
        return ax < TWO_511 && ay < TWO_511 && ay >= TWO_M967 && ay < ax * TWO_511 && ay * TWO_511 >= ax * TWO_M511;
    }

    /** Returns the arctangent of any arguments, from {@link Math} where {@link #atan2} is not valid. */
    static double atan2Value(double y, double x) {
        return atan2Covers(y, x) ? atan2(y, x) : Math.atan2(y, x);
    }

    // ------------------------------------------------------------------
    // The sine and cosine
    // ------------------------------------------------------------------

    /** The nearest whole number of quarter turns to an angle. */
    private static double quarterTurns(double x) {
        return x * INVPIO2 + TOINT - TOINT;
    }

    /**
     * An angle less {@code f} quarter turns, before the correction by {@link #reductionError}. Each product
     * of {@code f} and a 33-bit part of pi/2 is exact, and so is {@code x} minus the first.
     *
     * <p>fdlibm subtracts the second and third parts only when the first cancels heavily, and relies on the
     * second subtraction then being exact. Here every part is subtracted from every angle, and the rounding
     * error of each subtraction is carried instead, which holds whether or not the subtraction cancels.
     */
    private static double reduction(double x, double f) {
        return x - f * PIO2_1 - f * PIO2_2 - f * PIO2_3;
    }

    /** What remains of a reduced angle after {@link #reduction}. */
    private static double reductionError(double x, double f) {
        double r1 = x - f * PIO2_1;
        double p2 = -(f * PIO2_2);
        double r2 = r1 + p2;
        double p3 = -(f * PIO2_3);
        return sumError(r1, p2, r2) + sumError(r2, p3, r2 + p3) - f * PIO2_3T;
    }

    /** {@code sin(x + y)} for {@code |x + y| <= pi/4}, where {@code y} is the low part of the reduced angle. */
    private static double kernelSin(double x, double y) {
        double z = x * x;
        double w = z * z;
        double ra = z * 2.75573137070700676789e-06 + -1.98412698298579493134e-04;
        double rb = z * 1.58969099521155010221e-10 + -2.50507602534068634195e-08;
        double r = 8.33333333332248946124e-03 + z * ra + z * w * rb;
        double v = z * x;
        double t = z * (-v * r + 0.5 * y) + -y;
        return x - (v * 1.66666666666666324348e-01 + t);
    }

    /** {@code cos(x + y)} for {@code |x + y| <= pi/4}, where {@code y} is the low part of the reduced angle. */
    private static double kernelCos(double x, double y) {
        double z = x * x;
        double w = z * z;
        double ra = z * (z * 2.48015872894767294178e-05 + -1.38888888888741095749e-03) + 4.16666666666666019037e-02;
        double rb = z * (z * -1.13596475577881948265e-11 + 2.08757232129817482790e-09) + -2.75573143513906633035e-07;
        double r = z * ra + w * w * rb;
        double hz = 0.5 * z;
        double u = 1.0 - hz;
        return u + (((1.0 - u) - hz) + (z * r + -(x * y)));
    }

    /**
     * The quadrant of an angle nearest to {@code f} quarter turns, as a number from -2 to 2: -1 is the same
     * quadrant as 3, and -2 the same as 2.
     */
    private static double quadrantNumber(double f) {
        return f - 4.0 * (f * 0.25 + TOINT - TOINT);
    }

    /** 1 in quadrant 0, -1 in quadrant 2 and 0 in the others: what the sine is of that of the reduced angle. */
    private static double evenWeight(double q) {
        return 1.0 - Math.abs(q);
    }

    /** 1 in quadrant 1, -1 in quadrant 3 and 0 in the others: what the sine is of the cosine. */
    private static double oddWeight(double q) {
        return q * (2.0 - Math.abs(q));
    }

    /** The sine of an angle from the sine and cosine of the reduced angle. One of the terms is always zero. */
    private static double turnedSin(double even, double odd, double s, double c) {
        return even * s + odd * c;
    }

    /** The cosine of an angle from the sine and cosine of the reduced angle. */
    private static double turnedCos(double even, double odd, double s, double c) {
        return even * c - odd * s;
    }

    /**
     * Returns the sine of an angle in radians. It is within one unit in the last place of the exact value,
     * rounded, for an argument accepted by {@link #sinCosCovers}, and is not specified for any other.
     */
    static double sin(double x) {
        double f = quarterTurns(x);
        double r = reduction(x, f);
        double e = reductionError(x, f);
        double y0 = r + e;
        double y1 = (r - y0) + e;
        double q = quadrantNumber(f);
        return turnedSin(evenWeight(q), oddWeight(q), kernelSin(y0, y1), kernelCos(y0, y1));
    }

    /** Returns the cosine of an angle in radians, as {@link #sin}. */
    static double cos(double x) {
        double f = quarterTurns(x);
        double r = reduction(x, f);
        double e = reductionError(x, f);
        double y0 = r + e;
        double y1 = (r - y0) + e;
        double q = quadrantNumber(f);
        return turnedCos(evenWeight(q), oddWeight(q), kernelSin(y0, y1), kernelCos(y0, y1));
    }

    /**
     * Tests if {@link #sin} and {@link #cos} are valid for this argument. Zero is not accepted because the
     * reduction does not keep its sign. Infinities and NaNs fail the test on the largest argument.
     */
    static boolean sinCosCovers(double x) {
        return x != 0.0 && Math.abs(x) <= MAX_ARG;
    }

    /** Returns the sine of any angle, from {@link Math} where {@link #sin} is not valid. */
    static double sinValue(double x) {
        return sinCosCovers(x) ? sin(x) : Math.sin(x);
    }

    /** Returns the cosine of any angle, from {@link Math} where {@link #cos} is not valid. */
    static double cosValue(double x) {
        return sinCosCovers(x) ? cos(x) : Math.cos(x);
    }

    // ------------------------------------------------------------------
    // One point
    // ------------------------------------------------------------------

    /**
     * Returns a number that is not negative only for a vector that is well away from every special case: it
     * is not at a pole, and {@link #atan2Covers} accepts {@code y} and {@code x}, and {@code z} and {@code
     * r}, the length of the projection of the vector on the equator. A coordinate that is bad, zero or
     * infinite makes it negative or a NaN. The limits are narrower than those of the special cases, so that
     * they can be tested together, and a vector between the two has the same result either way.
     */
    private static double margin(double x, double y, double z, double r) {
        double ax = Math.abs(x);
        double ay = Math.abs(y);
        double az = Math.abs(z);
        double least = Math.min(ax, Math.min(ay, az)) - SMALL;
        double most = LARGE - Math.max(ax, Math.max(ay, az));
        return Math.min(Math.min(least, most), r - az * NEAR_POLE);
    }

    /** Tests if a vector is away from every special case, given its {@link #margin}, which may be a NaN. */
    private static boolean vectorCovered(double margin) {
        return margin >= 0.0;
    }

    /** Converts one vector to a longitude and latitude, which are put in element {@code i} of the arrays. */
    private static void sphPoint(
            double x, double y, double z, double polarlong, double[] lon, double[] lat, int i, double bad) {
        double r = Math.sqrt(x * x + y * y);
        if (vectorCovered(margin(x, y, z, r))) {
            lon[i] = atan2(y, x);
            lat[i] = atan2(z, r);
        } else {
            specialSphPoint(x, y, z, polarlong, lon, lat, i, bad);
        }
    }

    /**
     * As {@link #sphPoint}, for any vector. A vector at either pole, whose {@code x} and {@code y} are
     * effectively zero compared with {@code z}, is given the longitude {@code polarlong}. Otherwise the
     * longitude is zero if {@code x} and {@code y} are, and the latitude is zero if {@code z} is, whatever
     * the signs of the zeros.
     *
     * <p>Each arctangent uses {@link #atan2} if its own arguments allow, so that a coordinate which is zero
     * does not make the other result depend on the platform.
     */
    private static void specialSphPoint(
            double x, double y, double z, double polarlong, double[] lon, double[] lat, int i, double bad) {
        // This is zero for a vector that is entirely zero, which is not at a pole.
        double mxerr = Math.abs(1000.0 * z) * EPSILON;
        if (isBad(x) || isBad(y) || isBad(z)) {
            lon[i] = bad;
            lat[i] = bad;
        } else if (Math.abs(x) < mxerr && Math.abs(y) < mxerr) {
            lon[i] = polarlong;
            lat[i] = z < 0.0 ? -Math.PI / 2 : Math.PI / 2;
        } else {
            double d2 = x * x + y * y;
            lon[i] = d2 == 0.0 ? 0.0 : nanToBad(atan2Value(y, x), bad);
            lat[i] = z == 0.0 ? 0.0 : nanToBad(atan2Value(z, Math.sqrt(d2)), bad);
        }
    }

    /** Tests if {@link #sinCosCovers} accepts a longitude and latitude. AST__BAD is too large for it. */
    private static boolean anglesCovered(double lon, double lat) {
        return sinCosCovers(lon) && sinCosCovers(lat);
    }

    /**
     * Stores the {@link #sin} and {@link #cos} of an angle in element {@code i} of two arrays. An angle in
     * quadrant 0 is its own reduced angle.
     */
    private static void sinCosPoint(double angle, double[] s, double[] c, int i) {
        if (Math.abs(angle) <= SMALL_ANGLE) {
            s[i] = kernelSin(angle, 0.0);
            c[i] = kernelCos(angle, 0.0);
        } else {
            s[i] = sin(angle);
            c[i] = cos(angle);
        }
    }

    /** Converts one longitude and latitude to a unit vector, put in element {@code i} of the arrays. */
    private static void cartPoint(double lon, double lat, double[] x, double[] y, double[] z, int i, double bad) {
        if (anglesCovered(lon, lat)) {
            sinCosPoint(lat, z, x, i);
            double clat = x[i];
            sinCosPoint(lon, y, x, i);
            x[i] *= clat;
            y[i] *= clat;
        } else {
            specialCartPoint(lon, lat, x, y, z, i, bad);
        }
    }

    /** As {@link #cartPoint}, for any longitude and latitude. */
    private static void specialCartPoint(
            double lon, double lat, double[] x, double[] y, double[] z, int i, double bad) {
        if (isBad(lon) || isBad(lat)) {
            x[i] = bad;
            y[i] = bad;
            z[i] = bad;
        } else {
            double clat = cosValue(lat);
            x[i] = nanToBad(cosValue(lon) * clat, bad);
            y[i] = nanToBad(sinValue(lon) * clat, bad);
            z[i] = nanToBad(sinValue(lat), bad);
        }
    }

    // ------------------------------------------------------------------
    // Vectors to longitudes and latitudes
    // ------------------------------------------------------------------

    /**
     * Converts vectors, which need not be of unit length, to longitudes from -pi to +pi and latitudes, in
     * radians. The results for a point do not depend on the other points or on the number of points.
     *
     * @param n the number of points
     * @param polarlong the longitude to give a point at either pole
     * @param x the first coordinate of each vector
     * @param y the second coordinate of each vector
     * @param z the third coordinate of each vector
     * @param lon receives the longitudes; it may be the same array as an input
     * @param lat receives the latitudes; it may be the same array as an input
     * @param bad the bad value to write
     */
    public static void cartToSph(
            int n, double polarlong, double[] x, double[] y, double[] z, double[] lon, double[] lat, double bad) {
        int done = n < MIN_BLOCK ? 0 : cartToSphBlocks(n, polarlong, x, y, z, lon, lat, bad);
        for (int i = done; i < n; i++) {
            sphPoint(x[i], y[i], z[i], polarlong, lon, lat, i, bad);
        }
    }

    /**
     * Converts the vectors in blocks, for as long as {@link #MIN_BLOCK} remain, and returns the number of
     * them done. The points that need special treatment are taken through the steps with the others, and
     * then done again on their own.
     */
    private static int cartToSphBlocks(
            int n, double polarlong, double[] x, double[] y, double[] z, double[] lon, double[] lat, double bad) {
        int size = Math.min(n, BLOCK);
        double[] wx = new double[size];
        double[] wy = new double[size];
        double[] wz = new double[size];
        double[] r = new double[size];
        double[] margin = new double[size];
        double[] wlon = new double[size];
        double[] wlat = new double[size];
        double[] t = new double[size];
        double[] w1 = new double[size];
        double[] w2 = new double[size];
        double[] w3 = new double[size];
        int start = 0;
        while (n - start >= MIN_BLOCK) {
            int m = Math.min(size, n - start);
            System.arraycopy(x, start, wx, 0, m);
            System.arraycopy(y, start, wy, 0, m);
            System.arraycopy(z, start, wz, 0, m);
            margins(m, wx, wy, wz, r, margin);
            int nspecial = countSpecial(m, margin);
            // Bad points often come in long runs.
            if (nspecial < m) {
                arctangents(m, wy, wx, wlon, t, w1, w2, w3);
                longitudes(m, wy, wx, wlon, t);
                arctangents(m, wz, r, wlat, t, w1, w2, w3);
                latitudes(m, wz, wlat, t);
            }
            for (int i = 0; nspecial > 0; i++) {
                if (!vectorCovered(margin[i])) {
                    specialSphPoint(wx[i], wy[i], wz[i], polarlong, wlon, wlat, i, bad);
                    nspecial--;
                }
            }
            System.arraycopy(wlon, 0, lon, start, m);
            System.arraycopy(wlat, 0, lat, start, m);
            start += m;
        }
        return start;
    }

    /** The length {@code r} of the projection of each vector on the equator, and its {@link #margin}. */
    private static void margins(int n, double[] x, double[] y, double[] z, double[] r, double[] margin) {
        for (int i = 0; i < n; i++) {
            double xi = x[i];
            double yi = y[i];
            double ri = Math.sqrt(xi * xi + yi * yi);
            r[i] = ri;
            margin[i] = margin(xi, yi, z[i], ri);
        }
    }

    /** The number of vectors that need special treatment. */
    private static int countSpecial(int n, double[] margin) {
        int count = 0;
        for (int i = 0; i < n; i++) {
            if (!vectorCovered(margin[i])) {
                count++;
            }
        }
        return count;
    }

    /**
     * Finds the arctangents of the magnitudes of {@code y/x}, each as the sum of {@code h} and {@code t}.
     * The other arrays are work space.
     */
    private static void arctangents(
            int n, double[] y, double[] x, double[] h, double[] t, double[] w1, double[] w2, double[] w3) {
        quotients(n, y, x, h, t);
        if (allInFirstInterval(n, h)) {
            smallArctangents(n, h, t);
            return;
        }
        reducedArguments(n, h, w1, w2, w3);
        series(n, w1, w2);
        sums(n, w1, w2, h, w3, t);
    }

    /** The quotients of the magnitudes, and the {@link #correction} for each. */
    private static void quotients(int n, double[] y, double[] x, double[] q, double[] d) {
        for (int i = 0; i < n; i++) {
            double ay = Math.abs(y[i]);
            double ax = Math.abs(x[i]);
            double qi = ay / ax;
            q[i] = qi;
            d[i] = correction(ay, qi, ax);
        }
    }

    /**
     * Tests if every quotient is in the first {@link #interval}, where it is its own reduced argument. One
     * that is not a number belongs to a vector that needs special treatment, so it does not matter.
     */
    private static boolean allInFirstInterval(int n, double[] q) {
        for (int i = 0; i < n; i++) {
            if (q[i] >= FIRST_INTERVAL) {
                return false;
            }
        }
        return true;
    }

    /**
     * What the steps below come to in the first interval: the quotient is the first part of the arctangent,
     * and the correction {@code t} is replaced by the second.
     */
    private static void smallArctangents(int n, double[] q, double[] t) {
        for (int i = 0; i < n; i++) {
            t[i] = atanSeries(q[i]) + t[i];
        }
    }

    /**
     * Finds the numerator and denominator of the reduced argument of each quotient, and replaces the
     * quotient by the first part of the arctangent of its interval, whose second part is {@code lo}. HotSpot
     * does not vectorise this loop, which has all the reading of the tables.
     */
    private static void reducedArguments(int n, double[] q, double[] num, double[] den, double[] lo) {
        for (int i = 0; i < n; i++) {
            double qi = q[i];
            int k = interval(qi);
            num[i] = numerator(qi, k);
            den[i] = denominator(qi, k);
            q[i] = ATAN_HI[k];
            lo[i] = ATAN_LO[k];
        }
    }

    /** Replaces each numerator by the reduced argument, and each denominator by its {@link #atanSeries}. */
    private static void series(int n, double[] num, double[] den) {
        for (int i = 0; i < n; i++) {
            double r = num[i] / den[i];
            num[i] = r;
            den[i] = atanSeries(r);
        }
    }

    /** Replaces each {@code hi} and correction {@code d} by the two parts of the arctangent. */
    private static void sums(int n, double[] r, double[] series, double[] hi, double[] lo, double[] d) {
        for (int i = 0; i < n; i++) {
            double h = hi[i] + r[i];
            d[i] = atanTail(hi[i], r[i], h, series[i], lo[i], d[i]);
            hi[i] = h;
        }
    }

    /** Replaces the first part {@code h} of each arctangent by the longitude. */
    private static void longitudes(int n, double[] y, double[] x, double[] h, double[] t) {
        for (int i = 0; i < n; i++) {
            h[i] = quadrant(h[i], t[i], Math.signum(x[i]), Math.signum(y[i]));
        }
    }

    /**
     * Replaces the first part {@code h} of each arctangent by the latitude, which is what {@link #quadrant}
     * gives where the second coordinate is a length, and so positive.
     */
    private static void latitudes(int n, double[] z, double[] h, double[] t) {
        for (int i = 0; i < n; i++) {
            h[i] = Math.signum(z[i]) * (h[i] + t[i]);
        }
    }

    // ------------------------------------------------------------------
    // Longitudes and latitudes to vectors
    // ------------------------------------------------------------------

    /**
     * Converts longitudes and latitudes, in radians, to unit vectors. The results for a point do not depend
     * on the other points or on the number of points.
     *
     * @param n the number of points
     * @param lon the longitudes
     * @param lat the latitudes
     * @param x receives the first coordinate of each vector; it may be the same array as an input
     * @param y receives the second coordinate of each vector; it may be the same array as an input
     * @param z receives the third coordinate of each vector; it may be the same array as an input
     * @param bad the bad value to write
     */
    public static void sphToCart(int n, double[] lon, double[] lat, double[] x, double[] y, double[] z, double bad) {
        int done = n < MIN_BLOCK ? 0 : sphToCartBlocks(n, lon, lat, x, y, z, bad);
        for (int i = done; i < n; i++) {
            cartPoint(lon[i], lat[i], x, y, z, i, bad);
        }
    }

    /** As {@link #cartToSphBlocks}. */
    private static int sphToCartBlocks(
            int n, double[] lon, double[] lat, double[] x, double[] y, double[] z, double bad) {
        int size = Math.min(n, BLOCK);
        double[] wlon = new double[size];
        double[] wlat = new double[size];
        double[] wx = new double[size];
        double[] wy = new double[size];
        double[] wz = new double[size];
        double[] clat = new double[size];
        double[] w1 = new double[size];
        double[] w2 = new double[size];
        int start = 0;
        while (n - start >= MIN_BLOCK) {
            int m = Math.min(size, n - start);
            System.arraycopy(lon, start, wlon, 0, m);
            System.arraycopy(lat, start, wlat, 0, m);
            int nspecial = countUncovered(m, wlon, wlat);
            if (nspecial < m) {
                sinCos(m, wlon, wy, wx, w1, w2);
                sinCos(m, wlat, wz, clat, w1, w2);
                products(m, wx, wy, clat);
            }
            for (int i = 0; nspecial > 0; i++) {
                if (!anglesCovered(wlon[i], wlat[i])) {
                    specialCartPoint(wlon[i], wlat[i], wx, wy, wz, i, bad);
                    nspecial--;
                }
            }
            System.arraycopy(wx, 0, x, start, m);
            System.arraycopy(wy, 0, y, start, m);
            System.arraycopy(wz, 0, z, start, m);
            start += m;
        }
        return start;
    }

    /** The number of points whose angles need special treatment. */
    private static int countUncovered(int n, double[] lon, double[] lat) {
        int count = 0;
        for (int i = 0; i < n; i++) {
            if (!anglesCovered(lon[i], lat[i])) {
                count++;
            }
        }
        return count;
    }

    /** Finds the sines and cosines of angles. The other arrays are work space. */
    private static void sinCos(int n, double[] angle, double[] s, double[] c, double[] w1, double[] w2) {
        if (allSmall(n, angle)) {
            smallSins(n, angle, s);
            smallCoss(n, angle, c);
            return;
        }
        reducedAngles(n, angle, w1, w2);
        kernelSins(n, w1, w2, s);
        kernelCoss(n, w1, w2, c);
        weights(n, angle, w1, w2);
        turns(n, w1, w2, s, c);
    }

    /**
     * Tests if every angle is in quadrant 0, where the reduced angle is the angle itself. One that is not a
     * number belongs to a point that needs special treatment, so it does not matter.
     */
    private static boolean allSmall(int n, double[] angle) {
        for (int i = 0; i < n; i++) {
            if (Math.abs(angle[i]) > SMALL_ANGLE) {
                return false;
            }
        }
        return true;
    }

    private static void smallSins(int n, double[] angle, double[] s) {
        for (int i = 0; i < n; i++) {
            s[i] = kernelSin(angle[i], 0.0);
        }
    }

    private static void smallCoss(int n, double[] angle, double[] c) {
        for (int i = 0; i < n; i++) {
            c[i] = kernelCos(angle[i], 0.0);
        }
    }

    /** The two parts of each reduced angle. */
    private static void reducedAngles(int n, double[] angle, double[] y0, double[] y1) {
        for (int i = 0; i < n; i++) {
            double x = angle[i];
            double f = quarterTurns(x);
            double r = reduction(x, f);
            double e = reductionError(x, f);
            double sum = r + e;
            y0[i] = sum;
            y1[i] = (r - sum) + e;
        }
    }

    private static void kernelSins(int n, double[] y0, double[] y1, double[] s) {
        for (int i = 0; i < n; i++) {
            s[i] = kernelSin(y0[i], y1[i]);
        }
    }

    private static void kernelCoss(int n, double[] y0, double[] y1, double[] c) {
        for (int i = 0; i < n; i++) {
            c[i] = kernelCos(y0[i], y1[i]);
        }
    }

    /** The {@link #evenWeight} and {@link #oddWeight} of each angle. */
    private static void weights(int n, double[] angle, double[] even, double[] odd) {
        for (int i = 0; i < n; i++) {
            double q = quadrantNumber(quarterTurns(angle[i]));
            even[i] = evenWeight(q);
            odd[i] = oddWeight(q);
        }
    }

    /** Replaces the sine and cosine of each reduced angle by those of the angle. */
    private static void turns(int n, double[] even, double[] odd, double[] s, double[] c) {
        for (int i = 0; i < n; i++) {
            double si = s[i];
            double ci = c[i];
            s[i] = turnedSin(even[i], odd[i], si, ci);
            c[i] = turnedCos(even[i], odd[i], si, ci);
        }
    }

    /** Multiplies the cosine and sine of each longitude by the cosine of the latitude. */
    private static void products(int n, double[] x, double[] y, double[] clat) {
        for (int i = 0; i < n; i++) {
            x[i] = x[i] * clat[i];
            y[i] = y[i] * clat[i];
        }
    }
}
