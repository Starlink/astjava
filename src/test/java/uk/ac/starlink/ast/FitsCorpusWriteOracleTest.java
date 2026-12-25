package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.Fixtures;
import uk.ac.starlink.ast.testsupport.FreshThread;
import uk.ac.starlink.ast.testsupport.ProbeData;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * Every WCS description in {@code wcsconv/inputs} written with each FITS encoding, against C
 * ({@code oracle/fitschan_corpus_write.json}, from {@code
 * tools/oracle_fixtures/fitschan_corpus_write_probe.c}).
 *
 * <p>A FrameSet read from a header is written back to the FitsChan it was read from, so the cards the
 * write adds are placed among those already there. One read from a dump is written to a FitsChan that
 * holds only the dimensions of its pixel axes. The status, the value the write returns and the cards then
 * in the FitsChan are compared, in order: the keyword of each and, if it is a string, the value. The values
 * of numerical keywords are left out of that table, since their last digits depend on the platform, and are
 * compared with those of a second probe ({@code probes/fitschan_corpus_write_values_probe}) within a tolerance.
 */
class FitsCorpusWriteOracleTest {

    private static final JsonNode CASES =
            ProbeData.load("fitschan_corpus_write").get("CASES");

    /** The input files that hold a CmpFrame rather than a FrameSet, so have no case. */
    private static final Set<String> NOT_FRAMESETS =
            new TreeSet<>(Arrays.asList("specflux.ast", "specflux.head", "timeplot.head"));

    /**
     * The header the probe reads in addition to the files: frequencies of X-rays with the rest frequency
     * of the 21 cm line. The velocity that FITS-CLASS needs then exceeds that of light, so has no value.
     */
    private static final String[] IMPOSSIBLE_VELOCITY = {
        "NAXIS   = 3",
        "NAXIS1  = 40",
        "NAXIS2  = 30",
        "NAXIS3  = 50",
        "CTYPE1  = 'RA---TAN'", // codespell:ignore
        "CTYPE2  = 'DEC--TAN'", // codespell:ignore
        "CTYPE3  = 'FREQ'",
        "CRPIX1  = 20.5",
        "CRPIX2  = 15.5",
        "CRPIX3  = 1.0",
        "CRVAL1  = 150.125",
        "CRVAL2  = 32.25",
        "CRVAL3  = 2.5E18",
        "CDELT1  = -5.0E-5",
        "CDELT2  = 5.0E-5",
        "CDELT3  = 1.0E15",
        "SPECSYS = 'BARYCENT'",
        "RESTFRQ = 1.420405752E9"
    };

    /** The sizes the probe gives the pixel axes of a FrameSet read from a dump. */
    private static final int[] DIMS = {40, 30, 50, 1, 1, 1};

    /**
     * The relative difference allowed in a number. The largest that rounding makes between C's builds with and
     * without multiply-add contraction is 1.4e-9.
     */
    private static final double TOL = 1.0E-8;

    /**
     * The relative difference allowed in a coefficient of an inverse SIP polynomial, which is a fit. The
     * largest between C's two builds is 5.8e-8.
     */
    private static final double FIT_TOL = 1.0E-6;

    @Test
    void writesMatchC() {
        List<String> failed = new ArrayList<>();
        for (JsonNode c : CASES) {
            String input = c.get(0).textValue();
            String encoding = c.get(1).textValue();
            String want = c.get(2).intValue() + " " + c.get(3).intValue() + " "
                    + c.get(4).textValue();
            String got = write(input, encoding);
            if (!want.equals(got)) {
                failed.add(input + " " + encoding + "\n  Java " + got + "\n  C    " + want);
            }
        }
        assertEquals(0, failed.size(), failed.size() + " of " + CASES.size() + ":\n" + String.join("\n", failed));
    }

    /**
     * Each number in the headers written is that of C, from the build without multiply-add contraction or from
     * the one with it. In a few headers the two choose different reference pixels, so differ by more than
     * rounding.
     *
     * <p>The azimuth and elevation of FITS-CLASS depend on the sidereal times that earlier writes on the same
     * thread have put in SkyFrame's tables, so every write is made in the probe's order on a new thread.
     */
    @Test
    void numbersMatchC() throws InterruptedException {
        FreshThread.assertPasses(FitsCorpusWriteOracleTest::compareNumbers);
    }

    private static void compareNumbers() {
        Map<String, String> plain = ProbeOutput.load("fitschan_corpus_write_values_probe");
        Map<String, String> contracted = ProbeOutput.load("fitschan_corpus_write_values_probe_contract");
        assertEquals(plain.keySet(), contracted.keySet());
        Set<String> compared = new LinkedHashSet<>();
        List<String> failed = new ArrayList<>();
        int ncard = 0;
        for (JsonNode c : CASES) {
            String name = c.get(0).textValue() + " " + c.get(1).textValue();
            List<String> got = numbers(c.get(0).textValue(), c.get(1).textValue());
            if (!plain.containsKey(name)) {
                continue;
            }
            compared.add(name);
            List<String> want = CValues.lines(plain.get(name));
            List<String> other = CValues.lines(contracted.get(name));
            assertEquals(want.size(), got.size(), name);
            for (int i = 0; i < want.size(); i++) {
                ncard++;
                if (!near(got.get(i), want.get(i)) && !near(got.get(i), other.get(i))) {
                    failed.add(name + ": Java " + got.get(i) + ", C " + want.get(i) + " or " + other.get(i));
                }
            }
        }
        assertEquals(new ArrayList<>(plain.keySet()), new ArrayList<>(compared));
        assertEquals(10272, ncard);
        assertEquals(0, failed.size(), failed.size() + " of " + ncard + ":\n" + String.join("\n", failed));
    }

    /** Whether two lines give the same keyword, and values equal within the tolerance for it. */
    private static boolean near(String got, String want) {
        String[] g = got.split(" ", -1);
        String[] w = want.split(" ", -1);
        double a = Double.parseDouble(g[1]);
        double b = Double.parseDouble(w[1]);
        double tol = w[0].matches("[AB]P_\\d+_\\d+[A-Z]?") ? FIT_TOL : TOL;
        return g[0].equals(w[0]) && Math.abs(a - b) <= tol * Math.max(Math.abs(a), Math.abs(b));
    }

    /** The keyword and value of each card that holds a number after a write, as the second probe prints them. */
    private static List<String> numbers(String input, String encoding) {
        FitsChan[] fc = new FitsChan[1];
        write(input, encoding, fc);
        List<String> out = new ArrayList<>();
        for (String card : FitsHeaders.foundCards(fc[0])) {
            if (card.startsWith("= ", 8)) {
                String value = card.substring(9).trim().split("[ /]", 2)[0];
                if (value.matches("[-+.0-9].*")) {
                    out.add(card.split("[ =]", 2)[0] + " " + value);
                }
            }
        }
        return out;
    }

    /** Every other input file is in the table, so that a new one is not left out. */
    @Test
    void everyInputHasACase() throws IOException {
        Set<String> cases = new TreeSet<>(NOT_FRAMESETS);
        for (JsonNode c : CASES) {
            cases.add(c.get(0).textValue());
        }
        Set<String> files = new TreeSet<>();
        files.add("impossible-velocity");
        try (DirectoryStream<Path> dir =
                Files.newDirectoryStream(Fixtures.root().resolve("wcsconv/inputs"))) {
            for (Path p : dir) {
                files.add(p.getFileName().toString());
            }
        }
        assertEquals(files, cases);
    }

    /** The outcome of a write, as {@link #writesMatchC} compares it. */
    private static String write(String input, String encoding) {
        FitsChan[] fc = new FitsChan[1];
        String outcome = write(input, encoding, fc);
        return outcome + " " + layout(fc[0]);
    }

    /** Writes {@code input} to the FitsChan stored in {@code chan}; returns the status and what the write gave. */
    private static String write(String input, String encoding, FitsChan[] chan) {
        AstObject obj;
        FitsChan fc;
        if (input.endsWith(".ast")) {
            obj = ChannelText.read(Fixtures.read("wcsconv/inputs/" + input));
            fc = new FitsChan();
            int nin = ((FrameSet) obj).getNin();
            fc.putFits("NAXIS   = " + nin, false);
            for (int i = 0; i < Math.min(nin, DIMS.length); i++) {
                fc.putFits("NAXIS" + (i + 1) + "  = " + DIMS[i], false);
            }
        } else {
            fc = "impossible-velocity".equals(input)
                    ? FitsHeaders.chan(IMPOSSIBLE_VELOCITY)
                    : FitsHeaders.fixture("wcsconv/inputs/" + input);
            fc.clear("Card");
            obj = FitsHeaders.readFrameSet(fc);
        }
        fc.setEncoding(encoding);
        int status = 0;
        int nwrite = 0;
        try {
            nwrite = fc.write(obj);
        } catch (AstException e) {
            status = e.getStatus();
        }
        chan[0] = fc;
        return status + " " + nwrite;
    }

    /** The cards in {@code fc}, as the probe prints them. */
    private static String layout(FitsChan fc) {
        StringBuilder out = new StringBuilder();
        for (String card : FitsHeaders.foundCards(fc)) {
            out.append(card.split("[ =]", 2)[0]);
            if (card.startsWith("= '", 8)) {
                out.append('=').append(card.substring(11).split("'", 2)[0]);
            }
            out.append('|');
        }
        return out.toString();
    }
}
