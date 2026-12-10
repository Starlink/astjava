package uk.ac.starlink.ast.testsupport;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Reader for the C transform oracles ({@code fixtures/oracle/*.oracle}), a port of the parser in
 * the Rust repository's {@code tests/test_transform_oracle.rs}.
 *
 * <p>Section headers look like {@code [<relpath>  nin=N nout=M dir=forward]}; data rows are
 * {@code nin} inputs then {@code nout} outputs, with {@code BAD} for C's bad value. A malformed row
 * is an error, so a truncated oracle cannot pass on reduced coverage. A {@code # axes:} line straight
 * after a section header gives the kind and unit of each of its output axes ({@link
 * OracleSection#axisKinds}); C's checker reads it as a comment, and so does every comparison here.
 */
public final class OracleFile {

    /** The start of the line C writes after a section header to describe its output axes. */
    private static final String AXES = "# axes:";

    private static final String[] TOL_KEYS = {"rtol", "atol", "equiv_rtol", "equiv_atol", "rtrip_rtol", "rtrip_atol"};

    private OracleFile() {}

    /** Parses the oracle file at {@code path}. */
    public static List<OracleSection> parse(Path path) {
        try {
            return parseText(new String(Files.readAllBytes(path), StandardCharsets.UTF_8), path.toString());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Parses oracle text.
     *
     * @param text the oracle text
     * @param what a name for the text, used in error messages
     * @throws IllegalArgumentException if the text is malformed
     */
    public static List<OracleSection> parseText(String text, String what) {
        List<OracleSection> out = new ArrayList<>();
        double[] tol = null;
        String path = null;
        int nin = 0;
        int nout = 0;
        boolean forward = true;
        List<double[]> rows = new ArrayList<>();
        List<String> kinds = new ArrayList<>();
        List<String> units = new ArrayList<>();
        boolean axesAllowed = false;
        int lineNo = 0;
        for (String line : CValues.lines(text)) {
            lineNo++;
            if (line.startsWith("# tol:")) {
                tol = parseTol(line.substring("# tol:".length()), what, lineNo);
                continue;
            }
            if (line.startsWith(AXES)) {
                if (!axesAllowed) {
                    throw new IllegalArgumentException(
                            what + ":" + lineNo + ": an axes line that does not follow a section header at once");
                }
                axesAllowed = false;
                parseAxes(line.substring(AXES.length()), nout, kinds, units, what, lineNo);
                continue;
            }
            if (line.startsWith("#") || CValues.isBlank(line)) {
                continue;
            }
            if (line.startsWith("[")) {
                if (path != null) {
                    out.add(section(path, nin, nout, forward, rows, tol, kinds, units));
                }
                if (tol == null) {
                    throw new IllegalArgumentException(what + ":" + lineNo + ": section before the tolerance line");
                }
                String inside = line.substring(1);
                if (inside.endsWith("]")) {
                    inside = inside.substring(0, inside.length() - 1);
                }
                String[] toks = CValues.splitWhitespace(inside);
                path = toks[0];
                Integer nn = null;
                Integer no = null;
                forward = true;
                for (int i = 1; i < toks.length; i++) {
                    if (toks[i].startsWith("nin=")) {
                        nn = Integer.valueOf(toks[i].substring(4));
                    } else if (toks[i].startsWith("nout=")) {
                        no = Integer.valueOf(toks[i].substring(5));
                    } else if (toks[i].startsWith("dir=")) {
                        forward = !"inverse".equals(toks[i].substring(4));
                    }
                }
                if (nn == null || no == null) {
                    throw new IllegalArgumentException(what + ":" + lineNo + ": bad section header: " + line);
                }
                nin = nn;
                nout = no;
                rows = new ArrayList<>();
                kinds = new ArrayList<>();
                units = new ArrayList<>();
                axesAllowed = true;
                continue;
            }
            if (path == null) {
                throw new IllegalArgumentException(what + ":" + lineNo + ": data row before any section header");
            }
            axesAllowed = false;
            String[] toks = CValues.splitWhitespace(line);
            if (toks.length != nin + nout) {
                throw new IllegalArgumentException(what + ":" + lineNo + ": malformed data row in [" + path + "]: got "
                        + toks.length + " of " + (nin + nout) + " columns");
            }
            double[] row = new double[toks.length];
            for (int i = 0; i < toks.length; i++) {
                row[i] = parseDouble(toks[i], what, lineNo);
            }
            rows.add(row);
        }
        if (path != null) {
            out.add(section(path, nin, nout, forward, rows, tol, kinds, units));
        }
        return out;
    }

    private static OracleSection section(
            String path,
            int nin,
            int nout,
            boolean forward,
            List<double[]> rows,
            double[] tol,
            List<String> kinds,
            List<String> units) {
        return new OracleSection(path, nin, nout, forward, rows.toArray(new double[0][]), tol, kinds, units);
    }

    /**
     * Reads the entries of an axes line, {@code <kind>|<unit>} for each of the section's {@code
     * nout} output axes, as {@code oracle_axes_line} ({@code ast_tester/transform_oracle_util.c})
     * writes them.
     */
    private static void parseAxes(
            String spec, int nout, List<String> kinds, List<String> units, String what, int lineNo) {
        String[] toks = CValues.splitWhitespace(spec);
        if (toks.length != nout) {
            throw new IllegalArgumentException(
                    what + ":" + lineNo + ": axes line names " + toks.length + " axes, not the section's " + nout);
        }
        for (String tok : toks) {
            int bar = tok.indexOf('|');
            if (bar <= 0 || bar == tok.length() - 1 || tok.indexOf('|', bar + 1) >= 0) {
                throw new IllegalArgumentException(
                        what + ":" + lineNo + ": axes entry \"" + tok + "\" is not <kind>|<unit>");
            }
            kinds.add(tok.substring(0, bar));
            units.add(tok.substring(bar + 1));
        }
    }

    private static double parseDouble(String tok, String what, int lineNo) {
        if ("BAD".equals(tok)) {
            return CValues.BAD;
        }
        Double v = CValues.parseRustFloat(tok);
        if (v == null) {
            throw new IllegalArgumentException(what + ":" + lineNo + ": unparsable token \"" + tok + "\"");
        }
        return v;
    }

    private static double[] parseTol(String spec, String what, int lineNo) {
        double[] tol = new double[TOL_KEYS.length];
        boolean[] seen = new boolean[TOL_KEYS.length];
        for (String tok : CValues.splitWhitespace(spec)) {
            int eq = tok.indexOf('=');
            if (eq < 0) {
                throw new IllegalArgumentException(what + ":" + lineNo + ": bad tolerance \"" + tok + "\"");
            }
            String key = tok.substring(0, eq);
            for (int i = 0; i < TOL_KEYS.length; i++) {
                if (TOL_KEYS[i].equals(key)) {
                    tol[i] = parseDouble(tok.substring(eq + 1), what, lineNo);
                    seen[i] = true;
                }
            }
        }
        for (int i = 0; i < TOL_KEYS.length; i++) {
            if (!seen[i]) {
                throw new IllegalArgumentException(what + ":" + lineNo + ": tolerance line lacks " + TOL_KEYS[i]);
            }
        }
        return tol;
    }
}
