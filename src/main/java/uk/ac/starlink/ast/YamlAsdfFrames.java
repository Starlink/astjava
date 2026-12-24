package uk.ac.starlink.ast;

/**
 * The GWCS {@code wcs} object, its steps and their frames.
 *
 * <p>A {@code wcs} becomes a FrameSet holding the frame of each step, the Mapping from each to the next
 * being the transform of the earlier step. A celestial frame becomes a SkyFrame, whose axes are in
 * radians where the frame's are in degrees, so the transform of a step is joined to the scaling between
 * the two. Any other frame becomes a basic Frame.
 */
// C: yamlchan.c ReadWcs, ReadStep, ReadFrame, ReadCelestialFrame, ReadBaseFrame and GetUCD.
final class YamlAsdfFrames {

    private YamlAsdfFrames() {}

    /** A frame, and the Mapping from the values of its axes in ASDF to those of the Frame, or null. */
    private static final class Axes {
        final Frame frame;
        final Mapping map;

        Axes(Frame frame, Mapping map) {
            this.frame = frame;
            this.map = map;
        }
    }

    /** What a step gives: its frame, and the Mapping from it to that of the next step, or null. */
    private static final class Step {
        final Axes axes;
        final YamlAsdfReader.Nested map;

        Step(Axes axes, YamlAsdfReader.Nested map) {
            this.axes = axes;
            this.map = map;
        }
    }

    /** Checks that {@code km} is of the class {@code cls}, called {@code what} in the error. */
    // C's message names another class of Channel.
    private static void expectInternal(KeyMap km, String cls, String what) {
        if (!YamlAsdfClass.isA(km, cls)) {
            throw YamlAsdfClass.error(
                    km,
                    AstException.AST__INTER,
                    "astRead(StcChan)",
                    found -> "Expected KeyMap to hold an ASDF " + what + " but got a " + found
                            + " (internal AST programming error).");
        }
    }

    /** The FrameSet that the {@code wcs} object {@code km} describes. */
    static FrameSet readWcs(YamlAsdfReader reader, KeyMap km) {
        try {
            return wcs(reader, km);
        } catch (AstException e) {
            throw YamlAsdfReader.inContext(e, "wcs");
        }
    }

    // C: yamlchan.c ReadWcs.
    private static FrameSet wcs(YamlAsdfReader reader, KeyMap km) {
        expectInternal(km, "wcs", "WCS");
        String name = YamlAsdfGet.get0C(km, "name", false, null);
        String called = FitsCard.chrLen(name) > 0 ? " named '" + name + "'" : "";
        AstObject[] steps = km.mapLength("steps") > 0 ? km.mapGet1A("steps") : null;
        if (steps == null) {
            throw YamlAsdfReader.error(AstException.AST__BASDF, "ASDF 'wcs' object" + called + " contains no steps.");
        }

        Step step = readStep(reader, (KeyMap) steps[0], steps.length > 1, 0);
        FrameSet result = new FrameSet(step.axes.frame);
        // Text after a newline in the name is another setting, as C's "ID=%s" makes it.
        result.vset(reader.preserveName ? "Ident=" : "ID=", name);
        for (int i = 1; i < steps.length; i++) {
            YamlAsdfReader.Nested map = step.map;
            Step next = readStep(reader, (KeyMap) steps[i], i < steps.length - 1, map.map.getNout());
            Mapping total = map.map;
            if (next.axes.map != null) {
                YamlAsdfReader.Size.wrap(map.size, YamlAsdfReader.Size.of(next.axes.map));
                total = YamlAsdfReader.series(total, next.axes.map);
            }
            // Only the unit conversions, which are flagged for it, are merged into their neighbours, so
            // that the Mapping keeps the structure of the transform.
            total.setRestrictedSimplify(true);
            reader.simplifying((KeyMap) steps[i - 1], total);
            result.addFrame(FrameSet.AST__CURRENT, YamlAsdfReader.Nested.leaf(total.simplify()).map, next.axes.frame);
            step = next;
        }
        if (step.map != null) {
            throw YamlAsdfReader.error(
                    AstException.AST__BASDF,
                    called.isEmpty()
                            ? "The final step in an ASDF 'wcs' object contained an unrequired mapping."
                            : "The final step in ASDF 'wcs' object" + called + " contained an unrequired mapping.");
        }
        return result;
    }

    /**
     * The step {@code km} of a {@code wcs}, whose transform is required if {@code report}. Its frame has
     * {@code naxHint} axes, or an unknown number if that is zero, when there is no transform to say how
     * many.
     */
    private static Step readStep(YamlAsdfReader reader, KeyMap km, boolean report, int naxHint) {
        try {
            return step(reader, km, report, naxHint);
        } catch (AstException e) {
            throw YamlAsdfReader.inContext(e, "step");
        }
    }

    // C: yamlchan.c ReadStep.
    private static Step step(YamlAsdfReader reader, KeyMap km, boolean report, int naxHint) {
        expectInternal(km, "step", "step");
        KeyMap transform = null;
        // A null in the document is held as the string "null", so what is not a mapping is no transform.
        if (!km.mapHasKey("transform") || km.mapType("transform") == KeyMap.AST__OBJECTTYPE) {
            transform = YamlAsdfGet.get0A(km, "transform", !report, "transform");
        } else if (report) {
            throw YamlAsdfGet.notFound(km, "transform");
        }
        YamlAsdfReader.Nested map = transform == null ? null : reader.readTransform(transform);
        Axes axes = readFrame(YamlAsdfGet.get0A(km, "frame", false, "frame"), map == null ? naxHint : map.map.getNin());
        if (axes.map != null && map != null) {
            // The CmpMap records the direction its component has when it is made, and keeps using it that way
            // when the component is inverted again.
            axes.map.invert();
            map = new YamlAsdfReader.Nested(
                    YamlAsdfReader.series(axes.map, map.map),
                    YamlAsdfReader.Size.wrap(YamlAsdfReader.Size.of(axes.map), map.size));
            axes.map.invert();
        }
        return new Step(axes, map);
    }

    /** The Frame that {@code km} describes, of {@code nax} axes, or an unknown number if that is zero. */
    private static Axes readFrame(KeyMap km, int nax) {
        try {
            YamlAsdfClass.expect(km, "frame", cls -> "Expected KeyMap to hold a frame but got a " + cls);
            return YamlAsdfClass.isA(km, "celestial_frame")
                    ? readCelestialFrame(km)
                    : new Axes(basicFrame(km, nax), null);
        } catch (AstException e) {
            throw YamlAsdfReader.inContext(e, "frame");
        }
    }

    /** Refuses a frame of more axes than a document has need to give a frame without listing them. */
    private static void checkFrameAxes(int naxes) {
        if (naxes > YamlAsdfReader.MAX_YAML_FRAME_AXES) {
            throw YamlAsdfReader.error(
                    AstException.AST__YAML,
                    "A frame with more than " + YamlAsdfReader.MAX_YAML_FRAME_AXES + " axes cannot be read.");
        }
    }

    // C: yamlchan.c ReadFrame, for a frame that is not a celestial one.
    private static Frame basicFrame(KeyMap km, int nax) {
        // The class is looked at itself, to refuse the subclasses of frame that cannot be read.
        String cls = YamlAsdfClass.of(km);
        if (!cls.contains("/frame")) {
            throw YamlAsdfReader.error(
                    AstException.AST__BYAML,
                    "The supplied ASDF wcs contains a '" + cls
                            + "' obect, which is not yet supported by the AST library."); // codespell:ignore obect
        }
        String name = YamlAsdfGet.get0C(km, "name", true, null);

        // Once one property gives the number of axes, each later one must have that many values, which a
        // negative "mxdim" asks for.
        int mxdim = 0;
        for (String key : new String[] {"axes_order", "axes_names", "unit", "axis_physical_types"}) {
            mxdim = Math.max(mxdim, km.mapLength(key));
        }
        int ndim = 0;
        int[] order = YamlAsdfGet.get1I(km, "axes_order", true, mxdim);
        if (order != null) {
            ndim = order.length;
            mxdim = -ndim;
        }
        String[] names = YamlAsdfGet.get1C(km, "axes_names", true, mxdim);
        if (names != null) {
            ndim = names.length;
            mxdim = -ndim;
        }
        String[] units = YamlAsdfGet.get1C(km, "unit", true, mxdim);
        if (units != null) {
            ndim = units.length;
            mxdim = -ndim;
        }
        String[] types = YamlAsdfGet.get1C(km, "axis_physical_types", true, mxdim);
        if (types != null) {
            ndim = types.length;
            mxdim = -ndim;
        }

        // Failing those the "naxes" property gives it, which is not in the schema but gwcs writes, or the
        // class.
        if (mxdim >= 0 && km.mapHasKey("naxes")) {
            ndim = YamlAsdfGet.get0I(km, "naxes", false, 0);
            if (ndim < 0) {
                throw YamlAsdfReader.error(
                        AstException.AST__BASDF, "The number of axes in an ASDF frame (" + ndim + ") is negative.");
            }
            checkFrameAxes(ndim);
            mxdim = -ndim;
        } else if (mxdim >= 0 && nax == 0 && cls.contains("/frame2d-")) {
            ndim = 2;
            mxdim = -ndim;
        }
        if (mxdim >= 0) {
            checkFrameAxes(nax);
            ndim = nax;
        } else if (ndim != nax && nax > 0) {
            throw YamlAsdfReader.error(
                    AstException.AST__BASDF,
                    "The number of axes in the " + (name == null ? "supplied ASDF" : "ASDF '" + name + "'") + " frame ("
                            + ndim + ") is wrong - expected " + nax + ".");
        }

        Frame result = new Frame(ndim);
        if (name != null) {
            result.setDomain(name);
        }
        for (int i = 0; i < ndim; i++) {
            if (names != null) {
                result.setSymbol(i + 1, names[i]);
            }
            if (units != null) {
                result.setUnit(i + 1, units[i]);
            }
            if (types != null) {
                result.setLabel(i + 1, types[i]);
            } else if (names != null) {
                result.setLabel(i + 1, names[i]);
            }
        }
        return result;
    }

    /**
     * The SkyFrame that the celestial frame {@code km} describes, and the Mapping from the values of its
     * axes to radians, or null if they are in radians. The axes of the SkyFrame are swapped if the
     * physical types give latitude first.
     */
    private static Axes readCelestialFrame(KeyMap km) {
        try {
            YamlAsdfClass.expect(km, "celestial_frame", cls -> "Expected KeyMap to hold a frame but got a " + cls);
            SkyFrame result = new SkyFrame();
            int system = readBaseFrame(YamlAsdfGet.get0A(km, "reference_frame", false, "baseframe"), result);
            Mapping map = toRadians(YamlAsdfGet.get1C(km, "unit", false, -2));
            String[] types = YamlAsdfGet.get1C(km, "axis_physical_types", false, -2);
            String[] ucd = getUcd(system);
            if (ucd == null) {
                throw YamlAsdfReader.error(
                        AstException.AST__BASDF,
                        "The supplied ASDF celestial_frame has an unsupported system (" + result.systemString(system)
                                + ").");
            }
            if (types[0].equals(ucd[1]) && types[1].equals(ucd[0])) {
                result.permAxes(new int[] {2, 1});
            } else if (!types[0].equals(ucd[0]) || !types[1].equals(ucd[1])) {
                throw YamlAsdfReader.error(
                        AstException.AST__BASDF,
                        "The supplied ASDF " + result.systemString(system)
                                + " celestial_frame unexpected axis types '" + types[0] + "' and '" + types[1]
                                + "' (expected " + ucd[0] + " and " + ucd[1] + ").");
            }
            return new Axes(result, map);
        } catch (AstException e) {
            throw YamlAsdfReader.inContext(e, "celestial_frame");
        }
    }

    /** The Mapping from two axes with the units {@code units} to radians, or null if both are in radians. */
    // C: yamlchan.c ReadCelestialFrame, which gives "arcsec" the factor of "arcmin". For "rad" it sets no
    // factor, and uses the unset one if the other axis is scaled; there is then no value to read.
    private static Mapping toRadians(String[] units) {
        double[] scale = new double[2];
        int nrad = 0;
        for (int i = 0; i < 2; i++) {
            switch (units[i]) {
                case "deg":
                    scale[i] = YamlAsdfReader.DD2R;
                    break;
                case "arcmin":
                case "arcsec":
                    scale[i] = YamlAsdfReader.DD2R / 60.0;
                    break;
                case "rad":
                    nrad++;
                    break;
                default:
                    throw YamlAsdfReader.error(
                            AstException.AST__BASDF,
                            "The supplied ASDF celestial_frame uses unsupported unit '" + units[i] + "' on axis "
                                    + (i + 1) + ".");
            }
        }
        if (nrad == 2) {
            return null;
        }
        if (nrad == 1) {
            throw YamlAsdfReader.error(
                    AstException.AST__BASDF,
                    "The supplied ASDF celestial_frame uses unit 'rad' on axis " + ("rad".equals(units[0]) ? 1 : 2)
                            + " and a scaled unit on the other, which this port does not read.");
        }
        Mapping map = scale[0] == scale[1] ? new ZoomMap(2, scale[0]) : new MatrixMap(2, 2, scale);
        map.setAllowSimplify(true);
        return map;
    }

    /**
     * Sets the System of {@code frm} from the astropy reference frame {@code km}, with the position of
     * the observer, the epoch and the equinox that the system uses, and gives the System.
     */
    // C: yamlchan.c ReadBaseFrame.
    private static int readBaseFrame(KeyMap km, SkyFrame frm) {
        try {
            YamlAsdfClass.expect(km, "baseframe", cls -> "Expected KeyMap to hold a baseframe but got a " + cls);
            int system = system(km);
            frm.setSystemValue(system);
            KeyMap attributes = YamlAsdfGet.get0A(km, "frame_attributes", false, null);
            boolean fk4 = system == SkyFrame.AST__FK4 || system == SkyFrame.AST__FK4_NO_E;
            if (system == SkyFrame.AST__AZEL) {
                YamlAsdfValues.readEarthLocation(
                        YamlAsdfGet.get0A(attributes, "location", false, "earthlocation"), frm);
            }
            if (fk4 || system == SkyFrame.AST__AZEL) {
                frm.setEpochMjd(YamlAsdfValues.getTime(attributes, "obstime", frm));
            }
            if (fk4 || system == SkyFrame.AST__FK5 || system == SkyFrame.AST__ECLIPTIC) {
                frm.setEquinoxMjd(YamlAsdfValues.getTime(attributes, "equinox", frm));
            }
            return system;
        } catch (AstException e) {
            throw YamlAsdfReader.inContext(e, "base_frame");
        }
    }

    /** The System of the astropy reference frame {@code km}. */
    private static int system(KeyMap km) {
        String[] names = {
            "icrs", "fk4", "fk4noeterms", "fk5", "galactic", "supergalactic", "barycentricmeanecliptic", "altaz"
        };
        int[] systems = {
            SkyFrame.AST__ICRS,
            SkyFrame.AST__FK4,
            SkyFrame.AST__FK4_NO_E,
            SkyFrame.AST__FK5,
            SkyFrame.AST__GALACTIC,
            SkyFrame.AST__SUPERGALACTIC,
            SkyFrame.AST__ECLIPTIC,
            SkyFrame.AST__AZEL
        };
        for (int i = 0; i < names.length; i++) {
            if (YamlAsdfClass.isA(km, names[i])) {
                return systems[i];
            }
        }
        throw YamlAsdfClass.error(
                km,
                AstException.AST__BASDF,
                cls -> "The supplied ASDF celestial_frame has an unsupported reference frame (" + cls + ").");
    }

    /** The UCDs of the longitude and latitude axes of a SkyFrame's System, or null if it has none here. */
    // C: yamlchan.c GetUCD.
    static String[] getUcd(int system) {
        switch (system) {
            case SkyFrame.AST__ICRS:
            case SkyFrame.AST__FK4:
            case SkyFrame.AST__FK4_NO_E:
            case SkyFrame.AST__FK5:
            case SkyFrame.AST__GAPPT:
            case SkyFrame.AST__J2000:
                return new String[] {"pos.eq.ra", "pos.eq.dec"};
            case SkyFrame.AST__ECLIPTIC:
                return new String[] {"pos.ecliptic.lon", "pos.ecliptic.lat"};
            case SkyFrame.AST__GALACTIC:
                return new String[] {"pos.galactic.lon", "pos.galactic.lat"};
            case SkyFrame.AST__SUPERGALACTIC:
                return new String[] {"pos.supergalactic.lon", "pos.supergalactic.lat"};
            case SkyFrame.AST__AZEL:
                return new String[] {"pos.az.azi", "pos.az.alt"};
            default:
                return null;
        }
    }
}
