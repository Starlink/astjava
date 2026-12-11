package uk.ac.starlink.ast;

/**
 * The readers of STC-X coordinate values (Rust {@code channel/xmlchan/ivoa/coords.rs}): an {@code
 * AstronTime} element (a {@code StartTime}, {@code StopTime} or time value) read into a TimeFrame, a
 * time converted to the Modified Julian Date of an Epoch, and the {@code PosAngle} of an ellipse.
 */
// C: xmlchan.c. AstronTimeReader (:1923-2248), MakeMJD (:5444-5515) and PosAngleReader
// (:6450-6541).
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
        double val = AstObject.AST__BAD;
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
        double result = AstObject.AST__BAD;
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
}
