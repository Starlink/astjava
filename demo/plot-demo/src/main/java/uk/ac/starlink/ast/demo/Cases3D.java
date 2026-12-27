package uk.ac.starlink.ast.demo;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** The cases of the 3-D tab. */
public final class Cases3D {

    private static final String CASE_LIST = "plot3d/cases.txt";

    /** C's pictures, which the library's {@code plot3d_svg_probe.c} made: each after a line with its name. */
    private static final String PICTURES = "/plot3d_svg_probe.out";

    private static final int FIELDS = 9;

    private Cases3D() {}

    /**
     * Reads the rows of {@code plot3d/cases.txt} that draw a grid and nothing else from no particular
     * viewpoint, with the file each names and C's picture of it.
     *
     * @param fixtures the fixtures directory
     * @return the cases, in the file's order
     * @throws IOException if a file cannot be read, or a row is malformed
     */
    public static List<Case3D> load(Path fixtures) throws IOException {
        Map<String, String> pictures = pictures();
        List<Case3D> cases = new ArrayList<>();
        for (String line : Fixtures.read(fixtures, CASE_LIST).split("\r?\n")) {
            if (line.startsWith("#") || line.indexOf('|') < 0) {
                continue;
            }
            String[] f = line.trim().split("\\s*\\|\\s*", -1);
            if (f.length != FIELDS) {
                throw new IOException("There should be " + FIELDS + " fields in the case \"" + line + "\"");
            }
            if (!"grid".equals(f[6]) || !f[7].isEmpty()) {
                continue;
            }
            String picture = pictures.get(f[0]);
            if (picture == null) {
                throw new IOException("There is no picture by C of the case " + f[0]);
            }
            double[] g = box(f[3], line);
            float[] graphics = {(float) g[0], (float) g[1], (float) g[2], (float) g[3], (float) g[4], (float) g[5]};
            cases.add(new Case3D(
                    f[0],
                    f[1].endsWith(".head"),
                    Fixtures.read(fixtures, f[1]),
                    f[2],
                    graphics,
                    box(f[4], line),
                    picture));
        }
        return cases;
    }

    private static double[] box(String text, String line) throws IOException {
        String[] words = text.split("\\s+");
        double[] out = new double[6];
        try {
            if (words.length == out.length) {
                for (int i = 0; i < out.length; i++) {
                    out[i] = Double.parseDouble(words[i]);
                }
                return out;
            }
        } catch (NumberFormatException e) {
            throw new IOException("A box is not six numbers in the case \"" + line + "\"", e);
        }
        throw new IOException("A box is not six numbers in the case \"" + line + "\"");
    }

    /** C's pictures by the names of their cases, with the colours PGPLOT has. */
    private static Map<String, String> pictures() throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        try (InputStream in = Cases3D.class.getResourceAsStream(PICTURES)) {
            if (in == null) {
                throw new IOException("C's pictures " + PICTURES + " are not in the demo's classes");
            }
            byte[] buffer = new byte[8192];
            for (int n = in.read(buffer); n > 0; n = in.read(buffer)) {
                all.write(buffer, 0, n);
            }
        }
        Map<String, String> out = new HashMap<>();
        for (String part : new String(all.toByteArray(), StandardCharsets.UTF_8).split("(?m)^== ")) {
            int end = part.indexOf('\n');
            if (end > 0) {
                out.put(part.substring(0, end), ReferenceSvg.patched3D(part.substring(end + 1)));
            }
        }
        return out;
    }

    /**
     * Finds a case.
     *
     * @param cases the cases
     * @param name the name of the one wanted
     * @return the case
     * @throws DrawException if there is none of that name; the message lists the names
     */
    public static Case3D named(List<Case3D> cases, String name) throws DrawException {
        for (Case3D c : cases) {
            if (c.name().equals(name)) {
                return c;
            }
        }
        throw new DrawException(
                "There is no case " + name + "; the cases are "
                        + cases.stream().map(Case3D::name).collect(Collectors.joining(", ")),
                null);
    }
}
