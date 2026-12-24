package uk.ac.starlink.ast;

import java.io.IOException;
import java.io.Reader;
import uk.ac.starlink.ast.snakeyaml.DumperOptions;
import uk.ac.starlink.ast.snakeyaml.LoaderOptions;
import uk.ac.starlink.ast.snakeyaml.error.YAMLException;
import uk.ac.starlink.ast.snakeyaml.events.AliasEvent;
import uk.ac.starlink.ast.snakeyaml.events.CollectionStartEvent;
import uk.ac.starlink.ast.snakeyaml.events.Event;
import uk.ac.starlink.ast.snakeyaml.events.ScalarEvent;
import uk.ac.starlink.ast.snakeyaml.parser.Parser;
import uk.ac.starlink.ast.snakeyaml.parser.ParserImpl;
import uk.ac.starlink.ast.snakeyaml.reader.ReaderException;
import uk.ac.starlink.ast.snakeyaml.reader.StreamReader;

/**
 * Reads the events of the YAML text a Channel's source gives.
 *
 * <p>A line is taken from the source only when the parser needs more characters. Empty lines are
 * dropped, and each line kept ends with a line feed.
 */
final class YamlEventReader {

    private final LineReader lines;

    /** The parser, or null until the first event is asked for, as it reads ahead when it is made. */
    private Parser parser;

    /** Whether the stream has ended or failed, after which there are no events. */
    private boolean done;

    /**
     * Creates a reader of events.
     *
     * @param source gives the lines of the text
     * @param verbose whether to copy each line kept to standard output
     */
    YamlEventReader(NativeStream.LineSource source, boolean verbose) {
        lines = new LineReader(source, verbose);
    }

    /** The characters of the lines of a source. */
    // C: yamlchan.c AstYamlReader (:7075).
    private static final class LineReader extends Reader {
        private final NativeStream.LineSource source;
        private final boolean verbose;

        /** The line being read, with its line feed, and the characters of it already read. */
        private String line = "";

        private int pos;

        /** Whether the source has no more lines; it is not asked again. */
        private boolean ended;

        /** What the source threw, which the parser reports as an error of its own. */
        private IOException failure;

        LineReader(NativeStream.LineSource source, boolean verbose) {
            this.source = source;
            this.verbose = verbose;
        }

        @Override
        public int read(char[] buf, int off, int len) throws IOException {
            if (pos == line.length() && !nextLine()) {
                return -1;
            }
            int n = Math.min(len, line.length() - pos);
            line.getChars(pos, pos + n, buf, off);
            pos += n;
            return n;
        }

        /** Takes the next line that is not empty, and gives whether there is one. */
        @SuppressWarnings("PMD.SystemPrintln") // where C writes the lines of a verbose read
        private boolean nextLine() throws IOException {
            while (!ended) {
                String text;
                try {
                    text = source.next();
                } catch (IOException e) {
                    failure = e;
                    throw e;
                }
                if (text == null) {
                    ended = true;
                } else if (!text.isEmpty()) {
                    if (verbose) {
                        System.out.println(text);
                    }
                    line = text + '\n';
                    pos = 0;
                    return true;
                }
            }
            return false;
        }

        @Override
        public void close() {
            // The source is not this reader's to close.
        }
    }

    /**
     * The next event.
     *
     * @throws IOException if the source throws it
     * @throws AstException with status {@code AST__LYAML} if the text is not YAML, or {@code
     *     AST__INTER} if the stream has ended or failed
     */
    @SuppressWarnings("PMD.PreserveStackTrace") // the source's exception is the one the parser wrapped
    YamlEvent next() throws IOException {
        if (done) {
            throw Ast.err(AstException.AST__INTER, "astRead(YamlChan): no YAML event is left in the stream.");
        }
        done = true;
        Event event;
        try {
            if (parser == null) {
                LoaderOptions options = new LoaderOptions();
                // SnakeYAML's limit is a guard for the Java objects it can build, which are not used.
                options.setCodePointLimit(Integer.MAX_VALUE);
                parser = new ParserImpl(new StreamReader(lines), options);
            }
            event = parser.getEvent();
        } catch (ReaderException e) {
            // Its message does not give the character or its place, which its string does.
            throw parseError(e, e.toString());
        } catch (YAMLException e) {
            if (lines.failure != null) {
                throw lines.failure;
            }
            throw parseError(e, e.getMessage());
        }
        YamlEvent result = convert(event);
        done = result.kind == YamlEvent.Kind.STREAM_END;
        return result;
    }

    private static AstException parseError(YAMLException e, String text) {
        AstException err = Ast.err(AstException.AST__LYAML, "astRead(YamlChan): SnakeYAML parse error:\n" + text);
        err.initCause(e);
        return err;
    }

    private static YamlEvent convert(Event event) {
        switch (event.getEventId()) {
            case StreamStart:
                return plain(YamlEvent.Kind.STREAM_START);
            case StreamEnd:
                return plain(YamlEvent.Kind.STREAM_END);
            case DocumentStart:
                return plain(YamlEvent.Kind.DOCUMENT_START);
            case DocumentEnd:
                return plain(YamlEvent.Kind.DOCUMENT_END);
            case MappingStart:
                return start(YamlEvent.Kind.MAPPING_START, (CollectionStartEvent) event);
            case MappingEnd:
                return plain(YamlEvent.Kind.MAPPING_END);
            case SequenceStart:
                return start(YamlEvent.Kind.SEQUENCE_START, (CollectionStartEvent) event);
            case SequenceEnd:
                return plain(YamlEvent.Kind.SEQUENCE_END);
            case Scalar:
                ScalarEvent scalar = (ScalarEvent) event;
                DumperOptions.ScalarStyle style = scalar.getScalarStyle();
                return new YamlEvent(
                        YamlEvent.Kind.SCALAR,
                        scalar.getAnchor(),
                        scalar.getTag(),
                        // C reads the text as a C string, which ends at a NUL.
                        Channel.endAtNul(scalar.getValue()),
                        style == DumperOptions.ScalarStyle.SINGLE_QUOTED
                                || style == DumperOptions.ScalarStyle.DOUBLE_QUOTED);
            case Alias:
                return new YamlEvent(YamlEvent.Kind.ALIAS, ((AliasEvent) event).getAnchor(), null, null, false);
            default:
                throw Ast.err(
                        AstException.AST__INTER,
                        "astRead(YamlChan): unexpected YAML event " + event.getEventId()
                                + " (internal AST programming error).");
        }
    }

    private static YamlEvent plain(YamlEvent.Kind kind) {
        return new YamlEvent(kind, null, null, null, false);
    }

    private static YamlEvent start(YamlEvent.Kind kind, CollectionStartEvent event) {
        return new YamlEvent(kind, event.getAnchor(), event.getTag(), null, false);
    }
}
