package uk.ac.starlink.ast.demo;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** The C library's test fixtures, which hold the cases' headers and C's reference SVGs. */
public final class Fixtures {

    /** The system property that names the fixtures directory. */
    public static final String PROPERTY = "plot.demo.fixtures";

    private static final String RELATIVE = "reference/starlink-ast/ast_tester/fixtures";

    private Fixtures() {}

    /**
     * Finds the fixtures directory: the one the {@value #PROPERTY} system property names, or else
     * {@code reference/starlink-ast/ast_tester/fixtures} under the working directory or the nearest
     * directory above it that has one.
     *
     * @return the directory
     * @throws IOException if there is none; the message says how to provide it
     */
    public static Path locate() throws IOException {
        String given = System.getProperty(PROPERTY);
        if (given != null && !given.isEmpty()) {
            Path dir = Paths.get(given);
            if (Files.isDirectory(dir.resolve("plot"))) {
                return dir;
            }
            throw new IOException(PROPERTY + " is " + given + ", which has no plot directory");
        }
        for (Path dir = Paths.get("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
            Path candidate = dir.resolve(RELATIVE);
            if (Files.isDirectory(candidate.resolve("plot"))) {
                return candidate;
            }
        }
        throw new IOException("The C library's fixtures were not found: run \"git submodule update --init"
                + " reference/starlink-ast\" or set -D" + PROPERTY + "=<ast_tester/fixtures>");
    }

    /**
     * Reads a fixture as text.
     *
     * @param fixtures the fixtures directory
     * @param relative the path under it, with {@code /} separators
     * @return the file's text
     * @throws IOException if it cannot be read
     */
    public static String read(Path fixtures, String relative) throws IOException {
        return new String(Files.readAllBytes(fixtures.resolve(relative)), StandardCharsets.UTF_8);
    }
}
