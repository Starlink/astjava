package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.Map;
import java.util.regex.Pattern;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * The cases of {@code probes/frame_checks_probe.out}, and the text the probe's helpers print, made
 * here from this library's results so that a test can compare a whole case with C's. The first line
 * of each C error report, which names the probe's routine and line, is compared as {@code !!}
 * alone.
 */
final class FrameChecksProbe {

    private static final Map<String, String> CASES = ProbeOutput.load("frame_checks_probe");

    private static final Pattern ROUTINE = Pattern.compile("!! AST: Error in routine [^\n]*");

    private FrameChecksProbe() {}

    /** The text of case {@code name}, with each C error report's first line made {@code !!}. */
    static String probeCase(String name) {
        String text = CASES.get(name);
        assertNotNull(text, "no probe case " + name);
        return ROUTINE.matcher(text).replaceAll("!!");
    }

    /** Asserts that {@code text}, made as the probe prints its results, is the probe's case {@code name}. */
    static void assertCase(String name, String text) {
        assertEquals(probeCase(name), text, name);
    }

    /** C's {@code %.17g} of {@code v}. */
    static String g17(double v) {
        return CFormat.format("%.17g", v);
    }

    /** The probe's {@code failed}: each message of {@code e} after a {@code !!} line, then the status. */
    static String failure(AstException e) {
        StringBuilder sb = new StringBuilder("!!\n");
        for (String m : HardeningOracleTest.messages(e)) {
            sb.append("!  ").append(m).append('\n');
        }
        return sb.append("status ").append(e.getStatus()).append('\n').toString();
    }

    /** The probe's {@code fmt}: {@code value} formatted for {@code axis} of {@code frm}. */
    static String fmt(Frame frm, int axis, double value) {
        try {
            String text = frm.format(axis, value);
            return "format " + g17(value) + " [" + (text != null ? text : "(null)") + "]\n";
        } catch (AstException e) {
            return failure(e);
        }
    }

    /** The probe's {@code unfmt}: the value read from {@code text} and the characters read. */
    static String unfmt(Frame frm, int axis, String text) {
        double[] value = {AstObject.AST__BAD};
        try {
            int n = frm.unformat(axis, text, value);
            return "unformat [" + text + "] " + n + " " + g17(value[0]) + "\n";
        } catch (AstException e) {
            return failure(e);
        }
    }

    /** The probe's {@code attr}: the text of attribute {@code attrib} of {@code obj}. */
    static String attr(AstObject obj, String attrib) {
        try {
            String text = obj.getC(attrib);
            return attrib + " [" + (text != null ? text : "(null)") + "]\n";
        } catch (AstException e) {
            return failure(e);
        }
    }
}
