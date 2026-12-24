package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Iterator;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.YamlText;

/** Tests of {@link YamlAsdfClass}, translated from Rust's {@code yamlchan/asdf/class.rs}. */
class YamlAsdfClassTest {

    /** The tree of the document {@link YamlText#document} makes of {@code body}. */
    static KeyMap tree(String body) {
        Iterator<String> lines = YamlText.lines(YamlText.document(body));
        try {
            return new YamlTree(new YamlEventReader(() -> lines.hasNext() ? lines.next() : null, false)).build();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The mapping held by {@code km} under {@code key}. */
    static KeyMap sub(KeyMap km, String key) {
        return (KeyMap) km.mapGet0A(key);
    }

    private static YamlAsdfClass.Result test(String tag, String cls) {
        return YamlAsdfClass.test(sub(tree("x: !<tag:" + tag + "> {a: 1}"), "x"), cls);
    }

    private static boolean isA(String tag, String cls) {
        return test(tag, cls).get();
    }

    private static void assertRefused(YamlAsdfClass.Result result, boolean passed, String text) {
        assertEquals(passed, result.passed);
        assertNotNull(result.error, text);
        assertEquals(AstException.AST__BASDF, result.error.getStatus());
        assertEquals("astRead(YamlChan): " + text, result.error.getMsgText());
    }

    /** The name {@code IsA} takes for the class {@code name}. */
    private static String option(String name) {
        return name.substring(name.lastIndexOf('/') + 1);
    }

    @Test
    void everyLeafTestAcceptsItsOwnVersions() {
        assertEquals(64, YamlAsdfClass.LEAVES.size());
        for (YamlAsdfClass.KnownClass t : YamlAsdfClass.LEAVES.values()) {
            String authority = t.name.startsWith("astropy") ? "astropy.org:" : "stsci.edu:";
            // C's IsA asks for an ecliptic frame by the name of the other class it is read as.
            String cls = option(t.name).replaceAll("^ecliptic$", "barycentricmeanecliptic");
            for (int minor = 0; minor <= t.minor; minor++) {
                assertTrue(isA(authority + t.name + "-" + t.major + "." + minor + ".0", cls), t.name);
            }
            String above = t.name + "-" + t.major + "." + (t.minor + 1) + ".0";
            assertRefused(
                    test(authority + above, cls),
                    true,
                    "ASDF class (" + above + ") unsupported minor version number " + (t.minor + 1)
                            + " (should be at least " + t.minor + ").");
        }
    }

    @Test
    void versionErrorsHaveCMessages() {
        String wcs = "stsci.edu:gwcs/wcs";
        assertRefused(
                test(wcs + "-2.0.0", "wcs"),
                true,
                "ASDF class (gwcs/wcs-2.0.0) unsupported major version number 2 (should be 1).");
        assertRefused(
                test(wcs + "-1.9.0", "wcs"),
                true,
                "ASDF class (gwcs/wcs-1.9.0) unsupported minor version number 9 (should be at least 4).");
        assertRefused(
                test(wcs + "-1.x", "wcs"), true, "ASDF class (gwcs/wcs-1.x) has unexpected version number format.");
        assertRefused(test(wcs, "wcs"), false, "ASDF class (gwcs/wcs) has no version number.");
    }

    @Test
    void aMatchingClassWithARefusedVersionPassesItsTest() {
        for (String version : new String[] {"-9.2.0", "-1.9.0", "-1.x", ""}) {
            YamlAsdfClass.Result result = test("stsci.edu:asdf/transform/shift" + version, "transform");
            assertNotNull(result.error, version);
            assertEquals(!version.isEmpty(), result.passed, version);
        }
    }

    @Test
    void aFrameWithNoVersionIsReportedTwice() {
        String text = "ASDF class (gwcs/frame) has no version number.";
        assertRefused(test("stsci.edu:gwcs/frame", "frame"), false, text + "\nastRead(YamlChan): " + text);
        assertRefused(
                test("stsci.edu:gwcs/frame-9.0.0", "frame"),
                true,
                "ASDF class (gwcs/frame-9.0.0) unsupported major version number 9 (should be 1).");
    }

    @Test
    void aClassWithNoVersionIsRefusedByAnyTest() {
        assertRefused(test("stsci.edu:gwcs/step", "wcs"), false, "ASDF class (gwcs/step) has no version number.");
    }

    @Test
    void theClassTestsMatchTheWholeName() {
        assertFalse(isA("stsci.edu:gwcs/frame-1.0.0", "frame2d"));
        assertTrue(isA("stsci.edu:gwcs/FRAME2D-1.0.0", "frame2d"));
        assertFalse(isA("astropy.org:astropy/coordinates/frames/fk-1.0.0", "fk4"));
        assertFalse(isA("astropy.org:astropy/coordinates/frames/fk5-1.0.0", "fk4"));
        assertFalse(isA("stsci.edu:asdf/transform/shif-1.2.0", "shift"));
        assertFalse(isA("stsci.edu:asdf/transform/shiftx-1.2.0", "shift"));
        assertTrue(isA("astropy.org:astropy/coordinates/earthlocation-1.0.0", "earthlocation"));
    }

    @Test
    void frameAndBaseframeAcceptTheirSubclasses() {
        assertTrue(isA("stsci.edu:gwcs/frame-1.0.0", "frame"));
        assertTrue(isA("stsci.edu:gwcs/frame-1.7.0", "frame"));
        assertTrue(isA("stsci.edu:gwcs/celestial_frame-1.2.0", "frame"));
        assertTrue(isA("astropy.org:astropy/coordinates/frames/icrs-1.1.0", "baseframe"));
        assertTrue(isA("astropy.org:astropy/coordinates/frames/baseframe-1.3.0", "baseframe"));
        assertFalse(isA("stsci.edu:gwcs/step-1.0.0", "frame"));
        assertTrue(isA("stsci.edu:gwcs/fitswcs_imaging-1.0.0", "transform"));
        assertTrue(isA("stsci.edu:asdf/transform/airy-1.0.0", "transform"));
        assertFalse(isA("stsci.edu:asdf/transform/airy-1.0.0", "conic"));
    }

    @Test
    void aTagOfAnotherAuthorityIsRefused() {
        assertRefused(
                test("example.org:thing-1.0.0", "wcs"),
                false,
                "ASDFclass (tag:example.org:thing-1.0.0) has wrong prefix: should be 'tag:stsci.edu:...' or "
                        + "'tag:astropy.org:...'");
    }

    @Test
    void anUntaggedMappingIsOfNoClass() {
        KeyMap x = sub(tree("x: {a: 1}"), "x");
        assertEquals("", YamlAsdfClass.of(x));
        YamlAsdfClass.Result result = YamlAsdfClass.test(x, "wcs");
        assertFalse(result.passed);
        assertNull(result.error);
    }

    @Test
    void aReaderGivenAnotherClassNamesIt() {
        KeyMap km = tree("x: !s!gwcs/step-1.3.0 {a: 1}\ny: !s!gwcs/step {a: 1}\nz: !s!gwcs/wcs-7.0.0 {a: 1}");
        AstException e =
                assertThrows(AstException.class, () -> YamlAsdfClass.expect(sub(km, "x"), "wcs", c -> "got a " + c));
        assertEquals(AstException.AST__BYAML, e.getStatus());
        assertEquals("astRead(YamlChan): got a gwcs/step-1.3.0", e.getMsgText());
        e = assertThrows(AstException.class, () -> YamlAsdfClass.expect(sub(km, "y"), "wcs", c -> "got a " + c));
        assertEquals(AstException.AST__BYAML, e.getStatus());
        assertEquals(
                "astRead(YamlChan): ASDF class (gwcs/step) has no version number.\n"
                        + "astRead(YamlChan): got a (null)",
                e.getMsgText());
        e = assertThrows(AstException.class, () -> YamlAsdfClass.expect(sub(km, "z"), "wcs", c -> "got a " + c));
        assertEquals(AstException.AST__BASDF, e.getStatus());
    }

    @Test
    void classNamesDoNotDependOnTheLocale() {
        Locale before = Locale.getDefault();
        Locale.setDefault(new Locale("tr"));
        try {
            assertTrue(isA("stsci.edu:asdf/transform/IDENTITY-1.2.0", "identity"));
        } finally {
            Locale.setDefault(before);
        }
    }
}
