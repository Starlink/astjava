package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * Corrupt dumps must give the C library's error: a translation of C {@code
 * ast_tester/testcorruptinput.c}'s {@code test_frames}, {@code test_long_lines} and {@code
 * test_split}, and of the tests of Rust {@code tests/test_corruptinput.rs} that read native dumps
 * or split Mappings.
 *
 * <p>Divergences from the C and the Rust:
 *
 * <ul>
 *   <li>Every dump {@code testcorruptinput.c} reads is replayed, with C's messages, by {@link
 *       HardeningOracleTest}; {@code test_frames} is translated here for its formatting check,
 *       with the messages checked too ({@link CHardening}).
 *   <li>Rust's {@code valid_permutations} and {@code spline_values} are the checks of {@code
 *       testframeperm.c} and {@code testloaderhardening.c} that {@link FramePermTest} and {@link
 *       LoaderHardeningTest} translate.
 *   <li>The STC-X documents of C's {@code test_documents} are the XML corpus's {@code
 *       ivoa/corruptinput-stc.xml} and its three {@code rejected/stc-long-*.xml} variants, as
 *       Rust's {@code stc_*} tests read them, and each expected message is the one the corpus's
 *       {@code .error} file gives.
 * </ul>
 */
class CorruptInputTest {

    private static final String FRAME1 = " Begin Frame\n Naxes = 1\n Ax1 =\n Begin Axis\n End Axis\n End Frame\n";

    /** Checks that {@code e} has {@code status} and C's whole ordered list of {@code messages}. */
    private static void assertC(AstException e, int status, String... messages) {
        assertEquals(status, e.getStatus(), e.getMsgText());
        assertEquals(String.join("\n", messages), e.getMsgText());
    }

    private static AstException readError(String text) {
        return assertThrows(AstException.class, () -> ChannelText.read(text));
    }

    /**
     * C's {@code test_frames}: a Frame of a class with a fixed number of axes read with another
     * number, or a SpecFluxFrame of two plain Frames, is refused; a SkyFrame read without its axes
     * still has sky axes, so formats a longitude with colons.
     */
    @Test
    void framesWithTheWrongAxesOrComponents() {
        String t = "testcorruptinput";
        int ldErr = AstException.AST__LDERR;
        CHardening.assertRejected(t, 87, " Begin SkyFrame\n Naxes = 1\n IsA Frame\n End SkyFrame\n", ldErr);
        CHardening.assertRejected(t, 88, " Begin SkyFrame\n Naxes = -2\n IsA Frame\n End SkyFrame\n", ldErr);
        CHardening.assertRejected(t, 89, " Begin SkyFrame\n Naxes = 3\n IsA Frame\n End SkyFrame\n", ldErr);
        CHardening.assertRejected(t, 90, " Begin SpecFrame\n Naxes = 2\n IsA Frame\n End SpecFrame\n", ldErr);
        CHardening.assertRejected(t, 91, " Begin TimeFrame\n Naxes = 0\n IsA Frame\n End TimeFrame\n", ldErr);
        CHardening.assertRejected(t, 92, " Begin FluxFrame\n Naxes = 2\n IsA Frame\n End FluxFrame\n", ldErr);
        CHardening.assertRejected(
                t,
                93,
                " Begin SpecFluxFrame\n IsA Frame\n FrameA =\n" + FRAME1 + " FrameB =\n" + FRAME1
                        + " IsA CmpFrame\n End SpecFluxFrame\n",
                ldErr);
        Frame sky = (Frame) CHardening.assertAccepted(
                t, 94, " Begin SkyFrame\n Naxes = 2\n IsA Frame\n End SkyFrame\n", "SkyFrame");
        String text = sky.format(1, 1.0);
        assertTrue(text.indexOf(':') >= 0, text);
    }

    /** The two messages C's {@code astInitMapping} gives for {@code n} inputs, more than it allows. */
    private static void assertTooManyInputs(Runnable make, String cls, int n) {
        assertC(
                assertThrows(AstException.class, make::run),
                AstException.AST__BADNI,
                "astInitMapping(" + cls + "): Bad number of input coordinates (" + n + ").",
                "This number should not exceed 65536.");
    }

    /**
     * C's {@code test_axis_limit}: a Mapping cannot have more than {@code AST__MXAXES} (65536)
     * inputs or outputs, nor a Frame more axes, whether made or read; two Frames each within the
     * limit cannot make a CmpFrame beyond it. With Rust {@code axis_limit}'s messages, and its
     * further constructors.
     */
    @Test
    void axisLimit() {
        assertEquals(65536, Mapping.MXAXES);
        assertEquals(65536, new UnitMap(Mapping.MXAXES).getNin());
        assertTooManyInputs(() -> new UnitMap(Mapping.MXAXES + 1), "UnitMap", 65537);
        assertTooManyInputs(() -> new UnitMap(Integer.MAX_VALUE), "UnitMap", Integer.MAX_VALUE);
        int n = Mapping.MXAXES + 1;
        assertTooManyInputs(() -> new ShiftMap(new double[n]), "ShiftMap", n);
        assertTooManyInputs(() -> new ZoomMap(n, 2.0), "ZoomMap", n);
        double[] zeros = new double[n];
        double[] ones = new double[n];
        Arrays.fill(ones, 1.0);
        assertTooManyInputs(() -> new WinMap(n, zeros, ones, zeros, ones), "WinMap", n);
        assertTooManyInputs(() -> new UnitNormMap(n, zeros), "UnitNormMap", n);
        int[] perm = new int[n];
        for (int i = 0; i < n; i++) {
            perm[i] = i + 1;
        }
        assertTooManyInputs(() -> new PermMap(n, perm, 0, null, null), "PermMap", n);
        assertC(
                assertThrows(AstException.class, () -> new PermMap(0, null, n, perm, null)),
                AstException.AST__BADNO,
                "astInitMapping(PermMap): Bad number of output coordinates (65537).",
                "This number should not exceed 65536.");
        assertTooManyInputs(
                () -> new CmpMap(new UnitMap(Mapping.MXAXES), new UnitMap(Mapping.MXAXES / 2), false),
                "CmpMap",
                Mapping.MXAXES + Mapping.MXAXES / 2);

        assertC(
                assertThrows(AstException.class, () -> new Frame(Mapping.MXAXES + 1)),
                AstException.AST__NAXIN,
                "astInitFrame(Frame): Number of axes (65537) is invalid - this number should not exceed 65536.");
        assertC(
                assertThrows(AstException.class, () -> new Frame(Integer.MAX_VALUE)),
                AstException.AST__NAXIN,
                "astInitFrame(Frame): Number of axes (2147483647) is invalid - this number should not exceed 65536.");

        // Two Frames that are each within the limit cannot be combined into a CmpFrame that is
        // beyond it.
        Frame big = new Frame(Mapping.MXAXES);
        Frame half = new Frame(Mapping.MXAXES / 2);
        assertEquals(Mapping.MXAXES, new CmpFrame(half, half).getNaxes());
        assertC(
                assertThrows(AstException.class, () -> new CmpFrame(big, half)),
                AstException.AST__NAXIN,
                "astInitCmpFrame(CmpFrame): Number of axes (98304) is invalid - this number should not exceed 65536.");

        // Loaders do the same.
        String t = "testcorruptinput";
        CHardening.assertAccepted(t, 8, " Begin UnitMap\n Nin = 65536\n IsA Mapping\n End UnitMap\n", "UnitMap");
        CHardening.assertRejected(
                t, 9, " Begin UnitMap\n Nin = 65537\n IsA Mapping\n End UnitMap\n", AstException.AST__BADNI);
        CHardening.assertRejected(
                t,
                10,
                " Begin PermMap\n Nin = 1\n Nout = 65537\n IsA Mapping\n End PermMap\n",
                AstException.AST__BADNO);
        CHardening.assertRejected(
                t, 11, " Begin ShiftMap\n Nin = 2147483647\n IsA Mapping\n End ShiftMap\n", AstException.AST__BADNI);
        CHardening.assertRejected(t, 12, " Begin Frame\n Naxes = 65537\n End Frame\n", AstException.AST__NAXIN);
        CHardening.assertRejected(t, 13, " Begin Frame\n Naxes = 2147483647\n End Frame\n", AstException.AST__NAXIN);
        CHardening.assertRejected(
                t, 14, " Begin TimeFrame\n Naxes = 2147483647\n IsA Frame\n End TimeFrame\n", AstException.AST__NAXIN);
    }

    /**
     * Rust {@code long_table_column_name}: the name of a Table column is put in the key of each of
     * its cells, and a name of more than a hundred characters is refused when a dump is read.
     */
    @Test
    void longTableColumnName() {
        Table table = new Table();
        table.addColumn("COLNAME", KeyMap.AST__INTTYPE, new int[0], " ");
        table.mapPut0I("COLNAME(1)", 1, null);
        table.mapPut0I("COLNAME(3)", 3, null);
        String dump = ChannelText.toCString(table);
        assertTrue(dump.contains("COLNAME"));
        StringBuilder longName = new StringBuilder();
        for (int i = 0; i < 150; i++) {
            longName.append('N');
        }
        assertC(
                readError(dump.replace("COLNAME", longName)),
                AstException.AST__LDERR,
                "astLoad(Table): The name of column 1 read for a Table is too long (it must have no more than 100 "
                        + "characters).",
                "Error while reading a Table from a Channel.");
    }

    /**
     * A Table column read with a shape {@code addColumn} could not have made, or with a stored
     * length its shape does not give, is refused; C's {@code GetColumnLength} would multiply the
     * lengths in an {@code int}, which overflows, and would use a stored length as it is.
     */
    @Test
    void tableColumnShapesAreCheckedWhenRead() {
        Table table = new Table();
        table.addColumn("COLNAME", KeyMap.AST__INTTYPE, new int[] {2, 3}, " ");
        table.addColumn("SCALAR", KeyMap.AST__INTTYPE, new int[0], " ");
        table.getColumnLength("COLNAME");
        String dump = ChannelText.toCString(table);
        assertTrue(dump.contains(" Val1 = 6\n") && dump.contains(" V3_1 = 2\n V3_2 = 3\n"), dump);
        // The dump as written, with a scalar column that has no shape or length, is read.
        Table read = (Table) ChannelText.read(dump);
        assertEquals(6, read.getColumnLength("COLNAME"));
        assertEquals(1, read.getColumnLength("SCALAR"));
        assertC(
                readError(dump.replace(" V3_1 = 2\n", " V3_1 = 0\n")),
                AstException.AST__LDERR,
                "astLoad(Table): Column 1 read for a Table has an axis of length 0.",
                "Error while reading a Table from a Channel.");
        assertC(
                readError(dump.replace(" Val1 = 6\n", " Val1 = 0\n")
                        .replace(" V3_1 = 2\n V3_2 = 3\n", " V3_1 = 65536\n V3_2 = 65536\n")),
                AstException.AST__LDERR,
                "astLoad(Table): Column 1 read for a Table has more elements than a column can hold.",
                "Error while reading a Table from a Channel.");
        assertC(
                readError(dump.replace(" Val1 = 6\n", " Val1 = 7\n")),
                AstException.AST__LDERR,
                "astLoad(Table): Column 1 read for a Table has a length (7) that its shape does not give (6).",
                "Error while reading a Table from a Channel.");
    }

    /**
     * A CmpFrame read whose components are each within the limit, but whose axes together are
     * beyond it, is refused, as C's {@code astLoadCmpFrame} refuses it (cmpframe.c, the test of
     * {@code naxes > AST__MXAXES} after the components are read). The messages are those C at
     * {@code 51123135} gives when its own dump of this CmpFrame is read with the first {@code
     * Naxes = 32768} changed in the same way.
     */
    @Test
    void aCmpFrameReadBeyondTheAxisLimitIsRefused() {
        String dump = ChannelText.toCString(new CmpFrame(new Frame(Mapping.MXAXES / 2), new Frame(Mapping.MXAXES / 2)));
        String big = dump.replaceFirst("Naxes = 32768", "Naxes = 65536");
        AstException e = readError(big);
        assertC(
                e,
                AstException.AST__NAXIN,
                "astLoadCmpFrame(CmpFrame): Number of axes (98304) read from the dump is invalid - this number should"
                        + " not exceed 65536.",
                "Error while reading a CmpFrame from a Channel.");
    }

    /** Rust {@code invalid_permutations}: a permutation that is not one gives C's two messages, naming the class. */
    @Test
    void invalidPermutations() {
        Frame frame = new Frame(3);
        for (int[] perm : new int[][] {{1, 1, 2}, {0, 1, 2}, {1, 2, 4}}) {
            assertC(
                    assertThrows(AstException.class, () -> frame.permAxes(perm)),
                    AstException.AST__PRMIN,
                    "astPermAxes(Frame): Invalid axis permutation array.",
                    "Each axis index should lie in the range 1 to 3 and should occur only once.");
        }
        CmpFrame cmp = new CmpFrame(new Frame(1), new Frame(1));
        assertC(
                assertThrows(AstException.class, () -> cmp.permAxes(new int[] {1, 1})),
                AstException.AST__PRMIN,
                "astPermAxes(CmpFrame): Invalid axis permutation array.",
                "Each axis index should lie in the range 1 to 2 and should occur only once.");
        SkyFrame sky = new SkyFrame();
        assertC(
                assertThrows(AstException.class, () -> sky.permAxes(new int[] {1, 1})),
                AstException.AST__PRMIN,
                "astPermAxes(SkyFrame): Invalid axis permutation array.",
                "Each axis index should lie in the range 1 to 2 and should occur only once.");
    }

    /**
     * Rust {@code a_dump_line_ends_at_a_nul}: a line of a dump ends at a NUL, as a C string does,
     * so an item whose name is all NULs is a blank line, and the Object after it is not that
     * item's value; C then finds no first Mapping, which it reports before the missing End.
     */
    @Test
    void aDumpLineEndsAtANul() {
        Mapping map = (Mapping)
                ChannelText.read(" Begin ZoomMap\n Nin = 2\0 = 3\n IsA Mapping\n Zoom = 4\0é\n End ZoomMap\n");
        assertEquals(2, map.getNin());
        assertThrows(AstException.class, () -> map.tran1(1, new double[] {1.0}, true));
        double[][] out = map.tran2(1, new double[] {1.0}, new double[] {1.0}, true);
        assertEquals(4.0, out[0][0]);
        AstException e = readError(" Begin CmpMap\n Nin = 1\n IsA Mapping\n MapA =\n Begin UnitMap\n Nin = 1\n"
                + " IsA Mapping\n End UnitMap\n \0\0\0\0 =\n Begin UnitMap\n Nin = 1\n IsA Mapping\n"
                + " End UnitMap\n End CmpMap\n");
        assertTrue(
                e.getMsgText()
                        .contains("astLoad(CmpMap): The first component Mapping is missing from the CmpMap read."),
                e.getMsgText());
    }

    /** Rust {@code dump_value_with_unmatched_quotes}: C's {@code Unquote} refuses an unclosed quote. */
    @Test
    void aDumpValueWithUnmatchedQuotes() {
        assertC(
                readError(" Begin Frame\n Naxes = 1\n Title = \"abc\n End Frame\n"),
                AstException.AST__UNMQT,
                "astRead(Channel): Unmatched quotes in input data: abc.",
                "Error while reading a Frame from a Channel.");
    }

    /**
     * Rust {@code dump_with_a_bad_object_no_loader_reads}: an Object no loader reads is still
     * loaded, as C loads every Object it reads, so its error fails the read.
     */
    @Test
    void aDumpWithABadObjectNoLoaderReads() {
        assertC(
                readError(" Begin ZoomMap\n Nin = 1\n IsA Mapping\n Zoom = 2\n Extra =\n Begin CmpMap\n Nin = 2\n"
                        + " IsA Mapping\n MapA =\n Begin UnitMap\n Nin = 1\n IsA Mapping\n End UnitMap\n MapB =\n"
                        + " Begin UnitMap\n Nin = 1\n IsA Mapping\n End UnitMap\n End CmpMap\n End ZoomMap\n"),
                AstException.AST__LDERR,
                "astLoad(CmpMap): Invalid numbers of inputs (2) and outputs (2) read for a CmpMap - there should be 1"
                        + " and 1.",
                "Failed to read the \"extra\" Object value.",
                "Error while reading a ZoomMap from a Channel.");
    }

    /** Rust {@code spec_frame_dump_with_an_unknown_standard_of_rest}. */
    @Test
    void aSpecFrameDumpWithAnUnknownStandardOfRest() {
        SpecFrame sf = new SpecFrame();
        sf.setSystem("FREQ");
        String dump = ChannelText.dump(sf);
        String[][] cases = {
            {"SoR = 1e-320", "astRead(Channel): Invalid standard of rest description \"1e-320\"."},
            {"AlSoR = \"Nowhere\"", "astRead(Channel): Invalid alignment standard of rest description \"Nowhere\"."}
        };
        for (String[] c : cases) {
            String bad = dump.replaceFirst(" End SpecFrame", " " + c[0].replace("\"", "\\\"") + "\n End SpecFrame");
            AstException e = readError(bad);
            assertEquals(AstException.AST__ATTIN, e.getStatus(), c[0]);
            assertTrue(e.getMsgText().contains(c[1]), e.getMsgText());
        }
    }

    /** Rust {@code dsb_spec_frame_dump_with_an_unknown_side_band}. */
    @Test
    void aDsbSpecFrameDumpWithAnUnknownSideBand() {
        DSBSpecFrame dsb = new DSBSpecFrame();
        dsb.setSystem("FREQ");
        String dump = ChannelText.dump(dsb);
        for (String value : new String[] {"2147483647", "\"usb\""}) {
            String bad = dump.replaceFirst(
                    " End DSBSpecFrame", " SideBn = " + value.replace("\"", "\\\"") + "\n End DSBSpecFrame");
            AstException e = readError(bad);
            assertEquals(AstException.AST__ATTIN, e.getStatus(), value);
            String text = value.replace("\"", "");
            assertTrue(
                    e.getMsgText().contains("astRead(Channel): Invalid SideBand description \"" + text + "\"."),
                    e.getMsgText());
        }
    }

    private static String matrixMapDump(String form) {
        return " Begin MatrixMap\n Nin = 2\n IsA Mapping\n M0 = 2\n M1 = 3\n Form = " + form + "\n End MatrixMap\n";
    }

    /** Rust {@code matrix_map_dump_with_an_unknown_form}: Form is matched ignoring case. */
    @Test
    void aMatrixMapDumpWithAnUnknownForm() {
        assertC(
                readError(matrixMapDump("100000")),
                AstException.AST__RDERR,
                "astRead(Channel): Illegal value '100000' supplied for the MatrixMap component 'Form'.",
                "Error while reading a MatrixMap from a Channel.");
        String text = ChannelText.toCString(ChannelText.read(matrixMapDump("\"dIaGoNaL\"")));
        assertTrue(text.contains(" Form = \"Diagonal\"\n"), text);
        assertTrue(text.contains(" IM1 = 0.33333333333333331\n"), text);
    }

    /**
     * Rust {@code matrix_map_dump_of_no_axes}: a MatrixMap of no inputs and outputs reads and
     * writes, as C's loader has no check on their number; with no element read C stores no matrix
     * and so no inverse, and simplifying leaves it as it is.
     */
    @Test
    void aMatrixMapDumpOfNoAxes() {
        Mapping map = (Mapping)
                ChannelText.read(" Begin MatrixMap\n Nin = 0\n IsA Mapping\n Form = \"Full\"\n End MatrixMap\n");
        assertEquals(0, map.getNin());
        assertEquals(0, map.getNout());
        assertTrue(ChannelText.toCString(map).contains("Begin MatrixMap"));
        Mapping diagonal = (Mapping)
                ChannelText.read(" Begin MatrixMap\n Nin = 0\n IsA Mapping\n Form = \"Diagonal\"\n End MatrixMap\n");
        assertFalse(diagonal.getTranInverse());
        assertEquals(0, diagonal.simplify().getNin());
    }

    private static String mathMapDump(String fwd, String inv) {
        return " Begin MathMap\n Nin = 1\n Nout = 1\n IsA Mapping\n Fwd1 = \"" + fwd + "\"\n Inv1 = \"" + inv
                + "\"\n End MathMap\n";
    }

    /**
     * Rust {@code mathmap_expression_errors_on_load}: an expression that does not compile names the
     * entry point reading the dump and the class, and ends in a full stop, as C's messages do.
     */
    @Test
    void mathMapExpressionErrorsOnLoad() {
        Object[][] cases = {
            {
                AstException.AST__UDVOF,
                "y=sqrt(q",
                "x=y",
                "Undefined variable or function in the expression \"sqrt(q\".",
                "forward"
            },
            {
                AstException.AST__MRPAR,
                "y=sqrt(x",
                "x=y",
                "Missing right parenthesis in the expression \"sqrt(x\".",
                "forward"
            },
            {AstException.AST__CONIN, "y=1.2.3", "x=y", "Invalid constant syntax in the expression \"1.2.\".", "forward"
            },
            {AstException.AST__COMIN, "y=x,x", "x=y", "Spurious comma encountered in the expression \"x,\".", "forward"
            },
            {AstException.AST__VARIN, "y=x", "2x=y", "Variable name is invalid: \"2x\".", "inverse"},
            {AstException.AST__NORHS, "y=", "x=y", "Missing right hand side in expression: \"y=\".", "forward"},
            {
                AstException.AST__UDVOF,
                "y=x",
                "x=q+",
                "Undefined variable or function in the expression \"q\".",
                "inverse"
            }
        };
        for (Object[] c : cases) {
            assertC(
                    readError(mathMapDump((String) c[1], (String) c[2])),
                    (Integer) c[0],
                    "astLoadMathMap(MathMap): " + c[3],
                    "Error in " + c[4] + " transformation function 1.",
                    "Error while reading a MathMap from a Channel.");
        }
    }

    /** An Object read with an associated KeyMap of another class is refused (object.c {@code astLoadObject}). */
    @Test
    void anAssociatedKeyMapOfAnotherClassIsRefused() {
        AstException e = readError(
                " Begin UnitMap\n KeyMap =\n" + FRAME1 + " IsA Object\n Nin = 1\n IsA Mapping\n End UnitMap\n");
        assertC(
                e,
                AstException.AST__LDERR,
                "astLoad(UnitMap): The associated KeyMap read for a UnitMap is a Frame, which is not a KeyMap.",
                "Error while reading a UnitMap from a Channel.");
    }

    /**
     * An item called IsA or End whose value is an Object is read as the item it is, as C reads it
     * ({@code testchannel.c}, errors 9 and 10): the CmpMap then has no MapA.
     */
    @Test
    void anIsAOrEndItemGivenAnObjectIsAnItem() {
        String zoom = " Begin ZoomMap\n Nin = 1\n IsA Mapping\n Zoom = 2\n End ZoomMap\n";
        for (String start : new String[] {" IsA =\n", " IsA Mapping\n End =\n"}) {
            assertC(
                    readError(" Begin CmpMap\n Nin = 1\n" + start + zoom + " End CmpMap\n"),
                    AstException.AST__LDERR,
                    "astLoad(CmpMap): The first component Mapping is missing from the CmpMap read.",
                    "Error while reading a CmpMap from a Channel.");
        }
        for (String item : new String[] {"IsA", "End"}) {
            assertC(
                    readError(" Begin UnitMap\n Nin = 1\n " + item + " =\n End UnitMap\n"),
                    AstException.AST__BADIN,
                    "astRead(Channel): Missing \"Begin\" when expecting an Object.",
                    "Failed to read the \"" + item.toLowerCase(Locale.ROOT) + "\" Object value.",
                    "Error while reading a UnitMap from a Channel.");
        }
    }

    /** An IsA item that holds an Object does not end the part of a class, before it or after it. */
    @Test
    void theItemsBesideAnIsAItemGivenAnObjectAreRead() throws IOException {
        String isA = " IsA =\n Begin UnitMap\n Nin = 1\n IsA Mapping\n End UnitMap\n";
        for (String dump : new String[] {
            " Begin ZoomMap\n Nin = 1\n IsA Mapping\n Zoom = 2\n" + isA + " End ZoomMap\n",
            " Begin ZoomMap\n Nin = 1\n" + isA + " IsA Mapping\n Zoom = 2\n End ZoomMap\n"
        }) {
            Channel chan = ChannelText.reader(dump);
            ZoomMap zoom = (ZoomMap) chan.read();
            assertEquals(1, zoom.getNin());
            assertEquals(2.0, zoom.getZoom());
        }
    }

    /** The errors of the entries of a Table, a class of KeyMap, name the Table, as C's do. */
    @Test
    void anEntryOfATableWithNoUsableDataType() {
        assertC(
                readError(" Begin Table\n Key1 = \"A\"\n IsA KeyMap\n Nrow = 0\n End Table\n"),
                AstException.AST__BDFTS,
                "astLoadKeyMap(Table): No data type code found whilst reading a Table.",
                "Error while reading a Table from a Channel.");
        assertC(
                readError(" Begin Table\n Key1 = \"A\"\n Typ1 = 99\n IsA KeyMap\n Nrow = 0\n End Table\n"),
                AstException.AST__BDFTS,
                "astLoadKeyMap(Table): Unknown data type code (99) encountered whilst reading a Table.",
                "Error while reading a Table from a Channel.");
    }

    /**
     * A Begin item whose value is an Object names no class, so it does not begin an Object, as in C
     * ({@code testchannel.c}, errors 11 and 12): as the first line of a dump, and as that of the
     * value of a CmpMap's MapA.
     */
    @Test
    void aBeginItemGivenAnObjectIsAMissingBegin() {
        String zoom = " Begin ZoomMap\n Nin = 1\n IsA Mapping\n Zoom = 2\n End ZoomMap\n";
        String missing = "astRead(Channel): Missing \"Begin\" when expecting an Object.";
        assertC(readError(" Begin =\n" + zoom), AstException.AST__BADIN, missing);
        assertC(readError(" Begin =\n End UnitMap\n"), AstException.AST__BADIN, missing);
        assertC(
                readError(" Begin CmpMap\n Nin = 1\n IsA Mapping\n MapA =\n Begin =\n" + zoom + " End CmpMap\n"),
                AstException.AST__BADIN,
                missing,
                "Failed to read the \"mapa\" Object value.",
                "Error while reading a CmpMap from a Channel.");
    }

    /**
     * C's {@code test_split}, and Rust's {@code split}: in a series CmpMap of a 12-axis MatrixMap
     * that rotates its second and third axes, or a 12-axis WcsMap whose longitude and latitude are
     * those axes, and a PermMap that keeps just those two, neither coupled axis can be split off
     * alone, and the two together can, feeding both outputs. The split of one axis tries only the
     * one subset of the component's outputs that can work, where the full search of every
     * arrangement of every subset would not finish; it must finish within the limit set here.
     */
    @Test
    void twoCoupledAxesOfManySplitOffTogetherOnly() {
        int naxes = 12;
        double[][] matrix = new double[naxes][naxes];
        for (int i = 0; i < naxes; i++) {
            matrix[i][i] = 1.0;
        }
        matrix[1][2] = 0.5;
        matrix[2][1] = -0.5;
        Mapping[] maps = {new MatrixMap(naxes, naxes, matrix), new WcsMap(naxes, WcsMap.AST__TAN, 2, 3)};
        for (Mapping map : maps) {
            String what = map.astClass();
            int[] inperm = new int[naxes];
            inperm[1] = 1;
            inperm[2] = 2;
            CmpMap cmp = new CmpMap(map, new PermMap(naxes, inperm, 2, new int[] {2, 3}, null), true);
            assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
                int[] out = new int[naxes];
                assertNull(cmp.mapSplit(new int[] {2}, out), "split one of two coupled axes from a " + what);
                Mapping part = cmp.mapSplit(new int[] {2, 3}, out);
                assertNotNull(part, "no split of two coupled axes from a " + what);
                assertEquals(2, part.getNout(), what);
                assertArrayEquals(new int[] {1, 2}, Arrays.copyOf(out, 2), what);
            });
        }
    }

    /** The STC document whose text the cases below lengthen is read as it stands. */
    @Test
    void anStcDocumentReads() throws IOException {
        AstObject obj = XmlChanReadTest.reading(Fixtures.read("xml/ivoa/corruptinput-stc.xml"))
                .read();
        assertInstanceOf(StcResourceProfile.class, obj);
    }

    /**
     * The STC document of {@code rejected/<name>.xml} read through a default XmlChan fails with
     * {@code AST__BADIN} and the one message of {@code rejected/<name>.error}, its second line.
     */
    private static void assertStcRejected(String name) {
        List<String> error = CValues.lines(Fixtures.read("xml/rejected/" + name + ".error"));
        assertEquals("AST__BADIN", error.get(0), name + ".error");
        XmlChan chan = XmlChanReadTest.reading(Fixtures.read("xml/rejected/" + name + ".xml"));
        assertC(assertThrows(AstException.class, chan::read, name), AstException.AST__BADIN, error.get(1));
    }

    /**
     * A document with a 300-character spectral unit is refused with C's message, which quotes the text as C cuts it.
     */
    @Test
    void anStcDocumentWithALongSpectralUnit() {
        assertStcRejected("stc-long-unit");
    }

    /** A document with a 300-character time scale is refused with C's message, which quotes the text as C cuts it. */
    @Test
    void anStcDocumentWithALongTimeScale() {
        assertStcRejected("stc-long-timescale");
    }

    /** A document with a 300-character start time is refused with C's message, which quotes the text as C cuts it. */
    @Test
    void anStcDocumentWithALongStartTime() {
        assertStcRejected("stc-long-time");
    }

    // ------------------------------------------------------------------
    // YamlChan documents
    // ------------------------------------------------------------------

    /** What a YamlChan in the NATIVE encoding writes for a CmpMap of a ZoomMap and a WinMap. */
    private static String nativeYaml() {
        WinMap win = new WinMap(
                2, new double[] {0.0, 1.0}, new double[] {1.0, 2.0}, new double[] {2.0, 4.0}, new double[] {3.0, 5.0});
        return YamlNativeOracleTest.writeNative(new CmpMap(new ZoomMap(2, 0.5), win, true), 0);
    }

    /**
     * Every cut before the WinMap's IsA fails, the CmpMap then lacking a component or the WinMap its
     * number of inputs; a later one leaves out only items with defaults, or the end of the document.
     */
    @Test
    void aNativeYamlDocumentCutAtEachLine() throws IOException {
        List<String> lines = CValues.lines(nativeYaml());
        int lastIsA = lines.lastIndexOf("    IsA: Mapping");
        assertTrue(lastIsA > 0, String.join("\n", lines));
        for (int k = 0; k < lines.size(); k++) {
            YamlChan chan = new MemoryYamlChan(
                    lines.subList(0, k).stream().map(l -> l + "\n").collect(Collectors.joining()));
            if (k <= lastIsA) {
                assertThrows(AstException.class, chan::read, "cut after " + k + " lines");
            } else {
                assertInstanceOf(CmpMap.class, chan.read(), "cut after " + k + " lines");
            }
        }
    }

    /** YAML indicators, quotes, white space, control characters, a letter and a digit. */
    private static final String REPLACEMENTS = ":{}[]-!&*#%|>,?@'\" \t\n\r\0\u000b\u007fx9";

    private static void readOrRefuse(String document) throws IOException {
        try {
            assertNotNull(new MemoryYamlChan(document).read());
        } catch (AstException e) {
            assertNotEquals(AstException.AST__INTER, e.getStatus(), document);
        }
    }

    /** A document cut at a character, or with one replaced, is read or refused, whatever it gives. */
    @Test
    void aNativeYamlDocumentCorruptedAtEachCharacter() {
        String text = nativeYaml();
        for (int i = 0; i < text.length(); i++) {
            int at = i;
            assertTimeoutPreemptively(
                    Duration.ofSeconds(10),
                    () -> {
                        readOrRefuse(text.substring(0, at));
                        for (int r = 0; r < REPLACEMENTS.length(); r++) {
                            readOrRefuse(text.substring(0, at) + REPLACEMENTS.charAt(r) + text.substring(at + 1));
                        }
                    },
                    "character " + at);
        }
    }

    /** C's loader crashes on this dump ({@code docs/c-library-bugs/xmlchan_bad_xmllen.c}). */
    @Test
    void anXmlChanDumpWithAnXmlLenThatIsNotAnInteger() {
        AstException e = readError(" Begin XmlChan\n IsA Object\n IsA Channel\n XmlLen = 6!\n End XmlChan\n");
        assertC(
                e,
                AstException.AST__BADIN,
                "astRead(Channel): The value \"xmllen = 6!\" cannot be read as an integer.",
                "Error while reading a XmlChan from a Channel.");
    }

    /** C's {@code test_long_lines}: an error quotes up to 50 characters of a line it cannot interpret. */
    @Test
    void longLines() {
        String fifty = String.join("", Collections.nCopies(50, "?"));
        for (int len = 45; len <= 60; len++) {
            String line = String.join("", Collections.nCopies(len, "?"));
            assertC(
                    readError("Begin Frame\n" + line + "\nEnd Frame\n"),
                    AstException.AST__BADIN,
                    "astRead(Channel): Cannot interpret the input data: \"" + (len <= 50 ? line : fifty + "...")
                            + "\".",
                    "Error while reading a Frame from a Channel.");
        }
    }

    /** C removes the quotes of each quoted string in a value, wherever in it they are. */
    @Test
    void quotesWithinAValueAreRemoved() {
        String[][] cases = {
            {"Mid\"DLE\"", "MidDLE"},
            {"\"A\" b \"C\"", "A b C"},
            {"\"a\"\"b\"c", "a\"bc"},
            {"\"2\"5", "25"},
            {"\"<bad>\"", "<bad>"},
            {"x\"\"y", "xy"}
        };
        for (String[] c : cases) {
            String dump = " Begin Frame\n Naxes = 1\n Title = " + c[0] + "\n End Frame\n";
            assertEquals(c[1], ((Frame) ChannelText.read(dump)).getTitle(), c[0]);
        }
    }
}
