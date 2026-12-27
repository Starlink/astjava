package uk.ac.starlink.ast;

import java.awt.Graphics;

/**
 * Interface for the graphics functions a <code>Plot3D</code> draws with.
 * It is to a <code>Plot3D</code> what {@link Grf} is to a
 * <code>Plot</code>: an object of this type is given to a
 * <code>Plot3D</code>, whose drawing methods call these ones.
 * The attribute, primitive and capability codes are the
 * <code>GRF__</code> constants of {@link Grf}.
 *
 * <p>Positions are in 3-dimensional graphics coordinates, the
 * coordinates of the base Frame of the <code>Plot3D</code>, which have the
 * same scale on each axis and are right handed.
 * What the viewer sees, such as the direction the drawing is seen from, is
 * the implementation's own business: a <code>Plot3D</code> knows nothing
 * of it. The implementations in the {@link uk.ac.starlink.ast.grf} package
 * draw on the screen and write a log of the calls.
 *
 * <p>This class corresponds to the functions of the C library's
 * <code>grf3d.h</code>, with <code>clear</code> and <code>paint</code>
 * added as {@link Grf} has them.
 */
public interface Grf3D {

    /**
     * Paints the graphics written to this object since its construction or
     * the last call of {@link #clear} into the graphics context given.
     *
     * @param   g  the graphics context, which will be cast to a
     *             {@link java.awt.Graphics2D}
     */
    void paint(Graphics g);

    /**
     * Clears all known graphics, so that a following call of
     * {@link #paint} draws nothing.
     */
    void clear();

    /**
     * Flushes all pending graphics to the output device.
     *
     * @throws  Exception  an Exception may be thrown if there is an error
     */
    void flush() throws Exception;

    /**
     * Draws a polyline (a set of connected lines).
     * Nothing should be drawn if <code>n</code> is less than 2.
     *
     * @param   n  the number of points
     * @param   x  an array of at least <code>n</code> x-coordinates
     * @param   y  an array of at least <code>n</code> y-coordinates
     * @param   z  an array of at least <code>n</code> z-coordinates
     *
     * @throws  Exception  an Exception may be thrown if there is an error
     */
    void line(int n, float[] x, float[] y, float[] z) throws Exception;

    /**
     * Displays markers at the given positions.
     * Nothing should be drawn if <code>n</code> is less than 1.
     *
     * @param   n     the number of markers
     * @param   x     an array of at least <code>n</code> x-coordinates
     * @param   y     an array of at least <code>n</code> y-coordinates
     * @param   z     an array of at least <code>n</code> z-coordinates
     * @param   type  an integer indicating the type of marker to plot
     * @param   norm  the 3-element vector {x, y, z} normal to the plane in
     *                which each marker is drawn
     *
     * @throws  Exception  an Exception may be thrown if there is an error
     */
    void mark(int n, float[] x, float[] y, float[] z, int type, float[] norm) throws Exception;

    /**
     * Displays a character string in a plane, at a given position.
     *
     * @param   text  the string to be displayed
     * @param   ref   the reference position {x, y, z}
     * @param   just  a character string which specifies the location within
     *                the text string which is to be placed at the reference
     *                position. The first character may be 'T' for "top",
     *                'C' for "centre", 'B' for "baseline" or 'M' for
     *                "bottom", the lowest point any character reaches; the
     *                second may be 'L' for "left", 'C' for "centre" or 'R'
     *                for "right". A <code>null</code> value is equivalent to
     *                "CC", and 'C' is used for a missing character. A Plot3D
     *                uses 'M' whatever {@link #cap} says of
     *                <code>GRF__MJUST</code>
     * @param   up    the 3-element vector {x, y, z} pointing from the
     *                bottom to the top of the text. Only its part in the
     *                text plane is used, and its length is not significant
     * @param   norm  the 3-element vector {x, y, z} normal to the text
     *                plane. The text reads from left to right when seen
     *                with this vector pointing towards the viewer. Its
     *                length is not significant
     *
     * @throws  Exception  an Exception may be thrown if there is an error,
     *                     such as a zero vector, or an up-vector parallel to
     *                     the normal
     */
    void text(String text, float[] ref, String just, float[] up, float[] norm) throws Exception;

    /**
     * Gets the extent of a character string: the corners of a box which
     * would enclose the string if it were displayed by {@link #text} with
     * the same arguments, including any leading or trailing spaces.
     *
     * @param   text  the string to be displayed
     * @param   ref   the reference position {x, y, z}
     * @param   just  a character string which specifies the location within
     *                the text string which is to be placed at the reference
     *                position. The first character may be 'T' for "top",
     *                'C' for "centre", 'B' for "baseline" or 'M' for
     *                "bottom", the lowest point any character reaches; the
     *                second may be 'L' for "left", 'C' for "centre" or 'R'
     *                for "right". A <code>null</code> value is equivalent to
     *                "CC", and 'C' is used for a missing character. A Plot3D
     *                uses 'M' whatever {@link #cap} says of
     *                <code>GRF__MJUST</code>
     * @param   up    the 3-element vector {x, y, z} pointing from the
     *                bottom to the top of the text. Only its part in the
     *                text plane is used, and its length is not significant
     * @param   norm  the 3-element vector {x, y, z} normal to the text
     *                plane. The text reads from left to right when seen
     *                with this vector pointing towards the viewer. Its
     *                length is not significant
     *
     * @return  a 4-element array {xb, yb, zb, bl}. The first three hold
     *          the x, y and z coordinates of the four corners,
     *          anti-clockwise from the bottom left as seen with the normal
     *          pointing towards the viewer; the last is the position
     *          {x, y, z} of the left end of the baseline. For an empty
     *          string every value is zero
     *
     * @throws  Exception  an Exception may be thrown if there is an error,
     *                     such as a zero vector, or an up-vector parallel to
     *                     the normal
     */
    float[][] txExt(String text, float[] ref, String just, float[] up, float[] norm) throws Exception;

    /**
     * Returns the character height in graphics coordinates. There is one
     * value, since the axes have the same scale.
     *
     * @return  the height of the characters
     *
     * @throws  Exception  an Exception may be thrown if there is an error
     */
    float qch() throws Exception;

    /**
     * Enquires or sets a graphics attribute value. The current value is
     * returned, and optionally a new value may be established. What the
     * value means is determined by, and should be documented by, the
     * implementation.
     *
     * @param  attr  an integer value identifying the required attribute,
     *               one of {@link Grf#GRF__STYLE}, {@link Grf#GRF__WIDTH},
     *               {@link Grf#GRF__SIZE}, {@link Grf#GRF__FONT} and
     *               {@link Grf#GRF__COLOUR}
     * @param  value a new value to store for the attribute. If this is
     *               <code>AstObject.AST__BAD</code> no value is stored
     * @param  prim  the sort of graphics primitive the attribute is for, one
     *               of {@link Grf#GRF__LINE}, {@link Grf#GRF__MARK} and
     *               {@link Grf#GRF__TEXT}
     * @return  the old value of the attribute
     *
     * @throws  Exception  an Exception may be thrown if there is an error
     */
    double attr(int attr, double value, int prim) throws Exception;

    /**
     * Indicates which abilities this implementation has, as {@link Grf#cap}
     * does.
     *
     * @param  cap  the capability enquired about, such as
     *              {@link Grf#GRF__ESC}. A <code>Plot3D</code> does not ask
     *              about the scales of the axes, which are equal, or about
     *              {@link Grf#GRF__MJUST}, which it relies on
     * @param  value for <code>GRF__ESC</code>, whether escape sequences
     *              in text are to be interpreted (non-zero) or displayed as
     *              they stand (zero) from now on
     * @return  non-zero if this object has the capability
     */
    int cap(int cap, int value);
}
