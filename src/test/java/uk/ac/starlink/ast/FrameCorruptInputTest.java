package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * Values too large for C's fixed buffers, and text longer than them, in Frames, Formats and
 * attributes, must give the C library's result or its error, and never fail otherwise or hang: a
 * translation of C {@code ast_tester/testcorruptinput.c}'s {@code test_large_values}, {@code
 * test_long_text} and {@code test_attributes}, and of the matching tests of Rust {@code
 * tests/test_corruptinput.rs} ({@code long_text}, {@code long_domain_of_a_cmpframe}, {@code
 * long_label_in_a_specfluxframe}, {@code long_default_text}, {@code
 * surface_brightness_flux_frame_dump}, {@code format_attribute}, {@code format_from_a_dump} and
 * {@code attributes}).
 *
 * <p>Divergences from the C and the Rust:
 *
 * <ul>
 *   <li>C cuts a long default Label, Symbol, Domain or Title to the buffer it is made in, and its
 *       test checks the length of the cut text; this library, as the Rust port, keeps the whole
 *       text, which must start with C's.
 *   <li>The C test checks only the status of a refused Format; the messages here are those of
 *       {@code probes/frame_checks_probe.c}, which {@link FieldsCTest#formats} compares in full.
 *   <li>Each case that writes beyond a buffer or loops for ever in the C library before {@code 51123135}
 *       must finish within 10 s.
 * </ul>
 */
class FrameCorruptInputTest {

    private static final Duration LIMIT = Duration.ofSeconds(10);

    private static String repeat(String s, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            sb.append(s);
        }
        return sb.toString();
    }

    /** C's {@code long_dump}: {@code head}, {@code nfill} copies of {@code fill}, and {@code tail}. */
    private static String longDump(String head, int nfill, char fill, String tail) {
        return head + repeat(String.valueOf(fill), nfill) + tail;
    }

    /** C's {@code nested_unit}: {@code unit} as the argument of {@code nlog} nested {@code log} functions. */
    private static String nestedUnit(String unit, int nlog) {
        return repeat("log(", nlog) + unit + repeat(")", nlog);
    }

    private static void within10s(Executable task) {
        assertTimeoutPreemptively(LIMIT, task);
    }

    private static AstException assertFailsWith(int status, Executable task) {
        AstException e = assertThrows(AstException.class, () -> assertTimeoutPreemptively(LIMIT, task));
        assertEquals(AstException.statusName(status), e.getStatusName(), e.getMsgText());
        return e;
    }

    // ------------------------------------------------------------------
    // test_large_values
    // ------------------------------------------------------------------

    /**
     * C's {@code test_large_values}: a sky position of 1e300 radians has far more hours than the
     * format buffer holds, so is {@code <bad>}; the comments a SkyFrame adds to its dump, with a
     * Symbol of 200 characters, read back; a date has at most nine decimal places; a time too far
     * from the present has no date; the Label of a local time has its offset from UTC; and the
     * sidereal time of an Epoch far in the future is many turns, which must not take long.
     */
    @Test
    void largeValues() {
        SkyFrame sky = new SkyFrame();
        assertEquals("<bad>", sky.format(1, 1.0e300));
        assertEquals("<bad>", sky.format(2, -1.0e300));
        assertEquals("3:49:11.0", sky.format(1, 1.0));

        sky.setC("Symbol(1)", repeat("x", 200));
        sky.setD("SkyRef(1)", 1.0);
        sky.setD("SkyRef(2)", 0.5);
        sky.setD("SkyRefP(1)", 2.0);
        sky.setD("SkyRefP(2)", 0.25);
        String dump = ChannelText.toCString(sky);
        assertInstanceOf(SkyFrame.class, ChannelText.read(dump));

        TimeFrame tfrm = new TimeFrame();
        tfrm.set("System=MJD,Format=iso.200");
        assertEquals("2009-06-18 06:00:00.000000000", tfrm.format(1, 55000.25));
        assertEquals("<bad>", tfrm.format(1, 1.0e300));

        TimeFrame lt = new TimeFrame();
        lt.set("System=MJD,TimeScale=LT,LTOffset=2");
        assertEquals("Modified Julian Date (UTC+2)", lt.getC("Label(1)"));

        SkyFrame azel = new SkyFrame();
        azel.set("System=AZEL,Epoch=99999999999");
        within10s(() -> {
            FrameSet fs = azel.convert(new SkyFrame(), "");
            if (fs != null) {
                fs.tran2(1, new double[] {1.0}, new double[] {0.5}, true);
            }
        });
    }

    // ------------------------------------------------------------------
    // test_long_text
    // ------------------------------------------------------------------

    /**
     * C's {@code test_long_text} for dumps (Rust {@code long_text}): a value that cannot be read
     * as an integer, and a System of 5000 characters, are quoted in the error; an item that is not
     * recognised is quoted in a warning, and the read finishes.
     */
    @Test
    void longTextInADump() {
        assertFailsWith(
                AstException.AST__BADIN,
                () -> ChannelText.read(longDump(" Begin Frame\n Naxes = ", 5000, '7', "\n End Frame\n")));
        assertFailsWith(
                AstException.AST__ATTIN,
                () -> ChannelText.read(
                        longDump(" Begin Frame\n Naxes = 1\n System = \"", 5000, 'S', "\"\n End Frame\n")));
        assertTimeoutPreemptively(
                LIMIT,
                () -> ChannelText.read(
                        longDump(" Begin Frame\n Naxes = 1\n Junk = \"", 5000, 'J', "\"\n End Frame\n")));
    }

    /** C's {@code test_long_text} for a Table whose column has a name longer than addColumn accepts. */
    @Test
    void longColumnNameInATableDump() {
        Table table = new Table();
        table.addColumn("COLNAME", KeyMap.AST__INTTYPE, null, "");
        table.mapPut0I("COLNAME(1)", 1, null);
        table.mapPut0I("COLNAME(3)", 3, null);
        String dump = ChannelText.toCString(table);
        assertTrue(dump.contains("COLNAME"), dump);
        assertFailsWith(AstException.AST__LDERR, () -> ChannelText.read(dump.replace("COLNAME", repeat("N", 150))));
    }

    /**
     * Rust {@code long_domain_of_a_cmpframe}: the default Domain of a CmpFrame of Frames with long
     * Domains joins them; C cuts it to the 100 characters of its buffer, this library keeps it
     * whole. The Title, Label and dump are made too.
     */
    @Test
    void longDomainOfACmpFrame() {
        String dump = longDump(
                " Begin Frame\n Naxes = 1\n Domain = \"",
                300,
                'D',
                "\"\n Lbl1 = \"A long label\"\n Uni1 = \"km\"\n End Frame\n");
        Frame frm = (Frame) ChannelText.read(dump);
        CmpFrame cmp = new CmpFrame(frm, frm);
        for (int i = 0; i < 4; i++) {
            cmp = new CmpFrame(cmp, frm);
        }
        String domain = cmp.getDomain();
        assertTrue(domain.startsWith("D"), domain);
        assertTrue(domain.length() > 100, "the Domain was cut to " + domain.length());
        cmp.getTitle();
        cmp.getLabel(1);
        ChannelText.dump(cmp);
    }

    /** Rust {@code long_label_in_a_specfluxframe}: the default Title of a SpecFluxFrame joins the Labels of its components. */
    @Test
    void longLabelInASpecFluxFrame() {
        String dump = longDump(
                " Begin SpecFluxFrame\n IsA Frame\n FrameA =\n Begin SpecFrame\n Naxes = 1\n Lbl1 = \"",
                400,
                'L',
                "\"\n IsA Frame\n End SpecFrame\n FrameB =\n Begin FluxFrame\n Naxes = 1\n IsA Frame\n"
                        + " End FluxFrame\n IsA CmpFrame\n End SpecFluxFrame\n");
        SpecFluxFrame sff = (SpecFluxFrame) ChannelText.read(dump);
        assertTrue(sff.getTitle().endsWith(repeat("L", 400)), sff.getTitle());
    }

    /**
     * C's {@code check_text} cases (Rust {@code long_default_text}): the default Label and Symbol
     * of a spectral, flux or time axis change with its Unit, so a long Unit gives a long Label and
     * Symbol; C cuts each to its buffer, and this library's whole text starts with C's.
     */
    @Test
    void longDefaultText() {
        String hz = nestedUnit("Hz", 40);
        SpecFrame spec = new SpecFrame();
        spec.set("System=FREQ");
        spec.setUnit(1, hz);
        String label = spec.getLabel(1);
        assertTrue(label.startsWith(repeat("log(", 40) + "(1.0000000000000001e-09/ Frequency )**-1"), label);
        String symbol = spec.getSymbol(1);
        assertTrue(symbol.startsWith(repeat("log(", 40) + "(1.0000000000000001e-09/ FREQ )**-1)))))"), symbol);

        DSBSpecFrame dsb = new DSBSpecFrame();
        dsb.set("System=FREQ");
        dsb.setUnit(1, hz);
        assertTrue(dsb.getLabel(1).startsWith(repeat("log(", 25)), dsb.getLabel(1));

        TimeFrame time = new TimeFrame();
        time.set("System=MJD");
        time.setUnit(1, nestedUnit("d", 40));
        label = time.getLabel(1);
        assertTrue(label.startsWith(repeat("log(", 40) + " Modified Julian Date " + repeat(")", 18)), label);
        symbol = time.getSymbol(1);
        assertTrue(symbol.startsWith(repeat("log(", 40) + " MJD " + repeat(")", 35)), symbol);

        FluxFrame flux = new FluxFrame(AstObject.AST__BAD, null);
        flux.set("System=FLXDN");
        flux.setUnit(1, nestedUnit("Jy", 4));
        assertEquals("log(log(log(log( Flux density ))))", flux.getLabel(1));
        assertEquals("log(log(log(log( S_nu ))))", flux.getSymbol(1));

        // A wave number in units of wavelength has a Symbol that includes the scale factor, longer
        // than the twenty characters every Symbol once had to fit in.
        SpecFrame wavn = new SpecFrame();
        wavn.set("System=WAVN,Unit=nm");
        assertEquals("999999999.99999988/ WAVN ", wavn.getSymbol(1));
    }

    /**
     * C's {@code test_long_text}: a Unit for which no Mapping from the default Unit can be found,
     * because the logarithm of a value that is not positive is needed to find it, is refused.
     */
    @Test
    void aFluxFrameUnitOfSixNestedLogsIsRefused() {
        FluxFrame flux = new FluxFrame(AstObject.AST__BAD, null);
        flux.set("System=FLXDN");
        assertFailsWith(AstException.AST__BADUN, () -> flux.setC("Unit(1)", nestedUnit("Jy", 6)));
    }

    /**
     * Rust {@code surface_brightness_flux_frame_dump}: a FluxFrame dump has a comment for each of
     * its preferred units naming its System, the longest being that of surface brightness per unit
     * wavelength; the dump reads back.
     */
    @Test
    void surfaceBrightnessFluxFrameDump() {
        FluxFrame flux = new FluxFrame(1.0e10, null);
        flux.set("System=SFCBRW,Unit=W/m^2/Angstrom/arcsec^2");
        assertInstanceOf(FluxFrame.class, ChannelText.read(ChannelText.toCString(flux)));
    }

    /**
     * C's {@code test_long_text} Formats (Rust {@code format_attribute}): a Format is a {@code
     * printf} format for the one axis value; one that asks for anything else is refused when it is
     * used, as is one that needs more room than there is.
     */
    @Test
    void formatAttribute() {
        Frame frm = new Frame(1);
        frm.setC("Format(1)", "%.3lf metres");
        assertEquals("1.500 metres", frm.format(1, 1.5));
        frm.setC("Format(1)", "%5d%%");
        assertEquals("   42%", frm.format(1, 42.0));
        for (String bad :
                new String[] {"%s", "%n", "%s%s%s%s", "%.2f and %s", "%*d", "%Lf", "%ld", "%.2f %.2f", "%p"}) {
            frm.setC("Format(1)", bad);
            AstException e = assertFailsWith(AstException.AST__FMTER, () -> frm.format(1, 1.5));
            assertEquals(
                    "astFormat: The Format string \"" + bad + "\" cannot be used to format an axis value. It should"
                            + " have no more than one conversion specification, for a floating point or integer value.",
                    e.getMsgText());
        }
        for (String bad : new String[] {"%.500f", "%500.1f"}) {
            frm.setC("Format(1)", bad);
            AstException e = assertFailsWith(AstException.AST__FMTER, () -> frm.format(1, 1.5));
            assertEquals(
                    "astAxisFormat(Axis): Internal buffer overflow while formatting a coordinate value of 1.5 -"
                            + " result exceeds 127 characters.\nThe format string was \"" + bad + "\".",
                    e.getMsgText());
        }
    }

    /** C's {@code test_long_text} (Rust {@code format_from_a_dump}): the same Format read from a dump is refused when it is used. */
    @Test
    void formatFromADump() {
        Frame frm = (Frame) ChannelText.read(" Begin Frame\n Naxes = 1\n Fmt1 = \"%s%n\"\n End Frame\n");
        AstException e = assertFailsWith(AstException.AST__FMTER, () -> frm.format(1, 1.5));
        assertEquals(
                "astFormat: The Format string \"%s%n\" cannot be used to format an axis value. It should have no"
                        + " more than one conversion specification, for a floating point or integer value.",
                e.getMsgText());
    }

    // ------------------------------------------------------------------
    // test_attributes
    // ------------------------------------------------------------------

    /**
     * C's {@code test_attributes} (Rust {@code attributes}): a value of 5000 characters is kept
     * whole by each way of setting it, on a Frame and as the Label of each axis of a CmpFrame and
     * of a Prism, which pass the setting on to the object that owns the axis; and no attribute has
     * a name of 300 characters, so clearing, getting, testing and setting one is {@code
     * AST__BADAT} on a CmpFrame, a Prism, a FrameSet and a Plot3D, for which a name can also end
     * with the plane of one of its Plots.
     */
    @Test
    void longAttributeNamesAndValues() {
        String value = repeat("v", 5000);
        Frame frm = new Frame(1);
        frm.setC("Title", value);
        assertEquals(value, frm.getC("Title"));
        frm.set("Domain=D,Title=" + value);
        assertEquals(value, frm.getC("Title"));

        CmpFrame cmp = new CmpFrame(new SkyFrame(), new SpecFrame());
        Prism prism = new Prism(
                new Circle(new Frame(2), 1, new double[] {0.0, 0.0}, new double[] {1.0}, null),
                new Interval(new Frame(1), new double[] {0.0}, new double[] {1.0}, null));
        for (int i = 1; i <= 3; i++) {
            String name = "Label(" + i + ")";
            cmp.setC(name, value);
            assertEquals(value, cmp.getC(name), "CmpFrame " + name);
            prism.setC(name, value);
            assertEquals(value, prism.getC(name), "Prism " + name);
        }

        String longName = repeat("x", 300) + "(1)";
        FrameSet fs = new FrameSet(cmp);
        Plot3D plot = new Plot3D(new Frame(3), new float[] {0f, 0f, 0f, 1f, 1f, 1f}, new double[] {0, 0, 0, 1, 1, 1});
        for (AstObject obj : new AstObject[] {cmp, prism, fs, plot}) {
            assertFailsWith(AstException.AST__BADAT, () -> obj.clear(longName));
            assertFailsWith(AstException.AST__BADAT, () -> obj.getC(longName));
            assertFailsWith(AstException.AST__BADAT, () -> obj.test(longName));
            assertFailsWith(AstException.AST__BADAT, () -> obj.set(longName + "=1"));
        }
        for (String name : new String[] {repeat("x", 300) + "_xy", "colour_" + repeat("xyz", 10)}) {
            assertFailsWith(AstException.AST__BADAT, () -> plot.clear(name));
            assertFailsWith(AstException.AST__BADAT, () -> plot.getC(name));
            assertFailsWith(AstException.AST__BADAT, () -> plot.test(name));
            assertFailsWith(AstException.AST__BADAT, () -> plot.set(name + "=1"));
        }
    }
}
