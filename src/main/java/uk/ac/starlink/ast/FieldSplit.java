package uk.ac.starlink.ast;

/**
 * The fields of a formatted axis value, as C's {@code astFields} finds them: where each starts in
 * the text and how long it is, most significant first, and the axis value the text represents.
 * Where C returns pointers into the text, this gives offsets from its start.
 */
// MODERN-JAVA(16): record
final class FieldSplit {

    private final int[] starts;
    private final int[] lengths;

    /** The axis value the text represents, or {@link AstObject#AST__BAD} if it cannot be read. */
    final double value;

    /**
     * Creates a split.
     *
     * @param start the offset of the start of each field
     * @param length the number of characters in each field
     * @param value the axis value
     */
    FieldSplit(int[] start, int[] length, double value) {
        this.starts = start.clone();
        this.lengths = length.clone();
        this.value = value;
    }

    /** A split that found no fields and no value. */
    static FieldSplit none() {
        return new FieldSplit(new int[0], new int[0], AstObject.AST__BAD);
    }

    /** The number of fields found. */
    int count() {
        return starts.length;
    }

    /** The offset in the text of the start of field {@code i}, counted from 0. */
    int start(int i) {
        return starts[i];
    }

    /** The number of characters in field {@code i}, counted from 0. */
    int length(int i) {
        return lengths[i];
    }
}
