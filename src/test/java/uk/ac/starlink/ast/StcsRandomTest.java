package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeOutput;
import uk.ac.starlink.ast.testsupport.StcsCorpus;

/** 300 STC-S descriptions made up at random, read and written, against {@code stcs_random_probe.c}. */
class StcsRandomTest {

    private static final int CASES = 300;

    @Test
    void readsAndWritesWhatCDoes() throws IOException {
        Map<String, String> probe = ProbeOutput.load("stcs_random_probe");
        assertEquals(CASES, probe.size());
        List<String> failures = new ArrayList<>();
        for (Map.Entry<String, String> e : probe.entrySet()) {
            String expected = e.getValue();
            String got = run(expected);
            if (!angles(expected).equals(angles(got))) {
                expected = withinHalfATurn(expected);
                got = withinHalfATurn(got);
            }
            try {
                StcsCorpus.assertSameText(expected, got, "case " + e.getKey());
            } catch (AssertionError f) {
                failures.add(f.getMessage());
            }
        }
        assertTrue(failures.isEmpty(), () -> failures.size() + " cases differ:\n" + String.join("\n", failures));
    }

    /**
     * An Ellipse written on one line, up to its angle. Which end of its axis the angle of an Ellipse
     * that has been simplified is measured to depends on the last bits of the distances of the two from
     * its centre, so that builds of the C library differ in it by half a turn.
     */
    private static final Pattern ELLIPSE =
            Pattern.compile("(Ellipse (?:fillfactor \\S+ )?(?:[A-Za-z]\\w* )*(?:[-+.e0-9]+ ){4})([-+.e0-9]+)");

    private static List<Double> angles(String text) {
        List<Double> angles = new ArrayList<>();
        Matcher m = ELLIPSE.matcher(text);
        while (m.find()) {
            angles.add((double) Math.round(Double.parseDouble(m.group(2))));
        }
        return angles;
    }

    /**
     * {@code text} with the angles of its Ellipses less than half a turn, and without the lines written
     * at Indent 1, which may be divided elsewhere if an angle has another number of digits.
     */
    private static String withinHalfATurn(String text) {
        StringBuilder out = new StringBuilder();
        Matcher m = ELLIPSE.matcher(text);
        int done = 0;
        while (m.find()) {
            double angle = Double.parseDouble(m.group(2)) % 180.0;
            out.append(text, done, m.start(2)).append(CFormat.format("%.6g", angle));
            done = m.end();
        }
        out.append(text, done, text.length());
        return Arrays.stream(out.toString().split("\n", -1))
                .filter(line -> !line.startsWith("I "))
                .collect(Collectors.joining("\n"));
    }

    /** What the probe prints for the description on the lines {@code T} of {@code expected}. */
    private static String run(String expected) throws IOException {
        StringBuilder out = new StringBuilder();
        List<String> text = new ArrayList<>();
        for (String line : expected.split("\n", -1)) {
            if (line.startsWith("T ")) {
                out.append(line).append('\n');
                text.add(line.substring(2));
            }
        }
        MemoryStcsChan chan = StcsCorpusTest.reader(String.join("\n", text), true, true, true);
        AstObject obj = null;
        int status = 0;
        try {
            obj = chan.read();
        } catch (AstException e) {
            status = e.getStatus();
        }
        out.append("R ").append(status).append('\n');
        chan.warningTexts().forEach(w -> out.append("W ").append(w).append('\n'));
        if (obj != null) {
            KeyMap all = (KeyMap) obj;
            Region area = (Region) all.mapGet0A("AREA");
            Region coords = (Region) all.mapGet0A("COORDS");
            if (coords != null) {
                show(out, "COORDS", coords);
            }
            if (area != null) {
                show(out, "AREA", area);
            }
            put(out, "P", all, c -> c.setIndent(0));
            put(out, "I", all, c -> {
                c.setIndent(1);
                c.setStcsLength(40);
            });
            if (area != null) {
                put(out, "A", area, c -> {
                    c.setIndent(0);
                    c.setFull(1);
                });
            }
        }
        return out.toString();
    }

    private static void show(StringBuilder out, String name, Region region) {
        out.append("R ").append(name).append(' ').append(region.getC("Class"));
        bounds(out, region);
        Region unc = region.getUnc(false);
        if (unc != null) {
            out.append(" unc");
            bounds(out, unc);
        }
        out.append('\n');
    }

    private static void bounds(StringBuilder out, Region region) {
        double[][] b = region.getRegionBounds();
        for (int i = 0; i < b[0].length; i++) {
            out.append(CFormat.format(" %.17g", b[0][i])).append(CFormat.format(" %.17g", b[1][i]));
        }
    }

    private static void put(StringBuilder out, String start, AstObject obj, Consumer<StcsChan> options)
            throws IOException {
        MemoryStcsChan chan = new MemoryStcsChan();
        chan.setReportLevel(3);
        options.accept(chan);
        int n = 0;
        int status = 0;
        try {
            n = chan.write(obj);
        } catch (AstException e) {
            status = e.getStatus();
        }
        out.append(chan.written.stream().map(s -> start + " " + s + " $\n").collect(Collectors.joining()))
                .append(start)
                .append(' ')
                .append(n)
                .append(' ')
                .append(status)
                .append('\n');
        chan.warningTexts().forEach(w -> out.append(start).append(' ').append(w).append('\n'));
    }
}
