package uk.ac.starlink.ast.testsupport;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The output of the C probe {@code probes/grf_log_probe.c}: the calls it made to C's logging graphics
 * module with what each returned, the call log and the SVG, in the Rust source form the probe prints.
 */
public final class GrfProbe {

    /** One call of C's graphics interface and what it returned. */
    public static final class Step {
        /** The call's name: Scales, Qch, TxExt, Text, Line, Mark, Attr, Cap, BBuf, EBuf or Flush. */
        public final String call;

        /** The call's arguments, as {@link RustLiteral} reads them. */
        public final List<?> args;

        /** What the call returned: Done, Pair, Box, Previous, Cap or Error. */
        public final String result;

        /** The returned value: a Double, a List or Boolean, or null. */
        public final Object value;

        Step(String call, List<?> args, String result, Object value) {
            this.call = call;
            this.args = args;
            this.result = result;
            this.value = value;
        }
    }

    private final List<Step> stepList;
    private final String logText;
    private final String svgText;

    private GrfProbe(List<Step> steps, String log, String svg) {
        this.stepList = steps;
        this.logText = log;
        this.svgText = svg;
    }

    /** Reads {@code probes/<file>} from the test resources. */
    public static GrfProbe load(String file) {
        String text;
        try (InputStream in = GrfProbe.class.getResourceAsStream("/probes/" + file)) {
            if (in == null) {
                throw new IllegalStateException("no probe output " + file);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            text = new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        // The probe's standard error is merged into its output, and falls between the characters of a line.
        text = text.replaceAll("!! [^\n]*\n", "");
        Map<String, Object> consts = RustLiteral.parse(text);
        List<Step> steps = new ArrayList<>();
        for (Object o : (List<?>) consts.get("CALLS")) {
            List<?> pair = (List<?>) o;
            Map<?, ?> call = (Map<?, ?>) pair.get(0);
            Map<?, ?> result = (Map<?, ?>) pair.get(1);
            List<Object> argList = new ArrayList<>();
            if (call.containsKey("value")) {
                argList.addAll((List<?>) call.get("value"));
            }
            steps.add(new Step(
                    (String) call.get("variant"), argList, (String) result.get("variant"), result.get("value")));
        }
        return new GrfProbe(steps, (String) consts.get("LOG"), (String) consts.get("SVG"));
    }

    /** The calls, in order. */
    public List<Step> steps() {
        return stepList;
    }

    /** The call log C wrote. */
    public String log() {
        return logText;
    }

    /** The SVG C wrote. */
    public String svg() {
        return svgText;
    }
}
