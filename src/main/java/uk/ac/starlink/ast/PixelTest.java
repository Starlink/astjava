package uk.ac.starlink.ast;

/**
 * The comparison of the values of an array of pixels with a value, in the type of the array: the
 * Java form of the tests that C's {@code astConvex<X>}, {@code astOutline<X>} and {@code
 * astAddPixelMask<X>} are given.
 */
abstract class PixelTest {

    /** The letter of the type (C's {@code X}). */
    final String code;

    /** The number of pixels. */
    final int length;

    /** The operation, one of Polygon's {@code AST__LT}, {@code AST__LE} and so on. */
    final int oper;

    private PixelTest(String code, int length, int oper) {
        this.code = code;
        this.length = length;
        this.oper = oper;
    }

    /**
     * Checks that {@link #oper} is one of the operations.
     *
     * @param method the method and class to name in the message
     * @throws AstException with status {@code AST__OPRIN} if it is not
     */
    final void checkOper(String method) {
        if (oper != Polygon.AST__LT
                && oper != Polygon.AST__LE
                && oper != Polygon.AST__EQ
                && oper != Polygon.AST__GE
                && oper != Polygon.AST__GT
                && oper != Polygon.AST__NE) {
            throw Ast.err(
                    AstException.AST__OPRIN,
                    method + ": Invalid operation code (" + oper + ") supplied (programming error).");
        }
    }

    /** Whether the pixel at an index into the array passes the test. */
    abstract boolean selected(int i);

    /** The value the pixels are compared with, for an error message. */
    abstract double value();

    static PixelTest of(byte value, int oper, byte[] array) {
        return new PixelTest("B", array.length, oper) {
            @Override
            boolean selected(int i) {
                return selects(array[i], value);
            }

            @Override
            double value() {
                return value;
            }
        };
    }

    static PixelTest of(short value, int oper, short[] array) {
        return new PixelTest("S", array.length, oper) {
            @Override
            boolean selected(int i) {
                return selects(array[i], value);
            }

            @Override
            double value() {
                return value;
            }
        };
    }

    static PixelTest of(int value, int oper, int[] array) {
        return new PixelTest("I", array.length, oper) {
            @Override
            boolean selected(int i) {
                return selects(array[i], value);
            }

            @Override
            double value() {
                return value;
            }
        };
    }

    static PixelTest of(long value, int oper, long[] array) {
        return new PixelTest("L", array.length, oper) {
            @Override
            boolean selected(int i) {
                return selects(array[i], value);
            }

            @Override
            double value() {
                return value;
            }
        };
    }

    static PixelTest of(float value, int oper, float[] array) {
        return new PixelTest("F", array.length, oper) {
            @Override
            boolean selected(int i) {
                return selects((double) array[i], (double) value);
            }

            @Override
            double value() {
                return value;
            }
        };
    }

    static PixelTest of(double value, int oper, double[] array) {
        return new PixelTest("D", array.length, oper) {
            @Override
            boolean selected(int i) {
                return selects(array[i], value);
            }

            @Override
            double value() {
                return value;
            }
        };
    }

    /** The comparison of integers, all of which a {@code long} holds exactly. */
    final boolean selects(long v, long value) {
        switch (oper) {
            case Polygon.AST__LT:
                return v < value;
            case Polygon.AST__LE:
                return v <= value;
            case Polygon.AST__EQ:
                return v == value;
            case Polygon.AST__GE:
                return v >= value;
            case Polygon.AST__NE:
                return v != value;
            default:
                return v > value;
        }
    }

    /** The comparison of floating point values: NaN is not equal to anything, and otherwise passes no test. */
    final boolean selects(double v, double value) {
        switch (oper) {
            case Polygon.AST__LT:
                return v < value;
            case Polygon.AST__LE:
                return v <= value;
            case Polygon.AST__EQ:
                return v == value;
            case Polygon.AST__GE:
                return v >= value;
            case Polygon.AST__NE:
                return v != value;
            default:
                return v > value;
        }
    }
}
