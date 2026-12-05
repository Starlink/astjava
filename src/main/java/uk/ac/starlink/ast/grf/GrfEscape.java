/*
 * Derived from jniast's uk.ac.starlink.ast.grf.GrfEscape, part of starjava, distributed under the
 * GNU Lesser General Public License, version 2.1 or (at your option) any later version.
 * Changes: the natives are replaced by uk.ac.starlink.ast.Escapes (the escape type and value of C's astFindEscape, and a program-wide switch), and the constants are literals with the values of C's grf.h.
 */
package uk.ac.starlink.ast.grf;

import java.util.ArrayList;
import java.util.List;
import uk.ac.starlink.ast.Escapes;

/**
 * Represents a Grf escape sequence.
 * Each <code>GrfEscape</code>
 * instance has a type code and an associated integer value.
 * The meaning of the sequence is determined by the type code, and
 * sometimes the <code>value</code> integer.  The known escape codes
 * are defined as static final integer members of this class - the
 * definitions below document the textual meaning of these and what,
 * if anything, the value means.
 * <p>
 * This class also contains static methods for locating escape sequences
 * and global control of how AST handles them in text strings.
 *
 * @author   Mark Taylor (Starlink)
 * @see      uk.ac.starlink.ast.Grf#cap
 */
public class GrfEscape {

    /**
     * Code for a literal percent sign.
     * <p><code>value</code> is ignored.
     * <p>Textual representation is "%%".
     */
    public static final int GRF__ESPER = 1;

    /**
     * Code for superscripted text.
     * <p><code>value</code> gives the distance from the base-line of "normal"
     * text to the base-line of the superscripted text, scaled so a
     * value of 100 corresponds to the height of normal text.
     * A value of -1 means draw subsequent characters with the normal baseline.
     * <p>Textual representation is "%^<i>value</i>+", or "%^+" for value=-1.
     */
    public static final int GRF__ESSUP = 2;

    /**
     * Code for subscripted text.
     * <p><code>value</code> gives the distance from the base-line of "normal"
     * text to the base-line of the subscripted text, scaled so that a
     * value of 100 corresponds to the height of normal text.
     * A value of -1 means draw subsequent characters with the normal baseline.
     * <p>Textual representation is "%v<i>value</i>+", or "%v+" for value=-1.
     */
    public static final int GRF__ESSUB = 3;

    /**
     * Code for a horizontal gap before drawing the next characters.
     * <p><code>value</code> gives the size of the movement, scaled
     * so that a value of 100 corresponds to the height(?) of normal text.
     * <p>Textual representation is "%&gt;<i>value</i>+".
     */
    public static final int GRF__ESGAP = 4;

    /**
     * Code for a backwards space before drawing the next characters.
     * <p><code>value</code> gives the size of the movement, scaled
     * so that a value of 100 corresponds to the height(?) of normal text.
     * <p>Textual representation is "%&lt;<i>value</i>+".
     */
    public static final int GRF__ESBAC = 5;

    /**
     * Code for a change in character size.
     * <p><code>value</code> gives the new size as a fraction of "normal" size,
     * scaled so a value of 100 corresponds to 1.0.
     * A value of -1 means draw subsequent characters at the normal size.
     * <p>Textual representation is "%s<i>value</i>+", or "%s+" for value=-1.
     */
    public static final int GRF__ESSIZ = 6;

    /**
     * Code for a change in character width.
     * <p><code>value</code> gives the new width as a fraction of "normal"
     * width,
     * scaled so a value of 100 corresponds to 1.0.
     * A value of -1 means draw subsequent characters at the normal width.
     * <p>Textual representation is "%w<i>value</i>+", or "%w+" for value=-1.
     */
    public static final int GRF__ESWID = 7;

    /**
     * Code for a change in font.
     * <p><code>value</code> gives the new font value.
     * A value of -1 means reset the font attribute to its normal value.
     * <p>Textual representation is "%f<i>value</i>+", or "%f+" for value=-1.
     */
    public static final int GRF__ESFON = 8;

    /**
     * Code for a change in colour.
     * <p><code>value</code> gives the new colour value.
     * A value of -1 means reset the font attribute to its normal value.
     * <p>Textual representation is "%c<i>value</i>+", or "%c+" for value=-1.
     */
    public static final int GRF__ESCOL = 9;

    /**
     * Code for a change in style.
     * <p><code>value</code> gives the new style value.
     * A value of -1 means reset the styel attribute to its normal value.
     * <p>Textual representation is "%t<i>value</i>+", or "%t+" for value=-1.
     */
    public static final int GRF__ESSTY = 10;

    /**
     * Code for popping the current graphics attribute values from the stack.
     * <p><code>value</code> is ignored.
     * <p>Textual representation is "%-".
     * <p>AST's own documentation and <code>astFindEscape</code> read "%-" as the push and "%+" as the pop,
     * the reverse of this constant's text and of {@link #getText}.
     */
    public static final int GRF__ESPOP = 11;

    /**
     * Code for pushing the current graphics attribute values onto the stack.
     * <p><code>value</code> is ignored.
     * <p>Textual representation is "%+".
     * <p>AST's own documentation and <code>astFindEscape</code> read "%+" as the pop and "%-" as the push,
     * the reverse of this constant's text and of {@link #getText}.
     */
    public static final int GRF__ESPSH = 12;

    private final int code;
    private final int value;

    /**
     * Constructs a new escape object.
     *
     * @param  code   symbolic graphics code (one of the GRF__ES* constants)
     * @param  value  associated numeric value (meaning is dependent on the
     *                value of <code>code</code>)
     */
    public GrfEscape(int code, int value) {
        this.code = code;
        this.value = value;
    }

    /**
     * Returns the symbolic graphics code representing the type of this
     * escape object.
     *
     * @return   one of the GRF__* values
     */
    public int getCode() {
        return code;
    }

    /**
     * Returns the integer value associated with this escape object.
     *
     * @return  value (meaning is dependent on code).
     */
    public int getValue() {
        return value;
    }

    /**
     * Returns the textual representation of this escape sequence.
     * This starts with a "%" sign.
     *
     * @return  text string for this escape sequence
     */
    public String getText() {
        String valSeq = (value >= 0) ? (value + "+") : "+";
        switch (code) {
            case GRF__ESPER:
                return "%%";
            case GRF__ESSUP:
                return "%^" + valSeq;
            case GRF__ESSUB:
                return "%v" + valSeq;
            case GRF__ESGAP:
                return "%>" + value + "+";
            case GRF__ESBAC:
                return "%<" + value + "+";
            case GRF__ESSIZ:
                return "%s" + valSeq;
            case GRF__ESWID:
                return "%w" + valSeq;
            case GRF__ESFON:
                return "%f" + valSeq;
            case GRF__ESCOL:
                return "%c" + valSeq;
            case GRF__ESSTY:
                return "%t" + valSeq;
            case GRF__ESPSH:
                return "%+";
            case GRF__ESPOP:
                return "%-";
            default:
                return "%?+";
        }
    }

    @Override
    public String toString() {
        return getText();
    }

    @Override
    public boolean equals(Object o) {
        if (o instanceof GrfEscape) {
            GrfEscape other = (GrfEscape) o;
            return other.getCode() == getCode() && other.getValue() == getValue();
        } else {
            return false;
        }
    }

    @Override
    public int hashCode() {
        int h = 5;
        h = h * 23 + getCode();
        h = h * 23 + getValue();
        return h;
    }

    /**
     * Determines whether escape sequences should be stripped out of
     * strings returned by AstObject methods.
     * <code>Plot</code> defines a set of escape sequences which can
     * be included within a text string to control the appearance of
     * substrings in the text.
     * It is usually inappropriate for object methods to return strings
     * containing such escape sequences when called by application code.
     * For instance, an application which displays the value of
     * the Title attribute of a Frame usually does not want the displayed
     * string to include escape sequences which a human would have
     * difficulty interpreting.  Therefore the default behaviour is
     * to strip out such escape sequences when called by application code.
     *
     * @param  escapes  true iff you want <code>get*</code> methods to
     *                  include escape sequences
     */
    public static void setEscapes(boolean escapes) {
        Escapes.setEscapes(escapes);
    }

    /**
     * Returns the global escape-sequence setting.
     *
     * @return  true if escape sequences are kept in text that AST returns
     * @see     #setEscapes
     */
    public static boolean getEscapes() {
        return Escapes.getEscapes();
    }

    /**
     * Splits a string into the escape sequences it contains and the
     * text between them, in order.
     * Each element of the returned array is either a <code>String</code>
     * of ordinary text or a <code>GrfEscape</code>.
     * The escape type and value are those of AST's <code>astFindEscape</code>,
     * which reads "%-" as {@link #GRF__ESPSH} and "%+" as {@link #GRF__ESPOP},
     * the other way round from the textual forms {@link #getText} gives.
     *
     * @param   text  the string to analyse
     * @return  the pieces of the string
     */
    public static Object[] findEscapes(String text) {
        List<Object> answer = new ArrayList<>();
        int[] typeAndValue = new int[2];
        int pos = 0;
        while (pos < text.length()) {
            int found = Escapes.findEscape(text, pos, typeAndValue);
            if (found >= 0) {
                answer.add(new GrfEscape(typeAndValue[0], typeAndValue[1]));
                pos += found;
            } else {
                int nc = -1 - found;
                answer.add(text.substring(pos, pos + nc));
                pos += nc;
            }
        }
        return answer.toArray();
    }
}
