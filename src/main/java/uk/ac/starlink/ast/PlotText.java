package uk.ac.starlink.ast;

import uk.ac.starlink.ast.PlotDrawState.Gat;

/**
 * Text: justified and rotated strings, with the escape sequences that change their appearance part
 * way through. An escape sequence starts with {@code %} and ends with {@code +}; between them a
 * letter says what to change and a number how much. A Plot draws the pieces of a string between
 * escape sequences itself, moving and restyling each, unless the Grf reports that it interprets
 * escape sequences, in which case the whole string is passed on.
 *
 * <p>C computes much of this in float with double intermediates wherever a double literal or a
 * square root enters an expression; the casts here are at the same places, since the boxes it
 * finds decide where labels go.
 *
 * <p>Ported from C {@code plot.c} ({@code Text}, {@code DrawText}, {@code JustMB}, {@code
 * RightVector}, {@code UpdateConcat}, {@code InterpEscape}, {@code PushGat}, {@code PopGat},
 * {@code ChrLen}, {@code GText}, {@code GTxExt} and {@code GQch}) with Rust {@code plot/text.rs}.
 */
// The methods of Grf are declared to throw Exception, and any exception one throws becomes an AstException.
@SuppressWarnings("PMD.AvoidCatchingGenericException")
final class PlotText {

    private static final double BAD = AstObject.AST__BAD;

    private PlotText() {}

    /** C's {@code DrawText} results: the corners of the text's bounding box and how far its baseline is above the bottom. */
    static final class TextBounds {
        final float[] xbn;
        final float[] ybn;
        final float drop;

        TextBounds(float[] xbn, float[] ybn, float drop) {
            this.xbn = xbn;
            this.ybn = ybn;
            this.drop = drop;
        }
    }

    /** A position in graphics coordinates that interpreting an escape sequence moves. */
    private static final class Pos {
        float x;
        float y;

        Pos(float x, float y) {
            this.x = x;
            this.y = y;
        }
    }

    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == 0x0b || c == 0x0c || c == '\r';
    }

    /** C's {@code ChrLen}: the length of a string without its trailing white space. */
    static int chrLen(String text) {
        int ret = text.length();
        while (ret > 0 && isSpace(text.charAt(ret - 1))) {
            ret--;
        }
        return ret;
    }

    /** C's {@code toupper} in the C locale. */
    private static char upper(char c) {
        return c >= 'a' && c <= 'z' ? (char) (c - 'a' + 'A') : c;
    }

    private static float flen(float dx, float dy) {
        return (float) Math.sqrt((double) (dx * dx + dy * dy));
    }

    // ------------------------------------------------------------------
    // The calls to the Grf
    // ------------------------------------------------------------------

    /** C's {@code GQch}: the character heights, {@code {chv, chh}}, from the Grf the first time. */
    static float[] gQch(Plot p) {
        PlotDrawState d = p.draw;
        if (d.chh != BAD && d.chv != BAD) {
            return new float[] {(float) d.chv, (float) d.chh};
        }
        float[] h;
        try {
            h = p.grf().qch();
            PlotGrfAttrs.checkLength("qch", h, 2);
        } catch (Exception e) {
            d.chh = 1.0;
            d.chv = 1.0;
            throw p.grfError("astGQch", d.method, e);
        }
        float chv = h[0];
        float chh = h[1];
        if (chh == 0.0f || chv == 0.0f) {
            d.chh = 1.0;
            d.chv = 1.0;
            throw Ast.err(
                    AstException.AST__GRFER,
                    "astGQch: Returned text heights are " + CFormat.format("%g", (double) chv) + " and "
                            + CFormat.format("%g", (double) chh) + " but zero is illegal!");
        }
        d.chh = chh;
        d.chv = chv;
        return new float[] {chv, chh};
    }

    /** C's {@code GText}. */
    private static void gText(Plot p, String text, float x, float y, char[] just, float upx, float upy) {
        if (!p.invisible()) {
            try {
                p.grf().text(text, x, y, new String(just), upx, upy);
            } catch (Exception e) {
                throw p.grfError("astGText", p.draw.method, e);
            }
        }
    }

    /** C's {@code GTxExt}: the corners of the box the text would occupy, {@code {xbn, ybn}}. */
    private static float[][] gTxExt(Plot p, String text, float x, float y, char[] just, float upx, float upy) {
        try {
            float[][] box = p.grf().txExt(text, x, y, new String(just), upx, upy);
            if (box == null || box.length < 2) {
                throw new IllegalStateException("txExt returned " + (box == null ? "null" : "too few arrays"));
            }
            PlotGrfAttrs.checkLength("txExt", box[0], 4);
            PlotGrfAttrs.checkLength("txExt", box[1], 4);
            return box;
        } catch (Exception e) {
            throw p.grfError("astGTxExt", p.draw.method, e);
        }
    }

    private static void gAttrSet(Plot p, int attr, double value) {
        if (value != BAD) {
            PlotGrfAttrs.gAttr(p, attr, value, Grf.GRF__TEXT);
        }
    }

    private static double gAttrGet(Plot p, int attr) {
        return PlotGrfAttrs.gAttr(p, attr, BAD, Grf.GRF__TEXT);
    }

    // ------------------------------------------------------------------
    // Geometry
    // ------------------------------------------------------------------

    /**
     * C's {@code UpdateConcat}: updates the position at which the next piece of a string is drawn
     * and the limits of the whole string's box from the box of the piece just drawn.
     */
    private static void updateConcat(
            float[] xbn,
            float[] ybn,
            float ux,
            float uy,
            float rx,
            float ry,
            Pos at,
            float x0,
            float y0,
            float[] limits) {
        float denom = ux * ry - uy * rx;
        if (denom == 0.0f) {
            return;
        }
        float xc = (float) ((xbn[0] + xbn[1] + xbn[2] + xbn[3]) / 4.0);
        float yc = (float) ((ybn[0] + ybn[1] + ybn[2] + ybn[3]) / 4.0);
        float alo = 0.0f;
        float ahi = 0.0f;
        float blo = 0.0f;
        float bhi = 0.0f;
        for (int ic = 0; ic < 4; ic++) {
            float dx = xbn[ic] - xc;
            float dy = ybn[ic] - yc;
            float alpha = (dx * ry - dy * rx) / denom;
            float beta = (dy * ux - dx * uy) / denom;
            if (alpha < alo) {
                alo = alpha;
            }
            if (alpha > ahi) {
                ahi = alpha;
            }
            if (beta < blo) {
                blo = beta;
            }
            if (beta > bhi) {
                bhi = beta;
            }
            // C compares the floats with double constants.
            if (alpha < 1.0e-4) {
                if (beta < 1.0e-4) {
                    at.x -= xbn[ic];
                    at.y -= ybn[ic];
                } else if (beta > -1.0e-4) {
                    at.x += xbn[ic];
                    at.y += ybn[ic];
                }
            }
        }
        float dx = xc - x0;
        float dy = yc - y0;
        float alpha = (dx * ry - dy * rx) / denom;
        float beta = (dy * ux - dx * uy) / denom;
        alo += alpha;
        ahi += alpha;
        blo += beta;
        bhi += beta;
        if (alo < limits[0]) {
            limits[0] = alo;
        }
        if (ahi > limits[1]) {
            limits[1] = ahi;
        }
        if (blo < limits[2]) {
            limits[2] = blo;
        }
        if (bhi > limits[3]) {
            limits[3] = bhi;
        }
    }

    /**
     * C's {@code RightVector}: the up and right vectors of the text in graphics coordinates,
     * {@code {ux, uy, rx, ry}}, scaled so that the text's characters have their natural shape.
     */
    private static float[] rightVector(Plot p, float ux, float uy) {
        float[] ab = PlotGrfAttrs.gScales(p);
        float alpha = ab[0];
        float beta = ab[1];
        ux = ux * alpha;
        uy = uy * beta;
        float l = flen(ux, uy);
        if (l <= 0.0) {
            ux = 0.0f;
            uy = 1.0f;
        } else {
            ux /= l;
            uy /= l;
        }
        float[] ch = gQch(p);
        float chv = ch[0];
        float chh = ch[1];
        float a = ux / (chv * alpha);
        float b = uy / (chh * beta);
        float nl = (float) (1.0 / Math.sqrt((double) (a * a + b * b)));
        ux *= nl;
        uy *= nl;
        float rx = uy;
        float ry = -ux;
        ux /= alpha;
        uy /= beta;
        rx /= alpha;
        ry /= beta;
        return new float[] {ux, uy, rx, ry};
    }

    /**
     * C's {@code JustMB}: the justification to ask the Grf for, which is never {@code M}, and the
     * position that gives the requested justification when drawn with it. A justification the Grf
     * cannot do (an {@code M}, or anything but {@code BL} when text is drawn in pieces) is turned
     * into {@code BL} at a position found from the text's box.
     *
     * @param at the reference position, updated if the justification is changed to {@code M}'s
     * @param unit the unit up and right vectors, {@code {ux, uy, rx, ry}}
     * @param lj receives the justification to use
     * @return the position to draw at, {@code {x0, y0}}
     */
    private static float[] justMB(
            Plot p, boolean esc, String text, Pos at, float upx, float upy, char[] just, float[] unit, char[] lj) {
        float uxu = unit[0];
        float uyu = unit[1];
        float rxu = unit[2];
        float ryu = unit[3];
        char c0 = upper(just[0]);
        char c1 = upper(just[1]);
        lj[0] = c0 == 'T' || c0 == 'C' || c0 == 'B' || c0 == 'M' ? c0 : 'C';
        lj[1] = c1 == 'L' || c1 == 'C' || c1 == 'R' ? c1 : 'C';
        TextBounds bounds = null;
        if (lj[0] == 'M' && !PlotGrfAttrs.gCap(p, Grf.GRF__MJUST, 1)) {
            TextBounds b = renderText(p, false, esc, text, at.x, at.y, new char[] {'B', 'L'}, upx, upy);
            at.x += at.x - b.xbn[0];
            at.y += at.y - b.ybn[0];
            lj[0] = 'B';
            bounds = b;
        }
        if (lj[0] == 'B' && lj[1] == 'L') {
            return new float[] {at.x, at.y};
        }
        TextBounds b =
                bounds != null ? bounds : renderText(p, false, esc, text, at.x, at.y, new char[] {'B', 'L'}, upx, upy);
        float width = flen(b.xbn[0] - b.xbn[3], b.ybn[0] - b.ybn[3]);
        float height = flen(b.xbn[0] - b.xbn[1], b.ybn[0] - b.ybn[1]);
        float f;
        switch (lj[1]) {
            case 'C':
                f = 0.5f;
                break;
            case 'R':
                f = 1.0f;
                break;
            default:
                f = 0.0f;
                break;
        }
        f *= width;
        float x0 = at.x - f * rxu;
        float y0 = at.y - f * ryu;
        switch (lj[0]) {
            case 'T':
                f = height - b.drop;
                break;
            case 'C':
                f = (float) (0.5 * height - b.drop);
                break;
            case 'M':
                f = -b.drop;
                break;
            default:
                f = 0.0f;
                break;
        }
        x0 -= f * uxu;
        y0 -= f * uyu;
        return new float[] {x0, y0};
    }

    // ------------------------------------------------------------------
    // Escape sequences
    // ------------------------------------------------------------------

    /** C's {@code PushGat}: saves the text attributes, for {@code %-}. */
    private static void pushGat(Plot p, float rise) {
        double size = gAttrGet(p, Grf.GRF__SIZE);
        double width = gAttrGet(p, Grf.GRF__WIDTH);
        double font = gAttrGet(p, Grf.GRF__FONT);
        double style = gAttrGet(p, Grf.GRF__STYLE);
        double col = gAttrGet(p, Grf.GRF__COLOUR);
        p.draw.gat.add(new Gat(rise, size, width, font, style, col));
    }

    /** C's {@code PopGat}: restores the attributes {@code PushGat} saved, for {@code %+}; null if none were. */
    private static Float popGat(Plot p) {
        if (p.draw.gat.isEmpty()) {
            return null;
        }
        Gat gat = p.draw.gat.remove(p.draw.gat.size() - 1);
        gAttrSet(p, Grf.GRF__SIZE, gat.size);
        gAttrSet(p, Grf.GRF__WIDTH, gat.width);
        gAttrSet(p, Grf.GRF__COLOUR, gat.col);
        gAttrSet(p, Grf.GRF__FONT, gat.font);
        gAttrSet(p, Grf.GRF__STYLE, gat.style);
        return gat.rise;
    }

    private static float mv(float p, double d) {
        return (float) (p + d);
    }

    /**
     * C's {@code InterpEscape}: carries out an escape sequence, moving the position, changing the
     * text attributes, or both.
     *
     * @param vectors the up and right vectors, {@code {ux, uy, rx, ry}}
     * @param rise the baseline's height above the line, as a percentage of the character height
     * @param normal the attributes before the text, {@code {size, style, width, colour, font}}
     */
    private static void interpEscape(
            Plot p, int type, double value, Pos at, float[] vectors, float[] rise, double[] normal) {
        float rx = vectors[2];
        float ry = vectors[3];
        double ux = vectors[0];
        double uy = vectors[1];
        double rxd = rx;
        double ryd = ry;
        double nsize = normal[0];
        double nstyle = normal[1];
        double nwidth = normal[2];
        double ncol = normal[3];
        double nfont = normal[4];
        switch (type) {
            case Escapes.ESSUP:
                if (value > 0.0) {
                    at.x = mv(at.x, 0.01 * ux * (value - rise[0]));
                    at.y = mv(at.y, 0.01 * uy * (value - rise[0]));
                    rise[0] = (float) value;
                } else {
                    at.x = mv(at.x, -(0.01 * ux * rise[0]));
                    at.y = mv(at.y, -(0.01 * uy * rise[0]));
                    rise[0] = 0.0f;
                }
                break;
            case Escapes.ESSUB:
                if (value > 0.0) {
                    at.x = mv(at.x, -(0.01 * ux * (value + rise[0])));
                    at.y = mv(at.y, -(0.01 * uy * (value + rise[0])));
                    rise[0] = (float) -value;
                } else {
                    at.x = mv(at.x, -(0.01 * ux * rise[0]));
                    at.y = mv(at.y, -(0.01 * uy * rise[0]));
                    rise[0] = 0.0f;
                }
                break;
            case Escapes.ESGAP:
                at.x = mv(at.x, 0.01 * rxd * value);
                at.y = mv(at.y, 0.01 * ryd * value);
                break;
            case Escapes.ESBAC:
                at.x = mv(at.x, -(0.01 * rxd * value));
                at.y = mv(at.y, -(0.01 * ryd * value));
                break;
            case Escapes.ESH:
                p.draw.hmarkX = at.x;
                p.draw.hmarkY = at.y;
                break;
            case Escapes.ESG:
                float hx = p.draw.hmarkX;
                float hy = p.draw.hmarkY;
                if (hx != Float.MAX_VALUE && hy != Float.MAX_VALUE) {
                    float t1 = (at.x - hx) * rx + (at.y - hy) * ry;
                    float t2 = rx * rx + ry * ry;
                    at.x -= rx * t1 / t2;
                    at.y -= ry * t1 / t2;
                }
                break;
            case Escapes.ESSIZ:
                gAttrSet(p, Grf.GRF__SIZE, 0.01 * (value < 0.0 ? 100.0 : value) * nsize);
                break;
            case Escapes.ESWID:
                gAttrSet(p, Grf.GRF__WIDTH, 0.01 * (value < 0.0 ? 100.0 : value) * nwidth);
                break;
            case Escapes.ESFON:
                gAttrSet(p, Grf.GRF__FONT, value < 0.0 ? nfont : value);
                break;
            case Escapes.ESCOL:
                gAttrSet(p, Grf.GRF__COLOUR, value < 0.0 ? ncol : value);
                break;
            case Escapes.ESSTY:
                gAttrSet(p, Grf.GRF__STYLE, value < 0.0 ? nstyle : value);
                break;
            case Escapes.ESPSH:
                pushGat(p, rise[0]);
                break;
            case Escapes.ESPOP:
                Float popped = popGat(p);
                float newRise;
                if (popped != null) {
                    newRise = popped;
                } else {
                    gAttrSet(p, Grf.GRF__SIZE, nsize);
                    gAttrSet(p, Grf.GRF__WIDTH, nwidth);
                    gAttrSet(p, Grf.GRF__COLOUR, ncol);
                    gAttrSet(p, Grf.GRF__FONT, nfont);
                    gAttrSet(p, Grf.GRF__STYLE, nstyle);
                    newRise = 0.0f;
                }
                at.x = mv(at.x, -(0.01 * ux * (rise[0] - newRise)));
                at.y = mv(at.y, -(0.01 * uy * (rise[0] - newRise)));
                rise[0] = newRise;
                break;
            case Escapes.ESPER:
                break;
            default:
                throw Ast.err(
                        AstException.AST__INTER,
                        "astText(" + p.astClass() + "): unexpected escape sequence type " + type + " (internal AST"
                                + " programming error).");
        }
    }

    // ------------------------------------------------------------------
    // Drawing
    // ------------------------------------------------------------------

    /** C's {@code DrawText} for text that is not empty, at a good position and with a non-zero up vector. */
    static TextBounds renderText(
            Plot p, boolean ink, boolean esc, String text, float x, float y, char[] just, float upx, float upy) {
        TextBounds b = renderTextOpt(p, ink, esc, text, x, y, just, upx, upy);
        if (b == null) {
            throw Ast.err(AstException.AST__INTER, "renderText: nothing to measure");
        }
        return b;
    }

    /**
     * C's {@code DrawText}: draws the text, or only measures it, and gives its bounding box.
     *
     * @param ink whether to draw the text (it is only measured if not)
     * @param esc whether to interpret escape sequences
     * @param just the justification, two characters
     * @return the box, or null if the text is empty, its position bad or its up vector zero, in
     *     which case nothing is drawn
     */
    static TextBounds renderTextOpt(
            Plot p, boolean ink, boolean esc, String text, float x, float y, char[] just, float upx, float upy) {
        if (text.isEmpty() || x == BAD || y == BAD || (upx == 0.0f && upy == 0.0f)) {
            return null;
        }
        PlotDrawState d = p.draw;
        float ux0 = p.xrev ? -upx : upx;
        float uy0 = p.yrev ? -upy : upy;
        float[] vec = rightVector(p, ux0, uy0);
        float ux = vec[0];
        float uy = vec[1];
        float rx = vec[2];
        float ry = vec[3];
        float rlen = flen(rx, ry);
        float rxu = rx / rlen;
        float ryu = ry / rlen;
        float ulen = flen(ux, uy);
        float uxu = ux / ulen;
        float uyu = uy / ulen;
        Pos at = new Pos(x, y);
        char[] lj = new char[2];
        float[] origin = justMB(p, esc, text, at, upx, upy, just, new float[] {uxu, uyu, rxu, ryu}, lj);
        float x0 = origin[0];
        float y0 = origin[1];
        // alpha_lo, alpha_hi, beta_lo, beta_hi.
        float[] limits = {Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE};
        boolean grfcap = PlotGrfAttrs.gCap(p, Grf.GRF__ESC, esc ? 1 : 0);
        d.hmarkX = Float.MAX_VALUE;
        d.hmarkY = Float.MAX_VALUE;
        if (esc && Escapes.hasEscapes(text) && !grfcap) {
            float[] rise = {0.0f};
            double nsize = gAttrGet(p, Grf.GRF__SIZE);
            double nwidth = gAttrGet(p, Grf.GRF__WIDTH);
            double nfont = gAttrGet(p, Grf.GRF__FONT);
            double nstyle = gAttrGet(p, Grf.GRF__STYLE);
            double ncol = gAttrGet(p, Grf.GRF__COLOUR);
            Pos cur = new Pos(x0, y0);
            int a = 0;
            int[] tv = new int[2];
            while (a < text.length()) {
                int r = Escapes.findEscape(text.substring(a), 0, tv);
                boolean got = r >= 0;
                int nc = got ? r : -1 - r;
                int start = a;
                if (got && tv[0] == Escapes.ESPER) {
                    got = false;
                    start += 1;
                    a += 1;
                    nc = 1;
                }
                if (got) {
                    interpEscape(p, tv[0], (double) tv[1], cur, new float[] {ux, uy, rx, ry}, rise, new double[] {
                        nsize, nstyle, nwidth, ncol, nfont
                    });
                } else {
                    String sub = text.substring(start, start + nc);
                    if (lj[0] == 'B' && lj[1] == 'L') {
                        at.x = cur.x;
                        at.y = cur.y;
                    } else {
                        float hmx = d.hmarkX;
                        float hmy = d.hmarkY;
                        TextBounds b = renderText(p, false, esc, sub, cur.x, cur.y, new char[] {'B', 'L'}, upx, upy);
                        d.hmarkX = hmx;
                        d.hmarkY = hmy;
                        float width = flen(b.xbn[0] - b.xbn[3], b.ybn[0] - b.ybn[3]);
                        float height = flen(b.xbn[0] - b.xbn[1], b.ybn[0] - b.ybn[1]);
                        if (lj[1] == 'C') {
                            width = (float) (width * 0.5);
                        } else if (lj[1] != 'R') {
                            width = 0.0f;
                        }
                        at.x = cur.x + rxu * width;
                        at.y = cur.y + ryu * width;
                        if (lj[0] == 'T') {
                            height -= b.drop;
                            at.x += height * uxu;
                            at.y += height * uyu;
                        } else if (lj[0] == 'C') {
                            height = (float) (0.5 * height - b.drop);
                            at.x += height * uxu;
                            at.y += height * uyu;
                        } else if (lj[0] == 'M') {
                            at.x -= b.drop * uxu;
                            at.y -= b.drop * uyu;
                        }
                    }
                    if (ink) {
                        gText(p, sub, at.x, at.y, lj, upx, upy);
                    }
                    float[][] ext = gTxExt(p, sub, at.x, at.y, lj, upx, upy);
                    updateConcat(ext[0], ext[1], ux, uy, rx, ry, cur, x0, y0, limits);
                }
                a += nc;
            }
            gAttrSet(p, Grf.GRF__SIZE, nsize);
            gAttrSet(p, Grf.GRF__WIDTH, nwidth);
            gAttrSet(p, Grf.GRF__COLOUR, ncol);
            gAttrSet(p, Grf.GRF__FONT, nfont);
            gAttrSet(p, Grf.GRF__STYLE, nstyle);
        } else {
            if (ink) {
                gText(p, text, at.x, at.y, lj, upx, upy);
            }
            float[][] ext = gTxExt(p, text, at.x, at.y, lj, upx, upy);
            updateConcat(ext[0], ext[1], ux, uy, rx, ry, at, x0, y0, limits);
        }
        float alo = limits[0];
        float ahi = limits[1];
        float blo = limits[2];
        float bhi = limits[3];
        float[] xbn = {
            x0 + alo * ux + blo * rx, x0 + ahi * ux + blo * rx, x0 + ahi * ux + bhi * rx, x0 + alo * ux + bhi * rx,
        };
        float[] ybn = {
            y0 + alo * uy + blo * ry, y0 + ahi * uy + blo * ry, y0 + ahi * uy + bhi * ry, y0 + alo * uy + bhi * ry,
        };
        float drop = -alo * ulen;
        if (ink && !d.boxpFreeze) {
            for (int i = 0; i < 4; i++) {
                d.boxpLbnd[0] = PlotGrfAttrs.fmin(xbn[i], d.boxpLbnd[0]);
                d.boxpUbnd[0] = PlotGrfAttrs.fmax(xbn[i], d.boxpUbnd[0]);
                d.boxpLbnd[1] = PlotGrfAttrs.fmin(ybn[i], d.boxpLbnd[1]);
                d.boxpUbnd[1] = PlotGrfAttrs.fmax(ybn[i], d.boxpUbnd[1]);
            }
        }
        return new TextBounds(xbn, ybn, drop);
    }

    /** C's {@code Text}: draws a string at a position in the current Frame. */
    static void text(Plot p, String text, double[] pos, float[] up, String just) {
        PlotCurves.checkBase2D(p, "astText");
        // C turns astEscapes on so that string attributes read while drawing keep their escape
        // sequences; here that is each thread's raw reading.
        Escapes.beginRaw();
        try {
            PlotGrfAttrs.resetBoxp(p);
            PlotGrfAttrs.resetGrf(p);
            int ncoord = p.getNout();
            if (pos.length < ncoord) {
                throw Ast.err(
                        AstException.AST__NCPIN,
                        "astText(" + p.astClass() + "): " + pos.length
                                + " values given for the position of the text, but the current Frame has " + ncoord
                                + " axes.");
            }
            PlotGrfAttrs.grfAttrs(p, PlotElement.STRINGS, true, Grf.GRF__TEXT);
            double[][] phys = new double[ncoord][1];
            for (int i = 0; i < ncoord; i++) {
                phys[i][0] = pos[i];
            }
            double[][] graph = p.trans(null, null, phys, 1, false, false);
            String ltext = text.substring(0, chrLen(text));
            char[] ljust = {
                upper(just.length() > 0 ? just.charAt(0) : '\0'), upper(just.length() > 1 ? just.charAt(1) : '\0')
            };
            if (graph[0][0] != BAD && graph[1][0] != BAD) {
                renderTextOpt(
                        p, true, p.escape(), ltext, (float) graph[0][0], (float) graph[1][0], ljust, up[0], up[1]);
            }
            PlotGrfAttrs.grfAttrs(p, PlotElement.STRINGS, false, Grf.GRF__TEXT);
        } finally {
            Escapes.endRaw();
        }
    }
}
