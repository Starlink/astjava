package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import org.junit.jupiter.api.Test;

/**
 * Reading dates, formatting dates, huge sky values and axis Formats: a translation of the five
 * date checks of C {@code ast_tester/testfields.c} ({@code test_dates}) and of the parts of Rust
 * {@code tests/test_fields.rs} that do not need the Plot-support methods, with C's results from
 * {@code probes/frame_checks_probe.c}.
 *
 * <p>Divergences from the C and the Rust:
 *
 * <ul>
 *   <li>The other 21 checks of {@code testfields.c} ({@code test_sky}, {@code test_simple} and the
 *       {@code check_centre} calls of {@code test_dates}), and Rust's {@code sky}, {@code simple},
 *       {@code centre} and the {@code fields} and {@code abbrev} calls of {@code formats}, need
 *       {@code astFields}, {@code astAbbrev} and {@code astCentre}, which this library leaves to
 *       the Plot phase (listed on {@code deferred/rust-tests.txt}).
 *   <li>A {@code %c} Format given a value from 128 to 255 writes the character of that code in ISO
 *       8859-1, as the Rust port does; C writes the byte, which is not text.
 * </ul>
 */
class FieldsCTest {

    private static String fmt(Frame frm, double value) {
        return FrameChecksProbe.fmt(frm, 1, value);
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
