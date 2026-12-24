package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Tests of {@link YamlEmitter}; the numbers are those of Rust's {@code yamlchan/emit.rs}, captured from C. */
class YamlEmitterTest {

    private static void check(double value, String asdf) {
        assertEquals(asdf, YamlEmitter.fmtDouble(value, false), Double.toString(value));
    }

    @Test
    void fmtDoubleGivesCsText() {
        check(AstObject.AST__BAD, ".nan");
        check(Double.NaN, ".nan");
        check(Double.POSITIVE_INFINITY, ".inf");
        check(Double.NEGATIVE_INFINITY, "-.inf");
        check(-0.0, "0.0");
        check(0.0, "0.0");
        check(1e20, "1.0e+20");
        check(1e-20, "1.0e-20");
        check(1e15, "1.0e+15");
        check(1e16, "1.0e+16");
        check(1e300, "1.0e+300");
        check(1.5e20, "1.5e+20");
        check(Double.MIN_VALUE, "4.9406564584124654e-324");
        check(0.1, "0.1");
        check(1.2345678901234568e17, "1.2345678901234568e+17");
        check(3.0, "3.0");
        check(-3.0, "-3.0");
        check(100000.0, "100000.0");
        check(1.0 / 3.0, "0.33333333333333331");
        check(2.5, "2.5");
        check(0.017453292519943295, "0.017453292519943295");
        check(-2048.0, "-2048.0");
        check(-1e-300, "-1.0e-300");
        // Ties and switch points of the two precisions, and subnormals.
        check(Double.longBitsToDouble(0x3e60_0000_0000_0000L), "2.9802322387695312e-08");
        check(100000000000000.5, "100000000000000.5");
        check(0.00009999999999999999, "0.0001");
        check(1e-5, "1.0e-05");
        check(1e17, "1.0e+17");
        check(Double.longBitsToDouble(1L << 14), "8.0947715414629834e-320");
        check(Double.longBitsToDouble(3L << 24), "2.4867138175374285e-316");
        check(Double.longBitsToDouble(0x000F_FFFF_FFFF_FFFFL), "2.2250738585072009e-308");
    }

    private static void check(double value, String asdf, String exact) {
        check(value, asdf);
        assertEquals(exact, YamlEmitter.fmtDouble(value, true), Double.toString(value));
    }

    @Test
    void fmtDoubleExactKeepsEveryDigit() {
        check(0.1 + 0.2, "0.3", "0.30000000000000004");
        check(1.0 / 3.0, "0.33333333333333331", "0.33333333333333331");
        check(1e300, "1.0e+300", "1.0000000000000001e+300");
        check(-1e-300, "-1.0e-300", "-1.0e-300");
        check(-0.0, "0.0", "0.0");
        check(3.0, "3.0", "3.0");
        check(AstObject.AST__BAD, ".nan", ".nan");
        check(Double.POSITIVE_INFINITY, ".inf", ".inf");
        check(Double.NEGATIVE_INFINITY, "-.inf", "-.inf");
    }

    /** The sink is given whole lines, whatever pieces the emitter writes them in. */
    @Test
    void theSinkIsGivenWholeLines() throws IOException {
        List<String> lines = new ArrayList<>();
        YamlEmitter out = new YamlEmitter(lines::add, 2);
        out.startDocument();
        out.startMapping(null, null);
        out.string("a", "it's", true);
        out.number("b", 2.5, true);
        out.startMapping("c", "Frame");
        out.number("d", Long.MIN_VALUE);
        out.endMapping();
        out.endMapping();
        out.endDocument();
        assertEquals(
                Arrays.asList(
                        "%YAML 1.1",
                        "%TAG ! tag:starlink.ac.uk:ast/",
                        "---",
                        "a: 'it''s'",
                        "b: 2.5",
                        "c: !Frame",
                        "  d: -9223372036854775808",
                        "..."),
                lines);
    }

    @Test
    void aSinkFailureIsPassedOnUnchanged() {
        IOException failure = new IOException("the disk is full");
        List<String> lines = new ArrayList<>();
        YamlChan chan = new YamlChan() {
            @Override
            protected void sink(String line) throws IOException {
                if (lines.size() == 2) {
                    throw failure;
                }
                lines.add(line);
            }
        };
        chan.setYamlEncoding("NATIVE");
        assertSame(failure, assertThrows(IOException.class, () -> chan.write(new ZoomMap(1, 2.0))));
        assertEquals(2, lines.size());
    }
}
