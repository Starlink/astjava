package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.List;

/**
 * The readers of the STC-X coordinate system: the {@code AstroCoordSystem} element and the {@code
 * TimeFrame}, {@code SpaceFrame}, {@code SpectralFrame} and {@code RedshiftFrame} elements inside it,
 * each made into the Frame that describes it, and the spectral and redshift systems the coordinate
 * readers find from units (Rust {@code channel/xmlchan/ivoa/frames.rs}).
 *
 * <p>An {@code AstroCoordSystem} of one sub-frame element is that sub-frame's Frame; of more, it is
 * a CmpFrame of them in the order SpaceFrame, TimeFrame, SpectralFrame, RedshiftFrame.
 */
// C: xmlchan.c AstroCoordSystemReader (:1769-1922), TimeFrameReader (:11107-11199),
// SpaceFrameReader (:9498-9700), SpectralFrameReader (:10122-10232), RedshiftFrameReader
// (:8101-8255), TimeScaleReader (:11634-11727), SpecSys (:9701-9800) and RedshiftSys (:8701-8806).
//
// C makes each Frame with astTimeFrame( "unit=d" ), astSkyFrame( "system=%s" ), astSpecFrame(
// "StdOfRest=%s" ) and astSpecFrame( "Domain=REDSHIFT,System=%s,StdOfRest=%s" ); the readers call
// the constructor and the setters those settings name, in the same order.
//
// SpaceFrameReader, SpectralFrameReader and RedshiftFrameReader set the Title from a <Name> element
// without testing that it holds character data, which in C passes NULL to astSetTitle and crashes in
// its strlen; these readers leave the Title unset instead, as Rust's do (Rust's
// docs/issues/c-library-quirks.md, "An STC-X frame element whose <Name> holds no character
// data crashes the reader"). TimeFrameReader tests it.
final class IvoaFrames {

    private IvoaFrames() {}

    /**
     * The Frame an {@code AstroCoordSystem} element describes: the Frame of its one {@code
     * SpaceFrame}, {@code TimeFrame}, {@code SpectralFrame} or {@code RedshiftFrame}, or a CmpFrame
     * of those it holds, in that order, nested from the left, with the Ident of the element's {@code
     * ID} attribute.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @return the Frame
     * @throws AstException with status {@code AST__BADIN}, through {@link XmlChan#report}, when the
     *     element holds none of the four, and the errors of the sub-frame readers
     */
    // C: xmlchan.c AstroCoordSystemReader (:1769-1922). C shuffles the Frames it read to the front
    // of a four-element array and joins two, three or four of them as CmpFrame( CmpFrame( CmpFrame(
    // c0, c1 ), c2 ), c3 ), which the fold over the Frames read gives; a single Frame is returned
    // itself, as C returns a clone of it.
    static Frame astroCoordSystemReader(XmlChan chan, XmlElement elem) {
        String[] names = {"SpaceFrame", "TimeFrame", "SpectralFrame", "RedshiftFrame"};
        IvoaScan scan = IvoaReader.scanIvoaElement(chan, elem, names, new int[] {0, 0, 0, 0}, new int[] {1, 1, 1, 1});
        List<Frame> comp = new ArrayList<>(4);
        if (scan.count(0) > 0) {
            comp.add(spaceFrameReader(chan, scan.get(0).get(0)));
        }
        if (scan.count(1) > 0) {
            comp.add(timeFrameReader(chan, scan.get(1).get(0)));
        }
        if (scan.count(2) > 0) {
            comp.add(spectralFrameReader(chan, scan.get(2).get(0)));
        }
        if (scan.count(3) > 0) {
            comp.add(redshiftFrameReader(chan, scan.get(3).get(0)));
        }
        if (comp.isEmpty()) {
            throw chan.fail(elem, "contains no usable coordinate axes");
        }
        Frame result = comp.get(0);
        for (int i = 1; i < comp.size(); i++) {
            result = new CmpFrame(result, comp.get(i));
        }
        String id = elem.attribute("ID");
        if (id != null) {
            result.setIdent(id);
        }
        return result;
    }

    /**
     * The TimeFrame a {@code TimeFrame} element describes: its Unit days, its TimeScale that of the
     * {@code TimeScale} (or {@code Timescale}) element, and its Title the text of any {@code Name}
     * element.
     *
     * <p>The System and the other attributes are left unset for the time value readers to set.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @return the TimeFrame
     * @throws AstException with status {@code AST__BADIN}, through {@link XmlChan#report}, when the
     *     element has no time scale, and the errors of {@link #timeScaleReader}
     */
    // C: xmlchan.c TimeFrameReader (:11107-11199).
    static TimeFrame timeFrameReader(XmlChan chan, XmlElement elem) {
        String[] names = {"Name", "TOPOCENTER", "TimeScale|Timescale"};
        IvoaScan scan = IvoaReader.scanIvoaElement(chan, elem, names, new int[] {0, 0, 1}, new int[] {1, 1, 1});
        TimeFrame result = new TimeFrame();
        result.setUnit(1, "d");
        result.setTimeScale(timeScaleReader(chan, scan.get(2).get(0)));
        if (scan.count(0) > 0) {
            String text = scan.get(0).get(0).text();
            if (text != null) {
                result.setTitle(text);
            }
        }
        return result;
    }

    /**
     * The name of the TimeScale a {@code TimeScale} element names.
     *
     * <p>{@code TT} and {@code TDT} are TT, {@code TAI} and {@code IAT} are TAI, and {@code LST} is
     * LMST; {@code TDB}, {@code TCG}, {@code TCB} and {@code UTC} are themselves; {@code ET} is TT,
     * with a warning.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @return the TimeScale name
     * @throws AstException with status {@code AST__BADIN}, through {@link XmlChan#report}, for any
     *     other name, and {@code AST__ATTIN} when the element does not hold character data
     */
    // C: xmlchan.c TimeScaleReader (:11634-11727). The failure message is formatted into an 80-byte
    // buffer. For an element without character data C returns AST__BADTS without an error, and each
    // of its two callers (TimeFrameReader :11180 and AstronTimeReader :2017) passes it at once to
    // astSetTimeScale on a TimeFrame, which reports AST__ATTIN (timeframe.c SetTimeScale,
    // :4934-4937, TimeFrame.setTimeScaleValue); that error is given here.
    static String timeScaleReader(XmlChan chan, XmlElement elem) {
        String tstxt = elem.text();
        if (tstxt == null) {
            throw Ast.err(
                    AstException.AST__ATTIN,
                    "astSetTimeScale(TimeFrame): Bad value (" + TimeFrame.AST__BADTS
                            + ") given for TimeScale attribute.");
        }
        switch (tstxt) {
            case "TT":
            case "TDT":
                return "TT";
            case "ET":
                chan.report(elem, IvoaReader.Severity.WARNING, "TT will be used in place of ET");
                return "TT";
            case "TDB":
                return "TDB";
            case "TCG":
                return "TCG";
            case "TCB":
                return "TCB";
            case "TAI":
            case "IAT":
                return "TAI";
            case "UTC":
                return "UTC";
            case "LST":
                return "LMST";
            default:
                throw chan.fail(elem, IvoaReader.cBuffer("contains unsupported timescale " + tstxt, 80));
        }
    }

    /**
     * The SkyFrame a {@code SpaceFrame} element describes.
     *
     * <p>The element names the system by an {@code ICRS}, {@code GALACTIC_II}, {@code
     * SUPER_GALACTIC}, {@code HEE}, {@code FK4}, {@code FK5}, {@code ECLIPTIC}, {@code GEO_C} or
     * {@code GEO_D} element, and must hold a {@code TOPOCENTER} element and a {@code SPHERICAL}
     * element of two axes without velocity; its {@code Name} element is the Title. An FK4, FK5 or
     * ecliptic system takes its Equinox from an {@code Equinox} element inside the system's element,
     * or, warning that there is none, keeps the default. A geocentric or geodetic system is a
     * SkyFrame of unknown System with the Domain {@code GEO_C} or {@code GEO_D} and longitude and
     * latitude Labels; for these a third, height, axis is ignored with a warning, and so is any
     * reference spheroid of the geodetic system.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @return the SkyFrame
     * @throws AstException with status {@code AST__BADIN}, through {@link XmlChan#report}, for
     *     coordinates that are not spherical, have three axes or have velocities, and {@code
     *     AST__ATTIN} for an Equinox that is not a date
     */
    // C: xmlchan.c SpaceFrameReader (:9498-9700). C sets the Equinox with astSetC( new, "Equinox",
    // eq ), which skyframe.c SetAttrib (:9087-9102) reads with astReadDateTime.
    static SkyFrame spaceFrameReader(XmlChan chan, XmlElement elem) {
        String[] names = {
            "ICRS|GALACTIC_II|SUPER_GALACTIC|HEE|FK4|FK5|ECLIPTIC|GEO_C|GEO_D",
            "TOPOCENTER",
            "Name",
            "SPHERICAL|CARTESIAN|UNITSPHERE|POLAR",
        };
        IvoaScan scan = IvoaReader.scanIvoaElement(chan, elem, names, new int[] {1, 1, 0, 1}, new int[] {1, 1, 1, 1});
        XmlElement sysElem = scan.get(0).get(0);
        XmlElement axesElem = scan.get(3).get(0);
        String name = sysElem.name;
        String dom = null;
        boolean ignoreH = false;
        boolean isgeod = "GEO_D".equals(name);
        boolean isgeoc = "GEO_C".equals(name);
        if (isgeod || isgeoc) {
            if (IvoaReader.attrValueI(chan, axesElem, "coord_naxes", 2) != 2) {
                chan.report(
                        elem,
                        IvoaReader.Severity.WARNING,
                        "contains 3D spherical spatial coords (unsupported by AST - height information will be"
                                + " ignored)");
                ignoreH = true;
            }
            if (isgeod && !sysElem.attrs.isEmpty()) {
                chan.report(
                        elem,
                        IvoaReader.Severity.WARNING,
                        "contains reference spheroid (unsupported by AST - default values will be used)");
            }
        }
        String sys;
        boolean needEq;
        if (!"SPHERICAL".equals(axesElem.name)) {
            throw chan.fail(elem, "contains non-spherical spatial coords (currently unsupported by AST)");
        } else if (!ignoreH && IvoaReader.attrValueI(chan, axesElem, "coord_naxes", 2) != 2) {
            throw chan.fail(elem, "contains 3D spherical spatial coords (currently unsupported by AST)");
        } else if (IvoaReader.attrValueB(chan, axesElem, "coord_vel", false)) {
            throw chan.fail(elem, "contains velocity coords");
        } else if ("GALACTIC_II".equals(name)) {
            sys = "GALACTIC";
            needEq = false;
        } else if ("SUPER_GALACTIC".equals(name)) {
            sys = "SUPERGALACTIC";
            needEq = false;
        } else if ("HEE".equals(name)) {
            sys = "HELIOECLIPTIC";
            needEq = false;
        } else if ("FK4".equals(name)) {
            sys = "FK4";
            needEq = true;
        } else if ("FK5".equals(name)) {
            sys = "FK5";
            needEq = true;
        } else if ("ECLIPTIC".equals(name)) {
            sys = "ECLIPTIC";
            needEq = true;
        } else if (isgeoc) {
            dom = "GEO_C";
            sys = "UNKNOWN";
            needEq = false;
        } else if (isgeod) {
            dom = "GEO_D";
            sys = "UNKNOWN";
            needEq = false;
        } else {
            // ICRS, the one name left of the scan's set, as C's final else takes it.
            sys = "ICRS";
            needEq = false;
        }
        String eq = null;
        if (needEq) {
            XmlElement el = IvoaReader.findElement(chan, sysElem, "Equinox");
            if (el != null) {
                eq = el.text();
                if (eq == null) {
                    chan.report(
                            sysElem,
                            IvoaReader.Severity.WARNING,
                            "contains an <Equinox> element which is not simply character data. The AST default"
                                    + " (B1950 or J2000) will be used");
                }
            } else {
                chan.report(
                        sysElem,
                        IvoaReader.Severity.WARNING,
                        "contains no <Equinox> element. The AST default (B1950 or J2000) will be used");
            }
        }
        SkyFrame result = new SkyFrame();
        result.setSystem(sys);
        if (eq != null) {
            result.setC("Equinox", eq);
        }
        if (dom != null) {
            result.setDomain(dom);
        }
        if (isgeod) {
            result.setLabel(1, "Geodetic longitude");
            result.setLabel(2, "Geodetic latitude");
        } else if (isgeoc) {
            result.setLabel(1, "Geocentric longitude");
            result.setLabel(2, "Geocentric latitude");
        }
        if (scan.count(2) > 0) {
            String text = scan.get(2).get(0).text();
            if (text != null) {
                result.setTitle(text);
            }
        }
        return result;
    }

    /**
     * The name of the SpecFrame System the units {@code unit} measure: frequency ({@code FREQ}) when
     * they convert to {@code Hz}, else wavelength ({@code WAVE}) for {@code m}, energy ({@code ENER})
     * for {@code J} and wave number ({@code WAVN}) for {@code m^-1}.
     *
     * @param chan the XmlChan reading
     * @param elem the element the units belong to
     * @param unit the units
     * @return the System name
     * @throws AstException with status {@code AST__BADIN}, through {@link XmlChan#fail}, for units
     *     that give no system, and {@code AST__BADUN} for units that cannot be read
     */
    // C: xmlchan.c SpecSys (:9701-9800). The failure message is formatted into a 200-byte buffer.
    // C's report argument is 1 at both its call sites (:9927, :10320), so the port has none and
    // always reports: C's FAILURE report is the error thrown, in place of AST__BADSYSTEM.
    static String specSys(XmlChan chan, XmlElement elem, String unit) {
        if (Units.unitMapper(unit, "Hz") != null) {
            return "FREQ";
        } else if (Units.unitMapper(unit, "m") != null) {
            return "WAVE";
        } else if (Units.unitMapper(unit, "J") != null) {
            return "ENER";
        } else if (Units.unitMapper(unit, "m^-1") != null) {
            return "WAVN";
        } else {
            throw chan.fail(elem, IvoaReader.cBuffer("contains unsupported spectral units \"" + unit + "\"", 200));
        }
    }

    /**
     * The SpecFrame StdOfRest an STC-X reference position element named {@code name} gives, the
     * local group being {@code localGroup} ({@code LOCAL_GROUP} in a {@code SpectralFrame}, {@code
     * LOCAL_GROUP_CENTER} in a {@code RedshiftFrame}); null for any other name.
     */
    // C: xmlchan.c:10187-10208 and :8172-8193, the two chains of strcmp; the error for a name left
    // over is :10204-10208 and :8189-8193.
    private static String stdOfRestOf(String name, String localGroup) {
        if ("TOPOCENTER".equals(name)) {
            return "Topo";
        } else if ("BARYCENTER".equals(name)) {
            return "Bary";
        } else if ("GEOCENTER".equals(name)) {
            return "Geo";
        } else if ("LSR".equals(name) || "LSRK".equals(name)) {
            return "LSRK";
        } else if ("LSRD".equals(name)) {
            return "LSRD";
        } else if ("GALACTIC_CENTER".equals(name)) {
            return "Galactic";
        } else if (localGroup.equals(name)) {
            return "Local_group";
        } else if ("HELIOCENTER".equals(name)) {
            return "Helio";
        } else {
            return null;
        }
    }

    /**
     * Reports, as a warning, a {@code PlanetaryEphem} element inside the reference position {@code
     * pos}.
     */
    // C: xmlchan.c:10211-10214 and :8196-8199.
    private static void warnEphem(XmlChan chan, XmlElement pos) {
        if (IvoaReader.findElement(chan, pos, "PlanetaryEphem") != null) {
            chan.report(pos, IvoaReader.Severity.WARNING, "contains a <PlanetaryEphem> element which will be ignored");
        }
    }

    /**
     * The SpecFrame a {@code SpectralFrame} element describes: its StdOfRest that of the reference
     * position element, its Title the text of any {@code Name} element, and its System left unset
     * for the spectral value readers.
     *
     * <p>A {@code PlanetaryEphem} element inside the reference position is ignored with a warning.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @return the SpecFrame
     * @throws AstException with status {@code AST__BADIN}, through {@link XmlChan#report}, when the
     *     element has no reference position
     */
    // C: xmlchan.c SpectralFrameReader (:10122-10232).
    static SpecFrame spectralFrameReader(XmlChan chan, XmlElement elem) {
        String[] names = {
            "TOPOCENTER|BARYCENTER|HELIOCENTER|GEOCENTER|LSR|LSRK|GALACTIC_CENTER|LOCAL_GROUP|LSRD", "Name",
        };
        IvoaScan scan = IvoaReader.scanIvoaElement(chan, elem, names, new int[] {1, 0}, new int[] {1, 1});
        XmlElement pos = scan.get(0).get(0);
        String sor = stdOfRestOf(pos.name, "LOCAL_GROUP");
        if (sor == null) {
            throw Ast.err(
                    AstException.AST__INTER,
                    "SpectralFrameReader(XmlChan): Unknown standard of rest " + pos.name
                            + " (internal AST programming error).");
        }
        warnEphem(chan, pos);
        SpecFrame result = new SpecFrame();
        result.setStdOfRest(sor);
        if (scan.count(1) > 0) {
            String text = scan.get(1).get(0).text();
            if (text != null) {
                result.setTitle(text);
            }
        }
        return result;
    }

    /**
     * The SpecFrame a {@code RedshiftFrame} element describes: Domain {@code REDSHIFT}, its
     * StdOfRest that of the reference position element, its Title the text of any {@code Name}
     * element, and its System that of the {@code DopplerDefinition} element.
     *
     * <p>With the {@code value_type} attribute {@code REDSHIFT} the System is redshift, for which
     * the definition must be {@code OPTICAL}; otherwise (the default {@code VELOCITY}) {@code
     * OPTICAL}, {@code RADIO} and {@code RELATIVISTIC} are optical, radio and relativistic velocity.
     * A {@code PlanetaryEphem} element inside the reference position is ignored with a warning.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @return the SpecFrame
     * @throws AstException with status {@code AST__BADIN}, through {@link XmlChan#report}, when the
     *     element has no reference position or Doppler definition, or a definition it does not
     *     support
     */
    // C: xmlchan.c RedshiftFrameReader (:8101-8255).
    static SpecFrame redshiftFrameReader(XmlChan chan, XmlElement elem) {
        String[] names = {
            "TOPOCENTER|BARYCENTER|HELIOCENTER|GEOCENTER|LSR|LSRK|GALACTIC_CENTER|LOCAL_GROUP_CENTER|LSRD",
            "DopplerDefinition",
            "Name",
        };
        IvoaScan scan = IvoaReader.scanIvoaElement(chan, elem, names, new int[] {1, 1, 0}, new int[] {1, 1, 1});
        XmlElement pos = scan.get(0).get(0);
        String sor = stdOfRestOf(pos.name, "LOCAL_GROUP_CENTER");
        if (sor == null) {
            throw Ast.err(
                    AstException.AST__INTER,
                    "RedshiftFrameReader(XmlChan): Unknown standard of rest " + pos.name
                            + " (internal AST programming error).");
        }
        warnEphem(chan, pos);
        String type = elem.attribute("value_type");
        if (type == null) {
            type = "VELOCITY";
        }
        String def = scan.get(1).get(0).text();
        String sys;
        if ("REDSHIFT".equals(type)) {
            if ("OPTICAL".equals(def)) {
                sys = "REDSHIFT";
            } else {
                throw chan.fail(elem, "specifies dimensionless redshift (z) but has non-optical <DopplerDefinition>");
            }
        } else if (def == null) {
            throw chan.fail(elem, "contains a <DopplerDefinition> element which is not simply character data");
        } else if ("OPTICAL".equals(def)) {
            sys = "VOPT";
        } else if ("RADIO".equals(def)) {
            sys = "VRAD";
        } else if ("RELATIVISTIC".equals(def)) {
            sys = "VREL";
        } else {
            throw chan.fail(elem, "contains unsupported Doppler definition");
        }
        SpecFrame result = new SpecFrame();
        result.setDomain("REDSHIFT");
        result.setSystem(sys);
        result.setStdOfRest(sor);
        if (scan.count(2) > 0) {
            String text = scan.get(2).get(0).text();
            if (text != null) {
                result.setTitle(text);
            }
        }
        return result;
    }

    /**
     * The name of the SpecFrame System, and the units, the {@code unit} and {@code vel_time_unit}
     * attributes of {@code elem} describe: radio velocity ({@code VRAD}) in {@code
     * <unit>/<vel_time_unit>} when it has both, and dimensionless redshift ({@code ZOPT}) without
     * units otherwise.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param unit an array of one element, in which the units are returned, or null when the
     *     element lacks either attribute
     * @return the System name
     * @throws AstException with status {@code AST__BADIN}, through {@link XmlChan#report}, for an
     *     empty {@code unit}, and for one of the two attributes without the other
     */
    // C: xmlchan.c RedshiftSys (:8701-8806). C's report argument is 1 at both its call sites (:8335,
    // :8506), so the port has none and always reports. C tests the position unit for a linear measure
    // with strstr( "m", punit ) and the like, the arguments the other way round, which holds only for
    // an empty unit; the test is kept as C has it (Rust's docs/issues/c-library-quirks.md, "STC-X
    // RedshiftSys tests for an angular unit with its strstr arguments the other way round").
    static String redshiftSys(XmlChan chan, XmlElement elem, String[] unit) {
        unit[0] = null;
        String punit = elem.attribute("unit");
        if (punit != null
                && "m".contains(punit)
                && "km".contains(punit)
                && "mm".contains(punit)
                && "AU".contains(punit)
                && "kpc".contains(punit)
                && "Mpc".contains(punit)
                && "lyr".contains(punit)) {
            chan.report(elem, IvoaReader.Severity.FAILURE, "contains an angular unit attribute");
        }
        String tunit = elem.attribute("vel_time_unit");
        if (tunit != null) {
            if (punit == null) {
                chan.report(
                        elem, IvoaReader.Severity.FAILURE, "contains time units but not position units - assuming Z");
            } else {
                unit[0] = punit + "/" + tunit;
            }
        } else if (punit != null) {
            chan.report(elem, IvoaReader.Severity.FAILURE, "contains position units but not time units - assuming Z");
        }
        return punit != null && tunit != null ? "VRAD" : "ZOPT";
    }
}
