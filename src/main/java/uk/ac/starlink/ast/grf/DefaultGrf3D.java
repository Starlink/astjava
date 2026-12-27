package uk.ac.starlink.ast.grf;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsDevice;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.TextLayout;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javax.swing.JComponent;
import uk.ac.starlink.ast.AstException;
import uk.ac.starlink.ast.AstObject;
import uk.ac.starlink.ast.Grf;
import uk.ac.starlink.ast.Grf3D;

/**
 * Draws a {@link uk.ac.starlink.ast.Plot3D Plot3D} on the screen, or on any other {@link
 * Graphics2D}, from any viewpoint.
 *
 * <p>What is drawn is kept in 3-dimensional graphics coordinates, and painted through a {@link
 * Camera3D}. To show it from somewhere else, set another camera and paint again; the Plot3D does
 * not have to draw anything again:
 *
 * <pre>
 *   DefaultGrf3D grf = new DefaultGrf3D( component );
 *   plot.setGrf3D( grf );
 *   plot.grid();
 *   Camera3D camera = Camera3D.automatic( graphbox );
 *   ...
 *   // when the user drags the pointer to the right
 *   camera = camera.withAzimuth( camera.getAzimuth() - 0.5 * pixels );
 *   grf.setCamera( camera );
 *   component.repaint();
 *
 *   // in the component's paintComponent( Graphics g )
 *   plot.paint( g );
 * </pre>
 *
 * <p>Text lies in its own plane in space, so it follows the axis it labels. Text that would be seen
 * from behind or upside down is turned over in its plane, so that it can always be read, and stays
 * on the same side of its reference point. Markers face the viewer. Nothing hides what is behind
 * it.
 *
 * <p>The attributes are those of {@link DefaultGrf}: colours are PGPLOT's sixteen or red, green and
 * blue values, line styles are {@link DefaultGrf}'s, and widths are in pixels. Sizes multiply the
 * height of a character ({@link #setCharHeight}). A font attribute of zero is the font of {@link
 * #setFont}, and any other the font of that index that {@link DefaultGrf} has.
 *
 * <p>An object of this class must not be used by two threads at the same time.
 */
public class DefaultGrf3D implements Grf3D {

    /**
     * The height of a character as a fraction of the mean side of the graphics box. The window of the
     * automatic viewpoint is about 1.65 sides of a cube high, so a character is about a fiftieth of the
     * picture's height, as in the viewers of the Rust port.
     */
    private static final double CHARACTER_FRACTION = 1.0 / 30.0;

    /**
     * How much more of the screen is painted than the camera's window, which is fitted to the box
     * alone: room for the labels round it.
     */
    private static final double LABEL_ROOM = 1.16;

    /** The size of the font whose outlines are kept, large enough for them not to be rounded. */
    private static final float OUTLINE_SIZE = 100f;

    /** The nearest to the eye that lines are drawn, as a fraction of the distance of the screen. */
    private static final double NEAREST = 1e-6;

    /** The attributes of one primitive when something is drawn: style, width, size, font and colour. */
    private static final class Look {
        private final double[] values = {DefaultGrf.PLAIN, 1.0, 1.0, 0.0, DefaultGrf.encodeColor(Color.BLACK)};

        private double get(int attr) {
            return values[attr - Grf.GRF__STYLE];
        }

        private Look with(int attr, double value) {
            Look out = new Look();
            System.arraycopy(values, 0, out.values, 0, values.length);
            out.values[attr - Grf.GRF__STYLE] = value;
            return out;
        }

        /** The size, one at or below zero counting as 1. */
        private double size() {
            double size = get(Grf.GRF__SIZE);
            return size > 0.0 ? size : 1.0;
        }

        private Color colour() {
            return new Color(DefaultGrf.argb(get(Grf.GRF__COLOUR)), true);
        }

        private boolean drawsLinesAs(Look other) {
            return other != null
                    && get(Grf.GRF__STYLE) == other.get(Grf.GRF__STYLE)
                    && get(Grf.GRF__WIDTH) == other.get(Grf.GRF__WIDTH)
                    && get(Grf.GRF__COLOUR) == other.get(Grf.GRF__COLOUR);
        }

        private BasicStroke stroke() {
            return (BasicStroke)
                    DefaultGrf.lineStroke((int) get(Grf.GRF__STYLE), (float) Math.max(1.0, get(Grf.GRF__WIDTH)));
        }
    }

    /** Something drawn: a line or a set of markers if {@code text} is null. */
    private static final class Item {
        private final Look look;
        private final double[] xyz;
        private final boolean marks;
        private final int type;

        /** The height of a character, or of a marker. */
        private final double height;

        private final TextItem text;

        private Item(Look look, double[] xyz, boolean marks, int type, double height, TextItem text) {
            this.look = look;
            this.xyz = xyz;
            this.marks = marks;
            this.type = type;
            this.height = height;
            this.text = text;
        }
    }

    /** A text as one of four boxes, of which the one that reads normally is painted. */
    private static final class TextItem {
        /** The outline, in units of the height of a character, with y down as in {@link TextLayout}. */
        private final Path2D outline;

        private final double[] ref;
        private final double[] up;
        private final double[] norm;

        /** Whether seen as it is, from behind, upside down, or both. */
        private final TextBox[] turned = new TextBox[4];

        private TextItem(Path2D outline, float[] ref, float[][] axes) {
            this.outline = outline;
            this.ref = doubles(ref);
            this.up = doubles(axes[1]);
            this.norm = doubles(axes[2]);
        }
    }

    /** Where a text is: the corners of its box, where its outline starts, and the directions of that. */
    private static final class TextBox {
        private final float[][] corners;
        private final double[] start;
        private final double[] along;
        private final double[] down;

        private TextBox(float[][] corners, double[] start, double[] along, double[] down) {
            this.corners = corners;
            this.start = start;
            this.along = along;
            this.down = down;
        }
    }

    /** What a font measures of a text, in units of the height of a character. */
    private static final class Measured {
        private final TextLayout layout;
        private final float above;
        private final float below;
        private final float width;

        private Measured(String text, Font font) {
            layout = new TextLayout(text, font.deriveFont(OUTLINE_SIZE), new FontRenderContext(null, true, true));
            above = layout.getAscent() / OUTLINE_SIZE;
            below = layout.getDescent() / OUTLINE_SIZE;
            // A margin of a tenth of the height at each end, as C's logging module has.
            width = layout.getAdvance() / OUTLINE_SIZE + 0.2f * above;
        }
    }

    /** A camera and a page: graphics coordinates to pixels. */
    private static final class View {
        private final Projection3D projection;
        private final double nearest;
        private final double scale;
        private final double x0;
        private final double y0;
        private final int width;
        private final int height;

        private View(Camera3D camera, int width, int height) {
            projection = camera.getProjection();
            nearest = NEAREST * projection.getScreen();
            double[] win = camera.window();
            scale = Math.min(width / (win[1] - win[0]), height / (win[3] - win[2])) / LABEL_ROOM;
            x0 = 0.5 * width - scale * 0.5 * (win[0] + win[1]);
            y0 = 0.5 * height + scale * 0.5 * (win[2] + win[3]);
            this.width = width;
            this.height = height;
        }

        private boolean isInFront(double depth) {
            return !projection.isPerspective() || depth >= nearest;
        }

        /** Whether the back of the plane of a text is seen. */
        private boolean isFromBehind(TextItem text) {
            double[] n = projection.turn(text.norm[0], text.norm[1], text.norm[2]);
            if (!projection.isPerspective()) {
                return n[2] > 0.0;
            }
            return Projection3D.dot(n, projection.see(text.ref[0], text.ref[1], text.ref[2])) > 0.0;
        }

        /** Whether the up vector of a text points down the screen at its reference position. */
        private boolean isUpsideDown(TextItem text) {
            double[] up = projection.turn(text.up[0], text.up[1], text.up[2]);
            if (!projection.isPerspective()) {
                return up[1] < 0.0;
            }
            // The sign of the rate of change of v/w, the distance up the screen, along the vector.
            double[] p = projection.see(text.ref[0], text.ref[1], text.ref[2]);
            return up[1] * p[2] - p[1] * up[2] < 0.0;
        }

        /** The pixel of a position in the axes of the camera that is in front of the eye. */
        private double[] pixel(double u, double v, double w) {
            double f = scale * projection.scale(w);
            return new double[] {x0 - f * u, y0 - f * v};
        }
    }

    private final JComponent component;

    private final Look[] looks = {new Look(), new Look(), new Look()};

    private List<Item> items = new ArrayList<>();

    /** The smallest box that holds what was drawn, meaningless until something has been. */
    private double[] bounds = emptyBounds();

    private double[] box;
    private Camera3D camera;

    /** The height of a character, zero for one that follows the graphics box. */
    private double charHeight;

    private Font font = new Font(Font.SANS_SERIF, Font.PLAIN, 14);
    private Color background;

    /** Creates an object to be painted onto the whole of whatever {@link #paint(Graphics)} is given. */
    public DefaultGrf3D() {
        this(null);
    }

    /**
     * Creates an object to be painted onto a component, whose size is the size of the picture however
     * little of it has to be painted again.
     *
     * @param component the component, or null for none
     */
    public DefaultGrf3D(JComponent component) {
        this.component = component;
    }

    private static double[] emptyBounds() {
        double big = Double.MAX_VALUE;
        return new double[] {big, big, big, -big, -big, -big};
    }

    private static double[] doubles(float[] a) {
        return new double[] {a[0], a[1], a[2]};
    }

    /**
     * Sets the box that the automatic viewpoint shows and that the height of a character follows. A
     * Plot3D sets its own graphics box here, when it is given an object that has none.
     *
     * @param graphbox two opposite corners, {@code {x1, y1, z1, x2, y2, z2}}, or null for the
     *     smallest box that holds what was drawn
     * @throws IllegalArgumentException if there are not six finite values, or the box has no extent
     *     on an axis
     */
    public void setGraphicsBox(double[] graphbox) {
        if (graphbox != null) {
            Camera3D.checkBox(graphbox);
        }
        box = graphbox == null ? null : graphbox.clone();
    }

    /**
     * Returns the box set by {@link #setGraphicsBox}.
     *
     * @return two opposite corners, or null if none is set
     */
    public double[] getGraphicsBox() {
        return box == null ? null : box.clone();
    }

    /**
     * Sets the viewpoint for the paintings to come.
     *
     * @param camera the viewpoint, or null for the automatic one ({@link Camera3D#automatic}) of the
     *     graphics box
     */
    public void setCamera(Camera3D camera) {
        this.camera = camera;
    }

    /**
     * Returns the viewpoint set by {@link #setCamera}.
     *
     * @return the viewpoint, or null for the automatic one
     */
    public Camera3D getCamera() {
        return camera;
    }

    /**
     * Sets the height of a character of size 1 in what is drawn from now on. Text drawn already keeps
     * its height.
     *
     * @param height the height in graphics coordinates
     * @throws IllegalArgumentException if the height is not finite and above zero
     */
    public void setCharHeight(double height) {
        if (!(height > 0.0 && height <= Double.MAX_VALUE)) {
            throw new IllegalArgumentException("the height of a character must be above zero, not " + height);
        }
        charHeight = height;
    }

    /**
     * Returns the height of a character of size 1.
     *
     * @return the height in graphics coordinates; until {@link #setCharHeight} is called, a thirtieth
     *     of the mean side of the graphics box, or of 1 if there is none
     */
    public double getCharHeight() {
        if (charHeight > 0.0) {
            return charHeight;
        }
        if (box == null) {
            return CHARACTER_FRACTION;
        }
        double sides = Math.abs(box[3] - box[0]) + Math.abs(box[4] - box[1]) + Math.abs(box[5] - box[2]);
        return CHARACTER_FRACTION * sides / 3.0;
    }

    /**
     * Sets the font of the text drawn from now on.
     *
     * @param font the font, whose size is not used
     */
    public void setFont(Font font) {
        this.font = Objects.requireNonNull(font, "font");
    }

    /**
     * Returns the font.
     *
     * @return the font of text whose font attribute is zero
     */
    public Font getFont() {
        return font;
    }

    /**
     * Sets the colour that the box of each text is filled with before the text is painted, so that
     * lines drawn earlier stop short of it.
     *
     * @param background the colour, or null to paint text over whatever is there, as is the case until
     *     this is called
     */
    public void setBackground(Color background) {
        this.background = background;
    }

    /**
     * Returns the colour set by {@link #setBackground}.
     *
     * @return the colour, or null if none is set
     */
    public Color getBackground() {
        return background;
    }

    private static int primitive(int prim) {
        return GrfPage.primIndex(prim);
    }

    /**
     * Enquires or sets a graphics attribute of a kind of primitive.
     *
     * @throws AstException with status {@code AST__GRFER} if there is no such attribute
     */
    @Override
    public double attr(int attr, double value, int prim) {
        if (attr < Grf.GRF__STYLE || attr > Grf.GRF__COLOUR) {
            throw new AstException(
                    "DefaultGrf3D: Unknown graphics attribute '" + attr + "' requested.", AstException.AST__GRFER);
        }
        Look look = looks[primitive(prim)];
        if (value != AstObject.AST__BAD) {
            looks[primitive(prim)] = look.with(attr, value);
        }
        return look.get(attr);
    }

    /** No capability is supported, as in C's logging module. */
    @Override
    public int cap(int cap, int value) {
        return 0;
    }

    /** Does nothing, since what is drawn is seen when it is painted. */
    @Override
    public void flush() {
        // Nothing is waiting to be drawn.
    }

    private void extend(double x, double y, double z) {
        double[] p = {x, y, z};
        for (int i = 0; i < 3; i++) {
            if (Double.isFinite(p[i])) {
                bounds[i] = Math.min(bounds[i], p[i]);
                bounds[i + 3] = Math.max(bounds[i + 3], p[i]);
            }
        }
    }

    private double[] positions(int n, float[] x, float[] y, float[] z) {
        double[] out = new double[3 * n];
        for (int i = 0; i < n; i++) {
            out[3 * i] = x[i];
            out[3 * i + 1] = y[i];
            out[3 * i + 2] = z[i];
            extend(x[i], y[i], z[i]);
        }
        return out;
    }

    /**
     * Draws a line. A position that is not finite breaks it.
     *
     * @throws AstException with status {@code AST__GRFER} if there are fewer than {@code n} positions
     */
    @Override
    public void line(int n, float[] x, float[] y, float[] z) {
        LogGrf3D.checkPoints("line", n, x, y, z);
        items.add(new Item(looks[Grf.GRF__LINE], positions(n, x, y, z), false, 0, 0.0, null));
    }

    /**
     * Draws markers, which face the viewer.
     *
     * @param type one of the constants of {@link DefaultGrfMarker}
     * @throws AstException with status {@code AST__GRFER} if there are fewer than {@code n} positions
     */
    @Override
    public void mark(int n, float[] x, float[] y, float[] z, int type, float[] norm) {
        LogGrf3D.checkPoints("mark", n, x, y, z);
        Look look = looks[Grf.GRF__MARK];
        items.add(new Item(look, positions(n, x, y, z), true, type, getCharHeight() * look.size(), null));
    }

    private double textHeight() {
        return getCharHeight() * looks[Grf.GRF__TEXT].size();
    }

    private Measured measure(String text) {
        int index = (int) looks[Grf.GRF__TEXT].get(Grf.GRF__FONT);
        return new Measured(
                text, index == 0 ? font : DefaultGrfFontManager.getReference().getFont(index));
    }

    private static float[] reversed(float[] a) {
        return new float[] {-a[0], -a[1], -a[2]};
    }

    /** The code of one direction of the justification after the text has been turned in it. */
    private static char swap(char code, String from, String to) {
        int i = from.indexOf(code);
        return i < 0 ? code : to.charAt(i);
    }

    /**
     * Draws text in the plane at right angles to {@code norm}.
     *
     * @throws AstException with status {@code AST__GRFER} if {@code norm} has no length, or {@code up}
     *     has none or is parallel to it
     */
    @Override
    public void text(String text, float[] ref, String just, float[] up, float[] norm) {
        if (text == null || text.isEmpty()) {
            return;
        }
        float[][] axes = TextPlane.axes("DefaultGrf3D", up, norm);
        Measured m = measure(text);
        double height = textHeight();
        TextItem item = new TextItem(new Path2D.Double(m.layout.getOutline(null)), ref, axes);
        char vj = just != null && !just.isEmpty() ? just.charAt(0) : 'C';
        char hj = just != null && just.length() > 1 ? just.charAt(1) : 'C';
        for (int k = 0; k < 4; k++) {
            boolean behind = (k & 1) != 0;
            boolean upsideDown = (k & 2) != 0;
            // Text seen from behind is turned about its up vector, and text upside down about its
            // normal, with the justification changed so that it keeps its place: C's FlipTextAxes.
            char h = behind == upsideDown ? hj : swap(hj, "LR", "RL");
            char v = upsideDown ? swap(vj, "BMT", "TTM") : vj;
            float[] tx = behind == upsideDown ? axes[0] : reversed(axes[0]);
            float[] ty = upsideDown ? reversed(axes[1]) : axes[1];
            item.turned[k] = place(m, ref, v + String.valueOf(h), tx, ty, height);
        }
        extend(ref[0], ref[1], ref[2]);
        items.add(new Item(looks[Grf.GRF__TEXT], null, false, 0, height, item));
    }

    private static TextBox place(Measured m, float[] ref, String just, float[] tx, float[] ty, double height) {
        float[][] corners = measuredBox(m, ref, just, new float[][] {tx, ty}, height);
        double[] start = new double[3];
        double[] along = new double[3];
        double[] down = new double[3];
        for (int i = 0; i < 3; i++) {
            start[i] = corners[3][i] + 0.1 * m.above * height * tx[i];
            along[i] = height / OUTLINE_SIZE * tx[i];
            down[i] = -height / OUTLINE_SIZE * ty[i];
        }
        return new TextBox(corners, start, along, down);
    }

    /**
     * Returns the box a text occupies.
     *
     * @throws AstException with status {@code AST__GRFER} if {@code norm} has no length, or {@code up}
     *     has none or is parallel to it
     */
    @Override
    public float[][] txExt(String text, float[] ref, String just, float[] up, float[] norm) {
        if (text == null || text.isEmpty()) {
            return new float[][] {new float[4], new float[4], new float[4], new float[3]};
        }
        float[][] axes = TextPlane.axes("DefaultGrf3D", up, norm);
        Measured m = measure(text);
        return measuredBox(m, ref, just, axes, textHeight());
    }

    /** The box of a text, as {@link TextPlane#box} gives it but with the justification "M" as well. */
    private static float[][] measuredBox(Measured m, float[] ref, String just, float[][] axes, double height) {
        if (just == null || just.isEmpty() || just.charAt(0) != 'M') {
            return TextPlane.box(ref, just, axes, m.width, m.above, m.below, (float) height);
        }
        // The bottom of the box is as far below the baseline as the text descends.
        float[] baseline = new float[3];
        for (int i = 0; i < 3; i++) {
            baseline[i] = ref[i] + (float) height * m.below * axes[1][i];
        }
        return TextPlane.box(baseline, "B" + just.substring(1), axes, m.width, m.above, m.below, (float) height);
    }

    @Override
    public float qch() {
        return (float) textHeight();
    }

    @Override
    public void clear() {
        items = new ArrayList<>();
        bounds = emptyBounds();
    }

    /**
     * Paints what has been drawn, from the viewpoint of {@link #setCamera}. The picture is the size of
     * the component this object was made with. Without one it is the size of the clip of {@code g},
     * or of the screen if it has no clip. An image does not tell its graphics how large it is: set a
     * clip, or use {@link #paint(Graphics2D, int, int)}, which is also the one to use where the clip
     * may be only a part of the picture.
     *
     * @param g the graphics to paint on, a {@link Graphics2D}
     * @throws IllegalStateException if this object has no component and {@code g} draws on an image
     *     and has no clip
     */
    @Override
    public void paint(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            if (component != null) {
                paint(g2, component.getWidth(), component.getHeight());
            } else {
                Rectangle page = g2.getClipBounds();
                if (page == null) {
                    GraphicsConfiguration device = g2.getDeviceConfiguration();
                    if (device.getDevice().getType() == GraphicsDevice.TYPE_IMAGE_BUFFER) {
                        throw new IllegalStateException("The size of the image is not known:"
                                + " set a clip, or use DefaultGrf3D.paint(Graphics2D, int, int)");
                    }
                    page = device.getBounds();
                }
                g2.translate(page.x, page.y);
                paint(g2, page.width, page.height);
            }
        } finally {
            g2.dispose();
        }
    }

    /**
     * Paints what has been drawn as a picture of a given size, from the viewpoint of {@link
     * #setCamera}. What is under the picture shows through it.
     *
     * @param g the graphics to paint on, which is left as it was
     * @param width the width of the picture
     * @param height the height of the picture
     */
    public void paint(Graphics2D g, int width, int height) {
        if (items.isEmpty() || width <= 0 || height <= 0) {
            return;
        }
        View view = view(width, height);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            // Lines that look the same and are drawn one after the other are painted together.
            Path2D lines = new Path2D.Double();
            Look look = null;
            for (Item item : items) {
                boolean isLine = item.text == null && !item.marks;
                if (look != null && !(isLine && item.look.drawsLinesAs(look))) {
                    paintLines(g2, lines, look);
                    lines.reset();
                    look = null;
                }
                if (isLine) {
                    look = item.look;
                    addLine(view, item.xyz, lines);
                } else if (item.marks) {
                    paintMarks(g2, view, item);
                } else {
                    paintText(g2, view, item);
                }
            }
            if (look != null) {
                paintLines(g2, lines, look);
            }
        } finally {
            g2.dispose();
        }
    }

    /** The pixel of a position in a picture of a given size, or null if it is behind the eye. */
    double[] toPage(double x, double y, double z, int width, int height) {
        View view = view(width, height);
        double[] p = view.projection.see(x, y, z);
        return view.isInFront(p[2]) ? view.pixel(p[0], p[1], p[2]) : null;
    }

    private View view(int width, int height) {
        Camera3D c = camera;
        if (c == null) {
            c = Camera3D.automatic(box == null ? drawnBox() : box);
        }
        return new View(c, width, height);
    }

    /** The box that holds what was drawn, with a side of some length on each axis. */
    private double[] drawnBox() {
        double[] b = bounds.clone();
        double longest = 0.0;
        for (int i = 0; i < 3; i++) {
            if (b[i] > b[i + 3]) {
                b[i] = 0.0;
                b[i + 3] = 0.0;
            }
            longest = Math.max(longest, b[i + 3] - b[i]);
        }
        double[] out = b.clone();
        for (int i = 0; i < 3; i++) {
            if (b[i] >= b[i + 3]) {
                double half = longest > 0.0 ? 0.5 * longest : Math.max(0.5, 0.5 * Math.abs(b[i]));
                out[i] = b[i] - half;
                out[i + 3] = b[i] + half;
            }
        }
        return out;
    }

    private static void paintLines(Graphics2D g, Path2D lines, Look look) {
        g.setColor(look.colour());
        g.setStroke(look.stroke());
        g.draw(lines);
    }

    /** Adds the parts of a line that are in front of the eye and near the page. */
    private static void addLine(View view, double[] xyz, Path2D path) {
        double[] last = null;
        double[] end = null;
        for (int i = 0; i < xyz.length; i += 3) {
            double[] p = view.projection.see(xyz[i], xyz[i + 1], xyz[i + 2]);
            if (!Double.isFinite(p[0] + p[1] + p[2])) {
                last = null;
                end = null;
                continue;
            }
            if (last != null) {
                end = addSegment(view, last, p, end, path);
            }
            last = p;
        }
    }

    /**
     * Adds the part of a segment that is in front of the eye and near the page.
     *
     * @param end where the path ends, or null if the segment does not carry on from there
     * @return where the path ends if the end of the segment was reached, or null
     */
    private static double[] addSegment(View view, double[] a, double[] b, double[] end, Path2D path) {
        boolean fromA = view.isInFront(a[2]);
        boolean toB = view.isInFront(b[2]);
        if (!fromA && !toB) {
            return null;
        }
        double[] p = fromA ? a : cut(view.nearest, b, a);
        double[] q = toB ? b : cut(view.nearest, a, b);
        double[] from = view.pixel(p[0], p[1], p[2]);
        double[] to = view.pixel(q[0], q[1], q[2]);
        double[] t = nearPage(view, from, to);
        if (t == null) {
            return null;
        }
        double dx = to[0] - from[0];
        double dy = to[1] - from[1];
        if (end == null || !fromA || t[0] > 0.0) {
            path.moveTo(from[0] + t[0] * dx, from[1] + t[0] * dy);
        }
        path.lineTo(from[0] + t[1] * dx, from[1] + t[1] * dy);
        return toB && t[1] == 1.0 ? to : null;
    }

    /** The point at a depth on the segment from {@code front}, which is in front of it, to {@code behind}. */
    private static double[] cut(double depth, double[] front, double[] behind) {
        double t = (front[2] - depth) / (front[2] - behind[2]);
        return new double[] {front[0] + t * (behind[0] - front[0]), front[1] + t * (behind[1] - front[1]), depth};
    }

    /**
     * The fractions of a segment between which it is within a page's width and height of the page, or
     * null if it never is. Java 2D is slow with a dashed line that goes far off the page.
     */
    private static double[] nearPage(View view, double[] from, double[] to) {
        double[] t = {0.0, 1.0};
        double[] size = {view.width, view.height};
        for (int i = 0; i < 2; i++) {
            double d = to[i] - from[i];
            double lo = -size[i] - from[i];
            double hi = 2.0 * size[i] - from[i];
            if (d == 0.0) {
                if (lo > 0.0 || hi < 0.0) {
                    return null;
                }
            } else {
                t[0] = Math.max(t[0], Math.min(lo / d, hi / d));
                t[1] = Math.min(t[1], Math.max(lo / d, hi / d));
            }
        }
        return t[0] <= t[1] ? t : null;
    }

    private static void paintMarks(Graphics2D g, View view, Item item) {
        g.setColor(item.look.colour());
        g.setStroke(item.look.stroke());
        for (int i = 0; i < item.xyz.length; i += 3) {
            double[] p = view.projection.see(item.xyz[i], item.xyz[i + 1], item.xyz[i + 2]);
            if (!Double.isFinite(p[0] + p[1] + p[2]) || !view.isInFront(p[2])) {
                continue;
            }
            double[] at = view.pixel(p[0], p[1], p[2]);
            double size = item.height * view.scale * view.projection.scale(p[2]);
            if (nearPage(view, at, at) != null) {
                DefaultGrfMarker.draw(g, item.type, at[0], at[1], size);
            }
        }
    }

    private void paintText(Graphics2D g, View view, Item item) {
        TextItem text = item.text;
        TextBox box = text.turned[(view.isFromBehind(text) ? 1 : 0) + (view.isUpsideDown(text) ? 2 : 0)];
        Path2D edge = new Path2D.Double();
        double[] lo = {Double.MAX_VALUE, Double.MAX_VALUE};
        double[] hi = {-Double.MAX_VALUE, -Double.MAX_VALUE};
        for (int i = 0; i < 4; i++) {
            double[] p = view.projection.see(box.corners[0][i], box.corners[1][i], box.corners[2][i]);
            if (!Double.isFinite(p[0] + p[1] + p[2]) || !view.isInFront(p[2])) {
                return;
            }
            double[] at = view.pixel(p[0], p[1], p[2]);
            for (int j = 0; j < 2; j++) {
                lo[j] = Math.min(lo[j], at[j]);
                hi[j] = Math.max(hi[j], at[j]);
            }
            if (i == 0) {
                edge.moveTo(at[0], at[1]);
            } else {
                edge.lineTo(at[0], at[1]);
            }
        }
        edge.closePath();
        if (hi[0] < 0.0 || lo[0] > view.width || hi[1] < 0.0 || lo[1] > view.height) {
            return;
        }
        if (background != null) {
            g.setColor(background);
            g.fill(edge);
        }
        g.setColor(item.look.colour());
        g.fill(projected(view, text.outline, box));
    }

    /** The outline of a text on the page: each of its points put in space and through the camera. */
    private static Path2D projected(View view, Path2D outline, TextBox box) {
        double[] o = view.projection.see(box.start[0], box.start[1], box.start[2]);
        double[] a = view.projection.turn(box.along[0], box.along[1], box.along[2]);
        double[] d = view.projection.turn(box.down[0], box.down[1], box.down[2]);
        Path2D out = new Path2D.Double(outline.getWindingRule());
        double[] c = new double[6];
        for (PathIterator it = outline.getPathIterator(null); !it.isDone(); it.next()) {
            int op = it.currentSegment(c);
            int points = op == PathIterator.SEG_CLOSE
                    ? 0
                    : op == PathIterator.SEG_CUBICTO ? 3 : op == PathIterator.SEG_QUADTO ? 2 : 1;
            for (int i = 0; i < points; i++) {
                double x = c[2 * i];
                double y = c[2 * i + 1];
                double[] at =
                        view.pixel(o[0] + x * a[0] + y * d[0], o[1] + x * a[1] + y * d[1], o[2] + x * a[2] + y * d[2]);
                c[2 * i] = at[0];
                c[2 * i + 1] = at[1];
            }
            switch (op) {
                case PathIterator.SEG_MOVETO:
                    out.moveTo(c[0], c[1]);
                    break;
                case PathIterator.SEG_LINETO:
                    out.lineTo(c[0], c[1]);
                    break;
                case PathIterator.SEG_QUADTO:
                    out.quadTo(c[0], c[1], c[2], c[3]);
                    break;
                case PathIterator.SEG_CUBICTO:
                    out.curveTo(c[0], c[1], c[2], c[3], c[4], c[5]);
                    break;
                case PathIterator.SEG_CLOSE:
                    out.closePath();
                    break;
                default:
                    throw new AstException("DefaultGrf3D: unexpected path segment " + op, AstException.AST__INTER);
            }
        }
        return out;
    }
}
