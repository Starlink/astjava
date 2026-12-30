package uk.ac.starlink.ast;

import java.util.Arrays;
import java.util.Objects;
import uk.ac.starlink.ast.internal.vmath.VSpline;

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
 * outside the knots, even when it lies within the range of the knots (OutUnit applies to it). If
 * the range covered along either axis has zero width, the splines have no value anywhere.
 *
 * <p>Ported from C {@code splinemap.c}, with Rust {@code mappings/splinemap.rs} as a guide. The
 * splines are evaluated by {@link VSpline}, a port of C {@code vspline.c}; the coefficients are held
 * as C holds them, the X index varying fastest, the transpose of the order the constructor takes.
 */
public class SplineMap extends Mapping {

    /** The largest spline order, C's {@code MAX_K} (order 4 is a cubic). */
    private static final int MAX_K = VSpline.MAX_ORDER;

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
     * input position, or, outside the area that the splines cover, bad or (with OutUnit set) the input
     * value; inverse, the iterative inverse ({@link #iterInverse}). A point bad on either input is bad on
     * both outputs. A NaN is bad, and an infinite input a position outside the splines.
     */
    @Override
    void kernel(double[][] in, int npoint, boolean forward, double[][] out, double bad) {
        if (effectiveForward(forward)) {
            splines().values(npoint, in[0], in[1], getOutUnit(), out[0], out[1], bad);
        } else {
            iterInverse(in[0], in[1], npoint, out[0], out[1], bad);
        }
    }

    /** An evaluator of the splines, for one thread to use. */
    private VSpline splines() {
        return new VSpline(kx, ky, nx, ny, tx, ty, cu, cv);
    }

    /**
     * C's {@code IterInverse} and {@code InverseBlock} (splinemap.c): the original inverse transformation of
     * the outputs {@code (pu, pv)}, found by Newton-Raphson iteration of the original forward transformation.
     *
     * <p>The splines are taken to add small displacements to a position, which hardly change over that
     * distance, so the first guess at each input is {@code 2u - u'}, where {@code u'} is the spline's value
     * at the output position, or the output itself where there is no value. Each iteration restricts the
     * guess to the region covered by the knots, shrunk by a tiny amount to avoid edge cases, and solves the
     * Jacobian, from the splines' derivatives, for the step to the required output. A point is bad if there
     * is no value at a guess, if the Jacobian is singular, or if it has not converged after InvNiter
     * iterations. It converges when the squared length of its step is no more than InvTol squared times the
     * squared length of its position, and the position is then restricted in the same way.
     */
    private void iterInverse(double[] pu, double[] pv, int npoint, double[] px, double[] py, double bad) {
        VSpline splines = splines();
        boolean outunit = getOutUnit();
        int maxiter = getInvNiter();
        double maxerr = getInvTol();
        maxerr *= maxerr;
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

        double[] f = new double[6];
        double[] mat = new double[4];
        double[] vec = new double[2];
        for (int point = 0; point < npoint; point++) {
            double u = pu[point];
            double v = pv[point];
            px[point] = bad;
            py[point] = bad;
            if (isBad(u) || isBad(v)) {
                continue;
            }
            splines.eval(u, v, outunit, false, f);
            double x = 2.0 * u - (f[0] == AST__BAD ? u : f[0]);
            double y = 2.0 * v - (f[1] == AST__BAD ? v : f[1]);
            boolean left = true;
            for (int iter = 0; iter < maxiter && left; iter++) {
                x = restrict(x, xlo, xhi);
                y = restrict(y, ylo, yhi);
                splines.eval(x, y, outunit, true, f);
                System.arraycopy(f, 2, mat, 0, 4);
                vec[0] = u - f[0];
                vec[1] = v - f[1];
                if (anyBad(f) || !MtrSolve.mtrSolveVec(2, mat, vec)) {
                    left = false;
                } else {
                    x += vec[0];
                    y += vec[1];
                    // If the wanted value is far too large, both sides of the second test can overflow.
                    double step = vec[0] * vec[0] + vec[1] * vec[1];
                    if (step <= Double.MAX_VALUE && step <= maxerr * (x * x + y * y)) {
                        px[point] = restrict(x, xlo, xhi);
                        py[point] = restrict(y, ylo, yhi);
                        left = false;
                    }
                }
            }
        }
    }

    /** Whether any of the values is {@link #AST__BAD}. */
    private static boolean anyBad(double[] f) {
        for (double value : f) {
            if (value == AST__BAD) {
                return true;
            }
        }
        return false;
    }

    /** C's {@code Restrict}: the value nearest to a given one in a range, or NaN if it is NaN. */
    private static double restrict(double value, double lo, double hi) {
        if (value < lo) {
            return lo;
        }
        return value > hi ? hi : value;
    }

    /**
     * splinemap.c {@code Rate}: the derivative of the spline giving output {@code ax1} with respect
     * to input {@code ax2}, or, outside the area that the splines cover, bad or (with OutUnit set) that of a
     * unit Mapping. The splines give the derivatives of the forward transformation only, so the rate of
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
        double[] f = new double[6];
        splines().eval(at[0], at[1], getOutUnit(), true, f);
        return f[2 + 2 * ax1 + ax2];
    }
}
