package uk.ac.starlink.ast;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import javax.xml.transform.stream.StreamSource;

/** An XmlChan that keeps its lines in memory: what is written can be read back, first in first out. */
class MemoryXmlChan extends XmlChan {

    private final List<String> buf = new ArrayList<>();

    @Override
    protected void sink(String line) {
        buf.add(line);
    }

    @Override
    protected String source() {
        return buf.isEmpty() ? null : buf.remove(0);
    }

    /** Returns the text written and not yet read, as a Source. */
    StreamSource getSource() {
        return new StreamSource(new StringReader(String.join("", buf)));
    }
}
