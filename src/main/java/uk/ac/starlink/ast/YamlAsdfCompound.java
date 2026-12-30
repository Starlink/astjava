package uk.ac.starlink.ast;

import static uk.ac.starlink.ast.YamlAsdfReader.DD2R;
import static uk.ac.starlink.ast.YamlAsdfReader.DR2D;
import static uk.ac.starlink.ast.YamlAsdfReader.error;
import static uk.ac.starlink.ast.YamlAsdfReader.inContext;
import static uk.ac.starlink.ast.YamlAsdfReader.series;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import uk.ac.starlink.ast.internal.pal.Pal;

/**
 * The readers of the ASDF transforms that hold others, of the polynomials, which the others may be
 * merged into, and of {@code divide} and {@code fitswcs_imaging}, whose Mappings keep what they were
 * read from in the KeyMap of their associated data.
 */
// C: yamlchan.c, the function named on each.
final class YamlAsdfCompound {

    /** The key of the ASDF class a Mapping stands for, and those of the properties of each such class. */
    // C: the keys that ReadDivide and ReadFitswcsImaging store.
    static final String PROXY_TYPE = "PROXY_TYPE";

    static final String DIVIDE_MAPA = "DIVIDE_MAPA";
    static final String DIVIDE_MAPB = "DIVIDE_MAPB";
    static final String FITSWCS_CRPIX = "FITSWCS_CRPIX";
    static final String FITSWCS_CRVAL = "FITSWCS_CRVAL";
    static final String FITSWCS_CDELT = "FITSWCS_CDELT";
    static final String FITSWCS_PC = "FITSWCS_PC";
    static final String FITSWCS_PROJ = "FITSWCS_PROJ";

    /** The Ident of the Mapping of a {@code fitswcs_imaging}, which keeps it whole when simplified. */
    static final String FITSWCS_IDENT = "fitswcs_imaging";

    /** The most rows of coefficients, and values in each, of a polynomial given as a sequence of sequences. */
    // C: MXORD.
    private static final int MXORD = 100;

    private YamlAsdfCompound() {}

    private static void expect(KeyMap km, String cls) {
        YamlAsdfClass.expect(km, cls, got -> "Expected KeyMap to hold an ASDF " + cls + " but got a " + got);
    }

    /**
     * The transforms of the {@code forward} property of {@code km} joined in series or in parallel, in
     * the order they have in the document.
     */
    private static YamlAsdfReader.Nested joined(YamlAsdfReader reader, KeyMap km, boolean series) {
        KeyMap[] forward = YamlAsdfGet.get1A(km, "forward", false, km.mapLength("forward"));
        YamlAsdfReader.Nested result = reader.readTransform(forward[0]);
        for (int i = 1; i < forward.length; i++) {
            YamlAsdfReader.Nested next = reader.readTransform(forward[i]);
            YamlAsdfReader.Size size = YamlAsdfReader.Size.wrap(result.size, next.size);
            result = new YamlAsdfReader.Nested(new CmpMap(result.map, next.map, series), size);
        }
        return result;
    }

    /** The transforms of {@code km} in series, or the one PolyMap or ChebyMap equivalent to them. */
    // C: yamlchan.c ReadCompose.
    static YamlAsdfReader.Nested readCompose(YamlAsdfReader reader, KeyMap km) {
        try {
            expect(km, "compose");
            return isPolyMap(joined(reader, km, true));
        } catch (AstException e) {
            throw inContext(e, "compose");
        }
    }

    /** The transforms of {@code km} in parallel, simplified if that gives a Mapping other than a CmpMap. */
    // C: yamlchan.c ReadConcatenate.
    static YamlAsdfReader.Nested readConcatenate(YamlAsdfReader reader, KeyMap km) {
        try {
            expect(km, "concatenate");
            YamlAsdfReader.Nested result = joined(reader, km, false);
            reader.simplifying(km, result.map);
            Mapping simplified = result.map.simplify();
            return simplified instanceof CmpMap ? result : YamlAsdfReader.Nested.leaf(simplified);
        } catch (AstException e) {
            throw inContext(e, "concatenate");
        }
    }

    /**
     * {@code nested}, or the PolyMap or ChebyMap equivalent to it if it is a PermMap that copies its
     * inputs to each of several polynomials of one output and of the same class, applied in parallel.
     */
    // C: yamlchan.c IsPolyMap.
    private static YamlAsdfReader.Nested isPolyMap(YamlAsdfReader.Nested nested) {
        if (!(nested.map instanceof CmpMap)) {
            return nested;
        }
        CmpMap cmpmap = (CmpMap) nested.map;
        if (!cmpmap.isSeries() || !(cmpmap.getMap1() instanceof PermMap) || !(cmpmap.getMap2() instanceof CmpMap)) {
            return nested;
        }
        PermMap perm = (PermMap) cmpmap.getMap1();
        boolean asIs = cmpmap.getInvert1() == perm.getInvert();
        int[] outperm = asIs ? perm.storedOutPerm() : perm.storedInPerm();
        int nin = asIs ? perm.getNin() : perm.getNout();
        int nout = asIs ? perm.getNout() : perm.getNin();
        List<Mapping> maps = new ArrayList<>();
        List<Boolean> inverts = new ArrayList<>();
        cmpmap.getMap2().mapList(false, cmpmap.getInvert2(), maps, inverts);
        int nmap = maps.size();
        if (nmap <= 1 || nout != (long) nin * nmap) {
            return nested;
        }
        boolean cheby = maps.get(0) instanceof ChebyMap;
        double[] lbnd = null;
        double[] ubnd = null;
        List<double[]> coeffs = new ArrayList<>(nmap);
        int nel = 0;
        for (int i = 0; i < nmap; i++) {
            Mapping map = maps.get(i);
            boolean old = map.getInvert();
            map.setInvert(inverts.get(i));
            try {
                if (!(map instanceof PolyMap)
                        || map.getNout() != 1
                        || map.getNin() != nin
                        || map instanceof ChebyMap != cheby) {
                    return nested;
                }
                if (cheby) {
                    // The domains should be the same, but may differ by rounding: take what they share.
                    double[][] domain = ((ChebyMap) map).chebyDomain(true);
                    if (i == 0) {
                        lbnd = domain[0];
                        ubnd = domain[1];
                    } else {
                        for (int j = 0; j < nin; j++) {
                            lbnd[j] = domain[0][j] > lbnd[j] ? domain[0][j] : lbnd[j];
                            ubnd[j] = domain[1][j] < ubnd[j] ? domain[1][j] : ubnd[j];
                        }
                    }
                }
                double[] c = ((PolyMap) map).polyCoeffs(true);
                for (int j = 1; j < c.length; j += nin + 2) {
                    c[j] = i + 1;
                }
                coeffs.add(c);
                nel += c.length;
            } finally {
                map.setInvert(old);
            }
        }
        for (int i = 0; i < nout; i++) {
            if (outperm[i] != i % nin) {
                return nested;
            }
        }
        double[] all = new double[nel];
        int at = 0;
        for (double[] c : coeffs) {
            System.arraycopy(c, 0, all, at, c.length);
            at += c.length;
        }
        int ncoeff = nel / (nin + 2);
        return YamlAsdfReader.Nested.leaf(
                cheby
                        ? new ChebyMap(nin, nmap, ncoeff, all, 0, null, lbnd, ubnd, null, null)
                        : new PolyMap(nin, nmap, ncoeff, all, 0, null));
    }

    /** A transform, with the inputs that {@code keys} names fixed at its {@code values} by a PermMap. */
    // C: yamlchan.c ReadFixInputs.
    static YamlAsdfReader.Nested readFixInputs(YamlAsdfReader reader, KeyMap km) {
        try {
            expect(km, "fix_inputs");
            KeyMap[] forward = YamlAsdfGet.get1A(km, "forward", false, -2);
            return fixInputs(km, forward[1], reader.readTransform(forward[0]));
        } catch (AstException e) {
            throw inContext(e, "fix_inputs");
        }
    }

    private static YamlAsdfReader.Nested fixInputs(KeyMap km, KeyMap fixed, YamlAsdfReader.Nested nested) {
        int[] keys = YamlAsdfGet.get1I(fixed, "keys", false, YamlAsdfValues.MXDIM);
        double[] values = YamlAsdfGet.get1D(fixed, "values", false, YamlAsdfValues.MXDIM);
        if (keys.length != values.length) {
            throw error(
                    AstException.AST__BYAML,
                    "Different numbers of keys and values (" + keys.length + " and " + values.length + ") found.");
        }
        if (keys.length == 0) {
            return nested;
        }
        // The outputs of the PermMap are the inputs of the transform.
        int nout = nested.map.getNin();
        int[] outperm = new int[nout];
        for (int i = 0; i < keys.length; i++) {
            int key = keys[i];
            if (key < 0 || key >= nout) {
                throw YamlAsdfClass.error(
                        km,
                        AstException.AST__BYAML,
                        cls -> "Property 'keys' in a '" + cls + "' holds " + key
                                + ", which is not the index of one of the " + nout + " inputs of the transform.");
            }
            if (outperm[key] != 0) {
                throw YamlAsdfClass.error(
                        km,
                        AstException.AST__BYAML,
                        cls -> "Property 'keys' in a '" + cls + "' holds " + key + " more than once.");
            }
            outperm[key] = -(i + 1);
        }
        int[] inperm = new int[nout - keys.length];
        int nin = 0;
        for (int i = 0; i < nout; i++) {
            if (outperm[i] == 0) {
                inperm[nin] = i;
                outperm[i] = nin;
                nin++;
            }
        }
        Mapping perm = PermMap.fromInternal(nin, inperm, nout, outperm, values);
        return new YamlAsdfReader.Nested(
                series(perm, nested.map), YamlAsdfReader.Size.wrap(YamlAsdfReader.Size.ONE, nested.size));
    }

    /**
     * The outputs of the first of two transforms divided by those of the second, both applied to the same
     * inputs. The two are kept in the associated data of the Mapping.
     */
    // C: yamlchan.c ReadDivide.
    static YamlAsdfReader.Nested readDivide(YamlAsdfReader reader, KeyMap km) {
        try {
            expect(km, "divide");
            int n = km.mapLength("forward");
            if (n != 2) {
                throw error(
                        AstException.AST__BYAML,
                        "ASDF divide transform must have exactly 2 entries in 'forward' (got " + n + ").");
            }
            KeyMap[] forward = YamlAsdfGet.get1A(km, "forward", false, 2);
            YamlAsdfReader.Nested a = reader.readTransform(forward[0]);
            return divided(a, reader.readTransform(forward[1]));
        } catch (AstException e) {
            throw inContext(e, "divide");
        }
    }

    private static YamlAsdfReader.Nested divided(YamlAsdfReader.Nested a, YamlAsdfReader.Nested b) {
        int nin = a.map.getNin();
        int nout = a.map.getNout();
        if (nout == 0) {
            throw error(
                    AstException.AST__BYAML,
                    "ASDF divide transform has no outputs to divide (its first transform has none).");
        }
        // Each input is copied, for the two transforms side by side, and then output i of the first and
        // output i of the second are brought together.
        int[] fork = new int[2 * nin];
        for (int i = 0; i < nin; i++) {
            fork[i] = i;
            fork[nin + i] = i;
        }
        int[] pairs = new int[2 * nout];
        for (int i = 0; i < nout; i++) {
            pairs[2 * i] = i;
            pairs[2 * i + 1] = nout + i;
        }
        CmpMap total = series(PermMap.fromInternal(nin, null, 2 * nin, fork, null), new CmpMap(a.map, b.map, false));
        total = series(total, PermMap.fromInternal(2 * nout, null, 2 * nout, pairs, null));

        YamlAsdfReader.Size one = YamlAsdfReader.Size.ONE;
        YamlAsdfReader.Size size =
                YamlAsdfReader.Size.wrap(YamlAsdfReader.Size.wrap(one, YamlAsdfReader.Size.wrap(a.size, b.size)), one);
        YamlAsdfReader.Size divisions = one;
        Mapping division = division();
        for (int i = 1; i < nout; i++) {
            divisions = YamlAsdfReader.Size.wrap(divisions, one);
            division = new CmpMap(division, division(), false);
        }
        size = YamlAsdfReader.Size.wrap(size, divisions).holding(a.size, b.size);
        total = series(total, division);
        KeyMap km = total.assocKeyMap();
        km.mapPut0C(PROXY_TYPE, "divide", null);
        km.mapPut0A(DIVIDE_MAPA, a.map, null);
        km.mapPut0A(DIVIDE_MAPB, b.map, null);
        return new YamlAsdfReader.Nested(total, size);
    }

    /** The MathMap that divides its first input by its second, which is not merged with another. */
    static MathMap division() {
        MathMap map = new MathMap(2, 1, new String[] {"q=p/r"}, new String[] {"p", "r"});
        map.setSimpFI(false);
        map.setSimpIF(false);
        return map;
    }

    /**
     * The Mapping with the forward transformation of {@code result} and, as its inverse, the forward
     * transformation of {@code custom}, the explicit inverse of the transform {@code result} is of. Two
     * PermMaps, two PolyMaps or two ChebyMaps make one, {@code result} is kept if the two are equal, and
     * any others make a TranMap.
     */
    // C: the end of yamlchan.c ReadTransform.
    static YamlAsdfReader.Nested withInverse(YamlAsdfReader.Nested result, YamlAsdfReader.Nested custom) {
        Mapping forward = result.map;
        Mapping inverse = custom.map;
        if (forward.getNin() != inverse.getNout() || forward.getNout() != inverse.getNin()) {
            throw error(
                    AstException.AST__BYAML,
                    "The number of inputs (" + inverse.getNin() + ") and outputs (" + inverse.getNout()
                            + ") for the inverse Mapping (a " + inverse.astClass()
                            + ") do not match the numbers required by the parent Mapping (a " + forward.astClass()
                            + ").");
        }
        inverse.invert();
        if (forward instanceof PermMap && inverse instanceof PermMap && !forward.getInvert() && inverse.getInvert()) {
            return YamlAsdfReader.Nested.leaf(joinPermMaps((PermMap) forward, (PermMap) inverse));
        }
        if (forward instanceof PolyMap && inverse instanceof PolyMap) {
            int nin = forward.getNin();
            int nout = inverse.getNout();
            double[] f = ((PolyMap) forward).polyCoeffs(true);
            double[] i = ((PolyMap) inverse).polyCoeffs(false);
            int nf = f.length / (nin + 2);
            int ni = i.length / (nout + 2);
            if (forward instanceof ChebyMap && inverse instanceof ChebyMap) {
                double[][] df = ((ChebyMap) forward).chebyDomain(true);
                double[][] di = ((ChebyMap) inverse).chebyDomain(false);
                return YamlAsdfReader.Nested.leaf(new ChebyMap(nin, nout, nf, f, ni, i, df[0], df[1], di[0], di[1]));
            }
            if (!(forward instanceof ChebyMap) && !(inverse instanceof ChebyMap)) {
                return YamlAsdfReader.Nested.leaf(new PolyMap(nin, nout, nf, f, ni, i));
            }
        } else if (forward.astEqual(inverse)) {
            return result;
        }
        return new YamlAsdfReader.Nested(
                new TranMap(forward, inverse), YamlAsdfReader.Size.wrap(result.size, custom.size));
    }

    /** The PermMap with the forward permutation of {@code forward} and that of {@code inverse} as it was read. */
    private static PermMap joinPermMaps(PermMap forward, PermMap inverse) {
        int nin = inverse.getNin();
        inverse.invert();
        int[] inperm = inverse.storedOutPerm();
        inverse.invert();
        // The constants of the second follow those of the first, so are renumbered.
        double[] first = forward.storedConstants();
        double[] second = inverse.storedConstants();
        double[] constants = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, constants, first.length, second.length);
        for (int i = 0; i < nin; i++) {
            if (inperm[i] < 0) {
                inperm[i] -= first.length;
            }
        }
        return PermMap.fromInternal(nin, inperm, forward.getNout(), forward.storedOutPerm(), constants);
    }

    // C: yamlchan.c ReadPolynomial.
    static Mapping readPolynomial(YamlAsdfReader reader, KeyMap km) {
        return inContext("polynomial", () -> {
            expect(km, "polynomial");
            return readPoly(reader, km, false);
        });
    }

    // C: yamlchan.c ReadOrthoPolynomial.
    static Mapping readOrthoPolynomial(YamlAsdfReader reader, KeyMap km) {
        return inContext("ortho_polynomial", () -> {
            expect(km, "ortho_polynomial");
            return readPoly(reader, km, true);
        });
    }

    /**
     * The polynomial {@code km}: a PolyMap, or a ChebyMap if {@code ortho}, of one output and an input for
     * each axis of its coefficients, after a WinMap where its {@code domain} and {@code window} need one.
     *
     * <p>The basis of an orthogonal polynomial, its {@code polynomial_type}, must be {@code chebyshev} or
     * absent, since AST has no Mapping for {@code legendre} and {@code hermite}.
     *
     * <p>The coefficients are a quantity, whose unit is ignored, an ndarray or a sequence of sequences. The
     * row of a coefficient is the power of the first input and its column that of the second.
     */
    // C: yamlchan.c ReadPoly. An orthogonal polynomial with a window other than [-1,1] loses its domain,
    // since C makes the WinMap from the corners it has just set to [-1,1].
    private static Mapping readPoly(YamlAsdfReader reader, KeyMap km, boolean ortho) {
        if (ortho) {
            String basis = YamlAsdfGet.get0C(km, "polynomial_type", true, "chebyshev");
            if (!FitsCard.equalsIgnoreAsciiCase(basis, "chebyshev")) {
                throw error(
                        AstException.AST__BYAML,
                        "The '" + basis + "' polynomial_type of an ASDF ortho_polynomial is not supported by AST "
                                + "(only 'chebyshev' is).");
            }
        }
        KeyMap held = YamlAsdfGet.get0A(km, "coefficients", false, null);
        YamlAsdfValues.NdArray array;
        if (YamlAsdfClass.isA(held, "quantity")) {
            array = YamlAsdfValues.getQuantityV(km, "coefficients", null, false, 2);
        } else if (YamlAsdfClass.isA(held, "ndarray")) {
            array = YamlAsdfValues.readNdArray(held, 2);
        } else {
            array = coefficientRows(held);
        }
        int ndim = array == null ? 0 : array.dims.length;
        if (ndim != 1 && ndim != 2) {
            throw error(
                    AstException.AST__BYAML, "The coefficients array has " + ndim + " dimensions (must be 1 or 2).");
        }
        double[] coeffs = polyTerms(array);
        YamlAsdfValues.NdArray domain = YamlAsdfValues.getSequence(km, "domain", true, 2);
        YamlAsdfValues.NdArray window = YamlAsdfValues.getSequence(km, "window", true, 2);

        double[][] in = unitBox(ndim);
        double[][] out = unitBox(ndim);
        if (domain == null && window == null) {
            return poly(ndim, coeffs, ortho, in);
        }
        AstException failed = null;
        try {
            in = corners(domain, "domain", ndim);
        } catch (AstException e) {
            failed = e;
        }
        try {
            out = corners(window, "window", ndim);
        } catch (AstException e) {
            // C checks the window even after an error in the domain.
            failed = failed == null ? e : Ast.reportAfter(failed, e.getStatus(), e.getMsgText());
        }
        if (failed != null) {
            throw failed;
        }
        if (ortho) {
            if (Arrays.deepEquals(out, unitBox(ndim))) {
                return poly(ndim, coeffs, true, in);
            }
            in = unitBox(ndim);
        }
        Mapping poly = poly(ndim, coeffs, ortho, in);
        Mapping winmap = new WinMap(ndim, in[0], in[1], out[0], out[1]);
        reader.simplifying(km, winmap);
        return winmap.simplify() instanceof UnitMap ? poly : series(winmap, poly);
    }

    /** The lower and upper bounds of the box from -1 to 1 on each of {@code ndim} axes. */
    private static double[][] unitBox(int ndim) {
        double[][] box = new double[2][ndim];
        Arrays.fill(box[0], -1.0);
        Arrays.fill(box[1], 1.0);
        return box;
    }

    private static Mapping poly(int ndim, double[] coeffs, boolean ortho, double[][] box) {
        int ncoeff = coeffs.length / (ndim + 2);
        return ortho
                ? new ChebyMap(ndim, 1, ncoeff, coeffs, 0, null, box[0], box[1], null, null)
                : new PolyMap(ndim, 1, ncoeff, coeffs, 0, null);
    }

    /** The coefficients in {@code array} that are not zero, as the constructor of a PolyMap takes them. */
    private static double[] polyTerms(YamlAsdfValues.NdArray array) {
        int ndim = array.dims.length;
        int ncol = array.dims[0];
        double[] terms = new double[array.values.length * (ndim + 2)];
        int nel = 0;
        for (int i = 0; i < array.values.length; i++) {
            double value = array.values[i];
            if (value != 0.0) {
                int row = i / ncol;
                terms[nel++] = value;
                terms[nel++] = 1.0;
                if (ndim == 2) {
                    terms[nel++] = row;
                }
                terms[nel++] = i % ncol;
            }
        }
        return Arrays.copyOf(terms, nel);
    }

    /** The coefficients that {@code km} holds as a sequence of sequences, each row under a key of its own. */
    private static YamlAsdfValues.NdArray coefficientRows(KeyMap km) {
        List<double[]> rows = new ArrayList<>();
        int ncol = 0;
        while (true) {
            int nrow = rows.size();
            if (nrow >= MXORD && km.mapHasKey("coefficients_" + nrow)) {
                while (km.mapHasKey("coefficients_" + nrow)) {
                    nrow++;
                }
                throw error(
                        AstException.AST__BYAML,
                        "The coefficients array has " + nrow + " rows - no more than " + MXORD + " are allowed.");
            }
            double[] row = YamlAsdfGet.get1D(km, "coefficients_" + nrow, true, MXORD);
            if (row == null) {
                break;
            }
            if (rows.isEmpty()) {
                ncol = row.length;
            } else if (row.length != ncol) {
                throw error(
                        AstException.AST__BYAML,
                        "The coefficients array has " + ncol + " column(s) for row 1 but " + row.length
                                + " column(s) for row " + (nrow + 1) + ".");
            }
            rows.add(row);
        }
        double[] values = new double[rows.size() * ncol];
        for (int i = 0; i < rows.size(); i++) {
            System.arraycopy(rows.get(i), 0, values, i * ncol, ncol);
        }
        return new YamlAsdfValues.NdArray(values, ncol, rows.size());
    }

    /**
     * The lower and upper bounds that {@code array}, a domain or window (as {@code what} says), gives each
     * of {@code ndim} axes, or -1 and 1 if it is null. One pair of values may be given alone.
     */
    private static double[][] corners(YamlAsdfValues.NdArray array, String what, int ndim) {
        double[][] box = unitBox(ndim);
        if (array == null) {
            return box;
        }
        int npair = array.dims.length == 1 ? 1 : array.dims[1];
        if (array.dims[0] != 2 || npair != ndim) {
            throw error(
                    AstException.AST__BYAML,
                    "The " + what + " array holds " + npair + " pair(s) of " + array.dims[0] + " value(s) - should be "
                            + ndim + " pair(s) of 2.");
        }
        for (int i = 0; i < ndim; i++) {
            box[0][i] = array.values[2 * i];
            box[1][i] = array.values[2 * i + 1];
        }
        return box;
    }

    /**
     * The celestial transformation of FITS-WCS from pixel coordinates to a longitude and latitude in
     * degrees, with its parameters kept in the associated data of the Mapping.
     */
    // C: yamlchan.c ReadFitswcsImaging, which adds no context to the error for a KeyMap of another class.
    static Mapping readFitswcsImaging(YamlAsdfReader reader, KeyMap km) {
        YamlAsdfClass.expect(
                km,
                "fitswcs_imaging",
                cls -> "Expected KeyMap to hold an ASDF fitswcs_imaging transform but got a " + cls);
        return inContext("fitswcs_imaging", () -> fitswcsImaging(reader, km));
    }

    private static Mapping fitswcsImaging(YamlAsdfReader reader, KeyMap km) {
        double[] crpix = pair(km, "crpix");
        double[] crval = pair(km, "crval");
        double[] cdelt = pair(km, "cdelt");
        YamlAsdfValues.NdArray pc = YamlAsdfValues.readNdArray(YamlAsdfGet.get0A(km, "pc", false, null), 2);
        if (!Arrays.equals(pc.dims, new int[] {2, 2})) {
            throw error(AstException.AST__BYAML, "'pc' in an ASDF fitswcs_imaging transform must be a 2x2 matrix.");
        }
        CmpMap total = series(
                new ShiftMap(new double[] {-crpix[0], -crpix[1]}), new MatrixMap(2, 2, MatrixMap.FULL, pc.values));
        total = series(total, new MatrixMap(2, 2, cdelt));
        Mapping proj = YamlAsdfSimple.readSkyProjection(YamlAsdfGet.get0A(km, "projection", false, null), false, false);

        // The rotation from native to celestial coordinates, with the celestial pole at a native longitude
        // of 180 degrees.
        double halfPi = Math.PI / 2;
        double theta = crval[1] * DD2R - halfPi;
        double psi = -(halfPi + crval[0] * DD2R);
        SphMap toCartesian = new SphMap();
        toCartesian.invert();
        CmpMap rotation = series(toCartesian, YamlAsdfSimple.rotation(Pal.deuler("ZXZ", halfPi, theta, psi)));
        rotation = series(series(rotation, new SphMap()), new ZoomMap(2, DR2D));
        total = series(series(series(total, new ZoomMap(2, DD2R)), proj), rotation);
        reader.simplifying(km, total);
        Mapping result = total.simplify();

        KeyMap kept = result.assocKeyMap();
        kept.mapPut0C(PROXY_TYPE, "fitswcs_imaging", null);
        kept.mapPut1D(FITSWCS_CRPIX, crpix, null);
        kept.mapPut1D(FITSWCS_CRVAL, crval, null);
        kept.mapPut1D(FITSWCS_CDELT, cdelt, null);
        kept.mapPut1D(FITSWCS_PC, pc.values, null);
        kept.mapPut0A(FITSWCS_PROJ, proj, null);
        result.setIdent(FITSWCS_IDENT);
        return result;
    }

    /** The two values of the ndarray {@code name} of the {@code fitswcs_imaging} {@code km}. */
    private static double[] pair(KeyMap km, String name) {
        YamlAsdfValues.NdArray array = YamlAsdfValues.readNdArray(YamlAsdfGet.get0A(km, name, false, null), 1);
        if (array.dims[0] != 2) {
            throw error(
                    AstException.AST__BYAML,
                    "'" + name + "' in an ASDF fitswcs_imaging transform must be a 1-D array of length 2.");
        }
        return array.values;
    }
}
