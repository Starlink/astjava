package uk.ac.starlink.ast;

import java.util.Arrays;
import java.util.Objects;
import uk.ac.starlink.ast.internal.pal.Pal;

/**
 * Map coordinates using spline functions.
 *
 * <p>A SplineMap is a class of Mapping that has two input axes and two output axes and contains a
 * pair of two-dimensional splines (stored in B-spline form). Each output coordinate of a SplineMap
 * is the value of one of these two-dimensional splines defined over the two input coordinates. The
 * two splines (one generating the first output coordinate and the other generating the second
 * output coordinate) share the same order and the same knot positions, but have coefficients that
 * are specified separately. No extrapolation is performed - input positions that are outside the
 * area covered by the supplied knots cannot be transformed (but see attribute OutUnit).
 *
 * <p>An iterative method is used to evaluate the inverse transformation based on the forward
 * transformation (see attributes InvTol and InvNiter). This puts some restrictions on how the
 * SplineMap class is used. Specifically, the output axis values must represent perturbed input
 * axis values, rather than representing the perturbations themselves. It also requires that the
 * perturbations be small. In other words, if the input axis values are (x,y), the output axis
 * values are (u,v) and the perturbations in u and v are Pu(x,y) and Pv(x,y), then:
 *
 * <ul>
 *   <li>u = x + Pu(x,y)
 *   <li>v = y + Pv(x,y)
 * </ul>
 *
 * <p>The perturbations should be sufficiently small to ensure that u always increases with x and
 * that v always increases with y. The knots and coefficients of the B-splines supplied when the
 * SplineMap is constructed should ensure that each B-spline value represents the sum of the input
 * axis value and the perturbation. For instance, the first supplied B-spline should have value x +
 * Pu(x,y) and not just Pu(x,y).
 *
 * <p>In addition to those attributes common to all Mappings, every SplineMap also has the
 * attributes InvNiter (the maximum number of iterations for the iterative inverse), InvTol (its
 * target relative error), OutUnit (how out-of-bounds input positions are handled), and the
 * read-only SplineKx, SplineKy (the orders of the splines along the input X and Y axes),
 * SplineNx and SplineNy (the numbers of spline coefficients along them). InvNiter, InvTol and
 * OutUnit cannot be changed once the SplineMap is held by another Object, such as a CmpMap.
 *
 * <p>On each axis, a spline of order k with n coefficients covers the range from knot k to knot
 * n + 1 (counting from one), the whole range of the knots when the first k knots coincide and the
 * last k knots coincide, as is usual. A position outside the range covered is treated as one
 * outside the knots, even when it lies within the range of the knots (OutUnit applies to it). A
 * range covered along X of zero width, a single position, gives bad values there.
 *
 * <p>Ported from C {@code splinemap.c}, with Rust {@code mappings/splinemap.rs} as a guide. The
 * B-spline evaluation is C's, from the CMLIB routines {@code DB2VAL}, {@code DBVALU} and {@code
 * DINTRV}; the coefficients are held as C holds them, the X index varying fastest, the transpose
 * of the order the constructor takes.
 */
public class SplineMap extends Mapping {

    /** The largest spline order, C's {@code MAX_K} (order 4 is a cubic). */
    private static final int MAX_K = 6;

    /** The value C stores while InvNiter or OutUnit is unset, {@code -INT_MAX}. */
    private static final int UNSET = -Integer.MAX_VALUE;

    /** InvNiter's default. */
    private static final int DEFAULT_INV_NITER = 6;

    /** InvTol's default. */
    private static final double DEFAULT_INV_TOL = 1.0e-6;

    /** The spline order along the first input axis (C's {@code kx}). */
    private final int kx;

    /** The spline order along the second input axis (C's {@code ky}). */
    private final int ky;

    /** The number of coefficients along the first input axis (C's {@code nx}). */
    private final int nx;

    /** The number of coefficients along the second input axis (C's {@code ny}). */
    private final int ny;

    /** The {@code nx + kx} knots along the first input axis (C's {@code tx}). */
    private double[] tx;

    /** The {@code ny + ky} knots along the second input axis (C's {@code ty}). */
    private double[] ty;

    /**
     * The {@code nx * ny} coefficients of the spline giving the first output, element {@code i +
     * j*nx} for X index {@code i} and Y index {@code j} (C's {@code cu}).
     */
    private double[] cu;

    /** The coefficients of the spline giving the second output, as {@link #cu} (C's {@code cv}). */
    private double[] cv;

    /** The InvNiter attribute, {@link #UNSET} while unset. */
    private int invNiter = UNSET;

    /** The InvTol attribute, {@link #AST__BAD} while unset. */
    private double invTol = AST__BAD;

    /** The OutUnit attribute, 0 or 1, or {@link #UNSET} while unset. */
    private int outUnit = UNSET;

    /**
     * Creates a SplineMap.
     *
     * @param kx the order of the spline along the first ("x") input axis (e.g. 4 for a bi-cubic
     *     spline). This must be in the range [1,6]
     * @param ky the order of the spline along the second ("y") input axis (e.g. 4 for a bi-cubic
     *     spline). This must be in the range [1,6]
     * @param nx the number of B-spline coefficients along the first input axis ("x"). Must be
     *     larger than or equal to {@code kx}
     * @param ny the number of B-spline coefficients along the second input axis ("y"). Must be
     *     larger than or equal to {@code ky}
     * @param tx an array of {@code nx + kx} elements holding the knots along the first input axis
     *     ("x"). These must be supplied in non-decreasing order
     * @param ty an array of {@code ny + ky} elements holding the knots along the second input axis
     *     ("y"). These must be supplied in non-decreasing order
     * @param cu an array of {@code nx * ny} elements holding the coefficients of the spline that
     *     generates the first (u) output coordinate value. Element {@code j + i*ny} is the
     *     coefficient for x index {@code i} and y index {@code j}, the order of SciPy's {@code
     *     BivariateSpline.get_coeffs()}
     * @param cv an array of {@code nx * ny} elements holding the coefficients of the spline that
     *     generates the second (v) output coordinate value, in the same order as {@code cu}
     * @throws NullPointerException if an array is null
     * @throws AstException with status {@code AST__ATTIN} if an order is outside [1,6], a number of
     *     coefficients is smaller than the order or too large, or the knots along an axis decrease,
     *     or {@code AST__DIMIN} if an array is too short
     */
    public SplineMap(int kx, int ky, int nx, int ny, double[] tx, double[] ty, double[] cu, double[] cv) {
        super(2, 2, true, true);
        checkSizes("astSplineMap", kx, ky, nx, ny);
        Objects.requireNonNull(tx, "tx");
        Objects.requireNonNull(ty, "ty");
        Objects.requireNonNull(cu, "cu");
        Objects.requireNonNull(cv, "cv");
        checkLength("tx", tx, nx + kx);
        checkLength("ty", ty, ny + ky);
        checkLength("cu", cu, nx * ny);
        checkLength("cv", cv, nx * ny);
        checkKnots("astSplineMap", "X", tx, nx + kx);
        checkKnots("astSplineMap", "Y", ty, ny + ky);
        this.kx = kx;
        this.ky = ky;
        this.nx = nx;
        this.ny = ny;
        this.tx = Arrays.copyOf(tx, nx + kx);
        this.ty = Arrays.copyOf(ty, ny + ky);
        // C's astSplineMap transposes the coefficients from SciPy's order to CMLIB's.
        this.cu = transposed(cu, nx, ny);
        this.cv = transposed(cv, nx, ny);
    }

    /**
     * Loads a SplineMap from its description, as C's {@code astLoadSplineMap} does: the orders
     * {@code KX} and {@code KY} and the numbers of coefficients {@code NX} and {@code NY} (each
     * default 0), the knots {@code TX<i>} and {@code TY<i>} and the coefficients {@code CU<i>} and
     * {@code CV<i>} (each {@link #AST__BAD} if absent), then InvNiter, OutUnit and InvTol, each
     * re-applied through its setter when set.
     *
     * <p>The transformation indexes the knots and coefficients by the orders and numbers of
     * coefficients, relies on knots that do not decrease, and reads two inputs and writes two
     * outputs, so the loader refuses anything else, with C's checks and messages.
     *
     * @throws AstException with status {@code AST__LDERR} if the SplineMap does not have two inputs
     *     and two outputs or has more coefficients than a dump can name ({@link
     *     NativeNode#MXLOADEL}), or {@code AST__ATTIN} if its orders, numbers of coefficients or
     *     knots are ones the constructor refuses
     */
    // C's astGetNin and astGetNout of the Mapping as loaded, which SplineMap does not override.
    @SuppressWarnings("PMD.ConstructorCallsOverridableMethod")
    SplineMap(NativeNode node) {
        super(node);
        if (getNin() != 2 || getNout() != 2) {
            throw Ast.err(
                    AstException.AST__LDERR,
                    "astLoadSplineMap(SplineMap): Invalid number of inputs (" + getNin() + ") or outputs (" + getNout()
                            + ") read for a SplineMap - both must be 2.");
        }
        NativeNode part = node.section("SplineMap");
        kx = part.readInt("KX", 0);
        ky = part.readInt("KY", 0);
        nx = part.readInt("NX", 0);
        ny = part.readInt("NY", 0);
        checkSizes("astLoadSplineMap", kx, ky, nx, ny);
        // The coefficients are named CU1 onward, so no dump can supply more than MXLOADEL of them.
        // A limit C does not have.
        if ((long) nx * ny > NativeNode.MXLOADEL) {
            throw NativeNode.tooManyValues(
                    "astLoadSplineMap", node.className, "The spline read has " + nx + " by " + ny + " coefficients");
        }
        tx = readValues(part, "TX", nx + kx);
        ty = readValues(part, "TY", ny + ky);
        cu = readValues(part, "CU", nx * ny);
        cv = readValues(part, "CV", nx * ny);
        invNiter = part.readInt("NiterInv", UNSET);
        if (testInvNiter()) {
            storeInvNiter(invNiter);
        }
        outUnit = part.readInt("OutUnit", UNSET);
        if (testOutUnit()) {
            storeOutUnit(outUnit);
        }
        invTol = part.readDouble("TolInv", AST__BAD);
        if (testInvTol()) {
            storeInvTol(invTol);
        }
        checkKnots("astLoadSplineMap", "X", tx, nx + kx);
        checkKnots("astLoadSplineMap", "Y", ty, ny + ky);
    }

    /** Items {@code <key>1} to {@code <key><n>} of {@code part}, each {@link #AST__BAD} if absent. */
    private static double[] readValues(NativeNode part, String key, int n) {
        double[] values = new double[n];
        for (int i = 0; i < n; i++) {
            values[i] = part.readDouble(key + (i + 1), AST__BAD);
        }
        return values;
    }

    /**
     * C's checks of the orders and numbers of coefficients ({@code CheckSizes}, splinemap.c), which
     * the constructor and the loader make: the orders, the numbers of coefficients against the
     * orders, and that the numbers of knots and coefficients can be represented by an {@code int};
     * {@code method} begins each message.
     */
    private static void checkSizes(String method, int kx, int ky, int nx, int ny) {
        if (kx < 1 || kx > MAX_K) {
            throw Ast.err(
                    AstException.AST__ATTIN,
                    method + ": The supplied spline order in the X direction (" + kx
                            + ") is invalid - it must be in the range [1," + MAX_K + "].");
        } else if (ky < 1 || ky > MAX_K) {
            throw Ast.err(
                    AstException.AST__ATTIN,
                    method + ": The supplied spline order in the Y direction (" + ky
                            + ") is invalid - it must be in the range [1," + MAX_K + "].");
        } else if (nx < kx) {
            throw Ast.err(
                    AstException.AST__ATTIN,
                    method + ": The supplied number of coefficients in the X direction (" + nx
                            + ") is too small - it must be larger than or equal to " + kx + ".");
        } else if (ny < ky) {
            throw Ast.err(
                    AstException.AST__ATTIN,
                    method + ": The supplied number of coefficients in the Y direction (" + ny
                            + ") is too small - it must be larger than or equal to " + ky + ".");
        } else if (nx > Integer.MAX_VALUE - kx || ny > Integer.MAX_VALUE - ky || nx > Integer.MAX_VALUE / ny) {
            throw Ast.err(
                    AstException.AST__ATTIN,
                    method + ": The supplied numbers of coefficients in the X and Y directions (" + nx + " and " + ny
                            + ") are too large.");
        }
    }

    /** C's check that the first {@code nknot} knots of {@code t} do not decrease. */
    private static void checkKnots(String method, String dir, double[] t, int nknot) {
        for (int i = 1; i < nknot; i++) {
            if (t[i - 1] > t[i]) {
                throw Ast.err(
                        AstException.AST__ATTIN,
                        method + ": The supplied knots in the " + dir + " direction are not monotonic increasing.");
            }
        }
    }

    /** An {@code AST__DIMIN} error if {@code values} has fewer than {@code n} elements, as jniast checks its arrays. */
    private static void checkLength(String what, double[] values, int n) {
        if (values.length < n) {
            throw Ast.err(
                    AstException.AST__DIMIN,
                    "astSplineMap(SplineMap): The " + what + " array holds " + values.length
                            + " values.\nThis should not be less than " + n + ".");
        }
    }

    /**
     * The {@code nx * ny} coefficients of {@code c}, given with the Y index varying fastest
     * (element {@code j + i*ny}), with the X index varying fastest (element {@code i + j*nx}), as
     * C's {@code astSplineMap} reorders them.
     */
    private static double[] transposed(double[] c, int nx, int ny) {
        double[] out = new double[nx * ny];
        for (int j = 0; j < ny; j++) {
            for (int i = 0; i < nx; i++) {
                out[i + j * nx] = c[j + i * ny];
            }
        }
        return out;
    }

    @Override
    String dumpComment() {
        return "Map using a bi-cubic spline";
    }

    /**
     * Writes the orders, the numbers of coefficients, the knots and the coefficients, then
     * InvNiter, OutUnit and InvTol, each only when set, as C's {@code Dump} (splinemap.c) does.
     */
    @Override
    void dump(NativeNode node) {
        super.dump(node);
        node.writeIsA("Mapping", "Mapping between coordinate systems");
        node.writeInt("KX", true, true, kx, "Polynomial order in X direction");
        node.writeInt("KY", true, true, ky, "Polynomial order in Y direction");
        node.writeInt("NX", true, true, nx, "No. of coeffs in X direction");
        node.writeInt("NY", true, true, ny, "No. of coeffs in Y direction");
        for (int i = 0; i < nx + kx; i++) {
            node.writeDouble("TX" + (i + 1), true, true, tx[i], "Knot " + (i + 1) + " x position");
        }
        for (int i = 0; i < ny + ky; i++) {
            node.writeDouble("TY" + (i + 1), true, true, ty[i], "Knot " + (i + 1) + " y position");
        }
        int nc = nx * ny;
        for (int i = 0; i < nc; i++) {
            node.writeDouble("CU" + (i + 1), true, true, cu[i], "X coeff " + (i + 1));
        }
        for (int i = 0; i < nc; i++) {
            node.writeDouble("CV" + (i + 1), true, true, cv[i], "Y coeff " + (i + 1));
        }
        node.writeInt(
                "NiterInv", testInvNiter(), false, getInvNiter(), "Max number of iterations for iterative inverse");
        node.writeInt("OutUnit", testOutUnit(), false, getOutUnit() ? 1 : 0, "How to handle out-of-bounds points");
        node.writeDouble("TolInv", testInvTol(), false, getInvTol(), "Target relative error for iterative inverse");
    }

    /** Gives the copy its own knots and coefficients, as C's {@code Copy} (splinemap.c) does. */
    @Override
    void deepCopy() {
        super.deepCopy();
        tx = tx.clone();
        ty = ty.clone();
        cu = cu.clone();
        cv = cv.clone();
    }

    // ------------------------------------------------------------------
    // Knots and coefficients
    // ------------------------------------------------------------------

    /**
     * Retrieves the knots used by the SplineMap along either the "x" (first) or "y" (second) input
     * axis.
     *
     * <p>The Invert attribute of the SplineMap is ignored. The returned values always refer to the
     * forward transformation of the SplineMap as it was originally constructed.
     *
     * @param axis the index of the input axis for which the knots are required (1 for the "x" axis
     *     and 2 for the "y" axis); any value other than 1 gives the "y" axis knots, as C does
     * @return the knot positions: {@code SplineNx + SplineKx} values for the "x" axis or {@code
     *     SplineNy + SplineKy} for the "y" axis
     */
    public double[] splineKnots(int axis) {
        return axis == 1 ? tx.clone() : ty.clone();
    }

    /**
     * Retrieves the coefficient values used by the spline that generates the values of either the
     * first ("u") or second ("v") output axis of the SplineMap, in the same form that they are
     * supplied to the SplineMap constructor.
     *
     * <p>The Invert attribute of the SplineMap is ignored. The returned values always refer to the
     * forward transformation of the SplineMap as it was originally constructed.
     *
     * @param axis the index of the output axis for which the coefficients are required (1 for the
     *     "u" axis and 2 for the "v" axis); any value other than 1 gives the "v" axis coefficients,
     *     as C does
     * @return the {@code SplineNx * SplineNy} coefficients, element {@code j + i*SplineNy} being
     *     the coefficient for x index {@code i} and y index {@code j}
     */
    public double[] splineCoeffs(int axis) {
        double[] pin = axis == 1 ? cu : cv;
        double[] out = new double[nx * ny];
        for (int j = 0; j < ny; j++) {
            for (int i = 0; i < nx; i++) {
                out[j + i * ny] = pin[i + j * nx];
            }
        }
        return out;
    }

    // ------------------------------------------------------------------
    // Attributes
    // ------------------------------------------------------------------

    /**
     * Gets the order of the splines along the input X axis: one more than the degree of the
     * piecewise polynomial used by the spline (e.g. SplineKx is 4 for a cubic spline in the X
     * direction). The value is specified when a SplineMap is first created and cannot subsequently
     * be changed.
     *
     * @return the SplineKx attribute
     */
    public int getSplineKx() {
        return kx;
    }

    /**
     * Gets the order of the splines along the input Y axis: one more than the degree of the
     * piecewise polynomial used by the spline (e.g. SplineKy is 4 for a cubic spline in the Y
     * direction). The value is specified when a SplineMap is first created and cannot subsequently
     * be changed.
     *
     * @return the SplineKy attribute
     */
    public int getSplineKy() {
        return ky;
    }

    /**
     * Gets the number of spline coefficients along the input X axis. The value is specified when a
     * SplineMap is first created and cannot subsequently be changed.
     *
     * @return the SplineNx attribute
     */
    public int getSplineNx() {
        return nx;
    }

    /**
     * Gets the number of spline coefficients along the input Y axis. The value is specified when a
     * SplineMap is first created and cannot subsequently be changed.
     *
     * @return the SplineNy attribute
     */
    public int getSplineNy() {
        return ny;
    }

    /**
     * Gets the maximum number of iterations for the iterative inverse transformation: the maximum
     * number of iterations of the Newton-Raphson algorithm to be used for each transformed
     * position. If the iterative inverse fails to converge to the target relative error specified
     * by attribute InvTol within the number of iterations specified by InvNiter, then the value
     * {@link #AST__BAD} is returned for both output axis values. The default value for InvNiter is
     * 6.
     *
     * @return the InvNiter attribute
     */
    public int getInvNiter() {
        return invNiter == UNSET ? DEFAULT_INV_NITER : invNiter;
    }

    /**
     * Sets the maximum number of iterations for the iterative inverse transformation (see {@link
     * #getInvNiter}). A value different from the one held discards the record that the SplineMap
     * has been simplified.
     *
     * @param invNiter the InvNiter attribute
     * @throws AstException with status {@code AST__IMMUT} if the SplineMap is shared with a holder
     *     such as a CmpMap, which a copy is not
     */
    public void setInvNiter(int invNiter) {
        storeInvNiter(invNiter);
    }

    /** C's private {@code SetInvNiter}, an {@code astMAKE_SET1} attribute. */
    private void storeInvNiter(int value) {
        checkSet1("InvNiter");
        if (value != invNiter) {
            clearIsSimple();
        }
        invNiter = value;
    }

    private boolean testInvNiter() {
        return invNiter != UNSET;
    }

    /** Clears InvNiter, discarding the record of simplification ({@code astMAKE_CLEAR1}). */
    private void clearInvNiter() {
        checkClear1("InvNiter");
        clearIsSimple();
        invNiter = UNSET;
    }

    /**
     * Gets the target relative error for the iterative inverse transformation: the target relative
     * error in the axis values of each transformed position (the change in axis value divided by
     * the absolute axis value). Further iterations will be performed until the target relative
     * error is reached, or the maximum number of iterations given by attribute InvNiter is reached.
     * If the target relative error is not reached within the maximum number of iterations the
     * value {@link #AST__BAD} is returned for both output axis values. The default value for
     * InvTol is 1.0E-6.
     *
     * @return the InvTol attribute
     */
    public double getInvTol() {
        return invTol == AST__BAD ? DEFAULT_INV_TOL : invTol;
    }

    /**
     * Sets the target relative error for the iterative inverse transformation (see {@link
     * #getInvTol}). {@link #AST__BAD} leaves the attribute unset. A value different from the one
     * held discards the record that the SplineMap has been simplified.
     *
     * @param invTol the InvTol attribute
     * @throws AstException with status {@code AST__IMMUT} if the SplineMap is shared with a holder
     *     such as a CmpMap, which a copy is not
     */
    public void setInvTol(double invTol) {
        storeInvTol(invTol);
    }

    /** C's private {@code SetInvTol}, an {@code astMAKE_SET1} attribute. */
    private void storeInvTol(double value) {
        checkSet1("InvTol");
        if (value != invTol) {
            clearIsSimple();
        }
        invTol = value;
    }

    private boolean testInvTol() {
        return invTol != AST__BAD;
    }

    /** Clears InvTol, discarding the record of simplification ({@code astMAKE_CLEAR1}). */
    private void clearInvTol() {
        checkClear1("InvTol");
        clearIsSimple();
        invTol = AST__BAD;
    }

    /**
     * Gets the OutUnit attribute, which controls the output values returned by the original
     * forward transformation (i.e. assuming the SplineMap has not been inverted) when transforming
     * input positions that fall outside the bounds of the knot positions stored within the
     * SplineMap. If false (the default), {@link #AST__BAD} is returned for both output axes at such
     * points. If true, the forward transformation behaves like a unit mapping at such points (i.e.
     * the input axis values are copied to the output axis values). The setting of this attribute
     * also affects the value returned by the {@link #rate} method.
     *
     * @return the OutUnit attribute
     */
    public boolean getOutUnit() {
        return outUnit != UNSET && outUnit != 0;
    }

    /**
     * Sets the OutUnit attribute (see {@link #getOutUnit}). A value different from the one held
     * discards the record that the SplineMap has been simplified.
     *
     * @param outUnit the OutUnit attribute
     * @throws AstException with status {@code AST__IMMUT} if the SplineMap is shared with a holder
     *     such as a CmpMap, which a copy is not
     */
    public void setOutUnit(boolean outUnit) {
        storeOutUnit(outUnit ? 1 : 0);
    }

    /**
     * C's private {@code SetOutUnit}, an {@code astMAKE_SET1} attribute: any value but 0 is stored
     * as 1, and a value different from the one held discards the record of simplification.
     */
    private void storeOutUnit(int value) {
        checkSet1("OutUnit");
        int v = value != 0 ? 1 : 0;
        if (v != outUnit) {
            clearIsSimple();
        }
        outUnit = v;
    }

    private boolean testOutUnit() {
        return outUnit != UNSET;
    }

    /** Clears OutUnit, discarding the record of simplification ({@code astMAKE_CLEAR1}). */
    private void clearOutUnit() {
        checkClear1("OutUnit");
        clearIsSimple();
        outUnit = UNSET;
    }

    /** Whether {@code attrib} is one of the class's read-only attributes. */
    private static boolean isReadOnly(String attrib) {
        switch (attrib) {
            case "splinekx":
            case "splineky":
            case "splinenx":
            case "splineny":
                return true;
            default:
                return false;
        }
    }

    @Override
    String getAttrib(String attrib) {
        switch (attrib) {
            case "invniter":
                return Integer.toString(getInvNiter());
            case "invtol":
                return CFormat.format("%.17g", getInvTol());
            case "outunit":
                return getOutUnit() ? "1" : "0";
            case "splinekx":
                return Integer.toString(kx);
            case "splineky":
                return Integer.toString(ky);
            case "splinenx":
                return Integer.toString(nx);
            case "splineny":
                return Integer.toString(ny);
            default:
                return super.getAttrib(attrib);
        }
    }

    @Override
    void setAttrib(String attrib, String value) {
        Integer ival = CScan.scanInt(value);
        Double dval = CScan.scanDouble(value);
        if ("invniter".equals(attrib) && ival != null) {
            storeInvNiter(ival);
        } else if ("invtol".equals(attrib) && dval != null) {
            storeInvTol(dval);
        } else if ("outunit".equals(attrib) && ival != null) {
            storeOutUnit(ival);
        } else if (isReadOnly(attrib)) {
            throw Ast.err(
                    AstException.AST__NOWRT,
                    "astSet: The setting \"" + attrib + "=" + value + "\" is invalid for a " + astClass()
                            + ".\nThis is a read-only attribute.");
        } else {
            super.setAttrib(attrib, value);
        }
    }

    @Override
    boolean testAttrib(String attrib) {
        switch (attrib) {
            case "invniter":
                return testInvNiter();
            case "invtol":
                return testInvTol();
            case "outunit":
                return testOutUnit();
            default:
                return !isReadOnly(attrib) && super.testAttrib(attrib);
        }
    }

    @Override
    void clearAttrib(String attrib) {
        switch (attrib) {
            case "invniter":
                clearInvNiter();
                break;
            case "invtol":
                clearInvTol();
                break;
            case "outunit":
                clearOutUnit();
                break;
            default:
                if (isReadOnly(attrib)) {
                    throw Ast.err(
                            AstException.AST__NOWRT,
                            "astClear: Invalid attempt to clear the \"" + attrib + "\" value for a " + astClass()
                                    + ".\nThis is a read-only attribute.");
                }
                super.clearAttrib(attrib);
                break;
        }
    }

    // ------------------------------------------------------------------
    // Equality and simplification
    // ------------------------------------------------------------------

    /**
     * splinemap.c {@code Equal}: {@code that} is a SplineMap with the same Invert attribute, the
     * same orders and numbers of coefficients, and knots and coefficients equal to within {@code
     * astEQUAL}. InvNiter, InvTol and OutUnit are not compared.
     */
    @Override
    boolean equalTo(AstObject that) {
        if (!(that instanceof SplineMap)) {
            return false;
        }
        SplineMap other = (SplineMap) that;
        // An inverted SplineMap has no forward transformation of its own.
        if (getInvert() != other.getInvert()) {
            return false;
        }
        if (kx != other.kx || ky != other.ky || nx != other.nx || ny != other.ny) {
            return false;
        }
        for (int i = 0; i < nx + kx; i++) {
            if (!MappingHelpers.astEqual(tx[i], other.tx[i])) {
                return false;
            }
        }
        for (int i = 0; i < ny + ky; i++) {
            if (!MappingHelpers.astEqual(ty[i], other.ty[i])) {
                return false;
            }
        }
        int nc = nx * ny;
        for (int i = 0; i < nc; i++) {
            if (!MappingHelpers.astEqual(cu[i], other.cu[i]) || !MappingHelpers.astEqual(cv[i], other.cv[i])) {
                return false;
            }
        }
        return true;
    }

    /**
     * splinemap.c {@code MapMerge}: in series, the nominated SplineMap cancels with a neighbouring
     * SplineMap applied in the opposite direction that is equal to it applied in its direction,
     * the pair becoming two UnitMaps ({@link #cancelWithOppositeNeighbour}).
     */
    @Override
    int mapMerge(MergeList list, int where, boolean series) {
        if (!series) {
            return -1;
        }
        return cancelWithOppositeNeighbour(list, where, list.map(where), SplineMap.class, -1);
    }

    // ------------------------------------------------------------------
    // Transformation
    // ------------------------------------------------------------------

    /**
     * C's {@code Transform} (splinemap.c): forward, each output is the value of its spline at the
     * input position, or, outside the knots, bad or (with OutUnit set) the input value; inverse,
     * the iterative inverse ({@link #iterInverse}). A point bad on either input is bad on both
     * outputs; a NaN or infinite input counts as bad, and a NaN output is bad.
     */
    @Override
    void transformInto(double[][] in, int npoint, boolean forward, double[][] out) {
        validateTransformInto(in, npoint, forward, out);
        if (effectiveForward(forward)) {
            double[] xin = in[0];
            double[] yin = in[1];
            double[] x = new double[npoint];
            double[] y = new double[npoint];
            for (int point = 0; point < npoint; point++) {
                x[point] = isBad(xin[point]) ? AST__BAD : xin[point];
                y[point] = isBad(yin[point]) ? AST__BAD : yin[point];
            }
            forwardInto(x, y, npoint, out[0], out[1]);
        } else {
            iterInverse(in[0], in[1], npoint, out[0], out[1]);
        }
        for (int c = 0; c < 2; c++) {
            double[] axis = out[c];
            for (int point = 0; point < npoint; point++) {
                if (Double.isNaN(axis[point])) {
                    axis[point] = AST__BAD;
                }
            }
        }
    }

    /**
     * The forward transformation of C's {@code Transform}, of the original forward transformation
     * whatever the Invert attribute: a point whose x or y is {@link #AST__BAD} is bad on both
     * outputs; otherwise each output is its spline's value, as {@link #db2val} gives it, with the
     * input value as the default outside the knots when OutUnit is set.
     */
    private void forwardInto(double[] xin, double[] yin, int npoint, double[] xout, double[] yout) {
        boolean outunit = getOutUnit();
        double[] work = new double[4 * MAX_K];
        int[] iw = new int[2];
        for (int point = 0; point < npoint; point++) {
            double x = xin[point];
            double y = yin[point];
            if (x != AST__BAD && y != AST__BAD) {
                xout[point] = db2val(outunit ? x : AST__BAD, x, y, 0, 0, cu, work, iw);
                yout[point] = db2val(outunit ? y : AST__BAD, x, y, 0, 0, cv, work, iw);
            } else {
                xout[point] = AST__BAD;
                yout[point] = AST__BAD;
            }
        }
    }

    /**
     * C's {@code IterInverse} (splinemap.c): the original inverse transformation of the outputs
     * {@code (pu, pv)}, found by Newton-Raphson iteration of the original forward transformation.
     * The first guess at each input is {@code 2u - u'}, where {@code u'} is the spline's value at
     * the output position, or the output itself where that is bad. Each iteration holds every
     * guess that is not bad to the knots, shrunk by a tiny amount, transforms the guesses forward,
     * and solves the Jacobian, from the splines' derivatives, for the step to the required output
     * ({@code palDmat}); a bad value or a singular Jacobian makes the point bad, and a point
     * converges when the squared length of its step is no more than InvTol squared times the
     * squared length of its position. Iterations stop when every point has converged or after
     * InvNiter of them, and a point that has not converged is bad.
     */
    private void iterInverse(double[] pu, double[] pv, int npoint, double[] px, double[] py) {
        boolean outunit = getOutUnit();
        double[] dwork = new double[4 * MAX_K];
        int[] iw = new int[2];
        boolean[] flags = new boolean[npoint];
        int nconv = 0;
        for (int ipoint = 0; ipoint < npoint; ipoint++) {
            double u = pu[ipoint];
            double v = pv[ipoint];
            // A NaN or infinite output counts as bad, where C tests for AST__BAD.
            if (!isBad(u) && !isBad(v)) {
                double a = db2val(outunit ? u : AST__BAD, u, v, 0, 0, cu, dwork, iw);
                px[ipoint] = a != AST__BAD ? 2 * u - a : u;
                a = db2val(outunit ? v : AST__BAD, u, v, 0, 0, cv, dwork, iw);
                py[ipoint] = a != AST__BAD ? 2 * v - a : v;
                if (px[ipoint] == AST__BAD || py[ipoint] == AST__BAD) {
                    px[ipoint] = AST__BAD;
                    py[ipoint] = AST__BAD;
                    flags[ipoint] = true;
                    nconv++;
                }
            } else {
                px[ipoint] = AST__BAD;
                py[ipoint] = AST__BAD;
                flags[ipoint] = true;
                nconv++;
            }
        }

        int maxiter = getInvNiter();
        double maxerr = getInvTol();
        maxerr *= maxerr;

        // The region covered by the knots, reduced by a tiny amount to avoid edge cases.
        double xlo = tx[0];
        double xhi = tx[nx + kx - 1];
        double a = 1.0E-16 * (xhi - xlo);
        xlo += a;
        xhi -= a;
        double ylo = ty[0];
        double yhi = ty[ny + ky - 1];
        a = 1.0E-16 * (yhi - ylo);
        ylo += a;
        yhi -= a;

        double[] wu = new double[npoint];
        double[] wv = new double[npoint];
        double[] mat = new double[4];
        double[] vec = new double[2];
        for (int iter = 0; iter < maxiter && nconv < npoint; iter++) {
            for (int ipoint = 0; ipoint < npoint; ipoint++) {
                if (px[ipoint] != AST__BAD) {
                    if (px[ipoint] < xlo) {
                        px[ipoint] = xlo;
                    } else if (px[ipoint] > xhi) {
                        px[ipoint] = xhi;
                    }
                }
                if (py[ipoint] != AST__BAD) {
                    if (py[ipoint] < ylo) {
                        py[ipoint] = ylo;
                    } else if (py[ipoint] > yhi) {
                        py[ipoint] = yhi;
                    }
                }
            }

            // The outputs of the current guesses, then their offsets from the required outputs.
            forwardInto(px, py, npoint, wu, wv);
            offsets(pu, wu, npoint);
            offsets(pv, wv, npoint);

            for (int ipoint = 0; ipoint < npoint; ipoint++) {
                if (flags[ipoint]) {
                    continue;
                }
                double x = px[ipoint];
                double y = py[ipoint];
                mat[0] = db2val(outunit ? 1.0 : AST__BAD, x, y, 1, 0, cu, dwork, iw);
                mat[1] = db2val(outunit ? 0.0 : AST__BAD, x, y, 0, 1, cu, dwork, iw);
                mat[2] = db2val(outunit ? 0.0 : AST__BAD, x, y, 1, 0, cv, dwork, iw);
                mat[3] = db2val(outunit ? 1.0 : AST__BAD, x, y, 0, 1, cv, dwork, iw);
                vec[0] = wu[ipoint];
                vec[1] = wv[ipoint];
                boolean sing;
                if (vec[0] != AST__BAD
                        && vec[1] != AST__BAD
                        && mat[0] != AST__BAD
                        && mat[1] != AST__BAD
                        && mat[2] != AST__BAD
                        && mat[3] != AST__BAD) {
                    sing = !Pal.dmat(2, mat, vec);
                } else {
                    sing = true;
                }
                if (sing) {
                    px[ipoint] = AST__BAD;
                    py[ipoint] = AST__BAD;
                    flags[ipoint] = true;
                    nconv++;
                } else {
                    px[ipoint] += vec[0];
                    py[ipoint] += vec[1];
                    double xlensq = px[ipoint] * px[ipoint] + py[ipoint] * py[ipoint];
                    double vlensq = vec[0] * vec[0] + vec[1] * vec[1];
                    if (vlensq <= maxerr * xlensq) {
                        flags[ipoint] = true;
                        nconv++;
                    }
                }
            }
        }

        if (nconv < npoint) {
            for (int ipoint = 0; ipoint < npoint; ipoint++) {
                if (!flags[ipoint]) {
                    px[ipoint] = AST__BAD;
                    py[ipoint] = AST__BAD;
                }
            }
        }
    }

    /** Replaces each {@code w[i]} by {@code target[i] - w[i]}, bad where either is {@link #AST__BAD}. */
    private static void offsets(double[] target, double[] w, int npoint) {
        for (int ipoint = 0; ipoint < npoint; ipoint++) {
            if (target[ipoint] != AST__BAD && w[ipoint] != AST__BAD) {
                w[ipoint] = target[ipoint] - w[ipoint];
            } else {
                w[ipoint] = AST__BAD;
            }
        }
    }

    /**
     * splinemap.c {@code Rate}: the derivative of the spline giving output {@code ax1} with respect
     * to input {@code ax2}, or, outside the knots, bad or (with OutUnit set) that of a unit
     * Mapping. The splines give the derivatives of the forward transformation only, so the rate of
     * an inverted SplineMap, that of its inverse transformation, is found numerically, by the
     * Mapping class's method.
     */
    @Override
    double rateAt(double[] at, int ax1, int ax2) {
        if (getInvert()) {
            return super.rateAt(at, ax1, ax2);
        }
        if (isBad(at[0]) || isBad(at[1])) {
            return AST__BAD;
        }
        double[] coef = ax1 == 0 ? cu : cv;
        int xder = ax2 == 0 ? 1 : 0;
        int yder = ax2 == 0 ? 0 : 1;
        double def;
        if (getOutUnit()) {
            def = ax1 == ax2 ? 1.0 : 0.0;
        } else {
            def = AST__BAD;
        }
        return db2val(def, at[0], at[1], xder, yder, coef, new double[4 * MAX_K], new int[2]);
    }

    // ------------------------------------------------------------------
    // B-spline evaluation: CMLIB's DB2VAL, DBVALU and DINTRV, as C has them
    // ------------------------------------------------------------------

    /**
     * C's {@code Db2val} (splinemap.c, from CMLIB's {@code DB2VAL}), as the PR that hardens C
     * (Starlink/ast #104) has it: the value at {@code (xval, yval)} of the spline of the
     * SplineMap's knots and orders with coefficients {@code bcoef}, or its {@code idx}-th partial
     * derivative with respect to x and {@code idy}-th with respect to y.
     *
     * <p>The spline is defined only over the range its knots cover, from {@code tx[kx - 1]} to
     * {@code tx[nx]} and from {@code ty[ky - 1]} to {@code ty[ny]}, the whole box of the knots
     * when the first and last {@code kx} and {@code ky} knots are equal; elsewhere, and for a NaN,
     * the result is {@code def}. On the upper limit in y, found among the knots up to {@code
     * ty[ny]}, the knot interval is the last one of non-zero width, and the result is bad if there
     * is none; a column of coefficients whose value along x is bad (a bad coefficient, or a range
     * covered along x of zero width) makes the result bad. The pinned C tests only the box of the
     * knots: beyond the range covered along x it combines the bad values {@code Dbvalu} gives
     * arithmetically, which may or may not give {@link #AST__BAD}; along y, and for a NaN, it reads
     * beyond its arrays; and it searches all the knots along y, giving bad on the upper limit of a
     * spline with a single knot interval along y.
     *
     * @param work at least {@code 4 * MAX_K} elements of work space (C's {@code work}, of which C
     *     uses {@code 3*max(kx,ky) + ky})
     * @param iw two elements of work space for {@link #dintrv}
     */
    private double db2val(
            double def, double xval, double yval, int idx, int idy, double[] bcoef, double[] work, int[] iw) {
        if (!(xval >= tx[kx - 1] && xval <= tx[nx] && yval >= ty[ky - 1] && yval <= ty[ny])) {
            return def;
        }
        // Only the knots up to the upper limit of the range covered are searched, so that a
        // position on that limit is flagged by mflag whatever the multiplicity of the last knots.
        iw[0] = 0;
        int lefty = dintrv(ty, 0, ny + 1, yval, iw);
        int mflag = iw[1];
        if (mflag != 0) {
            if (yval > ty[lefty]) {
                return AST__BAD;
            }
            // Step back to the last knot interval of non-zero width.
            do {
                if (lefty == ky - 1) {
                    return AST__BAD;
                }
                lefty--;
            } while (yval == ty[lefty]);
        }
        int iwork = ky;
        int kcol = lefty - ky;
        for (int k = 0; k < ky; k++) {
            kcol++;
            work[k] = dbvalu(tx, 0, bcoef, nx * kcol, nx, kx, idx, xval, 0, work, iwork, iw);
            if (work[k] == AST__BAD) {
                return AST__BAD;
            }
        }
        kcol = lefty - ky + 1;
        return dbvalu(ty, kcol, work, 0, ky, ky, idy, yval, 0, work, iwork, iw);
    }

    /**
     * C's {@code Dbvalu} (splinemap.c, from CMLIB's {@code DBVALU}): the value at {@code x} of the
     * B-spline of order {@code k} with knots {@code t[toff]} to {@code t[toff + n + k - 1]} and
     * coefficients {@code a[aoff]} to {@code a[aoff + n - 1]}, or its {@code ideriv}-th
     * derivative. The spline is defined from {@code t[toff + k - 1]} to {@code t[toff + n]}, and
     * the result is bad elsewhere; on the upper limit the knot interval is the last one of
     * non-zero width (C's change to CMLIB), and the result is bad if there is none, when the range
     * covered has zero width, as the PR that hardens C (Starlink/ast #104) has it; the pinned C
     * then evaluates the first knot interval, of zero width. A derivative of order {@code k} or
     * more is zero.
     *
     * <p>{@code x} must not be NaN: C then reads before the start of the arrays, and {@link
     * #db2val} gives the default value for a NaN before calling this.
     *
     * @param inbv the knot interval at which to start the search (C's {@code inbv}), 0 the first
     *     time
     * @param work {@code 3*k} elements of work space from {@code woff}
     * @param iw two elements of work space for {@link #dintrv}
     * @throws AstException with status {@code AST__INTER} if {@code k} is less than 1, {@code n}
     *     is less than {@code k} or {@code ideriv} is negative
     */
    static double dbvalu(
            double[] t,
            int toff,
            double[] a,
            int aoff,
            int n,
            int k,
            int ideriv,
            double x,
            int inbv,
            double[] work,
            int woff,
            int[] iw) {
        if (k < 1 || n < k || ideriv < 0) {
            throw Ast.err(
                    AstException.AST__INTER,
                    "SplineMap: Dbvalu called with inappropriate arguments (internal AST programming error).");
        }
        // A spline of order k is a piecewise polynomial of degree k-1, so any derivative of order k
        // or higher is zero within each piece.
        if (ideriv >= k) {
            return 0.0;
        }
        if (x < t[toff + k - 1]) {
            return AST__BAD;
        }
        int kmider = k - ideriv;
        int km1 = k - 1;
        iw[0] = inbv;
        int i = dintrv(t, toff, n + 1, x, iw);
        int mflag = iw[1];
        if (mflag != 0) {
            if (x > t[toff + i]) {
                return AST__BAD;
            }
            // Step back to the last knot interval of non-zero width; if the first interval is
            // reached and it too has zero width, the range covered has zero width and there is no
            // left limiting value (the hardening PR's step-back).
            do {
                if (i == k - 1) {
                    return AST__BAD;
                }
                i--;
            } while (x == t[toff + i]);
        }

        // Difference the coefficients ideriv times: work[j] holds aj[j], work[k + j] dp[j] and
        // work[2k + j] dm[j].
        int imk = i - k + 1;
        for (int j = 0; j < k; j++) {
            work[woff + j] = a[aoff + imk + j];
        }
        if (ideriv != 0) {
            for (int j = 1; j <= ideriv; j++) {
                int kmj = k - j;
                double fkmj = kmj;
                for (int jj = 0; jj < kmj; jj++) {
                    int ihi = i + jj + 1;
                    int ihmkmj = ihi - kmj;
                    work[woff + jj] =
                            (work[woff + jj + 1] - work[woff + jj]) / (t[toff + ihi] - t[toff + ihmkmj]) * fkmj;
                }
            }
        }

        // The value at x in (t[i], t[i+1]) of the ideriv-th derivative, from its B-spline
        // coefficients in work[0] to work[k - ideriv - 1].
        if (ideriv != km1) {
            int ip1 = i + 1;
            int kpk = k + k;
            int j1 = k;
            int j2 = kpk;
            for (int j = 1; j <= kmider; j++) {
                int ipj = i + j;
                work[woff + j1] = t[toff + ipj] - x;
                int ip1mj = ip1 - j;
                work[woff + j2] = x - t[toff + ip1mj];
                j1++;
                j2++;
            }
            int iderp1 = ideriv + 1;
            for (int j = iderp1; j <= km1; j++) {
                int kmj = k - j;
                int ilo = kmj - 1;
                for (int jj = 0; jj < kmj; jj++) {
                    work[woff + jj] =
                            (work[woff + jj + 1] * work[woff + kpk + ilo] + work[woff + jj] * work[woff + k + jj])
                                    / (work[woff + kpk + ilo] + work[woff + k + jj]);
                    ilo--;
                }
            }
        }
        return work[woff];
    }

    /**
     * C's {@code Dintrv} (splinemap.c, from CMLIB's {@code DINTRV}): the largest index {@code
     * ileft} in 0 to {@code lxt - 1} such that {@code xt[xoff + ileft] <= x}, among the {@code lxt}
     * non-decreasing knots from {@code xt[xoff]}. On entry {@code iw[0]} is the index at which to
     * start the search (C's {@code ilo}, 0 the first time), and on exit it holds the search's
     * state; {@code iw[1]} is set to -1 (and the result is 0) if {@code x < xt[xoff]}, 1 (and the
     * result is {@code lxt - 1}) if {@code x >= xt[xoff + lxt - 1]}, and 0 otherwise (C's {@code
     * mflag}).
     */
    static int dintrv(double[] xt, int xoff, int lxt, double x, int[] iw) {
        int ilo = iw[0];
        int ihi = ilo + 1;
        if (ihi >= lxt - 1) {
            if (x >= xt[xoff + lxt - 1]) {
                return dintrvResult(iw, ilo, 1, lxt - 1);
            }
            if (lxt <= 1) {
                return dintrvResult(iw, ilo, -1, 0);
            }
            ilo = lxt - 2;
            ihi = lxt - 1;
        }
        if (x >= xt[xoff + ihi]) {
            // Now x >= xt[ilo]: find an upper bound.
            int istep = 1;
            while (true) {
                ilo = ihi;
                ihi = ilo + istep;
                if (ihi >= lxt - 1) {
                    if (x >= xt[xoff + lxt - 1]) {
                        return dintrvResult(iw, ilo, 1, lxt - 1);
                    }
                    ihi = lxt - 1;
                    break;
                }
                if (x < xt[xoff + ihi]) {
                    break;
                }
                istep *= 2;
            }
        } else if (x >= xt[xoff + ilo]) {
            return dintrvResult(iw, ilo, 0, ilo);
        } else {
            // Now x < xt[ihi]: find a lower bound.
            int istep = 1;
            while (true) {
                ihi = ilo;
                ilo = ihi - istep;
                if (ilo <= 0) {
                    ilo = 0;
                    if (x < xt[xoff]) {
                        return dintrvResult(iw, ilo, -1, 0);
                    }
                    break;
                }
                if (x >= xt[xoff + ilo]) {
                    break;
                }
                istep *= 2;
            }
        }
        // Now xt[ilo] <= x < xt[ihi]: narrow the interval.
        while (true) {
            int middle = (ilo + ihi) / 2;
            if (middle == ilo) {
                return dintrvResult(iw, ilo, 0, ilo);
            }
            if (x < xt[xoff + middle]) {
                ihi = middle;
            } else {
                ilo = middle;
            }
        }
    }

    /** Stores {@link #dintrv}'s search state and flag in {@code iw}, and returns {@code ileft}. */
    private static int dintrvResult(int[] iw, int ilo, int mflag, int ileft) {
        iw[0] = ilo;
        iw[1] = mflag;
        return ileft;
    }
}
