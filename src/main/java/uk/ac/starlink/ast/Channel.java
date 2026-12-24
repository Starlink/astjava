package uk.ac.starlink.ast;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * Reads Objects from text and writes them as text, in AST's native format.
 *
 * <p>Writing an Object to a Channel ({@link #write}) produces a textual description of it, and
 * reading from a Channel ({@link #read}) makes a new Object from such a description. A Channel
 * reads its text one line at a time through {@link #source} and writes it through {@link #sink}.
 * By default these read from and write to the streams given to the constructor; a subclass may
 * override them to read from and write to anything else. The attributes {@code SourceFile} and
 * {@code SinkFile}, set through {@link #set}, name a file to read or write instead.
 *
 * <p>The attributes of a Channel are:
 *
 * <ul>
 *   <li>{@code Comment}: whether written text includes comments (default 1).
 *   <li>{@code Full}: how much detail written text includes, -1, 0 or 1 (default 0).
 *   <li>{@code Indent}: the indentation of each level of nested Objects in written text (default
 *       3).
 *   <li>{@code ReportLevel}: which conditions met while reading are reported (default 1).
 *   <li>{@code Skip}: whether a read passes over data between Objects (default 0).
 *   <li>{@code Strict}: whether a reported condition is an error rather than a warning (default
 *       0).
 *   <li>{@code SourceFile} and {@code SinkFile}: files to read from and write to in place of the
 *       source and sink.
 * </ul>
 *
 * <p>Ported from Rust {@code channel/mod.rs}, {@code channel/base.rs} and {@code
 * channel/native.rs}, with the attribute handling of C's channel.c.
 */
public class Channel extends AstObject {

    /**
     * The stream {@link #source} reads and the lines handed back to the source, which a copy
     * shares, as a copy made by C's {@code astCopy} calls the same source function.
     */
    private final Input input;

    /** The stream {@link #sink} writes, or null for standard output. */
    private final OutputStream outStream;

    /** The Comment attribute, or null if unset. */
    private Boolean comment;

    /** The Full attribute (-1, 0 or 1), or null if unset. */
    private Integer full;

    /** The Indent attribute, or null if unset. */
    private Integer indent;

    /** The ReportLevel attribute, or null if unset. */
    private Integer reportLevel;

    /** The Skip attribute, or null if unset. */
    private Boolean skip;

    /** The Strict attribute, or null if unset. */
    private Boolean strict;

    /** The SourceFile attribute, or null if unset; a copy does not inherit it. */
    private String sourceFile;

    /** The SinkFile attribute, or null if unset; a copy does not inherit it. */
    private String sinkFile;

    /** The SourceFile, once a read has opened it. */
    private Utf8Lines fdIn;

    /** The SinkFile, once a write has opened it. */
    private OutputStream fdOut;

    /** Lines a read handed back to the SourceFile, to be read again first. */
    private Deque<String> fileReturned = new ArrayDeque<>();

    /** The input of a Channel, shared by its copies. */
    private static final class Input {
        /** The stream {@link #source} reads, or null for standard input. */
        final InputStream stream;

        /** The lines of {@link #stream}, made by the first read. */
        Utf8Lines reader;

        /** Lines a read handed back to the source, to be read again first. */
        final Deque<String> returned = new ArrayDeque<>();

        /** Whether the source has given a line, to this Channel or a copy. */
        boolean started;

        Input(InputStream stream) {
            this.stream = stream;
        }
    }

    /** The warnings from the most recent read or write. */
    private List<String> warningList = new ArrayList<>();

    /**
     * The transformation functions registered with this Channel for the IntraMaps it reads (C's
     * {@code astIntraReg}), or null if none is.
     */
    private IntraRegistry intraRegistry;

    /**
     * Creates a Channel that reads from {@code in} and writes to {@code out}.
     *
     * @param in the stream to read Objects from, or null for standard input
     * @param out the stream to write Objects to, or null for standard output
     */
    public Channel(InputStream in, OutputStream out) {
        this.input = new Input(in);
        this.outStream = out;
    }

    /**
     * Creates a Channel for a subclass that overrides {@link #source} and {@link #sink}. If it
     * does not, the Channel reads from standard input and writes to standard output.
     */
    protected Channel() {
        this(null, null);
    }

    /**
     * Creates a Channel for a subclass that reads and writes through its own means; the argument
     * is not used.
     *
     * @param dummy not used
     */
    protected Channel(Channel dummy) {
        this(null, null);
    }

    /**
     * Constructs a Channel from its description, as C's {@code astLoadChannel} does. It has no
     * source or sink, so reads standard input and writes standard output.
     */
    Channel(NativeNode node) {
        super(node);
        this.input = new Input(null);
        this.outStream = null;
        NativeNode part = node.section("Channel");
        // Each value is applied as its setter applies it.
        Long v = part.getIntIfSet("Indnt");
        if (v != null) {
            indent = (int) (long) v;
        }
        v = part.getIntIfSet("RpLev");
        if (v != null) {
            reportLevel = (int) (long) v;
        }
        v = part.getIntIfSet("Skip");
        if (v != null) {
            skip = v != 0;
        }
        v = part.getIntIfSet("Strict");
        if (v != null) {
            strict = v != 0;
        }
        v = part.getIntIfSet("Full");
        if (v != null) {
            full = Long.signum(v);
        }
        v = part.getIntIfSet("Comm");
        if (v != null) {
            comment = v != 0;
        }
    }

    @Override
    String dumpComment() {
        return "Basic I/O Channel";
    }

    /**
     * Writes the Object and Channel parts of a description, as channel.c {@code Dump} does: each
     * Channel attribute active when set, and otherwise its default, never helpful.
     */
    @Override
    void dump(NativeNode node) {
        super.dump(node);
        node.writeIsA("Object", "AST Object");
        node.writeInt("Indnt", indent != null, false, getIndent(), "Indentation increment");
        node.writeInt("RpLev", reportLevel != null, false, getReportLevel(), "Error reporting level");
        boolean b = getSkip();
        node.writeInt(
                "Skip",
                skip != null,
                false,
                b ? 1 : 0,
                b ? "Ignore data between Objects" : "No data allowed between Objects");
        b = getStrict();
        // The misspelling is C's, kept so that dumps match.
        String strictOn = "Report errors insead of warnings"; // codespell:ignore insead
        node.writeInt("Strict", strict != null, false, b ? 1 : 0, b ? strictOn : "Report warnings instead of errors");
        int f = getFull();
        String fullComment;
        if (f < 0) {
            fullComment = "Suppress non-essential output";
        } else if (f == 0) {
            fullComment = "Output standard information";
        } else {
            fullComment = "Output maximum information";
        }
        node.writeInt("Full", full != null, false, f, fullComment);
        b = getComment();
        node.writeInt("Comm", comment != null, false, b ? 1 : 0, b ? "Display comments" : "Omit comments");
    }

    /**
     * Completes a copy, which reads from and writes to the same source and sink as this Channel
     * but does not inherit the SourceFile and SinkFile attributes (channel.c {@code Copy}).
     */
    @Override
    void deepCopy() {
        super.deepCopy();
        sourceFile = null;
        sinkFile = null;
        fdIn = null;
        fdOut = null;
        fileReturned = new ArrayDeque<>();
        warningList = new ArrayList<>(warningList);
        if (intraRegistry != null) {
            intraRegistry = intraRegistry.copy();
        }
    }

    /**
     * Registers {@code trans} as the transformation function called {@code name}, so that an
     * IntraMap this Channel reads whose function has that name uses it, in preference to the
     * process-wide table: C's {@code astIntraReg}, whose registrations are process-wide where
     * these belong to the Channel. See {@link IntraRegistry#register}.
     *
     * @param nin the number of input coordinates of the function, or {@link IntraRegistry#AST__ANY}
     * @param nout the number of output coordinates of the function, or {@link
     *     IntraRegistry#AST__ANY}
     */
    void registerIntra(String name, int nin, int nout, Transformer trans) {
        if (intraRegistry == null) {
            intraRegistry = new IntraRegistry();
        }
        intraRegistry.register(name, nin, nout, trans);
    }

    // ------------------------------------------------------------------
    // Source and sink
    // ------------------------------------------------------------------

    /**
     * Reads one line of the text a {@link #read} reads. By default this reads the input stream
     * given to the constructor, or standard input, as UTF-8 text whose lines end in a line feed, a
     * carriage return or both; a line cut inside a character leaves the start of the character to
     * the next line, and what follows a NUL in a line is left out. A subclass may override it to read
     * from anywhere else.
     *
     * @return the line, without its line terminator, or null when there is no more text
     * @throws IOException if the line cannot be read
     */
    protected String source() throws IOException {
        if (input.reader == null) {
            input.reader =
                    new Utf8Lines(new BufferedInputStream(input.stream == null ? System.in : input.stream), true);
        }
        return input.reader.readLine();
    }

    /**
     * Writes one line of the text a {@link #write} writes. By default this writes the line and a
     * newline to the output stream given to the constructor, or standard output. A subclass may
     * override it to write anywhere else.
     *
     * @param line the line, without a line terminator
     * @throws IOException if the line cannot be written
     */
    // The stream belongs to the caller, or is standard output, and stays open.
    @SuppressWarnings("PMD.CloseResource")
    protected void sink(String line) throws IOException {
        OutputStream out = outStream == null ? System.out : outStream;
        out.write(line.getBytes(StandardCharsets.UTF_8));
        out.write('\n');
        out.flush();
    }

    /**
     * The lines of UTF-8 text in a stream, each without its line end. A line feed ends a line, and,
     * if {@code crEnds} is set, so does a carriage return, alone or before a line feed, as {@link
     * BufferedReader#readLine} has it.
     *
     * <p>A line cut inside a character, whose last bytes start a character that the first byte of the
     * next line continues, leaves them to that line, which starts with the character, so that text written in lines
     * cut at a count of bytes, as C's XmlChan writes it with XmlLength set, reads back whole. C reads
     * bytes, and an XmlChan joins its lines with nothing between them (xmlchan.c {@code
     * GetNextChar}, :4939), so the bytes of the character meet again there. A line that keeps a
     * carriage return before its line feed, as each line of text with CRLF line ends does when
     * {@code crEnds} is clear, is cut before the carriage return: the start of a character before
     * it is left to the next line, and the line is its whole characters and the carriage return.
     * Bytes that cannot be decoded are read as U+FFFD, as is the start of a character that the next
     * line does not continue, such as an accented letter of Latin-1 text at the end of a line.
     *
     * <p>A line ends at its first NUL, as a C string does. The bytes from there to the line end are
     * passed over and not kept, as in the binary data of an ASDF file they can be most of the file.
     */
    private static final class Utf8Lines implements Closeable {
        private static final byte[] NONE = new byte[0];

        /** The stream, which can be marked. */
        private final BufferedInputStream in;

        /** Whether a carriage return ends a line. */
        private final boolean crEnds;

        /** The bytes that started a character the last line did not finish. */
        private byte[] carry = NONE;

        /** Whether the last line ended in a carriage return, so that a line feed after it ends nothing. */
        private boolean afterCr;

        Utf8Lines(BufferedInputStream in, boolean crEnds) {
            this.in = in;
            this.crEnds = crEnds;
        }

        /** The next line, or null at the end of the text. */
        String readLine() throws IOException {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            buf.write(carry, 0, carry.length);
            carry = NONE;
            int c = in.read();
            if (afterCr && c == '\n') {
                c = in.read();
            }
            afterCr = false;
            if (c < 0 && buf.size() == 0) {
                return null;
            }
            while (c > 0 && c != '\n' && !(crEnds && c == '\r')) {
                buf.write(c);
                c = in.read();
            }
            boolean nul = c == 0;
            while (c >= 0 && c != '\n' && !(crEnds && c == '\r')) {
                c = in.read();
            }
            afterCr = c == '\r';
            byte[] bytes = buf.toByteArray();
            if (c < 0 || nul) {
                return new String(bytes, StandardCharsets.UTF_8);
            }
            int end = bytes.length > 0 && bytes[bytes.length - 1] == '\r' ? bytes.length - 1 : bytes.length;
            int keep = wholeLength(bytes, end);
            if (keep < end && !continues(bytes, keep, end - keep, firstOfNextLine())) {
                keep = end;
            }
            carry = Arrays.copyOfRange(bytes, keep, end);
            String line = new String(bytes, 0, keep, StandardCharsets.UTF_8);
            return end < bytes.length ? line + '\r' : line;
        }

        /** The first byte of the next line, which is left to be read, or -1 at the end of the text. */
        private int firstOfNextLine() throws IOException {
            in.mark(2);
            int c = in.read();
            if (afterCr && c == '\n') {
                c = in.read();
            }
            in.reset();
            return c;
        }

        /**
         * Whether the byte {@code next} can follow the {@code n} bytes at {@code lead}, which start a
         * UTF-8 sequence: for the second byte, the range that the Unicode Standard's Table 3-7 gives
         * the lead byte, and for the others 0x80 to 0xBF.
         */
        private static boolean continues(byte[] bytes, int lead, int n, int next) {
            int b = n == 1 ? bytes[lead] & 0xFF : 0;
            int low = b == 0xE0 ? 0xA0 : b == 0xF0 ? 0x90 : 0x80;
            int high = b == 0xED ? 0x9F : b == 0xF4 ? 0x8F : 0xBF;
            return next >= low && next <= high;
        }

        /**
         * The length of the first {@code n} bytes of {@code bytes} without the start of a character
         * they end in: the lead byte of a UTF-8 sequence and fewer of its continuation bytes than it
         * needs, each in the range that the Unicode Standard's Table 3-7 allows, so that what is cut
         * off can be completed.
         */
        private static int wholeLength(byte[] bytes, int n) {
            int lead = n - 1;
            while (lead >= 0 && lead > n - 4 && (bytes[lead] & 0xC0) == 0x80) {
                lead--;
            }
            if (lead < 0) {
                return n;
            }
            int b = bytes[lead] & 0xFF;
            int need;
            if (b >= 0xC2 && b <= 0xDF) {
                need = 2;
            } else if (b >= 0xE0 && b <= 0xEF) {
                need = 3;
            } else if (b >= 0xF0 && b <= 0xF4) {
                need = 4;
            } else {
                return n;
            }
            if (n - lead >= need) {
                return n;
            }
            if (n - lead > 1 && !continues(bytes, lead, 1, bytes[lead + 1] & 0xFF)) {
                return n;
            }
            return lead;
        }

        @Override
        public void close() throws IOException {
            in.close();
        }
    }

    /**
     * The next line from the SourceFile, if set, or else the source (channel.c {@code ReadData}).
     * The SourceFile is opened by the first read that needs it.
     */
    String readLine() throws IOException {
        if (sourceFile != null && fdIn == null) {
            if (fdOut != null && sourceFile.equals(sinkFile)) {
                throw Ast.err(
                        AstException.AST__RDERR,
                        "astRead(" + astClass() + "): Failed to open input SourceFile '" + sourceFile
                                + "' - the file is currently being used as the output SinkFile.");
            }
            try {
                fdIn = new Utf8Lines(new BufferedInputStream(Files.newInputStream(Paths.get(sourceFile))), false);
            } catch (IOException e) {
                AstException err = Ast.err(
                        AstException.AST__RDERR,
                        "astRead(" + astClass() + "): Failed to open input SourceFile '" + sourceFile + "' - "
                                + e.getMessage() + ".");
                err.initCause(e);
                throw err;
            }
        }
        if (fdIn != null) {
            String line = fileReturned.pollFirst();
            // C's line read from a file in ReadData: up to a newline, which is dropped.
            return line != null ? line : endAtNul(fdIn.readLine());
        }
        String line = input.returned.pollFirst();
        if (line != null) {
            return line;
        }
        line = source();
        input.started |= line != null;
        return endAtNul(line);
    }

    /**
     * Whether the next line {@link #readLine} gives is the first of its text: the first line of the
     * SourceFile, if one is set, or else the first line the source gives this Channel or a copy.
     */
    boolean atSourceStart() {
        return sourceFile != null ? fdIn == null : !input.started;
    }

    /** {@code line} up to its first NUL, or null if it is null: C reads each line as a C string, which ends there. */
    static String endAtNul(String line) {
        if (line == null) {
            return null;
        }
        int end = line.indexOf('\0');
        return end < 0 ? line : line.substring(0, end);
    }

    /** Hands {@code lines} back to the text being read, to be read again, in order, first. */
    private void returnLines(List<String> lines) {
        Deque<String> q = fdIn != null ? fileReturned : input.returned;
        for (int i = lines.size() - 1; i >= 0; i--) {
            q.addFirst(lines.get(i));
        }
    }

    /**
     * Writes {@code line} to the SinkFile, if set, or else the sink (channel.c {@code
     * WriteData}). The SinkFile is created by the first write that needs it.
     */
    void writeLine(String line) throws IOException {
        if (sinkFile != null && fdOut == null) {
            try {
                fdOut = new BufferedOutputStream(Files.newOutputStream(Paths.get(sinkFile)));
            } catch (IOException e) {
                AstException err = Ast.err(
                        AstException.AST__WRERR,
                        "astWrite(" + astClass() + "): Failed to open output SinkFile '" + sinkFile + "' - "
                                + e.getMessage() + ".");
                err.initCause(e);
                throw err;
            }
        }
        if (fdOut != null) {
            fdOut.write(line.getBytes(StandardCharsets.UTF_8));
            fdOut.write('\n');
            return;
        }
        sink(line);
    }

    // C's fclose ignores a failure to close, as this does.
    @SuppressWarnings("PMD.EmptyCatchBlock")
    private static void closeQuietly(Closeable c) {
        if (c != null) {
            try {
                c.close();
            } catch (IOException e) {
                // Ignored, as C ignores it.
            }
        }
    }

    // ------------------------------------------------------------------
    // Reading and writing
    // ------------------------------------------------------------------

    /**
     * Reads the next Object from this Channel. The class of the Object depends on the text read.
     * The lines of one Object are read and the rest are left for the next read; with Skip set,
     * other lines before the Object are passed over. The warnings of the previous read or write
     * are discarded, and {@link #warnings} gives those of this one: each item in the description
     * that no class recognises is reported, as a warning or, with Strict set, as an error.
     *
     * <p>An Object read that implements {@link NeedsChannelizing} has its {@code unChannelize}
     * method called, as jniast's Channel calls it; an exception it throws is passed on unchanged.
     *
     * @return the Object read, or null if there are no more Objects to read
     * @throws IOException if {@link #source} throws it
     * @throws AstException with status {@code AST__BADIN} if a line cannot be interpreted while
     *     Skip is not set, an Object does not start with a {@code Begin} line, its classes are out
     *     of order, its {@code End} line is missing, or Strict is set and an item is not
     *     recognised; {@code AST__EOCHN} if the text ends within an Object; {@code AST__LDERR} if
     *     an Object's {@code End} line comes before the data of all of its classes or Objects are
     *     nested more than 130 deep; {@code
     *     AST__OCLUK} if an Object's class is unknown; {@code AST__RDERR} if the SourceFile cannot
     *     be opened; or the error of making the Object from its description
     */
    public AstObject read() throws IOException {
        warningList.clear();
        NativeStream reader = new NativeStream(this::readLine, astClass(), getStrict(), getReportLevel());
        List<String> returned = new ArrayList<>();
        AstObject obj;
        try {
            obj = readObject(reader, mark -> returned.addAll(reader.lines.subList(mark, reader.lines.size())));
        } finally {
            warningList = new ArrayList<>(reader.warnings);
            returnLines(returned);
        }
        unChannelize(obj);
        return obj;
    }

    /**
     * C's {@code Read} for a Channel: the next Object {@code reader} reads, loaded, or null at the
     * end of the data. When a loader fails, or an item no loader reads is an error (Strict set),
     * {@code rewind} is given the reader's mark where C raised it, before the error is thrown.
     */
    AstObject readObject(NativeStream reader, IntConsumer rewind) throws IOException {
        String cls = reader.channelClass();
        NativeStream.ReadObject object = reader.read(true, getSkip());
        if (object == null) {
            return null;
        }
        return withIntraRegistry(() -> load(object, reader, rewind, cls));
    }

    /**
     * The Object {@code node} describes, loaded by the loader of its class while the IntraMap
     * loader can find the functions registered with this Channel.
     */
    AstObject loadDescription(NativeNode node) {
        return withIntraRegistry(() -> ObjectRegistry.load(node));
    }

    /**
     * The Object {@code loading} gives, made while the IntraMap loader can find the functions
     * registered with this Channel.
     */
    private AstObject withIntraRegistry(Supplier<AstObject> loading) {
        IntraRegistry previous = IntraRegistry.enter(intraRegistry);
        try {
            return loading.get();
        } finally {
            IntraRegistry.restore(previous);
        }
    }

    /** The Object {@code object} describes, loaded as {@link #readObject} loads it. */
    private static AstObject load(NativeStream.ReadObject object, NativeStream reader, IntConsumer rewind, String cls) {
        AstObject loaded;
        try {
            loaded = ObjectRegistry.load(object.node);
        } catch (AstException e) {
            // C reads each class's part as its loader starts, so it has read only to the end of
            // the part of the class whose loader failed; the rest is left for the next read.
            if (object.node.progress != null && object.node.progress.mark >= 0) {
                rewind.accept(object.node.progress.mark);
            }
            // channel.c:2672
            throw Ast.withContext(e, "Error while reading a " + object.node.className + " from a " + cls + ".");
        }
        // C loads every nested Object it reads, so one no loader read is loaded here, and an
        // error loading it fails the read. A class this library cannot load is left.
        NativeStream.Failure failure = reader.reportObject(object, (node, key) -> {
            if (ObjectRegistry.isRegistered(node.className)) {
                ObjectRegistry.loadNested(node, key);
            }
        });
        if (failure != null) {
            rewind.accept(failure.mark);
            throw Ast.withContext(
                    failure.error, "Error while reading a " + object.node.className + " from a " + cls + ".");
        }
        return loaded;
    }

    /**
     * Writes an Object to this Channel, after any written before, as AST's native text. The
     * warnings of the previous read or write are discarded.
     *
     * <p>An Object that implements {@link NeedsChannelizing} has its {@code channelize} method
     * called before it is written, and its {@code unChannelize} method after, as jniast's Channel
     * calls them; an exception either throws is passed on unchanged, and one from {@code
     * channelize} stops the write before anything is written.
     *
     * @param obj the Object to write
     * @return the number of Objects written: 1
     * @throws IOException if {@link #sink} throws it
     * @throws AstException with status {@code AST__WRERR} if the SinkFile cannot be opened
     */
    public int write(AstObject obj) throws IOException {
        channelize(obj);
        warningList.clear();
        String text = NativeWriter.render(NativeNode.of(obj), options());
        for (String line : NativeReader.lines(text)) {
            writeLine(line);
        }
        flushSinkFile();
        unChannelize(obj);
        return 1;
    }

    /** Flushes the SinkFile if a write has opened it. */
    void flushSinkFile() throws IOException {
        if (fdOut != null) {
            fdOut.flush();
        }
    }

    /**
     * Calls the {@code channelize} method of {@code obj} if it implements {@link
     * NeedsChannelizing}, as jniast's Channel and FitsChan writes do (jni/Channel.c and
     * jni/FitsChan.c {@code write}), passing on any exception unchanged, as the JNI code does
     * whether or not the calling method declares it.
     */
    // NeedsChannelizing.channelize is declared to throw any Exception.
    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    static void channelize(AstObject obj) {
        if (obj instanceof NeedsChannelizing) {
            try {
                ((NeedsChannelizing) obj).channelize();
            } catch (Exception e) {
                throw Channel.<RuntimeException>passOn(e);
            }
        }
    }

    /**
     * Calls the {@code unChannelize} method of {@code obj} if it implements {@link
     * NeedsChannelizing}, as jniast's Channel and FitsChan reads and writes do, passing on any
     * exception unchanged.
     */
    // NeedsChannelizing.unChannelize is declared to throw any Exception.
    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    static void unChannelize(AstObject obj) {
        if (obj instanceof NeedsChannelizing) {
            try {
                ((NeedsChannelizing) obj).unChannelize();
            } catch (Exception e) {
                throw Channel.<RuntimeException>passOn(e);
            }
        }
    }

    /**
     * Throws {@code e} as it is, checked or not, as an exception pending in jniast's JNI code
     * reaches the Java caller whatever the native method declares.
     */
    // The cast is unchecked by design: the compiler takes E to be unchecked, and e is thrown as it is.
    @SuppressWarnings({"unchecked", "TypeParameterUnusedInFormals"})
    private static <E extends Exception> RuntimeException passOn(Exception e) throws E {
        throw (E) e;
    }

    /** The options this Channel writes with. */
    ChannelOptions options() {
        return new ChannelOptions(getComment(), getFull(), getIndent());
    }

    /**
     * The text a Channel with the given Comment and Full and the default Indent writes for {@code
     * obj}.
     */
    static String text(AstObject obj, boolean comment, int full) {
        return NativeWriter.render(NativeNode.of(obj), new ChannelOptions(comment, full, 3));
    }

    /**
     * Returns the warnings from the most recent {@link #read} or {@link #write}, or null if there
     * were none. A warning reports a condition that did not stop the read or write but may leave
     * the Object read or written different from the original in some respect, such as an item in
     * a description that no class recognises, which is ignored. The ReportLevel attribute selects
     * the conditions reported, and the Strict attribute makes them errors instead.
     *
     * <p>The keys of the KeyMap are {@code Warning_1}, {@code Warning_2}, ... in the order the
     * warnings were issued, and each value is the text of one warning. A new KeyMap is made at
     * each call.
     *
     * @return a KeyMap holding the warnings, or null
     */
    public KeyMap warnings() {
        if (warningList.isEmpty()) {
            return null;
        }
        KeyMap km = new KeyMap();
        for (int i = 0; i < warningList.size(); i++) {
            km.mapPut0C("Warning_" + (i + 1), warningList.get(i), " ");
        }
        return km;
    }

    /** Discards the warnings of the previous read or write, as C's {@code astRead} does first. */
    void clearWarnings() {
        warningList.clear();
    }

    /** Adds a warning to those {@link #warnings} gives for the most recent read or write. */
    void addWarning(String text) {
        warningList.add(text);
    }

    /**
     * Keeps the warning {@code msg} of a condition of importance {@code level}, if the ReportLevel is
     * at least {@code level}; otherwise does nothing.
     *
     * @param cls the class named in the error
     * @param level the importance of the condition
     * @param msg the text of the warning
     * @param method the routine named in the error
     * @throws AstException with status {@code AST__BADIN}, its message {@code <method>(<cls>):
     *     <msg>}, in place of the warning when Strict is set
     */
    // C: channel.c AddWarning (:420-522). Its NULL-message form, which frees the warnings, is the
    // clearWarnings each read and write starts with.
    void addWarning(String cls, int level, String msg, String method) {
        if (getReportLevel() >= level) {
            if (getStrict()) {
                throw Ast.err(AstException.AST__BADIN, method + "(" + cls + "): " + msg);
            }
            warningList.add(msg);
        }
    }

    /** The texts of the warnings from the most recent read or write. */
    List<String> warningTexts() {
        return new ArrayList<>(warningList);
    }

    // ------------------------------------------------------------------
    // Attributes
    // ------------------------------------------------------------------

    /**
     * Gets the Comment attribute: whether written text includes comments describing each item
     * (default true).
     *
     * @return the Comment attribute
     */
    public boolean getComment() {
        return comment == null || comment;
    }

    /**
     * Sets the Comment attribute.
     *
     * @param comment whether written text includes comments
     */
    public void setComment(boolean comment) {
        this.comment = comment;
    }

    /**
     * Gets the Full attribute: how much detail written text includes (default 0). With -1 no
     * default values are written; with 0 the default values useful to a reader are written as
     * comments; with 1 every default value is written as a comment, and the class marker of each
     * class that wrote no items is written too.
     *
     * @return the Full attribute, -1, 0 or 1
     */
    public int getFull() {
        return full == null ? 0 : full;
    }

    /**
     * Sets the Full attribute. Any positive value is stored as 1 and any negative one as -1.
     *
     * @param full the level of detail
     */
    public void setFull(int full) {
        this.full = Integer.signum(full);
    }

    /** The Indent attribute: the indentation of each level of nesting (default 3). */
    int getIndent() {
        return indent == null ? 3 : indent;
    }

    /** Sets the Indent attribute; any value is stored, a negative one writing what 0 would. */
    void setIndent(int indent) {
        this.indent = indent;
    }

    /**
     * Gets the ReportLevel attribute: which conditions met while reading are reported (default 1).
     * 0 reports none; 1 reports those that change significant information, such as an item in a
     * description that no class recognises; 2 also reports significant default values; 3 reports
     * any other condition of interest. A Channel meets only conditions of level 1.
     *
     * @return the ReportLevel attribute
     */
    public int getReportLevel() {
        return reportLevel == null ? 1 : reportLevel;
    }

    /**
     * Sets the ReportLevel attribute.
     *
     * @param reportLevel the level
     */
    public void setReportLevel(int reportLevel) {
        this.reportLevel = reportLevel;
    }

    /**
     * Gets the Skip attribute: whether a read passes over data between Objects (default false).
     * When it is false, the text must hold nothing but Object descriptions, comments and blank
     * lines.
     *
     * @return the Skip attribute
     */
    public boolean getSkip() {
        return skip != null && skip;
    }

    /**
     * Sets the Skip attribute.
     *
     * @param skip whether a read passes over data between Objects
     */
    public void setSkip(boolean skip) {
        this.skip = skip;
    }

    /**
     * Gets the Strict attribute: whether a condition a read reports is an error rather than a
     * warning (default false).
     *
     * @return the Strict attribute
     */
    public boolean getStrict() {
        return strict != null && strict;
    }

    /**
     * Sets the Strict attribute.
     *
     * @param strict whether reported conditions are errors
     */
    public void setStrict(boolean strict) {
        this.strict = strict;
    }

    /** The SourceFile attribute, or null when unset. */
    String getSourceFile() {
        return sourceFile;
    }

    /** Sets the SourceFile, closing any file open for the last one; the next read opens it. */
    void setSourceFile(String name) {
        closeQuietly(fdIn);
        fdIn = null;
        fileReturned.clear();
        sourceFile = name;
    }

    /** Clears the SourceFile, closing any file open for it, so that reads return to the source. */
    void clearSourceFile() {
        setSourceFile(null);
    }

    /** The SinkFile attribute, or null when unset. */
    String getSinkFile() {
        return sinkFile;
    }

    /** Sets the SinkFile, closing any file open for the last one; the next write creates it. */
    void setSinkFile(String name) {
        closeQuietly(fdOut);
        fdOut = null;
        sinkFile = name;
    }

    /** Clears the SinkFile, closing any file open for it, so that writes return to the sink. */
    void clearSinkFile() {
        setSinkFile(null);
    }

    @Override
    String getAttrib(String attrib) {
        switch (attrib) {
            case "comment":
                return getComment() ? "1" : "0";
            case "full":
                return Integer.toString(getFull());
            case "indent":
                return Integer.toString(getIndent());
            case "reportlevel":
                return Integer.toString(getReportLevel());
            case "skip":
                return getSkip() ? "1" : "0";
            case "sourcefile":
                return sourceFile == null ? "" : sourceFile;
            case "sinkfile":
                return sinkFile == null ? "" : sinkFile;
            case "strict":
                return getStrict() ? "1" : "0";
            default:
                return super.getAttrib(attrib);
        }
    }

    @Override
    void setAttrib(String attrib, String value) {
        Integer ival = CScan.scanInt(value);
        if ("comment".equals(attrib) && ival != null) {
            setComment(ival != 0);
        } else if ("full".equals(attrib) && ival != null) {
            setFull(ival);
        } else if ("indent".equals(attrib) && ival != null) {
            setIndent(ival);
        } else if ("reportlevel".equals(attrib) && ival != null) {
            setReportLevel(ival);
        } else if ("skip".equals(attrib) && ival != null) {
            setSkip(ival != 0);
        } else if ("sinkfile".equals(attrib) && value.indexOf('\n') < 0) {
            setSinkFile(value);
        } else if ("sourcefile".equals(attrib) && value.indexOf('\n') < 0) {
            setSourceFile(value);
        } else if ("strict".equals(attrib) && ival != null) {
            setStrict(ival != 0);
        } else {
            super.setAttrib(attrib, value);
        }
    }

    @Override
    boolean testAttrib(String attrib) {
        switch (attrib) {
            case "comment":
                return comment != null;
            case "full":
                return full != null;
            case "indent":
                return indent != null;
            case "reportlevel":
                return reportLevel != null;
            case "skip":
                return skip != null;
            case "sourcefile":
                return sourceFile != null;
            case "sinkfile":
                return sinkFile != null;
            case "strict":
                return strict != null;
            default:
                return super.testAttrib(attrib);
        }
    }

    @Override
    void clearAttrib(String attrib) {
        switch (attrib) {
            case "comment":
                comment = null;
                break;
            case "full":
                full = null;
                break;
            case "indent":
                indent = null;
                break;
            case "reportlevel":
                reportLevel = null;
                break;
            case "skip":
                skip = null;
                break;
            case "sourcefile":
                clearSourceFile();
                break;
            case "sinkfile":
                clearSinkFile();
                break;
            case "strict":
                strict = null;
                break;
            default:
                super.clearAttrib(attrib);
        }
    }
}
