package uk.ac.starlink.ast.grf;

import uk.ac.starlink.ast.AstException;

/**
 * The projection of 3-dimensional graphics coordinates onto a screen that the camera of C's {@code
 * grf3d_log.c} makes: perspective onto a plane at a distance from the eye, or, if that distance is
 * zero, orthographic.
 *
 * <p>A position is first turned into the axes of the camera: u, which points to the left of the
 * screen, v, which points up it, and w, which points from the eye to the target.
 */
final class Projection3D {

    private final double[] eye;
    private final double[] u;
    private final double[] v;
    private final double[] w;
    private final double screen;

    /**
     * C's {@code astGrf3DLogSetCamera}.
     *
     * @param eye the position of the eye
     * @param target the position looked at, which is at the origin of the screen
     * @param up the direction that is up on the screen; it need not be at right angles to the line of
     *     sight
     * @param screen the distance from the eye to the screen, zero for an orthographic projection
     * @throws AstException with status {@code AST__GRFER} if the eye is at the target, or {@code up}
     *     has no length or is along the line of sight
     */
    Projection3D(double[] eye, double[] target, double[] up, double screen) {
        this.eye = eye.clone();
        this.screen = screen;
        w = unit(new double[] {target[0] - eye[0], target[1] - eye[1], target[2] - eye[2]});
        v = unit(cross(cross(w, up), w));
        u = unit(cross(v, w));
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double[] unit(double[] a) {
        double d = Math.sqrt(dot(a, a));
        if (d > 0.0) {
            return new double[] {a[0] / d, a[1] / d, a[2] / d};
        }
        throw new AstException(
                "Camera3D: the eye, the target and the up vector do not define a view.", AstException.AST__GRFER);
    }

    static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    double[] getEye() {
        return eye.clone();
    }

    /** Whether positions behind the eye cannot be projected. */
    boolean isPerspective() {
        return screen != 0.0;
    }

    /** The distance from the eye to the screen, zero for an orthographic projection. */
    double getScreen() {
        return screen;
    }

    /** A direction in the axes of the camera. */
    double[] turn(double x, double y, double z) {
        double[] d = {x, y, z};
        return new double[] {dot(u, d), dot(v, d), dot(w, d)};
    }

    /** A position in the axes of the camera, from the eye. */
    double[] see(double x, double y, double z) {
        return turn(x - eye[0], y - eye[1], z - eye[2]);
    }

    /**
     * What a distance across the line of sight, {@code depth} in front of the eye, is multiplied by
     * on the screen.
     */
    double scale(double depth) {
        return screen == 0.0 ? 1.0 : screen / depth;
    }

    /**
     * C's {@code transform} for a position.
     *
     * @return the distances to the right and up on the screen, or null if the projection is in
     *     perspective and the position is not in front of the eye
     */
    double[] project(double x, double y, double z) {
        double[] p = see(x, y, z);
        if (screen != 0.0 && p[2] <= 0.0) {
            return null;
        }
        double f = scale(p[2]);
        return new double[] {-f * p[0], f * p[1]};
    }

    /**
     * C's {@code astGrf3DLogFitWindow}: the part of the screen that holds the corners of a box in
     * front of the eye, with a margin of a twentieth at each side.
     *
     * @param box two opposite corners, {@code {x1, y1, z1, x2, y2, z2}}
     * @return {@code {left, right, bottom, top}}
     * @throws AstException with status {@code AST__GRFER} if the corners do not span an area
     */
    double[] fit(double[] box) {
        double[] win = {Double.MAX_VALUE, -Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE};
        for (int i = 0; i < 8; i++) {
            double[] p = project(box[(i & 1) * 3], box[(i >> 1 & 1) * 3 + 1], box[(i >> 2) * 3 + 2]);
            if (p != null) {
                win[0] = Math.min(win[0], p[0]);
                win[1] = Math.max(win[1], p[0]);
                win[2] = Math.min(win[2], p[1]);
                win[3] = Math.max(win[3], p[1]);
            }
        }
        if (win[0] < win[1] && win[2] < win[3]) {
            double dx = 0.05 * (win[1] - win[0]);
            double dy = 0.05 * (win[3] - win[2]);
            return new double[] {win[0] - dx, win[1] + dx, win[2] - dy, win[3] + dy};
        }
        throw new AstException(
                "Camera3D: the box does not project onto a part of the screen.", AstException.AST__GRFER);
    }
}
