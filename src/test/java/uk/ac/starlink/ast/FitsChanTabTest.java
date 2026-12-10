package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * Translation of Rust {@code tests/test_fitschan_tab.rs}: writing and reading FITS-WCS headers
 * that use the {@code -TAB} algorithm, ported there from {@code testtabspectrum}, {@code checktab}
 * and {@code checktab2} in C's {@code ast_tester/testfitschan.c}.
 *
 * <p>C's {@code astCopy} of the FitsChan is {@link AstObject#copy}, and the table source is a
 * lambda rather than a callback reading globals. The C error numbers are kept in the assertion
 * messages.
 */
class FitsChanTabTest {

    private static final double BAD = AstObject.AST__BAD;

    /** A FitsChan with the given attributes and {@code NAXIS} cards. */
    private static FitsChan fitschan(String encoding, int tabOk, int... naxis) {
        FitsChan fc = new FitsChan();
        fc.setEncoding(encoding);
        fc.set("TabOK=" + tabOk);
        fc.putFits("NAXIS   = " + naxis.length, false);
        for (int i = 0; i < naxis.length; i++) {
            fc.putFits("NAXIS" + (i + 1) + "  = " + naxis[i], false);
        }
        return fc;
    }

    /** The value of the string keyword {@code name}, searching from the first card. */
    private static String fitsS(FitsChan fc, String name) {
        fc.setCard(1);
        return fc.getFitsS(name);
    }

    /** The FitsTable stored under {@code name} in {@code tables}. */
    private static FitsTable table(KeyMap tables, String name) {
        AstObject obj = tables.mapGet0A(name);
        assertInstanceOf(FitsTable.class, obj, "no FitsTable stored under " + name);
        return (FitsTable) obj;
    }

    /** The doubles in the first row of {@code column}. */
    private static double[] column(FitsTable t, String column) {
        return t.getColumnDataD(column, BAD);
    }

    /** The FrameSet read from {@code fc}, from its first card, or null. */
    private static FrameSet readFrameSet(FitsChan fc) {
        fc.setCard(1);
        AstObject obj = fc.read();
        if (obj == null) {
            return null;
        }
        assertInstanceOf(FrameSet.class, obj, "read an object that is not a FrameSet");
        return (FrameSet) obj;
    }

    /** The checks C's {@code checkft} makes on the {@code y = 1/x^2} table with its index. */
    private static void checkFt(double[] coords, double[] index) {
        int n = coords.length;
        assertEquals(1.0, index[0], "2001");
        assertEquals(1.0, coords[0], "2002");
        assertEquals(1.0e2, index[n - 1], "2003");
        assertEquals(1.0e-4, coords[n - 1], "2004");
        assertTrue(Math.abs(coords[n / 2 - 1] - Math.pow(index[n / 2 - 1], -2.0)) <= 1e-20, "2005");
    }

    /**
     * The checks {@code checktab} makes on a table of the {@code y = 1/x^2} MathMap: two
     * 197-element columns, coordinates and index.
     */
    private static void checkMathMapTable(KeyMap tables, int base) {
        assertEquals(1, tables.mapSize(), String.valueOf(base + 2));
        assertEquals("WCS-TAB", tables.mapKey(0), String.valueOf(base + 3));
        FitsTable t = table(tables, "WCS-TAB");
        assertEquals(2, t.getNcolumn(), String.valueOf(base + 6));
        assertEquals(1, t.getNrow(), String.valueOf(base + 7));
        assertEquals(197, t.getColumnLength("coords1"), String.valueOf(base + 8));
        assertEquals(197, t.getColumnLength("index1"), String.valueOf(base + 9));
        assertEquals(8 * 197, t.columnSize("COORDS1"), String.valueOf(base + 10));
        assertEquals(8 * 197, t.columnSize("INDEX1"), String.valueOf(base + 12));
        double[] coords = column(t, "Coords1");
        double[] index = column(t, "inDex1");
        assertEquals(197, coords.length, String.valueOf(base + 11));
        assertEquals(197, index.length, String.valueOf(base + 13));
        checkFt(coords, index);
    }

    /**
     * The Mapping from the base Frame of {@code fs} to the base Frame of {@code fs2} through their
     * current Frames, applied to {@code x}.
     */
    private static double[] roundTrip(FrameSet fs, FrameSet fs2, double[] x) {
        Mapping fwd = fs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
        Mapping inv = fs2.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
        return inv.tran1(x.length, fwd.tran1(x.length, x, true), false);
    }

    /** {@code y = 1/x^2} with its inverse. */
    private static MathMap inverseSquare() {
        return new MathMap(1, 1, new String[] {"y=1/(x*x)"}, new String[] {"x=1/sqrt(y)"});
    }

    /** A one-axis Frame with Domain {@code domain}. */
    private static Frame frame1(String domain) {
        Frame f = new Frame(1);
        f.setDomain(domain);
        return f;
    }

    /** A one-axis Frame with Domain {@code domain} and the Unit V. */
    private static Frame voltage(String domain) {
        Frame f = frame1(domain);
        f.setUnit(1, "V");
        return f;
    }

    /**
     * {@code testtabspectrum}: a LutMap spectral axis is written as {@code WAVE-TAB}, with its
     * look-up table stored unchanged as the only column of {@code WCS-TAB}.
     */
    @Test
    void tabSpectrum() {
        double[] lut = {0.0, 0.5, 1.5, 3.0, 5.0};
        SpecFrame wave = new SpecFrame();
        wave.set("System=WAVE");
        wave.setUnit(1, "nm");
        FrameSet fs = new FrameSet(frame1("PIXELS"));
        fs.addFrame(FrameSet.AST__BASE, new LutMap(lut, 1.0, 1.0), wave);

        FitsChan fc = new FitsChan();
        fc.setEncoding("FITS-WCS");
        fc.set("CDMatrix=1");
        fc.set("TabOK=1");
        assertEquals(1, fc.write(fs), "12430");

        assertEquals("WAVE-TAB", fitsS(fc, "CTYPE1"), "12431");
        // PS1_0 names the binary table extension, PS1_1 the column holding the coordinate array.
        assertEquals("WCS-TAB", fitsS(fc, "PS1_0"), "12432");
        assertEquals("COORDS1", fitsS(fc, "PS1_1"), "12433");

        // The table travels alongside the header rather than in it.
        KeyMap tables = fc.getTables();
        assertNotNull(tables, "12434");
        FitsTable t = table(tables, "WCS-TAB");
        FitsChan header = t.getTableHeader();
        assertEquals("(1,5)", fitsS(header, "TDIM1"), "12435");
        assertEquals(1, t.getNrow(), "12436");
        assertEquals(1, t.getNcolumn(), "12436");
        String name = t.columnName(1);
        assertEquals("COORDS1", name, "12437");
        assertArrayEquals(new int[] {1, 5}, t.columnShape(name), "12438");
        assertEquals(5 * 8, t.columnSize(name), "12439");
        // The column carries the units of the SpecFrame the axis came from.
        assertEquals("nm", fitsS(header, "TUNIT1"), "12440");
        // Table cells are addressed as "column(row)".
        assertArrayEquals(lut, t.mapGet1D(name + "(1)"), "12441, 12442");
    }

    /**
     * {@code checktab}, all but its {@code sparse.ast} section, which is {@link #checkTabSparse}:
     * a MathMap axis written with an index column, a LutMap axis without one, the FrameSets read
     * back from them with the tables in the FitsChan and from a table source, the errors a read
     * without the tables raises, a non-celestial axis, and an axis whose index is not the unit
     * index.
     */
    @Test
    void checkTab() {
        SpecFrame sf = new SpecFrame();
        sf.set("System=FREQ");
        sf.setUnit(1, "MHz");
        FrameSet fs = new FrameSet(frame1("GRID"));
        fs.addFrame(FrameSet.AST__BASE, inverseSquare(), (Frame) sf.copy());

        // Without TabOK the axis cannot be written, and no table is made.
        FitsChan fc = fitschan("FITS-WCS", 0, 100);
        assertEquals(0, fc.write(fs.copy()), "1000");
        assertNull(fc.getTables(), "1001");

        fc.set("TabOK=1");
        assertEquals(1, fc.write(fs.copy()), "1002");
        KeyMap first = fc.getTables();
        assertNotNull(first, "1003");
        checkMathMapTable(first, 1003);

        // Replace the MathMap with a LutMap giving wavelengths, shifted by 50 pixels, and make the
        // current Frame a frequency again. The SpecFrame is the one used above, which remembers
        // MHz as the unit last used for frequency, so the table holds MHz.
        double[] lut = new double[100];
        for (int i = 1; i <= 100; i++) {
            lut[i - 1] = 1.0 / (i * i);
        }
        sf.set("System=WAVE");
        sf.setUnit(1, "m");
        fs.removeFrame(FrameSet.AST__CURRENT);
        fs.addFrame(FrameSet.AST__BASE, new LutMap(lut, -49.0, 1.0), sf);
        fs.set("System=FREQ");
        fs.remapFrame(FrameSet.AST__BASE, new ShiftMap(new double[] {50.0}));

        // Remove the table and the header from the first write.
        fc.removeTables("WCS-TAB");
        fc.purgeWCS();
        assertEquals(1, fc.write(fs.copy()), "1013");
        KeyMap tables = fc.getTables();
        assertNotNull(tables, "1014");
        assertEquals(1, tables.mapSize(), "1016");
        assertEquals("WCS-TAB", tables.mapKey(0), "1017");
        FitsTable t = table(tables, "WCS-TAB");
        assertEquals(1, t.getNcolumn(), "1020");
        assertEquals(1, t.getNrow(), "1021");
        assertEquals(100, t.getColumnLength("coords1"), "1022");
        assertEquals(8 * 100, t.columnSize("COORDS1"), "1024");
        double[] coords = column(t, "Coords1");
        assertEquals(100, coords.length, "1025");
        assertTrue(Math.abs(coords[0] - 299.792458) <= 1.0e-5, "3002");
        assertTrue(Math.abs(coords[99] - 2997924.58) <= 1.0e-1, "3004");

        // Read back with the tables in the FitsChan; the copy is taken without them.
        fc.removeTables(" ");
        FitsChan fc2 = (FitsChan) fc.copy();
        fc.putTables(tables);
        FrameSet fs2 = readFrameSet(fc);
        assertNotNull(fs2, "1028");
        assertTrue(fs.getFrame(FrameSet.AST__CURRENT).astEqual(fs2.getFrame(FrameSet.AST__CURRENT)), "1029");
        double[] x = {1.0, 50.0, 100.0};
        double[] y = roundTrip(fs, fs2, x);
        for (int i = 0; i < x.length; i++) {
            assertTrue(Math.abs(y[i] - x[i]) <= 1.0e-4, "1030: " + y[i] + " != " + x[i]);
        }

        // Without the tables the read fails, with AST__NOTAB if TabOK is set and AST__BDFTS if it
        // is not, and consumes no cards.
        assertTrue(Integer.parseInt(fc2.getC("TabOK")) > 0, "1031");
        int ncard = fc2.getNcard();
        fc2.setCard(1);
        AstException e = assertThrows(AstException.class, fc2::read, "1032");
        assertEquals(AstException.AST__NOTAB, e.getStatus(), "1032");
        fc2.set("TabOK=0");
        fc2.setCard(1);
        e = assertThrows(AstException.class, fc2::read, "1032");
        assertEquals(AstException.AST__BDFTS, e.getStatus(), "1032");
        fc2.set("TabOK=1");
        assertEquals(ncard, fc2.getNcard(), "1034");

        // A table source supplies the table when the header asks for it.
        FitsTable sourceTable = table(tables, "WCS-TAB");
        fc2.setTableSource((extnam, extver, extlevel) -> {
            assertEquals("WCS-TAB", extnam, "1035");
            assertEquals(1, extver, "1065");
            assertEquals(1, extlevel, "1066");
            return sourceTable;
        });
        fs2 = readFrameSet(fc2);
        assertNotNull(fs2, "1035");
        assertTrue(fs.getFrame(FrameSet.AST__CURRENT).astEqual(fs2.getFrame(FrameSet.AST__CURRENT)), "1036");
        y = roundTrip(fs, fs2, x);
        for (int i = 0; i < x.length; i++) {
            assertTrue(Math.abs(y[i] - x[i]) <= 1.0e-4, "1037: " + y[i] + " != " + x[i]);
        }

        // A Frame with no special class is written as a -TAB axis named after its Domain.
        FrameSet fsv = new FrameSet(frame1("GRID"));
        fsv.addFrame(FrameSet.AST__BASE, inverseSquare(), voltage("voltage"));
        fc.emptyFits();
        fc.putFits("NAXIS   = 1", false);
        fc.putFits("NAXIS1  = 100", false);
        assertEquals(1, fc.write(fsv.copy()), "1043");
        assertEquals("VOLT-TAB", fitsS(fc, "CTYPE1"), "1059");
        KeyMap vtables = fc.getTables();
        assertNotNull(vtables, "1044");
        checkMathMapTable(vtables, 1044);

        FrameSet fs2v = readFrameSet(fc);
        assertNotNull(fs2v, "1058");
        fsv.invert();
        fs2v.invert();
        FrameSet fs3v = fs2v.convert(fsv, "");
        assertNotNull(fs3v, "1061");
        assertEquals("VOLTAGE", fsv.getFrame(FrameSet.AST__BASE).getDomain(), "1062");
        assertEquals("VOLTAGE", fs2v.getFrame(FrameSet.AST__BASE).getDomain(), "1063");
        x = new double[] {1.0, 10.0, 100.0};
        y = fs3v.tran1(x.length, x, true);
        for (int i = 0; i < x.length; i++) {
            assertTrue(Math.abs(y[i] - x[i]) <= 1.0e-2, "1064: " + y[i] + " != " + x[i]);
        }

        // A non-linear Mapping in front of the LutMap makes an index that is not the unit index,
        // so the table has an INDEX column.
        double[] nilut = new double[20];
        for (int i = 0; i < 20; i++) {
            nilut[i] = 100.0 + i * 5.0;
        }
        CmpMap nicm = new CmpMap(
                new MathMap(1, 1, new String[] {"y=x*x"}, new String[] {"x=sqrt(y)"}),
                new LutMap(nilut, 1.0, 1.0),
                true);
        FrameSet nifs = new FrameSet(frame1("GRID"));
        nifs.addFrame(FrameSet.AST__BASE, nicm, voltage("VOLTAGE"));
        FitsChan nifc = fitschan("FITS-WCS", 1, 20);
        assertEquals(1, nifc.write(nifs), "1067");
        KeyMap nitables = nifc.getTables();
        assertNotNull(nitables, "1068");
        assertTrue(table(nitables, "WCS-TAB").getNcolumn() >= 2, "1068");
        // Reading back uses the index column of the table stored in the FitsChan.
        assertNotNull(readFrameSet(nifc), "1069");
    }

    /**
     * {@code checktab}'s {@code sparse.ast} section: a FrameSet with {@code -TAB} celestial and DSB
     * spectral axes is written and read back, and the two must convert through their {@code
     * SKY-DSBSPECTRUM} Frames and transform alike.
     */
    @Test
    void checkTabSparse() {
        AstObject obj = ChannelText.read(Fixtures.read("programs/testfitschan/sparse.ast"));
        assertInstanceOf(FrameSet.class, obj, "1038: sparse.ast is not a FrameSet");
        FrameSet fssp = (FrameSet) obj;
        FitsChan fcsp = fitschan("FITS-WCS", 1, 2000, 1);
        assertEquals(1, fcsp.write(fssp.copy()), "1038");
        FrameSet fs2sp = readFrameSet(fcsp);
        assertNotNull(fs2sp, "1038");

        fssp.invert();
        fs2sp.invert();
        assertNotNull(fssp.convert(fs2sp, "SKY-DSBSPECTRUM"), "1039");
        assertEquals("SKY-DSBSPECTRUM", fssp.getFrame(FrameSet.AST__BASE).getDomain(), "1040");
        assertEquals("SKY-DSBSPECTRUM", fs2sp.getFrame(FrameSet.AST__BASE).getDomain(), "1041");
        fssp.invert();
        fs2sp.invert();

        for (double[] x : new double[][] {{1.0, 1.0, 1.0}, {10.0, 1.0, 1000.0}}) {
            double[][] in = {{x[0]}, {x[1]}, {x[2]}};
            double[][] y = fssp.tranP(1, 3, in, true, fssp.getNout());
            double[][] y2 = fs2sp.tranP(1, 3, in, true, fs2sp.getNout());
            for (int i = 0; i < y.length; i++) {
                assertTrue(Math.abs(y[i][0] - y2[i][0]) <= 1.0e-8, "1042: " + y[i][0] + " != " + y2[i][0]);
            }
        }
    }

    /** {@code checktab2}: a celestial axis pair with a SkyRef is written as -TAB and read back with the same SkyRef. */
    @Test
    void checkTab2() {
        SkyFrame sf = new SkyFrame();
        sf.setSkyRef(1, 0.0001);
        sf.setSkyRef(2, 0.0001);
        MathMap mm = new MathMap(1, 1, new String[] {"y=(x+50)**(-2)"}, new String[] {"x=-50+1/sqrt(y)"});
        CmpMap mmm = new CmpMap(mm, (Mapping) mm.copy(), false);
        Frame grid = new Frame(2);
        grid.setDomain("GRID");
        FrameSet fs = new FrameSet(grid);
        fs.addFrame(FrameSet.AST__BASE, mmm, sf);

        FitsChan fc = fitschan("FITS-WCS", 1, 100, 100);
        assertEquals(1, fc.write(fs), "2000");
        FrameSet fs2 = readFrameSet(fc);
        assertNotNull(fs2, "2001");
        Frame current = fs2.getFrame(FrameSet.AST__CURRENT);
        assertInstanceOf(SkyFrame.class, current, "2001: the current Frame is a SkyFrame");
        SkyFrame sky = (SkyFrame) current;
        assertTrue(Math.abs(sky.getSkyRef(1) - 0.0001) <= 1.0e-7, "2001");
        assertTrue(Math.abs(sky.getSkyRef(2) - 0.0001) <= 1.0e-7, "2001");
    }

    /**
     * With Strict set, a {@code -TAB} header holding a value the read cannot convert fails as the
     * cards are swept, before the FrameSet is made, so the table source is never asked for a table
     * and no table is kept.
     */
    // C: FitsToStore sweeps the cards in WcsFcRead and frees the store on the strict badval
    // error, so FsetFromStore, which fetches the tables, does nothing.
    @Test
    void strictSweepErrorAsksNoTableSource() {
        SpecFrame sf = new SpecFrame();
        sf.set("System=FREQ");
        sf.setUnit(1, "MHz");
        FrameSet fs = new FrameSet(frame1("GRID"));
        fs.addFrame(FrameSet.AST__BASE, inverseSquare(), sf);
        FitsChan written = fitschan("FITS-WCS", 1, 100);
        assertEquals(1, written.write(fs));
        FitsTable sourceTable = table(written.getTables(), "WCS-TAB");
        List<String> header = new ArrayList<>();
        written.setCard(1);
        String card;
        while ((card = written.findFits("%f", true)) != null) {
            header.add(card);
        }
        assertTrue(String.join("\n", header).contains("-TAB"));

        FitsChan fc = new FitsChan();
        fc.set("TabOK=1");
        fc.setWarnings("badval");
        fc.setStrict(true);
        for (String line : header) {
            fc.putFits(line.startsWith("CRVAL1  =") ? "CRVAL1  = 'abc'" : line, false);
        }
        AtomicInteger calls = new AtomicInteger();
        fc.setTableSource((extnam, extver, extlevel) -> {
            calls.incrementAndGet();
            return sourceTable;
        });
        fc.setCard(1);
        AstException e = assertThrows(AstException.class, fc::read, "a strict badval");
        assertEquals(AstException.AST__BADIN, e.getStatus());
        assertEquals(0, calls.get());
        assertNull(fc.getTables());
    }
}
