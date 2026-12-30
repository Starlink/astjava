package uk.ac.starlink.ast;

/**
 * The fiducial point of a WcsMap projection, in native spherical, projection plane and celestial
 * coordinates, as FITS-WCS reads and writes need it.
 *
 * <p>Ported from Rust {@code fitschan/fset_to_store/fiducial.rs}, following fitschan.c.
 */
final class FitsFiducial {

    /** C's {@code AST__DD2R}: degrees to radians. */
    private static final double AST__DD2R = 0.017453292519943295;

    /** C's {@code AST__DPIBY2}: pi/2. */
    private static final double AST__DPIBY2 = 1.5707963267948966;

    /** C's {@code TOL2}: a tolerance for equality between angular values in radians. */
    static final double TOL2 = 1.0e-10;

    private FitsFiducial() {}

    /**
     * C's {@code FiducialAtNativePole}: whether a fiducial point of native latitude {@code theta0}, in
     * radians, is at a native pole.
     *
     * <p>The equations that give the position of the native pole on the sky are indeterminate if the fiducial
     * point is at a native pole, so this case needs its own code, which is only correct at the pole itself.
     * The tolerance only allows for rounding errors, and corresponds to 2.0E-5 arc-seconds. The cosine is
     * tested because the sine of an angle changes too slowly near a pole.
     *
     * @return 1 at the native north pole, -1 at the native south pole, and 0 elsewhere
     */
    static int atNativePole(double theta0) {
        if (Math.abs(Math.cos(theta0)) > TOL2) {
            return 0;
        }
        return Math.sin(theta0) > 0.0 ? 1 : -1;
    }

    /**
     * C's {@code FiducialAtPole}: whether the fiducial point, of native latitude {@code theta0} and celestial
     * latitude {@code delta0}, in radians, is the native south pole and is at a celestial pole.
     *
     * <p>If the fiducial point is the native south pole, the native north pole is at the opposite point on
     * the sky, and so its celestial longitude differs from that of the fiducial point by 180 degrees. But if
     * both are also at celestial poles their longitudes are arbitrary, and note 1 in section 2.4 of FITS-WCS
     * paper II gives the native north pole the longitude of the fiducial point.
     */
    static boolean atPole(double theta0, double delta0) {
        return atNativePole(theta0) == -1 && Math.abs(Math.cos(delta0)) <= TOL2;
    }

    /**
     * C's {@code IgnoreFiducial}: whether projection parameters 1 and 2 of the longitude axis of {@code
     * wcsmap} do not describe the fiducial point.
     *
     * <p>A TPN projection uses them to hold polynomial coefficients.
     *
     * <p>If the reference point of the projection is the native north pole, a latitude of zero is 90 degrees
     * from it, where some projections, such as TAN, are not defined. If parameter 0 is also zero, the pixel
     * given by CRPIX, and so usually the whole image, would be 90 degrees from the position given by CRVAL. No
     * useful header describes this, but headers in which all projection parameters were given the value zero
     * exist, as do ones in which the parameters of a TAN projection are the coefficients of a polynomial, for
     * which 1 and 0 represent no distortion. If parameter 0 is not zero the fiducial point is at the pixel
     * given by CRPIX, and the latitude is used.
     */
    private static boolean ignored(WcsMap wcsmap) {
        if (wcsmap.getWcsType() == WcsMap.AST__TPN) {
            return true;
        }
        int axlon = wcsmap.getWcsAxis(1) - 1;
        return FitsStore.equalAng(wcsmap.natLat(), AST__DPIBY2)
                && wcsmap.getPV(axlon, 0) == 0.0
                && wcsmap.getPV(axlon, 2) == 0.0;
    }

    /**
     * C's {@code CheckFiducial}: clears projection parameters 1 and 2 of the longitude axis of {@code wcsmap}
     * if they are to be ignored because they would put CRVAL 90 degrees from the reference pixel.
     *
     * @param warnings where a {@code badpv} warning that they are ignored goes, or null for none
     * @param s the coordinate version character, for the warning
     */
    static void check(WcsMap wcsmap, char s, FitsWarnings warnings) {
        if (wcsmap.getWcsType() == WcsMap.AST__TPN || !ignored(wcsmap)) {
            return;
        }
        int axlon = wcsmap.getWcsAxis(1) - 1;
        if (warnings != null) {
            String alt = s == ' ' ? "" : String.valueOf(s);
            warnings.push(new FitsWarnings.Warning(
                    "badpv",
                    "PV" + (axlon + 1) + "_1" + alt + " and PV" + (axlon + 1) + "_2" + alt
                            + " are ignored: they put CRVAL 90 degrees from the reference pixel."));
        }
        wcsmap.clearPV(axlon, 1);
        wcsmap.clearPV(axlon, 2);
    }

    /**
     * C's {@code GetFiducialNSC}: the native spherical coordinates, in radians, of the fiducial point of
     * {@code wcsmap}, as {@code {phi, theta}}.
     *
     * <p>These are the values, in degrees, of parameters 1 and 2 of the longitude axis, whose defaults are the
     * native coordinates of the projection's reference point. The reference point is also used if the
     * parameters do not describe the fiducial point (see {@link #ignored}).
     *
     * <p>Parameter 0 does not affect the native spherical coordinates of the fiducial point. It says whether
     * the fiducial point, rather than the reference point of the projection, is at the pixel given by CRPIX.
     */
    static double[] getFiducialNsc(WcsMap wcsmap) {
        if (ignored(wcsmap)) {
            return new double[] {wcsmap.natLon(), wcsmap.natLat()};
        }
        int axlon = wcsmap.getWcsAxis(1) - 1;
        return new double[] {AST__DD2R * wcsmap.getPV(axlon, 1), AST__DD2R * wcsmap.getPV(axlon, 2)};
    }

    /**
     * C's {@code GetFiducialPPC} (fitschan.c:12977): the projection plane coordinates, in radians,
     * of the fiducial point of {@code map}, an inverted WcsMap, as {@code {x0, y0}}; found by
     * transforming the native spherical coordinates of the fiducial point through the inverse of
     * {@code map}, with zero on the other axes.
     */
    static double[] getFiducialPpc(WcsMap map) {
        int naxes = map.getNin();
        int axlon = map.getWcsAxis(1) - 1;
        int axlat = map.getWcsAxis(2) - 1;
        double[][] in = new double[naxes][1];
        double[] nsc = getFiducialNsc(map);
        in[axlon][0] = nsc[0];
        in[axlat][0] = nsc[1];
        double[][] out = map.tranP(1, naxes, in, false, naxes);
        return new double[] {out[axlon][0], out[axlat][0]};
    }

    /**
     * C's {@code GetFiducialWCS} (fitschan.c:13076): the celestial longitude and latitude, in
     * radians, of the fiducial point of the projection of {@code wcsmap}, as {@code {fidlon,
     * fidlat}}; found by transforming the native spherical coordinates of the fiducial point, with
     * zero on the other axes, through {@code map2}, from native spherical to world coordinates,
     * and taking outputs {@code colon} and {@code colat}.
     *
     * @return the position, or null if either value is bad
     */
    static double[] getFiducialWcs(WcsMap wcsmap, Mapping map2, int colon, int colat) {
        int naxin = map2.getNin();
        int axlon = wcsmap.getWcsAxis(1) - 1;
        int axlat = wcsmap.getWcsAxis(2) - 1;
        double[][] ptr1 = new double[naxin][1];
        double[] nsc = getFiducialNsc(wcsmap);
        ptr1[axlon][0] = nsc[0];
        ptr1[axlat][0] = nsc[1];
        double[][] ptr2 = map2.transform(ptr1, 1, true);
        double fidlon = ptr2[colon][0];
        double fidlat = ptr2[colat][0];
        if (fidlon == AstObject.AST__BAD || fidlat == AstObject.AST__BAD) {
            return null;
        }
        return new double[] {fidlon, fidlat};
    }
}
