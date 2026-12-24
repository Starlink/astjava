package uk.ac.starlink.ast.testsupport;

import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

/** Texts of YAML documents for the tests of YamlChan. */
public final class YamlText {

    private YamlText() {}

    /**
     * The document {@code body}, which may use {@code !s!} for the prefix of the tags of ASDF and GWCS
     * and {@code !a!} for that of astropy's.
     */
    public static String document(String body) {
        return "%YAML 1.1\n%TAG !s! tag:stsci.edu:\n%TAG !a! tag:astropy.org:\n---\n" + body + "\n...\n";
    }

    /** The lines of {@code text}, each without the newline that ends it. */
    public static Iterator<String> lines(String text) {
        List<String> lines = Arrays.asList(text.split("\n", -1));
        return (text.endsWith("\n") ? lines.subList(0, lines.size() - 1) : lines).iterator();
    }
}
