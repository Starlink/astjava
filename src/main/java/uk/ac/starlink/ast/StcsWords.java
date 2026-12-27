package uk.ac.starlink.ast;

import java.io.IOException;

/**
 * Divides the text a {@link StcsChan} reads into the words of STC-S. Words are separated by white
 * space, and none continues from one line to the next. A word of more than one character that ends
 * with a parenthesis is given without it, and the parenthesis is the next word; of one that starts
 * with an opening parenthesis, that is given and then the rest.
 */
// Ported from C stcschan.c (WordContext, GetNextWord and ContextFragment), with Rust
// channel/stcschan/words.rs.
final class StcsWords {

    /** The most characters in a word. */
    static final int MAX_WORD = 50;

    /** The number of words kept, for a message to quote. */
    private static final int NKEEP = 10;

    /** The most characters {@link #fragment} gives before it cuts the text. */
    private static final int MAX_FRAGMENT = 50;

    private final StcsChan chan;

    /** The line being divided, or null before the first and after the last. */
    private String line;

    /** Where in {@link #line} to look for the next word. */
    private int pos;

    /** The word that is next because the one before was divided, or null. */
    private String pending;

    /** The last words read, before any was divided, in a ring. */
    private final String[] kept = new String[NKEEP];

    /** Where in {@link #kept} the next word goes, which holds the oldest. */
    private int nextKept;

    private boolean done;

    /** Starts before the first word of the text {@code chan} has yet to read. */
    StcsWords(StcsChan chan) {
        this.chan = chan;
    }

    /**
     * Says that the text may now end: {@link #next} then gives null when there is no more. It also
     * gives up the part of a divided word that is still to come.
     */
    void setDone() {
        done = true;
    }

    /**
     * The next word. After the last it is empty, so that what the words so far mean can be settled,
     * or null once {@link #setDone} has been called.
     *
     * @throws AstException with status {@code AST__BGWRD} if the word is too long
     */
    String next() throws IOException {
        String word = nextUnchecked();
        if (word != null && word.length() > MAX_WORD) {
            throw Ast.err(
                    AstException.AST__BGWRD,
                    "astRead(StcsChan): Word is too long (" + word.length() + " characters): "
                            + word.substring(0, MAX_WORD) + "...");
        }
        return word;
    }

    private String nextUnchecked() throws IOException {
        if (pending != null && !done) {
            String word = pending;
            pending = null;
            return word;
        }
        int start = line == null ? -1 : wordStart(line, pos);
        while (start < 0) {
            line = chan.readLine();
            if (line == null) {
                return done ? null : "";
            }
            start = wordStart(line, 0);
        }
        int end = start + 1;
        while (end < line.length() && !CScan.isCSpace(line.charAt(end))) {
            end++;
        }
        pos = end;
        String word = line.substring(start, end);
        kept[nextKept] = word;
        nextKept = (nextKept + 1) % NKEEP;
        return divided(word);
    }

    /** The first part of a word that starts or ends with a parenthesis, the rest being kept for the next. */
    private String divided(String word) {
        int last = word.length() - 1;
        if (last > 0) {
            char end = word.charAt(last);
            if (end == '(' || end == ')') {
                pending = String.valueOf(end);
                return word.substring(0, last);
            }
            if (word.charAt(0) == '(') {
                pending = word.substring(1);
                return "(";
            }
        }
        return word;
    }

    /** The index of the first character of {@code text} from {@code from} that is not white space, or -1. */
    private static int wordStart(String text, int from) {
        for (int i = from; i < text.length(); i++) {
            if (!CScan.isCSpace(text.charAt(i))) {
                return i;
            }
        }
        return -1;
    }

    /** The last words read, for a message to say where in the text it is about. */
    String fragment() {
        StringBuilder buf = new StringBuilder();
        for (int i = 0; i < NKEEP; i++) {
            String word = kept[(nextKept + i) % NKEEP];
            if (word != null) {
                buf.append(word).append(' ');
            }
        }
        if (buf.length() > MAX_FRAGMENT) {
            return buf.substring(0, MAX_FRAGMENT) + "...";
        }
        return buf.length() == 0 ? "" : buf.substring(0, buf.length() - 1);
    }
}
