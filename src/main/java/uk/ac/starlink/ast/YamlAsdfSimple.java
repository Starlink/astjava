package uk.ac.starlink.ast;

import static uk.ac.starlink.ast.YamlAsdfReader.DD2R;
import static uk.ac.starlink.ast.YamlAsdfReader.DR2D;
import static uk.ac.starlink.ast.YamlAsdfReader.error;
import static uk.ac.starlink.ast.YamlAsdfReader.inContext;
import static uk.ac.starlink.ast.YamlAsdfReader.series;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import uk.ac.starlink.ast.internal.erfa.Rx;
import uk.ac.starlink.ast.internal.erfa.Ry;
import uk.ac.starlink.ast.internal.erfa.Rz;
import uk.ac.starlink.ast.internal.pal.Pal;

/** The readers of the ASDF transforms that hold no other transform, and of the sky projections. */
// C: yamlchan.c, the function named on each.
final class YamlAsdfSimple {

    /** The most angles a {@code rotate_sequence_3d} may hold. */
    // C: MXANG in ReadRotateSequence3d.
    private static final int MXANG = 100;

    private YamlAsdfSimple() {}

    private static void expect(KeyMap km, String cls) {
        YamlAsdfClass.expect(km, cls, got -> "Expected KeyMap to hold an ASDF " + cls + " but got a " + got);
    }

    /** The number held as the property {@code name}, which must be there. */
    private static double number(KeyMap km, String name) {
        return YamlAsdfGet.get0D(km, name, false, AstObject.AST__BAD);
    }

    /**
     * The index in {@code options} of the option that the string property {@code name} of {@code km}
     * holds, ignoring case and trailing white space, or 0 if the property is absent.
     */
    // C: yamlchan.c GetChoice.
    private static int getChoice(KeyMap km, String name, String... options) {
        String text = YamlAsdfGet.get0C(km, name, true, null);
        if (text == null) {
            return 0;
        }
        for (int i = 0; i < options.length; i++) {
            if (AstObject.chrMatch(options[i], text)) {
                return i;
            }
        }
        throw YamlAsdfClass.error(
                km,
                AstException.AST__BYAML,
                cls -> "Value '" + text + "' for item '" + name + "' in a '" + cls + "' is not supported.");
    }

    // C: yamlchan.c ReadScale.
    static Mapping readScale(KeyMap km) {
        return inContext("scale", () -> {
            expect(km, "scale");
            return new ZoomMap(1, number(km, "factor"));
        });
    }

    // C: yamlchan.c ReadMultiplyScale.
    static Mapping readMultiplyScale(KeyMap km) {
        return inContext("multiply_scale", () -> {
            expect(km, "multiplyscale");
            return new ZoomMap(1, number(km, "factor"));
        });
    }

    // C: yamlchan.c ReadShift.
    static Mapping readShift(KeyMap km) {
        return inContext("shift", () -> {
            expect(km, "shift");
            return new ShiftMap(new double[] {number(km, "offset")});
        });
    }

    /**
     * The PermMap in which each output takes the input its {@code mapping} names, counting from zero. Its
     * inverse is that of the permutation if every input feeds exactly one output.
     */
    // C: yamlchan.c ReadRemapAxes.
    static Mapping readRemapAxes(KeyMap km) {
        return inContext("remap_axes", () -> {
            expect(km, "remap_axes");
            int nin = YamlAsdfGet.get0I(km, "n_inputs", true, 0);
            int[] mapping = YamlAsdfGet.get1I(km, "mapping", false, YamlAsdfValues.MXDIM);
            int[] inperm = new int[YamlAsdfValues.MXDIM];
            Arrays.fill(inperm, -1);
            boolean ok = true;
            int maxin = 0;
            for (int iout = 0; iout < mapping.length; iout++) {
                int iin = mapping[iout];
                if (iin < 0 || iin >= YamlAsdfValues.MXDIM) {
                    throw YamlAsdfClass.error(
                            km,
                            AstException.AST__BYAML,
                            cls -> "Property 'mapping' in a '" + cls + "' holds " + iin
                                    + ", which is not an input axis index from 0 to " + (YamlAsdfValues.MXDIM - 1)
                                    + ".");
                }
                maxin = Math.max(maxin, iin);
                if (inperm[iin] == -1) {
                    inperm[iin] = iout;
                } else {
                    ok = false;
                }
            }
            if (nin == 0) {
                nin = maxin + 1;
            } else if (nin != maxin + 1) {
                ok = false;
            }
            for (int iin = 0; ok && iin < nin; iin++) {
                ok = inperm[iin] != -1;
            }
            return PermMap.fromInternal(nin, ok ? inperm : null, mapping.length, mapping, null);
        });
    }

    /** The PermMap that ignores its inputs, of which there are {@code dimensions}, and gives {@code value}. */
    // C: yamlchan.c ReadConstant.
    static Mapping readConstant(KeyMap km) {
        return inContext("constant", () -> {
            expect(km, "constant");
            double value = number(km, "value");
            int ndim = YamlAsdfGet.get0I(km, "dimensions", false, 0);
            if (ndim < 1 || ndim > Mapping.MXAXES) {
                throw YamlAsdfClass.error(
                        km,
                        AstException.AST__BYAML,
                        cls -> "Property 'dimensions' in a '" + cls + "' holds " + ndim
                                + ", which is not a number of inputs from 1 to " + Mapping.MXAXES + ".");
            }
            // Every input takes the value of an output that does not exist, which is bad.
            int[] inperm = new int[ndim];
            Arrays.fill(inperm, 2);
            return PermMap.fromInternal(ndim, inperm, 1, new int[] {-1}, new double[] {value});
        });
    }

    // C: yamlchan.c ReadLinear1d.
    static Mapping readLinear1d(KeyMap km) {
        return inContext("linear1d", () -> {
            expect(km, "linear1d");
            double slope = number(km, "slope");
            double intercept = number(km, "intercept");
            if (slope == 0.0) {
                throw error(AstException.AST__BYAML, "Supplied ASDF 'linear1d' transform contained a slope of zero.");
            }
            return new WinMap(
                    1, new double[] {0.0}, new double[] {1.0}, new double[] {intercept}, new double[] {slope + intercept
                    });
        });
    }

    // C: yamlchan.c ReadPlanar2d.
    static Mapping readPlanar2d(KeyMap km) {
        return inContext("planar2d", () -> {
            expect(km, "planar2d");
            double[] slopes = {number(km, "slope_x"), number(km, "slope_y")};
            Mapping matrix = new MatrixMap(2, 1, MatrixMap.FULL, slopes);
            return series(matrix, new ShiftMap(new double[] {number(km, "intercept")}));
        });
    }

    /** The 3 by 3 MatrixMap with the matrix {@code m}. */
    static MatrixMap rotation(double[][] m) {
        return new MatrixMap(3, 3, m);
    }

    // C: yamlchan.c ReadRotate2d.
    static Mapping readRotate2d(KeyMap km) {
        return inContext("rotate2d", () -> {
            expect(km, "rotate2d");
            double angle = number(km, "angle") * DD2R;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            return new MatrixMap(2, 2, new double[][] {{cos, -sin}, {sin, cos}});
        });
    }

    /** A ZoomMap of two axes, flagged to be merged into its neighbours by a restricted simplification. */
    private static ZoomMap unitConversion(double factor) {
        ZoomMap map = new ZoomMap(2, factor);
        map.setAllowSimplify(true);
        return map;
    }

    /**
     * The Mapping that turns a (longitude, latitude) in degrees into Cartesian coordinates, applies
     * {@code matrix} and turns them back.
     */
    // C: the chain that ReadRotate3d and ReadRotateSequence3d build, in which one CmpMap is at both ends,
    // inverted between its two uses.
    private static Mapping sphericalRotation(Mapping matrix) {
        SphMap sphmap = new SphMap();
        sphmap.setInvert(true);
        CmpMap ends = series(unitConversion(DD2R), sphmap);
        CmpMap first = series(ends, matrix);
        ends.invert();
        return series(first, ends);
    }

    // C: yamlchan.c ReadRotate3d.
    static Mapping readRotate3d(KeyMap km) {
        return inContext("rotate3d", () -> {
            expect(km, "rotate3d");
            double phi = number(km, "phi");
            double theta = number(km, "theta");
            double psi = number(km, "psi");
            String dir = YamlAsdfGet.get0C(km, "direction", true, "native2celestial");
            if ("native2celestial".equals(dir) || "celestial2native".equals(dir)) {
                return sphericalRotation(fitsRotation(phi, theta, psi, "celestial2native".equals(dir)));
            }
            return sphericalRotation(rotation(Pal.deuler(dir, DD2R * phi, DD2R * theta, DD2R * psi)));
        });
    }

    /**
     * The rotation from native to celestial coordinates, or its inverse, of the FITS-WCS projection whose
     * CRVAL1, CRVAL2 and LONPOLE are the three angles: the MatrixMap of the Mapping that a FitsChan reads.
     */
    // C: the first branch of ReadRotate3d. Without a rotation the Mapping ends at the projection, and the
    // UnitMap that then stands for the matrix has too few axes for the SphMap beside it.
    private static Mapping fitsRotation(double phi, double theta, double psi, boolean invert) {
        FitsChan fc = new FitsChan();
        fc.setFits("CRPIX1", 0.0, null, false);
        fc.setFits("CRPIX2", 0.0, null, false);
        fc.setFits("CDELT1", 1.0, null, false);
        fc.setFits("CDELT2", 1.0, null, false);
        fc.setFits("CTYPE1", "RA---TAN", null, false);
        fc.setFits("CTYPE2", "DEC--TAN", null, false);
        fc.setFits("CRVAL1", phi, null, false);
        fc.setFits("CRVAL2", theta, null, false);
        fc.setFits("LONPOLE", psi, null, false);
        fc.setCard(1);
        FrameSet fs = (FrameSet) fc.read();
        Mapping total = fs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
        List<Mapping> maps = new ArrayList<>();
        total.mapList(true, total.getInvert(), maps, new ArrayList<>());
        int n = maps.size();
        if (n > 0 && maps.get(n - 1) instanceof WcsMap) {
            return new UnitMap(2);
        } else if (n > 2
                && maps.get(n - 1) instanceof SphMap
                && maps.get(n - 2) instanceof MatrixMap
                && maps.get(n - 3) instanceof SphMap) {
            Mapping matrix = maps.get(n - 2);
            if (invert) {
                matrix.invert();
            }
            return matrix;
        } else {
            throw error(
                    AstException.AST__INTER, "unexpected rotate3d mapping sequence (internal AST programming error).");
        }
    }

    /**
     * The matrix of the rotations by {@code angles}, in radians, about the axes that the characters of
     * {@code order} name. One that names no axis gives no rotation, where palDeuler stops at it.
     */
    // C: yamlchan.c Deuler.
    private static double[][] deuler(byte[] order, double[] angles) {
        double[][] matrix = {{1.0, 0.0, 0.0}, {0.0, 1.0, 0.0}, {0.0, 0.0, 1.0}};
        for (int i = 0; i < order.length; i++) {
            switch (order[i]) {
                case 'X':
                case 'x':
                case '1':
                    matrix = Rx.rx(angles[i], matrix);
                    break;
                case 'Y':
                case 'y':
                case '2':
                    matrix = Ry.ry(angles[i], matrix);
                    break;
                case 'Z':
                case 'z':
                case '3':
                    matrix = Rz.rz(angles[i], matrix);
                    break;
                default:
                    break;
            }
        }
        return matrix;
    }

    // C: yamlchan.c ReadRotateSequence3d.
    static Mapping readRotateSequence3d(KeyMap km) {
        return inContext("rotate_sequence_3d", () -> {
            expect(km, "rotate_sequence_3d");
            double[] angles = YamlAsdfGet.get1D(km, "angles", false, MXANG);
            for (int i = 0; i < angles.length; i++) {
                angles[i] *= DD2R;
            }
            String text = YamlAsdfGet.get0C(km, "axes_order", false, null);
            // C counts the bytes of the string.
            byte[] order = text.getBytes(StandardCharsets.UTF_8);
            if (order.length != angles.length) {
                throw error(
                        AstException.AST__BYAML,
                        "Expected " + angles.length + " characters in axes_order ('" + text + "') but got "
                                + order.length + ".");
            }
            Mapping matrix = rotation(deuler(order, angles));
            return getChoice(km, "rotation_type", "cartesian", "spherical") == 0 ? matrix : sphericalRotation(matrix);
        });
    }

    /**
     * The matrix and then the translation of the ASDF {@code affine} transform {@code km}, simplified.
     * The matrix may be a quantity, whose unit is ignored, an ndarray or a sequence of sequences, and the
     * translation a quantity, an ndarray or a sequence of numbers.
     */
    // C: yamlchan.c ReadAffine.
    static Mapping readAffine(YamlAsdfReader reader, KeyMap km) {
        return inContext("affine", () -> {
            expect(km, "affine");
            KeyMap held = YamlAsdfGet.get0A(km, "matrix", false, null);
            YamlAsdfValues.NdArray matrix;
            if (YamlAsdfClass.isA(held, "quantity")) {
                matrix = YamlAsdfValues.getQuantityV(km, "matrix", null, false, 2);
            } else if (YamlAsdfClass.isA(held, "ndarray")) {
                matrix = YamlAsdfValues.readNdArray(held, 2);
            } else {
                matrix = YamlAsdfValues.readSequence(held, "matrix", 2);
            }
            int ndim = matrix == null ? 0 : matrix.dims.length;
            if (ndim != 2) {
                throw error(
                        AstException.AST__BYAML,
                        "The array inside an ASDF affine transform has " + ndim + " dimensions (must be 2).");
            }
            int n = matrix.dims[0];
            if (n != matrix.dims[1]) {
                throw error(
                        AstException.AST__BYAML,
                        "The matrix inside an ASDF affine transform has dimensions (" + n + "," + matrix.dims[1]
                                + ") - matrices must be square.");
            }
            // The MatrixMap finds the inverse of the matrix, in a time that grows as the cube of n.
            reader.checkSimplifiable(km);
            Mapping mm = new MatrixMap(n, n, MatrixMap.FULL, matrix.values);
            Mapping total = series(mm, new ShiftMap(translation(km, n)));
            reader.simplifying(km, total);
            return total.simplify();
        });
    }

    /** The shifts of the {@code translation} of the {@code affine} {@code km}, whose matrix is n by n. */
    // C gives the ShiftMap as many axes as the array read last has on its first axis: none for a single
    // number, and that of the matrix for a bad one, which gives no array.
    private static double[] translation(KeyMap km, int n) {
        if (km.mapType("translation") == KeyMap.AST__DOUBLETYPE) {
            return YamlAsdfGet.get1D(km, "translation", false, YamlAsdfValues.MXDIM);
        }
        KeyMap held = YamlAsdfGet.get0A(km, "translation", false, null);
        YamlAsdfValues.NdArray shifts;
        if (YamlAsdfClass.isA(held, "quantity")) {
            shifts = YamlAsdfValues.getQuantityV(km, "translation", null, false, 1);
        } else if (YamlAsdfClass.isA(held, "ndarray")) {
            shifts = YamlAsdfValues.readNdArray(held, 1);
        } else {
            throw error(
                    AstException.AST__BYAML,
                    "The translation inside an ASDF affine transform is stored in an unsupported way.");
        }
        if (shifts == null) {
            double[] bad = new double[n];
            Arrays.fill(bad, AstObject.AST__BAD);
            return bad;
        }
        return shifts.dims.length == 0 ? new double[0] : shifts.values;
    }

    // C: yamlchan.c ReadSphericalCartesian.
    static Mapping readSphericalCartesian(KeyMap km) {
        return inContext("spherical_cartesian", () -> {
            YamlAsdfClass.expect(
                    km,
                    "spherical_cartesian",
                    got -> "Expected KeyMap to hold a gwcs spherical_cartesian but got a " + got);
            int type = getChoice(km, "transform_type", "spherical_to_cartesian", "cartesian_to_spherical");
            SphMap sphmap = new SphMap();
            if (type == 0) {
                sphmap.invert();
                return series(new ZoomMap(2, DD2R), sphmap);
            }
            return series(sphmap, new ZoomMap(2, DR2D));
        });
    }

    /** A FITS-WCS projection, and the names and defaults of the properties that give PV2_1 and up. */
    private static final class Projection {
        final int type;
        final String[] names;
        final double[] defaults;

        Projection(int type, String[] names, double... defaults) {
            this.type = type;
            this.names = names;
            this.defaults = defaults;
        }

        static Projection of(int type, String... names) {
            return new Projection(type, names, new double[names.length]);
        }
    }

    /** The projection for the ASDF class {@code name}, in lower case, or null if there is none. */
    private static Projection projection(String name) {
        switch (name) {
            case "gnomonic":
                return Projection.of(WcsMap.AST__TAN);
            case "airy":
                return new Projection(WcsMap.AST__AIR, new String[] {"theta_b"}, 90.0);
            case "slant_orthographic":
                return Projection.of(WcsMap.AST__SIN, "xi", "eta");
            case "slant_zenithal_perspective":
                return new Projection(WcsMap.AST__SZP, new String[] {"mu", "phi0", "theta0"}, 0.0, 0.0, 90.0);
            case "stereographic":
                return Projection.of(WcsMap.AST__STG);
            case "zenithal_equal_area":
                return Projection.of(WcsMap.AST__ZEA);
            case "zenithal_equidistant":
                return Projection.of(WcsMap.AST__ARC);
            case "zenithal_perspective":
                return Projection.of(WcsMap.AST__AZP, "mu", "gamma");
            case "healpix":
                return new Projection(WcsMap.AST__HPX, new String[] {"H", "X"}, 4.0, 3.0);
            case "healpix_polar":
                return Projection.of(WcsMap.AST__XPH);
            case "conic_equal_area":
                return Projection.of(WcsMap.AST__COE, "sigma", "delta");
            case "conic_equidistant":
                return Projection.of(WcsMap.AST__COD, "sigma", "delta");
            case "conic_orthomorphic":
                return Projection.of(WcsMap.AST__COO, "sigma", "delta");
            case "conic_perspective":
                return Projection.of(WcsMap.AST__COP, "sigma", "delta");
            case "cylindrical_equal_area":
                return Projection.of(WcsMap.AST__CEA, "lambda");
            case "cylindrical_perspective":
                return Projection.of(WcsMap.AST__CYP, "mu", "lambda");
            case "mercator":
                return Projection.of(WcsMap.AST__MER);
            case "plate_carree":
                return Projection.of(WcsMap.AST__CAR);
            case "bonne_equal_area":
                return Projection.of(WcsMap.AST__BON, "theta1");
            case "polyconic":
                return Projection.of(WcsMap.AST__PCO);
            case "hammer_aitoff":
                return Projection.of(WcsMap.AST__AIT);
            case "molleweide":
                return Projection.of(WcsMap.AST__MOL);
            case "parabolic":
                return Projection.of(WcsMap.AST__PAR);
            case "sanson_flamsteed":
                return Projection.of(WcsMap.AST__SFL);
            case "cobe_quad_spherical_cube":
                return Projection.of(WcsMap.AST__CSC);
            case "quad_spherical_cube":
                return Projection.of(WcsMap.AST__QSC);
            case "tangential_spherical_cube":
                return Projection.of(WcsMap.AST__TSC);
            default:
                return null;
        }
    }

    /**
     * The WcsMap that the ASDF sky projection {@code km} describes, in the direction it gives, with a
     * ZoomMap at either end where {@code degIn} or {@code degOut} asks for degrees in place of radians.
     */
    // C: yamlchan.c ReadSkyProjection, which looks for the name of each class in lower case, after a test
    // of a sky projection that ignores case. For a conic whose name it does not find it reads the
    // parameters first.
    static Mapping readSkyProjection(KeyMap km, boolean degIn, boolean degOut) {
        return inContext("sky_projection", () -> {
            YamlAsdfClass.expect(
                    km, "skyprojection", got -> "Expected KeyMap to hold an ASDF sky projection but got a " + got);
            String cls = YamlAsdfClass.of(km);
            Projection proj = projection(YamlAsdfClass.baseName(cls));
            if (proj == null) {
                if (YamlAsdfClass.isA(km, "conic")) {
                    try {
                        YamlAsdfGet.get0D(km, "sigma", true, 0.0);
                        YamlAsdfGet.get0D(km, "delta", true, 0.0);
                    } catch (AstException e) {
                        throw Ast.reportAfter(
                                e,
                                AstException.AST__BYAML,
                                "astRead(YamlChan): Unsupported or illegal ASDF skyprojection class: "
                                        + YamlAsdfClass.NULL_TEXT);
                    }
                }
                throw error(AstException.AST__BYAML, "Unsupported or illegal ASDF skyprojection class: " + cls);
            }
            double[] pv = new double[proj.names.length];
            for (int i = 0; i < pv.length; i++) {
                pv[i] = YamlAsdfGet.get0D(km, proj.names[i], true, proj.defaults[i]);
            }
            WcsMap wcsmap = new WcsMap(2, proj.type, 1, 2);
            for (int i = 0; i < pv.length; i++) {
                if (pv[i] != AstObject.AST__BAD) {
                    wcsmap.setPV(1, i + 1, pv[i]);
                }
            }
            String dir = YamlAsdfGet.get0C(km, "direction", true, "pix2sky");
            if (AstObject.chrMatch(dir, "pix2sky")) {
                wcsmap.invert();
            } else if (!AstObject.chrMatch(dir, "sky2pix")) {
                throw error(
                        AstException.AST__BYAML,
                        "Found 'direction: " + dir + "' in a " + cls + ". Direction should be 'pix2sky' or 'sky2pix'.");
            }
            Mapping result = wcsmap;
            if (degIn) {
                result = series(unitConversion(DD2R), result);
            }
            return degOut ? series(result, unitConversion(DR2D)) : result;
        });
    }
}
