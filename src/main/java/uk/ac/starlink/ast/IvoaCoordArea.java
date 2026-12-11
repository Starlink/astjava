package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.List;

/**
 * The reader of an STC-X {@code AstroCoordArea} element (Rust {@code
 * channel/xmlchan/ivoa/coord_area.rs}): the Region of the intervals it gives on the sky, time,
 * spectral and redshift axes of a Frame, combined into one Region of all the axes.
 *
 * <p>Each kind of interval is read in the component of the Frame for its axes. A Region of every
 * combination of one interval of each kind, the sky interval extruded along the others, is made,
 * and their union, simplified and mapped into the Frame, is the result. A single sky position, a
 * single time and a single spectral value given by the intervals are the reference position, Epoch
 * and rest frequency of the Regions and of the Frame's components where they have none.
 */
// C: xmlchan.c AstroCoordAreaReader (:562-1275).
//
// C's component Frames are pointers into frm, which the readers and the reference settings change
// in place; here they are the primary Frames of frm, which are its own components. C changes the
// TimeOrigin of the Frames of the time uncertainty uncs[1] in place, and the Regions held in the
// KeyMaps ancs in place; Java's KeyMap gives the Regions it holds, not copies, so the same happens
// here.
//
// C gives the reference position, Epoch and rest frequency to the Regions as text settings through
// astRegSetAttrib, and the rest frequency to the redshift Frame through the protected astSetAttrib;
// Java's Region.regSetAttrib and Frame.setAttrib take the same settings, split at the '=' as C's
// SetAttrib functions read them.
final class IvoaCoordArea {

    /** The keys of the ancillary Regions an STC location keeps in each of its KeyMaps. */
    // C: xmlchan.c:680-684, key.
    private static final String[] ANCILLARY_KEYS = {
        Stc.AST__STCERROR, Stc.AST__STCRES, Stc.AST__STCSIZE, Stc.AST__STCPIXSZ, Stc.AST__STCVALUE
    };

    /** The precision the reference settings format values with. */
    // C: AST__DBL_DIG, which is DBL_DECIMAL_DIG.
    private static final int DBL_DIG = 17;

    /** The size of C's buffer for the Epoch and rest frequency settings. */
    // C: char buff[ AST__DBL_WIDTH + 30 ], AST__DBL_WIDTH being AST__DBL_DIG + 6.
    private static final int BUFF_LEN = DBL_DIG + 6 + 30;

    private IvoaCoordArea() {}

    /**
     * {@code value} formatted with 17 significant digits, as C's {@code %.*g} with AST__DBL_DIG
     * formats it.
     *
     * @param value the value
     * @return the text
     */
    static String fmtG(double value) {
        return CFormat.format("%." + DBL_DIG + "g", value);
    }

    /**
     * The Region of the {@code AstroCoordArea} element {@code elem} in {@code frm}, or a NullRegion
     * in {@code frm} when there is no element.
     *
     * <p>The axes of {@code frm} are told apart by the Domain of their primary Frames: {@code SKY},
     * {@code TIME}, {@code SPECTRUM} and {@code REDSHIFT}. {@code uncs} holds the uncertainty Regions
     * of the four kinds of interval in that order, null for none, each given to every interval of its
     * kind; {@code ancs} holds the KeyMaps of ancillary Regions whose reference position, Epoch and
     * rest frequency are set with those of the intervals. The components of {@code frm} take the
     * reference position, Epoch and rest frequency where they have none. The Region takes the Ident
     * and Title of {@code frm} on its Frame, and the element's {@code ID} as its own Ident.
     *
     * @param chan the XmlChan reading
     * @param elem the element, or null for none
     * @param frm the Frame of the Region
     * @param uncs the uncertainties of the sky, time, spectral and redshift intervals
     * @param ancs the KeyMaps of ancillary Regions
     * @return the Region
     * @throws AstException with status {@code AST__BADIN} for a Frame of more than one component of
     *     a kind or of an unsupported Domain, {@code AST__OBJIN} for intervals of a kind {@code frm}
     *     has no component for and for an element of no intervals, {@code AST__INTER}
     *     when the Regions cannot be converted to {@code frm}, and the errors of the interval readers
     *     and of combining the Regions
     */
    // C: xmlchan.c AstroCoordAreaReader (:562-1275).
    static Region astroCoordAreaReader(XmlChan chan, XmlElement elem, Frame frm, Region[] uncs, KeyMap[] ancs) {
        if (elem == null) {
            return new NullRegion(frm, null);
        }

        // C: :702-749.
        Frame spaceFrame = null;
        TimeFrame timeFrame = null;
        Frame specFrame = null;
        Frame redFrame = null;
        int nax = frm.getNaxes();
        int[] paxis = new int[1];
        for (int i = 1; i <= nax; i++) {
            Frame pfrm = frm.primaryFrame(i, paxis);
            String dom = pfrm.getDomain();
            if ("SKY".equals(dom)) {
                if (spaceFrame == null) {
                    spaceFrame = pfrm;
                } else if (!isSameObject(pfrm, spaceFrame)) {
                    throw chan.fail(elem, "contains more than 2 spatial axes");
                }
            } else if ("TIME".equals(dom)) {
                if (timeFrame == null) {
                    if (pfrm instanceof TimeFrame) {
                        timeFrame = (TimeFrame) pfrm;
                    } else {
                        throw wrongClass(pfrm, "TimeFrame");
                    }
                } else {
                    throw chan.fail(elem, "contains more than 1 time axis");
                }
            } else if ("SPECTRUM".equals(dom)) {
                if (specFrame == null) {
                    specFrame = pfrm;
                } else {
                    throw chan.fail(elem, "contains more than 1 spectral axis");
                }
            } else if ("REDSHIFT".equals(dom)) {
                if (redFrame == null) {
                    redFrame = pfrm;
                } else {
                    throw chan.fail(elem, "contains more than 1 redshift axis");
                }
            } else {
                throw chan.fail(elem, "contains axes for an unsupported domain");
            }
        }

        // C: :752-764.
        String[] names = {"Sphere|PositionInterval|Region", "TimeInterval", "SpectralInterval", "RedshiftInterval"};
        int[] max = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        IvoaScan scan = IvoaReader.scanIvoaElement(chan, elem, names, new int[4], max);

        // The spatial Regions, and the one position they cover, if they cover only one.
        // C: :770-815.
        double[] spaceVal = {AstObject.AST__BAD, AstObject.AST__BAD};
        List<Region> spaceList = new ArrayList<>();
        for (XmlElement el : scan.get(0)) {
            Frame sframe = component(spaceFrame, "spatial");
            Region reg;
            switch (el.name) {
                case "Sphere":
                    reg = IvoaRegions.sphereReader(chan, el, sframe);
                    break;
                case "PositionInterval":
                    reg = IvoaRegions.positionIntervalReader(chan, el, sframe);
                    break;
                case "Region":
                    reg = IvoaRegions.stcRegionReader(chan, el, sframe);
                    break;
                default:
                    throw Ast.err(
                            AstException.AST__INTER,
                            "AstroCoordAreaReader(XmlChan): SpatialInterval type " + el.name
                                    + " not yet supported (AST internal programming error).");
            }
            if (uncs[0] != null) {
                reg.setUnc(uncs[0]);
            }
            spaceList.add(reg);
        }
        if (spaceList.size() == 1 && spaceList.get(0).getBounded()) {
            double[][] bounds = spaceList.get(0).getRegionBounds();
            double[] lbnd = bounds[0];
            double[] ubnd = bounds[1];
            if (MappingHelpers.astEqual(lbnd[0], ubnd[0]) && MappingHelpers.astEqual(lbnd[1], ubnd[1])) {
                spaceVal[0] = 0.5 * (lbnd[0] + ubnd[0]);
                spaceVal[1] = 0.5 * (lbnd[1] + ubnd[1]);
            }
        }

        // The time Regions, and the mid-point, or the one limit, of the first.
        // C: :818-897.
        double timeVal = AstObject.AST__BAD;
        List<Region> timeList = new ArrayList<>();
        for (XmlElement el : scan.get(1)) {
            TimeFrame tframe = (TimeFrame) component(timeFrame, "time");
            Region reg = IvoaRegions.timeIntervalReader(chan, el, tframe);
            if (uncs[1] != null) {
                if (tframe.testTimeOrigin()) {
                    // The TimeOrigin of the time Frame is given to the base and current Frames of
                    // the uncertainty, without remapping it.
                    FrameSet uncfs = uncs[1].getRegFS();
                    for (int ifrm : new int[] {FrameSet.AST__BASE, FrameSet.AST__CURRENT}) {
                        Frame fr = uncfs.getFrame(ifrm);
                        FrameSet fs = tframe.convert(fr, "TIME");
                        if (fs == null) {
                            throw Ast.err(
                                    AstException.AST__INTER,
                                    "AstroCoordAreaReader(XmlChan): Cannot convert time origin to required system "
                                            + "(internal AST programming error).");
                        }
                        double torig2 = fs.tran1(1, new double[] {0.0}, true)[0];
                        fr.setD("TimeOrigin", torig2);
                    }
                }
                reg.setUnc(uncs[1]);
            }
            timeList.add(reg);
        }
        if (!timeList.isEmpty()) {
            double[][] bounds = timeList.get(0).getRegionBounds();
            double lbnd = bounds[0][0];
            double ubnd = bounds[1][0];
            if (Math.abs(lbnd) != Double.MAX_VALUE && lbnd != AstObject.AST__BAD) {
                if (Math.abs(ubnd) != Double.MAX_VALUE && ubnd != AstObject.AST__BAD) {
                    timeVal = 0.5 * (lbnd + ubnd);
                } else {
                    timeVal = lbnd;
                }
            } else if (Math.abs(ubnd) != Double.MAX_VALUE && ubnd != AstObject.AST__BAD) {
                timeVal = ubnd;
            }
        }

        // The spectral Regions, and the one value they cover, if they cover only one.
        // C: :900-924.
        double specVal = AstObject.AST__BAD;
        List<Region> specList = new ArrayList<>();
        for (XmlElement el : scan.get(2)) {
            Region reg = IvoaRegions.spectralIntervalReader(chan, el, specComponent(specFrame, "spectral"));
            if (uncs[2] != null) {
                reg.setUnc(uncs[2]);
            }
            specList.add(reg);
        }
        if (specList.size() == 1 && specList.get(0).getBounded()) {
            double[][] bounds = specList.get(0).getRegionBounds();
            if (MappingHelpers.astEqual(bounds[0][0], bounds[1][0])) {
                specVal = 0.5 * (bounds[0][0] + bounds[1][0]);
            }
        }

        // The redshift Regions.
        // C: :927-937.
        List<Region> redList = new ArrayList<>();
        for (XmlElement el : scan.get(3)) {
            Region reg = IvoaRegions.redshiftIntervalReader(chan, el, specComponent(redFrame, "redshift"));
            if (uncs[3] != null) {
                reg.setUnc(uncs[3]);
            }
            redList.add(reg);
        }

        if (spaceVal[0] != AstObject.AST__BAD && spaceVal[1] != AstObject.AST__BAD) {
            setRefPos(spaceFrame, spaceVal, specFrame, specList, redFrame, redList, ancs);
        }

        // A typical time, as an MJD, is the Epoch of every Frame and Region that has none.
        // C: :1028-1072.
        if (timeVal != AstObject.AST__BAD) {
            Frame fr = timeList.get(0).regFrame();
            if (fr instanceof TimeFrame) {
                timeVal = IvoaCoords.makeMjd((TimeFrame) fr, timeVal);
            } else {
                throw wrongClass(fr, "TimeFrame");
            }
            String buff = epochSetting(timeVal);
            setEpoch(spaceFrame, spaceList, buff, timeVal);
            setEpoch(specFrame, specList, buff, timeVal);
            setEpoch(redFrame, redList, buff, timeVal);
            forEachAncillary(ancs, buff);
        }

        // A single spectral value, with its units, is the rest frequency of the redshift Frame and
        // Regions that have none, and of the ancillary Regions.
        // C: :1077-1099.
        if (specVal != AstObject.AST__BAD && !redList.isEmpty()) {
            String text = specComponent(specFrame, "spectral").getUnit(1);
            String buff = IvoaReader.cBuffer("restfreq= " + fmtG(specVal) + " " + text, BUFF_LEN);
            if (redFrame == null || !specComponent(redFrame, "redshift").testRestFreq()) {
                for (Region reg : redList) {
                    regSetAttrib(reg, buff);
                }
                if (redFrame != null) {
                    setAttrib(redFrame, buff);
                }
            }
            forEachAncillary(ancs, buff);
        }

        Region sum = union(spaceList, timeList, specList, redList);

        // The axes of the union, in their order and units, are mapped into those of frm. C's
        // astMapRegion here is the protected one, which does not simplify.
        // C: :1189-1216.
        Mapping simplified = sum.simplify();
        if (!(simplified instanceof Region)) {
            throw Ast.err(
                    AstException.AST__INTER,
                    "AstroCoordAreaReader(XmlChan): Simplifying a Region did not give a Region "
                            + "(internal AST programming error).");
        }
        sum = (Region) simplified;
        FrameSet fs = sum.convert(frm, "");
        if (fs == null) {
            throw Ast.err(
                    AstException.AST__INTER,
                    "AstroCoordAreaReader(XmlChan): Cannot convert from supplied Frame to internal Frame (AST "
                            + "internal programming error).");
        }
        Mapping map = fs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
        Region result = map instanceof UnitMap ? sum : sum.mapRegionInto(map, frm);

        // The Ident and Title of frm go to the Frame of the Region, and the Epoch to both its
        // Frames.
        // C: :1220-1228.
        Frame cfrm = result.regFrame();
        if (frm.test("Ident")) {
            cfrm.setIdent(frm.rawIdent());
        }
        if (frm.testTitle()) {
            cfrm.setTitle(frm.rawTitle());
        }
        if (timeVal != AstObject.AST__BAD) {
            regSetAttrib(result, epochSetting(timeVal));
        }

        // C: :1264-1265.
        String id = elem.attribute("ID");
        if (id != null) {
            result.setIdent(id);
        }
        return result;
    }

    /**
     * Gives the one sky position {@code spaceVal}, in the sky Frame {@code spaceFrame}, converted to
     * FK5 J2000, to the spectral and redshift Frames and Regions that have none, and to the
     * ancillary Regions.
     */
    // C: xmlchan.c:950-1022. The settings are made to both Frames of a Region through
    // astRegSetAttrib, so that it is not remapped; the Frames get the values themselves.
    //
    // C formats the values with astFormat( fs, raref, 0 ) and astFormat( fs, decref, 1 )
    // (xmlchan.c:964 and :969), the axis and value arguments swapped, so it formats the value 0.0 on
    // the axis (int) raref (from 0) and 1.0 on the axis (int) decref, failing with AST__AXIIN for an
    // RA of 2 rad or more or a Dec of -1 rad or less and otherwise giving the Regions a wrong
    // position. This follows the Rust port's correction, formatting the RA on axis 1 and the Dec on
    // axis 2, as C evidently means (its c-library-quirks.md, "STC-X AstroCoordAreaReader formats the
    // reference position with the value and axis of astFormat swapped");
    // src/test/resources/probes/stcx_refpos_probe.out records what C does.
    private static void setRefPos(
            Frame spaceFrame,
            double[] spaceVal,
            Frame specFrame,
            List<Region> specList,
            Frame redFrame,
            List<Region> redList,
            KeyMap[] ancs) {
        Frame fr = (Frame) spaceFrame.copy();
        fr.clear("Format(1),Format(2),Digits(1),Digits(2)");
        fr.set("digits=" + DBL_DIG + ",system=FK5,equinox=J2000");
        FrameSet fs = spaceFrame.convert(fr, "");
        if (fs == null) {
            throw Ast.err(
                    AstException.AST__INTER,
                    "AstroCoordAreaReader(XmlChan): Cannot convert spatial position to FK5 J2000");
        }
        double[][] out = fs.tran2(1, new double[] {spaceVal[0]}, new double[] {spaceVal[1]}, true);
        double raref = out[0][0];
        double decref = out[1][0];

        String raset = "refra=" + fs.format(1, raref);
        String decset = "refdec=" + fs.format(2, decref);

        if (specFrame == null
                || !specComponent(specFrame, "spectral").testRefRA()
                || !specComponent(specFrame, "spectral").testRefDec()) {
            for (Region reg : specList) {
                regSetAttrib(reg, raset);
                regSetAttrib(reg, decset);
            }
            if (specFrame != null) {
                specComponent(specFrame, "spectral").setRefRaValue(raref);
                specComponent(specFrame, "spectral").setRefDecValue(decref);
            }
        }
        if (redFrame == null
                || !specComponent(redFrame, "redshift").testRefRA()
                || !specComponent(redFrame, "redshift").testRefDec()) {
            for (Region reg : redList) {
                regSetAttrib(reg, raset);
                regSetAttrib(reg, decset);
            }
            if (redFrame != null) {
                specComponent(redFrame, "redshift").setRefRaValue(raref);
                specComponent(redFrame, "redshift").setRefDecValue(decref);
            }
        }
        forEachAncillary(ancs, raset, decset);
    }

    /** C's Epoch setting of the MJD {@code mjd}. */
    // C: xmlchan.c:1039 and :1226, sprintf( buff, "epoch= MJD %.*g", AST__DBL_DIG, time_val ).
    private static String epochSetting(double mjd) {
        return IvoaReader.cBuffer("epoch= MJD " + fmtG(mjd), BUFF_LEN);
    }

    /**
     * Gives the Epoch setting {@code buff} to the Regions of {@code list}, and the MJD {@code mjd} to
     * {@code frame}, when {@code frame} is null or has no Epoch.
     */
    // C: xmlchan.c:1041-1046, one of its three blocks (:1041-1060).
    private static void setEpoch(Frame frame, List<Region> list, String buff, double mjd) {
        if (frame == null || !frame.testEpoch()) {
            for (Region reg : list) {
                regSetAttrib(reg, buff);
            }
            if (frame != null) {
                frame.setEpochMjd(mjd);
            }
        }
    }

    /**
     * The union of a Region for every combination of one interval of each kind: the spatial Region
     * (which need not be an Interval) extruded along the time, spectral and redshift Intervals in
     * turn.
     *
     * @throws AstException with status {@code AST__OBJIN} when there are no intervals
     */
    // C: xmlchan.c:1104-1186. With no intervals C passes a null union to astSimplify, which fails
    // with AST__OBJIN; the message here is the Rust port's (its c-library-quirks.md, "STC-X
    // AstroCoordAreaReader passes NULL on for intervals the Frame has no axes for, or for no
    // intervals").
    private static Region union(
            List<Region> spaceList, List<Region> timeList, List<Region> specList, List<Region> redList) {
        int nspace = spaceList.size();
        int ntime = timeList.size();
        int nspec = specList.size();
        int nred = redList.size();
        Region sum = null;
        int ispace = 0;
        int itime = 0;
        int ispec = 0;
        int ired = 0;
        while (true) {
            Region reg = ispace < nspace ? spaceList.get(ispace) : null;
            reg = extrude(reg, itime < ntime ? timeList.get(itime) : null);
            reg = extrude(reg, ispec < nspec ? specList.get(ispec) : null);
            reg = extrude(reg, ired < nred ? redList.get(ired) : null);
            if (reg != null) {
                sum = sum == null ? reg : new CmpRegion(sum, reg, CmpRegion.AST__OR);
            }
            if (++ired >= nred) {
                ired = 0;
                if (++ispec >= nspec) {
                    ispec = 0;
                    if (++itime >= ntime) {
                        itime = 0;
                        if (++ispace >= nspace) {
                            break;
                        }
                    }
                }
            }
        }
        if (sum == null) {
            throw Ast.err(
                    AstException.AST__OBJIN,
                    "AstroCoordAreaReader(XmlChan): The element gives no intervals to combine (internal AST "
                            + "programming error).");
        }
        return sum;
    }

    /** Whether {@code a} and {@code b} are the same Object, not merely equal ones. */
    // C: pfrm != space_frame, a comparison of pointers, true when both sky axes are those of the one
    // component Frame.
    @SuppressWarnings({"ReferenceEquality", "PMD.CompareObjectsWithEquals"})
    private static boolean isSameObject(Frame a, Frame b) {
        return a == b;
    }

    /** {@code reg} extruded along {@code along}: a Prism of them, or whichever is not null. */
    // C: xmlchan.c:1128-1158, astPrism or astClone.
    private static Region extrude(Region reg, Region along) {
        if (along == null) {
            return reg;
        }
        return reg == null ? along : new Prism(reg, along);
    }

    /**
     * The component Frame of the axes of a {@code what} kind of interval.
     *
     * @throws AstException with status {@code AST__OBJIN} when there is none
     */
    // C: the space_frame, time_frame, spec_frame and red_frame pointers, which are NULL when frm has
    // no such component and which the readers then fail on with AST__OBJIN; the message is the Rust
    // port's (its c-library-quirks.md, "STC-X AstroCoordAreaReader passes NULL on for intervals the
    // Frame has no axes for, or for no intervals").
    private static Frame component(Frame frame, String what) {
        if (frame == null) {
            throw Ast.err(
                    AstException.AST__OBJIN,
                    "AstroCoordAreaReader(XmlChan): The supplied Frame has no " + what + " axes for the " + what
                            + " intervals (internal AST programming error).");
        }
        return frame;
    }

    /**
     * {@link #component} for a spectral or redshift axis, which is a SpecFrame.
     *
     * @throws AstException as {@link #component}, and with status {@code AST__INTER} when the
     *     component is not a SpecFrame
     */
    // C: the spec_frame and red_frame pointers, which C casts to AstSpecFrame.
    private static SpecFrame specComponent(Frame frame, String what) {
        Frame comp = component(frame, what);
        if (comp instanceof SpecFrame) {
            return (SpecFrame) comp;
        } else {
            throw wrongClass(comp, "SpecFrame");
        }
    }

    /** The internal error of a Frame {@code frame} where one of class {@code expected} is needed. */
    // C: xmlchan.c:723-725 and :1033-1035.
    private static AstException wrongClass(Frame frame, String expected) {
        return Ast.err(
                AstException.AST__INTER,
                "AstroCoordAreaReader(XmlChan): " + frame.astClass() + " supplied where " + expected
                        + " expected (internal AST programming error).");
    }

    /** Gives each setting of {@code settings} to each ancillary Region of each KeyMap of {@code ancs}. */
    // C: the loops over ancs and key, xmlchan.c:1003-1012, :1062-1070 and :1090-1098. C casts the
    // object to a Region without a test.
    private static void forEachAncillary(KeyMap[] ancs, String... settings) {
        AstObject[] out = new AstObject[1];
        for (KeyMap keyMap : ancs) {
            for (String key : ANCILLARY_KEYS) {
                if (keyMap.mapGet0A(key, out)) {
                    if (out[0] instanceof Region) {
                        for (String setting : settings) {
                            regSetAttrib((Region) out[0], setting);
                        }
                    } else {
                        throw Ast.err(
                                AstException.AST__INTER,
                                "AstroCoordAreaReader(XmlChan): The ancillary " + key + " is a "
                                        + (out[0] == null ? "null Object" : out[0].astClass())
                                        + ", not a Region (internal AST programming error).");
                    }
                }
            }
        }
    }

    /**
     * Applies the setting {@code setting}, {@code name=value} with the name in lower case, to both
     * Frames of {@code region} without remapping it (C's {@code astRegSetAttrib}).
     */
    // C: region.c RegSetAttrib, which lowercases the name and keeps the value as it is; the settings
    // here are made with lower-case names.
    static void regSetAttrib(Region region, String setting) {
        int eq = setting.indexOf('=');
        region.regSetAttrib(setting.substring(0, eq), setting.substring(eq + 1));
    }

    /**
     * Applies the setting {@code setting}, {@code name=value} with the name in lower case, to {@code
     * frame} (C's protected {@code astSetAttrib}).
     */
    static void setAttrib(Frame frame, String setting) {
        int eq = setting.indexOf('=');
        frame.setAttrib(setting.substring(0, eq), setting.substring(eq + 1));
    }
}
