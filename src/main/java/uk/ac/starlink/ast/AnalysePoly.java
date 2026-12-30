package uk.ac.starlink.ast;

import java.util.Arrays;

/**
 * C's {@code AnalysePoly} (fitschan.c): the analysis of a 2-input, 2-output PolyMap into a shift
 * of origin, a polynomial meeting the requirements of the SIP convention, and a linear
 * transformation.
 *
 * <p>Ported from Rust {@code mappings/helpers/analyse_poly.rs}, following fitschan.c.
 */
final class AnalysePoly {

    /** The largest sum of the powers of the two inputs that the keywords of a SIP header can hold. */
    private static final int MAX_SIP_POWER = 9;

    private AnalysePoly() {}

    /**
     * Analyses {@code polymap} into three Mappings which, applied in series, are equivalent to it:
     * a ShiftMap holding any shift of origin; a PolyMap with no constant terms whose linear terms
     * are an unscaled copy of the corresponding input, as the SIP convention needs; and a UnitMap,
     * or a MatrixMap holding any scaling or rotation.
     *
     * <p>The shift is zero if the PolyMap takes the origin to the origin, and is otherwise found by
     * transforming the origin with an iterative inverse, since any coefficients for the inverse may be only an
     * approximation. The PolyMap with that shift merged in, {@code pm1}, has linear terms {@code a*x0 + b*x1}
     * and {@code c*x0 + d*x1} on its two outputs. If they are the unit matrix, {@code pm1} itself is the middle
     * Mapping, or, if the inverse is defined by coefficients, {@code polymap} is as long as there is no shift.
     * Otherwise, if their determinant is not zero, the higher terms {@code f} and {@code g} of the two outputs
     * become {@code (d*f - b*g)/det} and {@code (a*g - c*f)/det}, each after a unit linear term, and the PolyMap
     * made from them is simplified. If the inverse is defined by coefficients, those of the middle Mapping are
     * equivalent to the matrix, then the inverse of {@code polymap}, and then the shift. The Invert attribute of
     * {@code polymap} is cleared while it is analysed, and set again afterwards if it was set.
     *
     * <p>The PolyMap cannot be analysed if its inverse is undefined, or is undefined at the origin, if the powers
     * of an inverse term add up to more than 9, or if its linear terms are so large that nothing is left of the
     * others when they are divided by them.
     *
     * @param polymap the PolyMap
     * @param maps an array of at least three elements, which receives the three Mappings, or nulls
     *     if the PolyMap cannot be analysed
     * @return whether the PolyMap was analysed
     * @throws AstException with status {@code AST__INTER} if {@code polymap} does not have two
     *     inputs and two outputs
     */
    static boolean analysePoly(PolyMap polymap, Mapping[] maps) {
        maps[0] = null;
        maps[1] = null;
        maps[2] = null;

        if (polymap.getNin() != 2 || polymap.getNout() != 2) {
            throw Ast.err(
                    AstException.AST__INTER,
                    "AnalysePoly(fitschan): AST internal error; the supplied PolyMap is not 2-in, 2-out (internal AST"
                            + " programming error).");
        }

        // With Invert cleared, the forward transformation is the one defined by coefficients.
        boolean inverted = polymap.getInvert();
        if (inverted) {
            polymap.clearInvert();
        }
        Mapping map1;
        Mapping map2 = null;
        Mapping map3 = null;
        try {
            // The inverse is found by iteration, or is defined by a second set of coefficients.
            boolean iter = polymap.getIterInverse();
            double[] coeffsI = polymap.polyCoeffs(false);
            if (!iter && coeffsI.length == 0) {
                return false;
            }

            // The input position the PolyMap takes to the origin; map1 shifts it to the origin.
            double[] shift = tranOrigin(polymap, true);
            if (shift[0] != 0.0 || shift[1] != 0.0) {
                PolyMap iterative = polymap;
                if (!iter) {
                    iterative = (PolyMap) polymap.copy();
                    iterative.setIterInverse(true);
                    iterative.setNiterInverse(6);
                    iterative.setTolInverse(1.0E-8);
                }
                shift = tranOrigin(iterative, false);
            }
            if (shift[0] == AstObject.AST__BAD || shift[1] == AstObject.AST__BAD) {
                return false;
            }
            shift[0] = 0.0 - shift[0];
            shift[1] = 0.0 - shift[1];
            ShiftMap shiftMap = new ShiftMap(shift);
            map1 = shiftMap;

            // pm1, with polymap equivalent to map1 followed by pm1, has no constant terms.
            shiftMap.invert();
            PolyMap pm1;
            try {
                pm1 = polymap.mergeShift(shiftMap, true, true);
            } finally {
                shiftMap.invert();
            }

            double[] coeffsF = pm1.polyCoeffs(true);
            int ncoeffF = coeffsF.length / 4;

            // The linear terms y0 = a*x0 + b*x1 + f(x0, x1) and y1 = c*x0 + d*x1 + g(x0, x1), and
            // the number of quadratic or higher terms.
            double a = 0.0;
            int aIco = -1;
            double b = 0.0;
            int bIco = -1;
            double c = 0.0;
            int cIco = -1;
            double d = 0.0;
            int dIco = -1;
            int nhigh = 0;
            for (int ico = 0; ico < ncoeffF; ico++) {
                int pv = 4 * ico;
                if (coeffsF[pv + 1] == 1) {
                    if (coeffsF[pv + 2] == 1 && coeffsF[pv + 3] == 0) {
                        a = coeffsF[pv];
                        aIco = ico;
                    } else if (coeffsF[pv + 2] == 0 && coeffsF[pv + 3] == 1) {
                        b = coeffsF[pv];
                        bIco = ico;
                    } else {
                        nhigh++;
                    }
                } else {
                    if (coeffsF[pv + 2] == 1 && coeffsF[pv + 3] == 0) {
                        c = coeffsF[pv];
                        cIco = ico;
                    } else if (coeffsF[pv + 2] == 0 && coeffsF[pv + 3] == 1) {
                        d = coeffsF[pv];
                        dIco = ico;
                    } else {
                        nhigh++;
                    }
                }
            }

            double det = a * d - b * c;

            // The inverse coefficients of pm1 do not include any constant terms, which may be needed. So if the
            // inverse is defined by coefficients, the PolyMap is used as it is, which needs there to be no shift.
            if (a == 1.0 && b == 0.0 && c == 0.0 && d == 1.0 && (iter || (shift[0] == 0.0 && shift[1] == 0.0))) {
                map3 = new UnitMap(2);
                map2 = iter ? pm1 : polymap;
            } else if (det != 0.0) {
                double[] matrix = {a, b, c, d};
                map3 = new MatrixMap(2, 2, MatrixMap.FULL, matrix);

                // w0 = 1*x0 + f'(x0, x1) and w1 = 1*x1 + g'(x0, x1), with f' = (d*f - b*g)/det
                // and g' = -(c*f - a*g)/det. The output index of a coefficient is set only for a
                // coefficient that is used.
                double[] coeffsNew = new double[4 * (2 * nhigh + 2)];
                int pw = 0;
                coeffsNew[pw] = 1.0;
                coeffsNew[pw + 1] = 1;
                coeffsNew[pw + 2] = 1;
                coeffsNew[pw + 3] = 0;
                pw += 4;
                for (int ico = 0; ico < ncoeffF; ico++) {
                    int pv = 4 * ico;
                    if (coeffsF[pv] != 0.0 && ico != aIco && ico != bIco && ico != cIco && ico != dIco) {
                        coeffsNew[pw + 1] = 1;
                        if (coeffsF[pv + 1] == 1) {
                            coeffsNew[pw] = d * coeffsF[pv] / det;
                        } else {
                            coeffsNew[pw] = -b * coeffsF[pv] / det;
                        }
                        coeffsNew[pw + 2] = coeffsF[pv + 2];
                        coeffsNew[pw + 3] = coeffsF[pv + 3];
                        pw += 4;
                    }
                }

                coeffsNew[pw] = 1.0;
                coeffsNew[pw + 1] = 2;
                coeffsNew[pw + 2] = 0;
                coeffsNew[pw + 3] = 1;
                pw += 4;
                for (int ico = 0; ico < ncoeffF; ico++) {
                    int pv = 4 * ico;
                    if (coeffsF[pv] != 0.0 && ico != aIco && ico != bIco && ico != cIco && ico != dIco) {
                        coeffsNew[pw + 1] = 2;
                        if (coeffsF[pv + 1] == 1) {
                            coeffsNew[pw] = -c * coeffsF[pv] / det;
                        } else {
                            coeffsNew[pw] = a * coeffsF[pv] / det;
                        }
                        coeffsNew[pw + 2] = coeffsF[pv + 2];
                        coeffsNew[pw + 3] = coeffsF[pv + 3];
                        pw += 4;
                    }
                }

                double[] coeffsINew = iter ? null : matrixPolyInputs(coeffsI, matrix, shift);
                int ncoeffINew = coeffsINew == null ? 0 : coeffsINew.length / 4;
                if (iter || ncoeffINew > 0) {
                    // Simplifying amalgamates coefficients that refer to the same powers.
                    Mapping scaled = new PolyMap(2, 2, 2 * nhigh + 2, coeffsNew, ncoeffINew, coeffsINew).simplify();

                    // If the scaled coefficients of all the higher terms are zero, the Mapping is linear and is
                    // not a PolyMap.
                    if (scaled instanceof PolyMap) {
                        map2 = scaled;
                        ScalePolyInputs.copyIterInverse(polymap, (PolyMap) scaled);
                    }
                }
            }
        } finally {
            if (inverted) {
                polymap.setInvert(true);
            }
        }

        if (map2 == null || map3 == null) {
            return false;
        }
        maps[0] = map1;
        maps[1] = map2;
        maps[2] = map3;
        return true;
    }

    /** The origin transformed by {@code map}. */
    private static double[] tranOrigin(Mapping map, boolean forward) {
        double[][] out = map.tran2(1, new double[] {0.0}, new double[] {0.0}, forward);
        return new double[] {out[0][0], out[1][0]};
    }

    /**
     * C's {@code MatrixPolyInputs}: the coefficients of the polynomial that is equivalent to multiplying the two
     * inputs by a matrix, applying a supplied polynomial, and then adding a shift to each of its two outputs.
     *
     * @param coeffs the coefficients of the supplied polynomial, each as four values: the coefficient, the
     *     one-based index of its output, and the powers of the first and second inputs
     * @param matrix the 2x2 matrix, by rows
     * @param shift the shift to add to each output
     * @return the coefficients of the new polynomial in the same form, without any that are zero; or null if the
     *     sum of the two powers is more than 9 for any coefficient, since the names of the keywords in a SIP
     *     header do not allow for larger powers
     */
    static double[] matrixPolyInputs(double[] coeffs, double[] matrix, double[] shift) {
        // The new coefficients, by output and by the powers of the first and second inputs.
        double[][][] sum = new double[2][MAX_SIP_POWER + 1][MAX_SIP_POWER + 1];
        sum[0][0][0] = shift[0];
        sum[1][0][0] = shift[1];

        double[] prod = new double[MAX_SIP_POWER + 1];
        for (int pc = 0; pc < coeffs.length; pc += 4) {
            int iout = (int) CMath.roundHalfAway(coeffs[pc + 1]) - 1;
            int i = (int) CMath.roundHalfAway(coeffs[pc + 2]);
            int j = (int) CMath.roundHalfAway(coeffs[pc + 3]);
            if (i > MAX_SIP_POWER || j > MAX_SIP_POWER || i + j > MAX_SIP_POWER) {
                return null;
            }
            int npow = i + j;

            // The term is the coefficient times i factors that are each the first row of the matrix times the
            // new inputs, and j factors that are each the second row times the new inputs. Multiply by one
            // factor at a time: prod[k] is the coefficient of the term with power k of the first new input.
            prod[0] = coeffs[pc];
            for (int ifac = 0; ifac < npow; ifac++) {
                int row = ifac < i ? 0 : 2;
                prod[ifac + 1] = prod[ifac] * matrix[row];
                for (int k = ifac; k > 0; k--) {
                    prod[k] = prod[k] * matrix[row + 1] + prod[k - 1] * matrix[row];
                }
                prod[0] *= matrix[row + 1];
            }
            for (int k = 0; k <= npow; k++) {
                sum[iout][k][npow - k] += prod[k];
            }
        }

        double[] result = new double[8 * (MAX_SIP_POWER + 1) * (MAX_SIP_POWER + 1)];
        int pr = 0;
        for (int iout = 0; iout < 2; iout++) {
            for (int i = 0; i <= MAX_SIP_POWER; i++) {
                for (int j = 0; j <= MAX_SIP_POWER - i; j++) {
                    if (sum[iout][i][j] != 0.0) {
                        result[pr++] = sum[iout][i][j];
                        result[pr++] = iout + 1;
                        result[pr++] = i;
                        result[pr++] = j;
                    }
                }
            }
        }
        return Arrays.copyOf(result, pr);
    }
}
