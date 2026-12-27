package uk.ac.starlink.ast;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

/** A MocChan that reads the lines it is given and keeps those written to it. */
class MemoryMocChan extends MocChan {

    private final Deque<String> given;

    /** The lines written. */
    final List<String> written = new ArrayList<>();

    MemoryMocChan(String... lines) {
        given = new ArrayDeque<>(Arrays.asList(lines));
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
