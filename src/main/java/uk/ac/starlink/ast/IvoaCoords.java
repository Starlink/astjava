package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The readers of an STC-X {@code AstroCoords} element and of the coordinate values it holds (Rust
 * {@code channel/xmlchan/ivoa/coords.rs}): a {@code Position2D} (or {@code Position3D}), {@code
 * Time}, {@code Spectral} and {@code Redshift} element, each giving the uncertainty of its axes and
 * ancillary Regions (its value, error, resolution, size and pixel size); an {@code AstronTime}
 * element (a {@code StartTime}, {@code StopTime} or time value) read into a TimeFrame; a time
 * converted to the Modified Julian Date of an Epoch; and the {@code PosAngle} of an ellipse.
 *
 * <p>The ancillary Regions of an {@code AstroCoords} element are combined into Regions of all the
 * axes of the coordinate system, one under each of the keys of an Stc's ancillary KeyMaps, and are
 * later moved to the centre of the location's Region ({@link #reCentreAnc}).
 */
// C: xmlchan.c. AstroCoordsReader (:1276-1768), AstronTimeReader (:1923-2248), Error2PAReader
// (:3902-3983), MakeMJD (:5444-5515), MakePos2D (:5516-5664), PosAngleReader (:6450-6541),
// Position2DReader (:6542-6935), ReCentreAnc (:7870-8100), RedshiftReader (:8394-8700),
// SpectralReader (:9801-10121) and TimeReader (:11303-11633).
//
// C's component Frames are pointers into the Frame it is given, which the readers change in place;
// here they are the primary Frames of that Frame, which are its own components. C's out-parameters
// are arrays of one element (two for a position). C stores the uncertainty Region a reader returns
// in its ancillary KeyMap as well, the one object in both, and so does the port.
//
// A reader's Report( FAILURE ) is a throw of chan.fail(..): C goes on with the status set, and every
// later call is then a no-op, so the first failure is the one reported either way.
final class IvoaCoords {

    /** Degrees to radians, as C's {@code AST__DD2R} gives it. */
    private static final double AST__DD2R = 0.017453292519943295;

    /** C's {@code AST__DPIBY2}. */
    private static final double AST__DPIBY2 = 1.5707963267948966;

    /** The size of the buffers C formats its report messages into. */
    private static final int BUFF_LEN = 200;

    /** The size of the buffer of AstroCoordsReader's warning of an unused position. */
    // C: xmlchan.c:1354, char buff[100].
    private static final int POS_BUFF_LEN = 100;

    /** The size of ReCentreAnc's buffers for the System and TimeOrigin settings. */
    // C: xmlchan.c:7922-7925, char orgset[ 80 ] and sysset[ 80 ].
    private static final int SET_BUFF_LEN = 80;

    /** The keys of the ancillary Regions an STC location keeps in each of its KeyMaps. */
    // C: xmlchan.c:1372-1376 and :7939-7943, key.
    private static final String[] ANCILLARY_KEYS = {
        Stc.AST__STCERROR, Stc.AST__STCRES, Stc.AST__STCSIZE, Stc.AST__STCPIXSZ, Stc.AST__STCVALUE
    };

    /** The names of the error-like items of a coordinate element, in the order C reads them. */
    private static final String[] ITEM_NAMES = {"Error", "Resolution", "Size", "PixSize"};

    /** The ancillary keys of {@link #ITEM_NAMES}. */
    private static final String[] ITEM_KEYS = {Stc.AST__STCERROR, Stc.AST__STCRES, Stc.AST__STCSIZE, Stc.AST__STCPIXSZ};

    /** The scan indices of {@link #ITEM_NAMES} in the readers of coordinate elements. */
    private static final int[] ITEM_SCAN = {1, 3, 4, 5};

    /** The least number of each of the six elements of a coordinate element: a Name, and the rest optional. */
    private static final int[] COORD_MIN = {1, 0, 0, 0, 0, 0};

    /** The greatest number of each of the six elements of a coordinate element. */
    private static final int[] COORD_MAX = {1, 2, 1, 2, 2, 2};

    /** The bad value. */
    private static final double AST__BAD = AstObject.AST__BAD;

    private IvoaCoords() {}

    /**
     * The time an {@code AstronTime} element (a {@code StartTime} or {@code StopTime}) gives, in the
     * system, units and time scale of {@code frm}.
     *
     * <p>The element holds a {@code JDTime}, {@code MJDTime} or {@code ISOTime} element, and may hold
     * a {@code TimeOffset} (in the units of its {@code unit} attribute, days by default) and a {@code
     * TimeScale} (or {@code Timescale}) element. The time read is the TimeOrigin of a copy of {@code
     * frm} in the system the element uses, and the result is the offset converted into {@code frm}.
     * Where {@code frm} has no TimeScale, System, TimeOrigin or Unit set, it takes the element's.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param frm the TimeFrame the time is wanted in, which takes what the element gives that it lacks
     * @return the time
     * @throws AstException with status {@code AST__BADIN}, through {@link XmlChan#fail}, for an ISO
     *     time that cannot be read and for times that cannot be converted into {@code frm}, and the
     *     errors of the element and time scale readers
     */
    // C: xmlchan.c AstronTimeReader (:1923-2248). The two failure messages are formatted into
    // 200-byte buffers. C sets the TimeOrigin with the public astSetD( cfrm, "TimeOrigin", val ), a
    // value in the current Unit, formatted with AST__DBL_DIG (17) digits, so the text reads back to
    // the same value.
    static double astronTimeReader(XmlChan chan, XmlElement elem, TimeFrame frm) {
        double val = AST__BAD;
        String[] names = {"JDTime|MJDTime|ISOTime", "TimeOffset", "TimeScale|Timescale"};
        IvoaScan scan = IvoaReader.scanIvoaElement(chan, elem, names, new int[] {1, 0, 0}, new int[] {1, 1, 1});

        TimeFrame cfrm = (TimeFrame) frm.copy();
        if (scan.count(2) > 0) {
            String ts = IvoaFrames.timeScaleReader(chan, scan.get(2).get(0));
            cfrm.setTimeScale(ts);
            if (!frm.testTimeScale()) {
                frm.setTimeScale(ts);
            }
        }

        XmlElement timeElem = scan.get(0).get(0);
        String timeType = timeElem.name;
        if ("JDTime".equals(timeType)) {
            val = IvoaReader.elemValueD(chan, timeElem, 2400000.5);
            cfrm.setSystem("JD");
            if (!frm.testSystem()) {
                frm.setSystem("JD");
            }
        } else if ("ISOTime".equals(timeType)) {
            cfrm.setSystem("MJD");
            if (!frm.testSystem()) {
                frm.setSystem("MJD");
            }
            String iso = timeElem.text();
            cfrm.clearTimeOrigin();
            if (iso != null) {
                double[] value = {val};
                int nc = cfrm.unformat(1, iso, value);
                val = value[0];
                if (nc != iso.length()) {
                    throw chan.fail(
                            elem, IvoaReader.cBuffer("contains unsupported ISO time format \"" + iso + "\"", BUFF_LEN));
                }
            }
        } else {
            val = IvoaReader.elemValueD(chan, timeElem, 2400000.5);
            cfrm.setSystem("MJD");
            if (!frm.testSystem()) {
                frm.setSystem("MJD");
            }
        }

        cfrm.setD("TimeOrigin", val);

        if (!frm.testTimeOrigin()) {
            FrameSet fs = cfrm.convert(frm, "");
            if (fs == null) {
                throw inconsistentTimescale(chan, elem, cfrm);
            }
            double fval = fs.tran1(1, new double[] {0.0}, true)[0];
            frm.setD("TimeOrigin", fval);
        }

        double offset;
        if (scan.count(1) > 0) {
            XmlElement offsetElem = scan.get(1).get(0);
            offset = IvoaReader.elemValueD(chan, offsetElem, 0.0);
            String unit = offsetElem.attribute("unit");
            if (unit == null) {
                unit = "d";
            }
            cfrm.setUnit(1, unit);
            if (!frm.testUnit(1)) {
                frm.setUnit(1, unit);
            }
        } else {
            offset = 0.0;
        }

        FrameSet fs = cfrm.convert(frm, "");
        if (fs == null) {
            throw inconsistentTimescale(chan, elem, cfrm);
        }
        return fs.tran1(1, new double[] {offset}, true)[0];
    }

    /** C's FAILURE report of a time that cannot be converted into the TimeFrame wanted. */
    private static AstException inconsistentTimescale(XmlChan chan, XmlElement elem, TimeFrame cfrm) {
        return chan.fail(
                elem, IvoaReader.cBuffer("contains inconsistent timescale (" + cfrm.getC("timescale") + ")", BUFF_LEN));
    }

    /**
     * The Modified Julian Date, in TDB, of the time {@code time} in the system, units and time scale
     * of {@code frm}: the form a Frame's Epoch takes.
     *
     * @param frm the TimeFrame of {@code time}
     * @param time the time
     * @return the Modified Julian Date, or {@link AstObject#AST__BAD} when {@code frm} cannot be
     *     converted to such a TimeFrame
     */
    // C: xmlchan.c MakeMJD (:5444-5515). astSetTimeOrigin is the protected setter, a value in the
    // default units of the System.
    static double makeMjd(TimeFrame frm, double time) {
        double result = AST__BAD;
        TimeFrame cfrm = (TimeFrame) frm.copy();
        cfrm.setSystem("MJD");
        cfrm.setUnit(1, "d");
        cfrm.setTimeScale("TDB");
        cfrm.setTimeOriginValue(0.0);
        FrameSet fs = frm.convert(cfrm, "");
        if (fs != null) {
            result = fs.tran1(1, new double[] {time}, true)[0];
        }
        return result;
    }

    /**
     * The position angle a {@code PosAngle} element gives, in radians from the second axis through
     * the first, the sense of the angles of a Region.
     *
     * <p>The value is in degrees, or in the units of the element's {@code unit} attribute, {@code
     * h}, {@code arcmin} or {@code arcsec}; its {@code reference} attribute {@code X} (the default)
     * gives an angle from the first axis to the second, and {@code Y} or {@code North}, compared
     * without regard to the case of ASCII letters, one from the second to the first. Any other
     * {@code reference} is warned of, and taken to be {@code Y}.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @return the position angle
     * @throws AstException with status {@code AST__BADIN}, through {@link XmlChan#report}, for a
     *     value that is not a number or units that are not an angle, and for the warning when Strict
     *     is set
     */
    // C: xmlchan.c PosAngleReader (:6450-6541). Both messages are formatted into 200-byte buffers.
    // C's Ustrcmp (:11892) compares after toupper in the C locale, which equalsIgnoreAsciiCase gives.
    static double posAngleReader(XmlChan chan, XmlElement elem) {
        double result = IvoaReader.elemValueD(chan, elem, 0.0);

        String paunit = elem.attribute("unit");
        if (paunit == null || "deg".equals(paunit)) {
            result *= AST__DD2R;
        } else if ("h".equals(paunit)) {
            result *= 15 * AST__DD2R;
        } else if ("arcmin".equals(paunit)) {
            result *= AST__DD2R / 60.0;
        } else if ("arcsec".equals(paunit)) {
            result *= AST__DD2R / 3600.0;
        } else {
            throw chan.fail(elem, IvoaReader.cBuffer("contains unusable angle units \"" + paunit + "\"", BUFF_LEN));
        }

        String ref = elem.attribute("reference");
        if (ref == null || FitsCard.equalsIgnoreAsciiCase(ref, "X")) {
            result = AST__DPIBY2 - result;
        } else if (!FitsCard.equalsIgnoreAsciiCase(ref, "Y") && !FitsCard.equalsIgnoreAsciiCase(ref, "North")) {
            chan.report(
                    elem,
                    IvoaReader.Severity.WARNING,
                    IvoaReader.cBuffer(
                            "contains unusable reference attribute \"" + ref + "\" (will assume \"Y\" instead)",
                            BUFF_LEN));
        }
        return result;
    }

    /**
     * Reads the {@code AstroCoords} element {@code elem} for the Frame {@code frm} of its coordinate
     * system, whose axes are those of a sky (or terrestrial) position, a time, a spectral value and
     * a redshift, in that order, each kind there or not.
     *
     * <p>The {@code Position2D} (or {@code Position3D}), {@code Time}, {@code Spectral} and {@code
     * Redshift} elements are read in the component Frames of their axes, which take the units and
     * systems they give where they have none. A time value gives the Epoch of {@code frm} and of each
     * component, a sky position the reference position of the spectral and redshift Frames, and a
     * spectral value the rest frequency of the redshift Frame. An element for a kind of axis {@code
     * frm} does not have is warned of and ignored.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param frm the Frame of the coordinate system, which is changed
     * @param uncs an array of four elements, which receives the uncertainty Regions of the sky,
     *     time, spectral and redshift axes, each in the component Frame of its axes, null for a kind
     *     the element gives no uncertainty for
     * @param ancillary an array of one element, which receives the ancillary KeyMap: the names of the axes
     *     under {@code AST__STCNAME}, and a Region of all the axes under each of the other keys that
     *     any of the element's coordinates gives; null when there is nothing to hold
     * @return whether any uncertainty Region is returned
     * @throws AstException with status {@code AST__BADIN}, through {@link XmlChan#fail}, for the
     *     content of the elements, {@code AST__INTER} for a component of Domain {@code TIME} that is
     *     not a TimeFrame and for spectral and redshift components that are not SpecFrames, and the
     *     errors of the readers and of making the Regions
     */
    // C: xmlchan.c AstroCoordsReader (:1276-1768). Its error for a time component that is not a
    // TimeFrame names AstroCoordAreaReader and the class of the sky component (:1484-1487), as C has
    // it, "<NULL>" when there is none, as the Rust port has it (its c-library-quirks.md).
    static boolean astroCoordsReader(XmlChan chan, XmlElement elem, Frame frm, Region[] uncs, KeyMap[] ancillary) {
        boolean unc = false;
        Arrays.fill(uncs, 0, 4, null);
        ancillary[0] = null;

        String[] names = {"Position2D|Position3D", "Time", "Spectral", "Redshift"};
        IvoaScan scan = IvoaReader.scanIvoaElement(chan, elem, names, new int[4], new int[] {1, 1, 1, 1});

        Frame pfrm = null;
        TimeFrame tfrm = null;
        Frame sfrm = null;
        Frame rfrm = null;
        KeyMap panc = null;
        KeyMap tanc = null;
        KeyMap sanc = null;
        KeyMap ranc = null;
        KeyMap[] out = new KeyMap[1];
        int[] paxis = new int[1];

        int nax = frm.getNaxes();
        String[] anames = new String[nax];
        int axis = 0;

        // C leaves pos unset when there is no Position2D, and then reads it (:1600-1611); it starts
        // bad here, so that it gives no reference position, as the Rust port has it (its
        // c-library-quirks.md).
        double[] pos = {AST__BAD, AST__BAD};

        // C: :1429-1472.
        String dom = frm.pickAxes(2, new int[] {1, 2}, null).getDomain();
        boolean isearth = "GEO_D".equals(dom) || "GEO_C".equals(dom);
        if (isearth || "SKY".equals(dom)) {
            pfrm = frm.primaryFrame(axis + 1, paxis);
            if (scan.count(0) > 0) {
                XmlElement el = makePos2d(chan, scan.get(0).get(0));
                uncs[0] = position2dReader(chan, el, pfrm, pos, out);
                panc = out[0];
                if (uncs[0] != null) {
                    unc = true;
                }
                String axisName = panc != null ? panc.mapGet0C(Stc.AST__STCNAME) : null;
                if (axisName != null) {
                    anames[axis] = axisName;
                    anames[axis + 1] = axisName;
                }
            }
            axis += 2;
        } else if (scan.count(0) > 0) {
            chan.report(
                    elem,
                    IvoaReader.Severity.WARNING,
                    IvoaReader.cBuffer(
                            "contains a <" + scan.get(0).get(0).name + "> which is not being used.", POS_BUFF_LEN));
        }

        // C: :1475-1516.
        double epoch = AST__BAD;
        if ("TIME".equals(pickedDomain(frm, axis))) {
            Frame gfrm = frm.primaryFrame(axis + 1, paxis);
            if (gfrm instanceof TimeFrame) {
                tfrm = (TimeFrame) gfrm;
            } else {
                throw Ast.err(
                        AstException.AST__INTER,
                        "AstroCoordAreaReader(XmlChan): " + (pfrm != null ? pfrm.astClass() : "<NULL>")
                                + " supplied where TimeFrame expected (internal AST programming error).");
            }
            if (scan.count(1) > 0) {
                double[] ep = new double[1];
                uncs[1] = timeReader(chan, scan.get(1).get(0), tfrm, ep, out);
                epoch = ep[0];
                tanc = out[0];
                if (uncs[1] != null) {
                    unc = true;
                }
                String axisName = tanc != null ? tanc.mapGet0C(Stc.AST__STCNAME) : null;
                if (axisName != null) {
                    anames[axis] = axisName;
                }
            }
            axis++;
        } else if (scan.count(1) > 0) {
            chan.report(elem, IvoaReader.Severity.WARNING, "contains a <Time> which is not needed");
        }

        // C: :1520-1556.
        double rf = AST__BAD;
        if ("SPECTRUM".equals(pickedDomain(frm, axis))) {
            sfrm = frm.primaryFrame(axis + 1, paxis);
            if (scan.count(2) > 0) {
                double[] r = new double[1];
                uncs[2] = spectralReader(chan, scan.get(2).get(0), specFrame(sfrm, "SpectralReader"), r, out);
                rf = r[0];
                sanc = out[0];
                if (uncs[2] != null) {
                    unc = true;
                }
                String axisName = sanc != null ? sanc.mapGet0C(Stc.AST__STCNAME) : null;
                if (axisName != null) {
                    anames[axis] = axisName;
                }
            }
            axis++;
        } else if (scan.count(2) > 0) {
            chan.report(elem, IvoaReader.Severity.WARNING, "contains a <Spectral> which is not needed");
        }

        // C: :1559-1588.
        if ("REDSHIFT".equals(pickedDomain(frm, axis))) {
            rfrm = frm.primaryFrame(axis + 1, paxis);
            if (scan.count(3) > 0) {
                uncs[3] = redshiftReader(chan, scan.get(3).get(0), specFrame(rfrm, "RedshiftReader"), out);
                ranc = out[0];
                if (uncs[3] != null) {
                    unc = true;
                }
                String axisName = ranc != null ? ranc.mapGet0C(Stc.AST__STCNAME) : null;
                if (axisName != null) {
                    anames[axis] = axisName;
                }
            }
        } else if (scan.count(3) > 0) {
            chan.report(elem, IvoaReader.Severity.WARNING, "contains a <Redshift> which is not needed");
        }

        // The time is the Epoch of each component and of the whole Frame.
        // C: :1592-1598.
        if (epoch != AST__BAD) {
            for (Frame f : new Frame[] {pfrm, tfrm, sfrm, rfrm}) {
                if (f != null) {
                    f.setEpochMjd(epoch);
                }
            }
            frm.setEpochMjd(epoch);
        }

        // A celestial position is the reference position of the spectral and redshift Frames, and a
        // spectral value the rest frequency of the redshift Frame.
        // C: :1600-1611.
        boolean usablePos = pfrm instanceof SkyFrame && !isearth && pos[0] != AST__BAD && pos[1] != AST__BAD;
        if (sfrm instanceof SpecFrame && usablePos) {
            ((SpecFrame) sfrm).setRefPos((SkyFrame) pfrm, pos[0], pos[1]);
        }
        if (rfrm instanceof SpecFrame && rf != AST__BAD) {
            ((SpecFrame) rfrm).setRestFreqValue(rf);
            if (usablePos) {
                ((SpecFrame) rfrm).setRefPos((SkyFrame) pfrm, pos[0], pos[1]);
            }
        }

        // The ancillary Regions of the components combined into Regions of all the axes.
        // C: :1615-1740.
        KeyMap result = new KeyMap();
        boolean empty = true;
        for (int i = 0; i < nax; i++) {
            if (anames[i] == null) {
                anames[i] = "";
            }
        }
        for (int i = 0; i < nax; i++) {
            if (empty && !anames[i].isEmpty()) {
                result.mapPut1C(Stc.AST__STCNAME, anames, null);
                empty = false;
            }
        }
        Frame[] comps = {pfrm, tfrm, sfrm, rfrm};
        KeyMap[] cancs = {panc, tanc, sanc, ranc};
        for (String key : ANCILLARY_KEYS) {
            boolean use = false;
            Region t = null;
            for (int c = 0; c < comps.length; c++) {
                if (comps[c] == null) {
                    continue;
                }
                // A zero-width Interval marks an item a component does not give.
                Region r = ancillaryRegion(cancs[c], key, "AstroCoordsReader");
                if (r != null) {
                    use = true;
                } else {
                    int n = comps[c].getNaxes();
                    r = new Interval(comps[c], new double[n], new double[n], null);
                }
                t = t == null ? r : new Prism(t, r);
            }
            if (use) {
                t.setRegFS(frm);
                result.mapPut0A(key, simplified(t, "AstroCoordsReader"), null);
                empty = false;
            }
        }
        ancillary[0] = empty ? null : result;
        return unc;
    }

    /** The Domain of the Frame of axis {@code axis} (from zero) of {@code frm}, as C's astPickAxes gives it. */
    // C: afrm = astPickAxes( frm, 1, &axis, NULL ) and astGetDomain( afrm ), for an axis that frm
    // may not have.
    private static String pickedDomain(Frame frm, int axis) {
        return frm.pickAxes(1, new int[] {axis + 1}, null).getDomain();
    }

    /**
     * The component {@code frame} as a SpecFrame, for the reader {@code reader}.
     *
     * @throws AstException with status {@code AST__INTER} when it is not a SpecFrame
     */
    // C hands the component to the reader as a Frame; it is the spectral or redshift component of
    // an AstroCoordSystem, so a SpecFrame here. The message is the Rust port's.
    private static SpecFrame specFrame(Frame frame, String reader) {
        if (frame instanceof SpecFrame) {
            return (SpecFrame) frame;
        } else {
            throw Ast.err(
                    AstException.AST__INTER,
                    reader + "(XmlChan): " + frame.astClass()
                            + " supplied where SpecFrame expected (internal AST programming error).");
        }
    }

    /**
     * The Region {@code ancillary} holds under {@code key}, or null if {@code ancillary} is null or holds none;
     * {@code reader} names the reader in an internal error.
     *
     * @throws AstException with status {@code AST__INTER} if the key holds an Object that is not a
     *     Region
     */
    // C: astMapGet0A( ancs[ j ], key[ k ], &o ) and the cast of o to a Region, without a test.
    private static Region ancillaryRegion(KeyMap ancillary, String key, String reader) {
        if (ancillary == null) {
            return null;
        }
        AstObject o = ancillary.mapGet0A(key);
        if (o == null) {
            return null;
        } else if (o instanceof Region) {
            return (Region) o;
        } else {
            throw Ast.err(
                    AstException.AST__INTER,
                    reader + "(XmlChan): The ancillary " + key + " is a " + o.astClass()
                            + ", not a Region (internal AST programming error).");
        }
    }

    /**
     * {@code region} simplified, as a Region, for the reader {@code reader}.
     *
     * @throws AstException with status {@code AST__INTER} if the result is not a Region
     */
    // C: astSimplify of a Region. The message is the Rust port's.
    private static Region simplified(Region region, String reader) {
        Mapping s = region.simplify();
        if (s instanceof Region) {
            return (Region) s;
        } else {
            throw Ast.err(
                    AstException.AST__INTER,
                    reader + "(XmlChan): Simplifying a Region did not give a Region (internal AST programming "
                            + "error).");
        }
    }

    /**
     * A KeyMap holding the text of the first {@code Name} element of {@code scan}, the names at
     * index 0, under {@code AST__STCNAME}.
     */
    // C: astMapPut0C of astXmlGetValue( scan->el[0][0], 0 ) under AST__STCNAME. C passes the
    // NULL of a Name that holds no single item of character data on to strlen, and crashes; the
    // port stores no name for it, as the Rust port does (its c-library-quirks.md) and as the frame
    // readers leave such a Name's Title unset.
    private static KeyMap nameKeyMap(IvoaScan scan) {
        KeyMap ancillary = new KeyMap();
        if (scan.count(0) > 0) {
            String name = scan.get(0).get(0).text();
            if (name != null) {
                ancillary.mapPut0C(Stc.AST__STCNAME, name, null);
            }
        }
        return ancillary;
    }

    /** Warns of more than one {@code what} element when {@code count} is more than one. */
    // C: the Report( .., WARNING, "contains more than one <..> element. AST can only use the first" )
    // of each of the four coordinate readers.
    private static void warnOfMoreThanOne(XmlChan chan, XmlElement elem, int count, String what) {
        if (count > 1) {
            chan.report(
                    elem,
                    IvoaReader.Severity.WARNING,
                    "contains more than one <" + what + "> element. AST can only use the first");
        }
    }

    /**
     * A {@code Position2D} element made from the {@code Position3D} element {@code elem} by dropping
     * its third axis: its {@code unit} attribute cut to two words, its {@code Name}, and its {@code
     * Value3} and {@code Error3} cut to two values, as {@code Value2} and {@code Error2}. Any other
     * element is returned as it is.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @return the {@code Position2D} element
     * @throws AstException with status {@code AST__BADIN}, through {@link XmlChan#fail}, for the
     *     content of the element
     */
    // C: xmlchan.c MakePos2D (:5516-5664). C copies any other element; it is only read, so it is
    // returned itself. C's pos is unset before the first ElemListD and is shared by the Value3 and
    // the Error3, so an Error3 of fewer than two values keeps those of the Value3; it starts bad
    // here, as the Rust port has it (its c-library-quirks.md). A unit of no words gives no unit
    // attribute, as astChrSplit then gives no words.
    static XmlElement makePos2d(XmlChan chan, XmlElement elem) {
        if (!"Position3D".equals(elem.name)) {
            return elem;
        }
        String[] names = {"Name", "Error3", "Value3"};
        IvoaScan scan = IvoaReader.scanIvoaElement(chan, elem, names, new int[] {1, 0, 0}, new int[] {1, 2, 1});

        List<String[]> attrs = new ArrayList<>();
        String unit = elem.attribute("unit");
        if (unit != null) {
            List<String> words = FitsFsetToStore.chrSplit(unit);
            if (words.size() > 2) {
                attrs.add(attribute("unit", words.get(0) + " " + words.get(1)));
            } else if (!words.isEmpty()) {
                attrs.add(attribute("unit", unit));
            }
        }
        XmlElement result = newElement("Position2D", attrs);

        if (scan.count(0) > 0) {
            XmlElement el = newElement("Name", new ArrayList<>());
            String text = scan.get(0).get(0).text();
            if (text != null) {
                el.items.add(XmlElement.Item.of(XmlElement.Item.Kind.TEXT, text));
            }
            result.items.add(XmlElement.Item.of(el));
        }

        double[] pos = {AST__BAD, AST__BAD, AST__BAD};
        if (scan.count(2) > 0) {
            IvoaReader.elemListD(chan, scan.get(2).get(0), pos);
            result.items.add(XmlElement.Item.of(twoValues("Value2", pos)));
        }
        if (scan.count(1) > 0) {
            IvoaReader.elemListD(chan, scan.get(1).get(0), pos);
            result.items.add(XmlElement.Item.of(twoValues("Error2", pos)));
        }
        return result;
    }

    /** An element named {@code name} with no namespace and the attributes {@code attrs}. */
    // C: astXmlAddElement( parent, name, NULL ).
    private static XmlElement newElement(String name, List<String[]> attrs) {
        return new XmlElement(name, null, null, new ArrayList<>(), attrs);
    }

    /** An attribute {@code name} of the value {@code value}, as an element keeps it. */
    // C: astXmlAddAttr( elem, name, value, NULL ), which keeps the value as it is given.
    private static String[] attribute(String name, String value) {
        return new String[] {name, value, XmlElement.addEscapes(value)};
    }

    /** An element {@code name} holding the first two of {@code pos}, each with 17 significant digits. */
    // C: sprintf( buff, "%.*g %.*g", AST__DBL_DIG, pos[0], AST__DBL_DIG, pos[1] ).
    private static XmlElement twoValues(String name, double[] pos) {
        XmlElement el = newElement(name, new ArrayList<>());
        el.items.add(XmlElement.Item.of(
                XmlElement.Item.Kind.TEXT, IvoaCoordArea.fmtG(pos[0]) + " " + IvoaCoordArea.fmtG(pos[1])));
        return el;
    }

    /**
     * The uncertainty a {@code Position2D} element gives in the two-axis sky Frame {@code frm}, with
     * the position it gives and a KeyMap of its ancillary Regions.
     *
     * <p>The {@code unit} attribute gives the units of both axes, or of each in turn. The KeyMap
     * holds the {@code Name} under {@code AST__STCNAME}, a PointList of the {@code Value2} under
     * {@code AST__STCVALUE}, and under {@code AST__STCERROR}, {@code AST__STCRES}, {@code
     * AST__STCSIZE} and {@code AST__STCPIXSZ} a Box of half the sizes the {@code Error2}, {@code
     * Resolution2}, {@code Size2} and {@code PixSize2} give around the origin, or an Ellipse of those
     * half-sizes for the {@code Error2PA}, {@code Resolution2PA}, {@code Size2PA} and {@code
     * PixSize2PA} forms. Only the first of two errors, resolutions, sizes or pixel sizes is used, and
     * the second is warned of.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param frm the sky Frame
     * @param pos an array of two elements, which receives the position in radians, each axis {@code
     *     AST__BAD} when the element gives none
     * @param ancillary an array of one element, which receives the KeyMap
     * @return the Region of the error, held in the KeyMap too, or null when there is none
     * @throws AstException with status {@code AST__BADIN}, through {@link XmlChan#fail}, for a
     *     missing {@code Name} or {@code unit}, for units that are not an angle, and for the content
     *     of the elements, and the errors of making the Regions
     */
    // C: xmlchan.c Position2DReader (:6542-6935). C's hw is unset before the first ElemListD or
    // Error2PAReader and is shared by the four items, so one of fewer than two values keeps those of
    // the item before; it starts bad here, as the Rust port has it (its c-library-quirks.md).
    static Region position2dReader(XmlChan chan, XmlElement elem, Frame frm, double[] pos, KeyMap[] ancillary) {
        Region result = null;
        pos[0] = AST__BAD;
        pos[1] = AST__BAD;
        ancillary[0] = null;

        String[] names = {
            "Name", "Error2|Error2PA", "Value2", "Resolution2|Resolution2PA", "Size2|Size2PA", "PixSize2|PixSize2PA"
        };
        IvoaScan scan = IvoaReader.scanIvoaElement(chan, elem, names, COORD_MIN, COORD_MAX);

        KeyMap km = nameKeyMap(scan);
        ancillary[0] = km;

        // C: :6670-6694.
        String unit = elem.attribute("unit");
        if (unit == null) {
            throw chan.fail(elem, "contains no unit attribute");
        }
        List<String> words = FitsFsetToStore.chrSplit(unit);
        String unit1 = words.isEmpty() ? "" : words.get(0);
        String unit2 = words.size() > 1 ? words.get(1) : unit1;
        Mapping map1 = Units.unitMapper(unit1, "rad");
        if (map1 == null) {
            throw chan.fail(elem, "contains unusable units for axis 1");
        }
        Mapping map2 = null;
        if (!unit1.equals(unit2)) {
            map2 = Units.unitMapper(unit2, "rad");
            if (map2 == null) {
                throw chan.fail(elem, "contains unusable units for axis 2");
            }
        }

        // C: :6698-6725.
        if (scan.count(2) > 0) {
            IvoaReader.elemListD(chan, scan.get(2).get(0), pos);
            toRadians(map1, map2, pos);
            if (pos[1] == AST__BAD) {
                chan.report(elem, IvoaReader.Severity.WARNING, "contains an unreadable <Value>");
            }
            Region r = new PointList(frm, new double[][] {{pos[0]}, {pos[1]}}, null);
            km.mapPut0A(Stc.AST__STCVALUE, r, null);
        }

        // C: :6728-6915.
        double[] hw = {AST__BAD, AST__BAD};
        for (int k = 0; k < ITEM_NAMES.length; k++) {
            int j = ITEM_SCAN[k];
            if (scan.count(j) > 0) {
                warnOfMoreThanOne(chan, elem, scan.count(j), ITEM_NAMES[k]);
                Region r = position2dItem(chan, scan.get(j).get(0), ITEM_NAMES[k] + "2", map1, map2, hw, frm);
                km.mapPut0A(ITEM_KEYS[k], r, null);
                if (j == 1) {
                    result = r;
                }
            }
        }
        return result;
    }

    /**
     * Converts {@code vals} in place from the units of the axes to radians, with {@code map1} for
     * both or, when {@code map2} is not null, for the first only.
     */
    // C: the astTran1 pairs of Position2DReader, e.g. :6702-6707.
    private static void toRadians(Mapping map1, Mapping map2, double[] vals) {
        if (map2 == null) {
            double[] out = map1.tran1(2, new double[] {vals[0], vals[1]}, true);
            vals[0] = out[0];
            vals[1] = out[1];
        } else {
            vals[0] = map1.tran1(1, new double[] {vals[0]}, true)[0];
            vals[1] = map2.tran1(1, new double[] {vals[1]}, true)[0];
        }
    }

    /**
     * The Region of one of a {@code Position2D} element's errors, resolutions, sizes or pixel sizes,
     * the element {@code el}, which is of the plain form when it is named {@code plain} and of the
     * position angle form otherwise: a Box, or an Ellipse, of half its sizes around the origin of
     * {@code frm}. {@code hw} receives the half-sizes.
     */
    // C: xmlchan.c:6728-6771, repeated for each item at :6774-6819, :6822-6867 and :6870-6915.
    private static Region position2dItem(
            XmlChan chan, XmlElement el, String plain, Mapping map1, Mapping map2, double[] hw, Frame frm) {
        double pa;
        if (plain.equals(el.name)) {
            IvoaReader.elemListD(chan, el, hw);
            pa = AST__BAD;
        } else {
            pa = error2paReader(chan, el, hw);
        }
        toRadians(map1, map2, hw);
        if (hw[0] != AST__BAD) {
            hw[0] *= 0.5;
        }
        if (hw[1] != AST__BAD) {
            hw[1] *= 0.5;
        }
        double[] cen = {0.0, 0.0};
        if (pa != AST__BAD) {
            return Ellipse.internal(frm, 1, cen, hw.clone(), new double[] {pa}, null);
        } else {
            return Box.internal(frm, 0, cen, hw.clone(), null);
        }
    }

    /**
     * The position angle of an {@code Error2PA} element (or a {@code Resolution2PA}, {@code Size2PA}
     * or {@code PixSize2PA}, which are the same), in radians from the second axis through the first.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param size an array of two elements, which receives the two sizes of its {@code Size} element
     * @return the position angle
     * @throws AstException with status {@code AST__BADIN}, through {@link XmlChan#fail}, for a
     *     missing {@code Size} or {@code PosAngle} and for the content of the elements
     */
    // C: xmlchan.c Error2PAReader (:3902-3983). C reads the PosAngle with scan->el[1][0], a NULL
    // dereference when there is none; the port fails as the scan fails for a missing Size, as the
    // Rust port does (its c-library-quirks.md).
    static double error2paReader(XmlChan chan, XmlElement elem, double[] size) {
        IvoaScan scan = IvoaReader.scanIvoaElement(
                chan, elem, new String[] {"Size", "PosAngle"}, new int[] {1, 0}, new int[] {1, 1});
        IvoaReader.elemListD(chan, scan.get(0).get(0), size);
        if (scan.count(1) == 0) {
            throw chan.fail(elem, "contains 0 <PosAngle> elements but at least 1 is needed");
        }
        return posAngleReader(chan, scan.get(1).get(0));
    }

    /**
     * The uncertainty a {@code Time} element gives in the TimeFrame {@code frm}, with the Epoch its
     * time value gives and a KeyMap of its ancillary Regions.
     *
     * <p>The values are in the units of the element's {@code unit} attribute, which {@code frm}
     * takes if it has no Unit set; the Regions are in the units of {@code frm}, and keep its Title.
     * The KeyMap holds the {@code Name} under {@code AST__STCNAME}, an Interval of the {@code
     * TimeInstant} under {@code AST__STCVALUE}, and under {@code AST__STCERROR}, {@code AST__STCRES},
     * {@code AST__STCSIZE} and {@code AST__STCPIXSZ} an Interval of half the {@code Error}, {@code
     * Resolution}, {@code Size} and {@code PixSize} either side of zero. The time value gives {@code
     * frm} its TimeScale, System and TimeOrigin where it has none, as {@link #astronTimeReader} does,
     * and its units.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param frm the TimeFrame, which is changed
     * @param epoch an array of one element, which receives the Epoch, a Modified Julian Date in TDB,
     *     or {@code AST__BAD} when the element gives no time value
     * @param ancillary an array of one element, which receives the KeyMap
     * @return the Region of the error, held in the KeyMap too, or null when there is none
     * @throws AstException with status {@code AST__BADIN}, through {@link XmlChan#fail}, for a
     *     missing {@code Name} and for the content of the elements, and the errors of {@link
     *     #astronTimeReader} and of making the Regions
     */
    // C: xmlchan.c TimeReader (:11303-11633). Without a unit C's cfrm is a clone of frm, the same
    // object, so the time value is read into frm itself.
    static Region timeReader(XmlChan chan, XmlElement elem, TimeFrame frm, double[] epoch, KeyMap[] ancillary) {
        Region result = null;
        epoch[0] = AST__BAD;
        ancillary[0] = null;

        String[] names = {"Name", "Error", "TimeInstant", "Resolution", "Size", "PixSize"};
        IvoaScan scan = IvoaReader.scanIvoaElement(chan, elem, names, COORD_MIN, COORD_MAX);

        KeyMap km = nameKeyMap(scan);
        ancillary[0] = km;

        // C: :11419-11454.
        String unit = elem.attribute("unit");
        String funit = null;
        String title = null;
        TimeFrame cfrm;
        if (unit != null && FitsCard.chrLen(unit) > 0) {
            cfrm = (TimeFrame) frm.copy();
            if (frm.testTitle()) {
                title = frm.getTitle();
            }
            cfrm.setUnit(1, unit);
            if (title != null) {
                cfrm.setTitle(title);
            }
            if (frm.testUnit(1)) {
                funit = frm.getUnit(1);
                if (funit.equals(unit)) {
                    funit = null;
                }
            } else {
                frm.setUnit(1, unit);
            }
        } else {
            cfrm = frm;
        }

        // C: :11458-11481. C's astSetTimeOrigin and astGetTimeOrigin are the protected ones, a
        // value in the default units of the System.
        if (scan.count(2) > 0) {
            double value = astronTimeReader(chan, scan.get(2).get(0), cfrm);
            epoch[0] = makeMjd(cfrm, value);
            if (cfrm.testTimeScale()) {
                frm.setTimeScale(cfrm.getTimeScale());
            }
            if (cfrm.testSystem()) {
                frm.setSystem(cfrm.getSystem());
            }
            if (cfrm.testUnit(1)) {
                frm.setUnit(1, cfrm.getUnit(1));
            }
            if (cfrm.testTimeOrigin()) {
                frm.setTimeOriginValue(cfrm.getTimeOriginValue());
            }
            Region r = new Interval(cfrm, new double[] {value}, new double[] {value}, null);
            timeUnitsAndTitle(r, funit, title);
            km.mapPut0A(Stc.AST__STCVALUE, r, null);
        }

        // C: :11483-11617.
        for (int k = 0; k < ITEM_NAMES.length; k++) {
            int j = ITEM_SCAN[k];
            if (scan.count(j) > 0) {
                warnOfMoreThanOne(chan, elem, scan.count(j), ITEM_NAMES[k]);
                double v = IvoaReader.elemValueD(chan, scan.get(j).get(0), AST__BAD);
                if (v != AST__BAD) {
                    double ubnd = 0.5 * Math.abs(v);
                    Region r = new Interval(cfrm, new double[] {-ubnd}, new double[] {ubnd}, null);
                    timeUnitsAndTitle(r, funit, title);
                    km.mapPut0A(ITEM_KEYS[k], r, null);
                    if (j == 1) {
                        result = r;
                    }
                }
            }
        }
        return result;
    }

    /**
     * Gives the time Region {@code r} the units {@code funit}, remapping it, and the Title {@code title}, where given.
     */
    // C: if( funit ) astSetUnit( r, 0, funit ); if( title ) astSetTitle( r, title );
    private static void timeUnitsAndTitle(Region r, String funit, String title) {
        if (funit != null) {
            r.setUnit(1, funit);
        }
        if (title != null) {
            r.setTitle(title);
        }
    }

    /**
     * The uncertainty a {@code Spectral} element gives in the SpecFrame {@code frm}, with the rest
     * frequency its value gives and a KeyMap of its ancillary Regions.
     *
     * <p>The values are in the System and units the element's {@code unit} attribute implies, or in
     * those of {@code frm} when it has none; {@code frm} takes them when it has no System set, and
     * the units alone when it has that System and no Unit set. The KeyMap holds the {@code Name}
     * under {@code AST__STCNAME}, an Interval of the {@code Value} under {@code AST__STCVALUE}, and
     * under {@code AST__STCERROR}, {@code AST__STCRES}, {@code AST__STCSIZE} and {@code
     * AST__STCPIXSZ} an Interval of half the {@code Error}, {@code Resolution}, {@code Size} and
     * {@code PixSize} either side of zero, mapped into {@code frm}.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param frm the SpecFrame, which is changed
     * @param rf an array of one element, which receives the rest frequency in Hz, or {@code AST__BAD}
     *     when the element gives no value
     * @param ancillary an array of one element, which receives the KeyMap
     * @return the Region of the error, held in the KeyMap too, or null when there is none
     * @throws AstException with status {@code AST__BADIN}, through {@link XmlChan#fail}, for a
     *     missing {@code Name}, for units of no spectral system, for values that cannot be converted
     *     into {@code frm} or to frequency, and for the content of the elements, and the errors of
     *     making the Regions
     */
    // C: xmlchan.c SpectralReader (:9801-10121). Without a unit C's sf1 is a clone of frm, which is
    // not changed while sf1 is used. Both failure texts are C's, the misspelling and the missing space
    // included.
    static Region spectralReader(XmlChan chan, XmlElement elem, SpecFrame frm, double[] rf, KeyMap[] ancillary) {
        rf[0] = AST__BAD;
        ancillary[0] = null;

        String[] names = {"Name", "Error", "Value", "Resolution", "Size", "PixSize"};
        IvoaScan scan = IvoaReader.scanIvoaElement(chan, elem, names, COORD_MIN, COORD_MAX);

        KeyMap km = nameKeyMap(scan);
        ancillary[0] = km;

        // C: :9924-9942.
        String unit = elem.attribute("unit");
        SpecFrame sf1;
        if (unit != null) {
            sf1 = (SpecFrame) frm.copy();
            String fsys = IvoaFrames.specSys(chan, elem, unit);
            sf1.setSystem(fsys);
            sf1.setUnit(1, unit);
            if (!frm.testSystem()) {
                frm.setSystem(fsys);
                frm.setUnit(1, unit);
            } else if (frm.systemValue() == frm.systemCode(fsys) && !frm.testUnit(1)) {
                frm.setUnit(1, unit);
            }
        } else {
            sf1 = frm;
        }

        // C: :9945-9953.
        FrameSet fs = sf1.convert(frm, "");
        if (fs == null) {
            throw chan.fail(
                    elem,
                    "connot convert AstroCoords spectral values to the required spectral system"); // codespell:ignore
        }
        Mapping map = fs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);

        // C: :9957-9987.
        if (scan.count(2) > 0 && "Value".equals(scan.get(2).get(0).name)) {
            double v = IvoaReader.elemValueD(chan, scan.get(2).get(0), AST__BAD);
            double tmp = map.tran1(1, new double[] {v}, true)[0];
            km.mapPut0A(Stc.AST__STCVALUE, new Interval(frm, new double[] {tmp}, new double[] {tmp}, null), null);

            SpecFrame sf2 = (SpecFrame) sf1.copy();
            sf2.set("system=freq,unit=Hz");
            FrameSet fs2 = sf1.convert(sf2, "");
            if (fs2 == null) {
                throw chan.fail(elem, "Cannot convert spectral valueto frequency in Hz.");
            }
            rf[0] = fs2.tran1(1, new double[] {v}, true)[0];
        }

        return valueBars(chan, elem, scan, sf1, map, frm, km, "SpectralReader");
    }

    /**
     * Reads the {@code Error}, {@code Resolution}, {@code Size} and {@code PixSize} of a {@code
     * Spectral} or {@code Redshift} element, whose scan is {@code scan}, into {@code ancillary}: each an
     * Interval of half its value either side of zero in {@code sf1}, the Frame of the element's
     * values, mapped through {@code map} into {@code frm} and simplified. The Region of the error is
     * returned; {@code reader} names the reader in an internal error.
     */
    // C: xmlchan.c:9989-10016, repeated for each item at :10018-10046, :10048-10076 and
    // :10078-10106 in SpectralReader, and the same four blocks at :8568-8685 in RedshiftReader. C's
    // astMapRegion is the protected one, which does not simplify.
    private static Region valueBars(
            XmlChan chan,
            XmlElement elem,
            IvoaScan scan,
            SpecFrame sf1,
            Mapping map,
            Frame frm,
            KeyMap ancillary,
            String reader) {
        Region result = null;
        for (int k = 0; k < ITEM_NAMES.length; k++) {
            int j = ITEM_SCAN[k];
            if (scan.count(j) > 0) {
                warnOfMoreThanOne(chan, elem, scan.count(j), ITEM_NAMES[k]);
                double v = IvoaReader.elemValueD(chan, scan.get(j).get(0), AST__BAD);
                if (v != AST__BAD) {
                    double ubnd = 0.5 * Math.abs(v);
                    Region r = new Interval(sf1, new double[] {-ubnd}, new double[] {ubnd}, null);
                    Region r3 = simplified(r.mapRegionInto(map, frm), reader);
                    ancillary.mapPut0A(ITEM_KEYS[k], r3, null);
                    if (j == 1) {
                        result = r3;
                    }
                }
            }
        }
        return result;
    }

    /**
     * The uncertainty a {@code Redshift} element gives in the redshift SpecFrame {@code frm}, with a
     * KeyMap of its ancillary Regions.
     *
     * <p>The values are redshifts, or velocities in the units the element's {@code unit} and {@code
     * vel_time_unit} give; {@code frm} takes the System those imply (radio velocity, or redshift)
     * when it has none, and the units when it has no Unit set and is not a redshift. A velocity is
     * optical where {@code frm} has an optical velocity System set. The KeyMap holds what {@link
     * #spectralReader} gives, the value and the errors mapped into {@code frm}.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param frm the SpecFrame, which is changed
     * @param ancillary an array of one element, which receives the KeyMap
     * @return the Region of the error, held in the KeyMap too, or null when there is none
     * @throws AstException with status {@code AST__BADIN}, through {@link XmlChan#fail}, for a
     *     missing {@code Name}, for units of no velocity, for values that cannot be converted into
     *     {@code frm}, and for the content of the elements, and the errors of making the Regions
     */
    // C: xmlchan.c RedshiftReader (:8394-8700). The failure text is C's, its misspelling included. C's
    // System values are compared as codes, as C compares AstSystemType.
    static Region redshiftReader(XmlChan chan, XmlElement elem, SpecFrame frm, KeyMap[] ancillary) {
        ancillary[0] = null;

        String[] names = {"Name", "Error", "Value", "Resolution", "Size", "PixSize"};
        IvoaScan scan = IvoaReader.scanIvoaElement(chan, elem, names, COORD_MIN, COORD_MAX);

        KeyMap km = nameKeyMap(scan);
        ancillary[0] = km;

        // C: :8506-8538.
        String[] unitOut = new String[1];
        int fsys = frm.systemCode(IvoaFrames.redshiftSys(chan, elem, unitOut));
        String unit = unitOut[0];
        if (!frm.testSystem()) {
            frm.setSystem(frm.systemString(fsys));
        } else if (fsys != SpecFrame.AST__REDSHIFT) {
            fsys = frm.systemValue();
            if (fsys == SpecFrame.AST__REDSHIFT) {
                fsys = SpecFrame.AST__VRADIO;
            }
        }
        if (unit != null
                && fsys != SpecFrame.AST__REDSHIFT
                && frm.systemValue() != SpecFrame.AST__REDSHIFT
                && !frm.testUnit(1)) {
            frm.setUnit(1, unit);
        }
        SpecFrame sf1 = (SpecFrame) frm.copy();
        sf1.setSystem(frm.systemString(fsys));
        if (unit != null) {
            sf1.setUnit(1, unit);
        }

        // C: :8541-8549.
        FrameSet fs = sf1.convert(frm, "");
        if (fs == null) {
            throw chan.fail(
                    elem,
                    "connot convert AstroCoords redshift values to the required redshift system"); // codespell:ignore
        }
        Mapping map = fs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);

        // C: :8552-8566.
        if (scan.count(2) > 0 && "Value".equals(scan.get(2).get(0).name)) {
            double v = IvoaReader.elemValueD(chan, scan.get(2).get(0), AST__BAD);
            double tmp = map.tran1(1, new double[] {v}, true)[0];
            km.mapPut0A(Stc.AST__STCVALUE, new Interval(frm, new double[] {tmp}, new double[] {tmp}, null), null);
        }

        return valueBars(chan, elem, scan, sf1, map, frm, km, "RedshiftReader");
    }

    /**
     * Moves the ancillary Regions of the KeyMaps {@code ancs}, other than the {@code AST__STCVALUE}
     * Regions, to the centre of the location's Region {@code region}, in its Frame and with its
     * Epoch.
     *
     * <p>The centre on an axis without an upper or lower limit is the limit it has, and 0 on an
     * axis with neither. Where the time axis of {@code region} has a System and a TimeOrigin set and
     * an ancillary Region has neither, the Region (the value too) takes both, the origin in the
     * units of the time axis of {@code region}. The Regions are changed in place, or replaced in
     * their KeyMaps when they must be mapped into the Frame of {@code region}.
     *
     * @param region the location's Region
     * @param ancs the KeyMaps of ancillary Regions
     * @throws AstException with status {@code AST__INTER} for an ancillary item that is not a
     *     Region, and the errors of mapping the Regions into the Frame of {@code region}, of setting
     *     their attributes and of moving them
     */
    // C: xmlchan.c ReCentreAnc (:7870-8100). The System and TimeOrigin settings are C's text, with
    // the axis index, through astRegSetAttrib; a TimeFrame that is not part of a CmpFrame takes them
    // without the index, as frame.c SetAttrib (:10709) and TestAttrib (:11833) do.
    static void reCentreAnc(Region region, KeyMap[] ancs) {
        if (ancs.length == 0) {
            return;
        }

        Frame frm = region.regFrame();
        int ndim = frm.getNaxes();
        double[][] bounds = region.getRegionBounds();
        double[] lbnd = bounds[0];
        double[] ubnd = bounds[1];

        // C: :7962-8013.
        double[] mid = new double[ndim];
        int timeAxis = -1;
        String timeUnit = null;
        String orgatt = "";
        String orgset = "";
        String sysatt = "";
        String sysset = "";
        int[] paxis = new int[1];
        for (int i = 0; i < ndim; i++) {
            if (lbnd[i] > -0.5 * Double.MAX_VALUE) {
                mid[i] = ubnd[i] < 0.5 * Double.MAX_VALUE ? 0.5 * (lbnd[i] + ubnd[i]) : lbnd[i];
            } else {
                mid[i] = ubnd[i] < 0.5 * Double.MAX_VALUE ? ubnd[i] : 0.0;
            }
            if (timeAxis == -1) {
                Frame pfrm = frm.primaryFrame(i + 1, paxis);
                if (pfrm instanceof TimeFrame) {
                    timeAxis = i;
                    TimeFrame tfrm = (TimeFrame) pfrm;
                    if (tfrm.testTimeOrigin()) {
                        orgatt = "TimeOrigin(" + (i + 1) + ")";
                        orgset = IvoaReader.cBuffer(orgatt + "=" + tfrm.getC("TimeOrigin"), SET_BUFF_LEN);
                    }
                    if (tfrm.testSystem()) {
                        sysatt = "System(" + (i + 1) + ")";
                        sysset = IvoaReader.cBuffer(sysatt + "=" + tfrm.getC("System"), SET_BUFF_LEN);
                    }
                    timeUnit = tfrm.getUnit(1);
                }
            }
        }

        // C: :8016-8022, sprintf( setting, "Epoch=MJD %.*g", AST__DBL_DIG, epoch ).
        String setting = frm.testEpoch() ? "Epoch=MJD " + IvoaCoordArea.fmtG(frm.getEpochMjd()) : null;

        // C: :8025-8091.
        for (KeyMap ancillary : ancs) {
            for (String key : ANCILLARY_KEYS) {
                Region r = ancillaryRegion(ancillary, key, "ReCentreAnc");
                if (r == null) {
                    continue;
                }

                if (!sysatt.isEmpty() && !orgatt.isEmpty() && !r.test(sysatt) && !r.test(orgatt)) {
                    IvoaCoordArea.regSetAttrib(r, sysset);
                    int axis = timeAxis + 1;
                    String oldUnit = r.getUnit(axis);
                    if (!oldUnit.equals(timeUnit)) {
                        if (!r.testUnit(axis)) {
                            oldUnit = null;
                        }
                        r.setUnit(axis, timeUnit);
                    }
                    IvoaCoordArea.regSetAttrib(r, orgset);
                    if (oldUnit == null) {
                        r.clearUnit(axis);
                    } else if (!oldUnit.equals(timeUnit)) {
                        r.setUnit(axis, oldUnit);
                    }
                }

                if (Stc.AST__STCVALUE.equals(key)) {
                    continue;
                }
                FrameSet fs = r.convert(frm, "");
                if (fs != null) {
                    Mapping smap = fs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT)
                            .simplify();
                    if (!(smap instanceof UnitMap)) {
                        Region r2 = r.mapRegionInto(smap, frm);
                        ancillary.mapPut0A(key, r2, null);
                        r = r2;
                    }
                    if (setting != null) {
                        IvoaCoordArea.regSetAttrib(r, setting);
                    }
                    r.regCentre(mid, null, 0, FrameSet.AST__CURRENT);
                }
            }
        }
    }
}
