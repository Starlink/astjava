package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * Translation of Rust {@code tests/test_nesting_limits.rs}: input nested beyond a reader's limit is
 * refused with an error rather than overflowing the stack, and input nested exactly to the limit
 * still reads.
 *
 * <p>The C library's recursive readers have no such limits; a dump or a unit string nested deep
 * enough crashes it, and its MathMap parser does not recurse. Each read here runs on a thread with
 * a 512 KiB stack, a quarter of the stack the Rust tests give theirs, so that a reader that
 * recursed without a limit would overflow it.
 *
 * <p>The refusals give the message Rust gives, with the context lines C's reader and MathMap
 * compiler add to any error from a nested Object or an expression.
 */
class NestingLimitsTest {

    /** Rust's {@code MAX_NATIVE_NESTING}. */
    private static final int MAX_NATIVE_NESTING = 130;

    /** Rust's {@code MAX_EXPRESSION_NESTING}. */
    private static final int MAX_EXPRESSION_NESTING = 100;

    /** Rust's {@code MAX_UNIT_NESTING}. */
    private static final int MAX_UNIT_NESTING = 100;

    /** Far deeper than any reader's limit. */
    private static final int DEEP = 100_000;

    /** The stack of the thread each read runs on. */
    private static final long SMALL_STACK = 512 * 1024;

    /** The stack of the thread that builds and writes the deep Objects the tests read. */
    private static final long LARGE_STACK = 256L * 1024 * 1024;

    /**
     * Runs {@code task} on a thread with a stack of {@code size} bytes and gives what it gives,
     * passing on an exception it throws; any other failure, such as a {@link StackOverflowError},
     * fails the test.
     */
    private static <T> T onStack(long size, Supplier<T> task) {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        Thread t = new Thread(null, () -> result.set(task.get()), "nesting limits", size);
        t.setUncaughtExceptionHandler((th, e) -> thrown.set(e));
        t.start();
        try {
            t.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError("interrupted", e);
        }
        Throwable e = thrown.get();
        if (e instanceof RuntimeException) {
            throw (RuntimeException) e;
        }
        if (e != null) {
            throw new AssertionError("the task failed with " + e, e);
        }
        return result.get();
    }

    /** The result of {@code task}, run on a 512 KiB stack. */
    static <T> T onSmallStack(Supplier<T> task) {
        return onStack(SMALL_STACK, task);
    }

    /** A Native dump of CmpMaps nested {@code depth} deep, each with a UnitMap as its second Mapping. */
    private static String nestedCmpMaps(int depth) {
        StringBuilder dump = new StringBuilder();
        for (int i = 1; i < depth; i++) {
            dump.append(" Begin CmpMap\n Nin = 1\n IsA Mapping\n MapA =\n");
        }
        dump.append(" Begin UnitMap\n Nin = 1\n IsA Mapping\n End UnitMap\n");
        for (int i = 1; i < depth; i++) {
            dump.append(" MapB =\n Begin UnitMap\n Nin = 1\n IsA Mapping\n End UnitMap\n End CmpMap\n");
        }
        return dump.toString();
    }

    private static String repeat(String s, int count) {
        StringBuilder b = new StringBuilder(s.length() * count);
        for (int i = 0; i < count; i++) {
            b.append(s);
        }
        return b.toString();
    }

    /** {@code inner} in {@code depth} pairs of parentheses. */
    private static String parenthesised(String inner, int depth) {
        return repeat("(", depth) + inner + repeat(")", depth);
    }

    /** {@code operand} joined by {@code operator} to make {@code count} operands. */
    private static String chain(String operand, String operator, int count) {
        StringBuilder b = new StringBuilder(operand);
        for (int i = 1; i < count; i++) {
            b.append(operator).append(operand);
        }
        return b.toString();
    }

    private static MathMap mathMap(String fwd, String inv) {
        return new MathMap(1, 1, new String[] {"y = " + fwd}, new String[] {"x = " + inv});
    }

    /** A MathMap whose expressions are nested {@code depth} deep in parentheses. */
    private static MathMap parenthesisedMathMap(int depth) {
        return mathMap(parenthesised("x", depth), parenthesised("y", depth));
    }

    /**
     * A MathMap whose expressions raise to a power {@code depth} times; {@code **} takes its right
     * operand first, so each nests the rest.
     */
    private static MathMap powerMathMap(int depth) {
        return mathMap(chain("x", "**", depth + 1), chain("y", "**", depth + 1));
    }

    private static FluxFrame fluxUnit(String unit) {
        FluxFrame frame = new FluxFrame(AstObject.AST__BAD, null);
        frame.setUnit(1, unit);
        return frame;
    }

    /** A unit nested {@code depth} deep in parentheses. */
    private static FluxFrame parenthesisedUnit(int depth) {
        return fluxUnit(parenthesised("Jy", depth));
    }

    /** A unit that multiplies {@code depth} times; each product nests those before it. */
    private static FluxFrame productUnit(int depth) {
        return fluxUnit(chain("Jy", "*", depth + 1));
    }

    /** Checks that {@code e} has {@code status} and the messages {@code messages}. */
    private static void assertRefused(AstException e, int status, String... messages) {
        assertEquals(status, e.getStatus(), e.getMsgText());
        assertEquals(String.join("\n", messages), e.getMsgText());
    }

    private static final String TOO_DEEP_NATIVE = "Objects nested more than 130 deep cannot be read.";

    @Test
    void aDumpNestedBeyondTheLimitIsRefused() {
        String dump = nestedCmpMaps(DEEP);
        AstException e = assertThrows(AstException.class, () -> onSmallStack(() -> ChannelText.read(dump)));
        assertRefused(
                e,
                AstException.AST__LDERR,
                "astRead(Channel): " + TOO_DEEP_NATIVE,
                "Failed to read the \"mapa\" Object value.",
                "Error while reading a CmpMap from a Channel.");
    }

    @Test
    void aDumpNestedOneBeyondTheLimitIsRefused() {
        String dump = nestedCmpMaps(MAX_NATIVE_NESTING + 1);
        AstException e = assertThrows(AstException.class, () -> onSmallStack(() -> ChannelText.read(dump)));
        assertRefused(
                e,
                AstException.AST__LDERR,
                "astRead(Channel): " + TOO_DEEP_NATIVE,
                "Failed to read the \"mapa\" Object value.",
                "Error while reading a CmpMap from a Channel.");
    }

    @Test
    void aDumpNestedToTheLimitLoads() {
        String dump = nestedCmpMaps(MAX_NATIVE_NESTING);
        assertEquals(MAX_NATIVE_NESTING, dumpDepth(dump));
        AstObject obj = onSmallStack(() -> ChannelText.read(dump));
        assertEquals("CmpMap", obj.astClass());
    }

    @Test
    void anExpressionNestedBeyondTheLimitIsRefused() {
        String tooDeep = "astInitMathMap(MathMap): The expression is nested more than 100 deep.";
        String context = "Error in forward transformation function 1.";
        AstException e = assertThrows(AstException.class, () -> onSmallStack(() -> parenthesisedMathMap(DEEP)));
        assertRefused(e, AstException.AST__MIOPA, tooDeep, context);
        e = assertThrows(AstException.class, () -> onSmallStack(() -> powerMathMap(DEEP)));
        assertRefused(e, AstException.AST__MIOPA, tooDeep, context);
        e = assertThrows(
                AstException.class, () -> onSmallStack(() -> parenthesisedMathMap(MAX_EXPRESSION_NESTING + 1)));
        assertRefused(e, AstException.AST__MIOPA, tooDeep, context);
        e = assertThrows(AstException.class, () -> onSmallStack(() -> powerMathMap(MAX_EXPRESSION_NESTING + 1)));
        assertRefused(e, AstException.AST__MIOPA, tooDeep, context);
    }

    /** A MathMap whose expressions are the variable with {@code depth} copies of {@code pre} and {@code post} around it. */
    private static MathMap wrappedMathMap(String pre, String post, int depth) {
        return mathMap(repeat(pre, depth) + "x" + repeat(post, depth), repeat(pre, depth) + "y" + repeat(post, depth));
    }

    /**
     * A chain of unary operators and nested function calls, whose arguments the Rust port's parser
     * reads each one level deeper, are held to the same limit. C, which has no limit, compiles
     * each; at {@code 51123135} it gives 2 for 100 minus signs before 2 and for {@code max(1,}
     * nested 100 deep around 2.
     */
    @Test
    void unaryOperatorsAndFunctionCallsAreNestedToTheLimit() {
        double[] in = {2.0};
        assertEquals(
                2.0,
                onSmallStack(() -> wrappedMathMap("-", "", MAX_EXPRESSION_NESTING))
                        .tran1(1, in, true)[0]);
        assertEquals(
                2.0,
                onSmallStack(() -> wrappedMathMap("max(1,", ")", MAX_EXPRESSION_NESTING))
                        .tran1(1, in, true)[0]);
        assertEquals(
                1,
                onSmallStack(() -> wrappedMathMap("sin(", ")", MAX_EXPRESSION_NESTING))
                        .getNin());
        String tooDeep = "astInitMathMap(MathMap): The expression is nested more than 100 deep.";
        String context = "Error in forward transformation function 1.";
        for (String[] w : new String[][] {{"-", ""}, {"max(1,", ")"}, {"sin(", ")"}}) {
            AstException e = assertThrows(
                    AstException.class,
                    () -> onSmallStack(() -> wrappedMathMap(w[0], w[1], MAX_EXPRESSION_NESTING + 1)));
            assertRefused(e, AstException.AST__MIOPA, tooDeep, context);
        }
    }

    @Test
    void anExpressionNestedToTheLimitCompiles() {
        double[] in = {2.0};
        MathMap paren = onSmallStack(() -> parenthesisedMathMap(MAX_EXPRESSION_NESTING));
        assertEquals(2.0, paren.tran1(1, in, true)[0]);
        MathMap power = onSmallStack(() -> powerMathMap(MAX_EXPRESSION_NESTING));
        assertEquals(1, power.getNin());
    }

    /**
     * Checks that setting {@code unit} as the Unit of a FluxFrame is refused as nested too deep,
     * with the context C's {@code astUnitMapper} adds to an error parsing the units it converts
     * from.
     */
    private static void assertUnitRefused(String unit) {
        AstException e = assertThrows(AstException.class, () -> onSmallStack(() -> fluxUnit(unit)));
        assertRefused(
                e,
                AstException.AST__BADUN,
                "The units string is nested more than 100 deep.",
                "astUnitMapper: Error parsing input units string '" + unit + "'.");
    }

    @Test
    void aUnitNestedBeyondTheLimitIsRefused() {
        assertUnitRefused(parenthesised("Jy", DEEP));
        assertUnitRefused(chain("Jy", "*", DEEP + 1));
        assertUnitRefused(parenthesised("Jy", MAX_UNIT_NESTING + 1));
        assertUnitRefused(chain("Jy", "*", MAX_UNIT_NESTING + 2));
    }

    @Test
    void aUnitNestedToTheLimitIsUsed() {
        String paren = parenthesised("Jy", MAX_UNIT_NESTING);
        assertEquals(
                paren, onSmallStack(() -> parenthesisedUnit(MAX_UNIT_NESTING)).getUnit(1));
        String product = chain("Jy", "*", MAX_UNIT_NESTING + 1);
        assertEquals(product, onSmallStack(() -> productUnit(MAX_UNIT_NESTING)).getUnit(1));
    }

    private static Frame frame(int naxes) {
        return new Frame(naxes);
    }

    private static Circle circle(Region unc) {
        return new Circle(frame(2), new double[] {0.0, 0.0}, 1.0, unc);
    }

    /** An Object of class {@code kind} holding {@code depth} levels of its class. */
    private static AstObject built(String kind, int depth) {
        switch (kind) {
            case "CmpFrame": {
                CmpFrame f = new CmpFrame(frame(1), frame(1));
                for (int i = 2; i < depth; i++) {
                    f = new CmpFrame(f, frame(1));
                }
                return f;
            }
            case "CmpRegion": {
                CmpRegion r = new CmpRegion(circle(null), circle(null), CmpRegion.AST__AND);
                for (int i = 2; i < depth; i++) {
                    r = new CmpRegion(r, circle(null), CmpRegion.AST__AND);
                }
                return r;
            }
            case "KeyMap": {
                KeyMap k = new KeyMap();
                for (int i = 1; i < depth; i++) {
                    KeyMap outer = new KeyMap();
                    outer.mapPut0A("k", k, null);
                    k = outer;
                }
                return k;
            }
            case "Circle": {
                Region r = circle(null);
                for (int i = 1; i < depth; i++) {
                    r = circle(r);
                }
                return r;
            }
            case "SwitchMap": {
                Mapping m = new UnitMap(1);
                for (int i = 1; i < depth; i++) {
                    m = new SwitchMap(null, new UnitMap(1), new Mapping[] {m});
                }
                return m;
            }
            case "TranMap": {
                TranMap m = new TranMap(new UnitMap(1), new UnitMap(1));
                for (int i = 2; i < depth; i++) {
                    m = new TranMap(m, new UnitMap(1));
                }
                return m;
            }
            default:
                throw new IllegalArgumentException(kind);
        }
    }

    /** {@code dump} as the Object held by a KeyMap, one level deeper. */
    private static String inAKeyMap(String dump) {
        KeyMap k = new KeyMap();
        k.mapPut0A("k", new UnitMap(1), null);
        String outer = ChannelText.toCString(k);
        int begin = outer.indexOf(" Begin UnitMap");
        int end = outer.indexOf("End UnitMap");
        int endLine = outer.indexOf('\n', end);
        return outer.substring(0, outer.lastIndexOf('\n', begin) + 1)
                + dump
                + (dump.endsWith("\n") ? "" : "\n")
                + outer.substring(endLine + 1);
    }

    /** The dump of an Object of class {@code kind} holding {@code depth} levels of its class. */
    private static String builtDump(String kind, int depth) {
        return ChannelText.toCString(built(kind, depth));
    }

    /** How deep the Objects in a Native dump nest. */
    private static int dumpDepth(String dump) {
        int depth = 0;
        int deepest = 0;
        for (String line : dump.split("\n", -1)) {
            String t = line.trim();
            String word = t.isEmpty() ? "" : t.split("\\s+", -1)[0];
            if ("Begin".equals(word)) {
                depth++;
                deepest = Math.max(deepest, depth);
            } else if ("End".equals(word)) {
                depth--;
            }
        }
        return deepest;
    }

    /**
     * Rust's {@code each_container_class_nested_to_the_limit_loads}: each class that holds other
     * Objects, in a dump nested to the limit, loads. The Mapping, Frame, Region and KeyMap loaders
     * each recurse in their own way, and a Region also recurses through its uncertainty (here a
     * Circle whose uncertainty is a Circle, and so on). SwitchMap, which Rust's test leaves out,
     * is here too. A FrameSet nests only through its Frames and Mappings, as {@code addFrame}
     * merges a FrameSet given as either, and a SelectorMap only through its Regions. Nested Prisms
     * are left out: their Frame is CmpFrames nested as deep, whose dump takes time that grows as
     * about the fourth power of the depth, in C as in Java (C at {@code 51123135} takes 3 s to dump
     * 128 levels, and 62 s to dump 256), and a Prism dump nested to the limit takes tens of
     * seconds.
     *
     * <p>For the same reason the dump one level beyond the limit puts the Object in a KeyMap rather
     * than in one more level of its own class: the reader refuses it before any loader runs.
     */
    @Test
    void aDumpNestedToTheLimitLoadsOnASmallStack() {
        for (String kind : new String[] {"CmpFrame", "CmpRegion", "KeyMap", "TranMap", "Circle", "SwitchMap"}) {
            // The Objects inside the innermost level, such as a Frame's Axes, nest further.
            int levels = MAX_NATIVE_NESTING - (dumpDepth(builtDump(kind, 2)) - 2);
            String dump = builtDump(kind, levels);
            while (dumpDepth(dump) > MAX_NATIVE_NESTING) {
                levels--;
                dump = builtDump(kind, levels);
            }
            assertEquals(MAX_NATIVE_NESTING, dumpDepth(dump), kind);
            String text = dump;
            AstObject obj = onSmallStack(() -> ChannelText.read(text));
            assertEquals(kind, obj.astClass());
            // One level more is refused.
            String deeper = inAKeyMap(dump);
            assertEquals(MAX_NATIVE_NESTING + 1, dumpDepth(deeper), kind);
            AstException e = assertThrows(AstException.class, () -> onSmallStack(() -> ChannelText.read(deeper)));
            assertEquals(AstException.AST__LDERR, e.getStatus(), kind + ": " + e.getMsgText());
            assertEquals("astRead(Channel): " + TOO_DEEP_NATIVE, e.getMsgText().split("\n", -1)[0], kind);
        }
    }

    /**
     * The cards of a FITS header in the Native encoding describing CmpMaps nested {@code depth}
     * deep, written on a thread with a large stack.
     */
    private static List<String> nestedCmpMapHeader(int depth) {
        return onStack(LARGE_STACK, () -> {
            CmpMap m = new CmpMap(new UnitMap(1), new UnitMap(1), true);
            for (int i = 2; i < depth; i++) {
                m = new CmpMap(m, new UnitMap(1), true);
            }
            FitsChan fc = new FitsChan();
            fc.setEncoding("NATIVE");
            assertEquals(1, fc.write(m));
            List<String> cards = new ArrayList<>();
            for (Iterator<String> it = fc.iterator(); it.hasNext(); ) {
                cards.add(it.next());
            }
            return cards;
        });
    }

    /** The first Object read from a FITS header, on a thread with a small stack. */
    private static AstObject readHeader(List<String> cards) {
        return onSmallStack(() -> new FitsChan(cards.iterator()).read());
    }

    @Test
    void aNativeFitsHeaderNestedBeyondTheLimitIsRefused() {
        List<String> header = nestedCmpMapHeader(3000);
        AstException e = assertThrows(AstException.class, () -> readHeader(header));
        assertRefused(
                e,
                AstException.AST__LDERR,
                "astRead(FitsChan): " + TOO_DEEP_NATIVE,
                "Failed to read the \"mapa\" Object value.",
                "Error while reading a CmpMap from a FitsChan.");
    }

    @Test
    void aNativeFitsHeaderNestedToTheLimitLoads() {
        AstObject obj = readHeader(nestedCmpMapHeader(MAX_NATIVE_NESTING));
        assertEquals("CmpMap", obj.astClass());
        AstException e = assertThrows(AstException.class, () -> readHeader(nestedCmpMapHeader(MAX_NATIVE_NESTING + 1)));
        assertRefused(
                e,
                AstException.AST__LDERR,
                "astRead(FitsChan): " + TOO_DEEP_NATIVE,
                "Failed to read the \"mapa\" Object value.",
                "Error while reading a CmpMap from a FitsChan.");
    }

    private static final String TOO_DEEP_XML = "astRead(XmlChan): Elements nested more than 131 deep cannot be read.";

    /**
     * The XML document an XmlChan writes for the CmpMaps of {@link #nestedCmpMaps}, nested {@code
     * depth} deep, in the form of the corpus's {@code cmpmap-deep.plain.xml}.
     */
    private static String nestedCmpMapXml(int depth) {
        String head = "<_attribute name=\"Nin\" value=\"1\"/><_isa class=\"Mapping\"/>";
        StringBuilder xml = new StringBuilder();
        for (int i = 1; i < depth; i++) {
            xml.append(i == 1 ? "<CmpMap xmlns=\"" + XmlChan.AST__XMLNS + "\">" : "<CmpMap label=\"MapA\">")
                    .append(head);
        }
        xml.append(depth == 1 ? "<UnitMap xmlns=\"" + XmlChan.AST__XMLNS + "\">" : "<UnitMap label=\"MapA\">")
                .append(head)
                .append("</UnitMap>");
        for (int i = 1; i < depth; i++) {
            xml.append("<UnitMap label=\"MapB\">").append(head).append("</UnitMap></CmpMap>");
        }
        return xml.toString();
    }

    /** The first Object read from an XML document through an XmlChan with Skip as given, on a small stack. */
    private static AstObject readXml(String text, boolean skip) {
        return onSmallStack(() -> {
            XmlChan chan = XmlChanReadTest.reading(text);
            chan.setSkip(skip);
            try {
                return chan.read();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    @Test
    void anXmlDocumentNestedBeyondTheLimitIsRefused() {
        // Elements no Object is made from, inside an Object's element.
        String inFrame = "<Frame xmlns=\"" + XmlChan.AST__XMLNS + "\"><_attribute name=\"Naxes\" value=\"1\"/>"
                + repeat("<Foo label=\"x\">", DEEP) + repeat("</Foo>", DEEP) + "</Frame>";
        AstException e = assertThrows(AstException.class, () -> readXml(inFrame, false));
        assertRefused(e, AstException.AST__LDERR, TOO_DEEP_XML);

        // Wrappers searched for an Object with Skip set.
        String wrapped = repeat("<w>", DEEP) + repeat("</w>", DEEP);
        e = assertThrows(AstException.class, () -> readXml(wrapped, true));
        assertRefused(e, AstException.AST__LDERR, TOO_DEEP_XML);

        // Objects one level beyond those a Native dump may hold, whose attributes are one deeper still.
        String cmpMaps = nestedCmpMapXml(MAX_NATIVE_NESTING + 1);
        e = assertThrows(AstException.class, () -> readXml(cmpMaps, false));
        assertRefused(e, AstException.AST__LDERR, TOO_DEEP_XML);
    }

    /**
     * Objects nested as deep as a Native dump may hold them read through XML, which recurses once
     * a level in turning the elements into a description as well as in the loaders.
     */
    @Test
    void anXmlDocumentNestedToTheLimitReads() {
        String xml = nestedCmpMapXml(MAX_NATIVE_NESTING);
        AstObject obj = readXml(xml, false);
        assertEquals("CmpMap", obj.astClass());
        assertEquals(ChannelText.dump(ChannelText.read(nestedCmpMaps(MAX_NATIVE_NESTING))), ChannelText.dump(obj));
    }

    /**
     * The small stack is small enough for the tests to mean something: {@link NativeReader#parse},
     * a recursive reader of Native text with no limit that only tests use, overflows it.
     */
    @Test
    void aReaderWithoutALimitOverflowsTheSmallStack() {
        String dump = nestedCmpMaps(DEEP);
        AssertionError e = assertThrows(AssertionError.class, () -> onSmallStack(() -> NativeReader.parse(dump)));
        assertInstanceOf(StackOverflowError.class, e.getCause());
    }

    private static final String TOO_DEEP_YAML = "astRead(YamlChan): YAML nested more than 131 deep cannot be read.";

    /** A NATIVE document of CmpMaps nested {@code depth} deep, the innermost a UnitMap. */
    private static String nestedYaml(int depth) {
        StringBuilder doc = new StringBuilder("%YAML 1.1\n%TAG ! tag:starlink.ac.uk:ast/\n---\n");
        StringBuilder indent = new StringBuilder();
        String key = "Z";
        for (int i = 1; i < depth; i++) {
            doc.append(indent).append(key).append(": !CmpMap\n");
            indent.append(' ');
            doc.append(indent)
                    .append("Nin: 1\n")
                    .append(indent)
                    .append("IsA: Mapping\n")
                    .append(indent)
                    .append("MapB: !UnitMap {Nin: 1, IsA: Mapping}\n");
            key = "MapA";
        }
        return doc.append(indent)
                .append(key)
                .append(": !UnitMap {Nin: 1, IsA: Mapping}\n")
                .toString();
    }

    private static AstObject readYaml(String text) {
        try {
            return new MemoryYamlChan(text).read();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    void aYamlDocumentNestedToTheLimitReadsAndWrites() {
        AstObject obj = ChannelText.read(nestedCmpMaps(MAX_NATIVE_NESTING));
        String yaml = onSmallStack(() -> YamlNativeOracleTest.writeNative(obj, 0));
        AstObject back = onSmallStack(() -> readYaml(yaml));
        assertEquals(ChannelText.dump(obj), ChannelText.dump(back));
        AstObject plain = onSmallStack(() -> readYaml(nestedYaml(MAX_NATIVE_NESTING)));
        assertEquals(ChannelText.dump(obj), ChannelText.dump(plain));
    }

    @Test
    void aYamlDocumentNestedBeyondTheLimitIsRefused() {
        // Each line is indented by its depth, so the text grows as the square of the depth.
        for (int depth : new int[] {MAX_NATIVE_NESTING + 1, 3000}) {
            String yaml = nestedYaml(depth);
            AstException e = assertThrows(AstException.class, () -> onSmallStack(() -> readYaml(yaml)));
            assertRefused(e, AstException.AST__YAML, TOO_DEEP_YAML);
        }
        String flow = "a: " + repeat("[", DEEP) + repeat("]", DEEP) + "\n";
        AstException e = assertThrows(AstException.class, () -> onSmallStack(() -> readYaml(flow)));
        assertRefused(e, AstException.AST__YAML, TOO_DEEP_YAML);
    }
}
