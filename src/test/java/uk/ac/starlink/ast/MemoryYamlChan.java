package uk.ac.starlink.ast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** A YamlChan that keeps its lines in memory: what is written can be read back, first in first out. */
class MemoryYamlChan extends YamlChan {

    private final List<String> buf = new ArrayList<>();

    /** The number of lines taken from the source. */
    int linesRead;

    MemoryYamlChan() {}

    /** A YamlChan that reads {@code text}. */
    MemoryYamlChan(String text) {
        String[] lines = text.split("\n", -1);
        int n = text.endsWith("\n") || text.isEmpty() ? lines.length - 1 : lines.length;
        buf.addAll(Arrays.asList(lines).subList(0, n));
    }

    @Override
    protected void sink(String line) {
        buf.add(line);
    }

    @Override
    protected String source() {
        if (buf.isEmpty()) {
            return null;
        }
        linesRead++;
        return buf.remove(0);
    }

    /** The lines written and not yet read, each ending with a newline. */
    String text() {
        StringBuilder sb = new StringBuilder();
        for (String line : buf) {
            sb.append(line).append('\n');
        }
        return sb.toString();
    }
}
