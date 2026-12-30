package uk.ac.starlink.ast;

import uk.ac.starlink.ast.internal.pal.Pal;

/**
 * C's {@code SpectralAxes} (fitschan.c): the FITS-WCS paper III description of the spectral axes
 * of the current Frame of a FrameSet, with C's {@code GetFitsSor}.
 *
 * <p>Each axis of a SpecFrame is described, in order of preference, with the linear algorithm (the
 * pixel coordinates are linear in the SpecFrame's System), the non-linear {@code -X2P} algorithm
 * (linear in FREQ, WAVE, AWAV or VELO, tried in that order), the {@code -LOG} algorithm, the grism
 * algorithm ({@code -GRI} or {@code -GRA}, for a Mapping ending in a GrismMap), or, when TabOK is
 * positive, the {@code -TAB} algorithm; ForceTab passes over all but the last. An axis none of
 * them describes is left to {@link FitsOtherAxes#otherAxes}.
 *
 * <p>C tries the {@code -X2P} and grism algorithms by setting the System and Unit of the axis
 * through the FrameSet, which remaps the current Frame, and setting them back, so the FrameSet is
 * remapped as C remaps it. A {@code -TAB} axis has its look-up table added to the write's
 * FitsTable, its reference value kept as AXREF and its CRVAL zero. The grism
 * algorithm extracts the GrismMap from the end of the pixel to wavelength Mapping ({@link
 * #extractGrismMap}).
 *
 * <p>Ported from Rust {@code fitschan/fset_to_store/spectral_axes.rs}, following fitschan.c, whose
 * structure is kept where Rust's follows from its ownership rules: the FrameSet is changed in place
 * as C changes it, and the SpecFrame read is the one in the FrameSet.
 */
final class FitsSpectralAxes {

    private static final double AST__BAD = AstObject.AST__BAD;

    /** C's {@code AST__DR2D}: radians to degrees. */
    private static final double AST__DR2D = 57.29577951308232;

    /** The speed of light in m/s, C's {@code AST__C}. */
    private static final double AST__C = 2.99792458E8;

    /** The systems to one of which every supported spectral system is linearly related. */
    private static final String[] X_SYS = {"FREQ", "WAVE", "AWAV", "VELO"};

    private FitsSpectralAxes() {}

    /**
     * C's {@code SpectralAxes}: stores CTYPE, CRVAL, CUNIT, CNAME and the other spectral keywords
     * (OBSGEO for the primary description, RESTFRQ or RESTWAV, IMAGFREQ, SPECSYS, ZSOURCE, SSYSSRC
     * and VELOSYS) for each spectral axis of the current Frame of {@code fs} that one of the
     * algorithms describes, flags it in {@code axisDone}, and returns the Mapping from the
     * current Frame to intermediate world coordinates for those axes, which passes the other axes
     * unchanged.
     *
     * <p>A spectral Unit not linearly related to the default Unit of the System over the spectral
     * range of the pixel grid is first cleared through the FrameSet, which remaps the current
     * Frame, and the reference value converted to the default Unit. The reference value is the
     * element of {@code crvals}; or, when that is bad, the middle of the spectral range when the
     * size of the one pixel axis feeding the spectral axis is known, and the lowest value
     * otherwise ({@link #lowestValue}); moved to the nearest whole pixel. For the {@code -X2P} algorithm the intermediate
     * world coordinate is the X value less its reference value, scaled to change at the rate of
     * the SpecFrame's value at the reference point.
     *
     * @param fc the FitsChan, whose TabOK and ForceTab attributes are used
     * @param fs the FrameSet, whose base Frame is pixel coordinates and current Frame world
     *     coordinates; the Unit of its spectral axes may be cleared, and
     *     SourceVRF and SourceVel of its SpecFrames set, as C does
     * @param dim the number of pixels along each pixel axis, {@code AST__BAD} where unknown
     * @param wperm the zero-based FITS axis describing each current Frame axis
     * @param s the coordinate version character
     * @param store the store
     * @param tables the look-up table of the write, which a {@code -TAB} axis adds its columns to
     * @param crvals the reference value of each current Frame axis, {@code AST__BAD} where there
     *     is none, or null for none at all
     * @param axisDone a flag for each current Frame axis, set for each axis described
     * @param method the calling method, for messages
     * @param cls the class of the object written, for messages
     * @return the Mapping from the current Frame to intermediate world coordinates
     */
    static Mapping spectralAxes(
            FitsChan fc,
            FrameSet fs,
            double[] dim,
            int[] wperm,
            char s,
            FitsStore store,
            FitsMapTab.TableStore tables,
            double[] crvals,
            boolean[] axisDone,
            String method,
            String cls) {
        Mapping ret = null;

        Frame wcsfrm = fs.getFrame(FrameSet.AST__CURRENT);
        int npix = fs.getNin();
        int nwcs = fs.getNout();

        double[] lbndP = new double[npix];
        double[] ubndP = new double[npix];
        for (int iax = 0; iax < npix; iax++) {
            lbndP[iax] = 1.0;
            ubndP[iax] = dim[iax] != AST__BAD ? dim[iax] : 500;
        }

        int[] paxis = new int[1];
        for (int iax = 0; iax < nwcs; iax++) {
            Frame pframe = wcsfrm.primaryFrame(iax + 1, paxis);
            if (!(pframe instanceof SpecFrame)) {
                continue;
            }
            SpecFrame specfrm = (SpecFrame) pframe;
            int fitsI = wperm[iax];

            String systemAttr = "System(" + (iax + 1) + ")";
            String origSystem = wcsfrm.getC(systemAttr);
            String unitAttr = "Unit(" + (iax + 1) + ")";

            Mapping map = fs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);

            // The pixel axis that feeds the spectral axis, if only one does. The Mapping is
            // inverted so that any WCS axes with no inverse do not stop it being split.
            int pax = -1;
            MapSplit split;
            map.invert();
            try {
                split = map.mapSplit(new int[] {iax});
            } finally {
                map.invert();
            }
            if (split != null && split.map.getNout() == 1) {
                pax = split.outputs[0];
            }

            // The bounds of the spectral axis over the pixel grid.
            double[] xl = new double[npix];
            double[] bnds = MapBox.mapBox(map, lbndP, ubndP, true, iax, xl, null);
            double lbndS = bnds[0];
            double ubndS = bnds[1];

            // FITS-WCS paper III needs CRVAL and so on in linear units: if the conversion from the
            // Unit to the default Unit is not linear, the Unit is cleared through the FrameSet, so
            // that the SpecFrame is remapped.
            SpecFrame tfrm = (SpecFrame) specfrm.copy();
            tfrm.clearUnit(1);
            FrameSet tfs = specfrm.convert(tfrm, "");
            if (tfs == null) {
                continue;
            }
            double crval = crvals != null ? crvals[iax] : AST__BAD;
            Mapping tmap1 = tfs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
            if (!FitsIsMapLinear.isMapLinear(tmap1, new double[] {lbndS}, new double[] {ubndS}, 0, 0.0, null)) {
                fs.clear(unitAttr);
                map = fs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
                bnds = MapBox.mapBox(map, lbndP, ubndP, true, iax, xl, null);
                lbndS = bnds[0];
                ubndS = bnds[1];
                crval = tmap1.tran1(1, new double[] {crval}, true)[0];
            }

            // The linear spectral Unit now in use.
            String linUnit = specfrm.rawUnit(1);

            // The default reference value: the middle of the spectral range if the size of the
            // spectral pixel axis is known, otherwise its lowest value; at a whole pixel.
            if (crval == AST__BAD) {
                if (pax >= 0 && dim[pax] != AST__BAD) {
                    crval = 0.5 * (lbndS + ubndS);
                } else {
                    crval = lowestValue(map, iax, lbndP, ubndP, lbndS, xl);
                }
            }
            crval = FitsMakeIntWorld.nearestPix(map, crval, iax);

            String ctype = null;
            Mapping axmap = null;

            // Whether the axis has the same value at every pixel. If the grid has only one pixel on any axis, the
            // value may be the same just because of that, so the axis is not taken to be constant.
            boolean constant = lbndS == ubndS && crval != AST__BAD;
            for (int ipix = 0; ipix < npix; ipix++) {
                constant &= ubndP[ipix] > lbndP[ipix];
            }
            if (fc.getForceTab() == 0) {
                // The linear algorithm, which also describes a constant axis, since no other algorithm gives a better
                // description of it. If the axis varies by a very small fraction of its value, rounding errors may
                // stop it appearing to be linear, or make it appear to be related to pixel coordinates by one of the
                // other algorithms, so they are allowed for.
                double err = FitsAxisError.axisError(wcsfrm, iax, linUnit, crval, 0.0);
                if (constant || FitsIsMapLinear.isMapLinear(map, lbndP, ubndP, iax, err, null)) {
                    ctype = origSystem;
                    axmap = FitsOtherAxes.addUnitMaps(new ShiftMap(new double[] {-crval}), iax, nwcs);
                }

                // The non-linear algorithm: the pixel coordinates are linear in another system X. The one to which S
                // is linearly related is skipped, since S is known not to be linear, and there is no algorithm code
                // for this case.
                char pcode = basicSystem(origSystem);
                for (int ix = 0; ix < X_SYS.length && ctype == null; ix++) {
                    char xcode = X_SYS[ix].charAt(0);
                    if (xcode == pcode) {
                        continue;
                    }

                    // The Mapping giving S as a function of X, in the default Unit of X.
                    SpecFrame xfrm = (SpecFrame) specfrm.copy();
                    xfrm.setC("System(1)", X_SYS[ix]);
                    xfrm.clear("Unit(1)");
                    FrameSet xfs = xfrm.convert(specfrm, "");
                    if (xfs == null) {
                        continue;
                    }
                    Mapping tmap5 = xfs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);

                    // From pixel coordinates to X. The System of the FrameSet is not changed, since changing it back
                    // does not always restore the axis values: the wavelength in air of an X-ray is not defined.
                    tmap5.invert();
                    Mapping tmap3 = new CmpMap(map, FitsOtherAxes.addUnitMaps(tmap5, iax, nwcs), true);
                    tmap5.invert();

                    // The Mapping may convert from X to S and back to X, which does not give the original value if that
                    // part of the axis is not physical: a relativistic velocity does not depend on the sign of the
                    // frequency, which may become negative within the number of pixels assumed for an axis of unknown
                    // length. Simplifying removes both conversions, but can introduce rounding errors that are large
                    // enough to affect the test, so the simplified Mapping is only used if this one is not linear.
                    if (FitsIsMapLinear.isMapLinear(tmap3, lbndP, ubndP, iax, 0.0, null)
                            || FitsIsMapLinear.isMapLinear(tmap3.simplify(), lbndP, ubndP, iax, 0.0, null)) {
                        ctype = withCode(origSystem, "-" + xcode + "2" + pcode);

                        // The X value at the reference value, and the rate dS/dX there.
                        double xval = tmap5.tran1(1, new double[] {crval}, false)[0];
                        double dsbydx = FitsWcsSpectral.chainRate(tmap5, xval);

                        // From S to X, less the X reference value, scaled so that S changes at
                        // unit rate with the intermediate world coordinate.
                        Mapping tmap2 = new ShiftMap(new double[] {-xval});
                        tmap5.invert();
                        Mapping tmap0 = new CmpMap(tmap5, tmap2, true);
                        Mapping tmapz = new ZoomMap(1, dsbydx);
                        axmap = FitsOtherAxes.addUnitMaps(new CmpMap(tmap0, tmapz, true), iax, nwcs);
                    }
                }

                // The log-linear algorithm.
                if (ctype == null) {
                    axmap = FitsOtherAxes.logAxis(map, iax, nwcs, lbndP, ubndP, crval);
                    if (axmap != null) {
                        ctype = withCode(origSystem, "-LOG");
                    }
                }

                // The grism algorithm, tried with the axis as vacuum and as air wavelength in m:
                // the simplified pixel to wavelength Mapping must end in a GrismMap producing the
                // axis (simplifying merges a ZoomMap that follows it into it), the rest of it
                // linear on the axis.
                for (int ix = 0; ix < 2 && ctype == null; ix++) {
                    String wavesys = ix == 0 ? "WAVE" : "AWAV";
                    FrameSet wfs = (FrameSet) fs.copy();
                    wfs.setC(systemAttr, wavesys);
                    wfs.setC(unitAttr, "m");
                    Mapping wmap = wfs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT)
                            .simplify();
                    Mapping[] sansGrism = new Mapping[1];
                    GrismMap gmap = extractGrismMap(wmap, iax, sansGrism);
                    if (gmap != null && FitsIsMapLinear.isMapLinear(sansGrism[0], lbndP, ubndP, iax, 0.0, null)) {
                        // The reference value is the reference wavelength in m until it is
                        // converted to S below, as in C.
                        crval = gmap.getGrismWaveRValue();
                        SpecFrame tfrm1 = (SpecFrame) specfrm.copy();
                        tfrm1.setC("System(1)", wavesys);
                        tfrm1.setC("Unit(1)", "m");
                        FrameSet tfs1 = specfrm.convert(tfrm1, "");
                        if (tfs1 != null) {
                            Mapping tmap3 = tfs1.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
                            crval = tmap3.tran1(1, new double[] {crval}, false)[0];

                            // Inverted, the GrismMap goes from wavelength to the grism parameter:
                            // the rate of change of the grism parameter with S at the reference
                            // point.
                            gmap.invert();
                            double dgbyds = FitsWcsSpectral.grismRate(gmap, tmap3, crval);

                            // C: dgbyds == AST__BAD || dgbyds == 0.0 gives up the grism
                            // algorithm. The rate is undefined if the reference ray is not
                            // diffracted, and zero if the grism has no dispersion; in neither
                            // case does the GrismMap give a wavelength for any pixel, so the
                            // CTYPE is left blank and the -TAB algorithm is considered instead.
                            if (dgbyds != AST__BAD && dgbyds != 0.0) {
                                // From S to wavelength to the grism parameter.
                                Mapping tmap4 = new CmpMap(tmap3, gmap, true);

                                // C: gval = -tan( astGetGrismTheta( gmap ) ), FITS-WCS paper III
                                // eq. (76). Transforming the reference value with tmap4 gives the
                                // same value only to within rounding, because it subtracts two
                                // nearly equal angles.
                                double gval = -Math.tan(gmap.getGrismThetaValue());

                                // FITS-WCS paper III makes dS/dw unity at the reference point, so
                                // the grism parameter is dgbyds * w + gval.
                                Mapping tmap6 =
                                        new CmpMap(new ZoomMap(1, dgbyds), new ShiftMap(new double[] {gval}), true);
                                tmap6.invert();
                                axmap = FitsOtherAxes.addUnitMaps(new CmpMap(tmap4, tmap6, true), iax, nwcs);
                                ctype = withCode(origSystem, ix == 0 ? "-GRI" : "-GRA");

                                // The parameters that differ from FITS-WCS paper III's defaults.
                                storeGrismPv(store, fitsI, 0, gmap.getGrismGValue(), 0.0, 1.0);
                                storeGrismPv(store, fitsI, 1, gmap.getGrismMValue(), 0.0, 1.0);
                                storeGrismPv(store, fitsI, 2, gmap.getGrismAlphaValue(), 0.0, AST__DR2D);
                                storeGrismPv(store, fitsI, 3, gmap.getGrismNRValue(), 1.0, 1.0);
                                storeGrismPv(store, fitsI, 4, gmap.getGrismNRPValue(), 0.0, 1.0);
                                storeGrismPv(store, fitsI, 5, gmap.getGrismEpsValue(), 0.0, AST__DR2D);
                                storeGrismPv(store, fitsI, 6, gmap.getGrismThetaValue(), 0.0, AST__DR2D);
                            }
                        }
                    }
                }
            }

            // The -TAB algorithm, when TabOK is positive, its columns added to any table an earlier
            // axis made.
            int extver = fc.getTabOK();
            if (ctype == null && extver > 0) {
                FitsTable[] table = {tables.table};
                int[] icolmain = new int[1];
                int[] icolindex = new int[1];
                int[] interp = new int[1];
                Mapping tmap0 = FitsMapTab.isMapTab1D(
                        map, 1.0, null, wcsfrm, dim, iax, fitsI, table, icolmain, icolindex, interp);
                if (tmap0 != null) {
                    ctype = withCode(origSystem, "-TAB");

                    // The intermediate world coordinates are the grid coordinates of the look-up,
                    // so CRVAL is zero, the reference value being kept as AXREF.
                    // C's bad value is an item not set.
                    store.axref[fitsI] = crval != AST__BAD ? crval : null;
                    crval = 0.0;
                    axmap = FitsMapTab.storeTabAxis(
                            store, table[0], extver, tmap0, icolmain[0], icolindex[0], interp[0], iax, fitsI, nwcs);
                    tables.table = table[0];
                }
            }

            // An axis that none of these describe may still be close enough to being linear, which is decided later
            // (in MakeIntWorld), so it is described as if it were. If it is too far from being linear, the write then
            // fails.
            if (ctype == null && crval != AST__BAD) {
                ctype = origSystem;
                axmap = FitsOtherAxes.addUnitMaps(new ShiftMap(new double[] {-crval}), iax, nwcs);
            }

            if (ctype != null) {
                ret = ret != null ? new CmpMap(ret, axmap, true) : axmap;

                store.ctype[fitsI] = ctype;
                // C's bad value is an item not set.
                store.crval[fitsI] = crval != AST__BAD ? crval : null;
                store.cunit[fitsI] = linUnit;

                // A set Label is the CTYPE comment and the CNAME.
                if (specfrm.testLabel(1)) {
                    String cname = specfrm.rawLabel(1);
                    store.ctypeCom[fitsI] = cname;
                    store.cname[fitsI] = cname;
                }

                // The other keywords, from attributes that are set, differ from the defaults of
                // FITS-WCS paper III, and are good.
                if (specfrm.testObsLon() && specfrm.testObsLat() && s == ' ') {
                    double geolon = specfrm.getObsLonValue();
                    double geolat = specfrm.getObsLatValue();
                    double h = specfrm.getObsAlt();
                    if (geolat != AST__BAD && geolon != AST__BAD && h != AST__BAD) {
                        double[] xyz = Pal.gd2gc(geolon, geolat, h);
                        store.obsgeox = xyz[0];
                        store.obsgeoy = xyz[1];
                        store.obsgeoz = xyz[2];
                    }
                }
                if (specfrm.testRestFreq()) {
                    double restfreq = specfrm.restFreqValue();
                    if (restfreq != AST__BAD) {
                        if ("WAVE".equals(origSystem)
                                || "VOPT".equals(origSystem)
                                || "ZOPT".equals(origSystem)
                                || "AWAV".equals(origSystem)) {
                            store.restwav = AST__C / restfreq;
                        } else {
                            store.restfrq = restfreq;
                        }
                    }
                    if (specfrm instanceof DSBSpecFrame) {
                        double imagfreq = ((DSBSpecFrame) specfrm).imagFreqValue();
                        if (imagfreq != AST__BAD) {
                            store.imagfreq = imagfreq;
                        }
                    }
                }
                String cval = getFitsSor(specfrm.getC("StdOfRest"));
                if (cval != null) {
                    store.specsys = cval;
                }

                // The source velocity, if it is set. If the spectrum is in the rest frame of the source, the default
                // velocity of zero is also needed if there is a value for the standard of rest to which it refers.
                double vsource;
                if (specfrm.testSourceVel()
                        || (specfrm.stdOfRestValue() == SpecFrame.AST__SCSOR && specfrm.testSourceVRF())) {
                    vsource = specfrm.sourceVelValue();
                    if (vsource != AST__BAD && Math.abs(vsource) < AST__C) {
                        store.zsource = Math.sqrt((AST__C + vsource) / (AST__C - vsource)) - 1.0;
                        cval = getFitsSor(specfrm.getC("SourceVRF"));
                        if (cval != null) {
                            store.ssyssrc = cval;
                        }
                    }
                } else {
                    vsource = AST__BAD;
                }

                // VELOSYS: the source velocity is made zero in the standard of rest (unless that
                // is the source's), and is then given in the topocentric rest frame, which is the
                // velocity of the standard of rest; the source velocity is set back if it was set.
                int sourcevrf;
                if (specfrm.stdOfRestValue() != SpecFrame.AST__SCSOR) {
                    sourcevrf = specfrm.sourceVrfValue();
                    specfrm.setSourceVrfValue(specfrm.stdOfRestValue());
                    specfrm.setSourceVelValue(0.0);
                } else {
                    vsource = AST__BAD;
                    sourcevrf = SpecFrame.AST__BADSOR;
                }
                specfrm.setSourceVrfValue(SpecFrame.AST__TPSOR);
                double velosys = specfrm.sourceVelValue();
                if (velosys != AST__BAD) {
                    store.velosys = velosys;
                }
                if (vsource != AST__BAD) {
                    specfrm.setSourceVrfValue(sourcevrf);
                    specfrm.setSourceVelValue(vsource);
                }

                axisDone[iax] = true;
            }
        }

        return ret != null ? ret.simplify() : new UnitMap(nwcs);
    }

    /**
     * Sets PVi_m of the zero-based FITS axis {@code fitsI} to {@code value * scale}, unless {@code
     * value} is {@code dflt}, FITS-WCS paper III's default for the grism parameter, as C's {@code
     * SpectralAxes} does.
     */
    private static void storeGrismPv(FitsStore store, int fitsI, int m, double value, double dflt, double scale) {
        if (value != dflt) {
            store.setPv(fitsI, m, value * scale);
        }
    }

    /**
     * C's {@code ExtractGrismMap} (fitschan.c): the GrismMap, not inverted, that produces output
     * {@code iax} (zero-based) of {@code map} directly, its output not changed by any Mapping
     * after it; or null if there is none. A GrismMap is found in {@code map} itself or, within a
     * CmpMap, in the second component of a series CmpMap or the component of a parallel CmpMap
     * producing the output, each component set for the duration to the Invert value it had when
     * the CmpMap was made, as C sets it, and set back to the value it had afterwards. The GrismMap
     * is shared, not copied, as C clones it.
     *
     * @param newMap receives the Mapping {@code map} is with the GrismMap replaced by a UnitMap,
     *     sharing its other parts, or null if there is no GrismMap
     */
    static GrismMap extractGrismMap(Mapping map, int iax, Mapping[] newMap) {
        GrismMap ret = null;
        newMap[0] = null;
        if (map instanceof GrismMap) {
            if (!map.getInvert()) {
                ret = (GrismMap) map.copy();
                newMap[0] = new UnitMap(1);
            }
        } else if (map instanceof CmpMap) {
            boolean[] series = new boolean[1];
            boolean[] inverts = new boolean[2];
            Mapping[] parts = map.decompose(series, inverts);
            Mapping mapa = parts[0];
            Mapping mapb = parts[1];
            boolean oldInva = mapa.getInvert();
            boolean oldInvb = mapb.getInvert();
            mapa.setInvert(inverts[0]);
            mapb.setInvert(inverts[1]);
            try {
                Mapping[] newMapa = {null};
                Mapping[] newMapb = {null};
                if (series[0]) {
                    ret = extractGrismMap(mapb, iax, newMapb);
                    newMapa[0] = mapa;
                } else {
                    int na = mapa.getNout();
                    if (iax < na) {
                        ret = extractGrismMap(mapa, iax, newMapa);
                        newMapb[0] = mapb;
                    } else {
                        ret = extractGrismMap(mapb, iax - na, newMapb);
                        newMapa[0] = mapa;
                    }
                }
                if (ret != null) {
                    newMap[0] = new CmpMap(newMapa[0], newMapb[0], series[0]);
                }
            } finally {
                mapa.setInvert(oldInva);
                mapb.setInvert(oldInvb);
            }
        }
        return ret;
    }

    /**
     * The CTYPE C makes for an algorithm: {@code code} in place of everything from the fifth
     * character of the System {@code system} on, as C's {@code strcpy( ctype + 4, code )} does
     * (every spectral System has four characters).
     */
    private static String withCode(String system, String code) {
        return system.substring(0, Math.min(4, system.length())) + code;
    }

    /**
     * The letter FITS-WCS uses for the one of the systems {@code X_SYS} to which {@code system} is linearly
     * related.
     */
    private static char basicSystem(String system) {
        // MODERN-JAVA(14): switch expression
        switch (system) {
            case "FREQ":
            case "ENER":
            case "WAVN":
            case "VRAD":
                return 'F';
            case "WAVE":
            case "VOPT":
            case "ZOPT":
                return 'W';
            case "AWAV":
                return 'A';
            default:
                return 'V';
        }
    }

    /**
     * The reference value of a spectral axis of unknown length: {@code lbndS}, the lowest value found within the
     * number of pixels that was assumed, which is at the pixel position {@code xl}. It should be at one of the
     * corners of the pixel grid. If the value at the nearest corner is not as low, the spectral value may become
     * infinite within the grid (for instance, a wavelength does so if the frequency changes sign), and the value at
     * the first pixel is used instead. The significance of the difference is judged by the change in value between
     * these two corners, since the bounds themselves are then meaningless.
     */
    private static double lowestValue(Mapping map, int iax, double[] lbndP, double[] ubndP, double lbndS, double[] xl) {
        int npix = lbndP.length;
        double[][] ptr1 = new double[npix][2];
        for (int ipix = 0; ipix < npix; ipix++) {
            ptr1[ipix][0] = xl[ipix] < 0.5 * (lbndP[ipix] + ubndP[ipix]) ? lbndP[ipix] : ubndP[ipix];
            ptr1[ipix][1] = lbndP[ipix];
        }
        double[] value = map.transform(ptr1, 2, true)[iax];
        double corner = value[0];
        double first = value[1];
        if (first != AST__BAD && (corner == AST__BAD || corner - lbndS > 0.01 * Math.abs(corner - first))) {
            return first;
        }
        return lbndS;
    }

    /**
     * C's {@code GetFitsSor}: the FITS SPECSYS value of the SpecFrame standard of rest {@code
     * string}, or null if FITS has none.
     */
    static String getFitsSor(String string) {
        // MODERN-JAVA(21): switch expression
        switch (string) {
            case "Topocentric":
                return "TOPOCENT";
            case "Geocentric":
                return "GEOCENTR";
            case "Barycentric":
                return "BARYCENT";
            case "Heliocentric":
                return "HELIOCEN";
            case "LSRK":
                return "LSRK";
            case "LSRD":
                return "LSRD";
            case "Galactic":
                return "GALACTOC";
            case "Local_group":
                return "LOCALGRP";
            case "Source":
                return "SOURCE";
            default:
                // C's GetFitsSor returns NULL for any other string.
                return null;
        }
    }
}
