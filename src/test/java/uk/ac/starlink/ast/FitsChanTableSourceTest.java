package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * A FitsChan's table source and its store of FitsTables: what a {@code -TAB} read does when the
 * source supplies no table or fails, which tables it asks for, a two-dimensional coordinate array
 * supplied by a source, and the tables of a copied or dumped FitsChan.
 *
 * <p>The headers and tables are those of cases of {@code oracle/fitschan_tab_read.json}, and the
 * outcomes C's, from the transcripts of those cases or from {@code fitschan.c} where cited.
 */
class FitsChanTableSourceTest {

    /** The header and tables of an oracle case. */
    private static final class Case {
        /** The cards the case puts, with the attribute settings it makes, in order. */
        final List<String> ops = new ArrayList<>();

        /** The tables the case builds, by extension name. */
        final Map<String, FitsTable> tables = new LinkedHashMap<>();

        /** C's transcript. */
        String transcript;
    }

    /** The values in a comma-separated list, none for an empty string. */
    private static String[] list(String s) {
        return s.isEmpty() ? new String[0] : s.split(",", -1);
    }

    /** The header, settings and tables of case {@code name} of {@code fitschan_tab_read.json}. */
    private static Case oracleCase(String name) {
        JsonNode c = null;
        for (JsonNode each : ProbeData.load("fitschan_tab_read").get("CASES")) {
            if (each.get(0).asText().equals(name)) {
                c = each;
            }
        }
        if (c == null) {
            throw new IllegalArgumentException("no oracle case " + name);
        }
        Case out = new Case();
        out.transcript = c.get(2).asText();
        for (JsonNode o : c.get(1)) {
            String[] f = o.asText().split("\\|", 6);
            if ("C".equals(f[0]) || "S".equals(f[0])) {
                out.ops.add(o.asText());
            } else if ("TC".equals(f[0])) {
                FitsTable table = out.tables.computeIfAbsent(f[1], k -> new FitsTable());
                String[] dimText = list(f[3]);
                int[] dims = new int[dimText.length];
                for (int i = 0; i < dims.length; i++) {
                    dims[i] = Integer.parseInt(dimText[i]);
                }
                table.addColumn(f[2], KeyMap.AST__DOUBLETYPE, dims, " ");
                String[] valText = list(f[4]);
                double[] vals = new double[valText.length];
                for (int i = 0; i < vals.length; i++) {
                    vals[i] = Double.parseDouble(valText[i]);
                }
                table.mapPut1D(f[2] + "(1)", vals, null);
            }
        }
        return out;
    }

    /** A FitsChan holding the cards and settings of {@code c}, and no tables. */
    private static FitsChan header(Case c) {
        FitsChan fc = new FitsChan();
        for (String op : c.ops) {
            String[] f = op.split("\\|", 2);
            if ("C".equals(f[0])) {
                fc.putFits(f[1], false);
            } else {
                fc.set(f[1]);
            }
        }
        fc.setCard(1);
        return fc;
    }

    /** Every card of {@code fc}, leaving it rewound. */
    private static List<String> cards(FitsChan fc) {
        fc.setCard(1);
        List<String> out = new ArrayList<>();
        String card;
        while ((card = fc.findFits("%f", true)) != null) {
            out.add(card);
        }
        fc.setCard(1);
        return out;
    }

    /** The line of C's transcript {@code transcript} recording the status of the read, or null. */
    private static String readStatus(String transcript) {
        String[] lines = transcript.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if ("> R".equals(lines[i])) {
                for (int j = i + 1; j < lines.length && !lines[j].startsWith(">"); j++) {
                    if (lines[j].startsWith("! ")) {
                        return lines[j].substring(2);
                    }
                }
            }
        }
        return null;
    }

    @Test
    void aSourceReturningNullReadsAsCWithNoTable() {
        // The header of the case "spectral", whose table a source does not supply: C's read
        // fails as in the case "source_without_table", with AST__NOTAB, raised by fitschan.c
        // GetNamedTable when its source stored no table under the extension name.
        Case c = oracleCase("spectral");
        assertEquals(
                String.valueOf(AstException.AST__NOTAB), readStatus(oracleCase("source_without_table").transcript));
        FitsChan fc = header(c);
        List<String> before = cards(fc);
        List<String> asked = new ArrayList<>();
        fc.setTableSource((extname, extver, extlevel) -> {
            asked.add(extname + " " + extver + " " + extlevel);
            return null;
        });
        AstException e = assertThrows(AstException.class, fc::read);
        assertEquals(AstException.AST__NOTAB, e.getStatus());
        assertEquals(
                "astRead(FitsChan): Failed to read FITS binary table from extension 'WCS-TAB' (extver=1, extlevel=1).",
                e.getMsgText());
        assertEquals(Arrays.asList("WCS-TAB 1 1"), asked);
        // A failed read with Clean unset leaves every card (fitschan.c Read, FixUsed), and the
        // FitsChan holds no table.
        assertEquals(before, cards(fc));
        assertNull(fc.getTables());
    }

    @Test
    void anExceptionFromTheSourceReachesTheCaller() {
        FitsChan fc = header(oracleCase("spectral"));
        List<String> before = cards(fc);
        IllegalStateException thrown = new IllegalStateException("x");
        fc.setTableSource((extname, extver, extlevel) -> {
            throw thrown;
        });
        IllegalStateException e = assertThrows(IllegalStateException.class, fc::read);
        assertSame(thrown, e);
        assertEquals("x", e.getMessage());
        assertEquals(before, cards(fc));

        // An AstException from the source ends the read with that error, as a C table source
        // that sets the status does.
        AstException failure = new AstException("no file", AstException.AST__NOTAB);
        fc.setTableSource((extname, extver, extlevel) -> {
            throw failure;
        });
        assertSame(failure, assertThrows(AstException.class, fc::read));
        assertEquals(before, cards(fc));
    }

    @Test
    void aSourceIsAskedOnlyForTheTablesTheHeaderNames() {
        // The case "spectral_index" reads its coordinate array and its index vector from columns
        // of the one table its PS1_0 card names, with the default PV1_1 and PV1_2 of 1.
        Case c = oracleCase("spectral_index");
        FitsChan fc = header(c);
        List<String> asked = new ArrayList<>();
        fc.setTableSource((extname, extver, extlevel) -> {
            asked.add(extname + " " + extver + " " + extlevel);
            return c.tables.get(extname);
        });
        AstObject obj = fc.read();
        assertInstanceOf(FrameSet.class, obj);
        assertEquals(Arrays.asList("WCS-TAB 1 1"), asked);
        // The table used is removed from the FitsChan once read (fitschan.c TabMapping), as the
        // case's transcript shows ("GT" gives null).
        assertNull(fc.getTables());
        // The FrameSet is the one C reads when the table is stored beforehand.
        String transcript = c.transcript;
        int start = transcript.indexOf("> R\n= FrameSet\n") + "> R\n= FrameSet\n".length();
        StringBuilder want = new StringBuilder();
        for (String line : transcript.substring(start).split("\n", -1)) {
            if (!line.startsWith("|")) {
                break;
            }
            want.append(line.substring(1)).append('\n');
        }
        assertEquals(want.toString(), ChannelText.dump(obj));
    }

    @Test
    void aTwoDimensionalTabAxisReadsAsC() {
        // Two WCS axes share a coordinate array of 2 x 2 x 2 elements, held in Fortran order;
        // C reads only one-dimensional look-ups, and the case "two_dimensional_coords" records
        // its read failing with AST__INTER, raised by fitschan.c MakeColumnMap, to which
        // TabMapping adds its context.
        Case c = oracleCase("two_dimensional_coords");
        assertEquals(String.valueOf(AstException.AST__INTER), readStatus(c.transcript));
        FitsTable table = c.tables.get("T");
        assertEquals(3, table.getColumnNdim("C"));
        assertTrue(Arrays.equals(new double[] {1, 2, 3, 4, 5, 6, 7, 8}, table.getColumnDataD("C", Double.NaN)));
        FitsChan fc = header(c);
        List<String> before = cards(fc);
        fc.setTableSource((extname, extver, extlevel) -> c.tables.get(extname));
        AstException e = assertThrows(AstException.class, fc::read);
        assertEquals(AstException.AST__INTER, e.getStatus());
        assertEquals(
                "astRead(FitsChan): AST can currently only handle 1-dimensional coordinate look-up tables (the"
                        + " supplied table has 2 dimensions).\n"
                        + "astRead(FitsChan): Cannot read a look-up table for a tabular WCS axis from column 'C' of a"
                        + " FITS binary table.",
                e.getMsgText());
        assertEquals(before, cards(fc));
        // The table the source supplied stays in the FitsChan, since the read failed before
        // TabMapping removes the tables it used.
        KeyMap tables = fc.getTables();
        assertNotNull(tables);
        assertEquals(1, tables.mapSize());
        assertEquals("T", tables.mapKey(0));
    }

    @Test
    void aCopiedFitsChanHoldsCopiesOfItsTables() {
        // fitschan.c Copy copies the tables (astCopy of the KeyMap, which copies each FitsTable)
        // and leaves the copy without a table source (tabsource set to NULL).
        Case c = oracleCase("spectral");
        FitsChan fc = header(c);
        FitsTable coords = c.tables.get("WCS-TAB");
        fc.putTable(coords, "WCS-TAB");
        // The FitsChan holds a copy: changing the table given does not change it.
        coords.putColumnData("COORDS", new double[] {9, 9, 9, 9, 9});
        List<String> asked = new ArrayList<>();
        fc.setTableSource((extname, extver, extlevel) -> {
            asked.add(extname);
            return null;
        });

        FitsChan copy = (FitsChan) fc.copy();
        KeyMap fromCopy = copy.getTables();
        assertNotNull(fromCopy);
        FitsTable copied = (FitsTable) fromCopy.mapGet0A("WCS-TAB");
        assertTrue(Arrays.equals(
                new double[] {1e-6, 2e-6, 4e-6, 5e-6, 7e-6}, copied.getColumnDataD("COORDS", Double.NaN)));

        // Removing the table from the copy leaves the original's.
        copy.removeTables("WCS-TAB");
        assertNull(copy.getTables());
        KeyMap fromOriginal = fc.getTables();
        assertNotNull(fromOriginal);
        assertEquals(1, fromOriginal.mapSize());

        // The table getTables gives is a copy too.
        ((FitsTable) fromOriginal.mapGet0A("WCS-TAB")).putColumnData("COORDS", new double[] {8, 8, 8, 8, 8});
        KeyMap again = fc.getTables();
        assertNotNull(again);
        assertEquals(1e-6, ((FitsTable) again.mapGet0A("WCS-TAB")).getColumnDataD("COORDS", Double.NaN)[0]);

        // The copy has no table source: its read finds no table and asks no source.
        copy.setCard(1);
        AstException e = assertThrows(AstException.class, copy::read);
        assertEquals(AstException.AST__NOTAB, e.getStatus());
        assertTrue(asked.isEmpty());

        // The original reads with its own table, asking its source first.
        assertInstanceOf(FrameSet.class, fc.read());
        assertEquals(Arrays.asList("WCS-TAB"), asked);
    }

    @Test
    void aNullKeyRemovesEveryTable() {
        // fitschan.c RemoveTables removes every table when astChrLen( key ) is 0, which it is for
        // a NULL key.
        FitsChan fc = header(oracleCase("spectral"));
        fc.removeTables(null);
        assertNull(fc.getTables());
        fc.putTable(oracleCase("spectral").tables.get("WCS-TAB"), "WCS-TAB");
        fc.putTable(oracleCase("alternate").tables.get("ALT-TAB"), "ALT-TAB");
        KeyMap tables = fc.getTables();
        assertNotNull(tables);
        assertEquals(2, tables.mapSize());
        fc.removeTables(null);
        assertNull(fc.getTables());
    }

    @Test
    void tablesSurviveADumpAndLoad() {
        Case c = oracleCase("spectral_index");
        FitsChan fc = header(c);
        FitsTable coords = c.tables.get("WCS-TAB");
        fc.putTable(coords, "WCS-TAB");
        fc.putTable(oracleCase("alternate").tables.get("ALT-TAB"), "ALT-TAB");
        KeyMap want = fc.getTables();
        assertNotNull(want);

        FitsChan loaded = (FitsChan) ChannelText.read(ChannelText.dump(fc));
        KeyMap got = loaded.getTables();
        assertNotNull(got);
        assertEquals(want.mapSize(), got.mapSize());
        for (int i = 0; i < want.mapSize(); i++) {
            String key = want.mapKey(i);
            assertEquals(key, got.mapKey(i));
            assertEquals(ChannelText.dump(want.mapGet0A(key)), ChannelText.dump(got.mapGet0A(key)));
        }
        // The loaded FitsChan reads the header with those tables.
        loaded.setCard(1);
        assertInstanceOf(FrameSet.class, loaded.read());
    }
}
