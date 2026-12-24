package uk.ac.starlink.ast;

/**
 * The KeyMaps an ASDF write builds: that of an ASDF object, the properties every transform has, the
 * entries that hold values and those that hold other objects, and the tags the writers give.
 *
 * <p>A KeyMap that is null stands for what ASDF cannot hold: storing into it does nothing, and storing
 * it makes the KeyMap it was stored into null too.
 */
// C: yamlchan.c StartAsdfKeyMap, StartAsdfTransform, Store0C, Store1C, Store0D, Store0I, Store1D,
// Store1I, MarkSequence, StoreKeyMap and GetName.
final class YamlAsdfTree {

    // The tags, each without the prefix it is given in full with. Their versions are those C writes,
    // whatever the versions its reader accepts.

    static final String AFFINE = "asdf/transform/affine-1.3.0";
    static final String COMPOSE = "asdf/transform/compose-1.2.0";
    static final String CONCATENATE = "asdf/transform/concatenate-1.2.0";
    static final String CONSTANT = "asdf/transform/constant-1.4.0";
    static final String DIVIDE = "asdf/transform/divide-1.2.0";
    static final String IDENTITY = "asdf/transform/identity-1.2.0";
    static final String ORTHO_POLYNOMIAL = "asdf/transform/ortho_polynomial-1.0.0";
    static final String POLYNOMIAL = "asdf/transform/polynomial-1.2.0";
    static final String REMAP_AXES = "asdf/transform/remap_axes-1.3.0";
    static final String ROTATE3D = "asdf/transform/rotate3d-1.2.0";
    static final String SCALE = "asdf/transform/scale-1.2.0";
    static final String SHIFT = "asdf/transform/shift-1.2.0";
    static final String NDARRAY = "asdf/core/ndarray-1.0.0";
    static final String QUANTITY = "asdf/unit/quantity-1.1.0";
    static final String UNIT = "asdf/unit/unit-1.0.0";
    static final String TIME = "asdf/time/time-1.1.0";
    static final String EARTH_LOCATION = "astropy/coordinates/earthlocation-1.0.0";
    static final String ICRS = "astropy/coordinates/frames/icrs-1.1.0";
    static final String FK4 = "astropy/coordinates/frames/fk4-1.0.0";
    static final String FK4_NOETERMS = "astropy/coordinates/frames/fk4noeterms-1.0.0";
    static final String FK5 = "astropy/coordinates/frames/fk5-1.0.0";
    static final String GALACTIC = "astropy/coordinates/frames/galactic-1.0.0";
    static final String SUPERGALACTIC = "astropy/coordinates/frames/supergalactic-1.0.0";
    static final String ECLIPTIC = "astropy/coordinates/frames/barycentricmeanecliptic-1.0.0";
    static final String ALTAZ = "astropy/coordinates/frames/altaz-1.0.0";
    static final String CELESTIAL_FRAME = "gwcs/celestial_frame-1.0.0";
    static final String FRAME2D = "gwcs/frame2d-1.0.0";
    static final String FRAME = "gwcs/frame-1.0.0";
    static final String STEP = "gwcs/step-1.0.0";
    static final String WCS = "gwcs/wcs-1.0.0";
    static final String FITSWCS_IMAGING = "gwcs/fitswcs_imaging-1.0.0";
    static final String SPHERICAL_CARTESIAN = "gwcs/spherical_cartesian-1.3.0";

    private YamlAsdfTree() {}

    /**
     * A new KeyMap for an ASDF object.
     *
     * @param tag its tag, or null; one that does not start {@code tag:} is given astropy's prefix if it
     *     starts {@code astropy}, and otherwise STScI's
     * @param isSeq whether it is written as a sequence of its values, rather than a mapping
     */
    static KeyMap startKeyMap(String tag, boolean isSeq) {
        KeyMap km = new KeyMap();
        km.setSortBy(KeyMapSort.AGE_DOWN);
        if (tag != null) {
            km.mapPut0C(YamlAsdfEmitter.YAMLTAG, YamlAsdfEmitter.fullTag(tag, true), null);
        }
        if (isSeq) {
            km.mapPut0I(YamlAsdfEmitter.YAMLSEQ, 1, null);
        }
        return km;
    }

    /**
     * A new KeyMap for a transform, holding its {@code name}, if one is given, and then its custom
     * inverse, if one is given.
     *
     * @param tag its tag, or null, as for {@link #startKeyMap}
     * @param inverse null, a {@link YamlAsdfWriter.MapRef} whose forward transformation is the inverse,
     *     or the KeyMap of a transform that is
     * @return the KeyMap, or null if the inverse is a Mapping ASDF cannot hold
     */
    static KeyMap startTransform(YamlAsdfWriter w, String tag, String name, Object inverse) {
        KeyMap ret = startKeyMap(tag, false);
        if (name != null) {
            store0C(ret, "name", false, name, null);
        }
        return inverse == null ? ret : storeKeyMap(ret, "inverse", w.transform(inverse, null));
    }

    /** Stores how the strings of the entry {@code key} are written; their tag is never given astropy's prefix. */
    private static void storeStringStyle(KeyMap km, String key, boolean quote, String tag) {
        if (quote) {
            km.mapPut0I(key + YamlAsdfEmitter.QUOTE_SUFFIX, 1, null);
        }
        if (tag != null) {
            km.mapPut0C(key + YamlAsdfEmitter.TAG_SUFFIX, YamlAsdfEmitter.fullTag(tag, false), null);
        }
    }

    /** Stores a string, single-quoted if {@code quote} and tagged {@code tag} if that is not null. */
    static void store0C(KeyMap km, String key, boolean quote, String value, String tag) {
        if (km != null) {
            km.mapPut0C(key, value, null);
            storeStringStyle(km, key, quote, tag);
        }
    }

    /** Stores a sequence of strings, each written as {@link #store0C} says. */
    static void store1C(KeyMap km, String key, boolean quote, String[] values, String tag) {
        if (km != null) {
            km.mapPut1C(key, values, null);
            markSequence(km, key, values.length);
            storeStringStyle(km, key, quote, tag);
        }
    }

    /** Stores a number. */
    static void store0D(KeyMap km, String key, double value) {
        if (km != null) {
            km.mapPut0D(key, value, null);
        }
    }

    /** Stores an integer. */
    static void store0I(KeyMap km, String key, int value) {
        if (km != null) {
            km.mapPut0I(key, value, null);
        }
    }

    /** Stores a sequence of numbers. */
    static void store1D(KeyMap km, String key, double[] values) {
        if (km != null) {
            km.mapPut1D(key, values, null);
            markSequence(km, key, values.length);
        }
    }

    /** Stores a sequence of integers. */
    static void store1I(KeyMap km, String key, int[] values) {
        if (km != null) {
            km.mapPut1I(key, values, null);
            markSequence(km, key, values.length);
        }
    }

    /** Records that the entry {@code key}, of {@code nval} values, is a sequence even if that is one. */
    static void markSequence(KeyMap km, String key, int nval) {
        if (nval == 1) {
            km.mapPut0I(key + YamlAsdfEmitter.SEQ_SUFFIX, 1, null);
        }
    }

    /** {@code parent} with {@code child} stored in it, or null if either is. */
    static KeyMap storeKeyMap(KeyMap parent, String key, KeyMap child) {
        if (parent == null || child == null) {
            return null;
        }
        parent.mapPut0A(key, child, null);
        return parent;
    }

    /**
     * The {@code name} of the transform of {@code map}, or null if it has none: {@code name} if that is
     * given, and otherwise the Mapping's Ident if the write preserves names, or its ID, if that is set.
     */
    static String getName(YamlAsdfWriter w, String name, Mapping map) {
        if (name != null) {
            return name;
        }
        if (w.preserveName) {
            return map.testAttrib("ident") ? map.rawIdent() : null;
        }
        return map.testAttrib("id") ? map.rawID() : null;
    }
}
