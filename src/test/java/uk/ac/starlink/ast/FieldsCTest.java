package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;

/**
 * Splitting formatted axis values into fields, abbreviating them, finding a central value for tick
 * marks, reading dates, formatting dates, huge sky values and axis Formats: a translation of C
 * {@code ast_tester/testfields.c} (the 12 checks of {@code test_sky}, the 3 of {@code test_simple}
 * and the 5 date checks and 6 {@code check_centre} calls of {@code test_dates}) and of Rust {@code
 * tests/test_fields.rs}, with C's results from {@code probes/frame_checks_probe.c} for the formats.
 *
 * <p>Divergences from the C and the Rust:
 *
 * <ul>
 *   <li>{@code astFields}, {@code astAbbrev} and {@code astCentre} are protected in C, and
 *       package-private here. The text of each check is not held in memory of exactly its own size,
 *       as C holds it to show a read beyond the end under the sanitisers; a Java string cannot be
 *       read beyond its end.
 *   <li>Two of the {@code check_centre} calls of {@code test_dates}, at a gap of one day and of
 *       thirty days, give the values of the Rust port, which differs from C by decision (quirk
 *       "TimeFrame {@code Centre} zeroes a calendar field that has no zero"): a gap of a day centres
 *       on the first of the month, 55987, where C gives the last day of the previous month, 55986,
 *       and a gap of thirty days on the start of the next month, 56018, where C falls back to a
 *       multiple of the gap, 56010.
 *   <li>A {@code %c} Format given a value from 128 to 255 writes the character of that code in ISO
 *       8859-1, as the Rust port does; C writes the byte, which is not text.
 * </ul>
 */
class FieldsCTest {

    private static String fmt(Frame frm, double value) {
        return FrameChecksProbe.fmt(frm, 1, value);
    }

    private static final double DEG = Math.PI / 180.0;

    /**
     * testfields.c {@code check_fields}: splits {@code text} on axis 1 of {@code frm} with {@code
     * fmt}, and checks that there are {@code nfld} fields, that the first starts {@code off}
     * characters in and has {@code len} characters, and that the value is {@code value}, which is
     * not checked if it is bad.
     */
    private static void checkFields(Frame frm, String fmt, String text, int nfld, int off, int len, double value) {
        String what = "fields \"" + fmt + "\" \"" + text + "\"";
        FieldSplit split = frm.fields(1, fmt, text, 3);
        assertEquals(nfld, split.count(), what);
        if (nfld > 0) {
            assertEquals(off, split.start(0), what);
            assertEquals(len, split.length(0), what);
            if (value != AstObject.AST__BAD) {
                assertTrue(Math.abs(split.value - value) <= 1.0e-12, what + " gave " + split.value);
            }
        }
    }

    /**
     * testfields.c {@code test_sky} (Rust {@code sky}): a formatted sky axis value is split at the
     * separators its Format calls for, and a value without one has no fields; with no first value
     * {@code abbrev} returns the whole of a value that has no fields; a Format of one field runs to
     * the end of the text, after a plus sign as after a minus sign; and a blank value is a field of
     * zero.
     */
    @Test
    void sky() {
        SkyFrame sky = new SkyFrame();
        checkFields(sky, "hms", "12:34", 0, 0, 0, AstObject.AST__BAD);
        checkFields(sky, "hms", "12", 0, 0, 0, AstObject.AST__BAD);
        checkFields(sky, "dms", "1:2", 0, 0, 0, AstObject.AST__BAD);
        checkFields(sky, "lhms", "12h34", 0, 0, 0, AstObject.AST__BAD);
        checkFields(sky, "hms", "12:34:56", 3, 0, 2, AstObject.AST__BAD);

        assertEquals(0, sky.abbrev(1, "hms", null, "a:b:c"));

        checkFields(sky, "d", "+12.5", 1, 0, 5, 12.5 * DEG);
        checkFields(sky, "d", "-12.5", 1, 0, 5, -12.5 * DEG);
        checkFields(sky, "d", "12.5 ", 1, 0, 4, 12.5 * DEG);
        checkFields(sky, "h", "+3", 1, 0, 2, 45.0 * DEG);

        checkFields(sky, "d", "", 1, 0, 0, 0.0);
        checkFields(sky, "d", "   ", 1, 3, 0, 0.0);
    }

    /**
     * testfields.c {@code test_simple} (Rust {@code simple}): a value on a simple axis is one
     * field, without the spaces round it.
     */
    @Test
    void simple() {
        Frame frame = new Frame(2);
        checkFields(frame, "%g", "  -7 ", 1, 2, 2, -7.0);
        checkFields(frame, "%10.3f", "     1.500", 1, 5, 5, 1.5);
        checkFields(frame, "%g", "42", 1, 0, 2, 42.0);
    }

    private static TimeFrame isoFrame() {
        TimeFrame frame = new TimeFrame();
        frame.set("Format=iso.0");
        return frame;
    }

    /**
     * testfields.c {@code check_centre} of {@code test_dates} and Rust {@code centre}: the central
     * value for a date axis is found from the dates a gap either side of the value. If the first
     * field that differs is a time field the result is midnight, as in C; if the day, the first of
     * the month, where C gives the day before it; if the month or year, the start of the month or
     * year inside the window, where C falls back to a multiple of the gap. A gap too small to change
     * the date gives the value, and a bad value gives itself.
     */
    @Test
    void centre() {
        TimeFrame frame = isoFrame();
        assertEquals(56000.0, frame.centre(1, 56000.37, 0.01));
        assertEquals(56000.0, frame.centre(1, 56000.37, 0.25));
        assertEquals(55987.0, frame.centre(1, 56000.37, 1.0));
        assertEquals(55987.0, frame.centre(1, 56000.37, -1.0));
        assertEquals(56018.0, frame.centre(1, 56000.37, 30.0));
        assertEquals(56293.0, frame.centre(1, 56000.37, 400.0));
        // testfields.c asks only that the last two be within a gap of the value.
        assertTrue(Math.abs(frame.centre(1, 56000.37, 30.0) - 56000.37) <= 30.0);
        assertTrue(Math.abs(frame.centre(1, 56000.37, 400.0) - 56000.37) <= 400.0);

        for (double gap : new double[] {0.1, 1.0, 7.0}) {
            assertEquals(56018.0, frame.centre(1, 56017.98, gap), "gap " + gap);
        }
        assertEquals(56262.0, frame.centre(1, 56245.37, 30.0));

        assertEquals(56000.37, frame.centre(1, 56000.37, 1.0e-9));
        assertEquals(AstObject.AST__BAD, frame.centre(1, AstObject.AST__BAD, 1.0));
    }

    /**
     * testfields.c {@code test_dates} (Rust {@code dates}): an ordinary date; a day of zero, the
     * day before the first of the month; a month of zero or thirteen, which is not a date, so the
     * whole text is not read; and the same text refused as an Epoch, naming the month, as a year
     * that is not valid is named.
     */
    @Test
    void dates() {
        TimeFrame frm = new TimeFrame();
        frm.set("Format=iso.0");
        StringBuilder sb = new StringBuilder();
        for (String text : new String[] {"2012-03-05", "2012-03-00", "2012-00-01", "2012-13-01"}) {
            sb.append(FrameChecksProbe.unfmt(frm, 1, text));
        }
        Frame plain = new Frame(1);
        for (String epoch : new String[] {"2012-13-01", "-4800-01-01"}) {
            sb.append(FrameChecksProbe.failure(assertThrows(AstException.class, () -> plain.setC("Epoch", epoch))));
        }
        FrameChecksProbe.assertCase("fields_dates", sb.toString());
    }

    /**
     * Rust {@code date_formats}: the seconds of a date have at most nine decimal places, however
     * many the Format asks for, and a date with no calendar value is {@code <bad>}.
     */
    @Test
    void dateFormats() {
        TimeFrame frm = new TimeFrame();
        frm.set("System=MJD");
        StringBuilder sb = new StringBuilder();
        for (String f : new String[] {"iso.9", "iso.10", "iso.12", "iso.80", "iso.200T"}) {
            frm.setC("Format", f);
            sb.append(fmt(frm, 56000.12345));
        }
        frm.setC("Format", "iso.2");
        for (double v : new double[] {1.0e30, 1.0e10, -1.0e10, -3.0e8, 3.0e8}) {
            sb.append(fmt(frm, v));
        }
        FrameChecksProbe.assertCase("fields_date_formats", sb.toString());
    }

    /**
     * A Format asking for a huge number of decimal places finishes at once, as C's does, which
     * limits them to nine ({@code timeframe.c} {@code DateFormat}).
     */
    @Test
    void aHugeNumberOfDecimalPlacesFinishesQuickly() {
        TimeFrame frm = new TimeFrame();
        frm.set("System=MJD,Format=iso.99999999");
        String text = assertTimeoutPreemptively(Duration.ofSeconds(10), () -> frm.format(1, 55000.25));
        assertEquals("2009-06-18 06:00:00.000000000", text);
    }

    /**
     * Rust {@code huge_sky_values}: a sky value whose text would pass the 70 characters of C's
     * buffer is {@code <bad>}.
     */
    @Test
    void hugeSkyValues() {
        String[] fmts = {"d", "d", "dms.3", "dms.3", "dms.3", "lhms.2", "lhms.2", "hms", "dm", "+d.5"};
        double[] values = {1.0e300, -1.0e300, 1.0e59, -1.0e58, 1.0e58, 1.0e60, -1.0e58, 1.0e60, 1.0e300, 1.0};
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fmts.length; i++) {
            SkyFrame sky = new SkyFrame();
            sky.setFormat(1, fmts[i]);
            sb.append(fmts[i]).append(' ').append(fmt(sky, values[i]));
        }
        FrameChecksProbe.assertCase("fields_huge_sky_values", sb.toString());
    }

    /**
     * Rust {@code formats} and testcorruptinput.c's Format checks: a Format is given to {@code
     * sprintf} with the axis value as its only argument, so one that asks for anything else is
     * refused when it is used, as is one whose result is longer than C's buffer; C formats {@code
     * %a}, the {@code '} flag, an {@code l} before a floating point code, text and {@code %%}; and
     * a Format read from a dump is checked as a set one is.
     */
    @Test
    void formats() {
        String[] bad = {
            "%s",
            "%n",
            "%d%d",
            "%ld",
            "%hd",
            "%*d",
            "%",
            "abc%",
            "%Lf",
            "%p",
            "%10s",
            "%s%s%s%s",
            "%.2f and %s",
            "%.2f %.2f",
            "%.500f",
            "%500.1f",
            "%200f"
        };
        // The same Format given to fields, and to abbrev on a sky axis, which splits a "%" value
        // as a plain axis does, is refused as well.
        String refused = "astFormat: The Format string \"%s\" cannot be used to format an axis value. It should have"
                + " no more than one conversion specification, for a floating point or integer value.";
        AstException fieldsError = assertThrows(AstException.class, () -> new Frame(1).fields(1, "%s", "65.25", 3));
        assertEquals(AstException.AST__FMTER, fieldsError.getStatus());
        assertEquals(refused, fieldsError.getMsgText());
        AstException abbrevError = assertThrows(AstException.class, () -> new SkyFrame().abbrev(1, "%s", "1", "2"));
        assertEquals(AstException.AST__FMTER, abbrevError.getStatus());
        assertEquals(refused, abbrevError.getMsgText());
        String[] good = {"%a", "%A", "%'d", "%'.3f", "%.1a", "%20a", "%+a", "%la", "%.3lf metres", "%5d%%"};
        StringBuilder sb = new StringBuilder();
        for (String f : bad) {
            Frame frm = new Frame(1);
            frm.setFormat(1, f);
            sb.append(f).append(' ').append(fmt(frm, 65.25));
        }
        for (String f : good) {
            Frame frm = new Frame(1);
            frm.setFormat(1, f);
            sb.append(f).append(' ').append(fmt(frm, 65.25));
        }
        String[] cfmts = {"%c", "%3c", "x%c"};
        double[] cvals = {65.0, 66.0, 0.0};
        for (int i = 0; i < cfmts.length; i++) {
            Frame frm = new Frame(1);
            frm.setFormat(1, cfmts[i]);
            sb.append(cfmts[i]).append(' ').append(fmt(frm, cvals[i]));
        }
        Frame dumped = (Frame) ChannelText.read(" Begin Frame\n Naxes = 1\n Fmt1 = \"%s%n\"\n End Frame\n");
        sb.append("dump ").append(fmt(dumped, 1.5));
        FrameChecksProbe.assertCase("fields_formats", sb.toString());
    }

    /**
     * Rust {@code formats}: {@code %c} writes the byte of the value, which outside ASCII is the
     * character of that code in ISO 8859-1, padded as one character, as the Rust port writes it.
     */
    @Test
    void aCharacterFormatOutsideAscii() {
        String[] fmts = {"%c", "%3c", "%-3c|"};
        double[] values = {233.0, 233.0, 255.0};
        String[] want = {"é", "  é", "ÿ  |"};
        for (int i = 0; i < fmts.length; i++) {
            Frame frm = new Frame(1);
            frm.setFormat(1, fmts[i]);
            assertEquals(want[i], frm.format(1, values[i]), fmts[i]);
        }
    }
}
