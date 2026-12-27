package uk.ac.starlink.ast;

import java.io.IOException;
import java.util.Arrays;

/**
 * Makes Regions from the properties of an STC-S description that {@link StcsPropsReader} reads.
 *
 * <p>Each sub-phrase of a description gives up to two Regions: the enclosure, which is the area it
 * describes, and the coordinate, a PointList holding a single position. Those of the sub-phrases are
 * combined in parallel, as Prisms.
 */
// Ported from C stcschan.c (Read, MakeSpaceRegion, BoxCorners, SetUnc and SinglePointList), with
// Rust channel/stcschan/read.rs.
final class StcsReader {

    /** One degree in radians, C's {@code AST__DD2R}. */
    private static final double DD2R = Math.PI / 180.0;

    /** An MJD bound or time that is not given. */
    private static final double BAD = AstObject.AST__BAD;

    /** The Regions of a sub-phrase, each null if it has none. */
    private static final class Regions {
        Region enclosure;
        Region coordinate;
    }

    private final StcsChan chan;

    /** The earliest time of the description as an MJD in TDB, the Epoch of every Frame, or bad. */
    private double epoch = BAD;

    /** Whether every sub-phrase has a coordinate. */
    private boolean useCoordinate = true;

    /** Whether any sub-phrase has an enclosure of its own. */
    private boolean useEnclosure;

    private StcsReader(StcsChan chan) {
        this.chan = chan;
    }

    /**
     * Reads a description from the source of {@code chan} (C's {@code Read}).
     *
     * @return the one of the area, the position and the properties that is wanted, null if the
     *     description does not have it; or a KeyMap of those that are, if more than one is wanted
     * @throws AstException with status {@code AST__BADIN} if the text is not STC-S or has something AST
     *     does not support, or {@code AST__ATTIN} if nothing is wanted, which is reported last
     */
    static AstObject read(StcsChan chan) throws IOException {
        return new StcsReader(chan).read();
    }

    private AstObject read() throws IOException {
        KeyMap props = StcsPropsReader.read(chan);
        KeyMap time = StcsPropsReader.sub(props, "TIME_PROPS");
        Regions[] parts = new Regions[4];
        parts[0] = time == null ? new Regions() : timeRegions(time);
        KeyMap space = StcsPropsReader.sub(props, "SPACE_PROPS");
        parts[1] = space == null ? new Regions() : spaceRegions(space);
        if (StcsPropsReader.sub(props, "VELOCITY_PROPS") != null) {
            addWarning(1, "Ignoring a velocity sub-phrase found in an STC-S description.");
        }
        KeyMap spectral = StcsPropsReader.sub(props, "SPECTRAL_PROPS");
        parts[2] = spectral == null ? new Regions() : spectralRegions(spectral);
        KeyMap redshift = StcsPropsReader.sub(props, "REDSHIFT_PROPS");
        parts[3] = redshift == null ? new Regions() : redshiftRegions(redshift);

        AstObject coordinate = null;
        if (useCoordinate) {
            coordinate = combined(parts[0].coordinate, parts[1].coordinate, parts[2].coordinate, parts[3].coordinate);
        }
        AstObject enclosure = null;
        if (useEnclosure) {
            enclosure = combined(parts[0].enclosure, parts[1].enclosure, parts[2].enclosure, parts[3].enclosure);
        }
        return wanted(enclosure, coordinate, props);
    }

    /** The one of the three that is wanted, or a KeyMap of them if more than one is. */
    private AstObject wanted(AstObject enclosure, AstObject coordinate, KeyMap props) {
        boolean[] want = {chan.getStcsArea(), chan.getStcsCoords(), chan.getStcsProps()};
        AstObject[] found = {enclosure, coordinate, props};
        String[] keys = {"AREA", "COORDS", "PROPS"};
        int nwant = 0;
        AstObject only = null;
        KeyMap several = new KeyMap();
        for (int i = 0; i < want.length; i++) {
            if (want[i]) {
                nwant++;
                if (found[i] != null) {
                    only = found[i];
                    several.mapPut0A(keys[i], found[i], null);
                }
            }
        }
        if (nwant == 0) {
            throw Ast.err(
                    AstException.AST__ATTIN,
                    "astRead(StcsChan): The StcsArea, StcsCoords and StcsProps attributes indicate that nothing is"
                            + " to be returned (possible programming error).");
        }
        return nwant == 1 ? only : several;
    }

    /** The Prism of those of the Regions that are not null, simplified, or null if all are. */
    private static AstObject combined(Region... regions) {
        Region all = null;
        for (Region r : regions) {
            if (r != null) {
                all = all == null ? r : new Prism(all, r);
            }
        }
        return all == null ? null : all.simplify();
    }

    private void addWarning(int level, String text) {
        chan.addWarning("StcsChan", level, text, "astRead");
    }

    private static AstException badin(String text) {
        return Ast.err(AstException.AST__BADIN, "astRead(StcsChan): " + text);
    }

    // ------------------------------------------------------------------
    // What the sub-phrases have in common
    // ------------------------------------------------------------------

    /**
     * Settles the Regions of a sub-phrase: a copy of the coordinate stands in for an enclosure that is
     * not given, and the enclosure has the filling factor.
     */
    private void settle(Regions r, KeyMap props) {
        if (r.coordinate == null) {
            useCoordinate = false;
        }
        if (r.enclosure != null) {
            useEnclosure = true;
        } else if (r.coordinate != null) {
            r.enclosure = (Region) r.coordinate.copy();
        }
        Double fill = props.mapGet0D("FILLFACTOR");
        if (r.enclosure != null && fill != null) {
            r.enclosure.setFillFactor(fill);
        }
    }

    /** Warns that the values of an Error are a range, of which the middle is taken. */
    private void warnOfErrorRange(String what) {
        addWarning(
                1,
                "An STC-S " + what + " sub-phrase contains an Error range. AST does not support error ranges so the"
                        + " mid value will be used as the error.");
    }

    /** Gives the Regions of a sub-phrase with one axis the uncertainty of its Error, if it has one. */
    private void setAxisUnc(Regions r, KeyMap props, Frame frm, double scale, String what) {
        double[] error = props.mapGet1D("DERROR", 2);
        if (error != null) {
            double value = error[0];
            if (error.length > 1) {
                warnOfErrorRange(what);
                value = 0.5 * (error[0] + error[1]);
            }
            setUnc(r, frm, false, scale, new double[] {value});
        }
    }

    /**
     * Gives the Regions of a sub-phrase a Box for uncertainty, centred on a representative position of
     * the first (C's {@code SetUnc}).
     *
     * @param sky whether {@code frm} is a SkyFrame, for which the first error is an arc-distance and
     *     not an increment of longitude
     * @param error the half-width of the Box on each axis, before it is scaled; it is changed. There is
     *     no uncertainty if the first is bad
     */
    private static void setUnc(Regions r, Frame frm, boolean sky, double scale, double[] error) {
        Region first = r.enclosure != null ? r.enclosure : r.coordinate;
        if (error[0] == BAD || first == null) {
            return;
        }
        // The position is half way along the diagonal of the Region's bounding box.
        int nax = error.length;
        double[] lbnd = new double[nax];
        double[] ubnd = new double[nax];
        first.regBaseBox(lbnd, ubnd);
        double[] centre = frm.offset(lbnd, ubnd, frm.distance(lbnd, ubnd) / 2.0);
        // A range of time with one limit has no middle, so its uncertainty is centred at the limit.
        for (int i = 0; i < nax; i++) {
            if (!isLimit(centre[i])) {
                centre[i] = isLimit(lbnd[i]) ? lbnd[i] : ubnd[i];
            }
        }
        for (int i = 0; i < nax; i++) {
            error[i] *= scale;
        }
        if (sky) {
            double[] east = new double[nax];
            frm.offset2(centre, Math.PI / 2.0, error[0], east);
            error[0] = frm.axDistance(1, centre[0], east[0]);
            if (error[0] != BAD) {
                error[0] = Math.abs(error[0]);
            }
        }
        for (int i = 0; i < nax; i++) {
            error[i] += centre[i];
        }
        Box unc = new Box(frm, 0, centre, error, null);
        if (r.enclosure != null) {
            r.enclosure.setUnc(unc);
        }
        if (r.coordinate != null) {
            r.coordinate.setUnc(unc);
        }
    }

    /** Whether a bound is a position, and not bad or the largest value there is, which stand for no limit. */
    private static boolean isLimit(double bound) {
        return Math.abs(bound) < Double.MAX_VALUE;
    }

    /** A PointList of one position (C's {@code SinglePointList}). */
    private static PointList singlePointList(Frame frm, double... pos) {
        double[][] points = new double[pos.length][];
        for (int i = 0; i < pos.length; i++) {
            points[i] = new double[] {pos[i]};
        }
        return new PointList(frm, 1, points, null);
    }

    // ------------------------------------------------------------------
    // Time
    // ------------------------------------------------------------------

    private Regions timeRegions(KeyMap props) {
        TimeFrame frm = new TimeFrame();
        String scale = timeScale(props.mapGet0C("TIMESCALE"));
        if (scale != null) {
            frm.setTimeScale(scale);
        }
        String refpos = props.mapGet0C("REFPOS");
        warnUnlessTopocentric(refpos, "time");

        double start = mjd(props, "MJDSTART");
        double time = mjd(props, "MJDTIME");
        double stop = mjd(props, "MJDSTOP");
        double origin = start != BAD ? start : (time != BAD ? time : stop);
        epoch = origin;
        if (origin != BAD) {
            frm.setTimeOrigin(origin);
            start = start == BAD ? BAD : start - origin;
            time = time == BAD ? BAD : time - origin;
            stop = stop == BAD ? BAD : stop - origin;
            if (!"TDB".equals(scale)) {
                TimeFrame tdb = (TimeFrame) frm.copy();
                tdb.setTimeScale("TDB");
                epoch = frm.convert(tdb, "").tran1(1, new double[] {epoch}, true)[0];
            }
            // A conversion to TDB that is not defined leaves no epoch.
            if (epoch != BAD) {
                frm.setEpochMjd(epoch);
            }
        }

        Regions r = new Regions();
        if (start != BAD || stop != BAD) {
            r.enclosure = new Interval(frm, new double[] {start}, new double[] {stop}, null);
        }
        if (time != BAD) {
            r.coordinate = singlePointList(frm, time);
        }
        settle(r, props);
        setAxisUnc(r, props, frm, days(props.mapGet0C("UNIT")), "time");
        return r;
    }

    /** The TimeScale for a time scale of STC-S, with a warning if it is not the same; null for the default. */
    private String timeScale(String given) {
        String scale;
        int level = 3;
        switch (given == null ? "NIL" : CScan.toUpper(given)) {
            case "TT":
            case "TAI":
            case "UTC":
            case "TDB":
            case "TCG":
            case "TCB":
                return CScan.toUpper(given);
            case "LST":
                return "LMST";
            case "NIL":
                addWarning(2, "Time scale defaulting to 'TAI'.");
                return null;
            case "TDT":
            case "ET":
                scale = "TT";
                break;
            case "IAT":
                scale = "TAI";
                break;
            case "TEB":
                scale = "TDB";
                level = 1;
                break;
            default:
                throw badin("Unknown time scale '" + given + "'.");
        }
        addWarning(
                level,
                "AST does not support the '" + given + "' time scale. The '" + scale
                        + "' timescale is being used instead.");
        return scale;
    }

    private void warnUnlessTopocentric(String refpos, String what) {
        String given = refpos == null ? "UNKNOWNRefPos" : refpos;
        if (!AstObject.chrMatch(given, "TOPOCENTER")) {
            addWarning(
                    1,
                    "AST only supports topocentric " + what + " frames, so 'TOPOCENTER' will be used in place of '"
                            + given + "'.");
        }
    }

    private static double mjd(KeyMap props, String key) {
        Double value = props.mapGet0D(key);
        return value == null ? BAD : value;
    }

    /** The number of days in a unit of time, seconds if it is null. */
    private static double days(String unit) {
        if (unit == null) {
            return 1.0 / 86400.0;
        }
        switch (unit) {
            case "s":
                return 1.0 / 86400.0;
            case "d":
                return 1.0;
            case "a":
            case "yr":
                return 365.25;
            case "cy":
                return 36525.0;
            default:
                throw badin("Unsupported units (" + unit + ") for the time axis within an STC-S description.");
        }
    }

    // ------------------------------------------------------------------
    // Space
    // ------------------------------------------------------------------

    private Regions spaceRegions(KeyMap props) {
        Frame frm = flavourFrame(props.mapGet0C("FLAVOUR"));
        boolean sky = frm instanceof SkyFrame;
        String name = props.mapGet0C("FRAME");
        String system = skySystem(name);
        if (sky) {
            frm.setSystem(system);
        } else {
            frm.setDomain(name == null ? "UNKNOWNFrame" : name);
        }
        if (epoch != BAD) {
            frm.setEpochMjd(epoch);
        }
        if (sky) {
            warnUnlessTopocentric(props.mapGet0C("REFPOS"), "sky");
        }
        String unit = props.mapGet0C("UNIT");
        double scale = 1.0;
        if (sky) {
            scale = radians(unit == null ? "deg" : unit);
        } else {
            setUnits(frm, unit == null ? "m" : unit);
        }

        int naxes = frm.getNaxes();
        Regions r = new Regions();
        r.enclosure = makeSpaceRegion(props, frm, scale);
        if (props.mapHasKey("DPOSITION")) {
            r.coordinate = singlePointList(frm, scaled(props, "DPOSITION", naxes, scale));
        }
        settle(r, props);

        double[] error = props.mapGet1D("DERROR", 2 * naxes);
        if (error != null) {
            double[] half = Arrays.copyOf(error, naxes);
            if (error.length > naxes) {
                warnOfErrorRange("space");
                // C takes the mean with a value it has not set for an axis without a second value;
                // here such an axis keeps its first.
                for (int i = naxes; i < error.length; i++) {
                    half[i - naxes] = 0.5 * (error[i - naxes] + error[i]);
                }
            } else {
                Arrays.fill(half, error.length, naxes, error[error.length - 1]);
            }
            setUnc(r, frm, sky, scale, half);
        }
        return r;
    }

    /** The Frame for a flavour, a SkyFrame if it is null. */
    private static Frame flavourFrame(String flavour) {
        switch (flavour == null ? "SPHER2" : CScan.toUpper(flavour)) {
            case "SPHER2":
                return new SkyFrame();
            case "CART1":
                return new Frame(1);
            case "CART2":
                return new Frame(2);
            case "CART3":
                return new Frame(3);
            default:
                throw badin("Unsupported space 'Flavor' (" + flavour + ") found in STC-S description.");
        }
    }

    /** The System of a SkyFrame for a space frame of STC-S, with a warning if there is none. */
    private String skySystem(String frame) {
        if (frame == null) {
            addWarning(1, "Space frame defaulting to 'UNKNOWNFrame' in an STC-S description.");
            return "Unknown";
        }
        switch (CScan.toUpper(frame)) {
            case "ICRS":
                return "ICRS";
            case "FK5":
            case "J2000":
                return "FK5";
            case "FK4":
            case "B1950":
                return "FK4";
            case "ECLIPTIC":
                return "ECLIPTIC";
            case "GALACTIC":
            case "GALACTIC_II":
                return "GALACTIC";
            case "SUPER_GALACTIC":
                return "SUPERGALACTIC";
            case "UNKNOWNFRAME":
                return "Unknown";
            default:
                addWarning(
                        1,
                        "'UNKNOWNFrame' being used in place of unsupported frame '" + frame
                                + "' in an STC-S description.");
                return "Unknown";
        }
    }

    /** The number of radians in the unit of a sky position. */
    private static double radians(String unit) {
        switch (unit) {
            case "deg":
            case "deg deg":
                return DD2R;
            case "arcmin":
            case "arcmin arcmin":
                return DD2R / 60.0;
            case "arcsec":
            case "arcsec arcsec":
                return DD2R / 3600.0;
            default:
                throw badin("Unsupported units (" + unit
                        + ") for a spherical co-ordinate system within an STC-S description."); // codespell:ignore
        }
    }

    /** Gives each axis its unit, or the last there is, and lets conversions between Frames use them. */
    private static void setUnits(Frame frm, String units) {
        frm.setActiveUnit(true);
        String[] words = units.split(" ", -1);
        for (int i = 0; i < frm.getNaxes(); i++) {
            frm.setUnit(i + 1, words[Math.min(i, words.length - 1)]);
        }
    }

    /** Up to {@code max} values of a property, each scaled. */
    private static double[] scaled(KeyMap props, String key, int max, double scale) {
        double[] values = props.mapGet1D(key, max);
        for (int i = 0; i < values.length; i++) {
            values[i] *= scale;
        }
        return values;
    }

    /**
     * The Region of a space sub-phrase, or of a part of a compound one (C's {@code MakeSpaceRegion}).
     * The KeyError attribute of {@code props} is left set to zero.
     *
     * @param frm the Frame of the Region, a copy of which it holds
     * @param scale what each value is multiplied by to be in the units of {@code frm}
     * @return the Region, or null if the properties name none
     * @throws AstException with status {@code AST__MPKER} if a property the shape needs is missing
     */
    static Region makeSpaceRegion(KeyMap props, Frame frm, double scale) {
        props.setKeyError(true);
        StcsPropsReader.Shape shape = StcsPropsReader.Shape.of(props.mapGet0C("ID"));
        Region result = shape == null ? null : makeShape(shape, props, frm, scale);
        props.setKeyError(false);
        return result;
    }

    private static Region makeShape(StcsPropsReader.Shape shape, KeyMap props, Frame frm, double scale) {
        int naxes = frm.getNaxes();
        switch (shape) {
            case POSITION_INTERVAL:
                return new Box(
                        frm, 1, scaled(props, "DLOLIMIT", naxes, scale), scaled(props, "DHILIMIT", naxes, scale), null);
            case ALL_SKY:
                NullRegion all = new NullRegion(frm, null);
                all.setNegated(true);
                return all;
            case CIRCLE:
                return new Circle(frm, scaled(props, "DCENTRE", naxes, scale), props.mapGet0D("RADIUS") * scale, null);
            case ELLIPSE:
                return makeEllipse(props, frm, scale);
            case BOX:
                double[][] corners =
                        boxCorners(frm, scaled(props, "DCENTRE", naxes, scale), scaled(props, "DBSIZE", naxes, scale));
                return new Polygon(frm, 4, corners[0], corners[1], null);
            case POLYGON:
                return makePolygon(props, frm, scale);
            case POSITION:
                return singlePointList(frm, scaled(props, "DPOSITION", naxes, scale));
            case UNION:
            case INTERSECTION:
            case DIFFERENCE:
            case NOT:
                return makeCompound(shape, props, frm, scale);
            default:
                throw Ast.err(
                        AstException.AST__INTER,
                        "astRead(StcsChan): No support for " + shape.word
                                + " in MakeSpaceRegion (internal AST programming error).");
        }
    }

    private static Region makeEllipse(KeyMap props, Frame frm, double scale) {
        double[] centre = scaled(props, "DCENTRE", frm.getNaxes(), scale);
        double[] radii = {props.mapGet0D("RADIUS1") * scale, props.mapGet0D("RADIUS2") * scale};
        // STC-S measures the angle from the second axis towards the first.
        double angle = props.mapGet0D("POSANGLE");
        if (!(frm instanceof SkyFrame)) {
            angle = 90.0 - angle;
        }
        return new Ellipse(frm, 1, centre, radii, new double[] {angle * DD2R}, null);
    }

    /** A Polygon refuses a Frame that does not have two axes, and does so before it looks at the vertices. */
    private static Region makePolygon(KeyMap props, Frame frm, double scale) {
        int naxes = frm.getNaxes();
        double[] values = scaled(props, "DVERTICES", Integer.MAX_VALUE, scale);
        int nvert = values.length / naxes;
        double[][] vertices = new double[Math.max(naxes, 2)][nvert];
        for (int i = 0; i < nvert; i++) {
            for (int j = 0; j < naxes; j++) {
                vertices[j][i] = values[i * naxes + j];
            }
        }
        return new Polygon(frm, nvert, vertices[0], vertices[1], null);
    }

    private static Region makeCompound(StcsPropsReader.Shape shape, KeyMap props, Frame frm, double scale) {
        int oper = shape == StcsPropsReader.Shape.UNION
                ? CmpRegion.AST__OR
                : (shape == StcsPropsReader.Shape.INTERSECTION ? CmpRegion.AST__AND : CmpRegion.AST__XOR);
        int nreg = props.mapGet0I("NREG");
        Region result = null;
        for (int i = 1; i <= nreg; i++) {
            Region part = makeSpaceRegion((KeyMap) props.mapGet0A("REGION" + i), frm, scale);
            if (part == null) {
                throw Ast.err(
                        AstException.AST__INTER,
                        "astRead(StcsChan): REGION" + i
                                + " of a compound region is not a region (internal AST programming error).");
            }
            if (shape == StcsPropsReader.Shape.NOT) {
                part.negate();
            }
            result = result == null || shape == StcsPropsReader.Shape.NOT ? part : new CmpRegion(result, part, oper);
        }
        return result;
    }

    /**
     * The corners of a Box, which has sides that are geodesics: one pair cross the line through the
     * centre at right angles to the second axis, at half the width from it, and the other pair cross
     * the line parallel to that axis at half the height (C's {@code BoxCorners}).
     *
     * @param centre the centre
     * @param size the width and height
     * @return the values of the corners on each axis, in the order that makes the inside of a Polygon
     *     with those vertices the inside of the box
     * @throws AstException with status {@code AST__BADIN} if {@code frm} does not have two axes
     */
    static double[][] boxCorners(Frame frm, double[] centre, double[] size) {
        if (frm.getNaxes() != 2) {
            throw Ast.withContext(
                    badin("Supplied space frame has " + frm.getNaxes() + " axes."),
                    "astRead(StcsChan): Can only use STC Box regions with 2-dimensional space frames.");
        }
        double[][] right = edge(frm, centre, Math.PI / 2.0, size[0], size[1]);
        double[][] left = edge(frm, centre, -Math.PI / 2.0, size[0], size[1]);
        double[][] top = edge(frm, centre, 0.0, size[1], size[0]);
        double[][] bottom = edge(frm, centre, Math.PI, size[1], size[0]);
        double[] tl = frm.intersect(left[0], left[1], top[0], top[1]);
        double[] tr = frm.intersect(right[0], right[1], top[0], top[1]);
        double[] bl = frm.intersect(left[0], left[1], bottom[0], bottom[1]);
        double[] br = frm.intersect(right[0], right[1], bottom[0], bottom[1]);
        double[][] order = frm instanceof SkyFrame ? new double[][] {tl, tr, br, bl} : new double[][] {bl, br, tr, tl};
        double[][] result = new double[2][order.length];
        for (int i = 0; i < order.length; i++) {
            result[0][i] = order[i][0];
            result[1][i] = order[i][1];
        }
        return result;
    }

    /**
     * Two points on an edge of a box: where the line from the centre at {@code angle} meets it, half of
     * {@code across} away, and half of {@code along} from there at right angles to that line.
     */
    private static double[][] edge(Frame frm, double[] centre, double angle, double across, double along) {
        double[] first = new double[2];
        double turned = frm.offset2(centre, angle, across / 2.0, first);
        double[] second = new double[2];
        frm.offset2(first, turned + Math.PI / 2.0, along / 2.0, second);
        return new double[][] {first, second};
    }

    // ------------------------------------------------------------------
    // Spectrum and redshift
    // ------------------------------------------------------------------

    private Regions spectralRegions(KeyMap props) {
        SpecFrame frm = new SpecFrame();
        setStdOfRest(frm, props.mapGet0C("REFPOS"), "Spectral");
        String unit = props.mapGet0C("UNIT");
        String used = unit == null ? "Hz" : unit;
        switch (used) {
            case "Hz":
            case "MHz":
            case "GHz":
                frm.setSystem("FREQ");
                break;
            case "m":
            case "mm":
            case "um":
            case "nm":
            case "Angstrom":
                frm.setSystem("WAVE");
                break;
            case "eV":
            case "keV":
            case "MeV":
                frm.setSystem("ENER");
                break;
            default:
                throw badin("Unsupported spectral units (" + used + ") found within an STC-S description.");
        }
        frm.setUnit(1, used);
        return axisRegions(props, frm, "SPECTRAL", "spectral");
    }

    private Regions redshiftRegions(KeyMap props) {
        SpecFrame frm = new SpecFrame();
        frm.setDomain("REDSHIFT");
        setStdOfRest(frm, props.mapGet0C("REFPOS"), "Redshift");
        String type = props.mapGet0C("TYPE");
        boolean velocity = type != null && AstObject.chrMatch(type, "VELOCITY");
        String def = props.mapGet0C("DOPPLERDEF");
        if (def != null) {
            setDopplerSystem(frm, velocity, def);
        }
        String unit = props.mapGet0C("UNIT");
        if (velocity) {
            frm.setUnit(1, unit == null ? "km/s" : unit);
        } else if (unit != null) {
            addWarning(1, "Ignoring units (" + unit + ") specified for REDSHIFT in an STC-S description.");
        }
        return axisRegions(props, frm, "REDSHIFT", "redshift");
    }

    private void setDopplerSystem(SpecFrame frm, boolean velocity, String def) {
        String word = CScan.toUpper(def);
        if (!velocity) {
            frm.setSystem("ZOPT");
            if ("RADIO".equals(word) || "RELATIVISTIC".equals(word)) {
                addWarning(1, "STC-S " + word + " redshift not supported. Assuming OPTICAL redshift instead.");
            }
            return;
        }
        switch (word) {
            case "OPTICAL":
                frm.setSystem("VOPT");
                break;
            case "RADIO":
                frm.setSystem("VRAD");
                break;
            case "RELATIVISTIC":
                frm.setSystem("VELO");
                break;
            default:
                frm.setSystem("VOPT");
                addWarning(1, "Doppler velocity definition defaulting to 'OPTICAL' in an STC-S description.");
        }
    }

    /** Sets the standard of rest for a reference position, with a warning if it is null or has none. */
    private void setStdOfRest(SpecFrame frm, String refpos, String what) {
        if (refpos == null) {
            addWarning(2, what + " reference position defaulting to 'HELIOCENTER' in an STC-S description.");
            return;
        }
        String rest;
        switch (CScan.toUpper(refpos)) {
            case "GEOCENTER":
                rest = "Geocentric";
                break;
            case "BARYCENTER":
                rest = "Barycentric";
                break;
            case "HELIOCENTER":
                rest = "Heliocentric";
                break;
            case "TOPOCENTER":
                rest = "Topocentric";
                break;
            case "LSR":
            case "LSRK":
                rest = "LSRK";
                break;
            case "LSRD":
                rest = "LSRD";
                break;
            case "GALACTIC_CENTER":
                rest = "Galactic";
                break;
            default:
                addWarning(
                        1,
                        "Using 'HELIOCENTER' in place of unsupported " + CScan.toLower(what) + " reference position '"
                                + refpos + "' found in an STC-S description.");
                return;
        }
        frm.setStdOfRest(rest);
    }

    private Regions axisRegions(KeyMap props, SpecFrame frm, String valueKey, String what) {
        if (epoch != BAD) {
            frm.setEpochMjd(epoch);
        }
        Regions r = new Regions();
        Double low = props.mapGet0D("LOLIMIT");
        if (low != null) {
            double[] high = {props.mapGet0D("HILIMIT")};
            r.enclosure = new Interval(frm, new double[] {low}, high, null);
        }
        Double value = props.mapGet0D(valueKey);
        if (value != null) {
            r.coordinate = singlePointList(frm, value);
        }
        settle(r, props);
        setAxisUnc(r, props, frm, 1.0, what);
        return r;
    }
}
