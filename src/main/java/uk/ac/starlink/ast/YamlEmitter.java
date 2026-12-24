package uk.ac.starlink.ast;

import java.io.IOException;
import java.io.Writer;
import java.util.Collections;
import java.util.Map;
import uk.ac.starlink.ast.snakeyaml.DumperOptions;
import uk.ac.starlink.ast.snakeyaml.emitter.Emitter;
import uk.ac.starlink.ast.snakeyaml.error.YAMLException;
import uk.ac.starlink.ast.snakeyaml.events.DocumentEndEvent;
import uk.ac.starlink.ast.snakeyaml.events.DocumentStartEvent;
import uk.ac.starlink.ast.snakeyaml.events.Event;
import uk.ac.starlink.ast.snakeyaml.events.ImplicitTuple;
import uk.ac.starlink.ast.snakeyaml.events.MappingEndEvent;
import uk.ac.starlink.ast.snakeyaml.events.MappingStartEvent;
import uk.ac.starlink.ast.snakeyaml.events.ScalarEvent;
import uk.ac.starlink.ast.snakeyaml.events.StreamEndEvent;
import uk.ac.starlink.ast.snakeyaml.events.StreamStartEvent;

/**
 * Writes a YAML document of the NATIVE encoding: its directives, and the mappings and scalars a
 * {@link YamlNativeWriter} puts in it.
 *
 * <p>The text is that of libyaml with the C library's settings: a line feed as the line break, the
 * YamlChan's Indent as the indentation (2 for an Indent outside 2 to 9), a width of 80, and
 * characters outside ASCII escaped. It is given to the sink a whole line at a time.
 */
// C: yamlchan.c StartYamlDoc (:14207), EndYamlDoc (:2682), StartYamlMapping (:14295), StoreYaml0C
// (:14526), StoreYaml0D (:15095), StoreYaml0I (:15166), StoreYaml0K (:15233), FmtDouble (:3806)
// and AstYamlWriter (:7194).
final class YamlEmitter {

    /** Takes the lines of the text, each without its line feed. */
    @FunctionalInterface
    interface LineSink {
        void write(String line) throws IOException;
    }

    /** The prefix of the tag of a NATIVE mapping, which a document writes as {@code !}. */
    // C: yamlchan.c AST_TAG.
    static final String AST_TAG = "tag:starlink.ac.uk:ast/";

    private static final Map<String, String> TAGS = Collections.singletonMap("!", AST_TAG);

    /** A scalar that a reader gives the right type whether it is quoted or not. */
    private static final ImplicitTuple ANY_STYLE = new ImplicitTuple(true, true);

    /**
     * The key of a mapping or a string: one that cannot be plain is written with the {@code !} tag
     * ({@code ! 'a: b':}).
     */
    private static final ImplicitTuple PLAIN_ONLY = new ImplicitTuple(true, false);

    private final LineWriter writer;
    private final Emitter emitter;

    /**
     * Creates an emitter.
     *
     * @param sink takes the lines
     * @param indent the Indent attribute
     */
    YamlEmitter(LineSink sink, int indent) {
        writer = new LineWriter(sink);
        DumperOptions options = new DumperOptions();
        options.setAllowUnicode(false);
        // libyaml's yaml_emitter_emit_stream_start.
        options.setIndent(indent < 2 || indent > 9 ? 2 : indent);
        emitter = new Emitter(writer, options);
    }

    /** Collects the emitter's text into lines, and passes each on once it is whole. */
    // The buffer holds one line, and lives as long as one write.
    @SuppressWarnings("PMD.AvoidStringBufferField")
    private static final class LineWriter extends Writer {
        private final LineSink sink;
        private final StringBuilder line = new StringBuilder();

        LineWriter(LineSink sink) {
            this.sink = sink;
        }

        @Override
        public void write(char[] buf, int off, int len) throws IOException {
            int start = off;
            for (int i = off; i < off + len; i++) {
                if (buf[i] == '\n') {
                    line.append(buf, start, i - start);
                    start = i + 1;
                    passOn();
                }
            }
            line.append(buf, start, off + len - start);
        }

        private void passOn() throws IOException {
            String text = line.toString();
            line.setLength(0);
            sink.write(text);
        }

        /** Passes on any text that no line feed ended, as a last line. */
        void end() throws IOException {
            if (line.length() > 0) {
                passOn();
            }
        }

        @Override
        public void flush() {
            // A line is passed on when it is whole.
        }

        @Override
        public void close() {
            // The sink is not this writer's to close.
        }
    }

    /**
     * Emits an event.
     *
     * @throws AstException with status {@code AST__LYAML} if the emitter refuses it
     */
    // C: yamlchan.c EMIT_CHECK and AstYamlEmitterError (:6996).
    private void emit(Event event) throws IOException {
        try {
            emitter.emit(event);
        } catch (YAMLException e) {
            AstException err = Ast.withContext(
                    Ast.err(AstException.AST__LYAML, "astWrite(YamlChan): Failed to emit YAML event."),
                    "SnakeYAML emitter: " + e.getMessage());
            err.addSuppressed(e);
            throw err;
        }
    }

    private void scalar(String value, ImplicitTuple implicit, boolean quote) throws IOException {
        emit(new ScalarEvent(
                null,
                null,
                implicit,
                value,
                null,
                null,
                quote ? DumperOptions.ScalarStyle.SINGLE_QUOTED : DumperOptions.ScalarStyle.PLAIN));
    }

    /** Starts the document: YAML 1.1, with {@code !} for {@link #AST_TAG}. */
    void startDocument() throws IOException {
        emit(new StreamStartEvent(null, null));
        emit(new DocumentStartEvent(null, null, true, DumperOptions.Version.V1_1, TAGS));
    }

    /** Ends the document with {@code ...}, and passes on its last line. */
    void endDocument() throws IOException {
        emit(new DocumentEndEvent(null, null, true));
        emit(new StreamEndEvent(null, null));
        writer.end();
    }

    /**
     * Starts a block mapping.
     *
     * @param key the key it is the value of, or null for the document's own mapping
     * @param tag its tag, without {@link #AST_TAG}, or null for none
     */
    void startMapping(String key, String tag) throws IOException {
        if (key != null) {
            scalar(key, PLAIN_ONLY, false);
        }
        emit(new MappingStartEvent(
                null, tag == null ? null : AST_TAG + tag, tag == null, null, null, DumperOptions.FlowStyle.BLOCK));
    }

    /** Ends the mapping started last. */
    void endMapping() throws IOException {
        emit(new MappingEndEvent(null, null));
    }

    /**
     * Writes a string.
     *
     * @param key its key
     * @param value the string
     * @param quote whether to put it in single quotes; one that holds a character only an escape can
     *     give is put in double quotes
     */
    void string(String key, String value, boolean quote) throws IOException {
        scalar(key, PLAIN_ONLY, false);
        scalar(value, ANY_STYLE, quote);
    }

    /**
     * Writes a double.
     *
     * @param key its key
     * @param value the double
     * @param exact whether to write all its digits ({@link #fmtDouble})
     */
    void number(String key, double value, boolean exact) throws IOException {
        scalar(key, ANY_STYLE, false);
        scalar(fmtDouble(value, exact), ANY_STYLE, false);
    }

    /** Writes an integer {@code value} under {@code key}. */
    void number(String key, long value) throws IOException {
        scalar(key, ANY_STYLE, false);
        scalar(Long.toString(value), ANY_STYLE, false);
    }

    /**
     * {@code value} as text that a YAML 1.1 reader takes to be a floating-point number.
     *
     * <p>A finite value has 17 significant digits, zero of either sign is {@code 0.0}, and there is
     * always a decimal point in the mantissa ({@code 1.0e+20}). Unless {@code exact} is true, a value
     * has 15 significant digits if 17 would make it 10 or more characters longer. {@code AST__BAD} and
     * NaN are {@code .nan}, and the infinities {@code .inf} and {@code -.inf}.
     */
    // C: yamlchan.c FmtDouble (:3806), with the 100-character buffer of every caller, which is never
    // too short.
    static String fmtDouble(double value, boolean exact) {
        if (value == AstObject.AST__BAD || Double.isNaN(value)) {
            return ".nan";
        }
        if (Double.isInfinite(value)) {
            return value > 0.0 ? ".inf" : "-.inf";
        }
        String text = NativeWriter.formatDoubleG(value, NativeWriter.DBL_DIG - 2);
        String longer = NativeWriter.formatDoubleG(value, NativeWriter.DBL_DIG);
        if (exact || longer.length() <= text.length() + 9) {
            text = longer;
        }
        if (text.indexOf('.') < 0) {
            int e = text.indexOf('e');
            text = e < 0 ? text + ".0" : text.substring(0, e) + ".0" + text.substring(e);
        }
        return text;
    }
}
