package uk.ac.starlink.ast;

import java.util.Arrays;

/**
 * A Mapping which performs a general linear transformation. Each set of input coordinates,
 * regarded as a column vector, is pre-multiplied by a matrix, whose elements are given when the
 * MatrixMap is created, to give a new column vector holding the output coordinates. If
 * appropriate, the inverse transformation may also be performed.
 *
 * <p>The forward transformation is normally always available, but the inverse transformation
 * only when the matrix is square and non-singular. As an exception, the inverse transformation is
 * always available when a unit or diagonal matrix is given; if such a matrix is not square, the
 * input coordinates that cannot be recovered from the output coordinates are set to zero.
 *
 * <p>As in C, the matrix is stored in the most compact of three forms: in full, as its diagonal
 * elements only, or, for a unit matrix, as nothing at all. A full matrix whose off-diagonal
 * elements are all zero, or negligible beside the other elements of their row and column, is
 * stored in diagonal form, and a diagonal matrix whose elements are all one in unit form.
 *
 * <p>Ported from Rust {@code mappings/matrix.rs} and C {@code matrixmap.c}.
 */
public class MatrixMap extends Mapping {

    /** C's storage form of a matrix with every element stored, in row order. */
    static final int FULL = 0;

    /** C's storage form of a matrix with only its diagonal elements stored. */
    static final int DIAGONAL = 1;

    /** C's storage form of a unit matrix, which stores no elements. */
    static final int UNIT = 2;

    /** The names of the storage forms in a dump, indexed by form. */
    private static final String[] FORM_NAMES = {"Full", "Diagonal", "Unit"};

    /** C's {@code DBL_EPSILON}. */
    private static final double DBL_EPSILON = Math.ulp(1.0);

    /**
     * C's {@code MTRZERO}: an element is taken to be zero, apart from rounding errors, if it is no larger
     * than this fraction of the terms that were added to form it, or of the largest elements in both its
     * row and its column. In a rotation matrix it is an angle of 0.05 microarcseconds. It is large enough
     * to include the errors in elements rounded to 14 significant digits, as they often are in FITS
     * headers.
     */
    private static final double MTRZERO = 1.0E3 * DBL_EPSILON;

    /** The fewest points a full matrix is applied to a block at a time. */
    private static final int BLOCKED_MIN = 16;

    /** The number of points in a block of {@link #transformBlocks}. */
    private static final int BLOCK = 256;

    /** The storage form, {@link #FULL}, {@link #DIAGONAL} or {@link #UNIT}. */
    private int form;

    /**
     * The forward matrix (C's {@code f_matrix}): {@code nout} rows of {@code nin} elements in row
     * order, or the {@code min(nin, nout)} diagonal elements; null in unit form or when undefined.
     */
    private double[] fMatrix;

    /**
     * The inverse matrix (C's {@code i_matrix}): {@code nin} rows of {@code nout} elements, or the
     * diagonal elements; null in unit form or when the inverse is undefined.
     */
    private double[] iMatrix;

    /**
     * Creates a MatrixMap whose matrix is a unit matrix: its diagonal elements are one and all
     * others zero.
     *
     * @param nin the number of input coordinates, which is the number of columns in the matrix
     * @param nout the number of output coordinates, which is the number of rows in the matrix
     * @throws AstException with status {@code AST__BADNI} or {@code AST__BADNO} if a count is
     *     negative or more than 65536
     */
    // An error names the class with astClass, which is final and reads only the class.
    @SuppressWarnings("this-escape")
    public MatrixMap(int nin, int nout) {
        this(nin, nout, UNIT, null);
    }

    /**
     * Creates a MatrixMap whose matrix is diagonal: only its diagonal elements are given, and all
     * others are zero.
     *
     * @param nin the number of input coordinates, which is the number of columns in the matrix
     * @param nout the number of output coordinates, which is the number of rows in the matrix
     * @param diag the {@code min(nin, nout)} diagonal elements
     * @throws AstException with status {@code AST__MTRMT} if {@code diag} is null or holds only
     *     bad values, {@code AST__DIMIN} if it is too short, or {@code AST__BADNI} or {@code
     *     AST__BADNO} if a count is negative or more than 65536
     */
    // An error names the class with astClass, which is final and reads only the class.
    @SuppressWarnings("this-escape")
    public MatrixMap(int nin, int nout, double[] diag) {
        this(nin, nout, DIAGONAL, checkedDiagonal(nin, nout, diag));
    }

    /**
     * Creates a MatrixMap from a full matrix.
     *
     * @param nin the number of input coordinates, which is the number of columns in the matrix
     * @param nout the number of output coordinates, which is the number of rows in the matrix
     * @param fullmatrix the matrix: {@code nout} rows, each of {@code nin} elements
     * @throws AstException with status {@code AST__MTRMT} if {@code fullmatrix} is null or holds
     *     only bad values, {@code AST__DIMIN} if it is not {@code nout} by {@code nin}, {@code
     *     AST__BADNI} or {@code AST__BADNO} if a count is negative or more than 65536, or {@code
     *     AST__TOOBG} if the matrix has more elements than an int can count
     */
    // An error names the class with astClass, which is final and reads only the class.
    @SuppressWarnings("this-escape")
    public MatrixMap(int nin, int nout, double[][] fullmatrix) {
        this(nin, nout, FULL, flattened(nin, nout, fullmatrix));
    }

    /**
     * Creates a MatrixMap as C's {@code astInitMatrixMap} does: the given elements, in the given
     * form, are stored with any NaN or infinite value replaced by {@link #AST__BAD}, the inverse is
     * found where it exists, and the matrix is compressed into the most compact form.
     *
     * @param form {@link #FULL}, {@link #DIAGONAL} or {@link #UNIT}
     * @param matrix the elements, as {@code form} stores them; not used for a unit matrix
     */
    MatrixMap(int nin, int nout, int form, double[] matrix) {
        super(checkedNin(nin, form, matrix), nout, true, true);
        int usedForm;
        int nel;
        if (form > DIAGONAL) {
            usedForm = UNIT;
            nel = 0;
        } else if (form == DIAGONAL) {
            usedForm = DIAGONAL;
            nel = Math.min(nin, nout);
        } else {
            usedForm = FULL;
            // The elements are counted and indexed with ints, so a full matrix cannot have more
            // than an int can hold.
            if ((long) nin * nout > Integer.MAX_VALUE) {
                throw Ast.err(
                        AstException.AST__TOOBG,
                        "astInitMatrixMap(" + astClass() + "): A full matrix with " + nout + " rows and " + nin
                                + " columns has too many elements.");
            }
            nel = nin * nout;
        }
        double[] fmat = nel > 0 ? Arrays.copyOf(matrix, nel) : null;
        if (fmat != null) {
            int nuse = 0;
            for (int i = 0; i < nel; i++) {
                if (!Double.isFinite(fmat[i])) {
                    fmat[i] = AST__BAD;
                } else if (fmat[i] != AST__BAD) {
                    nuse++;
                }
            }
            if (nuse == 0) {
                throw Ast.err(
                        AstException.AST__MTRMT,
                        "astInitMatrixMap(MatrixMap): Supplied matrix contains only bad values.");
            }
        }
        this.form = usedForm;
        fMatrix = fmat;
        iMatrix = invertMatrix(usedForm, nout, nin, fmat);
        compressMatrix(nin, nout);
    }

    /** {@code nin}, after C's check that a matrix is given unless the form is unit. */
    private static int checkedNin(int nin, int form, double[] matrix) {
        if (form < UNIT && matrix == null) {
            throw Ast.err(AstException.AST__MTRMT, "astInitMatrixMap(MatrixMap): NULL matrix supplied.");
        }
        return nin;
    }

    /** {@code diag}, checked to hold an element for each diagonal position. */
    private static double[] checkedDiagonal(int nin, int nout, double[] diag) {
        int ndiag = Math.min(nin, nout);
        if (diag != null && ndiag > 0 && diag.length < ndiag) {
            throw Ast.err(
                    AstException.AST__DIMIN,
                    "astMatrixMap(MatrixMap): The diagonal array holds " + diag.length
                            + " values.\nThis should not be less than " + ndiag + ".");
        }
        return diag;
    }

    /** The elements of {@code fullmatrix} in row order, checked to be {@code nout} by {@code nin}. */
    private static double[] flattened(int nin, int nout, double[][] fullmatrix) {
        if (fullmatrix == null || nin < 0 || nout < 0) {
            return null;
        }
        if (fullmatrix.length != nout) {
            throw Ast.err(
                    AstException.AST__DIMIN,
                    "astMatrixMap(MatrixMap): The matrix has " + fullmatrix.length + " rows.\nThis should be " + nout
                            + ", the number of output coordinates.");
        }
        for (int row = 0; row < nout; row++) {
            if (fullmatrix[row].length != nin) {
                throw Ast.err(
                        AstException.AST__DIMIN,
                        "astMatrixMap(MatrixMap): Row " + (row + 1) + " of the matrix holds " + fullmatrix[row].length
                                + " values.\nThis should be " + nin + ", the number of input coordinates.");
            }
        }
        if ((long) nin * nout > Integer.MAX_VALUE) {
            // Too many elements to hold in one array, which the constructor refuses.
            return new double[0];
        }
        double[] flat = new double[nin * nout];
        for (int row = 0; row < nout; row++) {
            System.arraycopy(fullmatrix[row], 0, flat, row * nin, nin);
        }
        return flat;
    }

    /**
     * Loads a MatrixMap from its description, as C's {@code astLoadMatrixMap} does: the storage
     * form from {@code Form} (full if absent), and the elements of each matrix from {@code M<i>}
     * and {@code IM<i>}, bad if absent. A matrix with no element given is undefined, except that
     * an inverse with no element given is found from the forward matrix. The matrix is not
     * compressed.
     *
     * @throws AstException with status {@code AST__LDERR} if a full matrix has more elements than a
     *     dump can name ({@link NativeNode#MXLOADEL})
     */
    MatrixMap(NativeNode node) {
        super(node);
        NativeNode part = node.section("MatrixMap");
        form = findForm(part.readString("Form", FORM_NAMES[FULL]), part.channelClass);
        // A dump names the elements of the matrix M0, M1 and so on, so no dump can supply more
        // than MXLOADEL of them. C's message counts the rows and columns of the MatrixMap as it is
        // used (astGetNout and astGetNin).
        if (form == FULL && (long) createdNin() * createdNout() > NativeNode.MXLOADEL) {
            throw Ast.err(
                    AstException.AST__LDERR,
                    "astLoadMatrixMap(" + node.className + "): The full matrix read has " + loadedNout() + " rows and "
                            + loadedNin() + " columns, but a dump cannot hold more than " + NativeNode.MXLOADEL
                            + " elements.");
        }
        // C reads astGetNin and astGetNout, which an Invert item may have exchanged; neither the
        // element count nor the inverse depends on which is which.
        int nin = createdNin();
        int nout = createdNout();
        int nel = elementCount(form, nin, nout);
        fMatrix = readMatrix(part, "M", nel);
        iMatrix = readMatrix(part, "IM", nel);
        if (iMatrix == null && fMatrix != null) {
            iMatrix = invertMatrix(form, nout, nin, fMatrix);
        }
    }

    /** The {@code nel} elements {@code <prefix><i>}, or null if none is given or not bad. */
    private static double[] readMatrix(NativeNode part, String prefix, int nel) {
        if (nel == 0) {
            return null;
        }
        double[] m = new double[nel];
        boolean def = false;
        for (int el = 0; el < nel; el++) {
            m[el] = part.readDouble(prefix + el, AST__BAD);
            def |= m[el] != AST__BAD;
        }
        return def ? m : null;
    }

    /**
     * The storage form called {@code name}, compared ignoring case as C's {@code FindString}
     * (matrixmap.c) does.
     *
     * @throws AstException with status {@code AST__RDERR} if there is no such form
     */
    private static int findForm(String name, String channelClass) {
        for (int f = 0; f < FORM_NAMES.length; f++) {
            String want = FORM_NAMES[f];
            boolean same = want.length() == name.length();
            for (int i = 0; same && i < want.length(); i++) {
                same = CScan.toLower(want.charAt(i)) == CScan.toLower(name.charAt(i));
            }
            if (same) {
                return f;
            }
        }
        throw Ast.err(
                AstException.AST__RDERR,
                "astRead(" + channelClass + "): Illegal value '" + name
                        + "' supplied for the MatrixMap component 'Form'.");
    }

    /** The number of elements stored for each matrix of a MatrixMap of the given form and size. */
    private static int elementCount(int form, int nin, int nout) {
        switch (form) {
            case FULL:
                return nin * nout;
            case DIAGONAL:
                return Math.min(nin, nout);
            case UNIT:
                return 0;
            default:
                throw Ast.err(AstException.AST__INTER, "MatrixMap: unknown storage form " + form + ".");
        }
    }

    @Override
    String dumpComment() {
        return "Matrix transformation";
    }

    /**
     * Writes the elements of each matrix that are not bad, as {@code M<i>} and {@code IM<i>}, and
     * the storage form, as C's {@code Dump} (matrixmap.c) does.
     */
    @Override
    void dump(NativeNode node) {
        super.dump(node);
        node.writeIsA("Mapping", "Mapping between coordinate systems");
        int nel = elementCount(form, createdNin(), createdNout());
        writeMatrix(node, fMatrix, "M", nel, "Forward matrix value");
        writeMatrix(node, iMatrix, "IM", nel, "Inverse matrix value");
        node.writeString("Form", true, true, FORM_NAMES[form], "Matrix storage form");
    }

    private static void writeMatrix(NativeNode node, double[] m, String prefix, int nel, String comment) {
        if (m == null) {
            return;
        }
        for (int el = 0; el < nel; el++) {
            if (m[el] != AST__BAD) {
                node.writeDouble(prefix + el, true, true, m[el], comment);
            }
        }
    }

    /** Gives the copy its own matrices, as C's {@code Copy} (matrixmap.c) does. */
    @Override
    void deepCopy() {
        super.deepCopy();
        if (fMatrix != null) {
            fMatrix = fMatrix.clone();
        }
        if (iMatrix != null) {
            iMatrix = iMatrix.clone();
        }
    }

    @Override
    boolean isLinear() {
        return true;
    }

    /**
     * matrixmap.c {@code Equal}: {@code that} is a MatrixMap with the same numbers of inputs and
     * outputs and, with both stored in full form for the duration, the same matrices ({@link
     * #sameMatrix}) applied forward: the inverse matrix of an inverted MatrixMap. If either of those
     * matrices is missing, the matrices each applies in the inverse direction are compared instead,
     * and if either of those is missing too the MatrixMaps are taken to be equal. Both are
     * compressed again afterwards ({@link #compressMatrix()}), which, as in C, may zero negligible
     * elements of a matrix stored in full form.
     */
    @Override
    boolean equalTo(AstObject that) {
        if (!(that instanceof MatrixMap)) {
            return false;
        }
        MatrixMap other = (MatrixMap) that;
        int nin = getNin();
        int nout = getNout();
        if (other.getNout() != nout || other.getNin() != nin) {
            return false;
        }
        boolean result = true;
        expandMatrix();
        other.expandMatrix();
        double[] thisMatrix = getInvert() ? iMatrix : fMatrix;
        double[] thatMatrix = other.getInvert() ? other.iMatrix : other.fMatrix;
        // These matrices have a row for each output and a column for each input.
        int nrow = nout;
        int ncol = nin;
        if (thisMatrix == null || thatMatrix == null) {
            // The inverse matrices have a row for each input and a column for each output.
            nrow = nin;
            ncol = nout;
            thisMatrix = getInvert() ? fMatrix : iMatrix;
            thatMatrix = other.getInvert() ? other.fMatrix : other.iMatrix;
        }
        if (thisMatrix != null && thatMatrix != null) {
            result = sameMatrix(nrow, ncol, thisMatrix, thatMatrix);
        }
        compressMatrix();
        other.compressMatrix();
        return result;
    }

    /**
     * matrixmap.c {@code SameMatrix}: whether two matrices of {@code nrow} rows of {@code ncol}
     * elements, stored row by row, are equal. Two elements are equal if they are equal to within
     * {@code astEQUALREL} ({@link MappingHelpers#astEqualRel}), both bad included, or if their
     * difference is no larger than 1e-12 times the largest absolute value in the same row of either
     * matrix, or in the same column if that is smaller. The second test allows for an element that
     * should be zero but holds rounding noise, such as an off-diagonal element of the inverse of a
     * matrix; the limit is relative to the other elements, not absolute, since the elements carry
     * the units of the axes (a matrix that converts pixels to joules has elements of order 1e-26).
     * A bad element is equal only to a bad element.
     */
    // C's !( fabs( mat1[ i ] - mat2[ i ] ) <= limit ) is kept so that a NaN difference is not equal.
    @SuppressWarnings("PMD.LogicInversion")
    static boolean sameMatrix(int nrow, int ncol, double[] mat1, double[] mat2) {
        double[] rowmax = new double[nrow];
        double[] colmax = new double[ncol];
        for (double[] mat : new double[][] {mat1, mat2}) {
            int i = 0;
            for (int k = 0; k < nrow; k++) {
                for (int j = 0; j < ncol; j++, i++) {
                    double mval = mat[i];
                    if (mval != AST__BAD) {
                        mval = Math.abs(mval);
                        if (mval > rowmax[k]) {
                            rowmax[k] = mval;
                        }
                        if (mval > colmax[j]) {
                            colmax[j] = mval;
                        }
                    }
                }
            }
        }
        int i = 0;
        for (int k = 0; k < nrow; k++) {
            for (int j = 0; j < ncol; j++, i++) {
                if (!MappingHelpers.astEqualRel(mat1[i], mat2[i])) {
                    // C: limit = 1.0E-12*astMIN( rowmax[ k ], colmax[ j ] ).
                    double limit = 1.0e-12 * Math.min(rowmax[k], colmax[j]);
                    if (mat1[i] == AST__BAD || mat2[i] == AST__BAD || !(Math.abs(mat1[i] - mat2[i]) <= limit)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /**
     * matrixmap.c {@code astMtrTranShift}: the shift terms of a WinMap, {@code shifts}, transformed
     * by this MatrixMap as it is applied ({@code forward} or inverse, in its current orientation),
     * as when a WinMap is moved to the other side of the MatrixMap, with each new shift that is
     * zero but for rounding set to zero.
     *
     * <p>Each new shift is the sum of the old ones, each multiplied by an element of the matrix.
     * Where the products cancel, what is left depends on the order of the operations and on how
     * each was rounded (whether a multiply and an add were contracted, for instance), not on the
     * Mappings. So the uncertainty of the sum is found, each shift, each element, each product and
     * each partial sum being taken as good to one unit in its last place (one rather than a half,
     * as the shifts and the elements of an inverse matrix have themselves been calculated), and a
     * sum no larger than that is zero. A new shift is left as it is if any of its products is bad.
     * No other test is made for a negligible shift: the terms of a WinMap carry the units of its
     * axes, so a shift may be significant however small it is.
     */
    double[] mtrTranShift(double[] shifts, boolean forward) {
        int nin = shifts.length;
        double[][] in = new double[nin][1];
        for (int i = 0; i < nin; i++) {
            in[i][0] = shifts[i];
        }
        double[][] out = transform(in, 1, forward);

        // Point j holds shift j on axis j and zero on every other axis; transforming it in the same
        // way gives each of the products that are added to form each new shift.
        double[][] pset1 = new double[nin][nin];
        for (int i = 0; i < nin; i++) {
            for (int j = 0; j < nin; j++) {
                pset1[i][j] = i == j ? shifts[j] : 0.0;
            }
        }
        double[][] pset2 = transform(pset1, nin, forward);

        int nout = out.length;
        double[] result = new double[nout];
        for (int i = 0; i < nout; i++) {
            result[i] = out[i][0];
            double size = 0.0;
            int j;
            for (j = 0; j < nin; j++) {
                if (pset2[i][j] == AST__BAD) {
                    break;
                }
                size += Math.abs(pset2[i][j]);
            }
            // Each product is uncertain by one unit in its last place on account of each of its two
            // factors, and again because it is rounded; each partial sum but the last is rounded
            // too, and is no larger than the sum of the absolute values of the products.
            if (j == nin && result[i] != AST__BAD) {
                // C: unc = 3.0*size; if( nin > 2 ) unc += ( nin - 2 )*size.
                double unc = 3.0 * size;
                if (nin > 2) {
                    unc += (nin - 2) * size;
                }
                // C: unc <= DBL_MAX && fabs( ptr_out[ i ][ 0 ] ) <= DBL_EPSILON*unc.
                if (unc <= Double.MAX_VALUE && Math.abs(result[i]) <= DBL_EPSILON * unc) {
                    result[i] = 0.0;
                }
            }
        }
        return result;
    }

    /** {@link MatrixMapMerge#matrixMapMerge}, matrixmap.c {@code MapMerge}. */
    @Override
    int mapMerge(MergeList list, int where, boolean series) {
        return MatrixMapMerge.matrixMapMerge(list, where, series);
    }

    /** The storage form (C's {@code this->form}): {@link #FULL}, {@link #DIAGONAL} or {@link #UNIT}. */
    int storageForm() {
        return form;
    }

    /**
     * A copy of the forward matrix as stored, for the MatrixMap as created (C's {@code
     * this->f_matrix}), or null if there is none.
     */
    double[] storedForward() {
        return fMatrix == null ? null : fMatrix.clone();
    }

    /**
     * A copy of the inverse matrix as stored, for the MatrixMap as created (C's {@code
     * this->i_matrix}), or null if there is none.
     */
    double[] storedInverse() {
        return iMatrix == null ? null : iMatrix.clone();
    }

    /**
     * The rate of change: the element of the matrix the forward transformation applies, in the
     * current orientation ({@code Rate}, matrixmap.c). An inverted MatrixMap with no inverse
     * matrix, whose rate C would read from a null matrix, gives the bad value.
     */
    @Override
    double rateAt(double[] at, int ax1, int ax2) {
        if (form == UNIT) {
            return ax1 == ax2 ? 1.0 : 0.0;
        }
        double[] matrix = getInvert() ? iMatrix : fMatrix;
        if (matrix == null) {
            return AST__BAD;
        }
        if (form == FULL) {
            return matrix[ax1 * getNin() + ax2];
        }
        return ax1 == ax2 ? matrix[ax1] : 0.0;
    }

    /**
     * Splits the MatrixMap as C's {@code MapSplit} (matrixmap.c) does: first as the base class
     * does, and otherwise into the rows of the matrix applied forward that depend only on the
     * chosen inputs, which needs that no other row depends on any of them, and that a kept row has
     * no bad element in a chosen column. A zero or bad element is no dependence. As in C, the
     * MatrixMap is expanded to full form and compressed again.
     */
    @Override
    MapSplit splitOff(int[] in) {
        MapSplit parent = super.splitOff(in);
        if (parent != null) {
            return parent;
        }
        int nin = in.length;
        int ncol = getNin();
        int nrow = getNout();
        if (!MapSplit.allInputs(in, ncol)) {
            return null;
        }
        expandMatrix();
        try {
            double[] mat = getInvert() ? iMatrix : fMatrix;
            if (mat == null) {
                return null;
            }
            int[] result = new int[nrow];
            double[] rmat = new double[nrow * ncol];
            int nout = 0;
            int pmat = 0;
            boolean good = false;
            int iel = 0;
            for (int irow = 0; irow < nrow; irow++) {
                boolean sel = false;
                boolean unsel = false;
                int prow = iel;
                for (int icol = 0; icol < ncol; icol++) {
                    double el = mat[iel++];
                    if (el != 0.0 && el != AST__BAD) {
                        boolean isel = false;
                        for (int i = 0; i < nin; i++) {
                            if (in[i] == icol) {
                                isel = true;
                                break;
                            }
                        }
                        if (isel) {
                            sel = true;
                        } else {
                            unsel = true;
                        }
                    }
                }
                if (sel && !unsel) {
                    result[nout++] = irow;
                    for (int i = 0; i < nin; i++) {
                        double v = mat[prow + in[i]];
                        if (v == AST__BAD || !Double.isFinite(v)) {
                            return null;
                        }
                        rmat[pmat++] = v;
                        good = true;
                    }
                }
                if (sel && unsel) {
                    return null;
                }
            }
            if (nout == 0 || !good) {
                return null;
            }
            return new MapSplit(
                    Arrays.copyOf(result, nout), new MatrixMap(nin, nout, FULL, Arrays.copyOf(rmat, nin * nout)));
        } finally {
            compressMatrix();
        }
    }

    /**
     * Gets the TranForward attribute. A unit MatrixMap is defined in both directions; otherwise the
     * matrix the forward transformation applies must exist (matrixmap.c {@code GetTranForward}).
     *
     * @return true if the forward transformation is defined
     */
    @Override
    public boolean getTranForward() {
        if (form == UNIT) {
            return true;
        }
        return getInvert() ? iMatrix != null : fMatrix != null;
    }

    /**
     * Gets the TranInverse attribute. A unit MatrixMap is defined in both directions; otherwise the
     * matrix the inverse transformation applies must exist (matrixmap.c {@code GetTranInverse}).
     *
     * @return true if the inverse transformation is defined
     */
    @Override
    public boolean getTranInverse() {
        if (form == UNIT) {
            return true;
        }
        return getInvert() ? fMatrix != null : iMatrix != null;
    }

    // ------------------------------------------------------------------
    // Storage forms
    // ------------------------------------------------------------------

    /**
     * The inverse of a matrix, as C's {@code InvertMatrix} (matrixmap.c) forms it: null for no
     * matrix or a unit matrix; for a diagonal matrix the reciprocal of each element, bad for a zero
     * or bad one, whatever its shape; for a full matrix, which must be square and free of bad
     * elements, its inverse from {@link MtrSolve#mtrSolve}, or null if it is singular.
     *
     * @param form the storage form of {@code matrix}
     * @param nrow the number of rows of the matrix
     * @param ncol the number of columns of the matrix
     * @param matrix the stored elements, or null
     * @return the stored elements of the inverse, or null if there is none
     */
    static double[] invertMatrix(int form, int nrow, int ncol, double[] matrix) {
        if (matrix == null || form == UNIT) {
            return null;
        }
        if (form == DIAGONAL) {
            int ndiag = Math.min(nrow, ncol);
            double[] out = new double[ndiag];
            for (int i = 0; i < ndiag; i++) {
                double mval = matrix[i];
                out[i] = mval != 0.0 && mval != AST__BAD ? 1.0 / mval : AST__BAD;
            }
            return out;
        }
        if (nrow != ncol) {
            return null;
        }
        int nel = nrow * ncol;
        for (int i = 0; i < nel; i++) {
            if (matrix[i] == AST__BAD) {
                return null;
            }
        }
        double[] out = Arrays.copyOf(matrix, nel);
        return MtrSolve.mtrSolve(nrow, out, null) == AST__BAD ? null : out;
    }

    /**
     * Stores the matrix in the most compact form, as C's {@code CompressMatrix} (matrixmap.c)
     * does. A diagonal matrix whose elements all equal one to within {@code astEQUAL} becomes a
     * unit matrix. In a full matrix, an off-diagonal element no larger than {@link
     * #MTRZERO} times the largest element of both its row and its column is set to zero;
     * the matrix then becomes a unit matrix if its diagonal elements are exactly one and all others
     * zero, or a diagonal one if the others are all zero, and otherwise stays full, its inverse
     * found again if an element was set to zero.
     */
    void compressMatrix() {
        compressMatrix(createdNin(), createdNout());
    }

    /** {@link #compressMatrix()} for a matrix of {@code ncol} columns and {@code nrow} rows. */
    private void compressMatrix(int ncol, int nrow) {
        int ndiag = Math.min(ncol, nrow);
        if (form == UNIT) {
            return;
        }
        if (form == DIAGONAL) {
            boolean unit = true;
            for (int i = 0; i < ndiag; i++) {
                if (!MappingHelpers.astEqual(fMatrix[i], 1.0)) {
                    unit = false;
                }
            }
            if (unit) {
                fMatrix = null;
                iMatrix = null;
                form = UNIT;
            }
            return;
        }
        double[] colmax = new double[ncol];
        double[] rowmax = new double[nrow];
        for (int k = 0; k < nrow; k++) {
            for (int j = 0; j < ncol; j++) {
                double mval = fMatrix[k * ncol + j];
                if (mval != AST__BAD) {
                    mval = Math.abs(mval);
                    if (mval > colmax[j]) {
                        colmax[j] = mval;
                    }
                    if (mval > rowmax[k]) {
                        rowmax[k] = mval;
                    }
                }
            }
        }
        for (int j = 0; j < ncol; j++) {
            colmax[j] *= MTRZERO;
        }
        for (int k = 0; k < nrow; k++) {
            rowmax[k] *= MTRZERO;
        }
        boolean newInv = false;
        int newForm = UNIT;
        for (int k = 0; k < nrow; k++) {
            for (int j = 0; j < ncol; j++) {
                int i = k * ncol + j;
                double a = fMatrix[i];
                if (a == AST__BAD) {
                    newForm = FULL;
                } else if (j == k) {
                    if (a != 1.0 && newForm == UNIT) {
                        newForm = DIAGONAL;
                    }
                } else {
                    double mval = Math.abs(a);
                    if (mval <= rowmax[k] && mval <= colmax[j]) {
                        if (a != 0.0) {
                            newInv = true;
                        }
                        fMatrix[i] = 0.0;
                    } else {
                        newForm = FULL;
                    }
                }
            }
        }
        if (newForm == UNIT) {
            fMatrix = null;
            iMatrix = null;
            form = UNIT;
        } else if (newForm == DIAGONAL) {
            double[] fmat = new double[ndiag];
            for (int i = 0; i < ndiag; i++) {
                fmat[i] = fMatrix[i * (ncol + 1)];
            }
            fMatrix = fmat;
            iMatrix = invertMatrix(DIAGONAL, nrow, ncol, fmat);
            form = DIAGONAL;
        } else if (newInv) {
            iMatrix = invertMatrix(FULL, nrow, ncol, fMatrix);
        }
    }

    /**
     * Stores the matrix in full form, with every element, as C's {@code ExpandMatrix}
     * (matrixmap.c) does.
     */
    void expandMatrix() {
        if (form == FULL) {
            return;
        }
        int ncol = createdNin();
        int nrow = createdNout();
        int ndiag = Math.min(nrow, ncol);
        boolean unit = form == UNIT;
        fMatrix = expanded(unit, fMatrix, nrow, ncol, ndiag);
        iMatrix = expanded(unit, iMatrix, ncol, nrow, ndiag);
        form = FULL;
    }

    /**
     * The full {@code nrow} by {@code ncol} matrix with the given diagonal, or ones on the
     * diagonal if {@code unit}; null if a diagonal matrix has no elements.
     */
    private static double[] expanded(boolean unit, double[] diag, int nrow, int ncol, int ndiag) {
        if (!unit && diag == null) {
            return null;
        }
        double[] full = new double[nrow * ncol];
        for (int i = 0; i < ndiag; i++) {
            full[i * (ncol + 1)] = unit ? 1.0 : diag[i];
        }
        return full;
    }

    // ------------------------------------------------------------------
    // Products and rotations
    // ------------------------------------------------------------------

    /**
     * The product of {@code a} and this MatrixMap, as C's {@code astMtrMult} forms it: a MatrixMap
     * applying this one and then {@code a}, using the matrix each applies forward in its current
     * orientation. A bad element in either gives a bad element in the product. As in C, this
     * MatrixMap is expanded to full form and compressed again, which may zero negligible elements
     * of a full matrix read from a dump.
     *
     * @throws AstException with status {@code AST__MTRML} if either MatrixMap has no forward
     *     transformation, or the number of columns of {@code a} is not the number of rows of this
     */
    MatrixMap mtrMult(MatrixMap a) {
        return multiply(a, false);
    }

    /**
     * The product of {@code a} and this MatrixMap, as C's {@code astMtrProduct} forms it: the
     * MatrixMap {@link #mtrMult} gives, but only if it is a faithful replacement for the two, for
     * use when simplifying, where a product that cannot be formed means only that the two are left
     * as they are.
     *
     * @return the product, or null if either MatrixMap has no matrix in its current orientation,
     *     either matrix holds a bad value ({@link #fwdUsable}), or an element of the product is
     *     not finite
     * @throws AstException with status {@code AST__MTRML} if the number of columns of {@code a} is
     *     not the number of rows of this
     */
    MatrixMap mtrProduct(MatrixMap a) {
        return multiply(a, true);
    }

    /**
     * C's {@code Multiply} (matrixmap.c), the work of {@link #mtrMult} and, if {@code strict}, of
     * {@link #mtrProduct}.
     */
    private MatrixMap multiply(MatrixMap a, boolean strict) {
        if (strict && !(fwdUsable(getInvert()) && a.fwdUsable(a.getInvert()))) {
            return null;
        }
        if (!getTranForward()) {
            throw Ast.err(
                    AstException.AST__MTRML,
                    "astMtrMult(" + astClass() + "): Cannot find the product of 2 MatrixMaps- the first MatrixMap"
                            + " has no forward transformation.");
        }
        if (!a.getTranForward()) {
            throw Ast.err(
                    AstException.AST__MTRML,
                    "astMtrMult(" + astClass() + "): Cannot find the product of 2 MatrixMaps- the second MatrixMap"
                            + " has no forward transformation.");
        }
        int nrowA = a.getNout();
        int ncolA = a.getNin();
        int nrowThis = getNout();
        int ncolThis = getNin();
        if (ncolA != nrowThis) {
            throw Ast.err(
                    AstException.AST__MTRML,
                    "astMtrMult(" + astClass() + "): Number of rows in the first MatrixMap (" + nrowThis
                            + ") does not equal number of columns in the second MatrixMap (" + ncolA + ").");
        }
        int minrow = Math.min(nrowA, nrowThis);
        expandMatrix();
        double[] thisMatrix = getInvert() ? iMatrix : fMatrix;
        double[] aMatrix = a.getInvert() ? a.iMatrix : a.fMatrix;
        double[] newMatrix = new double[nrowA * ncolThis];
        if (a.form == UNIT) {
            System.arraycopy(thisMatrix, 0, newMatrix, 0, minrow * ncolThis);
        } else if (a.form == DIAGONAL) {
            int i = 0;
            for (int row = 0; row < minrow; row++) {
                double factor = aMatrix[row];
                for (int col = 0; col < ncolThis; col++) {
                    double thisVal = thisMatrix[i];
                    newMatrix[i++] = factor != AST__BAD && thisVal != AST__BAD ? thisVal * factor : AST__BAD;
                }
            }
        } else {
            int k = 0;
            for (int row = 0; row < nrowA; row++) {
                int aRow = ncolA * row;
                for (int col = 0; col < ncolThis; col++) {
                    double sum = 0.0;
                    double absum = 0.0;
                    for (int i = 0; i < ncolA; i++) {
                        double aVal = aMatrix[aRow + i];
                        double thisVal = thisMatrix[col + i * ncolThis];
                        if (aVal != AST__BAD && thisVal != AST__BAD) {
                            sum += aVal * thisVal;
                            absum += Math.abs(aVal * thisVal);
                        } else {
                            sum = AST__BAD;
                            break;
                        }
                    }
                    // If the terms cancel each other, only rounding errors are left. They are compared
                    // with the terms because each of these may be far larger than any element of the
                    // product, if the units of the axes are very different. A sum that has overflowed is
                    // left as it is.
                    if (sum != AST__BAD && absum <= Double.MAX_VALUE && Math.abs(sum) <= MTRZERO * absum) {
                        sum = 0.0;
                    }
                    newMatrix[k++] = sum;
                }
            }
        }
        boolean usable = true;
        if (strict) {
            for (double v : newMatrix) {
                if (!Double.isFinite(v) || v == AST__BAD) {
                    usable = false;
                    break;
                }
            }
        }
        MatrixMap product = null;
        if (usable) {
            product = new MatrixMap(ncolThis, nrowA, FULL, newMatrix);
            product.compressMatrix();
        }
        compressMatrix();
        return product;
    }

    /**
     * C's {@code astMtrSplitInputs} (matrixmap.c): the smallest set of inputs for which this
     * MatrixMap's split ({@link #splitOff}), in its current orientation, gives exactly the outputs
     * {@code out}. The split fails if an output depends on both a chosen and an unchosen input,
     * and otherwise gives every output that depends on a chosen input, an output depending on an
     * input whose matrix element is neither zero nor bad. So the inputs are every input one of the
     * outputs depends on, provided each output depends on one and no other output depends on any
     * of them. The split can still fail for these inputs, which it does if an output has a bad
     * element for one of them. As in C, the matrix is expanded to full form and compressed again.
     *
     * @return the indices of the inputs in ascending order, or null if there are none: the matrix
     *     is undefined, {@code out} is empty, holds an index that is not an output or holds one
     *     twice, or no set of inputs gives exactly those outputs
     */
    int[] mtrSplitInputs(int[] out) {
        int ncol = getNin();
        int nrow = getNout();
        expandMatrix();
        try {
            double[] mat = getInvert() ? iMatrix : fMatrix;
            if (mat == null) {
                return null;
            }
            boolean[] wanted = new boolean[nrow];
            boolean[] used = new boolean[ncol];
            boolean ok = out.length > 0;
            for (int i = 0; i < out.length && ok; i++) {
                if (out[i] < 0 || out[i] >= nrow || wanted[out[i]]) {
                    ok = false;
                } else {
                    wanted[out[i]] = true;
                }
            }
            for (int irow = 0; irow < nrow && ok; irow++) {
                if (wanted[irow]) {
                    boolean any = false;
                    for (int icol = 0; icol < ncol; icol++) {
                        double el = mat[irow * ncol + icol];
                        if (el != 0.0 && el != AST__BAD) {
                            used[icol] = true;
                            any = true;
                        }
                    }
                    if (!any) {
                        ok = false;
                    }
                }
            }
            for (int irow = 0; irow < nrow && ok; irow++) {
                if (!wanted[irow]) {
                    for (int icol = 0; icol < ncol; icol++) {
                        double el = mat[irow * ncol + icol];
                        if (used[icol] && el != 0.0 && el != AST__BAD) {
                            ok = false;
                            break;
                        }
                    }
                }
            }
            if (!ok) {
                return null;
            }
            int nin = 0;
            int[] result = new int[ncol];
            for (int icol = 0; icol < ncol; icol++) {
                if (used[icol]) {
                    result[nin++] = icol;
                }
            }
            return Arrays.copyOf(result, nin);
        } finally {
            compressMatrix();
        }
    }

    /**
     * C's {@code astMtrUsable} ({@code FwdUsable}, matrixmap.c): whether the matrix the forward
     * transformation applies when the Invert attribute is {@code invert}, whatever it now is, is
     * defined and every element it stores is finite and not bad. A unit matrix always is. The
     * inverse of a matrix is undefined if the matrix is singular or not square, unless it is
     * stored in diagonal form, whose inverse has a bad element for each zero on the diagonal.
     */
    boolean fwdUsable(boolean invert) {
        if (form == UNIT) {
            return true;
        }
        double[] matrix = invert ? iMatrix : fMatrix;
        if (matrix == null) {
            return false;
        }
        int nin = createdNin();
        int nout = createdNout();
        int nel = form == DIAGONAL ? Math.min(nin, nout) : nin * nout;
        for (int i = 0; i < nel; i++) {
            if (!Double.isFinite(matrix[i]) || matrix[i] == AST__BAD) {
                return false;
            }
        }
        return true;
    }

    /**
     * A copy of this MatrixMap with every element of the matrix it applies forward, in its current
     * orientation, multiplied by {@code zoom}, and every element of the other matrix divided by it,
     * as C's {@code astMtrZoom} (matrixmap.c {@code MtrZoom}) makes it. As in C, bad elements are
     * scaled like any other.
     */
    MatrixMap mtrZoom(double zoom) {
        MatrixMap result = (MatrixMap) copy();
        int nel = result.getNout() * result.getNin();
        result.expandMatrix();
        double[] matrix = result.getInvert() ? result.iMatrix : result.fMatrix;
        if (matrix != null) {
            for (int i = 0; i < nel; i++) {
                matrix[i] *= zoom;
            }
        }
        matrix = result.getInvert() ? result.fMatrix : result.iMatrix;
        if (matrix != null) {
            for (int i = 0; i < nel; i++) {
                matrix[i] /= zoom;
            }
        }
        result.compressMatrix();
        return result;
    }

    /**
     * A copy of the elements of the matrix this MatrixMap applies in direction {@code fwd}, in its
     * current orientation, as C's {@code astMtrGet} (matrixmap.c {@code MtrGet}) gives them: every
     * element if {@code expand}, otherwise as the compressed form stores them, which {@code
     * form[0]} receives ({@link #FULL}, {@link #DIAGONAL} or {@link #UNIT}, which stores none).
     * This MatrixMap is unchanged if {@code expand}, and otherwise left compressed.
     *
     * @return the elements, or null if there is no such matrix
     */
    // C expands the matrix of the MatrixMap itself, and compresses it again.
    double[] mtrGet(boolean fwd, boolean expand, int[] formOut) {
        MatrixMap map = this;
        if (expand) {
            map = (MatrixMap) copy();
            map.expandMatrix();
        } else {
            compressMatrix();
        }
        double[] matrix = getInvert() == fwd ? map.iMatrix : map.fMatrix;
        formOut[0] = map.form;
        int nel;
        if (map.form == FULL) {
            nel = getNin() * getNout();
        } else if (map.form == DIAGONAL) {
            nel = Math.min(getNin(), getNout());
        } else {
            nel = 0;
        }
        return matrix == null ? null : Arrays.copyOf(matrix, nel);
    }

    /** The determinant of the matrix the MatrixMap was made with, or NaN if it is not square or is singular. */
    // C: matrixmap.c GetDet, which uses the determinant that InvertMatrix finds for each form.
    private double determinant() {
        if (form == UNIT) {
            return 1.0;
        } else if (form == DIAGONAL) {
            return Arrays.stream(fMatrix).reduce(1.0, (a, b) -> a * b);
        } else if (createdNin() != createdNout() || Arrays.stream(fMatrix).anyMatch(v -> v == AST__BAD)) {
            return Double.NaN;
        } else {
            double det = MtrSolve.mtrSolve(createdNin(), fMatrix.clone(), null);
            return det == AST__BAD ? Double.NaN : det;
        }
    }

    /**
     * The Euler angles of the rotation this MatrixMap applies in its current orientation, in radians, as
     * C's {@code astMtrEuler} gives them for the order 1: the rotations of the coordinate system about the
     * x, z and x axes in turn, each positive if it is anti-clockwise seen from the positive end of its
     * axis.
     *
     * @return the three angles, or null if this is not a rotation of three axes: a matrix whose
     *     determinant is 1 and whose rows are orthonormal, each to within 1e-5
     */
    // C: matrixmap.c MtrEuler.
    double[] mtrEuler() {
        // C's test, which a NaN fails.
        boolean unitDeterminant = getNin() == 3 && getNout() == 3 && Math.abs(determinant() - 1.0) < 1.0E-5;
        double[] m = unitDeterminant ? mtrGet(true, true, new int[1]) : null;
        if (m == null) {
            return null;
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                double sum = 0.0;
                for (int i = 0; i < 3; i++) {
                    sum += m[3 * row + i] * m[3 * col + i];
                }
                if (Math.abs(row == col ? sum - 1.0 : sum) > 1.0E-5) {
                    return null;
                }
            }
        }
        if (m[0] >= 1.0) {
            return new double[] {Math.atan2(m[5], m[8]), 0.0, 0.0};
        } else if (m[0] > -1.0) {
            return new double[] {Math.atan2(m[2], m[1]), Math.acos(m[0]), Math.atan2(m[6], -m[3])};
        } else {
            return new double[] {-Math.atan2(m[5], m[8]), Math.PI, 0.0};
        }
    }

    /**
     * Whether the matrix is diagonal, a unit matrix included, as C's {@code astIsDiagonal}
     * (matrixmap.c {@code IsDiagonal}) decides it: from the storage form, after compressing the
     * matrix.
     */
    boolean isDiagonal() {
        compressMatrix();
        return form == DIAGONAL || form == UNIT;
    }

    /**
     * A copy of this MatrixMap rotated by {@code theta} radians, as C's {@code astMtrRot} makes
     * it. The matrix this MatrixMap applies forward is post-multiplied by the rotation matrix, and
     * the one it applies in reverse pre-multiplied by the inverse rotation. A MatrixMap with two
     * outputs is rotated clockwise about the origin, from the second axis towards the first, and
     * {@code axis} is not used; one with three outputs is rotated clockwise about {@code axis}, a
     * vector through the origin, looking along it. An angle whose cosine is one gives an unchanged
     * copy.
     *
     * @param theta the angle of rotation, in radians
     * @param axis the 3-vector of the axis of rotation, for a MatrixMap with three outputs
     * @throws AstException with status {@code AST__MTRAX} if {@code axis} is null, short or of zero
     *     length for a MatrixMap with three outputs, or {@code AST__MTR23} if the MatrixMap has
     *     neither two nor three outputs
     */
    MatrixMap mtrRot(double theta, double[] axis) {
        MatrixMap result = (MatrixMap) copy();
        double costh = Math.cos(theta);
        double sinth = Math.sin(theta);
        if (costh == 1.0) {
            return result;
        }
        int nrow = result.getNout();
        int ncol = result.getNin();
        boolean inv = result.getInvert();
        if (nrow == 2) {
            result.expandMatrix();
            double[] rotmat = {costh, sinth, -sinth, costh};
            smtrMult(true, 2, ncol, rotmat, inv ? result.iMatrix : result.fMatrix);
            rotmat[1] = -sinth;
            rotmat[2] = sinth;
            smtrMult(false, ncol, 2, rotmat, inv ? result.fMatrix : result.iMatrix);
            result.compressMatrix();
        } else if (nrow == 3) {
            double axlen2 =
                    axis != null && axis.length >= 3 ? axis[0] * axis[0] + axis[1] * axis[1] + axis[2] * axis[2] : 0.0;
            if (axlen2 <= 0.0) {
                throw Ast.err(
                        AstException.AST__MTRAX,
                        "astMtrRot(" + astClass() + "): NULL or zero length axis vector supplied.");
            }
            double axlen = Math.sqrt(axlen2);
            result.expandMatrix();
            double as = sinth / axlen;
            double a = (1.0 - costh) / axlen2;
            double b = a * axis[0] * axis[1];
            double c = as * axis[2];
            double d = a * axis[0] * axis[2];
            double e = as * axis[1];
            double f = a * axis[1] * axis[2];
            double g = as * axis[0];
            double[] rotmat = {
                a * axis[0] * axis[0] + costh,
                b - c,
                d + e,
                b + c,
                a * axis[1] * axis[1] + costh,
                f - g,
                d - e,
                f + g,
                a * axis[2] * axis[2] + costh
            };
            smtrMult(true, 3, ncol, rotmat, inv ? result.iMatrix : result.fMatrix);
            rotmat[1] = b + c;
            rotmat[2] = d - e;
            rotmat[3] = b - c;
            rotmat[5] = f + g;
            rotmat[6] = d + e;
            rotmat[7] = f - g;
            smtrMult(false, ncol, 3, rotmat, inv ? result.fMatrix : result.iMatrix);
            result.compressMatrix();
        } else {
            throw Ast.err(
                    AstException.AST__MTR23,
                    "astMtrRot(" + astClass() + "): Cannot rotate a " + nrow + "x" + ncol + " MatrixMap.");
        }
        return result;
    }

    /**
     * Multiplies {@code mat2} in place by the square matrix {@code mat1}, as C's {@code SMtrMult}
     * (matrixmap.c) does: if {@code post}, {@code mat2} ({@code m} by {@code n}) becomes {@code
     * mat1 * mat2} with {@code mat1} {@code m} by {@code m}; otherwise {@code mat2} ({@code m} by
     * {@code n}) becomes {@code mat2 * mat1} with {@code mat1} {@code n} by {@code n}. A bad
     * element in a dot product makes it bad. Nothing is done if {@code mat2} is null.
     */
    private static void smtrMult(boolean post, int m, int n, double[] mat1, double[] mat2) {
        if (mat2 == null) {
            return;
        }
        if (post) {
            double[] work = new double[m];
            for (int j = 0; j < n; j++) {
                for (int i = 0; i < m; i++) {
                    double dot = 0.0;
                    for (int k = 0; k < m; k++) {
                        double rel = mat1[i * m + k];
                        double cel = mat2[j + k * n];
                        if (rel != AST__BAD && cel != AST__BAD) {
                            dot += rel * cel;
                        } else {
                            dot = AST__BAD;
                            break;
                        }
                    }
                    work[i] = dot;
                }
                for (int i = 0; i < m; i++) {
                    mat2[j + i * n] = work[i];
                }
            }
        } else {
            double[] work = new double[n];
            for (int i = 0; i < m; i++) {
                for (int j = 0; j < n; j++) {
                    double dot = 0.0;
                    for (int k = 0; k < n; k++) {
                        double rel = mat2[i * n + k];
                        double cel = mat1[j + k * n];
                        if (rel != AST__BAD && cel != AST__BAD) {
                            dot += rel * cel;
                        } else {
                            dot = AST__BAD;
                            break;
                        }
                    }
                    work[j] = dot;
                }
                System.arraycopy(work, 0, mat2, i * n, n);
            }
        }
    }

    // ------------------------------------------------------------------
    // Transformation
    // ------------------------------------------------------------------

    /**
     * Applies the matrix, as C's {@code Transform} (matrixmap.c) does. For a full matrix, each
     * output is the sum, over the inputs in order, of element times value; a bad element makes its
     * output bad, and a bad input makes bad the outputs whose element for it is not zero, so that
     * a bad input does not reach an output that does not depend on it. An infinite input is a number,
     * whose product with a zero element is NaN, which makes the output bad. For a unit or diagonal
     * matrix, each output is its input times the diagonal element, bad for a bad input or a bad
     * element, and any output beyond the number of inputs is zero.
     */
    @Override
    void transformInto(double[][] in, int npoint, boolean forward, double[][] out) {
        validateTransformInto(in, npoint, forward, out);
        boolean fwd = effectiveForward(forward);
        int ncoordIn = forward ? getNin() : getNout();
        int ncoordOut = forward ? getNout() : getNin();
        double[] matrix = fwd ? fMatrix : iMatrix;
        if (form == FULL) {
            boolean[] badRow = new boolean[ncoordOut];
            for (int i = 0; i < ncoordIn * ncoordOut; i++) {
                badRow[i / ncoordIn] |= isBad(matrix[i]);
            }
            if (npoint >= BLOCKED_MIN) {
                transformBlocks(matrix, badRow, in, ncoordIn, npoint, out);
            } else {
                transformPoints(matrix, badRow, in, ncoordIn, npoint, out);
            }
            return;
        }
        int naxes = Math.min(ncoordIn, ncoordOut);
        for (int j = 0; j < naxes; j++) {
            double[] a = in[j];
            double[] o = out[j];
            if (form == UNIT) {
                for (int p = 0; p < npoint; p++) {
                    o[p] = nanToBad(a[p]);
                }
                continue;
            }
            double diag = matrix[j];
            if (isBad(diag)) {
                Arrays.fill(o, 0, npoint, AST__BAD);
                continue;
            }
            for (int p = 0; p < npoint; p++) {
                double v = a[p];
                o[p] = goodResult(v, diag * v);
            }
        }
        for (int j = naxes; j < ncoordOut; j++) {
            Arrays.fill(out[j], 0, npoint, 0.0);
        }
    }

    /**
     * C's {@code TransformLoopScalar} (matrixmap.c): applies a full matrix to its points
     * one at a time. {@code badRow} says which rows have a bad element.
     */
    private static void transformPoints(
            double[] matrix, boolean[] badRow, double[][] in, int ncoordIn, int npoint, double[][] out) {
        for (int row = 0; row < badRow.length; row++) {
            double[] o = out[row];
            if (badRow[row]) {
                Arrays.fill(o, 0, npoint, AST__BAD);
                continue;
            }
            int base = row * ncoordIn;
            for (int p = 0; p < npoint; p++) {
                double sum = 0.0;
                for (int k = 0; k < ncoordIn; k++) {
                    double v = in[k][p];
                    double c = matrix[base + k];
                    if (!isBad(v)) {
                        sum += c * v;
                    } else if (c != 0.0) {
                        sum = AST__BAD;
                        break;
                    }
                }
                o[p] = nanToBad(sum);
            }
        }
    }

    /**
     * C's {@code TransformLoopBlocked} (matrixmap.c): applies a full matrix as {@link
     * #transformPoints} does, over blocks of points with the point loop innermost. Each point's
     * arithmetic is the same in the same order, so the results are identical.
     *
     * <p>A bad input value is used in the sums of the outputs whose element for it is not zero, which
     * are then made bad whatever the arithmetic gave. C takes the value as zero, so that the
     * arithmetic cannot raise a floating-point exception, which Java does not have. Where the
     * element is zero, a bad value adds nothing.
     */
    private static void transformBlocks(
            double[] matrix, boolean[] badRow, double[][] in, int ncoordIn, int npoint, double[][] out) {
        int[] nbad = new int[ncoordIn];
        for (int lo = 0; lo < npoint; lo += BLOCK) {
            int len = Math.min(BLOCK, npoint - lo);
            for (int k = 0; k < ncoordIn; k++) {
                nbad[k] = countBad(in[k], lo, len);
            }
            for (int row = 0; row < badRow.length; row++) {
                double[] o = out[row];
                int base = row * ncoordIn;
                boolean allBad = badRow[row];
                for (int k = 0; k < ncoordIn; k++) {
                    allBad |= nbad[k] == len && matrix[base + k] != 0.0;
                }
                if (allBad) {
                    Arrays.fill(o, lo, lo + len, AST__BAD);
                    continue;
                }
                Arrays.fill(o, lo, lo + len, 0.0);
                for (int k = 0; k < ncoordIn; k++) {
                    double c = matrix[base + k];
                    if (c == 0.0 && nbad[k] > 0) {
                        addZeroProduct(o, c, in[k], lo, len);
                    } else {
                        addProduct(o, c, in[k], lo, len);
                    }
                }
                for (int p = lo; p < lo + len; p++) {
                    o[p] = nanToBad(o[p]);
                }
                for (int k = 0; k < ncoordIn; k++) {
                    if (nbad[k] > 0 && matrix[base + k] != 0.0) {
                        copyBad(in[k], o, lo, len);
                    }
                }
            }
        }
    }

    /** The number of bad values among {@code len} elements of {@code a} from {@code start}. */
    private static int countBad(double[] a, int start, int len) {
        int n = 0;
        for (int p = start; p < start + len; p++) {
            // Two counts, so that no branch depends on whether a value is bad.
            n += a[p] == AST__BAD ? 1 : 0;
            n += Double.isNaN(a[p]) ? 1 : 0;
        }
        return n;
    }

    /** Makes bad each of {@code len} elements of {@code to} from {@code start} that is bad in {@code from}. */
    private static void copyBad(double[] from, double[] to, int start, int len) {
        for (int p = start; p < start + len; p++) {
            // A store for every element, so that the time does not depend on the pattern of bad values.
            double v = from[p] == AST__BAD ? AST__BAD : to[p];
            to[p] = Double.isNaN(from[p]) ? AST__BAD : v;
        }
    }

    /** Adds {@code c * a} to {@code len} sums from {@code start}. */
    private static void addProduct(double[] sum, double c, double[] a, int start, int len) {
        for (int p = start; p < start + len; p++) {
            sum[p] += c * a[p];
        }
    }

    /** {@link #addProduct} for a zero {@code c}, to which a bad value adds nothing. */
    private static void addZeroProduct(double[] sum, double c, double[] a, int start, int len) {
        for (int p = start; p < start + len; p++) {
            sum[p] += isBad(a[p]) ? 0.0 : c * a[p];
        }
    }

    /**
     * NaN protocol: the arithmetic of {@link #transformInto} without per-point checks. A NaN input
     * propagates through a non-zero element and is left out of a sum by a zero one, as a bad input
     * is, where an infinite one makes the sum NaN; a bad element makes its output NaN. The checks of the base class are still made, so an
     * undefined direction is an error even with no points.
     */
    @Override
    void transformIntoNan(double[][] in, int npoint, boolean forward, double[][] out) {
        validateTransformInto(in, npoint, forward, out);
        boolean fwd = effectiveForward(forward);
        int ncoordIn = forward ? getNin() : getNout();
        int ncoordOut = forward ? getNout() : getNin();
        double[] matrix = fwd ? fMatrix : iMatrix;
        if (form == FULL) {
            for (int row = 0; row < ncoordOut; row++) {
                double[] sum = out[row];
                int base = row * ncoordIn;
                boolean badRow = false;
                for (int k = 0; k < ncoordIn; k++) {
                    badRow |= matrix[base + k] == AST__BAD;
                }
                if (badRow) {
                    Arrays.fill(sum, 0, npoint, Double.NaN);
                    continue;
                }
                Arrays.fill(sum, 0, npoint, 0.0);
                for (int k = 0; k < ncoordIn; k++) {
                    double c = matrix[base + k];
                    double[] a = in[k];
                    if (c == 0.0) {
                        for (int p = 0; p < npoint; p++) {
                            double v = a[p];
                            sum[p] += Double.isNaN(v) ? 0.0 : c * v;
                        }
                        continue;
                    }
                    for (int p = 0; p < npoint; p++) {
                        sum[p] += c * a[p];
                    }
                }
            }
            return;
        }
        int naxes = Math.min(ncoordIn, ncoordOut);
        for (int j = 0; j < naxes; j++) {
            double[] a = in[j];
            double[] o = out[j];
            if (form == UNIT) {
                System.arraycopy(a, 0, o, 0, npoint);
                continue;
            }
            double diag = matrix[j];
            if (diag == AST__BAD) {
                Arrays.fill(o, 0, npoint, Double.NaN);
                continue;
            }
            for (int p = 0; p < npoint; p++) {
                o[p] = diag * a[p];
            }
        }
        for (int j = naxes; j < ncoordOut; j++) {
            Arrays.fill(out[j], 0, npoint, 0.0);
        }
    }
}
