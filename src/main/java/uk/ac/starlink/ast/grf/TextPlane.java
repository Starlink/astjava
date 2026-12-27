package uk.ac.starlink.ast.grf;

import uk.ac.starlink.ast.AstException;

/**
 * Text laid out in a plane of 3-dimensional space.
 *
 * <p>The arithmetic is in single precision, in the order of the C it is ported from: the {@code
 * TextAxes} and {@code TextBox} functions of C {@code grf3d_log.c}, with Rust {@code
 * grf/model3d.rs}.
 */
final class TextPlane {

    private TextPlane() {}

    /** The vector product of {@code a} and {@code b}. */
    static float[] cross(float[] a, float[] b) {
        return new float[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    /** Divides {@code a} by its length; false, leaving it alone, if its length is not above zero. */
    static boolean normalise(float[] a) {
        float d = (float) Math.sqrt((double) (a[0] * a[0] + a[1] * a[1] + a[2] * a[2]));
        if (d > 0.0f) {
            a[0] /= d;
            a[1] /= d;
            a[2] /= d;
            return true;
        }
        return false;
    }

    /**
     * The unit vectors {@code {tx, ty, tz}} of the text plane: {@code tx} along the baseline, {@code
     * ty} the up vector's part in the plane and {@code tz} along the normal. The plane is never
     * turned to face a viewer.
     *
     * @param caller the name of the calling function, for the error messages
     * @throws AstException if the normal has no length, or the up vector has none or is parallel to it
     */
    static float[][] axes(String caller, float[] up, float[] norm) {
        float[] tz = norm.clone();
        if (!normalise(tz)) {
            throw new AstException(caller + ": Zero length normal vector supplied.", AstException.AST__GRFER);
        }
        // The up direction is formed from the baseline before that is normalised, as in C.
        float[] tx = cross(up, tz);
        float[] ty = cross(tz, tx);
        if (!normalise(tx) || !normalise(ty)) {
            throw new AstException(
                    caller + ": Zero length up-vector supplied (or the up-vector is parallel to the normal vector).",
                    AstException.AST__GRFER);
        }
        return new float[][] {tx, ty, tz};
    }

    /**
     * The box of a text whose lengths are in units of which {@code worldPerUnit} make one unit of
     * graphics coordinates.
     *
     * @param ref the reference position
     * @param just the justification: a first character other than T, C or B, or a second other than L,
     *     C or R, is taken as C
     * @param axes the vectors {@link #axes} gives
     * @param width the width of the box
     * @param above how far the text rises above its baseline
     * @param below how far it descends below its baseline
     * @param worldPerUnit the graphics coordinates in one of those units
     * @return {@code {xb, yb, zb, bl}}: the corners anticlockwise from the bottom left, then the left
     *     end of the baseline
     */
    static float[][] box(
            float[] ref, String just, float[][] axes, float width, float above, float below, float worldPerUnit) {
        char vj = just != null && !just.isEmpty() ? just.charAt(0) : 'C';
        char hj = just != null && just.length() > 1 ? just.charAt(1) : 'C';
        float[] tx = axes[0];
        float[] ty = axes[1];
        float s = worldPerUnit;

        // The offset of the centre of the box from the reference point, along the baseline and up.
        float cxOff = 0.0f;
        float cyOff;
        if (vj == 'B') {
            cyOff = 0.5f * (above - below);
        } else if (vj == 'T') {
            cyOff = -0.5f * (above + below);
        } else {
            cyOff = 0.5f * -below;
        }
        if (hj == 'L') {
            cxOff = 0.5f * width;
        } else if (hj == 'R') {
            cxOff = -0.5f * width;
        }
        float halfW = 0.5f * width;
        float halfH = 0.5f * (above + below);
        // The bottom of the box is the line of the descenders, so the baseline is above it.
        float blX = cxOff - halfW;
        float blY = cyOff - 0.5f * (above - below);

        float[][] out = new float[4][];
        out[3] = new float[3];
        for (int i = 0; i < 3; i++) {
            float c = ref[i] + s * (cxOff * tx[i] + cyOff * ty[i]);
            float w = s * halfW * tx[i];
            float h = s * halfH * ty[i];
            out[i] = new float[] {c - w - h, c + w - h, c + w + h, c - w + h};
            out[3][i] = ref[i] + s * (blX * tx[i] + blY * ty[i]);
        }
        return out;
    }
}
