package uk.ac.starlink.ast;

import java.util.function.IntFunction;
import java.util.function.IntPredicate;
import uk.ac.starlink.ast.internal.pal.Pal;

/** The writers of a GWCS: its steps and their frames. */
// C: yamlchan.c WriteFrameSet, WriteAsdfWcs, WriteAsdfStep, WriteFrame, WriteAsdfFrame,
// WriteAsdfCelestialFrame and WriteAsdfBaseFrame.
final class YamlAsdfSteps {

    private YamlAsdfSteps() {}

    /**
     * The GWCS {@code wcs} of the Frames of a FrameSet on the path from its base to its current Frame,
     * or null if any of its steps cannot be written.
     */
    // C: yamlchan.c WriteFrameSet and WriteAsdfWcs.
    static KeyMap writeFrameSet(YamlAsdfWriter w, FrameSet frameset) {
        FrameSet chain = frameset.frameChain();
        KeyMap ret = YamlAsdfTree.startKeyMap(YamlAsdfTree.WCS, false);
        // C takes the name of the chain, which is new, so has neither an Ident nor an ID.
        YamlAsdfTree.store0C(ret, "name", true, "", null);
        int nframe = chain.getNframe();
        AstObject[] steps = new AstObject[nframe];
        boolean ok = true;
        // Every step is written, since a later one may give an error.
        for (int i = 0; i < nframe; i++) {
            boolean last = i == nframe - 1;
            steps[i] = writeStep(
                    w,
                    chain.getFrame(i + 1),
                    last ? null : chain.getMapping(i + 1, i + 2),
                    last ? null : chain.getFrame(i + 2));
            ok &= steps[i] != null;
        }
        if (!ok) {
            return null;
        }
        ret.mapPut1A("steps", steps, null);
        YamlAsdfTree.markSequence(ret, "steps", nframe);
        return ret;
    }

    /**
     * The {@code step} of a Frame and the Mapping to the next, which are both null for the last. A
     * SkyFrame is in degrees in ASDF, so the Mapping is put between scalings of the radians it uses.
     */
    // C: yamlchan.c WriteAsdfStep.
    private static KeyMap writeStep(YamlAsdfWriter w, Frame frame, Mapping map, Frame next) {
        KeyMap kmFrame = writeFrame(frame);
        KeyMap transform = null;
        if (map != null) {
            transform = w.writeWhole(map);
            if (transform == null) {
                return null;
            }
            if (frame instanceof SkyFrame) {
                transform = YamlAsdfMappings.addR2D(w, transform, false, true, 2);
            }
            if (next instanceof SkyFrame) {
                transform = YamlAsdfMappings.addR2D(w, transform, true, false, 2);
            }
            transform = YamlAsdfSimplify.simplify(w, transform);
        }
        if (kmFrame == null) {
            return null;
        }
        KeyMap ret = YamlAsdfTree.startKeyMap(YamlAsdfTree.STEP, false);
        YamlAsdfTree.storeKeyMap(ret, "frame", kmFrame);
        return transform == null ? ret : YamlAsdfTree.storeKeyMap(ret, "transform", transform);
    }

    /** The GWCS frame of {@code frame}, or null if it is neither a SkyFrame nor a basic Frame. */
    static KeyMap writeFrame(Frame frame) {
        if (frame instanceof SkyFrame) {
            return celestialFrame((SkyFrame) frame);
        } else if (frame.getClass() == Frame.class) {
            return basicFrame(frame);
        } else {
            return null;
        }
    }

    /** Stores the value of an attribute of every axis, if it is set for any. */
    private static boolean storeAxes(
            KeyMap km, String key, boolean quote, String tag, int naxes, IntPredicate test, IntFunction<String> get) {
        boolean set = false;
        String[] values = new String[naxes];
        for (int i = 0; i < naxes; i++) {
            set |= test.test(i + 1);
            values[i] = get.apply(i + 1);
        }
        if (set) {
            YamlAsdfTree.store1C(km, key, quote, values, tag);
        }
        return set;
    }

    /**
     * The {@code frame2d} of a basic Frame of two axes, or {@code frame} of any other number.
     *
     * <p>Its name is the Domain in lower case, its axis names are the Symbols, and its physical types the
     * Labels. A frame that has none of these and is not a {@code frame2d} is given its number of axes,
     * which nothing else in it shows.
     */
    // C: yamlchan.c WriteAsdfFrame.
    private static KeyMap basicFrame(Frame frame) {
        int naxes = frame.getNaxes();
        KeyMap ret = YamlAsdfTree.startKeyMap(naxes == 2 ? YamlAsdfTree.FRAME2D : YamlAsdfTree.FRAME, false);
        YamlAsdfTree.store0C(ret, "name", false, CScan.toLower(frame.rawDomain()), null);
        boolean any = storeAxes(ret, "axes_names", false, null, naxes, frame::testSymbol, frame::rawSymbol);
        any |= storeAxes(ret, "unit", false, YamlAsdfTree.UNIT, naxes, frame::testUnit, frame::rawUnit);
        any |= storeAxes(ret, "axis_physical_types", true, null, naxes, frame::testLabel, frame::rawLabel);
        if (naxes != 2 && !any) {
            YamlAsdfTree.store0I(ret, "naxes", naxes);
        }
        return ret;
    }

    /**
     * The {@code celestial_frame} of a SkyFrame, or null if astropy has no reference frame for its
     * System, or the System has no physical types for its axes.
     */
    // C: yamlchan.c WriteAsdfCelestialFrame.
    private static KeyMap celestialFrame(SkyFrame sky) {
        int system = sky.systemValue();
        String[] ucd = YamlAsdfFrames.getUcd(system);
        KeyMap reference = baseFrame(sky, system);
        if (reference == null || ucd == null) {
            return null;
        }
        boolean lonFirst = sky.getLonAxis() == 1;
        KeyMap ret = YamlAsdfTree.startKeyMap(YamlAsdfTree.CELESTIAL_FRAME, false);
        YamlAsdfTree.store0C(ret, "name", false, CScan.toLower(sky.systemString(system)), null);
        YamlAsdfTree.store1C(
                ret, "axes_names", false, lonFirst ? new String[] {"lon", "lat"} : new String[] {"lat", "lon"}, null);
        YamlAsdfTree.storeKeyMap(ret, "reference_frame", reference);
        YamlAsdfTree.store1C(ret, "unit", false, new String[] {"deg", "deg"}, YamlAsdfTree.UNIT);
        YamlAsdfTree.store1C(
                ret,
                "axis_physical_types",
                true,
                lonFirst ? new String[] {ucd[0], ucd[1]} : new String[] {ucd[1], ucd[0]},
                null);
        return ret;
    }

    /** The tag of the astropy reference frame of a SkyFrame's System, or null if it has none. */
    private static String baseFrameTag(int system) {
        switch (system) {
            case SkyFrame.AST__ICRS:
                return YamlAsdfTree.ICRS;
            case SkyFrame.AST__FK4:
                return YamlAsdfTree.FK4;
            case SkyFrame.AST__FK4_NO_E:
                return YamlAsdfTree.FK4_NOETERMS;
            case SkyFrame.AST__FK5:
                return YamlAsdfTree.FK5;
            case SkyFrame.AST__GALACTIC:
                return YamlAsdfTree.GALACTIC;
            case SkyFrame.AST__SUPERGALACTIC:
                return YamlAsdfTree.SUPERGALACTIC;
            case SkyFrame.AST__ECLIPTIC:
                return YamlAsdfTree.ECLIPTIC;
            case SkyFrame.AST__AZEL:
                return YamlAsdfTree.ALTAZ;
            default:
                return null;
        }
    }

    /**
     * The astropy reference frame of a SkyFrame, with the attributes its class has, or null if there is
     * none for its System. These are the place of the observer for {@code altaz}, if it is set; the epoch
     * for {@code altaz} and the FK4 systems, if it is set; and the equinox for the systems that have one,
     * set or not. The times carry the place of the observer too.
     */
    // C: yamlchan.c WriteAsdfBaseFrame.
    private static KeyMap baseFrame(SkyFrame sky, int system) {
        String tag = baseFrameTag(system);
        if (tag == null) {
            return null;
        }
        boolean isFk4 = system == SkyFrame.AST__FK4 || system == SkyFrame.AST__FK4_NO_E;
        boolean isAzel = system == SkyFrame.AST__AZEL;
        KeyMap attributes = YamlAsdfTree.startKeyMap(null, false);
        double[] obsgeo = null;
        if (sky.testObsLat() && sky.testObsLon()) {
            obsgeo = Pal.gd2gc(sky.getObsLonValue(), sky.getObsLatValue(), sky.getObsAlt());
            if (obsgeo == null) {
                // What eraGd2gc gives where it fails.
                obsgeo = new double[3];
            }
            if (isAzel) {
                YamlAsdfTree.storeKeyMap(attributes, "location", YamlAsdfLeaf.earthLocation(obsgeo));
            }
        }
        if ((isFk4 || isAzel) && sky.testEpoch()) {
            YamlAsdfTree.storeKeyMap(attributes, "obstime", YamlAsdfLeaf.time(sky.getEpochMjd(), obsgeo));
        }
        if (isFk4 || system == SkyFrame.AST__FK5 || system == SkyFrame.AST__ECLIPTIC) {
            YamlAsdfTree.storeKeyMap(attributes, "equinox", YamlAsdfLeaf.time(sky.getEquinoxMjd(), obsgeo));
        }
        return YamlAsdfTree.storeKeyMap(YamlAsdfTree.startKeyMap(tag, false), "frame_attributes", attributes);
    }
}
