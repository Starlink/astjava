package uk.ac.starlink.ast.testsupport;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The STC-S corpus, {@code ast_tester/fixtures/stcs/} with its index {@code corpus.txt}; the
 * directory's {@code README.md} says what each file holds and how it is compared.
 */
public final class StcsCorpus {

    private static final String PREFIX = "stcs/";

    private StcsCorpus() {}

    /** A row of the index. */
    public static final class Row {

        /** The name of the document. */
        public final String name;

        /** The HEALPix order of its MOC files, or -1 if it has none. */
        public final int mocOrder;

        /** Whether it has a file of what is written at Indent 1 and StcsLength 70. */
        public final boolean indent;

        Row(String line) {
            String[] fields = line.split("\\s+", -1);
            name = fields[0];
            int order = -1;
            boolean ind = false;
            for (String f : fields) {
                if (f.startsWith("moc=") && !"moc=-".equals(f)) {
                    order = Integer.parseInt(f.substring(4));
                }
                ind |= "indent".equals(f);
            }
            mocOrder = order;
            indent = ind;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    /** The rows of the index. */
    public static List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        for (String line : CValues.lines(Fixtures.read(PREFIX + "corpus.txt"))) {
            int hash = line.indexOf('#');
            String row = (hash < 0 ? line : line.substring(0, hash)).trim();
            if (!row.isEmpty()) {
                rows.add(new Row(row));
            }
        }
        return rows;
    }

    /** The directory. */
    public static Path dir() {
        return Fixtures.root().resolve("stcs");
    }

    /** The document of that name. */
    public static String text(String name) {
        return Fixtures.read(PREFIX + name + ".stcs");
    }

    /** The document's file with that suffix, such as {@code ".native"}, or null if there is none. */
    public static String file(String name, String suffix) {
        return Files.exists(dir().resolve(name + suffix)) ? Fixtures.read(PREFIX + name + suffix) : null;
    }

    /** A number as the files write one, with nothing before or after it. */
    private static final Pattern NUMBER = Pattern.compile("[-+]?(\\d+\\.?\\d*|\\.\\d+)([eE][-+]?\\d+)?");

    /**
     * Checks {@code got} against {@code expected} by the corpus's rule: numbers agree by {@code
     * astEQUAL}'s tolerance, and all else, with the spaces, is the same.
     *
     * @param what names the text in a failure
     */
    public static void assertSameText(String expected, String got, String what) {
        String[] want = expected.split("\n", -1);
        String[] have = got.split("\n", -1);
        for (int i = 0; i < Math.min(want.length, have.length); i++) {
            if (!sameLine(want[i], have[i])) {
                throw new AssertionError(
                        what + ", line " + (i + 1) + ": expected <" + want[i] + "> but was <" + have[i] + ">");
            }
        }
        if (want.length != have.length) {
            throw new AssertionError(what + ": expected " + want.length + " lines but was " + have.length + ": " + got);
        }
    }

    private static boolean sameLine(String want, String have) {
        String[] a = want.split(" ", -1);
        String[] b = have.split(" ", -1);
        if (a.length != b.length) {
            return false;
        }
        for (int i = 0; i < a.length; i++) {
            if (!a[i].equals(b[i]) && !sameNumber(a[i], b[i])) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameNumber(String a, String b) {
        if (!NUMBER.matcher(a).matches() || !NUMBER.matcher(b).matches()) {
            return false;
        }
        double x = Double.parseDouble(a);
        double y = Double.parseDouble(b);
        double tol = Math.max(1.0E5 * ((Math.abs(x) + Math.abs(y)) * Math.ulp(1.0)), 1.0E-12);
        return Math.abs(x - y) <= tol;
    }
}
