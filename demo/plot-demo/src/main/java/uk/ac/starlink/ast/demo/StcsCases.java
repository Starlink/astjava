package uk.ac.starlink.ast.demo;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** The documents of the C library's STC-S corpus that describe a region on the sky. */
public final class StcsCases {

    private static final String DIR = "stcs/";

    private StcsCases() {}

    /**
     * Reads the corpus's list, {@code stcs/corpus.txt}, and the documents and Mocs it names. A
     * document that cannot be read, or that has no region at a known place on the sky, is left out.
     *
     * @param fixtures the fixtures directory
     * @return the cases, in the list's order
     * @throws IOException if a file cannot be read
     */
    public static List<StcsCase> load(Path fixtures) throws IOException {
        List<StcsCase> cases = new ArrayList<>();
        for (String line : Fixtures.read(fixtures, DIR + "corpus.txt").split("\r?\n")) {
            int hash = line.indexOf('#');
            String row = (hash < 0 ? line : line.substring(0, hash)).trim();
            if (row.isEmpty()) {
                continue;
            }
            String[] fields = row.split("\\s+");
            String name = fields[0];
            String text = Fixtures.read(fixtures, DIR + name + ".stcs");
            if (!isOnSky(text)) {
                continue;
            }
            int order = -1;
            for (String f : fields) {
                if (f.startsWith("moc=") && !"moc=-".equals(f)) {
                    order = Integer.parseInt(f.substring(4));
                }
            }
            cases.add(new StcsCase(
                    name,
                    text,
                    order,
                    order < 0 ? null : Fixtures.read(fixtures, DIR + name + ".moc"),
                    order < 0 ? null : Fixtures.read(fixtures, DIR + name + ".fullin.moc")));
        }
        return cases;
    }

    private static boolean isOnSky(String text) {
        try {
            return SkyDocument.read(text) != null;
        } catch (DrawException e) {
            return false;
        }
    }

    /**
     * Finds a case.
     *
     * @param cases the cases
     * @param name its name
     * @return the case
     * @throws DrawException if there is none; the message lists the names
     */
    public static StcsCase named(List<StcsCase> cases, String name) throws DrawException {
        for (StcsCase c : cases) {
            if (c.name().equals(name)) {
                return c;
            }
        }
        throw new DrawException(
                "There is no STC-S document called " + name + "; the names are "
                        + cases.stream().map(StcsCase::name).collect(Collectors.joining(", ")),
                null);
    }
}
