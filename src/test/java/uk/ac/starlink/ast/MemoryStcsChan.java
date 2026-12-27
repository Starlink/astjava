package uk.ac.starlink.ast;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

/** A StcsChan that reads the lines it is given and keeps those written to it. */
class MemoryStcsChan extends StcsChan {

    private final Deque<String> given;

    /** The lines written. */
    final List<String> written = new ArrayList<>();

    /** A StcsChan that reads {@code lines}, any of which may be several lines. */
    MemoryStcsChan(String... lines) {
        given = new ArrayDeque<>();
        for (String text : lines) {
            given.addAll(Arrays.asList(text.split("\n", -1)));
        }
    }

    @Override
    protected String source() {
        return given.poll();
    }

    @Override
    protected void sink(String line) {
        written.add(line);
    }
}
