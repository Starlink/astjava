package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * Numbers about a megabyte long are read in time proportional to their length, as C's {@code
 * sscanf} and Rust's {@code str::parse} read them, and give the result a short number of the same
 * form gives: digits ending in a letter are a string, an integer a {@code long} cannot hold is read
 * as a double, and an integer of any length with leading zeros is its value.
 */
class LongNumberTest {

    private static final Duration LIMIT = Duration.ofSeconds(10);

    private static final int MEGABYTE = 1 << 20;

    private static String repeat(char c, int n) {
        StringBuilder sb = new StringBuilder(n);
        for (int i = 0; i < n; i++) {
            sb.append(c);
        }
        return sb.toString();
    }

    private static void inTime(Executable task) {
        assertTimeoutPreemptively(LIMIT, task);
    }

    private static String zoomMap(String objectItems, String nin) {
        return " Begin ZoomMap\n" + objectItems + " IsA Object\n Nin = " + nin + "\n IsA Mapping\n Zoom = 2\n"
                + " End ZoomMap\n";
    }

    @Test
    void digitsEndingInALetterAreReadAsAnIdent() {
        String ident = repeat('1', MEGABYTE) + "x";
        inTime(() -> {
            AstObject obj = ChannelText.read(zoomMap(" Ident = " + ident + "\n", "1"));
            assertEquals(ident, obj.getC("Ident"));
        });
    }

    @Test
    void anIntegerBeyondALongIsRefusedAsNin() {
        String digits = repeat('1', MEGABYTE);
        inTime(() -> {
            AstException e = assertThrows(AstException.class, () -> ChannelText.read(zoomMap("", digits)));
            assertEquals(AstException.AST__BADIN, e.getStatus());
            assertTrue(e.getMsgText().startsWith("astRead(Channel): The value \"nin = 1111111111"));
            assertTrue(e.getMsgText()
                    .endsWith("1\" cannot be read as an integer.\n" + "Error while reading a ZoomMap from a Channel."));
        });
    }

    @Test
    void leadingZerosAreReadAsTheirValue() {
        String nin = repeat('0', MEGABYTE) + "2";
        inTime(() -> assertEquals(2, ((Mapping) ChannelText.read(zoomMap("", nin))).getNin()));
    }

    @Test
    void nativeValuesOfEachForm() {
        String digits = repeat('1', MEGABYTE);
        String zeros = repeat('0', MEGABYTE);
        inTime(() -> {
            assertEquals(NativeNode.Value.ofString(digits + "x"), NativeReader.parseScalarValue(digits + "x"));
            assertEquals(NativeNode.Value.ofString(digits + "e"), NativeReader.parseScalarValue(digits + "e"));
            assertEquals(NativeNode.Value.ofString(digits + ".1.2"), NativeReader.parseScalarValue(digits + ".1.2"));
            assertEquals(NativeNode.Value.ofDouble(Double.POSITIVE_INFINITY), NativeReader.parseScalarValue(digits));
            assertEquals(
                    NativeNode.Value.ofDouble(Double.NEGATIVE_INFINITY), NativeReader.parseScalarValue("-" + digits));
            assertEquals(NativeNode.Value.ofDouble(0.5), NativeReader.parseScalarValue("+" + zeros + ".5"));
            assertEquals(
                    NativeNode.Value.ofDouble(1.5e3),
                    NativeReader.parseScalarValue("." + zeros + "15e+" + (MEGABYTE + 4)));
            assertEquals(
                    NativeNode.Value.ofInt(Long.MIN_VALUE),
                    NativeReader.parseScalarValue("-" + zeros + "9223372036854775808"));
            assertEquals(
                    NativeNode.Value.ofInt(Long.MAX_VALUE),
                    NativeReader.parseScalarValue("+" + zeros + "9223372036854775807"));
            assertEquals(
                    NativeNode.Value.ofDouble(0x1p63), NativeReader.parseScalarValue(zeros + "9223372036854775808"));
            assertEquals(NativeNode.Value.ofInt(0), NativeReader.parseScalarValue("-" + zeros));
        });
    }

    @Test
    void scannedLongsSaturate() {
        String digits = repeat('1', MEGABYTE);
        String zeros = repeat('0', MEGABYTE);
        inTime(() -> {
            assertEquals(Long.MAX_VALUE, CScan.scanLong(digits));
            assertEquals(Long.MAX_VALUE, CScan.scanLong(" +" + digits + " "));
            assertEquals(Long.MIN_VALUE, CScan.scanLong("-" + digits));
            assertEquals(42L, CScan.scanLong(zeros + "42"));
            assertEquals(Long.MIN_VALUE, CScan.scanLong(" -" + zeros + "9223372036854775808 "));
            assertEquals(Long.MAX_VALUE, CScan.scanLong(zeros + "9223372036854775808"));
            assertEquals(-9223372036854775807L, CScan.scanLong("-" + zeros + "9223372036854775807"));
            assertEquals(0L, CScan.scanLong("-" + zeros));
            assertNull(CScan.scanLong(digits + "x"));
        });
    }

    @Test
    void sixtyFourBitItemsMustFitALong() {
        String digits = repeat('1', MEGABYTE);
        String zeros = repeat('0', MEGABYTE);
        NativeNode node = NativeReader.parse(" Begin KeyMap\n"
                + " Big = \"" + digits + "\"\n"
                + " Max = \" " + zeros + "9223372036854775807 \"\n"
                + " Min = \"-" + zeros + "9223372036854775808\"\n"
                + " Over = \"" + zeros + "9223372036854775808\"\n"
                + " End KeyMap\n");
        inTime(() -> {
            assertEquals(Long.MAX_VALUE, node.readLong("Max", 0));
            assertEquals(Long.MIN_VALUE, node.readLong("Min", 0));
            assertEquals(
                    AstException.AST__BADIN,
                    assertThrows(AstException.class, () -> node.readLong("Big", 0))
                            .getStatus());
            assertEquals(
                    AstException.AST__BADIN,
                    assertThrows(AstException.class, () -> node.readLong("Over", 0))
                            .getStatus());
        });
    }
}
