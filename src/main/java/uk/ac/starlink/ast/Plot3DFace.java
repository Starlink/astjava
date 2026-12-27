package uk.ac.starlink.ast;

import java.awt.Graphics;
import java.util.Arrays;

/**
 * The Grf of one of a Plot3D's three Plots: it draws what the Plot draws on the face of the graphics
 * box the Plot is on, through the {@link Grf3D} the Plot3D has at the time.
 *
 * <p>The face is the one that meets the corner the RootCorner attribute names, and text and markers
 * on it are to be read from outside the box.
 *
 * <p>Ported from C {@code plot3d.c} ({@code Plot3DAttr}, {@code Plot3DCap}, {@code Plot3DFlush},
 * {@code Plot3DLine}, {@code Plot3DMark}, {@code Plot3DQch}, {@code Plot3DScales}, {@code
 * Plot3DText} and {@code Plot3DTxExt}) with Rust {@code plot3d/face.rs}.
 */
final class Plot3DFace implements Grf {

    private final Plot3D owner;

    /** Which Plot this is the Grf of: {@link Plot3D#XY}, {@link Plot3D#XZ} or {@link Plot3D#YZ}. */
    private final int plane;

    /** The graphics axes that the Plot's two axes are, and the one that is constant on the face, from 0. */
    private final int ax1;

    private final int ax2;

    private final int constant;

    /**
     * @param owner the Plot3D
     * @param plane {@link Plot3D#XY}, {@link Plot3D#XZ} or {@link Plot3D#YZ}
     */
    Plot3DFace(Plot3D owner, int plane) {
        this.owner = owner;
        this.plane = plane;
        switch (plane) {
            case Plot3D.XY:
                ax1 = 0;
                ax2 = 1;
                constant = 2;
                break;
            case Plot3D.XZ:
                ax1 = 0;
                ax2 = 2;
                constant = 1;
                break;
            case Plot3D.YZ:
                ax1 = 1;
                ax2 = 2;
                constant = 0;
                break;
            default:
                throw Plot3D.badPlane(plane);
        }
    }

    private Grf3D grf() {
        return owner.getGrf3D();
    }

    /** Whether the face is at the upper limit of its constant axis. */
    private boolean upper() {
        return (owner.faceCorner() & (1 << constant)) != 0;
    }

    /** The graphics coordinate that is constant on the face. */
    private float level() {
        return (float) owner.graphicsBox()[constant + (upper() ? 3 : 0)];
    }

    /** The three coordinates of {@code n} points on the face. */
    private float[][] points(int n, float[] x, float[] y) {
        float[] level = new float[n];
        Arrays.fill(level, level());
        float[][] out = new float[3][];
        out[ax1] = x;
        out[ax2] = y;
        out[constant] = level;
        return out;
    }

    /** A 3-vector with {@code x} and {@code y} on the Plot's axes and {@code c} on the constant one. */
    private float[] vector(float x, float y, float c) {
        float[] out = new float[3];
        out[ax1] = x;
        out[ax2] = y;
        out[constant] = c;
        return out;
    }

    /** The normal to the face that points out of the box. */
    private float[] norm() {
        return vector(0f, 0f, upper() ? 1f : -1f);
    }

    @Override
    public void paint(Graphics g2) {
        grf().paint(g2);
    }

    @Override
    public void clear() {
        grf().clear();
    }

    @Override
    public void flush() throws Exception {
        grf().flush();
    }

    @Override
    public void line(int n, float[] x, float[] y) throws Exception {
        float[][] p = points(n, x, y);
        grf().line(n, p[0], p[1], p[2]);
    }

    @Override
    public void mark(int n, float[] x, float[] y, int type) throws Exception {
        float[][] p = points(n, x, y);
        grf().mark(n, p[0], p[1], p[2], type, norm());
    }

    @Override
    public void text(String text, float x, float y, String just, float upx, float upy) throws Exception {
        grf().text(text, vector(x, y, level()), just, vector(upx, upy, 0f), norm());
    }

    @Override
    public double attr(int attr, double value, int prim) throws Exception {
        return grf().attr(attr, value, prim);
    }

    /** The one character height of the Grf3D, for both axes: the graphics axes have the same scale. */
    @Override
    public float[] qch() throws Exception {
        float ch = grf().qch();
        return new float[] {ch, ch};
    }

    @Override
    public float[][] txExt(String text, float x, float y, String just, float upx, float upy) throws Exception {
        float[][] box = grf().txExt(text, vector(x, y, level()), just, vector(upx, upy, 0f), norm());
        return new float[][] {box[ax1], box[ax2]};
    }

    @Override
    public float[] scales() {
        return new float[] {1f, 1f};
    }

    /** Scales are known here, and C requires a Grf3D to support "M" justification; the rest is the Grf3D's. */
    @Override
    public int cap(int cap, int value) {
        return cap == GRF__SCALES || cap == GRF__MJUST ? 1 : grf().cap(cap, value);
    }

    @Override
    public String toString() {
        return "Plot3DFace(" + plane + ")";
    }

    /**
     * The Grf of the Plot that a Plot3D itself is, which draws nothing: the graphics attributes of a
     * marker or a text string, which that Plot sets, go to the Grf3D, and anything else is an error.
     */
    static final class Part implements Grf {

        private final Plot3D owner;

        Part(Plot3D owner) {
            this.owner = owner;
        }

        private static AstException refused(String function) {
            return Ast.err(
                    AstException.AST__INTER,
                    function + "(Plot3D): The Plot part of a Plot3D draws nothing (internal AST programming error).");
        }

        @Override
        public void paint(Graphics g2) {
            owner.getGrf3D().paint(g2);
        }

        @Override
        public void clear() {
            owner.getGrf3D().clear();
        }

        @Override
        public void flush() {
            throw refused("astGFlush");
        }

        @Override
        public void bBuf() {
            throw refused("astGBBuf");
        }

        @Override
        public void eBuf() {
            throw refused("astGEBuf");
        }

        @Override
        public void line(int n, float[] x, float[] y) {
            throw refused("astGLine");
        }

        @Override
        public void mark(int n, float[] x, float[] y, int type) {
            throw refused("astGMark");
        }

        @Override
        public void text(String text, float x, float y, String just, float upx, float upy) {
            throw refused("astGText");
        }

        @Override
        public double attr(int attr, double value, int prim) throws Exception {
            return owner.getGrf3D().attr(attr, value, prim);
        }

        @Override
        public float[] qch() {
            throw refused("astGQch");
        }

        @Override
        public float[][] txExt(String text, float x, float y, String just, float upx, float upy) {
            throw refused("astGTxExt");
        }

        @Override
        public float[] scales() {
            throw refused("astGScales");
        }

        @Override
        public int cap(int cap, int value) {
            return 0;
        }
    }
}
