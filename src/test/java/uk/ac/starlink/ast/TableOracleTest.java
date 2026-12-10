package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Translation of Rust {@code tests/test_table_oracle.rs}: Tables against C ({@code table.c}),
 * adding, removing and querying columns and parameters, putting and getting cell values, removing
 * and purging rows, the read-only attributes, copying, and the native dump and its reading.
 *
 * <p>Each case of {@code oracle/table.json} (from {@code tools/oracle_fixtures/table_probe.c}) is a
 * script of operations the probe ran through the C library, recording the result of each and
 * dumping at the marked points; the same script is run here and the two transcripts compared
 * exactly. Attributes are read, set, tested and cleared through their names, as the probe does
 * with {@code astGetC}, {@code astSet}, {@code astTest} and {@code astClear}.
 */
class TableOracleTest {

    /** The column data type the probe names with a letter or a number. */
    private static int typeCode(String t) {
        switch (t) {
            case "I":
                return KeyMap.AST__INTTYPE;
            case "D":
                return KeyMap.AST__DOUBLETYPE;
            case "F":
                return KeyMap.AST__FLOATTYPE;
            case "C":
                return KeyMap.AST__STRINGTYPE;
            case "A":
                return KeyMap.AST__OBJECTTYPE;
            case "S":
                return KeyMap.AST__SINTTYPE;
            case "B":
                return KeyMap.AST__BYTETYPE;
            case "K":
                return KeyMap.AST__KINTTYPE;
            case "U":
                return KeyMap.AST__UNDEFTYPE;
            default:
                return Integer.parseInt(t);
        }
    }

    /** A ','-separated list, empty for an empty string. */
    private static String[] list(String s) {
        return s.isEmpty() ? new String[0] : s.split(",", -1);
    }

    /** C's {@code %.17g}. */
    private static String g17(double v) {
        return CFormat.format("%.17g", v);
    }

    /** The text the probe prints for a get: the value, or "none" when there is none. */
    private static String got(Object v) {
        return v == null ? "= none\n" : "= " + v + "\n";
    }

    /** The text the probe prints for a string result. */
    private static String text(String s) {
        return "= '" + s + "'\n";
    }

    /** The class name the probe prints for an Object. */
    private static String className(AstObject obj) {
        if (obj instanceof Table) {
            return "Table";
        }
        return obj instanceof KeyMap ? "KeyMap" : "another class";
    }

    /** The dump the probe writes, each line prefixed by "|". */
    private static String dump(Table t) {
        StringBuilder sb = new StringBuilder();
        for (String line : ChannelText.dump(t).split("\n", -1)) {
            if (!line.isEmpty()) {
                sb.append('|').append(line).append('\n');
            }
        }
        return sb.toString();
    }

    /** The Table the script works on, which a copy or a read replaces. */
    private Table table;

    /**
     * Runs one operation, giving the text the probe prints for its result; an AstException is
     * passed on for the caller, which prints the result text the probe gives a failure, {@code
     * failed}, and then the status.
     */
    @SuppressWarnings("checkstyle:MethodLength")
    private String run(String op, String[] failed) {
        String[] f = op.split("\\|", 6);
        String key = f.length > 1 ? f[1] : "";
        String com = f.length > 3 ? f[3] : null;
        Table t = table;
        switch (f[0]) {
            case "AC": {
                failed[0] = "=\n";
                String[] dl = list(f[3]);
                int[] dims = new int[dl.length];
                for (int i = 0; i < dims.length; i++) {
                    dims[i] = Integer.parseInt(dl[i]);
                }
                t.addColumn(key, typeCode(f[2]), dims, f[4]);
                return "=\n";
            }
            case "AP":
                failed[0] = "=\n";
                t.addParameter(key);
                return "=\n";
            case "RC":
                failed[0] = "=\n";
                t.removeColumn(key);
                return "=\n";
            case "RP":
                failed[0] = "=\n";
                t.removeParameter(key);
                return "=\n";
            case "RR":
                failed[0] = "=\n";
                t.removeRow(Integer.parseInt(key));
                return "=\n";
            case "PR":
                failed[0] = "=\n";
                t.purgeRows();
                return "=\n";
            case "MR":
                failed[0] = "=\n";
                t.mapRemove(key);
                return "=\n";
            case "MN":
                failed[0] = "=\n";
                t.mapRename(key, f[2]);
                return "=\n";
            case "P0I":
                failed[0] = "=\n";
                t.mapPut0I(key, Integer.parseInt(f[2]), com);
                return "=\n";
            case "P0D":
                failed[0] = "=\n";
                t.mapPut0D(key, Double.parseDouble(f[2]), com);
                return "=\n";
            case "P0F":
                failed[0] = "=\n";
                t.mapPut0F(key, Float.parseFloat(f[2]), com);
                return "=\n";
            case "P0C":
                failed[0] = "=\n";
                t.mapPut0C(key, f[2], com);
                return "=\n";
            case "P0S":
                failed[0] = "=\n";
                t.mapPut0S(key, Short.parseShort(f[2]), com);
                return "=\n";
            case "P0B":
                failed[0] = "=\n";
                t.mapPut0B(key, Integer.parseInt(f[2]), com);
                return "=\n";
            case "P0K":
                failed[0] = "=\n";
                t.mapPut0K(key, Long.parseLong(f[2]), com);
                return "=\n";
            case "P0A":
                failed[0] = "=\n";
                t.mapPut0A(key, new KeyMap(), com);
                return "=\n";
            case "P1I": {
                failed[0] = "=\n";
                String[] v = list(f[2]);
                int[] a = new int[v.length];
                for (int i = 0; i < a.length; i++) {
                    a[i] = Integer.parseInt(v[i]);
                }
                t.mapPut1I(key, a, null);
                return "=\n";
            }
            case "P1D": {
                failed[0] = "=\n";
                String[] v = list(f[2]);
                double[] a = new double[v.length];
                for (int i = 0; i < a.length; i++) {
                    a[i] = Double.parseDouble(v[i]);
                }
                t.mapPut1D(key, a, null);
                return "=\n";
            }
            case "P1C":
                failed[0] = "=\n";
                t.mapPut1C(key, list(f[2]), null);
                return "=\n";
            case "P1B": {
                failed[0] = "=\n";
                String[] v = list(f[2]);
                int[] a = new int[v.length];
                for (int i = 0; i < a.length; i++) {
                    a[i] = Integer.parseInt(v[i]);
                }
                t.mapPut1B(key, a, null);
                return "=\n";
            }
            case "P1K": {
                failed[0] = "=\n";
                String[] v = list(f[2]);
                long[] a = new long[v.length];
                for (int i = 0; i < a.length; i++) {
                    a[i] = Long.parseLong(v[i]);
                }
                t.mapPut1K(key, a, null);
                return "=\n";
            }
            case "PEI":
                failed[0] = "=\n";
                t.mapPutElemI(key, Integer.parseInt(f[2]), Integer.parseInt(f[3]));
                return "=\n";
            case "PED":
                failed[0] = "=\n";
                t.mapPutElemD(key, Integer.parseInt(f[2]), Double.parseDouble(f[3]));
                return "=\n";
            case "PEC":
                failed[0] = "=\n";
                t.mapPutElemC(key, Integer.parseInt(f[2]), f[3]);
                return "=\n";
            case "PU":
                failed[0] = "=\n";
                t.mapPutU(key, null);
                return "=\n";
            case "G0I":
                failed[0] = "= none\n";
                return got(t.mapGet0I(key));
            case "G0D": {
                failed[0] = "= none\n";
                Double v = t.mapGet0D(key);
                return got(v == null ? null : g17(v));
            }
            case "G0C": {
                failed[0] = "= none\n";
                String v = t.mapGet0C(key);
                return got(v == null ? null : "'" + v + "'");
            }
            case "G0A": {
                failed[0] = "= none\n";
                AstObject[] out = new AstObject[1];
                if (!t.mapGet0A(key, out)) {
                    return "= none\n";
                }
                return "= " + (out[0] == null ? "null" : className(out[0])) + "\n";
            }
            case "G1I": {
                failed[0] = "= none\n";
                int[] v = t.mapGet1I(key);
                if (v == null) {
                    return "= none\n";
                }
                List<String> s = new ArrayList<>();
                for (int x : v) {
                    s.add(Integer.toString(x));
                }
                return "= " + String.join(" ", s) + "\n";
            }
            case "G1D": {
                failed[0] = "= none\n";
                double[] v = t.mapGet1D(key);
                if (v == null) {
                    return "= none\n";
                }
                List<String> s = new ArrayList<>();
                for (double x : v) {
                    s.add(g17(x));
                }
                return "= " + String.join(" ", s) + "\n";
            }
            case "G1C": {
                failed[0] = "= none\n";
                String[] v = t.mapGet1C(key);
                if (v == null) {
                    return "= none\n";
                }
                List<String> s = new ArrayList<>();
                for (String x : v) {
                    s.add("'" + x + "'");
                }
                return "= " + String.join(" ", s) + "\n";
            }
            case "GEI":
                failed[0] = "= none\n";
                return got(t.mapGetElemI(key, Integer.parseInt(f[2])));
            case "GEC": {
                failed[0] = "= none\n";
                String v = t.mapGetElemC(key, Integer.parseInt(f[2]));
                return got(v == null ? null : "'" + v + "'");
            }
            case "GA":
                failed[0] = "= '(null)'\n";
                return text(t.getC(key));
            case "SA":
                failed[0] = "=\n";
                t.set(key);
                return "=\n";
            case "CA":
                failed[0] = "=\n";
                t.clear(key);
                return "=\n";
            case "TA":
                failed[0] = "= 0\n";
                return "= " + (t.test(key) ? 1 : 0) + "\n";
            case "CN":
                failed[0] = "= '(null)'\n";
                return text(t.columnName(Integer.parseInt(key)));
            case "PN":
                failed[0] = "= '(null)'\n";
                return text(t.parameterName(Integer.parseInt(key)));
            case "CS": {
                int mx = Integer.parseInt(f[2]);
                int[] shape = t.columnShape(key);
                StringBuilder s = new StringBuilder("= ").append(shape.length);
                for (int i = 0; i < mx; i++) {
                    s.append(' ').append(i < shape.length ? shape[i] : 1);
                }
                return s.append('\n').toString();
            }
            case "HC":
                return "= " + (t.hasColumn(key) ? 1 : 0) + "\n";
            case "HP":
                return "= " + (t.hasParameter(key) ? 1 : 0) + "\n";
            case "MS":
                return "= " + t.mapSize() + "\n";
            case "MK":
                failed[0] = "= '(null)'\n";
                return text(t.mapKey(Integer.parseInt(key)));
            case "CP":
                table = (Table) t.copy();
                return "=\n";
            case "RW": {
                AstObject obj = ChannelText.read(ChannelText.dump(t));
                if (obj instanceof Table) {
                    table = (Table) obj;
                }
                return "= " + className(obj) + "\n";
            }
            case "D":
                return "=\n" + dump(t);
            default:
                throw new IllegalArgumentException("operation " + f[0] + " is not handled");
        }
    }

    @Test
    void tablesMatchC() {
        List<String> failed = new ArrayList<>();
        int ncase = 0;
        for (JsonNode c : ProbeData.load("table").get("CASES")) {
            ncase++;
            String name = c.get(0).asText();
            table = new Table();
            StringBuilder out = new StringBuilder();
            for (JsonNode o : c.get(1)) {
                String op = o.asText();
                out.append("> ").append(op).append('\n');
                String[] onFailure = {null};
                try {
                    out.append(run(op, onFailure));
                } catch (AstException e) {
                    if (onFailure[0] == null) {
                        throw e;
                    }
                    out.append(onFailure[0]).append("! ").append(e.getStatus()).append('\n');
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
