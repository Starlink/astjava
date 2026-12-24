package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static uk.ac.starlink.ast.YamlAsdfClassTest.sub;
import static uk.ac.starlink.ast.YamlAsdfClassTest.tree;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** Tests of {@link YamlAsdfGet}, translated from Rust's {@code yamlchan/asdf/class.rs}. */
class YamlAsdfGetTest {

    private static AstException assertByaml(Executable call) {
        AstException e = assertThrows(AstException.class, call);
        assertEquals(AstException.AST__BYAML, e.getStatus(), e.getMsgText());
        return e;
    }

    @Test
    void get0AReportsAnAbsentOrWrongProperty() {
        KeyMap km = tree("x: !s!gwcs/step-1.3.0 {frame: !s!gwcs/frame-1.0.0 {name: f}, n: 1}\n"
                + "y: {frame: !s!gwcs/frame-1.0.0 {name: f}}");
        KeyMap x = sub(km, "x");
        assertNull(YamlAsdfGet.get0A(x, "transform", true, null));
        assertEquals(
                "astRead(YamlChan): Failed to find property 'transform' in a 'gwcs/step-1.3.0'.",
                assertByaml(() -> YamlAsdfGet.get0A(x, "transform", false, null))
                        .getMsgText());
        assertNotNull(YamlAsdfGet.get0A(x, "frame", false, "frame"));
        assertEquals(
                "astRead(YamlChan): Property 'frame' in a 'gwcs/step-1.3.0' has class 'gwcs/frame-1.0.0' which is "
                        + "not of the required class 'transform'.",
                assertByaml(() -> YamlAsdfGet.get0A(x, "frame", false, "transform"))
                        .getMsgText());
        assertEquals(
                "astRead(YamlChan): Property 'frame' has class 'gwcs/frame-1.0.0' which is not of the required "
                        + "class 'transform'.",
                assertByaml(() -> YamlAsdfGet.get0A(sub(km, "y"), "frame", false, "transform"))
                        .getMsgText());
        // A scalar is refused by the KeyMap.
        AstException e = assertThrows(AstException.class, () -> YamlAsdfGet.get0A(x, "n", false, null));
        assertEquals(AstException.AST__MPGER, e.getStatus());
    }

    @Test
    void get0CAndGet0DReportAWrongTypeUnderTheirOwnCode() {
        KeyMap x = sub(tree("x: !s!gwcs/step-1.3.0 {s: text, n: [1, 2], q: 2.5}"), "x");
        assertEquals("text", YamlAsdfGet.get0C(x, "s", false, null));
        assertEquals("d", YamlAsdfGet.get0C(x, "z", true, "d"));
        assertEquals(2.5, YamlAsdfGet.get0D(x, "q", false, 0.0));
        assertEquals(7.0, YamlAsdfGet.get0D(x, "z", true, 7.0));
        AstException e = assertByaml(() -> YamlAsdfGet.get0D(x, "s", false, 0.0));
        assertTrue(
                e.getMsgText().endsWith("\nastRead(YamlChan): Failed to find property 's' in a '(null)'."),
                e.getMsgText());
        e = assertThrows(AstException.class, () -> YamlAsdfGet.get0D(x, "s", true, 0.0));
        assertEquals(AstException.AST__MPGER, e.getStatus());
    }

    @Test
    void get0IReadsAnInteger() {
        KeyMap x = sub(tree("x: !s!gwcs/step-1.3.0 {n: 4}"), "x");
        assertEquals(4, YamlAsdfGet.get0I(x, "n", false, 0));
        assertEquals(9, YamlAsdfGet.get0I(x, "m", true, 9));
        assertByaml(() -> YamlAsdfGet.get0I(x, "m", false, 9));
    }

    @Test
    void get1GettersTruncateAndCheckLengths() {
        KeyMap x = sub(tree("x: !s!gwcs/step-1.3.0 {d: [1, 2, 3], s: [a, b], e: ['', ''], i: [4, 5]}"), "x");
        assertArrayEquals(new double[] {1.0, 2.0}, YamlAsdfGet.get1D(x, "d", false, 2));
        assertArrayEquals(new double[] {1.0, 2.0, 3.0}, YamlAsdfGet.get1D(x, "d", false, -3));
        assertArrayEquals(new int[] {4, 5}, YamlAsdfGet.get1I(x, "i", false, 10));
        assertArrayEquals(new String[] {"a", "b"}, YamlAsdfGet.get1C(x, "s", false, -2));
        // Strings of no characters count as absent.
        assertNull(YamlAsdfGet.get1C(x, "e", true, 2));
        assertByaml(() -> YamlAsdfGet.get1C(x, "e", false, 2));
        assertNull(YamlAsdfGet.get1D(x, "z", true, 2));
    }

    @Test
    void theWrongLengthMessageSwapsItsNumbers() {
        KeyMap x = sub(tree("x: !s!gwcs/step-1.3.0 {i: [4, 5]}"), "x");
        assertEquals(
                "astRead(YamlChan): Property 'i' in a 'gwcs/step-1.3.0' has wrong length (is 3, should be 2).",
                assertByaml(() -> YamlAsdfGet.get1I(x, "i", false, -3)).getMsgText());
    }

    @Test
    void get1AReadsASequenceOfMappings() {
        KeyMap x = sub(tree("x: !s!gwcs/wcs-1.4.0 {steps: [{a: 1}, {a: 2}], n: [1, 2]}"), "x");
        assertEquals(2, YamlAsdfGet.get1A(x, "steps", false, 5).length);
        assertEquals(1, YamlAsdfGet.get1A(x, "steps", false, 1).length);
        AstException e = assertThrows(AstException.class, () -> YamlAsdfGet.get1A(x, "n", false, 2));
        assertEquals(AstException.AST__MPGER, e.getStatus());
    }

    @Test
    void laterValuesThanAskedForAreNotConverted() {
        KeyMap km = new KeyMap();
        km.mapPut1C("k", new String[] {"1", "x"}, null);
        assertArrayEquals(new double[] {1.0}, km.mapGet1D("k", 1));
        assertThrows(AstException.class, () -> km.mapGet1D("k", 2));
    }
}
