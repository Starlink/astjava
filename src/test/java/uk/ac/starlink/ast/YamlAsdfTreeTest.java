package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Tests of {@link YamlAsdfTree}, translated from Rust's {@code yamlchan/asdf/write/tree.rs}. */
class YamlAsdfTreeTest {

    private static void assertKeys(KeyMap km, String... keys) {
        assertEquals(Arrays.asList(keys), km.sortedKeys());
    }

    private static void assertTag(String expected, String tag) {
        assertEquals(expected, YamlAsdfTree.startKeyMap(tag, false).mapGet0C("YAMLTAG"));
    }

    @Test
    void aTagIsGivenThePrefixItLacks() {
        assertTag("tag:stsci.edu:asdf/transform/scale-1.2.0", YamlAsdfTree.SCALE);
        assertTag("tag:astropy.org:astropy/coordinates/frames/icrs-1.1.0", YamlAsdfTree.ICRS);
        assertTag("tag:example.org:x-1.0.0", "tag:example.org:x-1.0.0");
        KeyMap km = YamlAsdfTree.startKeyMap(null, true);
        assertKeys(km, "YAMLSEQ");
        assertEquals(1, km.mapGet0I("YAMLSEQ"));
        assertEquals(KeyMapSort.AGE_DOWN, km.getSortBy());
    }

    @Test
    void aStringTagIsAlwaysGivenTheStsciPrefix() {
        KeyMap km = YamlAsdfTree.startKeyMap(null, false);
        YamlAsdfTree.store0C(km, "a", true, "x", YamlAsdfTree.UNIT);
        YamlAsdfTree.store1C(km, "b", false, new String[] {"y", "z"}, "astropy/u");
        assertKeys(km, "a", "a_QUOTE", "a_TAG", "b", "b_TAG");
        assertEquals(1, km.mapGet0I("a_QUOTE"));
        assertEquals("tag:stsci.edu:asdf/unit/unit-1.0.0", km.mapGet0C("a_TAG"));
        assertEquals("tag:stsci.edu:astropy/u", km.mapGet0C("b_TAG"));
    }

    @Test
    void oneValueOfAVectorIsMarkedAsASequence() {
        KeyMap km = YamlAsdfTree.startKeyMap(null, false);
        YamlAsdfTree.store1I(km, "one", new int[] {3});
        YamlAsdfTree.store1I(km, "two", new int[] {3, 4});
        YamlAsdfTree.store1D(km, "d", new double[] {3.0});
        YamlAsdfTree.store0D(km, "s", 1.5);
        YamlAsdfTree.store0I(km, "i", 2);
        assertKeys(km, "one", "one_SEQ", "two", "d", "d_SEQ", "s", "i");
        assertEquals(KeyMap.AST__DOUBLETYPE, km.mapType("d"));
        assertEquals(KeyMap.AST__INTTYPE, km.mapType("i"));
    }

    @Test
    void storingIntoAMissingKeyMapDoesNothing() {
        assertDoesNotThrow(YamlAsdfTreeTest::storeEverythingIntoNull);
    }

    private static void storeEverythingIntoNull() {
        YamlAsdfTree.store0C(null, "a", true, "x", "t");
        YamlAsdfTree.store1C(null, "a", true, new String[] {"x"}, null);
        YamlAsdfTree.store0D(null, "a", 1.0);
        YamlAsdfTree.store0I(null, "a", 1);
        YamlAsdfTree.store1D(null, "a", new double[] {1.0});
        YamlAsdfTree.store1I(null, "a", new int[] {1});
    }

    @Test
    void aMissingKeyMapMakesItsParentMissing() {
        KeyMap parent = YamlAsdfTree.startKeyMap(YamlAsdfTree.SCALE, false);
        KeyMap child = YamlAsdfTree.startKeyMap(YamlAsdfTree.SHIFT, false);
        assertSame(parent, YamlAsdfTree.storeKeyMap(parent, "c", child));
        assertKeys(parent, "YAMLTAG", "c");
        assertSame(child, parent.mapGet0A("c"));
        assertNull(YamlAsdfTree.storeKeyMap(parent, "c", null));
        assertNull(YamlAsdfTree.storeKeyMap(null, "c", child));
    }

    @Test
    void aNameComesFromTheIdOrTheIdent() {
        UnitMap map = new UnitMap(1);
        YamlAsdfWriter plain = new YamlAsdfWriter(false);
        YamlAsdfWriter preserving = new YamlAsdfWriter(true);
        assertNull(YamlAsdfTree.getName(plain, null, map));
        assertNull(YamlAsdfTree.getName(preserving, null, map));
        map.setID("the-id");
        assertEquals("the-id", YamlAsdfTree.getName(plain, null, map));
        assertNull(YamlAsdfTree.getName(preserving, null, map));
        map.setIdent("");
        assertEquals("", YamlAsdfTree.getName(preserving, null, map));
        for (YamlAsdfWriter w : new YamlAsdfWriter[] {plain, preserving}) {
            assertEquals("given", YamlAsdfTree.getName(w, "given", map));
        }
    }

    /** The name comes before the inverse, and both before what a writer stores after them. */
    @Test
    void aTransformStartsWithItsNameAndInverse() {
        YamlAsdfWriter w = new YamlAsdfWriter(false);
        KeyMap inverse = YamlAsdfTree.startKeyMap(YamlAsdfTree.SHIFT, false);
        assertKeys(YamlAsdfTree.startTransform(w, YamlAsdfTree.SCALE, "n", inverse), "YAMLTAG", "name", "inverse");
        KeyMap bare = YamlAsdfTree.startTransform(w, null, null, null);
        assertNotNull(bare);
        List<String> none = Collections.emptyList();
        assertEquals(none, bare.sortedKeys());
    }

    @Test
    void anInverseOfAnotherClassIsAnInternalError() {
        YamlAsdfWriter w = new YamlAsdfWriter(false);
        AstException e = assertThrows(
                AstException.class, () -> YamlAsdfTree.startTransform(w, YamlAsdfTree.SCALE, null, new UnitMap(1)));
        assertEquals(AstException.AST__INTER, e.getStatus());
    }
}
