package uk.ac.starlink.ast;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * The ASDF class of a mapping of a YAML document, and the tests of whether it is of a given class.
 *
 * <p>The class of a mapping is its tag without the prefix of ASDF's or astropy's tags, such as
 * {@code asdf/transform/shift-1.2.0}. A test compares it with the name of a class, ignoring case, and
 * accepts only the major version the reader was written for and, for most classes, minor versions up
 * to a given one.
 */
// C: yamlchan.c GetAsdfClass, IsA, the two MAKE_TEST macros and their invocations, and IsATransform,
// IsASkyProjection and the families under it.
final class YamlAsdfClass {

    /** What {@code printf} writes for a null string, as C's messages show a class it could not find. */
    static final String NULL_TEXT = "(null)";

    /** The name that begins the errors of a read. */
    private static final String READ = "astRead(YamlChan)";

    /** The test of one class: its name in lower case, its major version and a limit on the minor one. */
    static final class KnownClass {
        final String name;
        final int major;
        final int minor;

        KnownClass(String name, int major, int minor) {
            this.name = name;
            this.major = major;
            this.minor = minor;
        }
    }

    /**
     * What a class test gives. C's test of a class whose name matches and whose version it refuses
     * reports an error and is still true, and what a caller then reports depends on both.
     */
    static final class Result {
        final boolean passed;

        /** The error the test reports, or null. */
        final AstException error;

        private Result(boolean passed, AstException error) {
            this.passed = passed;
            this.error = error;
        }

        /** Whether the class passed, for a caller that stops at an error. */
        boolean get() {
            if (error != null) {
                throw error;
            }
            return passed;
        }
    }

    private static final Result YES = new Result(true, null);
    private static final Result NO = new Result(false, null);

    /** The tests of the classes without subclasses, by name. Each refuses a minor version above its own. */
    // C: the invocations of the first MAKE_TEST.
    static final Map<String, KnownClass> LEAVES = knownClasses();

    /** The classes with subclasses. Each refuses a minor version below its own. */
    // C: the invocations of the second MAKE_TEST.
    private static final KnownClass FRAME = new KnownClass("gwcs/frame", 1, 0);

    private static final KnownClass BASEFRAME = new KnownClass("astropy/coordinates/frames/baseframe", 1, 0);

    private static final String[] CONIC = {
        "conic_equal_area", "conic_equidistant", "conic_orthomorphic", "conic_perspective"
    };
    private static final String[] CYLINDRICAL = {
        "cylindrical_equal_area", "cylindrical_perspective", "mercator", "plate_carree"
    };
    private static final String[] HEALPIX = {"healpix", "healpix_polar"};
    private static final String[] PSEUDO_CONIC = {"bonne_equal_area", "polyconic"};
    private static final String[] PSEUDO_CYLINDRICAL = {"hammer_aitoff", "molleweide", "parabolic", "sanson_flamsteed"};
    private static final String[] QUAD_CUBE = {
        "cobe_quad_spherical_cube", "quad_spherical_cube", "tangential_spherical_cube"
    };
    private static final String[] ZENITHAL = {
        "airy",
        "gnomonic",
        "slant_orthographic",
        "slant_zenithal_perspective",
        "stereographic",
        "zenithal_equal_area",
        "zenithal_equidistant",
        "zenithal_perspective"
    };
    private static final String[] TRANSFORM = {
        "identity",
        "scale",
        "multiplyscale",
        "remap_axes",
        "shift",
        "compose",
        "concatenate",
        "constant",
        "divide",
        "fix_inputs",
        "affine",
        "rotate2d",
        "rotate_sequence_3d",
        "rotate3d",
        "linear1d",
        "ortho_polynomial",
        "planar2d",
        "polynomial"
    };

    private YamlAsdfClass() {}

    private static void add(Map<String, KnownClass> tests, String name, int major, int minor) {
        tests.put(name, new KnownClass(name, major, minor));
    }

    private static Map<String, KnownClass> knownClasses() {
        Map<String, KnownClass> tests = new LinkedHashMap<>();
        add(tests, "gwcs/wcs", 1, 4);
        add(tests, "gwcs/step", 1, 3);
        add(tests, "gwcs/celestial_frame", 1, 2);
        add(tests, "gwcs/fitswcs_imaging", 1, 0);
        add(tests, "gwcs/frame2d", 1, 2);
        add(tests, "gwcs/spherical_cartesian", 1, 3);
        add(tests, "asdf/transform/identity", 1, 4);
        add(tests, "asdf/transform/scale", 1, 4);
        add(tests, "asdf/transform/multiplyscale", 1, 2);
        add(tests, "asdf/transform/remap_axes", 1, 5);
        add(tests, "asdf/transform/shift", 1, 4);
        add(tests, "asdf/transform/compose", 1, 4);
        add(tests, "asdf/transform/concatenate", 1, 6);
        add(tests, "asdf/transform/constant", 1, 6);
        add(tests, "asdf/transform/divide", 1, 4);
        add(tests, "asdf/transform/fix_inputs", 1, 4);
        add(tests, "asdf/transform/affine", 1, 5);
        add(tests, "asdf/transform/rotate2d", 1, 5);
        add(tests, "asdf/transform/rotate_sequence_3d", 1, 3);
        add(tests, "asdf/transform/rotate3d", 1, 5);
        add(tests, "asdf/transform/linear1d", 1, 2);
        add(tests, "asdf/transform/ortho_polynomial", 1, 2);
        add(tests, "asdf/transform/planar2d", 1, 2);
        add(tests, "asdf/transform/polynomial", 1, 3);
        add(tests, "asdf/transform/conic_equal_area", 1, 5);
        add(tests, "asdf/transform/conic_equidistant", 1, 5);
        add(tests, "asdf/transform/conic_orthomorphic", 1, 5);
        add(tests, "asdf/transform/conic_perspective", 1, 5);
        add(tests, "asdf/transform/cylindrical_equal_area", 1, 5);
        add(tests, "asdf/transform/cylindrical_perspective", 1, 5);
        add(tests, "asdf/transform/mercator", 1, 4);
        add(tests, "asdf/transform/plate_carree", 1, 4);
        add(tests, "asdf/transform/healpix", 1, 4);
        add(tests, "asdf/transform/healpix_polar", 1, 4);
        add(tests, "asdf/transform/bonne_equal_area", 1, 5);
        add(tests, "asdf/transform/polyconic", 1, 4);
        add(tests, "asdf/transform/hammer_aitoff", 1, 4);
        add(tests, "asdf/transform/molleweide", 1, 4);
        add(tests, "asdf/transform/parabolic", 1, 4);
        add(tests, "asdf/transform/sanson_flamsteed", 1, 4);
        add(tests, "asdf/transform/cobe_quad_spherical_cube", 1, 4);
        add(tests, "asdf/transform/quad_spherical_cube", 1, 4);
        add(tests, "asdf/transform/tangential_spherical_cube", 1, 4);
        add(tests, "asdf/transform/airy", 1, 4);
        add(tests, "asdf/transform/gnomonic", 1, 4);
        add(tests, "asdf/transform/slant_orthographic", 1, 4);
        add(tests, "asdf/transform/slant_zenithal_perspective", 1, 4);
        add(tests, "asdf/transform/stereographic", 1, 4);
        add(tests, "asdf/transform/zenithal_equal_area", 1, 4);
        add(tests, "asdf/transform/zenithal_equidistant", 1, 4);
        add(tests, "asdf/transform/zenithal_perspective", 1, 5);
        add(tests, "astropy/coordinates/frames/fk4", 1, 2);
        add(tests, "astropy/coordinates/frames/fk4noeterms", 1, 2);
        add(tests, "astropy/coordinates/frames/fk5", 1, 2);
        add(tests, "astropy/coordinates/frames/ecliptic", 1, 0);
        add(tests, "astropy/coordinates/frames/barycentricmeanecliptic", 1, 0);
        add(tests, "astropy/coordinates/frames/altaz", 1, 0);
        add(tests, "astropy/coordinates/frames/galactic", 1, 2);
        add(tests, "astropy/coordinates/frames/supergalactic", 1, 0);
        add(tests, "astropy/coordinates/frames/icrs", 1, 3);
        add(tests, "asdf/time/time", 1, 4);
        add(tests, "astropy/coordinates/earthlocation", 1, 2);
        add(tests, "asdf/unit/quantity", 1, 3);
        add(tests, "asdf/core/ndarray", 1, 2);
        return Collections.unmodifiableMap(tests);
    }

    /**
     * The ASDF class of the mapping {@code km}, or an empty string for a sequence or a mapping without
     * a tag.
     *
     * @throws AstException with status {@code AST__BASDF} for a tag of another authority
     */
    // C: yamlchan.c GetAsdfClass.
    static String of(KeyMap km) {
        String cls = km.mapGet0C(YamlTree.ASDF_CLASS);
        if (cls == null) {
            throw Ast.err(
                    AstException.AST__INTER, READ + ": No ASDFclass found in KeyMap (internal AST programming error)");
        }
        if (FitsCard.chrLen(cls) == 0) {
            throw Ast.err(
                    AstException.AST__INTER,
                    READ + ": Blank ASDFclass found in KeyMap (internal AST programming error)");
        }
        if (YamlTree.ANON_TYPE.equals(cls) || YamlTree.SEQ_TYPE.equals(cls)) {
            return "";
        }
        if (cls.startsWith(YamlTree.STSCI_TAG)) {
            return cls.substring(YamlTree.STSCI_TAG.length());
        }
        if (cls.startsWith(YamlTree.ASTROPY_TAG)) {
            return cls.substring(YamlTree.ASTROPY_TAG.length());
        }
        throw Ast.err(
                AstException.AST__BASDF,
                READ + ": ASDFclass (" + cls + ") has wrong prefix: should be '" + YamlTree.STSCI_TAG + "...' or '"
                        + YamlTree.ASTROPY_TAG + "...'");
    }

    /** The error {@code text}, given the class of {@code km}, or the error of finding that class followed by it. */
    static AstException error(KeyMap km, int status, UnaryOperator<String> text) {
        return error(km, status, READ, text);
    }

    /** {@link #error(KeyMap, int, UnaryOperator)} for an error that names {@code routine}. */
    static AstException error(KeyMap km, int status, String routine, UnaryOperator<String> text) {
        String cls;
        try {
            cls = of(km);
        } catch (AstException e) {
            return Ast.reportAfter(e, status, routine + ": " + text.apply(NULL_TEXT));
        }
        return Ast.err(status, routine + ": " + text.apply(cls));
    }

    /**
     * Checks, as each of C's readers does first, that {@code km} is of the class {@code cls}.
     *
     * @throws AstException with status {@code AST__BYAML} and {@code text}, given the class found, if it
     *     is not; the error of the test alone if the class matches and its version is refused
     */
    static void expect(KeyMap km, String cls, UnaryOperator<String> text) {
        Result result = test(km, cls);
        if (result.error != null) {
            throw result.passed
                    ? result.error
                    : Ast.reportAfter(result.error, AstException.AST__BYAML, READ + ": " + text.apply(NULL_TEXT));
        }
        if (!result.passed) {
            throw error(km, AstException.AST__BYAML, text);
        }
    }

    /** Whether {@code km} is of the class {@code cls}, or the error of the test. */
    static boolean isA(KeyMap km, String cls) {
        return test(km, cls).get();
    }

    /** Tests whether {@code km} is of the class {@code cls}, one of the names C's {@code IsA} takes. */
    // C: yamlchan.c IsA.
    static Result test(KeyMap km, String cls) {
        String found;
        try {
            found = of(km);
        } catch (AstException e) {
            return new Result(false, e);
        }
        if (found.startsWith("gwcs/")) {
            if ("frame".equals(cls)) {
                return withSubclasses(FRAME, found, "gwcs/", "celestial_frame", "frame2d");
            }
            if ("transform".equals(cls)) {
                return anyLeaf(found, "gwcs/", "spherical_cartesian", "fitswcs_imaging");
            }
            return named("gwcs/", cls, found);
        }
        if (found.startsWith("asdf/transform/")) {
            return testTransform(cls, found);
        }
        for (String section : new String[] {"asdf/time/", "asdf/unit/", "asdf/core/"}) {
            if (found.startsWith(section)) {
                return named(section, cls, found);
            }
        }
        if (found.startsWith("astropy/coordinates/earthlocation-")) {
            return named("astropy/coordinates/", cls, found);
        }
        String frames = "astropy/coordinates/frames/";
        if (found.startsWith(frames)) {
            switch (cls) {
                case "baseframe":
                    return withSubclasses(
                            BASEFRAME,
                            found,
                            frames,
                            "fk4",
                            "fk4noeterms",
                            "fk5",
                            "barycentricmeanecliptic",
                            "ecliptic",
                            "altaz",
                            "galactic",
                            "supergalactic",
                            "icrs");
                case "barycentricmeanecliptic":
                    return anyLeaf(found, frames, "barycentricmeanecliptic", "ecliptic");
                case "ecliptic":
                    // C's IsA has no such name: an ecliptic frame is asked for by the name above.
                    return NO;
                default:
                    return named(frames, cls, found);
            }
        }
        return NO;
    }

    /** The test of {@code found}, a class of ASDF's transforms, for {@code cls}. */
    private static Result testTransform(String cls, String found) {
        String section = "asdf/transform/";
        switch (cls) {
            case "transform":
                Result result = anyLeaf(found, section, TRANSFORM);
                return result == NO ? skyProjection(found) : result;
            case "skyprojection":
                return skyProjection(found);
            case "conic":
                return anyLeaf(found, section, CONIC);
            case "cylindrical":
                return anyLeaf(found, section, CYLINDRICAL);
            case "pseudoconic":
                return anyLeaf(found, section, PSEUDO_CONIC);
            case "pseudocylindrical":
                return anyLeaf(found, section, PSEUDO_CYLINDRICAL);
            case "quadcube":
                return anyLeaf(found, section, QUAD_CUBE);
            case "zenithal":
                return anyLeaf(found, section, ZENITHAL);
            default:
                return named(section, cls, found);
        }
    }

    // C: yamlchan.c IsASkyProjection.
    private static Result skyProjection(String found) {
        List<String[]> families =
                Arrays.asList(CONIC, CYLINDRICAL, HEALPIX, PSEUDO_CONIC, PSEUDO_CYLINDRICAL, QUAD_CUBE, ZENITHAL);
        for (String[] family : families) {
            Result result = anyLeaf(found, "asdf/transform/", family);
            if (result != NO) {
                return result;
            }
        }
        return NO;
    }

    /** The test of {@code found} for the class {@code cls} of {@code section}, which it fails if there is none. */
    private static Result named(String section, String cls, String found) {
        KnownClass leaf = LEAVES.get(section + cls);
        return leaf == null ? NO : versionTest(leaf, found, true);
    }

    /** The first test of the classes {@code names} that {@code found} passes or that gives an error. */
    private static Result anyLeaf(String found, String section, String... names) {
        for (String name : names) {
            Result result = versionTest(LEAVES.get(section + name), found, true);
            if (result != NO) {
                return result;
            }
        }
        return NO;
    }

    // C: the second MAKE_TEST, whose test of the class itself does not check the status that the tests
    // of the subclasses leave, so a class with no version is reported by both.
    private static Result withSubclasses(KnownClass t, String found, String section, String... names) {
        Result result = anyLeaf(found, section, names);
        if (result == NO) {
            return versionTest(t, found, false);
        }
        if (result.error == null || result.passed) {
            return result;
        }
        Result again = versionTest(t, found, false);
        return again.error == null
                ? result
                : new Result(false, Ast.withContext(result.error, again.error.getMsgText()));
    }

    /**
     * Tests the class {@code found} against {@code t}, refusing a minor version {@code above} or else
     * below that of {@code t}.
     */
    // C: the test that both MAKE_TEST macros make.
    private static Result versionTest(KnownClass t, String found, boolean above) {
        int p = found.indexOf('-');
        if (p < 0) {
            return refused(false, found, "has no version number.");
        }
        if (!CScan.toLower(found.substring(0, p)).equals(t.name)) {
            return NO;
        }
        int[] version = new int[3];
        int at = p;
        for (int i = 0; i < version.length; i++) {
            int[] number = at < found.length() && found.charAt(at) == (i == 0 ? '-' : '.')
                    ? CScan.scanIntAt(found, at + 1)
                    : null;
            if (number == null) {
                return refused(true, found, "has unexpected version number format.");
            }
            version[i] = number[0];
            at = number[1];
        }
        if (version[0] != t.major) {
            return refused(
                    true, found, "unsupported major version number " + version[0] + " (should be " + t.major + ").");
        }
        if (above ? version[1] > t.minor : version[1] < t.minor) {
            return refused(
                    true,
                    found,
                    "unsupported minor version number " + version[1] + " (should be at " + (above ? "most " : "least ")
                            + t.minor + ").");
        }
        return YES;
    }

    /**
     * The last part of the name of the class {@code cls}, without its version: {@code shift} of {@code
     * asdf/transform/shift-1.2.0}. The class has a version, after which the version tests allow any
     * text, a {@code /} included.
     */
    static String baseName(String cls) {
        int dash = cls.indexOf('-');
        return cls.substring(cls.lastIndexOf('/', dash) + 1, dash);
    }

    private static Result refused(boolean passed, String found, String why) {
        return new Result(passed, Ast.err(AstException.AST__BASDF, READ + ": ASDF class (" + found + ") " + why));
    }
}
