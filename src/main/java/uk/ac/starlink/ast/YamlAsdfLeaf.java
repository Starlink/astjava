package uk.ac.starlink.ast;

import java.util.Arrays;

/** The writers of the ASDF objects that hold no Mapping but those they are given. */
// C: the WriteAsdf... functions of yamlchan.c.
final class YamlAsdfLeaf {

    /** The most coefficients the table of a {@code polynomial} may hold. */
    // Rust's limit; C's is the memory it can allocate.
    static final int MAX_YAML_WRITE_POLYNOMIAL_VALUES = 1_000_000;

    /**
     * The names of the scalings between radians and degrees, which a {@code concatenate} so named
     * passes on to the transforms it holds.
     */
    static final String DR2D_NAME = "AST__DR2D";

    static final String DD2R_NAME = "AST__DD2R";

    private YamlAsdfLeaf() {}

    /** {@code name} if it is that of a scaling between radians and degrees, and otherwise null. */
    static String scalingName(String name) {
        return DR2D_NAME.equals(name) || DD2R_NAME.equals(name) ? name : null;
    }

    /** An {@code ndarray} that is a list of numbers. */
    // C: yamlchan.c WriteAsdfNdArray, with ndim 1.
    static KeyMap ndArray(double... values) {
        KeyMap ret = YamlAsdfTree.startKeyMap(YamlAsdfTree.NDARRAY, false);
        YamlAsdfTree.store1D(ret, "data", values);
        return ret;
    }

    /** An {@code ndarray} that is a list of rows of {@code ncol} numbers, {@code values} being row by row. */
    // C: yamlchan.c WriteAsdfNdArray, with ndim 2.
    static KeyMap ndArray2D(int ncol, double[] values) {
        KeyMap rows = YamlAsdfTree.startKeyMap(null, true);
        for (int i = 0; i * ncol < values.length; i++) {
            YamlAsdfTree.store1D(rows, "data_" + i, Arrays.copyOfRange(values, i * ncol, (i + 1) * ncol));
        }
        KeyMap ret = YamlAsdfTree.startKeyMap(YamlAsdfTree.NDARRAY, false);
        return YamlAsdfTree.storeKeyMap(ret, "data", rows);
    }

    /** A {@code quantity}: a number with a unit. */
    // C: yamlchan.c WriteAsdfQuantity, with ndim 0.
    static KeyMap quantity(double value, String unit) {
        KeyMap ret = YamlAsdfTree.startKeyMap(YamlAsdfTree.QUANTITY, false);
        YamlAsdfTree.store0D(ret, "value", value);
        YamlAsdfTree.store0C(ret, "unit", false, unit, null);
        return ret;
    }

    /** Stores the place {@code obsgeo}, in metres from the centre of the Earth. */
    private static void storePlace(KeyMap km, double... obsgeo) {
        String[] keys = {"x", "y", "z"};
        for (int i = 0; i < keys.length; i++) {
            YamlAsdfTree.storeKeyMap(km, keys[i], quantity(obsgeo[i], "m"));
        }
    }

    /** An {@code earthlocation} at {@code obsgeo}, in metres from the centre of the Earth. */
    // C: yamlchan.c WriteAsdfEarthLocation.
    static KeyMap earthLocation(double... obsgeo) {
        KeyMap ret = YamlAsdfTree.startKeyMap(YamlAsdfTree.EARTH_LOCATION, false);
        YamlAsdfTree.store0C(ret, "ellipsoid", false, "WGS84", null);
        storePlace(ret, obsgeo);
        return ret;
    }

    /**
     * A {@code time}.
     *
     * @param mjd the time, a TDB Modified Julian Date
     * @param obsgeo the place of the observer, in metres from the centre of the Earth, or null
     */
    // C: yamlchan.c WriteAsdfTime.
    static KeyMap time(double mjd, double... obsgeo) {
        KeyMap ret = YamlAsdfTree.startKeyMap(YamlAsdfTree.TIME, false);
        YamlAsdfTree.store0D(ret, "value", mjd);
        YamlAsdfTree.store0C(ret, "format", false, "mjd", null);
        YamlAsdfTree.store0C(ret, "scale", false, "tdb", null);
        if (obsgeo != null) {
            storePlace(ret, obsgeo);
        }
        return ret;
    }

    // ------------------------------------------------------------------
    // Transforms
    // ------------------------------------------------------------------

    // In each of these, w is the write under way, inverse is the custom inverse of the transform, as for
    // YamlAsdfTree.startTransform, and name is its name, or null. Each gives null if ASDF cannot hold
    // the inverse, or a transform it is given.

    /** An {@code affine} of {@code nin} inputs, with its matrix row by row and its shifts. */
    // C: yamlchan.c WriteAsdfAffine.
    static KeyMap affine(YamlAsdfWriter w, int nin, double[] matrix, double[] shifts, Object inverse, String name) {
        KeyMap ret = YamlAsdfTree.startTransform(w, YamlAsdfTree.AFFINE, name, inverse);
        YamlAsdfTree.storeKeyMap(ret, "matrix", ndArray2D(nin, matrix));
        return YamlAsdfTree.storeKeyMap(ret, "translation", ndArray(shifts));
    }

    /**
     * The transform {@code tag} of the transforms {@code km0} and {@code km1}, or null if either is. The
     * inverse is written after them, and only if both were.
     */
    private static KeyMap pair(YamlAsdfWriter w, String tag, KeyMap km0, KeyMap km1, Object inverse, String name) {
        if (km0 == null || km1 == null) {
            return null;
        }
        KeyMap ret = YamlAsdfTree.startTransform(w, tag, name, inverse);
        if (ret != null) {
            ret.mapPut1A("forward", new AstObject[] {km0, km1}, null);
        }
        return ret;
    }

    /** A {@code compose} that applies {@code first} and then {@code second}, each a MapRef or a KeyMap. */
    // C: yamlchan.c WriteAsdfCompose.
    static KeyMap compose(YamlAsdfWriter w, Object first, Object second, Object inverse, String name) {
        KeyMap km0 = w.transform(first, null);
        KeyMap km1 = w.transform(second, null);
        return pair(w, YamlAsdfTree.COMPOSE, km0, km1, inverse, name);
    }

    /**
     * A {@code concatenate} that applies {@code first} to the first inputs and {@code second} to the
     * rest, each a MapRef or a KeyMap. If it is named as a scaling between radians and degrees, so are the
     * transforms of the MapRefs.
     */
    // C: yamlchan.c WriteAsdfConcatenate.
    static KeyMap concatenate(YamlAsdfWriter w, Object first, Object second, Object inverse, String name) {
        KeyMap km0 = w.transform(first, scalingName(name));
        KeyMap km1 = w.transform(second, scalingName(name));
        return pair(w, YamlAsdfTree.CONCATENATE, km0, km1, inverse, name);
    }

    /** A {@code divide}: the output of {@code a} over that of {@code b}, neither having its own inverse. */
    // C: yamlchan.c WriteAsdfDivide.
    static KeyMap divide(
            YamlAsdfWriter w, YamlAsdfWriter.MapRef a, YamlAsdfWriter.MapRef b, Object inverse, String name) {
        KeyMap km0 = w.writeMapping(withoutInverse(a), null, null);
        KeyMap km1 = w.writeMapping(withoutInverse(b), null, null);
        return pair(w, YamlAsdfTree.DIVIDE, km0, km1, inverse, name);
    }

    private static YamlAsdfWriter.MapRef withoutInverse(YamlAsdfWriter.MapRef ref) {
        return ref.proxy == YamlAsdfWriter.Proxy.UNSET
                ? new YamlAsdfWriter.MapRef(ref.map, YamlAsdfWriter.Proxy.NO_INV)
                : ref;
    }

    /** A {@code constant} of {@code nin} inputs. */
    // C: yamlchan.c WriteAsdfConstant.
    static KeyMap constant(YamlAsdfWriter w, int nin, double value, Object inverse, String name) {
        KeyMap ret = YamlAsdfTree.startTransform(w, YamlAsdfTree.CONSTANT, name, inverse);
        YamlAsdfTree.store0D(ret, "value", value);
        YamlAsdfTree.store0I(ret, "dimensions", nin);
        return ret;
    }

    /** An {@code identity} of {@code naxes} axes. */
    // C: yamlchan.c WriteAsdfIdentity.
    static KeyMap identity(YamlAsdfWriter w, int naxes, Object inverse, String name) {
        KeyMap ret = YamlAsdfTree.startTransform(w, YamlAsdfTree.IDENTITY, name, inverse);
        YamlAsdfTree.store0I(ret, "n_dims", naxes);
        return ret;
    }

    /**
     * A {@code polynomial} for one output of a PolyMap, or an {@code ortho_polynomial} for one of a
     * ChebyMap.
     *
     * <p>Its coefficients are a table of every power of the inputs up to the highest used: a row for each
     * power of the first input, or a list if there is one input. It has at least two columns, or two
     * elements, so that a row is not taken for a scalar.
     *
     * @param nin the number of inputs, 1 or 2
     * @param iout the output, from 0
     * @param coeffs the coefficients of every output, as {@link PolyMap#polyCoeffs} gives them
     * @param domain the lower and upper bounds of a ChebyMap's inputs, or null for a PolyMap
     * @return the KeyMap, or null also if there are two inputs and the output has no coefficients
     * @throws AstException with status {@code AST__YAML} if the table would be too large
     */
    // C: yamlchan.c WriteAsdfPolynomial.
    static KeyMap polynomial(
            YamlAsdfWriter w, int nin, int iout, double[] coeffs, double[][] domain, Object inverse, String name) {
        int stride = 2 + nin;
        double maxPower0 = -1.0;
        double maxPower1 = -1.0;
        for (int i = 0; i < coeffs.length; i += stride) {
            if (coeffs[i + 1] == iout + 1) {
                maxPower0 = Math.max(maxPower0, coeffs[i + 2]);
                maxPower1 = nin > 1 ? Math.max(maxPower1, coeffs[i + 3]) : maxPower1;
            }
        }
        double rows = nin == 1 ? Math.max(maxPower0 + 1.0, 2.0) : maxPower0 + 1.0;
        double columns = nin == 1 ? 1.0 : Math.max(maxPower1 + 1.0, 2.0);
        if (rows * columns > MAX_YAML_WRITE_POLYNOMIAL_VALUES) {
            throw Ast.err(
                    AstException.AST__YAML,
                    "astWrite(YamlChan): A polynomial whose table of coefficients would hold more than "
                            + MAX_YAML_WRITE_POLYNOMIAL_VALUES + " values cannot be written.");
        }
        int ncol = (int) columns;
        double[] table = new double[((int) rows) * ncol];
        if (table.length == 0) {
            return null;
        }
        for (int i = 0; i < coeffs.length; i += stride) {
            if (coeffs[i + 1] == iout + 1) {
                int row = (int) coeffs[i + 2];
                table[nin == 1 ? row : row * ncol + (int) coeffs[i + 3]] = coeffs[i];
            }
        }
        KeyMap ret = YamlAsdfTree.startTransform(
                w, domain == null ? YamlAsdfTree.POLYNOMIAL : YamlAsdfTree.ORTHO_POLYNOMIAL, name, inverse);
        if (domain != null) {
            YamlAsdfTree.store0C(ret, "polynomial_type", false, "chebyshev", null);
        }
        ret = YamlAsdfTree.storeKeyMap(ret, "coefficients", nin == 1 ? ndArray(table) : ndArray2D(ncol, table));
        if (domain != null) {
            KeyMap box = YamlAsdfTree.startKeyMap(null, true);
            for (int i = 0; i < nin; i++) {
                YamlAsdfTree.store1D(box, "DOMAIN_" + (i + 1), new double[] {domain[0][i], domain[1][i]});
            }
            YamlAsdfTree.storeKeyMap(ret, "domain", box);
        }
        return ret;
    }

    /** A {@code remap_axes} of {@code nin} inputs, whose output {@code i} is the input {@code mapping[i]}. */
    // C: yamlchan.c WriteAsdfRemapAxes.
    static KeyMap remapAxes(YamlAsdfWriter w, int nin, int[] mapping, Object inverse, String name) {
        KeyMap ret = YamlAsdfTree.startTransform(w, YamlAsdfTree.REMAP_AXES, name, inverse);
        YamlAsdfTree.store0I(ret, "n_inputs", nin);
        YamlAsdfTree.store1I(ret, "mapping", mapping);
        return ret;
    }

    /** A {@code rotate3d} by Euler angles in degrees, about the x, z and x axes. */
    // C: yamlchan.c WriteAsdfRotate3d.
    static KeyMap rotate3D(YamlAsdfWriter w, double[] angles, Object inverse, String name) {
        KeyMap ret = YamlAsdfTree.startTransform(w, YamlAsdfTree.ROTATE3D, name, inverse);
        YamlAsdfTree.store0D(ret, "phi", angles[0]);
        YamlAsdfTree.store0D(ret, "theta", angles[1]);
        YamlAsdfTree.store0D(ret, "psi", angles[2]);
        YamlAsdfTree.store0C(ret, "direction", false, "xzx", null);
        return ret;
    }

    /** A {@code scale}. */
    // C: yamlchan.c WriteAsdfScale.
    static KeyMap scale(YamlAsdfWriter w, double factor, Object inverse, String name) {
        KeyMap ret = YamlAsdfTree.startTransform(w, YamlAsdfTree.SCALE, name, inverse);
        YamlAsdfTree.store0D(ret, "factor", factor);
        return ret;
    }

    /** A {@code shift}. */
    // C: yamlchan.c WriteAsdfShift.
    static KeyMap shift(YamlAsdfWriter w, double offset, Object inverse, String name) {
        KeyMap ret = YamlAsdfTree.startTransform(w, YamlAsdfTree.SHIFT, name, inverse);
        YamlAsdfTree.store0D(ret, "offset", offset);
        return ret;
    }

    /** A {@code spherical_cartesian}, in the direction {@code toCartesian} says. */
    // C: yamlchan.c WriteAsdfSphericalCartesian.
    static KeyMap sphericalCartesian(YamlAsdfWriter w, boolean toCartesian, Object inverse, String name) {
        KeyMap ret = YamlAsdfTree.startTransform(w, YamlAsdfTree.SPHERICAL_CARTESIAN, name, inverse);
        String type = toCartesian ? "spherical_to_cartesian" : "cartesian_to_spherical";
        YamlAsdfTree.store0C(ret, "transform_type", false, type, null);
        return ret;
    }

    // ------------------------------------------------------------------
    // Projections
    // ------------------------------------------------------------------

    /** An ASDF projection: its tag, and its parameters in the order they are written. */
    static final class Projection {
        final String tag;

        /** The names of the parameters. */
        final String[] keys;

        /** For each, the {@code m} of the {@code PVi_m} of the latitude axis that gives it. */
        final int[] m;

        Projection(String tag, String[] keys, int... m) {
            this.tag = "asdf/transform/" + tag;
            this.keys = keys;
            this.m = m;
        }

        Projection(String tag) {
            this(tag, new String[0]);
        }
    }

    /**
     * The ASDF projection of a WcsMap of the type {@code type}, or null if there is none.
     *
     * <p>C stores the parameters in a KeyMap with no SortBy, and writes them in the order of its hash
     * table: by the hash of the name, and the last stored first where those agree. That is their order
     * here.
     */
    // C: yamlchan.c WcsMapAsdfClass.
    static Projection projection(int type) {
        String[] conic = {"sigma", "delta"};
        switch (type) {
            case WcsMap.AST__TAN:
                return new Projection("gnomonic-1.2.0");
            case WcsMap.AST__AIR:
                return new Projection("airy-1.2.0", new String[] {"theta_b"}, 1);
            case WcsMap.AST__SIN:
                return new Projection("slant_orthographic-1.2.0", new String[] {"xi", "eta"}, 1, 2);
            case WcsMap.AST__SZP:
                return new Projection(
                        "slant_zenithal_perspective-1.2.0", new String[] {"phi0", "mu", "theta0"}, 2, 1, 3);
            case WcsMap.AST__STG:
                return new Projection("stereographic-1.2.0");
            case WcsMap.AST__ZEA:
                return new Projection("zenithal_equal_area-1.2.0");
            case WcsMap.AST__ARC:
                return new Projection("zenithal_equidistant-1.2.0");
            case WcsMap.AST__AZP:
                return new Projection("zenithal_perspective-1.3.0", new String[] {"mu", "gamma"}, 1, 2);
            case WcsMap.AST__HPX:
                return new Projection("healpix-1.2.0", new String[] {"X", "H"}, 2, 1);
            case WcsMap.AST__XPH:
                return new Projection("healpix_polar-1.2.0");
            case WcsMap.AST__COE:
                return new Projection("conic_equal_area-1.3.0", conic, 1, 2);
            case WcsMap.AST__COD:
                return new Projection("conic_equidistant-1.3.0", conic, 1, 2);
            case WcsMap.AST__COO:
                return new Projection("conic_orthomorphic-1.3.0", conic, 1, 2);
            case WcsMap.AST__COP:
                return new Projection("conic_perspective-1.3.0", conic, 1, 2);
            case WcsMap.AST__CEA:
                return new Projection("cylindrical_equal_area-1.3.0", new String[] {"lambda"}, 1);
            case WcsMap.AST__CYP:
                return new Projection("cylindrical_perspective-1.3.0", new String[] {"lambda", "mu"}, 2, 1);
            case WcsMap.AST__MER:
                return new Projection("mercator-1.2.0");
            case WcsMap.AST__CAR:
                return new Projection("plate_carree-1.2.0");
            case WcsMap.AST__BON:
                return new Projection("bonne_equal_area-1.3.0", new String[] {"theta1"}, 1);
            case WcsMap.AST__PCO:
                return new Projection("polyconic-1.2.0");
            case WcsMap.AST__AIT:
                return new Projection("hammer_aitoff-1.2.0");
            case WcsMap.AST__MOL:
                return new Projection("molleweide-1.2.0");
            case WcsMap.AST__PAR:
                return new Projection("parabolic-1.2.0");
            case WcsMap.AST__SFL:
                return new Projection("sanson_flamsteed-1.2.0");
            case WcsMap.AST__CSC:
                return new Projection("cobe_quad_spherical_cube-1.2.0");
            case WcsMap.AST__QSC:
                return new Projection("quad_spherical_cube-1.2.0");
            case WcsMap.AST__TSC:
                return new Projection("tangential_spherical_cube-1.2.0");
            default:
                return null;
        }
    }

    /**
     * The projection of a WcsMap, without a tag or parameters if ASDF has none of its type. A WcsMap goes
     * from the sky to pixels, and an inverted one the other way.
     */
    // C: yamlchan.c WriteAsdfProjection.
    static KeyMap projection(YamlAsdfWriter w, WcsMap map, Object inverse, String name) {
        Projection proj = projection(map.getWcsType());
        KeyMap ret = YamlAsdfTree.startTransform(w, proj == null ? null : proj.tag, name, inverse);
        YamlAsdfTree.store0C(ret, "direction", false, map.getInvert() ? "pix2sky" : "sky2pix", null);
        if (proj != null) {
            for (int i = 0; i < proj.keys.length; i++) {
                YamlAsdfTree.store0D(ret, proj.keys[i], map.getPV(map.getWcsAxis(2) - 1, proj.m[i]));
            }
        }
        return ret;
    }

    /**
     * A {@code fitswcs_imaging}.
     *
     * @param crpix the reference pixel
     * @param crval the place of the reference pixel on the sky, in degrees
     * @param cdelt the size of a pixel, in degrees
     * @param pc the rotation matrix, row by row
     * @param proj the projection
     */
    // C: yamlchan.c WriteAsdfFitswcsImaging.
    static KeyMap fitswcsImaging(
            YamlAsdfWriter w,
            double[] crpix,
            double[] crval,
            double[] cdelt,
            double[] pc,
            WcsMap proj,
            Object inverse,
            String name) {
        KeyMap ret = YamlAsdfTree.startTransform(w, YamlAsdfTree.FITSWCS_IMAGING, name, inverse);
        YamlAsdfTree.storeKeyMap(ret, "crpix", ndArray(crpix));
        YamlAsdfTree.storeKeyMap(ret, "crval", ndArray(crval));
        YamlAsdfTree.storeKeyMap(ret, "cdelt", ndArray(cdelt));
        YamlAsdfTree.storeKeyMap(ret, "pc", ndArray2D(2, pc));
        return YamlAsdfTree.storeKeyMap(ret, "projection", projection(w, proj, null, null));
    }
}
