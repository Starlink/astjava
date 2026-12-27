package uk.ac.starlink.ast;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Finds the STC-S properties that describe Regions, for {@link StcsPropsWriter} to write.
 *
 * <p>The properties are found in a KeyMap of the form {@link StcsPropsReader} reads, which may have
 * some already. Those the Regions have replace them, each written with as many digits as the one it
 * replaces; those an AST Region does not have, such as a resolution, are kept, and the Region is
 * converted to the units they are in.
 */
// Ported from C stcschan.c (Write, WriteRegion, GetRegionProps, StoreTimeProp, FormatValue, GetFmt,
// MapPut0C and MapPut0D), with Rust channel/stcschan/write.rs.
final class StcsWriter {

    /** Degrees in a radian, C's {@code AST__DR2D}. */
    private static final double DR2D = 180.0 / Math.PI;

    /** The most characters in a number, C's {@code sizeof( buf ) - 1}. */
    private static final int MAX_NUMBER = 99;

    /** The most digits {@link #getFmt} asks for. */
    private static final int MAX_DIGITS = 99999;

    /** A bound beyond this is that of an axis without a limit. */
    private static final double LIMIT = Math.sqrt(Double.MAX_VALUE);

    private static final List<String> LENGTH_UNITS =
            Arrays.asList("deg", "arcmin", "arcsec", "m", "mm", "km", "AU", "pc", "kpc", "Mpc");

    private static final List<String> FREQUENCY_UNITS = Arrays.asList("Hz", "MHz", "GHz");

    private static final List<String> WAVELENGTH_UNITS = Arrays.asList("m", "mm", "um", "nm", "Angstrom");

    private static final List<String> ENERGY_UNITS = Arrays.asList("eV", "keV", "MeV");

    /** The Domains of a Frame that are frames of STC-S. */
    private static final List<String> FRAMES = Arrays.asList(
            "ICRS",
            "FK5",
            "FK4",
            "J2000",
            "B1950",
            "ECLIPTIC",
            "GALACTIC",
            "GALACTIC_II",
            "SUPER_GALACTIC",
            "GEO_C",
            "GEO_D");

    private final StcsChan chan;

    /** The properties, a copy of those given, if any. */
    private final KeyMap props;

    /** Whether a property that has its default value is written. */
    private final boolean defaults;

    private StcsWriter(StcsChan chan, KeyMap props) {
        this.chan = chan;
        this.props = props;
        this.defaults = chan.getFull() > 0;
    }

    // ------------------------------------------------------------------
    // What is to be written
    // ------------------------------------------------------------------

    /**
     * Writes {@code obj} to the sink of {@code chan} (C's {@code Write}).
     *
     * @param obj a Region, or a KeyMap such as a read gives, of an area, a position and properties, or
     *     of properties alone; it is not changed
     * @return 0 if a Region cannot be described by STC-S, which a warning explains; otherwise 1, even if
     *     {@code obj} has nothing that can be written, for which there is also a warning
     */
    static int write(StcsChan chan, AstObject obj) throws IOException {
        try {
            return writeObject(chan, obj);
        } finally {
            chan.flushSinkFile();
        }
    }

    private static int writeObject(StcsChan chan, AstObject obj) throws IOException {
        Region area = null;
        Region coords = null;
        KeyMap props = null;
        if (obj instanceof Region) {
            area = (Region) obj;
        } else if (obj instanceof KeyMap) {
            KeyMap map = (KeyMap) obj;
            String[] wrong = new String[1];
            area = entry(map, "AREA", Region.class, wrong);
            coords = entry(map, "COORDS", Region.class, wrong);
            props = entry(map, "PROPS", KeyMap.class, wrong);
            if (hasSubPhrase(map)) {
                props = map;
            }
            if (wrong[0] != null) {
                addWarning(chan, wrong[0]);
            }
            if (area == null && coords == null && props == null) {
                addWarning(
                        chan,
                        "The supplied KeyMap does not contains anything that can be written out through a StcsChan.");
            }
            if (area != null && coords != null) {
                coords = inFrameOf(chan, coords, area);
            }
        } else {
            addWarning(
                    chan,
                    "Failed to write out a " + obj.astClass()
                            + " through a StcsChan. The StcsChan class cannot be used to write out a " + obj.astClass()
                            + ".");
        }

        // C changes the KeyMap it is given.
        StcsWriter writer = new StcsWriter(chan, props == null ? new KeyMap() : (KeyMap) props.copy());
        // The area comes second so that the identifiers are its own.
        boolean ok = coords == null || writer.addRegion(coords);
        ok = ok && (area == null || writer.addRegion(area));
        if (ok) {
            StcsPropsWriter.write(chan, writer.props);
        }
        return ok ? 1 : 0;
    }

    /**
     * The Object of class {@code type} in a KeyMap, or null.
     *
     * @param wrong receives a warning if there is an Object of another class
     */
    private static <T extends AstObject> T entry(KeyMap map, String key, Class<T> type, String[] wrong) {
        AstObject[] out = new AstObject[1];
        if (!map.mapGet0A(key, out)) {
            return null;
        }
        if (out[0] == null) {
            throw internal("The '" + key + "' entry in the supplied KeyMap holds no Object");
        }
        if (type.isInstance(out[0])) {
            return type.cast(out[0]);
        }
        wrong[0] = "The supplied KeyMap contains a " + out[0].astClass() + " called '" + key + "'. But '" + key
                + "' should be a " + type.getSimpleName() + " (programming error).";
        return null;
    }

    private static boolean hasSubPhrase(KeyMap map) {
        AstObject[] out = new AstObject[1];
        for (String key : new String[] {"TIME_PROPS", "SPACE_PROPS", "SPECTRAL_PROPS", "REDSHIFT_PROPS"}) {
            if (map.mapGet0A(key, out)) {
                return true;
            }
        }
        return false;
    }

    /** {@code coords} in the coordinates of {@code area}, or as it is, with a warning, if it cannot be. */
    private static Region inFrameOf(StcsChan chan, Region coords, Region area) {
        FrameSet fs = coords.convert(area, " ");
        if (fs == null) {
            addWarning(
                    chan,
                    "Cannot convert between the co-ordinate frame of the COORDS Region and" // codespell:ignore
                            + " the co-ordinate frame of the AREA Region."); // codespell:ignore
            return coords;
        }
        Mapping map = fs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
        return coords.mapRegion(map, fs.getFrame(FrameSet.AST__CURRENT));
    }

    private static void addWarning(StcsChan chan, String text) {
        chan.addWarning("StcsChan", 1, text, "astWrite");
    }

    private static AstException internal(String text) {
        return Ast.err(AstException.AST__INTER, "astWrite(StcsChan): " + text + " (internal AST programming error).");
    }

    // ------------------------------------------------------------------
    // The sub-phrases of a Region
    // ------------------------------------------------------------------

    /** The axes of a Region that each sub-phrase describes, numbered from 1; none is an empty array. */
    private static final class Axes {
        int[] time = {};
        int[] space = {};
        int[] spectral = {};
        int[] redshift = {};
        /** Whether the space axes are those of a SkyFrame. */
        boolean sky;
    }

    /**
     * Adds the properties of a Region (C's {@code WriteRegion}).
     *
     * @return whether STC-S can describe it; if not, a warning says why
     */
    private boolean addRegion(Region given) {
        // The shape of a Region is that in its base Frame, and STC-S gives shapes in the coordinates
        // it names, so the two must be the same.
        boolean ok = true;
        Region region = given;
        if (!Region.isUnitMap(region.regMapping())) {
            region = (Region) region.simplify();
            if (!Region.isUnitMap(region.regMapping())) {
                addWarning(
                        chan,
                        "The supplied Region does not have a supported shape within its current coordinate system.");
                ok = false;
            }
        }
        Axes axes = classify(region);
        ok = ok
                && (axes.time.length > 0
                        || axes.space.length > 0
                        || axes.spectral.length > 0
                        || axes.redshift.length > 0);

        Region part = part(region, axes.time, "time axis");
        if (part != null) {
            ok &= addTime(part, subPhrase("TIME_PROPS"));
        }
        ok &= part != null || axes.time.length == 0;
        if (ok) {
            part = part(region, axes.space, "space axes");
            ok = part == null ? axes.space.length == 0 : addSpace(part, subPhrase("SPACE_PROPS"), axes.sky);
        }
        part = part(region, axes.spectral, "spectral axis");
        if (part != null) {
            ok &= addSpectral(part, subPhrase("SPECTRAL_PROPS"));
        }
        ok &= part != null || axes.spectral.length == 0;
        part = part(region, axes.redshift, "redshift axis");
        if (part != null) {
            ok &= addRedshift(part, subPhrase("REDSHIFT_PROPS"));
        }
        ok &= part != null || axes.redshift.length == 0;
        return ok;
    }

    /** Finds which sub-phrase describes each axis, with a warning for one that none does. */
    private Axes classify(Region region) {
        Axes axes = new Axes();
        Frame frame = region.regFrame();
        int nax = region.getNaxes();
        for (int i = 1; i <= nax; i++) {
            Frame primary = frame.primaryFrame(i, new int[1]);
            String cls = primary.astClass();
            String domain = primary.getDomain();
            String warning = null;
            if ("TimeFrame".equals(cls)) {
                if (axes.time.length == 0) {
                    axes.time = new int[] {i};
                } else {
                    warning = extra("one time axis", i);
                }
            } else if ("SkyFrame".equals(cls)) {
                if (!axes.sky && axes.space.length > 0) {
                    warning = "Mixture of basic and sky frame axes found. Sky frame axis " + i + " will be ignored.";
                } else if (axes.space.length < 2) {
                    axes.space = with(axes.space, i);
                    axes.sky = true;
                } else {
                    warning = extra("two sky frame axes", i);
                }
            } else if ("Frame".equals(cls)) {
                if (axes.sky) {
                    warning = "Mixture of basic and sky frame axes found. Basic frame axis " + i + " will be ignored.";
                } else if (axes.space.length < 3) {
                    axes.space = with(axes.space, i);
                } else {
                    warning = extra("three basic space frame axes", i);
                }
            } else if ("SpecFrame".equals(cls) && "SPECTRUM".equals(domain)) {
                if (axes.spectral.length == 0) {
                    axes.spectral = new int[] {i};
                } else {
                    warning = extra("one spectral axis", i);
                }
            } else if ("SpecFrame".equals(cls) && "REDSHIFT".equals(domain)) {
                if (axes.redshift.length == 0) {
                    axes.redshift = new int[] {i};
                } else {
                    warning = extra("one redshift axis", i);
                }
            } else {
                warning = "Could not classify axis " + i + " (class=" + cls + " domain=" + domain
                        + "). It will be ignored.";
            }
            if (warning != null) {
                addWarning(chan, warning);
            }
        }
        return axes;
    }

    private static int[] with(int[] axes, int axis) {
        int[] more = Arrays.copyOf(axes, axes.length + 1);
        more[axes.length] = axis;
        return more;
    }

    private static String extra(String what, int axis) {
        return "More than " + what + " found. Extra axis (axis " + axis + ") will be ignored.";
    }

    /** The Region on the given axes, or null if there are none or, with a warning, no Region on them. */
    private Region part(Region region, int[] axes, String what) {
        if (axes.length == 0) {
            return null;
        }
        Frame picked = region.pickAxes(axes.length, axes, null);
        if (picked instanceof Region) {
            return (Region) picked;
        }
        addWarning(chan, "Cannot determine the region covered by the " + what + ".");
        return null;
    }

    /** The KeyMap of a sub-phrase, which is made if there is none. */
    private KeyMap subPhrase(String key) {
        KeyMap sub = StcsPropsWriter.keyMap(props, key);
        if (sub == null) {
            sub = new KeyMap();
            props.mapPut0A(key, sub, null);
        }
        return sub;
    }

    /** Whether a sub-phrase has a property that is kept as it is, and so its units. */
    private static boolean retainsUnits(KeyMap sub) {
        return sub.mapHasKey("RESOLUTION") || sub.mapHasKey("PIXSIZE") || sub.mapHasKey("SIZE");
    }

    /**
     * Changes the System of the Frame a Region represents, and the Region with it whatever its
     * Adaptive attribute (C's protected {@code astSetSystem}).
     */
    private static void setSystem(Region region, int system) {
        region.setSystemValue(system);
        region.resetCache();
    }

    /** Changes the Unit of an axis as {@link #setSystem} does the System (C's protected {@code astSetUnit}). */
    private static void setUnit(Region region, int axis, String unit) {
        region.getRegFS().setC("Unit(" + axis + ")", unit);
        region.resetCache();
    }

    // ------------------------------------------------------------------
    // Time
    // ------------------------------------------------------------------

    private boolean addTime(Region region, KeyMap sub) {
        boolean ok = true;
        double fill = region.getFillFactor();
        if (region.systemValue() != TimeFrame.AST__MJD) {
            setSystem(region, TimeFrame.AST__MJD);
        }
        double[][] bounds = region.getRegionBounds();
        double start = bounds[0][0];
        double stop = bounds[1][0];
        TimeFrame frame = frameOf(region, TimeFrame.class);
        if (start == stop) {
            sub.mapPut0C("ID", "Time", null);
            putTime(sub, frame, "TIME", start);
            fill = AstObject.AST__BAD;
        } else if (start > -LIMIT && stop < LIMIT) {
            sub.mapPut0C("ID", "TimeInterval", null);
            putTime(sub, frame, "START", start);
            putTime(sub, frame, "STOP", stop);
        } else if (start > -LIMIT) {
            sub.mapPut0C("ID", "StartTime", null);
            putTime(sub, frame, "START", start);
        } else {
            sub.mapPut0C("ID", "StopTime", null);
            putTime(sub, frame, "STOP", stop);
        }
        putFillFactor(sub, fill);

        String scale = timeScale(frame.timeScaleValue());
        if (scale == null) {
            addWarning(chan, "Timescale '" + frame.getTimeScale() + "' is unsupported by STC-S.");
            ok = false;
            scale = "nil";
        }
        put(sub, "TIMESCALE", scale, "nil");
        keepRefpos(sub);

        Region unc = region.getUnc(false);
        if (unc != null) {
            String unit = retainsUnits(sub) ? sub.mapGet0C("UNIT") : null;
            if (unit == null) {
                unit = "s";
            }
            put(sub, "UNIT", unit, "s");
            if (!unit.equals(unc.getUnit(1))) {
                setUnit(unc, 1, unit);
            }
            putError(sub, unc, unc.getDigits());
        }
        return ok;
    }

    private static <T extends Frame> T frameOf(Region region, Class<T> type) {
        Frame frame = region.regFrame();
        if (type.isInstance(frame)) {
            return type.cast(frame);
        } else {
            throw internal(
                    "A sub-phrase that needs a " + type.getSimpleName() + " is described by a " + frame.astClass());
        }
    }

    /** The STC-S name of a time scale, or null if it has none. */
    private static String timeScale(int scale) {
        switch (scale) {
            case TimeFrame.AST__TT:
                return "TT";
            case TimeFrame.AST__TAI:
                return "TAI";
            case TimeFrame.AST__UTC:
                return "UTC";
            case TimeFrame.AST__TDB:
                return "TDB";
            case TimeFrame.AST__TCG:
                return "TCG";
            case TimeFrame.AST__TCB:
                return "TCB";
            case TimeFrame.AST__LMST:
                return "LST";
            default:
                return null;
        }
    }

    /**
     * Stores a time (C's {@code StoreTimeProp}). It is written with the Format of {@code frame} if
     * that is set; otherwise like the time already stored, a date or a Julian Date with as many
     * decimal places; or as a date with one decimal place in the seconds.
     *
     * @param value the time in {@code frame}
     */
    private static void putTime(KeyMap sub, TimeFrame frame, String key, double value) {
        // C formats with frame itself if its Format is set, and so loses its TimeOrigin.
        TimeFrame written = (TimeFrame) frame.copy();
        if (!frame.testFormat(1)) {
            String old = sub.mapGet0C(key);
            int places = old == null ? 1 : decimalPlaces(old);
            if (old != null && old.startsWith("JD")) {
                written.setSystemValue(TimeFrame.AST__JD);
                written.setFormat(1, places > 0 ? "JD %." + places + "f" : "JD %d");
            } else if (old != null && old.startsWith("MJD")) {
                written.setSystemValue(TimeFrame.AST__MJD);
                written.setFormat(1, places > 0 ? "MJD %." + places + "f" : "MJD %d");
            } else {
                written.setFormat(1, "iso." + places + "T");
            }
        }
        written.clearTimeOrigin();
        FrameSet fs = frame.convert(written, "");
        if (fs == null) {
            throw internal("Cannot convert a time to the system it is written in");
        }
        double converted = fs.tran1(1, new double[] {value}, true)[0];
        sub.mapPut0C(key, written.format(1, converted), null);
    }

    /** The number of digits after the first decimal point of {@code text}. */
    private static int decimalPlaces(String text) {
        int dot = text.indexOf('.');
        int n = 0;
        while (dot >= 0 && dot + 1 + n < text.length() && isDigit(text.charAt(dot + 1 + n))) {
            n++;
        }
        return n;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    // ------------------------------------------------------------------
    // Space
    // ------------------------------------------------------------------

    private boolean addSpace(Region region, KeyMap sub, boolean sky) {
        boolean ok = true;
        double scale = 1.0;
        if (sky) {
            if (!isStcsSystem(region.systemValue())) {
                setSystem(region, SkyFrame.AST__ICRS);
            }
            String unit = sub.mapGet0C("UNIT");
            if ("arcmin".equals(unit)) {
                scale = DR2D * 60.0;
            } else if ("arcsec".equals(unit)) {
                scale = DR2D * 3600.0;
            } else {
                unit = "deg";
                scale = DR2D;
            }
            put(sub, "UNIT", unit, "deg");
        } else if (retainsUnits(sub)) {
            convertUnits(region, sub.mapGet0C("UNIT"));
        } else {
            ok = putUnits(region, sub);
        }

        double fill = region.getFillFactor();
        Frame frame = region.regFrame();
        StcsPropsReader.Shape shape = addShape(region, sub, frame.getDigits(), scale, sky);
        if (shape == null || !ok) {
            return false;
        }
        if (shape != StcsPropsReader.Shape.POSITION) {
            putFillFactor(sub, fill);
        }
        String[] name = new String[1];
        if (sky) {
            ok = skyFrameName(frame, name);
        }
        if (name[0] == null && frame.testDomain()) {
            String domain = frame.getDomain();
            if (FRAMES.contains(domain)) {
                name[0] = domain;
            } else {
                addWarning(chan, "'UNKNOWNFrame' being used in place of unsupported frame '" + domain + "'.");
            }
        }
        sub.mapPut0C("FRAME", name[0] == null ? "UNKNOWNFrame" : name[0], null);
        keepRefpos(sub);
        int naxes = region.getNaxes();
        put(sub, "FLAVOUR", sky ? "SPHER2" : "CART" + naxes, "SPHER2");
        Region unc = region.getUnc(false);
        if (unc != null) {
            putSpaceError(sub, unc, frame, scale, sky);
        }
        return ok;
    }

    private static boolean isStcsSystem(int system) {
        switch (system) {
            case SkyFrame.AST__FK4:
            case SkyFrame.AST__FK5:
            case SkyFrame.AST__ICRS:
            case SkyFrame.AST__ECLIPTIC:
            case SkyFrame.AST__GALACTIC:
            case SkyFrame.AST__SUPERGALACTIC:
            case SkyFrame.AST__UNKNOWN:
                return true;
            default:
                return false;
        }
    }

    /**
     * Converts the axes of a Region that is not on the sky to the units given, degrees if null. There
     * is a word for each axis, the last serving for those after it; C gives an axis all the words from
     * its own on.
     */
    private static void convertUnits(Region region, String given) {
        String unit = given == null ? "deg" : given;
        int naxes = region.getNaxes();
        for (int axis = 1; axis <= naxes; axis++) {
            setUnit(region, axis, unit);
            int next = 0;
            while (next < unit.length() && !CScan.isCSpace(unit.charAt(next))) {
                next++;
            }
            while (next < unit.length() && CScan.isCSpace(unit.charAt(next))) {
                next++;
            }
            if (next < unit.length()) {
                unit = unit.substring(next);
            }
        }
    }

    /** Stores the units of a Region that is not on the sky; false, with a warning, if STC-S lacks one. */
    private boolean putUnits(Region region, KeyMap sub) {
        boolean ok = true;
        List<String> units = new ArrayList<>();
        String first = region.getUnit(1);
        boolean same = true;
        int naxes = region.getNaxes();
        for (int axis = 1; ok && axis <= naxes; axis++) {
            String unit = region.getUnit(axis);
            same &= unit.equals(first);
            if (LENGTH_UNITS.contains(unit)) {
                units.add(unit);
            } else {
                addWarning(chan, "Cannot use spatial units '" + unit + "'.");
                ok = false;
            }
        }
        if (same) {
            sub.mapPut0C("UNIT", first, null);
        } else if (!units.isEmpty()) {
            sub.mapPut0C("UNIT", String.join(" ", units), null);
        }
        return ok;
    }

    /**
     * Finds the STC-S name of the coordinates of a SkyFrame.
     *
     * @param name receives the name, or null if it has none
     * @return false, with a warning, if the coordinates cannot be described
     */
    private boolean skyFrameName(Frame frame, String[] name) {
        double equinox = AstObject.AST__BAD;
        switch (frame.systemValue()) {
            case SkyFrame.AST__FK4:
                name[0] = "B1950";
                equinox = 1950.0;
                break;
            case SkyFrame.AST__FK5:
                name[0] = "J2000";
                equinox = 2000.0;
                break;
            case SkyFrame.AST__ICRS:
                name[0] = "ICRS";
                break;
            case SkyFrame.AST__ECLIPTIC:
                name[0] = "ECLIPTIC";
                equinox = 2000.0;
                break;
            case SkyFrame.AST__GALACTIC:
                name[0] = "GALACTIC";
                break;
            case SkyFrame.AST__SUPERGALACTIC:
                name[0] = "SUPER_GALACTIC";
                break;
            case SkyFrame.AST__UNKNOWN:
                break;
            default:
                addWarning(chan, "Sky system '" + frame.getC("System") + "' is unsupported by STC-S.");
                return false;
        }
        if (equinox != AstObject.AST__BAD) {
            double got = frame.getD("Equinox");
            if (got != equinox) {
                addWarning(
                        chan,
                        "STC-S requires an equinox of " + CFormat.format("%g", equinox) + " for the " + name[0]
                                + " frame, but the supplied " + frame.astClass() + " equinox is "
                                + CFormat.format("%g", got) + ".");
                name[0] = null;
                return false;
            }
        }
        return true;
    }

    /** Stores the half-width of the box round an uncertainty on each axis, as an arc-distance on the sky. */
    private static void putSpaceError(KeyMap sub, Region unc, Frame frame, double scale, boolean sky) {
        double[][] bounds = unc.getRegionBounds();
        double[] ubnd = bounds[1];
        double[] centre = null;
        if (sky) {
            centre = unc.regCentre(null, null, 0, FrameSet.AST__CURRENT);
            if (centre == null) {
                throw internal("The uncertainty Region has no centre");
            }
        }
        double[] errors = new double[ubnd.length];
        for (int i = 0; i < errors.length; i++) {
            if (ubnd[i] == AstObject.AST__BAD || bounds[0][i] == AstObject.AST__BAD) {
                return;
            }
            if (centre == null) {
                errors[i] = 0.5 * (ubnd[i] - bounds[0][i]);
            } else {
                double[] end = i == 0 ? new double[] {ubnd[0], centre[1]} : new double[] {centre[0], ubnd[1]};
                errors[i] = frame.distance(centre, end);
            }
        }
        putNumbers(sub, "ERROR", errors, errors.length, unc.getDigits(), scale);
    }

    // ------------------------------------------------------------------
    // Shapes
    // ------------------------------------------------------------------

    /**
     * Stores the properties of the shape of a Region (C's {@code GetRegionProps}).
     *
     * @param digits the number of digits of a value that replaces none
     * @param scale what each value is multiplied by
     * @return the shape, or null, with a warning, if STC-S cannot describe it
     */
    private StcsPropsReader.Shape addShape(Region region, KeyMap sub, int digits, double scale, boolean sky) {
        StcsPropsReader.Shape shape;
        boolean ok;
        if (region instanceof NullRegion && region.getNegated()) {
            shape = StcsPropsReader.Shape.ALL_SKY;
            ok = true;
        } else if (region.getNegated()) {
            shape = StcsPropsReader.Shape.NOT;
            Region inner = (Region) region.copy();
            inner.negate();
            KeyMap innerProps = new KeyMap();
            ok = addShape(inner, innerProps, digits, scale, sky) != null;
            sub.mapPut0A("REGION1", innerProps, null);
            sub.mapPut0I("NREG", 1, null);
        } else if (region instanceof Circle) {
            shape = StcsPropsReader.Shape.CIRCLE;
            ok = addCircle((Circle) region, sub, digits, scale);
        } else if (region instanceof Interval || region instanceof Box) {
            shape = StcsPropsReader.Shape.POSITION_INTERVAL;
            double[][] bounds = region.getRegionBounds();
            boolean lower = addLimits(sub, "LOLIMIT", bounds[0], "lower", digits, scale);
            ok = addLimits(sub, "HILIMIT", bounds[1], "upper", digits, scale) && lower;
        } else if (region instanceof Ellipse) {
            shape = StcsPropsReader.Shape.ELLIPSE;
            ok = addEllipse((Ellipse) region, sub, digits, scale, sky);
        } else if (region instanceof Polygon) {
            shape = StcsPropsReader.Shape.POLYGON;
            ok = addVertices(region.getRegionPoints(), sub, digits, scale);
        } else if (region instanceof PointList) {
            shape = StcsPropsReader.Shape.POSITION;
            ok = addPosition(region.getRegionPoints(), sub, digits, scale);
        } else {
            // Another Region, such as a Prism, may be the same as a CmpRegion.
            Mapping simple = region instanceof CmpRegion ? region : region.simplify();
            if (!(simple instanceof CmpRegion)) {
                addWarning(
                        chan,
                        "The supplied " + region.astClass() + " cannot be written out since STC-S does not support "
                                + region.astClass() + " regions.");
                return null;
            }
            List<Region> parts = new ArrayList<>();
            shape = compound(((CmpRegion) simple).cmpRegionList(parts));
            ok = true;
            for (int i = 0; ok && i < parts.size(); i++) {
                KeyMap innerProps = new KeyMap();
                ok = addShape(parts.get(i), innerProps, digits, scale, sky) != null;
                sub.mapPut0A("REGION" + (i + 1), innerProps, null);
            }
            sub.mapPut0I("NREG", parts.size(), null);
        }
        sub.mapPut0C("ID", shape.word, null);
        return ok ? shape : null;
    }

    private static StcsPropsReader.Shape compound(int oper) {
        if (oper == CmpRegion.AST__AND) {
            return StcsPropsReader.Shape.INTERSECTION;
        } else if (oper == CmpRegion.AST__OR) {
            return StcsPropsReader.Shape.UNION;
        } else if (oper == CmpRegion.AST__XOR) {
            return StcsPropsReader.Shape.DIFFERENCE;
        } else {
            throw internal("Unknown operator " + oper + " of a CmpRegion");
        }
    }

    private boolean addCircle(Circle circle, KeyMap sub, int digits, double scale) {
        double[][] pars = circle.circlePars();
        boolean ok = addPoint(sub, "CENTRE", pars[0], digits, scale);
        if (!ok) {
            addWarning(chan, "The supplied Circle contains one or more bad centre axis values.");
        }
        double radius = pars[1][0];
        if (radius == AstObject.AST__BAD) {
            addWarning(chan, "The supplied Circle has an undefined radius.");
            return false;
        }
        putNumber(sub, "RADIUS", scale * radius, digits);
        return ok;
    }

    private boolean addEllipse(Ellipse ellipse, KeyMap sub, int digits, double scale, boolean sky) {
        double[][] pars = ellipse.ellipsePars();
        boolean ok = addPoint(sub, "CENTRE", pars[0], digits, scale);
        if (!ok) {
            addWarning(chan, "The supplied Ellipse contains one or more bad centre axis values.");
        }
        double a = pars[1][0];
        double b = pars[1][1];
        if (a == AstObject.AST__BAD || b == AstObject.AST__BAD || pars[1][2] == AstObject.AST__BAD) {
            addWarning(chan, "The gemeotric parameters of the supplied Ellipse are undefined."); // codespell:ignore
            return false;
        }
        putNumber(sub, "RADIUS1", scale * a, digits);
        putNumber(sub, "RADIUS2", scale * b, digits);
        double angle = pars[1][2] * DR2D;
        if (!sky) {
            angle = 90.0 - angle;
        }
        // An angle too large to be changed by a turn would never come into range.
        if (Math.abs(angle) > 1.0E8) {
            angle %= 360.0;
        }
        while (angle < 0.0) {
            angle += 360.0;
        }
        while (angle >= 360.0) {
            angle -= 360.0;
        }
        putNumber(sub, "POSANGLE", angle, digits);
        return ok;
    }

    private boolean addLimits(KeyMap sub, String key, double[] limits, String which, int digits, double scale) {
        int good = 0;
        while (good < limits.length && Math.abs(limits[good]) != Double.MAX_VALUE) {
            good++;
        }
        putNumbers(sub, key, limits, good, digits, scale);
        if (good < limits.length) {
            addWarning(chan, "Spatial axis " + (good + 1) + " has an undefined " + which + " limit.");
            return false;
        }
        return true;
    }

    private boolean addPosition(double[][] points, KeyMap sub, int digits, double scale) {
        if (points[0].length > 1) {
            addWarning(chan, "The supplied PointList contains more than one position.");
            return false;
        }
        double[] point = new double[points.length];
        for (int i = 0; i < point.length; i++) {
            point[i] = points[i][0];
        }
        boolean ok = addPoint(sub, "POSITION", point, digits, scale);
        if (!ok) {
            addWarning(chan, "The supplied PointList contains one or more bad axis values.");
        }
        return ok;
    }

    /** Stores the coordinates of a point up to the first that is bad; false if one is. */
    private static boolean addPoint(KeyMap sub, String key, double[] point, int digits, double scale) {
        int good = 0;
        while (good < point.length && point[good] != AstObject.AST__BAD) {
            good++;
        }
        putNumbers(sub, key, point, good, digits, scale);
        return good == point.length;
    }

    /** Stores the vertices of a Polygon, all in the format of the first number there already, as in C. */
    private boolean addVertices(double[][] points, KeyMap sub, int digits, double scale) {
        boolean ok = true;
        String fmt = getFmt("VERTICES", sub, 0, digits);
        List<String> words = new ArrayList<>();
        for (int j = 0; j < points[0].length; j++) {
            boolean good = true;
            for (int i = 0; good && i < points.length; i++) {
                good = points[i][j] != AstObject.AST__BAD;
                if (good) {
                    words.add(formatValue(fmt, scale * points[i][j]));
                }
            }
            if (!good) {
                addWarning(chan, "The supplied Polygon contains one or more bad axis values.");
                ok = false;
            }
        }
        if (!words.isEmpty()) {
            sub.mapPut0C("VERTICES", String.join(" ", words), null);
        }
        return ok;
    }

    // ------------------------------------------------------------------
    // Spectra and redshifts
    // ------------------------------------------------------------------

    private boolean addSpectral(Region region, KeyMap sub) {
        int system;
        String unit;
        if (retainsUnits(sub)) {
            String given = sub.mapGet0C("UNIT");
            unit = given == null ? "Hz" : given;
            system = systemOf(unit);
            if (system == Frame.AST__BADSYSTEM) {
                addWarning(chan, "Illegal STC-S units '" + unit + "' found in supplied KeyMap");
                return false;
            }
        } else {
            List<String> units;
            switch (region.systemValue()) {
                case SpecFrame.AST__ENERGY:
                    system = SpecFrame.AST__ENERGY;
                    units = ENERGY_UNITS;
                    break;
                case SpecFrame.AST__WAVELEN:
                case SpecFrame.AST__AIRWAVE:
                case SpecFrame.AST__VOPTICAL:
                case SpecFrame.AST__REDSHIFT:
                    system = SpecFrame.AST__WAVELEN;
                    units = WAVELENGTH_UNITS;
                    break;
                default:
                    system = SpecFrame.AST__FREQ;
                    units = FREQUENCY_UNITS;
                    break;
            }
            unit = region.getUnit(1);
            if (!units.contains(unit)) {
                unit = units.get(0);
            }
        }
        put(sub, "UNIT", unit, "Hz");
        convertSpectrum(region, system, unit);
        return addSpectrum(region, sub, "Spectral", "SPECTRAL");
    }

    private static int systemOf(String unit) {
        if (FREQUENCY_UNITS.contains(unit)) {
            return SpecFrame.AST__FREQ;
        } else if (WAVELENGTH_UNITS.contains(unit)) {
            return SpecFrame.AST__WAVELEN;
        } else if (ENERGY_UNITS.contains(unit)) {
            return SpecFrame.AST__ENERGY;
        } else {
            return Frame.AST__BADSYSTEM;
        }
    }

    private boolean addRedshift(Region region, KeyMap sub) {
        int system = retainsUnits(sub) ? redshiftSystem(sub) : region.systemValue();
        if (system == Frame.AST__BADSYSTEM) {
            return false;
        }
        String unit = system == SpecFrame.AST__REDSHIFT ? "" : "km/s";
        put(sub, "UNIT", unit, unit);
        convertSpectrum(region, system, unit);
        boolean ok = addSpectrum(region, sub, "Redshift", "REDSHIFT");

        String type = "VELOCITY";
        String doppler = "OPTICAL";
        if (system == SpecFrame.AST__VRADIO) {
            doppler = "RADIO";
        } else if (system == SpecFrame.AST__VREL) {
            doppler = "RELATIVISTIC";
        } else if (system != SpecFrame.AST__VOPTICAL) {
            type = "REDSHIFT";
        }
        sub.mapPut0C("DOPPLERDEF", doppler, null);
        put(sub, "TYPE", type, "REDSHIFT");
        return ok;
    }

    /** The System for the type and Doppler definition in a KeyMap, or, with a warning, a bad one. */
    private int redshiftSystem(KeyMap sub) {
        String given = sub.mapGet0C("DOPPLERDEF");
        String doppler = given == null ? "OPTICAL" : given;
        given = sub.mapGet0C("TYPE");
        String type = given == null ? "VELOCITY" : given;
        String warning;
        if (AstObject.chrMatch(type, "VELOCITY")) {
            if (AstObject.chrMatch(doppler, "OPTICAL")) {
                return SpecFrame.AST__VOPTICAL;
            } else if (AstObject.chrMatch(doppler, "RADIO")) {
                return SpecFrame.AST__VRADIO;
            } else if (AstObject.chrMatch(doppler, "RELATIVISTIC")) {
                return SpecFrame.AST__VREL;
            } else {
                warning = "Illegal STC-S DopplerDef '" + doppler + "' found in supplied KeyMap";
            }
        } else if (AstObject.chrMatch(type, "REDSHIFT")) {
            if (AstObject.chrMatch(doppler, "OPTICAL")) {
                return SpecFrame.AST__REDSHIFT;
            } else {
                warning = "Unsupported combination of DopplerDef='" + doppler + "' and Type='" + type
                        + "' found in supplied KeyMap";
            }
        } else {
            warning = "Illegal STC-S Redshift Type '" + type + "' found in supplied KeyMap";
        }
        addWarning(chan, warning);
        return Frame.AST__BADSYSTEM;
    }

    /** Converts a spectral Region to a System and Unit, if it has others. */
    private static void convertSpectrum(Region region, int system, String unit) {
        if (system != region.systemValue() || !unit.equals(region.getUnit(1))) {
            setSystem(region, system);
            setUnit(region, 1, unit);
        }
    }

    /**
     * Stores what a spectral and a redshift sub-phrase have in common.
     *
     * @param word the identifier of a single value, which names the sub-phrase
     * @param key the key of a single value
     */
    private boolean addSpectrum(Region region, KeyMap sub, String word, String key) {
        boolean ok = true;
        double fill = region.getFillFactor();
        double[][] bounds = region.getRegionBounds();
        double low = bounds[0][0];
        double high = bounds[1][0];
        SpecFrame frame = frameOf(region, SpecFrame.class);
        if (low == high) {
            sub.mapPut0C("ID", word, null);
            sub.mapPut0D(key, low, null);
            fill = AstObject.AST__BAD;
        } else if (low > -LIMIT && high < LIMIT) {
            sub.mapPut0C("ID", word + "Interval", null);
            sub.mapPut0D("LOLIMIT", low, null);
            sub.mapPut0D("HILIMIT", high, null);
        } else {
            addWarning(chan, "Cannot write out an unbounded " + CScan.toLower(word) + " interval.");
            ok = false;
        }
        putFillFactor(sub, fill);
        put(sub, "REFPOS", refpos(frame.stdOfRestValue()), "UNKNOWNRefPos");
        Region unc = region.getUnc(false);
        if (unc != null) {
            putError(sub, unc, frame.getDigits());
        }
        return ok;
    }

    /** The STC-S name of a standard of rest. */
    private static String refpos(int sor) {
        switch (sor) {
            case SpecFrame.AST__GESOR:
                return "GEOCENTER";
            case SpecFrame.AST__BYSOR:
                return "BARYCENTER";
            case SpecFrame.AST__HLSOR:
                return "HELIOCENTER";
            case SpecFrame.AST__TPSOR:
                return "TOPOCENTER";
            case SpecFrame.AST__LKSOR:
                return "LSRK";
            case SpecFrame.AST__LDSOR:
                return "LSRD";
            case SpecFrame.AST__GLSOR:
                return "GALACTIC_CENTER";
            default:
                return "UNKNOWNRefPos";
        }
    }

    // ------------------------------------------------------------------
    // Storing properties
    // ------------------------------------------------------------------

    /** Stores a word, or removes the one there if it is the default and defaults are not written. */
    private void put(KeyMap sub, String key, String value, String def) {
        if (!defaults && AstObject.chrMatch(value, def)) {
            sub.mapRemove(key);
        } else {
            sub.mapPut0C(key, value, null);
        }
    }

    /** Stores a filling factor as {@link #put} does a word; one that is bad leaves that there. */
    private void putFillFactor(KeyMap sub, double fill) {
        if (fill == AstObject.AST__BAD) {
            return;
        }
        if (!defaults && fill == 1.0) {
            sub.mapRemove("FILLFACTOR");
        } else {
            sub.mapPut0D("FILLFACTOR", fill, null);
        }
    }

    /** Gives a sub-phrase a reference position, which its Frame does not have, unless it has one. */
    private static void keepRefpos(KeyMap sub) {
        if (!sub.mapHasKey("REFPOS")) {
            sub.mapPut0C("REFPOS", "TOPOCENTER", null);
        }
    }

    /** Stores half the width of an uncertainty on its one axis. */
    private static void putError(KeyMap sub, Region unc, int digits) {
        double[][] bounds = unc.getRegionBounds();
        double error = 0.5 * (bounds[1][0] - bounds[0][0]);
        putNumber(sub, "ERROR", error, digits);
        sub.mapPut1D("DERROR", new double[] {error}, null);
    }

    private static void putNumber(KeyMap sub, String key, double value, int digits) {
        sub.mapPut0C(key, formatValue(getFmt(key, sub, 0, digits), value), null);
    }

    /** Stores the first {@code n} of {@code values}, scaled, with a space between; nothing if there are none. */
    private static void putNumbers(KeyMap sub, String key, double[] values, int n, int digits, double scale) {
        List<String> words = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            words.add(formatValue(getFmt(key, sub, i, digits), scale * values[i]));
        }
        if (n > 0) {
            sub.mapPut0C(key, String.join(" ", words), null);
        }
    }

    /**
     * A number written with {@code fmt}, or, if that is too long, with the digits a double has (C's
     * {@code FormatValue}).
     */
    static String formatValue(String fmt, double value) {
        String text = CFormat.format(fmt, value, MAX_NUMBER);
        if (text != null && text.length() <= MAX_NUMBER) {
            return text;
        }
        return CFormat.format("%.17g", value);
    }

    /**
     * The format that writes a number like one that is there already (C's {@code GetFmt}): with the same
     * number of decimal places, or if it has an exponent the same number of digits.
     *
     * @param i which of the numbers of the property, from 0. The last takes the format of the first, as
     *     does one that is not there
     * @param digits the number of digits if there is no property {@code key}
     */
    static String getFmt(String key, KeyMap props, int i, int digits) {
        String text = props.mapGet0C(key);
        if (text == null) {
            return "%." + digits + "g";
        }
        String first = null;
        int p = 0;
        for (int j = 0; ; j++) {
            int end = p;
            while (end < text.length() && text.charAt(end) != ' ') {
                end++;
            }
            String fmt = formatOf(text.substring(p, end));
            if (first == null) {
                first = fmt;
            }
            p = end;
            while (p < text.length() && text.charAt(p) == ' ') {
                p++;
            }
            if (p == text.length()) {
                return first;
            }
            if (j == i) {
                return fmt;
            }
        }
    }

    private static String formatOf(String word) {
        int before = 0;
        int after = 0;
        boolean dot = false;
        for (int i = 0; i < word.length(); i++) {
            char c = word.charAt(i);
            if (c == 'e' || c == 'E') {
                return "%." + Math.min(before + after, MAX_DIGITS) + "g";
            }
            if (c == '.') {
                dot = true;
            } else if (isDigit(c)) {
                before += dot ? 0 : 1;
                after += dot ? 1 : 0;
            }
        }
        // C limits the digits before the point first, and then those after.
        return "%." + Math.min(after, MAX_DIGITS - Math.min(before, MAX_DIGITS)) + "f";
    }
}
