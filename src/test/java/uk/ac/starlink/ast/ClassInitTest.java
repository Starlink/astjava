package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Translation of C {@code ast_tester/testclassinit.c} and Rust {@code tests/test_classinit.rs}:
 * threads that use the library for the first time at the same moment.
 *
 * <p>C's threads race to set up the static variables of each class. The JVM runs the initialiser of a
 * class in one thread while the others wait for it, which rules out a race, but not two threads that
 * wait for each other, each running an initialiser that needs the class of the other, nor a result
 * that depends on which thread made a table.
 *
 * <p>A class is initialised once in a JVM, so the threads run in new ones: {@link ClassInitChild}.
 * They convert units and write YAML beside the work of the C test, as Rust's do. In half of the JVMs
 * they wait for each other before each step, so as to come to a class together, and in the others each
 * starts at a different part of the work, so that they come to the classes in different orders, which
 * two threads must do to wait for each other.
 */
class ClassInitTest {

    /**
     * Whether the threads meet at a class depends on timing, so they are given several chances in each
     * order, as many as C's continuous integration gives them.
     */
    private static final int NPROCESS = 5;

    /** The longest a program may take, in seconds, which is longer than it waits for its threads. */
    private static final long LIMIT = 2 * ClassInitChild.LIMIT;

    @ParameterizedTest
    @ValueSource(strings = {ClassInitChild.TOGETHER, ClassInitChild.APART})
    void threadsCanUseTheClassesFirstAtTheSameMoment(String order, @TempDir Path dir)
            throws IOException, InterruptedException {
        for (int i = 0; i < NPROCESS; i++) {
            File out = dir.resolve(order + i + ".out").toFile();
            Process p = new ProcessBuilder(
                            Paths.get(System.getProperty("java.home"), "bin", "java")
                                    .toString(),
                            // On macOS a thread of AWT can keep the program from ending.
                            "-Djava.awt.headless=true",
                            "-cp",
                            System.getProperty("java.class.path"),
                            ClassInitChild.class.getName(),
                            order)
                    .redirectErrorStream(true)
                    .redirectOutput(out)
                    .start();
            boolean ended = p.waitFor(LIMIT, TimeUnit.SECONDS);
            p.destroyForcibly();
            String text = new String(Files.readAllBytes(out.toPath()), StandardCharsets.UTF_8);
            assertTrue(ended, order + " did not end: " + text);
            assertEquals(0, p.exitValue(), text);
            assertTrue(text.contains(ClassInitChild.PASSED), text);
        }
    }
}
