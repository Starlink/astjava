package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/**
 * Translation of Rust {@code tests/test_native_errors.rs}: a dump that cannot be read fails with
 * the C library's ordered list of messages: the first error, a {@code Failed to read the "<item>"
 * Object value.} line from the innermost Object holding it, and {@code Error while reading a
 * <class> from a Channel.} The expected lists are what the C library reports for the same dumps;
 * C's first message, "AST: Error in routine ...", is not compared.
 */
class NativeErrorsTest {

    private static final String FRAME2 =
            " Begin Frame\n Naxes = 2\n Ax1 =\n Begin Axis\n End Axis\n Ax2 =\n Begin Axis\n End Axis\n";

    /** Checks that reading {@code dump} fails with {@code status} and C's {@code messages}. */
    private static void assertRefused(String dump, int status, String... messages) {
        AstException e = assertThrows(AstException.class, () -> ChannelText.read(dump), dump);
        assertEquals(status, e.getStatus(), e.getMsgText());
        assertEquals(String.join("\n", messages), e.getMsgText());
    }

    private static String frameWith(String item) {
        return " Begin Frame\n Naxes = 1\n " + item + "\n Ax1 =\n Begin Axis\n End Axis\n End Frame\n";
    }

    @Test
    void aFailedLoadEndsWithTheClassAndChannel() {
        assertRefused(
                " Begin UnitMap\n Nin = 2147483648\n IsA Mapping\n End UnitMap\n",
                AstException.AST__BADIN,
                "astRead(Channel): The value \"nin = 2147483648\" cannot be read as an integer.",
                "Error while reading a UnitMap from a Channel.");
    }

    @Test
    void anIntegerCCannotReadIsRefused() {
        for (String text : new String[] {"2147483648", "1e308", "2 3", "1.5", "0x10", "1e0", "<bad>", "x"}) {
            assertRefused(
                    frameWith("MchEnd = " + text),
                    AstException.AST__BADIN,
                    "astRead(Channel): The value \"mchend = " + text + "\" cannot be read as an integer.",
                    "Error while reading a Frame from a Channel.");
        }
    }

    @Test
    void anIntegerCCanReadIsRead() {
        for (String text : new String[] {"+1", " 1 ", "-0", "01", "2147483647", "-2147483648", "\"3\""}) {
            assertEquals(
                    "Frame", ChannelText.read(frameWith("MchEnd = " + text)).astClass(), text);
        }
    }

    @Test
    void aDoubleCCannotReadIsRefused() {
        for (String text : new String[] {"abc", "2 3", "1e", "0x", "0x1p", "0x.p1"}) {
            assertRefused(
                    frameWith("Epoch = " + text),
                    AstException.AST__BADIN,
                    "astRead(Channel): The value \"epoch = " + text
                            + "\" cannot be read as a double precision floating point number.",
                    "Error while reading a Frame from a Channel.");
        }
        for (String text : new String[] {"1e999", "-1e999", "nan", "inf"}) {
            assertRefused(
                    frameWith("Epoch = " + text),
                    AstException.AST__BADIN,
                    "astRead(Channel): Illegal double precision floating point value \"" + text
                            + "\" read for \"epoch\".",
                    "Error while reading a Frame from a Channel.");
        }
    }

    @Test
    void aDoubleCCanReadIsRead() {
        for (String text : new String[] {"<bad>", "\"<bad>\"", "1e308", "0x10", "1e-320", "\"3\""}) {
            assertEquals("Frame", ChannelText.read(frameWith("Epoch = " + text)).astClass(), text);
        }
        String[] texts = {"0x10", "-0x10", "0x1.8p3", "0X1P-2"};
        double[] zooms = {16.0, -16.0, 12.0, 0.25};
        for (int i = 0; i < texts.length; i++) {
            ZoomMap map = (ZoomMap) ChannelText.read(
                    " Begin ZoomMap\n Nin = 1\n IsA Mapping\n Zoom = " + texts[i] + "\n End ZoomMap\n");
            assertEquals(zooms[i], map.getZoom(), texts[i]);
        }
    }

    @Test
    void anObjectAndAValueAreNotReadAsEachOther() {
        assertRefused(
                " Begin Frame\n Naxes = 1\n Title =\n Begin Axis\n End Axis\n Ax1 =\n Begin Axis\n End Axis\n"
                        + " End Frame\n",
                AstException.AST__BADIN,
                "astRead(Channel): The Object \"title = <Axis>\" cannot be read as a string.",
                "Error while reading a Frame from a Channel.");
        assertRefused(
                " Begin Frame\n Naxes = 1\n Ax1 = 3\n End Frame\n",
                AstException.AST__BADIN,
                "astRead(Channel): The value \"ax1 = 3\" cannot be read as an Object.",
                "Error while reading a Frame from a Channel.");
        Frame frame = (Frame) ChannelText.read(frameWith("Title = 3"));
        assertEquals("3", frame.getTitle());
    }

    @Test
    void theFirstItemCReadsGivesTheError() {
        assertRefused(
                " Begin Frame\n Naxes = 1\n MchEnd = x\n MaxAx = y\n Ax1 =\n Begin Axis\n End Axis\n End Frame\n",
                AstException.AST__BADIN,
                "astRead(Channel): The value \"maxax = y\" cannot be read as an integer.",
                "Error while reading a Frame from a Channel.");
    }

    @Test
    void aNestedFailureNamesTheItemOnce() {
        String points = " Points =\n Begin PointSet\n Npoint = 2\n Ncoord = 2\n X1 = 0\n X2 = 0\n X3 = 1\n X4 = 0\n"
                + " End PointSet\n";
        String frame = FRAME2.replace(" Naxes = 2\n", " Naxes = 2\n MchEnd = 1.5\n");
        assertRefused(
                " Begin Circle\n IsA Frame\n Frm =\n" + frame + " End Frame\n" + points + " IsA Region\n End Circle\n",
                AstException.AST__BADIN,
                "astRead(Channel): The value \"mchend = 1.5\" cannot be read as an integer.",
                "Failed to read the \"frm\" Object value.",
                "Error while reading a Circle from a Channel.");
        String unit = " Begin UnitMap\n Nin = 1\n IsA Mapping\n End UnitMap\n";
        String zoom = " Begin ZoomMap\n Nin = 1\n IsA Mapping\n Zoom = abc\n End ZoomMap\n";
        assertRefused(
                " Begin CmpMap\n Nin = 1\n IsA Mapping\n MapA =\n Begin CmpMap\n Nin = 1\n IsA Mapping\n MapA =\n"
                        + zoom + " MapB =\n" + unit + " End CmpMap\n MapB =\n" + unit + " End CmpMap\n",
                AstException.AST__BADIN,
                "astRead(Channel): The value \"zoom = abc\" cannot be read as a double precision floating point"
                        + " number.",
                "Failed to read the \"mapa\" Object value.",
                "Error while reading a CmpMap from a Channel.");
    }

    /** C cuts the message at 1023 characters to fit its buffer; this library keeps it whole. */
    @Test
    void aLongValueIsQuotedInFull() {
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < 5000; i++) {
            digits.append('7');
        }
        assertRefused(
                " Begin Frame\n Naxes = " + digits + "\n End Frame\n",
                AstException.AST__BADIN,
                "astRead(Channel): The value \"naxes = " + digits + "\" cannot be read as an integer.",
                "Error while reading a Frame from a Channel.");
    }
}
