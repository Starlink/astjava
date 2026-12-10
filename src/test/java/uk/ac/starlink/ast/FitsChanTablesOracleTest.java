package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Translation of Rust {@code tests/test_fitschan_tables_oracle.rs}: the FitsTables a FitsChan
 * holds, against C ({@code fitschan.c}): {@code putTable}, {@code putTables}, {@code getTables}
 * and {@code removeTables}, and the tables in a copy, an emptied FitsChan and the native dump.
 *
 * <p>Each case of {@code oracle/fitschan_tables.json} (from {@code
 * tools/oracle_fixtures/fitschan_tables_probe.c}) is a script of operations the probe ran through
 * the C library, recording the result of each and dumping at the marked points; the same script is
 * run here and the two transcripts compared exactly.
 */
class FitsChanTablesOracleTest {

    /** The FitsChan the script works on. */
    private FitsChan fc;

    /** A FitsTable with one integer column named {@code col}, holding 1 in row 1. */
    private static FitsTable table(String col) {
        FitsTable ft = new FitsTable();
        ft.addColumn(col, KeyMap.AST__INTTYPE, new int[0], " ");
        ft.mapPut0I(col + "(1)", 1, null);
        return ft;
    }

    /** The dump the probe writes, each line prefixed by "|". */
    private static String dump(FitsChan fc) {
        StringBuilder sb = new StringBuilder();
        for (String line : ChannelText.dump(fc).split("\n", -1)) {
            if (!line.isEmpty()) {
                sb.append('|').append(line).append('\n');
            }
        }
        return sb.toString();
    }

    /** The text of one operation that returns nothing. */
    private String run(String op) {
        String[] f = op.split("\\|", 6);
        String key = f.length > 1 ? f[1] : "";
        switch (f[0]) {
            case "PT":
                fc.putTable(table(f[2]), key);
                return "=\n";
            case "PTS": {
                KeyMap km = new KeyMap();
                for (String entry : key.split(",", -1)) {
                    int eq = entry.indexOf('=');
                    String k = entry.substring(0, eq);
                    String val = entry.substring(eq + 1);
                    if (val.startsWith("#")) {
                        km.mapPut0I(k, Integer.parseInt(val.substring(1)), null);
                    } else if (val.startsWith("*")) {
                        String col = val.substring(1);
                        km.mapPut1A(k, new AstObject[] {table(col), table(col)}, null);
                    } else if ("?".equals(val)) {
                        km.mapPut0A(k, new KeyMap(), null);
                    } else {
                        km.mapPut0A(k, table(val), null);
                    }
                }
                fc.putTables(km);
                return "=\n";
            }
            case "GT": {
                KeyMap km = fc.getTables();
                if (km == null) {
                    return "= null\n";
                }
                StringBuilder s = new StringBuilder("= ").append(km.mapSize());
                for (int i = 0; i < km.mapSize(); i++) {
                    String k = km.mapKey(i);
                    s.append(' ').append(k).append(':');
                    AstObject obj = km.mapGet0A(k);
                    if (obj instanceof FitsTable) {
                        s.append(((FitsTable) obj).columnName(1));
                    } else if (obj instanceof KeyMap) {
                        s.append("KeyMap");
                    }
                }
                return s.append('\n').toString();
            }
            case "RT":
                fc.removeTables(key);
                return "=\n";
            case "PF":
                fc.putFits(key, false);
                return "=\n";
            case "EF":
                fc.emptyFits();
                return "=\n";
            case "PC":
                fc.putCards(key);
                return "=\n";
            case "CP":
                fc = (FitsChan) fc.copy();
                return "=\n";
            case "RW": {
                AstObject obj = ChannelText.read(ChannelText.dump(fc));
                if (obj instanceof FitsChan) {
                    fc = (FitsChan) obj;
                    return "= FitsChan\n";
                }
                return "= another class\n";
            }
            case "D":
                return "=\n" + dump(fc);
            default:
                throw new IllegalArgumentException("operation " + op + " is not handled");
        }
    }

    @Test
    void fitschanTablesMatchC() {
        List<String> failed = new ArrayList<>();
        int ncase = 0;
        for (JsonNode c : ProbeData.load("fitschan_tables").get("CASES")) {
            ncase++;
            String name = c.get(0).asText();
            fc = new FitsChan();
            StringBuilder out = new StringBuilder();
            for (JsonNode o : c.get(1)) {
                String op = o.asText();
                out.append("> ").append(op).append('\n');
                try {
                    out.append(run(op));
                } catch (AstException e) {
                    out.append("=\n! ").append(e.getStatus()).append('\n');
                }
            }
            String want = c.get(2).asText();
            if (!out.toString().equals(want)) {
                failed.add(name + ":\n--- Java\n" + out + "--- C\n" + want);
            }
        }
        assertTrue(ncase > 0, "the oracle has cases");
        assertTrue(failed.isEmpty(), failed.size() + " cases differ:\n" + String.join("\n", failed));
    }
}
