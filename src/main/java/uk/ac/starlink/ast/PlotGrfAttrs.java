package uk.ac.starlink.ast;

/**
 * The calls a Plot makes to its {@link Grf}, and the saving and restoring of the Grf's attributes
 * around a drawing: C's {@code GLine}, {@code GMark}, {@code GCap}, {@code GAttr}, {@code GScales},
 * {@code astGrfAttrs} and the bounding boxes of what is drawn.
 *
 * <p>An exception a Grf throws becomes an {@link AstException} with status {@code AST__GRFER}
 * naming the Grf call, with the Grf's exception as its cause.
 *
 * <p>Ported from C {@code plot.c} with Rust {@code plot/draw.rs}.
 */
// The methods of Grf are declared to throw Exception, and any exception one throws becomes an AstException.
@SuppressWarnings("PMD.AvoidCatchingGenericException")
final class PlotGrfAttrs {

    private static final int[] ATTRS = {
        Grf.GRF__STYLE, Grf.GRF__WIDTH, Grf.GRF__SIZE, Grf.GRF__FONT, Grf.GRF__COLOUR,
    };

    private PlotGrfAttrs() {}

    /** C's {@code RESET_GRF}: the cached character heights and axis scales are worked out again. */
    static void resetGrf(Plot p) {
        PlotDrawState d = p.draw;
        d.chh = AstObject.AST__BAD;
        d.chv = AstObject.AST__BAD;
        d.alpha = 0.0f;
        d.beta = 0.0f;
    }

    /** Starts the bounding box of the primitives a drawing method produces, unless it is frozen. */
    static void resetBoxp(Plot p) {
        PlotDrawState d = p.draw;
        if (!d.boxpFreeze) {
            d.boxpLbnd[0] = Float.MAX_VALUE;
            d.boxpLbnd[1] = Float.MAX_VALUE;
            d.boxpUbnd[0] = Float.MIN_NORMAL;
            d.boxpUbnd[1] = Float.MIN_NORMAL;
        }
    }

    /** C's {@code astMIN} on floats. */
    static float fmin(float a, float b) {
        return a < b ? a : b;
    }

    /** C's {@code astMAX} on floats. */
    static float fmax(float a, float b) {
        return a > b ? a : b;
    }

    private static void extendBoxp(Plot p, float[] x, float[] y) {
        PlotDrawState d = p.draw;
        if (d.boxpFreeze) {
            return;
        }
        for (int i = 0; i < x.length; i++) {
            d.boxpLbnd[0] = fmin(x[i], d.boxpLbnd[0]);
            d.boxpUbnd[0] = fmax(x[i], d.boxpUbnd[0]);
            d.boxpLbnd[1] = fmin(y[i], d.boxpLbnd[1]);
            d.boxpUbnd[1] = fmax(y[i], d.boxpUbnd[1]);
        }
    }

    /** C's {@code GLine}: draws a polyline unless the Plot is invisible, and extends the bounding box. */
    static void gLine(Plot p, float[] x, float[] y) {
        if (!p.invisible()) {
            try {
                p.grf().line(x.length, x, y);
            } catch (Exception e) {
                throw p.grfError("astGLine", p.draw.method, e);
            }
        }
        extendBoxp(p, x, y);
    }

    /** C's {@code GMark}: draws markers unless the Plot is invisible, and extends the bounding box. */
    static void gMark(Plot p, float[] x, float[] y, int marker) {
        if (!p.invisible()) {
            try {
                p.grf().mark(x.length, x, y, marker);
            } catch (Exception e) {
                throw p.grfError("astGMark", p.draw.method, e);
            }
        }
        extendBoxp(p, x, y);
    }

    /** Refuses an array a Grf returned when it is missing or shorter than the C call fills. */
    static void checkLength(String call, float[] array, int length) {
        if (array == null || array.length < length) {
            throw new IllegalStateException(call + " returned "
                    + (array == null ? "null" : "an array of " + array.length) + " instead of " + length + " values");
        }
    }

    /** C's {@code GCap}. */
    static boolean gCap(Plot p, int cap, int value) {
        try {
            return p.grf().cap(cap, value) != 0;
        } catch (Exception e) {
            throw p.grfError("astGCap", p.draw.method, e);
        }
    }

    /**
     * C's {@code GAttr}: sets a graphics attribute, or only reads it if {@code value} is {@code
     * AST__BAD}, and gives the value it had.
     */
    static double gAttr(Plot p, int attr, double value, int prim) {
        try {
            return p.grf().attr(attr, value, prim);
        } catch (Exception e) {
            throw p.grfError("astGAttr", p.draw.method, e);
        }
    }

    /** C's {@code GScales}: the axis scales, from the Grf if it gives them and from the axis reversal if not. */
    static float[] gScales(Plot p) {
        PlotDrawState d = p.draw;
        if (d.alpha != 0.0f && d.beta != 0.0f) {
            return new float[] {d.alpha, d.beta};
        }
        if (gCap(p, Grf.GRF__SCALES, 1)) {
            float[] ab;
            try {
                ab = p.grf().scales();
                checkLength("scales", ab, 2);
            } catch (Exception e) {
                d.alpha = 1.0f;
                d.beta = 1.0f;
                throw p.grfError("astGScales", d.method, e);
            }
            if (ab[0] == 0.0f || ab[1] == 0.0f) {
                d.alpha = 1.0f;
                d.beta = 1.0f;
                throw Ast.err(
                        AstException.AST__GRFER,
                        "astGScales: Returned axis scales are " + CFormat.format("%g", (double) ab[0]) + " and "
                                + CFormat.format("%g", (double) ab[1]) + " but zero is illegal!");
            }
            d.alpha = ab[0];
            d.beta = ab[1];
        } else {
            d.alpha = p.xrev ? -1.0f : 1.0f;
            d.beta = p.yrev ? -1.0f : 1.0f;
        }
        return new float[] {d.alpha, d.beta};
    }

    /**
     * C's {@code astGrfAttrs}: sets the graphics attributes the Plot's attributes give for {@code
     * element}, or (with {@code set} false) puts back what the outermost call replaced. Setting for
     * a line first draws any polyline the curve tracer has not yet drawn.
     */
    static void grfAttrs(Plot p, PlotElement element, boolean set, int prim) {
        PlotDrawState d = p.draw;
        if (set) {
            d.grfattrsNesting++;
        } else {
            d.grfattrsNesting--;
        }
        if (prim == Grf.GRF__LINE) {
            PlotCurves.fpoly(p);
        }
        if (set && d.grfattrsNesting == 1) {
            boolean[] isSet = {
                p.testStyle(PlotAttrs.StyleAttr.STYLE, element),
                p.testStyle(PlotAttrs.StyleAttr.WIDTH, element),
                p.testStyle(PlotAttrs.StyleAttr.SIZE, element),
                p.testStyle(PlotAttrs.StyleAttr.FONT, element),
                p.testStyle(PlotAttrs.StyleAttr.COLOUR, element),
            };
            double[] values = {
                p.style(element), p.width(element), p.size(element), p.font(element), p.colour(element),
            };
            for (int k = 0; k < ATTRS.length; k++) {
                d.grfattrsHave[k] = isSet[k];
                if (isSet[k]) {
                    d.grfattrsSaved[k] = gAttr(p, ATTRS[k], values[k], prim);
                }
            }
        }
        if (!set && d.grfattrsNesting == 0) {
            for (int k = 0; k < ATTRS.length; k++) {
                if (d.grfattrsHave[k]) {
                    gAttr(p, ATTRS[k], d.grfattrsSaved[k], prim);
                }
            }
        }
    }
}
