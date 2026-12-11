package uk.ac.starlink.ast.testsupport;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The documents of {@code probes/xmlchan_read_cases.txt}, which {@code probes/xmlchan_read_probe.c}
 * reads through a C XmlChan.
 *
 * <p>Each case is a line {@code == <name> [skip=<s>[,<s>...]] [format=<f>]} and the lines the
 * XmlChan's source gives, in turn; a line starting with {@code #} is a comment. In a source line
 * {@code \t}, {@code \r}, {@code \\} and {@code \xHH} stand for a tab, a carriage return, a
 * backslash and the byte HH, the bytes of a line being UTF-8.
 */
public final class XmlReadCases {

    /** One document and the settings it is read with. */
    // MODERN-JAVA(16): record
    public static final class Case {
        /** The name, {@code c-<site>} or {@code std-<case>}. */
        public final String name;

        /** The source lines, their escapes replaced. */
        public final List<String> lines;

        /** The Skip of each read in turn, the last repeated. */
        public final List<Integer> skips;

        /** The XmlFormat, or null when unset. */
        public final String format;

        Case(String name, List<String> lines, List<Integer> skips, String format) {
            this.name = name;
            this.lines = Collections.unmodifiableList(lines);
            this.skips = Collections.unmodifiableList(skips);
            this.format = format;
        }
    }

    private XmlReadCases() {}

    /**
     * The cases of {@code probes/xmlchan_read_cases.txt}, by name, in order.
     *
     * @throws IllegalStateException if the file is missing or malformed, or a name appears twice
     */
    public static Map<String, Case> load() {
        try (InputStream in = XmlReadCases.class.getResourceAsStream("/probes/xmlchan_read_cases.txt")) {
            if (in == null) {
                throw new IllegalStateException("No /probes/xmlchan_read_cases.txt");
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                bytes.write(buf, 0, n);
            }
            return parse(bytes.toByteArray());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The cases of a file whose bytes are {@code file}. */
    static Map<String, Case> parse(byte[] file) {
        Map<String, Case> cases = new LinkedHashMap<>();
        String name = null;
        List<String> lines = new ArrayList<>();
        List<Integer> skips = new ArrayList<>();
        String format = null;
        int start = 0;
        while (start < file.length) {
            int end = start;
            while (end < file.length && file[end] != '\n') {
                end++;
            }
            byte[] line = Arrays.copyOfRange(file, start, end);
            start = end + 1;
            if (line.length > 0 && line[0] == '#') {
                continue;
            }
            String text = new String(line, StandardCharsets.UTF_8);
            if (text.startsWith("== ")) {
                if (name != null) {
                    put(cases, new Case(name, lines, skips, format));
                }
                String[] words = text.substring(3).trim().split(" +", -1);
                name = words[0];
                lines = new ArrayList<>();
                skips = new ArrayList<>();
                format = null;
                for (int i = 1; i < words.length; i++) {
                    if (words[i].startsWith("skip=")) {
                        for (String s : words[i].substring(5).split(",", -1)) {
                            skips.add(Integer.valueOf(s));
                        }
                    } else if (words[i].startsWith("format=")) {
                        format = words[i].substring(7);
                    } else {
                        throw new IllegalStateException("Unknown key " + words[i] + " in case " + name);
                    }
                }
                if (skips.isEmpty()) {
                    skips.add(0);
                }
            } else if (name != null) {
                lines.add(unescape(line, name));
            }
        }
        if (name != null) {
            put(cases, new Case(name, lines, skips, format));
        }
        return cases;
    }

    /**
     * The source line whose bytes are {@code line}, its escapes replaced.
     *
     * @throws IllegalStateException if the line holds an escape that is not one of those the class
     *     describes, naming the case and giving the line
     */
    private static String unescape(byte[] line, String name) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int i = 0;
        while (i < line.length) {
            char e = line[i] == '\\' && i + 1 < line.length ? (char) line[i + 1] : '\0';
            if (line[i] != '\\') {
                out.write(line[i]);
                i++;
            } else if (e == 't' || e == 'r' || e == '\\') {
                out.write(e == 't' ? '\t' : e == 'r' ? '\r' : '\\');
                i += 2;
            } else if (e == 'x' && i + 3 < line.length && isHexDigit(line[i + 2]) && isHexDigit(line[i + 3])) {
                out.write(Integer.parseInt(new String(line, i + 2, 2, StandardCharsets.US_ASCII), 16));
                i += 4;
            } else {
                throw new IllegalStateException(
                        "Bad escape in case " + name + ": " + new String(line, StandardCharsets.UTF_8));
            }
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    /** Whether {@code b} is an ASCII hexadecimal digit. */
    private static boolean isHexDigit(byte b) {
        return (b >= '0' && b <= '9') || (b >= 'a' && b <= 'f') || (b >= 'A' && b <= 'F');
    }

    private static void put(Map<String, Case> cases, Case c) {
        if (cases.put(c.name, c) != null) {
            throw new IllegalStateException("Case " + c.name + " appears twice");
        }
    }
}
