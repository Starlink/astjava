package uk.ac.starlink.ast.grf;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import uk.ac.starlink.ast.AstException;
import uk.ac.starlink.ast.AstObject;
import uk.ac.starlink.ast.Grf;

/**
 * The page that {@link LogGrf} and {@link SvgGrf} model, and the graphics attributes set on it.
 *
 * <p>Graphics coordinates run from 0 to 1 on each axis of a square page 200 mm on a side. Characters
 * are 4 mm high at a text size of 1, and each is 0.6 times its height wide. The arithmetic mixes
 * {@code float} and {@code double} as C does: each local C declares {@code float} is a {@code float}
 * here, in C's order of operations.
 *
 * <p>Ported from the "virtual viewport" of C {@code grf_log.c} (its {@code astGScales}, {@code
 * astGQch}, {@code astGTxExt} and {@code astGAttr}), with Rust {@code grf/page.rs}.
 */
final class GrfPage {

    /** The side of the page, in mm, that C's logging module models. */
    static final double DEFAULT_PAGE_MM = 200.0;

    /** The character height, in mm, at a text size of 1. */
    static final double DEFAULT_CHR_HT = 4.0;

    /**
     * Helvetica's advance widths for printable ASCII, in thousandths of the font size, from Adobe's
     * Helvetica font metrics, space first.
     */
    private static final int[] HELVETICA_ASCII = {
        278,
        278,
        355,
        556,
        556,
        889,
        667,
        191,
        333,
        333,
        389,
        584,
        278,
        333,
        278,
        278, // space to /
        556,
        556,
        556,
        556,
        556,
        556,
        556,
        556,
        556,
        556, // 0 to 9
        278,
        278,
        584,
        584,
        584,
        556,
        1015, // : to @
        667,
        667,
        722,
        722,
        667,
        611,
        778,
        722,
        278,
        500,
        667,
        556,
        833, // A to M
        722,
        778,
        667,
        778,
        722,
        667,
        611,
        722,
        667,
        944,
        667,
        667,
        611, // N to Z
        278,
        278,
        278,
        469,
        556,
        333, // [ to `
        556,
        556,
        500,
        556,
        556,
        278,
        556,
        556,
        222,
        222,
        500,
        222,
        833, // a to m
        556,
        556,
        556,
        556,
        333,
        500,
        278,
        556,
        500,
        722,
        500,
        500,
        500, // n to z
        334,
        260,
        334,
        584 // { to ~
    };

    /** The number of primitives (text, line and mark). */
    private static final int NPRIM = 3;

    /** The attributes by attribute type then primitive, each starting at 1. */
    private final double[][] values = new double[Grf.GRF__COLOUR + 1][NPRIM];

    /** The side of the square page in mm. */
    private final double pageMm;

    /** Whether text is measured with Helvetica's widths rather than 0.6 of the height per character. */
    private final boolean helvetica;

    /** A page of C's size measuring each character as 0.6 of its height wide, as C does. */
    GrfPage() {
        this(DEFAULT_PAGE_MM, false);
    }

    /**
     * A page {@code pageMm} mm square.
     *
     * @param pageMm the side of the page in mm
     * @param helvetica whether to measure text with Helvetica's widths
     */
    GrfPage(double pageMm, boolean helvetica) {
        this.pageMm = pageMm;
        this.helvetica = helvetica;
        for (double[] row : values) {
            Arrays.fill(row, 1.0);
        }
    }

    /** C's choice of primitive: one outside text, line and mark is taken as text. */
    static int primIndex(int prim) {
        return prim < 0 || prim > 2 ? 0 : prim;
    }

    /** The value of an attribute of a primitive. */
    double get(int attr, int prim) {
        return values[attr][primIndex(prim)];
    }

    /**
     * C's {@code astGAttr}: returns the value of an attribute and, unless {@code value} is {@code
     * AST__BAD}, sets it.
     *
     * @throws AstException if the attribute is not one of {@code GRF__STYLE} to {@code GRF__COLOUR}
     */
    double attr(int attr, double value, int prim) {
        if (attr < Grf.GRF__STYLE || attr > Grf.GRF__COLOUR) {
            throw new AstException(
                    "astGAttr: Unknown graphics attribute '" + attr + "' requested.", AstException.AST__GRFER);
        }
        double[] row = values[attr];
        int p = primIndex(prim);
        double old = row[p];
        if (value != AstObject.AST__BAD) {
            row[p] = value;
        }
        return old;
    }

    /** The scales from graphics coordinates to mm on the page (C's {@code PageScales}). */
    float[] scales() {
        return new float[] {(float) (pageMm / (1.0 - 0.0)), (float) (pageMm / (1.0 - 0.0))};
    }

    /** The character height in mm: the default height times the text size, a size at or below zero counting as 1. */
    double chrHtMm() {
        double scale = get(Grf.GRF__SIZE, Grf.GRF__TEXT);
        if (scale <= 0.0) {
            scale = 1.0;
        }
        return DEFAULT_CHR_HT * scale;
    }

    /** The character height in graphics coordinates, {@code {chv, chh}}. */
    float[] charHeight() {
        float[] s = scales();
        double ht = chrHtMm();
        float chv = s[0] != 0.0f ? (float) (ht / Math.abs((double) s[0])) : 0.0f;
        float chh = s[1] != 0.0f ? (float) (ht / Math.abs((double) s[1])) : 0.0f;
        return new float[] {chv, chh};
    }

    /**
     * The width of {@code text} in mm for characters {@code chrHt} mm high. Without Helvetica metrics
     * each character is 0.6 times {@code chrHt} wide, an accented one as wide as any other (C counts
     * bytes, the same for ASCII text); with them each is as wide as Helvetica draws it, a font size
     * being the character height. Arial and Liberation Sans have the same widths.
     */
    float textWidthMm(String text, double chrHt) {
        if (!helvetica) {
            return (float) (text.codePointCount(0, text.length()) * chrHt * 0.6);
        }
        int em = 0;
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            em += helveticaWidth(cp);
        }
        return (float) (em / 1000.0 * chrHt);
    }

    /**
     * The advance width of a character in Helvetica, in thousandths of the font size. Printable ASCII,
     * Latin-1 and the few symbols axis labels use take Helvetica's widths; any other character is
     * taken as 556, the width of a digit and of most lower-case letters.
     */
    private static int helveticaWidth(int c) {
        if (c >= 0x20 && c < 0x7f) {
            return HELVETICA_ASCII[c - 0x20];
        }
        int w;
        if (c == 0xa0 || c == 0xb7) {
            w = 278;
        } else if (c == 0xb0) {
            w = 400;
        } else if (c == 0xb1 || c == 0xd7 || c == 0xf7 || c == 0xac || c == 0x2212) {
            w = 584;
        } else if (c == 0xb2 || c == 0xb3 || c == 0xb9 || c == 0xb4 || c == 0xa8 || c == 0xaf || c == 0xb8) {
            w = 333;
        } else if (c == 0xa9 || c == 0xae) {
            w = 737;
        } else if (c == 0xbc || c == 0xbd || c == 0xbe) {
            w = 834;
        } else if ((c >= 0xc0 && c <= 0xc5) || (c >= 0xc8 && c <= 0xcb) || c == 0xdd || c == 0xde || c == 0x212b) {
            w = 667;
        } else if (c == 0xc6) {
            w = 1000;
        } else if (c == 0xc7 || c == 0xd0 || c == 0xd1 || (c >= 0xd9 && c <= 0xdc)) {
            w = 722;
        } else if ((c >= 0xd2 && c <= 0xd6) || c == 0xd8) {
            w = 778;
        } else if ((c >= 0xcc && c <= 0xcf) || (c >= 0xec && c <= 0xef)) {
            w = 278;
        } else if (c == 0xdf || c == 0xf8) {
            w = 611;
        } else if (c == 0xe6) {
            w = 889;
        } else if (c == 0xe7 || c == 0xfd || c == 0xff) {
            w = 500;
        } else if (c == 0x2032) {
            w = 191;
        } else if (c == 0x2033) {
            w = 355;
        } else {
            w = 556;
        }
        return w;
    }

    /**
     * The box {@code text} occupies drawn at ({@code x}, {@code y}) with justification {@code just}
     * and up vector ({@code upx}, {@code upy}): its four corners anticlockwise from the bottom left
     * of the text, as {@code {xs, ys}} (C's {@code TextBox}).
     *
     * @param caller the name of the calling function, for the error message
     * @throws AstException if the up vector has zero length
     */
    float[][] textBox(String caller, String text, float x, float y, String just, float upx, float upy) {
        // C accepts only T, C and B vertically and L, C and R horizontally, and takes anything else
        // (including a missing character) as C.
        char vj = just != null && !just.isEmpty() ? just.charAt(0) : 'C';
        char hj = just != null && just.length() > 1 ? just.charAt(1) : 'C';
        char lj0 = vj == 'T' || vj == 'C' || vj == 'B' ? vj : 'C';
        char lj1 = hj == 'L' || hj == 'C' || hj == 'R' ? hj : 'C';

        float[] s = scales();
        float alpha = s[0];
        float beta = s[1];
        float ux0 = alpha < 0.0f ? -upx : upx;
        float uy0 = beta < 0.0f ? -upy : upy;
        float ux = alpha * ux0;
        float uy = beta * uy0;
        float uplen = (float) Math.sqrt((double) (ux * ux + uy * uy));
        if (uplen > 0.0f) {
            ux /= uplen;
            uy /= uplen;
        } else {
            throw new AstException(caller + ": Zero length up-vector supplied.", AstException.AST__GRFER);
        }
        float vx = uy;
        float vy = -ux;

        double chrHt = chrHtMm();
        float physHu = (float) (1.0 * chrHt);
        float physHd = (float) (-0.2 * chrHt);
        float physW = textWidthMm(text, chrHt);
        float paddedW = physW + 0.2f * physHu;

        float cxMm = 0.0f;
        float cyMm;
        if (lj0 == 'B') {
            cyMm = 0.5f * (physHu + physHd);
        } else if (lj0 == 'T') {
            cyMm = -0.5f * (physHu - physHd);
        } else {
            cyMm = 0.5f * physHd;
        }
        if (lj1 == 'L') {
            cxMm = 0.5f * paddedW;
        } else if (lj1 == 'R') {
            cxMm = -0.5f * paddedW;
        }

        float xc = x + (cxMm * vx + cyMm * ux) / alpha;
        float yc = y + (cxMm * vy + cyMm * uy) / beta;

        float halfWMm = 0.5f * paddedW;
        float halfHMm = 0.5f * (physHu - physHd);

        float vdx = (halfWMm * vx) / alpha;
        float vdy = (halfWMm * vy) / beta;
        float udx = (halfHMm * ux) / alpha;
        float udy = (halfHMm * uy) / beta;

        float[] xb = {xc - vdx - udx, xc + vdx - udx, xc + vdx + udx, xc - vdx + udx};
        float[] yb = {yc - vdy - udy, yc + vdy - udy, yc + vdy + udy, yc - vdy + udy};
        return new float[][] {xb, yb};
    }

    /**
     * The extent of {@code text} as C's {@code astGTxExt} returns it: the box of {@link #textBox},
     * or all zeros for empty text, for which C does not consult the scales.
     */
    float[][] textExtent(String text, float x, float y, String just, float upx, float upy) {
        if (text.isEmpty()) {
            return new float[][] {new float[4], new float[4]};
        }
        return textBox("astGTxExt", text, x, y, just, upx, upy);
    }

    /**
     * C's {@code round} of a double: halves away from zero, which {@link Math#round} does not do
     * for negative values.
     */
    static double roundHalfAway(double v) {
        double a = Math.abs(v);
        double f = Math.floor(a);
        double r = a - f >= 0.5 ? f + 1.0 : f;
        return Math.copySign(r, v);
    }

    /**
     * C's {@code printf( "%.<decimals>f" )} of a value: the exact decimal expansion of the binary
     * value rounded half to even, as the C library rounds it, with a sign for negative zero.
     */
    static String fixed(int decimals, double v) {
        boolean negative = Double.doubleToRawLongBits(v) < 0;
        if (Double.isNaN(v)) {
            return negative ? "-nan" : "nan";
        }
        if (Double.isInfinite(v)) {
            return negative ? "-inf" : "inf";
        }
        // The exact expansion of the binary value is wanted, as printf rounds that.
        @SuppressWarnings("PMD.AvoidDecimalLiteralsInBigDecimalConstructor")
        String s = new BigDecimal(Math.abs(v))
                .setScale(decimals, RoundingMode.HALF_EVEN)
                .toPlainString();
        return negative ? "-" + s : s;
    }

    /** The two justification characters as C's log prints them: {@code '?'} for a missing one. */
    static String justCodes(String just) {
        char a = just != null && !just.isEmpty() ? just.charAt(0) : '?';
        char b = just != null && just.length() > 1 ? just.charAt(1) : '?';
        return "" + a + b;
    }

    /** The check of the point count of {@code line} and {@code mark}. */
    static void checkPoints(String caller, int n, float[] x, float[] y) {
        if (n < 0 || (n > 0 && (x == null || y == null || x.length < n || y.length < n))) {
            throw new AstException(
                    caller + ": " + n + " points were given with " + (x == null ? 0 : x.length) + " x values and "
                            + (y == null ? 0 : y.length) + " y values.",
                    AstException.AST__GRFER);
        }
    }
}
