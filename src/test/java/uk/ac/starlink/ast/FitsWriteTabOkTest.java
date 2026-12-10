package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * The TabOK and ForceTab attributes decide whether {@link FitsChan#write} describes an axis that is
 * not linear, or a linear axis, with the {@code -TAB} algorithm. Each case writes a one-axis
 * FrameSet as {@code probes/fitschan_tabok_probe.c} does, and the transcript (the value the write
 * returns, the status, the cards, and the name, rows, columns and header cards of each table) is
 * compared with the probe's output from the pinned C library.
 */
class FitsWriteTabOkTest {

    private static final Map<String, String> PROBE = ProbeOutput.load("fitschan_tabok_probe");

    /** The world axis {@code c0 + c1 p + c2 p^2} of the pixel axis {@code p}, with an iterative inverse. */
    private static PolyMap quadratic(double c0, double c1, double c2) {
        PolyMap pm = new PolyMap(1, 1, 3, new double[] {c0, 1, 0, c1, 1, 1, c2, 1, 2}, 0, new double[0]);
        pm.set("IterInverse=1");
        return pm;
    }

    /** The probe's {@code run}: the transcript of writing {@code map} to a Frame of Domain {@code domain}. */
    private static String run(Mapping map, String domain, String attrs) {
        Frame pixel = new Frame(1);
        pixel.setDomain("GRID");
        Frame wcs = new Frame(1);
        if (!"-".equals(domain)) {
            wcs.setDomain(domain);
        }
        FrameSet fs = new FrameSet(pixel);
        fs.addFrame(FrameSet.AST__BASE, map, wcs);
        FitsChan fc = new FitsChan();
        fc.setEncoding("FITS-WCS");
        fc.putFits("NAXIS   = 1", false);
        fc.putFits("NAXIS1  = 100", false);
        if (!"-".equals(attrs)) {
            fc.set(attrs);
        }
        StringBuilder out = new StringBuilder();
        int written = 0;
        int status = 0;
        try {
            written = fc.write(fs);
        } catch (AstException e) {
            status = e.getStatus();
        }
        out.append("written ")
                .append(written)
                .append("\nstatus ")
                .append(status)
                .append('\n');
        appendCards(out, "card ", fc);
        KeyMap tables = fc.getTables();
        if (tables == null) {
            out.append("no tables\n");
            return out.toString();
        }
        for (int i = 0; i < tables.mapSize(); i++) {
            String key = tables.mapKey(i);
            out.append("table ").append(key).append('\n');
            AstObject obj = tables.mapGet0A(key);
            if (obj instanceof FitsTable) {
                FitsTable table = (FitsTable) obj;
                out.append("nrow ").append(table.getNrow()).append('\n');
                for (int icol = 1; icol <= table.getNcolumn(); icol++) {
                    out.append("column ").append(table.columnName(icol)).append('\n');
                }
                appendCards(out, "tcard ", table.getTableHeader());
            } else {
                throw new AssertionError("the table " + key + " is not a FitsTable: " + obj);
            }
        }
        return out.toString();
    }

    private static void appendCards(StringBuilder out, String prefix, FitsChan fc) {
        fc.setCard(1);
        String card;
        while ((card = fc.findFits("%f", true)) != null) {
            out.append(prefix).append(card).append('\n');
        }
    }

    private static void check(String name, Mapping map, String domain, String attrs) {
        String want = PROBE.get(name);
        assertNotNull(want, "no probe case " + name);
        assertEquals(want, ProbeOutput.trimLines(run(map, domain, attrs)), name);
    }

    @Test
    void aSlightlyNonLinearAxisIsDescribedAsLinear() {
        // LogAxis finds the logarithm of this quadratic not linear, and MakeIntWorld accepts the
        // linear description.
        check("quadratic 10 1 1e-06 -", quadratic(10, 1, 1e-6), "WORLD", "-");
    }

    @Test
    void aNonLinearAxisThatIsNotLogarithmic() {
        // LogAxis finds the logarithm of this quadratic not linear, and the axis described as linear
        // is too far from linear for MakeIntWorld; with TabOK set, -TAB comes after LogAxis.
        check("quadratic 10 1 0.01 -", quadratic(10, 1, 0.01), "WORLD", "-");
        check("quadratic 10 1 0.01 TabOK=1", quadratic(10, 1, 0.01), "WORLD", "TabOK=1");
    }

    @Test
    void aNonLinearAxisWithZeroCrval() {
        // LogAxis returns at once for a zero CRVAL; IsMapTab1D samples the axis into a FitsTable.
        check("quadratic -25 0 0.01 -", quadratic(-25, 0, 0.01), "WORLD", "-");
        check("quadratic -25 0 0.01 TabOK=1", quadratic(-25, 0, 0.01), "WORLD", "TabOK=1");
    }

    @Test
    void forceTabDescribesALinearAxisWithTab() {
        check("shift WORLD TabOK=1,ForceTab=1", new ShiftMap(new double[] {5}), "WORLD", "TabOK=1,ForceTab=1");
        check("shift - TabOK=1,ForceTab=1", new ShiftMap(new double[] {5}), "-", "TabOK=1,ForceTab=1");
        check("shift - ForceTab=1", new ShiftMap(new double[] {5}), "-", "ForceTab=1");
    }
}
