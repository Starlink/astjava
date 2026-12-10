package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Translation of Rust {@code tests/test_fitstable_oracle.rs}: FitsTables against C ({@code
 * fitstable.c}), adding columns, creating a FitsTable from a FITS header, column null values and
 * sizes, getting and putting whole columns, getting and putting the header, copying, and the native
 * dump and its reading.
 *
 * <p>Each case of {@code oracle/fitstable.json} (from {@code tools/oracle_fixtures/fitstable_probe.c})
 * is a script of operations the probe ran through the C library, recording the result of each and
 * dumping at the marked points; the same script is run here and the two transcripts compared
 * exactly. The probe gives {@code astGetColumnData} an array of {@code mxsize} bytes; here, as in the
 * Rust test, that size is turned into the row limit the getters take.
 */
class FitsTableOracleTest {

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

    /** A list separated by {@code sep}, empty for an empty string. */
    private static String[] list(String s, String sep) {
        return s.isEmpty() ? new String[0] : s.split(sep, -1);
    }

    /** A number as C's {@code atof} reads the probe's values, including "nan" and "inf". */
    private static double num(String s) {
        switch (s) {
            case "nan":
                return Double.NaN;
            case "inf":
                return Double.POSITIVE_INFINITY;
            case "-inf":
                return Double.NEGATIVE_INFINITY;
            default:
                return Double.parseDouble(s);
        }
    }

    /** C's {@code %.{prec}g}, with "nan" for any NaN. */
    private static String g(double v, int prec) {
        return Double.isNaN(v) ? "nan" : CFormat.format("%." + prec + "g", v);
    }

    /** A FitsChan holding the ';'-separated cards in {@code s}. */
    private static FitsChan cards(String s) {
        FitsChan fc = new FitsChan();
        for (String card : list(s, ";")) {
            fc.putFits(card, false);
        }
        return fc;
    }

    /** The dump the probe writes, each line prefixed by "|". */
    private static String dump(FitsTable t) {
        StringBuilder sb = new StringBuilder();
        for (String line : ChannelText.dump(t).split("\n", -1)) {
            if (!line.isEmpty()) {
                sb.append('|').append(line).append('\n');
            }
        }
        return sb.toString();
    }

    /** The values of column data as the probe shows them, after their number. */
    private static String showData(FitsTable t, String column, int type, int maxRows, String fnull, String dnull) {
        StringBuilder s = new StringBuilder();
        int n;
        switch (type) {
            case KeyMap.AST__BYTETYPE: {
                byte[] v = t.getColumnDataB(column, maxRows);
                n = v.length;
                for (byte x : v) {
                    s.append(' ').append(x & 0xff);
                }
                break;
            }
            case KeyMap.AST__SINTTYPE: {
                short[] v = t.getColumnDataS(column, maxRows);
                n = v.length;
                for (short x : v) {
                    s.append(' ').append(x);
                }
                break;
            }
            case KeyMap.AST__INTTYPE: {
                int[] v = t.getColumnDataI(column, maxRows);
                n = v.length;
                for (int x : v) {
                    s.append(' ').append(x);
                }
                break;
            }
            case KeyMap.AST__KINTTYPE: {
                long[] v = t.getColumnDataK(column, maxRows);
                n = v.length;
                for (long x : v) {
                    s.append(' ').append(x);
                }
                break;
            }
            case KeyMap.AST__FLOATTYPE: {
                float[] v = t.getColumnDataF(column, (float) num(fnull), maxRows);
                n = v.length;
                for (float x : v) {
                    s.append(' ').append(g(x, 9));
                }
                break;
            }
            case KeyMap.AST__DOUBLETYPE: {
                double[] v = t.getColumnDataD(column, num(dnull), maxRows);
                n = v.length;
                for (double x : v) {
                    s.append(' ').append(g(x, 17));
                }
                break;
            }
            case KeyMap.AST__STRINGTYPE: {
                // C gives fixed-length strings of ColumnLenC characters, padded with nulls.
                int nb = t.getColumnLenC(column);
                String[] v = t.getColumnDataC(column, maxRows);
                n = v.length;
                for (String x : v) {
                    s.append(" '").append(x);
                    for (int i = x.length(); i < nb; i++) {
                        s.append("\\0");
                    }
                    s.append('\'');
                }
                break;
            }
            default:
                throw new IllegalArgumentException("no column data for type " + type);
        }
        return "= " + n + s + "\n";
    }

    /** The probe's PutColumnData of the values {@code values} for a column of type {@code type}. */
    private static void putData(FitsTable t, String column, int type, int strLen, String[] values) {
        switch (type) {
            case KeyMap.AST__BYTETYPE: {
                byte[] a = new byte[values.length];
                for (int i = 0; i < a.length; i++) {
                    a[i] = (byte) Integer.parseInt(values[i]);
                }
                t.putColumnData(column, a);
                break;
            }
            case KeyMap.AST__SINTTYPE: {
                short[] a = new short[values.length];
                for (int i = 0; i < a.length; i++) {
                    a[i] = (short) Integer.parseInt(values[i]);
                }
                t.putColumnData(column, a);
                break;
            }
            case KeyMap.AST__INTTYPE: {
                int[] a = new int[values.length];
                for (int i = 0; i < a.length; i++) {
                    a[i] = Integer.parseInt(values[i]);
                }
                t.putColumnData(column, a);
                break;
            }
            case KeyMap.AST__KINTTYPE: {
                long[] a = new long[values.length];
                for (int i = 0; i < a.length; i++) {
                    a[i] = Long.parseLong(values[i]);
                }
                t.putColumnData(column, a);
                break;
            }
            case KeyMap.AST__FLOATTYPE: {
                float[] a = new float[values.length];
                for (int i = 0; i < a.length; i++) {
                    a[i] = (float) num(values[i]);
                }
                t.putColumnData(column, a);
                break;
            }
            case KeyMap.AST__DOUBLETYPE: {
                double[] a = new double[values.length];
                for (int i = 0; i < a.length; i++) {
                    a[i] = num(values[i]);
                }
                t.putColumnData(column, a);
                break;
            }
            case KeyMap.AST__STRINGTYPE:
                t.putColumnData(column, strLen, values);
                break;
            default:
                throw new IllegalArgumentException("no column data for type " + type);
        }
    }

    /** The FitsTable the script works on, which NEW, NEWH, a copy or a read replaces. */
    private FitsTable table;

    /**
     * Runs one operation, giving the text the probe prints for its result; an AstException is
     * passed on for the caller, which prints the result text the probe gives a failure, {@code
     * failed}, and then the status.
     */
    @SuppressWarnings("checkstyle:MethodLength")
    private String run(String op, String[] failed) {
        String[] f = op.split("\\|", 6);
        String key = f.length > 1 ? f[1] : "";
        FitsTable t = table;
        switch (f[0]) {
            case "NEW": {
                FitsChan fc = cards(key);
                try {
                    table = new FitsTable(fc);
                } catch (AstException e) {
                    failed[0] = "= card " + fc.getCard() + "\n";
                    throw e;
                }
                return "= card " + fc.getCard() + "\n";
            }
            case "NEWH":
                failed[0] = "=\n";
                table = new FitsTable(t.getTableHeader());
                return "=\n";
            case "AC": {
                failed[0] = "=\n";
                String[] dl = list(f[3], ",");
                int[] dims = new int[dl.length];
                for (int i = 0; i < dims.length; i++) {
                    dims[i] = Integer.parseInt(dl[i]);
                }
                t.addColumn(key, typeCode(f[2]), dims, f[4]);
                return "=\n";
            }
            case "RC":
                failed[0] = "=\n";
                t.removeColumn(key);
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
            case "P0I":
                failed[0] = "=\n";
                t.mapPut0I(key, Integer.parseInt(f[2]), null);
                return "=\n";
            case "P0D":
                failed[0] = "=\n";
                t.mapPut0D(key, num(f[2]), null);
                return "=\n";
            case "P0F":
                failed[0] = "=\n";
                t.mapPut0F(key, (float) num(f[2]), null);
                return "=\n";
            case "P0C":
                failed[0] = "=\n";
                t.mapPut0C(key, f[2], null);
                return "=\n";
            case "P0S":
                failed[0] = "=\n";
                t.mapPut0S(key, (short) Integer.parseInt(f[2]), null);
                return "=\n";
            case "P0B":
                failed[0] = "=\n";
                t.mapPut0B(key, Integer.parseInt(f[2]) & 0xff, null);
                return "=\n";
            case "P0K":
                failed[0] = "=\n";
                t.mapPut0K(key, Long.parseLong(f[2]), null);
                return "=\n";
            case "PALL": {
                failed[0] = "=\n";
                int[] all = new int[256];
                for (int i = 0; i < all.length; i++) {
                    all[i] = i;
                }
                t.mapPut1B(key, all, null);
                return "=\n";
            }
            case "P1I":
            case "P1D":
            case "P1F":
            case "P1C":
            case "P1S":
            case "P1B":
            case "P1K":
                failed[0] = "=\n";
                put1(t, f[0], key, list(f[2], ","));
                return "=\n";
            case "G1K": {
                failed[0] = "= none\n";
                long[] v = t.mapGet1K(key);
                if (v == null) {
                    return "= none\n";
                }
                StringBuilder s = new StringBuilder("=");
                for (long x : v) {
                    s.append(' ').append(x);
                }
                return s.append('\n').toString();
            }
            case "CNULL":
            case "CNULLN": {
                boolean check = "CNULL".equals(f[0]);
                failed[0] = "= 0 0 " + (check ? 0 : -1) + "\n";
                boolean set = Integer.parseInt(f[2]) != 0;
                long newval = set ? Long.parseLong(f[3]) : 0;
                FitsTable.ColumnNull r = t.columnNull(key, set, newval, check);
                return "= " + r.value() + " " + (r.wasSet() ? 1 : 0) + " " + (check ? (r.hasNull() ? 1 : 0) : -1)
                        + "\n";
            }
            case "CSZ":
                failed[0] = "= 0\n";
                return "= " + t.columnSize(key) + "\n";
            case "GCD": {
                failed[0] = "= -1\n";
                long size = t.columnSize(key);
                long mxsize = "all".equals(f[4]) ? size : Long.parseLong(f[4]);
                int nrow = t.getNrow();
                long nbv = nrow == 0 ? 0 : size / nrow;
                int maxRows = nbv > 0 && mxsize < nbv * nrow ? (int) (mxsize / nbv) : Integer.MAX_VALUE;
                return showData(t, key, t.getColumnType(key), maxRows, f[2], f[3]);
            }
            case "PCD": {
                failed[0] = "=\n";
                int type = t.getColumnType(key);
                putData(t, key, type, Integer.parseInt(f[2]), list(f[3], ","));
                return "=\n";
            }
            case "GTH": {
                failed[0] = "=\n";
                FitsChan fc = t.getTableHeader();
                StringBuilder s =
                        new StringBuilder("= card ").append(fc.getCard()).append('\n');
                for (String card = fc.findFits("%f", true); card != null; card = fc.findFits("%f", true)) {
                    s.append('|').append(card).append('\n');
                }
                return s.toString();
            }
            case "PTH":
                failed[0] = "=\n";
                t.putTableHeader(cards(key));
                return "=\n";
            case "GA":
                failed[0] = "= '(null)'\n";
                return "= '" + t.getC(key) + "'\n";
            case "CS": {
                int mx = Integer.parseInt(f[2]);
                int[] shape = t.columnShape(key);
                StringBuilder s = new StringBuilder("= ").append(shape.length);
                for (int i = 0; i < mx; i++) {
                    s.append(' ').append(i < shape.length ? shape[i] : 1);
                }
                return s.append('\n').toString();
            }
            case "CP":
                table = (FitsTable) t.copy();
                return "=\n";
            case "RW": {
                AstObject obj = ChannelText.read(ChannelText.dump(t));
                if (obj instanceof FitsTable) {
                    table = (FitsTable) obj;
                    return "= FitsTable\n";
                }
                return "= another class\n";
            }
            case "D":
                return "=\n" + dump(t);
            default:
                throw new IllegalArgumentException("operation " + f[0] + " is not handled");
        }
    }

    /** The probe's {@code astMapPut1<X>} of the values {@code v}. */
    private static void put1(FitsTable t, String op, String key, String[] v) {
        switch (op) {
            case "P1I": {
                int[] a = new int[v.length];
                for (int i = 0; i < a.length; i++) {
                    a[i] = Integer.parseInt(v[i]);
                }
                t.mapPut1I(key, a, null);
                break;
            }
            case "P1D": {
                double[] a = new double[v.length];
                for (int i = 0; i < a.length; i++) {
                    a[i] = num(v[i]);
                }
                t.mapPut1D(key, a, null);
                break;
            }
            case "P1F": {
                float[] a = new float[v.length];
                for (int i = 0; i < a.length; i++) {
                    a[i] = (float) num(v[i]);
                }
                t.mapPut1F(key, a, null);
                break;
            }
            case "P1C":
                t.mapPut1C(key, v, null);
                break;
            case "P1S": {
                short[] a = new short[v.length];
                for (int i = 0; i < a.length; i++) {
                    a[i] = (short) Integer.parseInt(v[i]);
                }
                t.mapPut1S(key, a, null);
                break;
            }
            case "P1B": {
                int[] a = new int[v.length];
                for (int i = 0; i < a.length; i++) {
                    a[i] = Integer.parseInt(v[i]) & 0xff;
                }
                t.mapPut1B(key, a, null);
                break;
            }
            case "P1K": {
                long[] a = new long[v.length];
                for (int i = 0; i < a.length; i++) {
                    a[i] = Long.parseLong(v[i]);
                }
                t.mapPut1K(key, a, null);
                break;
            }
            default:
                throw new IllegalArgumentException("operation " + op + " is not handled");
        }
    }

    @Test
    void fitstablesMatchC() {
        List<String> failed = new ArrayList<>();
        int ncase = 0;
        for (JsonNode c : ProbeData.load("fitstable").get("CASES")) {
            ncase++;
            String name = c.get(0).asText();
            table = new FitsTable();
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
