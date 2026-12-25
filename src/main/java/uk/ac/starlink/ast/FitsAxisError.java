package uk.ac.starlink.ast;

/** C's {@code AxisError} (fitschan.c): the rounding error in an intermediate world coordinate value. */
final class FitsAxisError {

    /** C's {@code DBL_EPSILON}. */
    private static final double DBL_EPSILON = Math.ulp(1.0);

    /** The speed of light in m/s, C's {@code AST__C}. */
    private static final double AST__C = 2.99792458E8;

    private FitsAxisError() {}

    /**
     * Estimates the largest rounding error that is likely to be present in an intermediate world coordinate value.
     * Changes in the value that are smaller than this have no significance.
     *
     * <p>Celestial intermediate world coordinates are in degrees. The spherical trigonometry used to find them
     * gives errors of about 1.0E-13 for most projections, and a few times 1.0E-12 for some others.
     *
     * <p>Other values are the difference between the world coordinate and the CRVAL value, so the error is a small
     * multiple of the rounding error in these two values. The exception is a spectral axis that describes a
     * velocity. This is found from the ratio of two frequencies or wavelengths, and is the difference between two
     * terms that may each be as large as the speed of light. So the error does not become smaller if the velocity
     * does. This also applies to redshift and beta factor, for which the speed of light is one.
     *
     * @param fr the WCS Frame
     * @param iax the zero-based index of the axis within {@code fr}
     * @param unit the units of the intermediate world coordinate, or null
     * @param crval the CRVAL value for the axis
     * @param iwc the intermediate world coordinate value
     * @return the estimated rounding error, in the units of the intermediate world coordinate
     */
    static double axisError(Frame fr, int iax, String unit, double crval, double iwc) {
        Frame pfrm = fr.primaryFrame(iax + 1, new int[1]);
        if (pfrm instanceof SkyFrame) {
            return 1.0E-11;
        }
        double clight = 0.0;
        if (pfrm instanceof SpecFrame) {
            int sys = ((SpecFrame) pfrm).systemValue();
            if (sys == SpecFrame.AST__REDSHIFT || sys == SpecFrame.AST__BETA) {
                clight = 1.0;
            } else if ((sys == SpecFrame.AST__VRADIO || sys == SpecFrame.AST__VOPTICAL || sys == SpecFrame.AST__VREL)
                    && unit != null) {
                Mapping umap = Units.unitMapper("m/s", unit);
                if (umap != null) {
                    clight = umap.tran1(1, new double[] {AST__C}, true)[0];
                }
            }
        }
        return 4.0 * DBL_EPSILON * (Math.abs(crval) + Math.abs(iwc) + clight);
    }
}
