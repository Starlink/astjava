package uk.ac.starlink.ast;

import java.io.IOException;

/**
 * The text an XmlChan reads: the lines of its source joined with nothing between them, empty lines
 * passed over, as xmlchan.c {@code GetNextChar} gives them, and line ends normalised as XML 1.0
 * §2.11 requires (a carriage return and the line feed after it, and any other carriage return,
 * read as one line feed), as xml.c {@code CleanText} normalises them.
 *
 * <p>An XmlInput holds the unread rest of the line it is reading, so that a read that stops in the
 * middle of a line leaves the rest for the next read; it reads a new line from its source only
 * when that line is used up.
 */
final class XmlInput {

    /** The lines an XmlChan reads. */
    @FunctionalInterface
    interface LineSource {
        /** The next line, without its terminator, or null at the end of the text. */
        String nextLine() throws IOException;
    }

    /** The line being read, or null when there is none. */
    private String line;

    /** The index in {@link #line} of the next character. */
    private int pos;

    /** Whether the last character read was a carriage return, so that a line feed after it is skipped. */
    private boolean afterCr;

    /** Creates an XmlInput with no line read. */
    XmlInput() {}

    /**
     * The next UTF-16 unit of the text without reading it, or -1 at the end of the text: a carriage
     * return is given as a line feed.
     */
    int peek(LineSource src) throws IOException {
        int c = raw(src);
        if (afterCr) {
            afterCr = false;
            if (c == '\n') {
                pos++;
                c = raw(src);
            }
        }
        return c == '\r' ? '\n' : c;
    }

    /** The next UTF-16 unit of the text, as {@link #peek} gives it, which is then read. */
    int next(LineSource src) throws IOException {
        int c = peek(src);
        if (c >= 0) {
            afterCr = line.charAt(pos) == '\r';
            pos++;
        }
        return c;
    }

    /**
     * The next unit of the source's text as it is, reading the next non-empty line when the one held
     * is used up, or -1 at the end of the text.
     */
    private int raw(LineSource src) throws IOException {
        while (line == null || pos >= line.length()) {
            line = src.nextLine();
            pos = 0;
            if (line == null) {
                return -1;
            }
        }
        return line.charAt(pos);
    }
}
