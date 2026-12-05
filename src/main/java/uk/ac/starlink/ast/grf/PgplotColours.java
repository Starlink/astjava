package uk.ac.starlink.ast.grf;

/**
 * PGPLOT's default colour table, which AST's {@code Colour} attribute indexes in the backends of
 * this package.
 *
 * <p>Index 1 is the foreground, white, and 2 to 15 are red, green, blue, cyan, magenta, yellow,
 * orange, yellow-green, green-cyan, blue-cyan, blue-magenta, red-magenta, dark grey and light grey.
 * Index 0 is the background, black. The bytes of the half intensities (0x80 for 0.5, 0x55 and 0xaa
 * for a third and two thirds) are those the Rust port's demo uses and the patch to C's {@code
 * grf_log.c} in {@code docs/c-library-bugs/grf_colours.patch} writes.
 */
final class PgplotColours {

    /** The number of colours in the table. */
    static final int COUNT = 16;

    private static final int[] TABLE = {
        0x000000, 0xffffff, 0xff0000, 0x00ff00, 0x0000ff, 0x00ffff, 0xff00ff, 0xffff00, 0xff8000, 0x80ff00, 0x00ff80,
        0x0080ff, 0x8000ff, 0xff0080, 0x555555, 0xaaaaaa
    };

    private PgplotColours() {}

    /** The colour of index {@code index}, 0 to 15, as {@code 0xRRGGBB}. */
    static int rgb(int index) {
        return TABLE[index];
    }

    /** The colour of index {@code index}, 0 to 15, as {@code #rrggbb}. */
    static String hex(int index) {
        return String.format("#%06x", TABLE[index]);
    }
}
