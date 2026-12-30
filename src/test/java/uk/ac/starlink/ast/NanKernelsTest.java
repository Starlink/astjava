package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Translation of Rust {@code tests/test_nan_kernels.rs}: the two entries of a Mapping, for points
 * whose bad value is {@link AstObject#AST__BAD} and for points whose bad value is NaN, run the same
 * text, so that their arithmetic cannot drift apart.
 *
 * <p>In Rust each class passes both entries to one generic function, and the test reads the source of
 * every class to see that it does. Here {@link Mapping} passes both to {@link Mapping#kernel}, which is
 * abstract, and the entries are final, so the compiler refuses a class that does otherwise: {@code
 * no_class_inherits_the_converting_default} has no counterpart, and the first test holds {@link
 * Mapping} to that. What the compiler does not see is read from the source: a kernel that asks which
 * bad value it was given, and so could do more for one than for the other, which stands for {@code
 * only_the_listed_places_convert_between_the_two_bad_values}; and one that is called without a check
 * of its arguments.
 *
 * <p>These are checks of the text. {@link KernelPathsTest} and {@link NanProtocolTest} compare what
 * the two entries give.
 */
class NanKernelsTest {

    /** A comparison of a kernel's bad value, called {@code bad}, with one of the two. */
    private static final Pattern ASKS =
            Pattern.compile("\\bbad [!=]= |[!=]= bad\\b|isNaN\\(bad\\)|isBad\\(bad\\)|doubleTo(Raw)?LongBits\\(bad\\)");

    /** A call, not a declaration, of a kernel. */
    private static final Pattern CALLS = Pattern.compile("(?<!void )\\bkernel\\(");

    /** The declaration of a kernel, as each class formats it. */
    private static final String KERNEL = "    void kernel(";

    /**
     * How many times {@code pattern} is found outside the comments of each source file of the package,
     * in the body of the file's kernel alone if {@code inKernel}. A file with none is left out.
     */
    private static Map<String, Integer> count(Pattern pattern, boolean inKernel) throws IOException {
        Path dir = Paths.get(
                System.getProperty("basedir", System.getProperty("user.dir")),
                "src",
                "main",
                "java",
                "uk",
                "ac",
                "starlink",
                "ast");
        Map<String, Integer> found = new TreeMap<>();
        int kernels = 0;
        try (DirectoryStream<Path> sources = Files.newDirectoryStream(dir, "*.java")) {
            for (Path source : sources) {
                int n = 0;
                boolean kernel = false;
                for (String line : Files.readAllLines(source, StandardCharsets.UTF_8)) {
                    if (line.startsWith(KERNEL)) {
                        kernel = true;
                        kernels++;
                    }
                    String code = line.trim();
                    boolean comment = code.startsWith("*") || code.startsWith("/*") || code.startsWith("//");
                    if (comment || (inKernel && !kernel)) {
                        continue;
                    }
                    // The method ends at the brace that closes it.
                    kernel &= !line.startsWith("    }");
                    Matcher m = pattern.matcher(code);
                    while (m.find()) {
                        n++;
                    }
                }
                if (n > 0) {
                    found.put(String.valueOf(source.getFileName()), n);
                }
            }
        }
        assertTrue(kernels >= 35, "only " + kernels + " kernels found");
        return found;
    }

    /** No class can put a transformation of its own in place of either entry, nor leave the kernel out. */
    @Test
    void bothEntriesOfEveryMappingAreTheOneKernel() throws NoSuchMethodException {
        Class<?>[] arguments = {double[][].class, int.class, boolean.class, double[][].class};
        for (String entry : new String[] {"transformInto", "transformIntoNan"}) {
            Method method = Mapping.class.getDeclaredMethod(entry, arguments);
            assertTrue(Modifier.isFinal(method.getModifiers()), entry + " is not final");
        }
        Class<?>[] withBad = {double[][].class, int.class, boolean.class, double[][].class, double.class};
        assertTrue(Modifier.isFinal(
                Mapping.class.getDeclaredMethod("transformWith", withBad).getModifiers()));
        assertTrue(Modifier.isAbstract(
                Mapping.class.getDeclaredMethod("kernel", withBad).getModifiers()));
    }

    /**
     * A kernel writes the bad value it is given and does not ask which it is. The conversions of a
     * SpecMap leave no NaN, so it has a pass over its outputs only for points whose bad value is NaN.
     */
    @Test
    void onlyTheListedKernelsAskWhichBadValueTheyWrite() throws IOException {
        Map<String, Integer> listed = new TreeMap<>();
        listed.put("SpecMap.java", 1);
        assertEquals(listed, count(ASKS, true));
    }

    /**
     * {@link Mapping#transformWith} checks the arguments and calls the kernel. Only a class whose own
     * kernel was called so, with the same arguments, calls another kernel itself: an Interval that of
     * the Box it is equal to or its parent's, and a Plot its parent's.
     */
    @Test
    void everyKernelIsGivenArgumentsThatHaveBeenChecked() throws IOException {
        Map<String, Integer> listed = new TreeMap<>();
        listed.put("Interval.java", 2);
        listed.put("Mapping.java", 1);
        listed.put("Plot.java", 1);
        assertEquals(listed, count(CALLS, false));
    }
}
