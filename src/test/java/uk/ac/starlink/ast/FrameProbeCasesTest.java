package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/**
 * Frame behaviour compared with {@code probes/frame_checks_probe.c}: the cases behind the values
 * that {@code CmpFrameTest} and {@code RegionHardeningCTest} assert, TimeFrame dates, and the
 * Unit a SpecFrame records for its System and the System and AlignSystem of a CmpFrame, as their
 * dumps record them; a FluxFrame Unit no flux System suits; and dates whose day is outside its
 * month (translations of Rust {@code test_flux_badun.rs}'s {@code
 * an_unusable_unit_expression_is_an_error} and {@code
 * an_unusable_unit_expression_gives_the_unit_parsers_message}, and {@code test_timeframe.rs}'s
 * {@code unformat_counts_days_outside_the_month_from_its_start}).
 */
class FrameProbeCasesTest {

    /**
     * specframe.c {@code SetUnit} records the Unit as given, trailing spaces included, as the one
     * used with the System, while the Frame class stores the Unit without them, as the FluxFrame
     * class does (Rust {@code fc60ae8b} strips them from the Unit).
     */
    @Test
    void aSpecFrameUnitWithTrailingSpaces() {
        SpecFrame spec = new SpecFrame();
        spec.set("System=FREQ");
        spec.set("Unit(1)=GHz  ");
        FrameChecksProbe.assertCase(
                "specframe_unit_trailing_spaces", FrameChecksProbe.attr(spec, "Unit(1)") + ChannelText.toCString(spec));
    }

    /** A CmpFrame records whether its System and AlignSystem were set, and dumps them (Rust {@code bcaa4a1d}). */
    @Test
    void aCmpFrameWithItsSystemSet() {
        CmpFrame cmp = new CmpFrame(new Frame(1), new Frame(1));
        cmp.set("System=Compound,AlignSystem=Compound");
        FrameChecksProbe.assertCase(
                "cmpframe_system_set", FrameChecksProbe.attr(cmp, "System") + ChannelText.toCString(cmp));
    }

    /**
     * A FluxFrame Unit whose expression takes the logarithm of a value that is not positive is
     * stored, and the unit parser's message is given when it is set and when the System is read
     * from it.
     */
    @Test
    void anUnusableUnitExpressionGivesTheUnitParsersMessage() {
        FluxFrame flux = new FluxFrame(AstObject.AST__BAD, null);
        String text = FrameChecksProbe.failure(
                        assertThrows(AstException.class, () -> flux.setC("Unit(1)", "log(log(log(log(log(Jy)))))")))
                + FrameChecksProbe.attr(flux, "Unit(1)")
                + FrameChecksProbe.attr(flux, "System");
        FrameChecksProbe.assertCase("fluxframe_unusable_unit", text);
    }

    /**
     * A day of the month outside the month counts on from its start, as C reads it: day 0 of March
     * 2012 is 29 February, and 30 February is 1 March; a month outside 1 to 12 is not read as a
     * date.
     */
    @Test
    void unformatCountsDaysOutsideTheMonthFromItsStart() {
        TimeFrame time = new TimeFrame();
        time.set("Format=iso.0");
        String text = FrameChecksProbe.unfmt(time, 1, "2012-03-00 00:00:00")
                + FrameChecksProbe.unfmt(time, 1, "2012-02-30")
                + FrameChecksProbe.unfmt(time, 1, "2012-00-01");
        FrameChecksProbe.assertCase("timeframe_days_outside_the_month", text);
    }

    /**
     * SkyRef, SkyRefP and the default Title of a SkyFrame whose Formats give the longest values a
     * sky axis formats: C joins them in buffers of 200 characters and, since {@code 84b6b007},
     * cuts them to fit; a sky value longer than 70 characters is {@code <bad>}, so the joined text
     * fits, and this library, which keeps the whole text as the Rust port does, gives C's.
     */
    @Test
    void longSkyReferenceText() {
        SkyFrame sky = new SkyFrame();
        sky.setC("Format(1)", "dms.60");
        sky.setC("Format(2)", "dms.60");
        sky.setD("SkyRef(1)", 0.1);
        sky.setD("SkyRef(2)", 0.2);
        sky.setD("SkyRefP(1)", 0.3);
        sky.setD("SkyRefP(2)", 0.4);
        sky.set("SkyRefIs=Origin");
        FrameChecksProbe.assertCase(
                "skyframe_long_reference_text",
                FrameChecksProbe.attr(sky, "SkyRef")
                        + FrameChecksProbe.attr(sky, "SkyRefP")
                        + FrameChecksProbe.attr(sky, "Title"));
    }

    // ---- the cases the CmpFrame, FrameSet, TimeFrame and grid tests take values from ----

    private static Frame frame1(String domain) {
        Frame f = new Frame(1);
        if (!domain.isEmpty()) {
            f.setDomain(domain);
        }
        return f;
    }

    private static Box pixelBox(double lo, double hi) {
        return new Box(frame1("PIXEL"), 1, new double[] {lo}, new double[] {hi}, null);
    }

    /** The probe's {@code conv}: the conversion from {@code from} to {@code to}, and {@code in} transformed by it. */
    private static String conv(String label, Frame from, Frame to, double[] in) {
        FrameSet fs;
        try {
            fs = from.convert(to, " ");
        } catch (AstException e) {
            return FrameChecksProbe.failure(e);
        }
        if (fs == null) {
            return label + " none\n";
        }
        int nout = fs.getNout();
        double[] out;
        try {
            out = fs.tranN(1, in.length, in, true, nout);
        } catch (AstException e) {
            return FrameChecksProbe.failure(e);
        }
        StringBuilder sb = new StringBuilder(label).append(" conv");
        for (double v : out) {
            sb.append(' ').append(FrameChecksProbe.g17(v));
        }
        return sb.append('\n').toString();
    }

    /** The probe's {@code equal}. */
    private static String equal(AstObject a, AstObject b) {
        return "equal " + (a.astEqual(b) ? 1 : 0) + "\n";
    }

    /** CmpFrameTest's {@code matchWithASelectionOfNoAxes}, as the probe prints it. */
    @Test
    void aCmpFrameMatchWithASelectionOfNoAxes() {
        double[] five = {5.0};
        CmpFrame nested = new CmpFrame(new CmpFrame(frame1("A"), frame1("B")), frame1("C"));
        String text = conv("one_to_nested", frame1(""), nested, five)
                + conv("nested_to_one", nested, frame1(""), new double[] {5.0, 5.0, 5.0})
                + conv("a_to_nested", frame1("A"), nested, five);
        FrameChecksProbe.assertCase("cmpframe_match_no_axes", text);
    }

    /** CmpFrameTest's {@code regionComponentsCompareByComponent}, as the probe prints it. */
    @Test
    void cmpFrameRegionComponentsCompareByComponent() {
        Box ba = pixelBox(70.0, 120.0);
        Box bb = pixelBox(750.0, 1200.0);
        Box bc = pixelBox(750.0, 1300.0);
        CmpFrame cf1 = new CmpFrame(ba, bb);
        Frame fa = frame1("PIXEL");
        Frame fb = frame1("PIXEL");
        String text = equal(cf1, new CmpFrame(ba, bb))
                + equal(cf1, cf1.copy())
                + equal(cf1, ChannelText.read(ChannelText.dump(cf1)))
                + equal(cf1, new CmpFrame(ba, bc))
                + equal(cf1, new CmpFrame(bb, ba))
                + equal(new CmpFrame(fa, fb), new CmpFrame(fa, fb));
        FrameChecksProbe.assertCase("cmpframe_region_components_equal", text);
    }

    /** CmpFrameTest's {@code aFrameSetMapsThroughACmpFrameHoldingARegion}, as the probe prints it. */
    @Test
    void aFrameSetMapsThroughACmpFrameHoldingARegion() {
        FrameSet fs = new FrameSet(new CmpFrame(pixelBox(70.0, 120.0), frame1("PIXEL")));
        double[][] out = fs.tran2(2, new double[] {100.0, 130.0}, new double[] {5.0, 5.0}, true);
        fs.set("Title=x");
        String text = "tran " + FrameChecksProbe.g17(out[0][0]) + " " + FrameChecksProbe.g17(out[1][0]) + " "
                + FrameChecksProbe.g17(out[0][1]) + " " + FrameChecksProbe.g17(out[1][1]) + "\n"
                + FrameChecksProbe.attr(fs, "Title");
        FrameChecksProbe.assertCase("frameset_through_cmpframe_region", text);
    }

    /**
     * TimeFrame dates: an ISO Format's decimal places are at most 9, and a value too large for a
     * date, infinite or NaN is {@code <bad>}; the Label and Title of a TimeOrigin too large for a
     * date say it is an offset from {@code <bad>}.
     */
    @Test
    void timeFrameDates() {
        TimeFrame tf = new TimeFrame();
        tf.set("System=MJD,Format=iso.99999999");
        StringBuilder sb = new StringBuilder(FrameChecksProbe.fmt(tf, 1, 55000.25));
        tf.set("Format=iso.200");
        sb.append(FrameChecksProbe.fmt(tf, 1, 55000.25));
        tf.set("Format=iso.9");
        sb.append(FrameChecksProbe.fmt(tf, 1, 55000.25));
        tf.set("Format=iso.10T");
        for (double v : new double[] {55000.123456789, 1.0e300, -1.0e300, Double.POSITIVE_INFINITY, Double.NaN}) {
            sb.append(FrameChecksProbe.fmt(tf, 1, v));
        }
        tf.set("Format=iso");
        sb.append(FrameChecksProbe.fmt(tf, 1, 1.0e300));
        TimeFrame origin = new TimeFrame();
        origin.set("System=MJD,TimeOrigin=1.0E300");
        sb.append(FrameChecksProbe.attr(origin, "Label(1)")).append(FrameChecksProbe.attr(origin, "Title"));
        TimeFrame local = new TimeFrame();
        local.set("System=MJD,TimeScale=LT,LTOffset=2");
        sb.append(FrameChecksProbe.attr(local, "Label(1)"));
        FrameChecksProbe.assertCase("timeframe_dates", sb.toString());
    }

    /** RegionHardeningCTest's {@code aCmpFrameGridOfTooManyPoints}, as the probe prints it. */
    @Test
    void aCmpFrameGridOfTooManyPoints() {
        Box box = new Box(
                new CmpFrame(new Frame(2), new Frame(2)),
                1,
                new double[] {0.0, 0.0, 0.0, 0.0},
                new double[] {1.0e5, 1.0e-5, 1.0e5, 1.0e-5},
                null);
        box.set("MeshSize=30");
        String text;
        try {
            text = "npoint " + box.regGrid()[0].length + "\n";
        } catch (AstException e) {
            text = FrameChecksProbe.failure(e);
        }
        FrameChecksProbe.assertCase("grid_cmpframe_too_large", text);
    }
}
