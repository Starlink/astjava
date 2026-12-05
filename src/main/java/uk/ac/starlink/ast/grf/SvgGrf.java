package uk.ac.starlink.ast.grf;

import java.awt.Graphics;
import java.io.Closeable;
import java.io.IOException;
import java.io.Writer;
import uk.ac.starlink.ast.AstException;
import uk.ac.starlink.ast.Grf;

/**
 * A {@link Grf} that draws to SVG, on a black background.
 *
 * <p>With equal aspect, the default, graphics coordinates 0 to 1 span the largest square centred in
 * the image inside a margin of four character heights, as PGPLOT lays out its default viewport
 * after {@code PGWNAD(0, 1, 0, 1)}, so a circle is drawn as a circle. Without it they span the image
 * on each axis separately, y upwards, which draws a circle as an ellipse unless the image is square,
 * as C's logging module does.
 *
 * <p>With equal aspect characters are 1/40 of the image's shorter side high at a text size of 1,
 * markers scale with them, text turns the way its up vector points to a tenth of a degree, and it
 * is drawn in Helvetica (or Arial or Liberation Sans) and measured with their widths, so the pieces
 * of a label a {@code Plot} lays out side by side sit as close as their letters. Without it text is
 * 14 pixels high at a text size of 1, in a sans-serif font, turned to the nearest whole degree as C
 * turns it, and measured as 0.6 of its height per character.
 *
 * <p>Graphics coordinates 0 to 1 span the image on each axis, with y upwards, unless equal aspect
 * says otherwise. Lines and markers are
 * drawn in the colour their colour attribute gives, rounded half away from zero: 1 to 15 index
 * PGPLOT's default table (1 white, 2 red, 3 green, 4 blue, 5 cyan, 6 magenta, 7 yellow, 8 orange, 9
 * yellow-green, 10 green-cyan, 11 blue-cyan, 12 blue-magenta, 13 red-magenta, 14 dark grey and 15
 * light grey), 0 is the black of the background, and any other value is {@code 0xAARRGGBB}, a zero
 * top byte meaning the opaque {@code 0xRRGGBB}; an alpha byte below 255 is written as SVG's {@code
 * stroke-opacity} or {@code fill-opacity}. The patched C module of the tests draws any other value
 * as colour 1. Markers are small filled circles of every type, and text is in a sans-serif
 * font. Text is turned the way its up vector points. By default the box of each text
 * is first filled with the background, so lines drawn earlier stop short of labels, as the C
 * library's PGPLOT and PLplot modules draw them; while it is, text with a zero-length up vector is
 * an error, since its box cannot be found. Line styles and fonts are not drawn.
 *
 * <p>Queries are answered from a page 200 mm square, so a {@code Plot} lays out its drawing as for
 * that page whatever the image size. Text is measured in characters, an accented letter as wide as
 * any other.
 *
 * <p>Text is written with {@code &}, {@code <}, {@code >} and {@code "} escaped, and a character an
 * XML document cannot hold (a control character other than tab, newline and carriage return,
 * U+FFFE, U+FFFF or an unpaired surrogate) is written as U+FFFD, so the SVG is well formed; C writes
 * such characters as given. The SVG is complete only once {@link #close} has written its closing
 * tag.
 *
 * <p>{@link #flush} flushes the writer only, and {@link #paint} and {@link #clear} do nothing. A
 * failure to write is an {@link AstException} with status {@code AST__GRFER}.
 *
 * <p>Ported from the SVG output of C {@code grf_log.c} ({@code astGrfLogSetSvg} and the {@code
 * astG*} functions), with Rust {@code grf/svg.rs}, drawn with PGPLOT's colours.
 */
public final class SvgGrf implements Grf, Closeable {

    /** Radians to degrees, as C writes the constant. */
    private static final double R2D = 57.29577951308232;

    private final Writer out;
    private final int width;
    private final int height;
    private final boolean eraseUnderText;
    private final GrfPage page;
    private final Square square;

    /**
     * The square graphics coordinates 0 to 1 span with equal aspect, as PGPLOT lays it out: {@code
     * pgopen.f} sets the character height to 1 and calls {@code PGVSTD}, whose viewport is the view
     * surface less 4 character heights all round, and {@code PGWNAD} then shrinks that viewport to the
     * largest centred square. At height 1 a character is 1/40 of the view surface's shorter side
     * ({@code pgsch.f}).
     */
    private static final class Square {
        /** The square's side in pixels. */
        final float side;
        /** The pixel column of its left edge. */
        final float x0;
        /** The pixel row of its top edge. */
        final float y0;
        /** The pixels of a character's height at text size 1. */
        final float charHeight;

        Square(float width, float height) {
            charHeight = Math.min(width, height) / 40.0f;
            float margin = 4.0f * charHeight;
            side = Math.min(width - 2.0f * margin, height - 2.0f * margin);
            x0 = (width - side) / 2.0f;
            y0 = (height - side) / 2.0f;
        }
    }

    /**
     * Constructs a backend that writes an SVG image 720 pixels wide and 540 high to {@code out},
     * blanking the box under each text
     * and drawing with equal aspect.
     *
     * @param out where the SVG goes
     */
    public SvgGrf(Writer out) {
        this(out, 720, 540, true, true);
    }

    /**
     * Constructs a backend that writes SVG to {@code out}, starting with the SVG header and the black
     * background, with every attribute of every primitive 1.
     *
     * @param out where the SVG goes
     * @param width the width of the image in pixels, which graphics x coordinates 0 to 1 span without
     *     equal aspect
     * @param height the height of the image in pixels, which graphics y coordinates 0 to 1 span,
     *     upwards, without equal aspect
     * @param eraseUnderText whether to fill each text's box with the background before drawing the
     *     text
     * @param equalAspect whether to draw on the centred square PGPLOT lays out, as described in the
     *     class comment, rather than stretching graphics coordinates 0 to 1 over the width and
     *     height separately as C's logging module does
     */
    public SvgGrf(Writer out, int width, int height, boolean eraseUnderText, boolean equalAspect) {
        this.out = out;
        this.square = equalAspect ? new Square(width, height) : null;
        // The page's side in mm is what makes a character as high on it as the square draws one.
        this.page = square == null
                ? new GrfPage()
                : new GrfPage(GrfPage.DEFAULT_CHR_HT * (square.side / square.charHeight), true);
        this.width = width;
        this.height = height;
        this.eraseUnderText = eraseUnderText;
        write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"" + width + "\" height=\"" + height
                + "\" viewBox=\"0 0 " + width + " " + height + "\">\n"
                + "<rect width=\"100%\" height=\"100%\" fill=\"black\"/>\n");
    }

    private void write(String text) {
        try {
            out.write(text);
        } catch (IOException e) {
            throw LogGrf.writeFailed(e);
        }
    }

    /** Writes the closing tag of the SVG and flushes the writer, which is left open. */
    @Override
    public void close() {
        write("</svg>\n");
        flush();
    }

    private int svgX(float wx) {
        if (square != null) {
            return (int) GrfPage.roundHalfAway((double) (square.x0 + wx * square.side));
        }
        return (int) GrfPage.roundHalfAway((double) (wx * width));
    }

    private int svgY(float wy) {
        if (square != null) {
            return (int) GrfPage.roundHalfAway((double) (square.y0 + square.side - wy * square.side));
        }
        return (int) GrfPage.roundHalfAway((double) (height - wy * height));
    }

    /** The pixels per text-size unit: 14, as C draws, or PGPLOT's character height with equal aspect. */
    private double textScale() {
        return square == null ? 14.0 : square.charHeight;
    }

    /**
     * The SVG paint attribute {@code name} (such as {@code fill}) for the colour of a primitive, with
     * {@code name-opacity} after it for a partly transparent colour.
     */
    private String paint(int prim, String name) {
        int value = (int) GrfPage.roundHalfAway(page.get(GRF__COLOUR, prim));
        int rgb;
        int alpha = 255;
        if (value == 0) {
            rgb = PgplotColours.rgb(0);
        } else if (value < PgplotColours.COUNT && value > 0) {
            rgb = PgplotColours.rgb(value);
        } else if ((value & 0xff000000) == 0) {
            rgb = value;
        } else {
            rgb = value & 0x00ffffff;
            alpha = value >>> 24;
        }
        String attr = name + "=\"" + String.format("#%06x", rgb) + "\"";
        if (alpha < 255) {
            attr += " " + name + "-opacity=\"" + GrfPage.fixed(3, alpha / 255.0) + "\"";
        }
        return attr;
    }

    private int fontSize() {
        double scale = page.get(GRF__SIZE, GRF__TEXT);
        if (scale <= 0.0) {
            scale = 1.0;
        }
        return (int) GrfPage.roundHalfAway(textScale() * scale);
    }

    /** The text with the characters XML gives a meaning escaped and those it cannot hold replaced. */
    private static String escaped(String text) {
        StringBuilder sb = new StringBuilder(text.length());
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            switch (cp) {
                case '&':
                    sb.append("&amp;");
                    break;
                case '<':
                    sb.append("&lt;");
                    break;
                case '>':
                    sb.append("&gt;");
                    break;
                case '"':
                    sb.append("&quot;");
                    break;
                default:
                    boolean allowed = cp == '\t'
                            || cp == '\n'
                            || cp == '\r'
                            || (cp >= ' ' && cp != 0xFFFE && cp != 0xFFFF && !Character.isSurrogate((char) cp))
                            || cp >= Character.MIN_SUPPLEMENTARY_CODE_POINT;
                    if (allowed) {
                        sb.appendCodePoint(cp);
                    } else {
                        sb.append('�');
                    }
                    break;
            }
        }
        return sb.toString();
    }

    @Override
    public void paint(Graphics g2) {
        // Nothing is drawn onto a screen.
    }

    @Override
    public void clear() {
        // C's logging module has no clear.
    }

    @Override
    public void flush() {
        try {
            out.flush();
        } catch (IOException e) {
            throw LogGrf.writeFailed(e);
        }
    }

    @Override
    public void line(int n, float[] x, float[] y) {
        GrfPage.checkPoints("astGLine", n, x, y);
        if (n > 1) {
            double w = page.get(GRF__WIDTH, GRF__LINE);
            if (w < 1.0) {
                w = 1.0;
            }
            StringBuilder sb = new StringBuilder("<polyline fill=\"none\" ");
            sb.append(paint(GRF__LINE, "stroke"))
                    .append(" stroke-width=\"")
                    .append((int) GrfPage.roundHalfAway(w))
                    .append("\" points=\"");
            for (int i = 0; i < n; i++) {
                sb.append(svgX(x[i])).append(',').append(svgY(y[i])).append(' ');
            }
            write(sb.append("\"/>\n").toString());
        }
    }

    /** Every type of marker is a circle. */
    @Override
    public void mark(int n, float[] x, float[] y, int type) {
        GrfPage.checkPoints("astGMark", n, x, y);
        // 2 pixels, as C draws, scaled with text under equal aspect.
        int radius = (int) GrfPage.roundHalfAway(2.0 * textScale() / 14.0);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            sb.append("<circle cx=\"")
                    .append(svgX(x[i]))
                    .append("\" cy=\"")
                    .append(svgY(y[i]))
                    .append("\" r=\"")
                    .append(radius)
                    .append("\" ")
                    .append(paint(GRF__MARK, "fill"))
                    .append("/>\n");
        }
        write(sb.toString());
    }

    /**
     * Writes the text turned by the angle of its up vector, clockwise as SVG turns on a page whose y
     * axis points down, rounded half away from zero to whole degrees; text turned by 0 degrees has no
     * transform. With the box blanked first, the box is that {@link #txExt} gives, so a zero-length up
     * vector is an error.
     */
    @Override
    public void text(String text, float x, float y, String just, float upx, float upy) {
        if (text == null || text.isEmpty()) {
            return;
        }
        int sx = svgX(x);
        int sy = svgY(y);
        double angle = Math.atan2((double) upx, (double) upy) * R2D;
        String rotate;
        if (square != null) {
            // The text turns at the angle its extent was laid out at, to a tenth of a degree.
            rotate = Math.abs(angle) > 0.01 ? degrees(GrfPage.roundHalfAway(angle * 10.0) / 10.0) : null;
        } else {
            int iangle = (int) GrfPage.roundHalfAway(angle);
            rotate = iangle != 0 ? Integer.toString(iangle) : null;
        }
        char horizontal = just != null && just.length() > 1 ? just.charAt(1) : 'x';
        char vertical = just != null && !just.isEmpty() ? just.charAt(0) : 'x';
        String anchor = horizontal == 'L' ? "start" : horizontal == 'R' ? "end" : "middle";
        String baseline = vertical == 'T' ? "hanging" : vertical == 'B' ? "alphabetic" : "central";
        StringBuilder sb = new StringBuilder();
        if (eraseUnderText) {
            float[][] box = page.textBox("astGText", text, x, y, just, upx, upy);
            sb.append("<polygon fill=\"black\" points=\"");
            for (int i = 0; i < 4; i++) {
                sb.append(svgX(box[0][i])).append(',').append(svgY(box[1][i])).append(' ');
            }
            sb.append("\"/>\n");
        }
        sb.append("<text x=\"")
                .append(sx)
                .append("\" y=\"")
                .append(sy)
                .append("\" font-family=\"")
                .append(square == null ? "sans-serif" : "Helvetica, Arial, 'Liberation Sans', sans-serif")
                .append("\" font-size=\"")
                .append(fontSize())
                .append("\" ")
                .append(paint(GRF__TEXT, "fill"))
                .append(" text-anchor=\"")
                .append(anchor)
                .append("\" dominant-baseline=\"")
                .append(baseline)
                .append('"');
        if (rotate != null) {
            sb.append(" transform=\"rotate(")
                    .append(rotate)
                    .append(',')
                    .append(sx)
                    .append(',')
                    .append(sy)
                    .append(")\"");
        }
        sb.append('>').append(escaped(text)).append("</text>\n");
        write(sb.toString());
    }

    /** An angle in degrees as the shortest decimal that reads back as it, without a trailing {@code .0}. */
    private static String degrees(double v) {
        return v == Math.rint(v) ? Long.toString((long) v) : Double.toString(v);
    }

    @Override
    public float[][] txExt(String text, float x, float y, String just, float upx, float upy) {
        return page.textExtent(text == null ? "" : text, x, y, just, upx, upy);
    }

    @Override
    public float[] qch() {
        return page.charHeight();
    }

    @Override
    public float[] scales() {
        return page.scales();
    }

    @Override
    public double attr(int attr, double value, int prim) {
        return page.attr(attr, value, prim);
    }

    /** Only {@code GRF__SCALES} is supported, as in C. */
    @Override
    public int cap(int cap, int value) {
        return cap == GRF__SCALES ? 1 : 0;
    }
}
