package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.Fixtures;

/** Tests of {@link YamlTree}, translated from Rust's {@code yamlchan/tree.rs}. */
class YamlTreeTest {

    private static final int MAX_NESTING = YamlTree.MAX_YAML_NESTING;

    private static final int MAX_COPIED = YamlTree.MAX_YAML_COPIED_VALUES;

    /** A tree that has been read, and what the read left. */
    private static final class Read {
        final YamlTree tree;
        final KeyMap km;

        Read(NativeStream.LineSource source) {
            tree = new YamlTree(new YamlEventReader(source, false));
            try {
                km = tree.build();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    private static Read read(String text) {
        List<String> lines = Arrays.asList(text.split("\n", -1));
        int[] pos = {0};
        return new Read(() -> pos[0] < lines.size() ? lines.get(pos[0]++) : null);
    }

    private static KeyMap treeOf(String text) {
        return read(text).km;
    }

    private static KeyMap sub(KeyMap km, String key) {
        return (KeyMap) km.mapGet0A(key);
    }

    private static List<String> keys(KeyMap km) {
        return km.sortedKeys();
    }

    private static void assertValue(KeyMap km, String key, double value) {
        assertEquals(KeyMap.AST__DOUBLETYPE, km.mapType(key), key);
        assertEquals(value, km.mapGet0D(key), key);
    }

    private static void assertValue(KeyMap km, String key, int value) {
        assertEquals(KeyMap.AST__INTTYPE, km.mapType(key), key);
        assertEquals(value, km.mapGet0I(key), key);
    }

    private static void assertValue(KeyMap km, String key, String value) {
        assertEquals(KeyMap.AST__STRINGTYPE, km.mapType(key), key);
        assertEquals(value, km.mapGet0C(key), key);
    }

    // ------------------------------------------------------------------
    // Scalars
    // ------------------------------------------------------------------

    @Test
    void scalarTyping() {
        KeyMap km = treeOf("a: 1.5\nb: 3\nc: 1e3\nd: True\ne: false\nf: <bad>\ng: abc\nh: 2.\ni: ''\n");
        assertValue(km, "a", 1.5);
        assertValue(km, "b", 3);
        assertValue(km, "c", 1000.0);
        assertEquals(KeyMap.AST__BYTETYPE, km.mapType("d"));
        assertEquals(1, km.mapGet0B("d"));
        assertEquals(KeyMap.AST__BYTETYPE, km.mapType("e"));
        assertEquals(0, km.mapGet0B("e"));
        assertValue(km, "f", AstObject.AST__BAD);
        assertValue(km, "g", "abc");
        assertValue(km, "h", 2.0);
        assertValue(km, "i", "");
    }

    @Test
    void scalarNumberSpellings() {
        KeyMap km = treeOf("a: .nan\nb: .NaN\nc: .NAN\nd: .inf\ne: +.Inf\nf: -.INF\n"
                + "g: 1.0e+20\nh: 1e+20\ni: 2E-3\nj: nan\nk: inf\nl: 3000000000\nm: 0x1e\nn: .Nan\n");
        for (String key : new String[] {"a", "b", "c"}) {
            assertValue(km, key, AstObject.AST__BAD);
        }
        assertValue(km, "d", Double.POSITIVE_INFINITY);
        assertValue(km, "e", Double.POSITIVE_INFINITY);
        assertValue(km, "f", Double.NEGATIVE_INFINITY);
        assertValue(km, "g", 1e20);
        assertValue(km, "h", 1e20);
        assertValue(km, "i", 2e-3);
        assertValue(km, "l", 3e9);
        assertValue(km, "j", "nan");
        assertValue(km, "k", "inf");
        assertValue(km, "n", ".Nan");
        assertValue(km, "m", 30);
    }

    @Test
    void hexadecimalNumbers() {
        // An `e` in a hexadecimal number is a digit, so only a fraction makes one a double.
        KeyMap km = treeOf("a: 0x1.8p0\nb: 0x1.8\nc: 0x10\nd: 0x1e\n");
        assertValue(km, "a", 1.5);
        assertValue(km, "b", 1.5);
        assertValue(km, "c", 16);
        assertValue(km, "d", 30);
    }

    @Test
    void quotedScalars() {
        // A quoted spelling of NaN or infinity is a string, but a quoted number is a number.
        KeyMap km = treeOf("a: '.nan'\nb: \".inf\"\nc: '-.Inf'\nd: '2.5'\ne: \"-3\"\nf: .nan\n");
        assertValue(km, "a", ".nan");
        assertValue(km, "b", ".inf");
        assertValue(km, "c", "-.Inf");
        assertValue(km, "d", 2.5);
        assertValue(km, "e", -3);
        assertValue(km, "f", AstObject.AST__BAD);
    }

    @Test
    void scalarsThatAreNotIntegers() {
        KeyMap km = treeOf("a: inf\nb: infinity\nc: nan\nd: -inf\ne: NaN\nf: 1e10\ng: -1e10\nh: 3000000000\n");
        for (String key : new String[] {"a", "b", "c", "d", "e"}) {
            assertEquals(KeyMap.AST__STRINGTYPE, km.mapType(key), key);
        }
        assertValue(km, "f", 1e10);
        assertValue(km, "g", -1e10);
        assertValue(km, "h", 3e9);
    }

    @Test
    void quotedScalarsKeepTheirText() {
        // Of an entry that becomes a vector only the first value's text is kept.
        KeyMap km = treeOf("a: '1.0'\nb: 1.0\nc: \"2300.0\"\nd: 'text'\nc: '7'\ne: '3'\ne: '4'\nf: 5\nf: '6'\n");
        assertEquals(1.0, km.mapGet0D("a"));
        KeyMap texts = sub(km, YamlTree.SOURCE_TEXT);
        assertEquals(5, texts.mapSize());
        assertEquals("1.0", texts.mapGet0C("a"));
        assertEquals("2300.0", texts.mapGet0C("c"));
        assertEquals("text", texts.mapGet0C("d"));
        assertEquals("7", texts.mapGet0C("c%1%"));
        assertEquals("3", texts.mapGet0C("e"));
        assertArrayEquals(new int[] {3, 4}, km.mapGet1I("e"));
    }

    @Test
    void plainIntegersTooLargeForAnIntKeepTheirText() {
        KeyMap km = treeOf(
                "a: 9007199254740993\nb: 12\nc: -9223372036854775808\nd: +2147483648\n" + "e: 2147483647.0\nf: 1e10\n");
        assertEquals(KeyMap.AST__DOUBLETYPE, km.mapType("a"));
        KeyMap texts = sub(km, YamlTree.SOURCE_TEXT);
        assertEquals(3, texts.mapSize());
        assertEquals("9007199254740993", texts.mapGet0C("a"));
        assertEquals("-9223372036854775808", texts.mapGet0C("c"));
        assertEquals("+2147483648", texts.mapGet0C("d"));
    }

    // ------------------------------------------------------------------
    // Mappings and sequences
    // ------------------------------------------------------------------

    @Test
    void aKeyContinuesOnlyItsOwnRenamedEntry() {
        // `SoR`, as long as `IsA`, is a new entry, not the next element of `IsA%1%`.
        KeyMap km = treeOf("IsA: Object\nNaxes: 1\nIsA: Frame\nSoR: Bary\n");
        assertEquals(Arrays.asList("IsA", "Naxes", "IsA%1%", "SoR"), keys(km));
        assertEquals("Frame", km.mapGet0C("IsA%1%"));
        assertEquals(1, km.mapLength("IsA%1%"));
        assertEquals("Bary", km.mapGet0C("SoR"));
    }

    @Test
    void mappingKeepsTagAndOrder() {
        KeyMap km = treeOf("%YAML 1.1\n--- !<tag:example.org:top-1.0>\nzeta: 1\nalpha: {b: 2, a: 1}\n"
                + "mid: !<tag:example.org:thing-1.0>\n  y: 1\n  x: 2\n...\n");
        // The top-level mapping's tag is not stored.
        assertEquals(Arrays.asList("zeta", "alpha", "mid"), keys(km));
        assertEquals(KeyMapSort.KEY_AGE_DOWN, km.getSortBy());
        KeyMap alpha = sub(km, "alpha");
        assertEquals(KeyMapSort.KEY_AGE_DOWN, alpha.getSortBy());
        assertEquals(Arrays.asList("b", "a", YamlTree.ASDF_CLASS), keys(alpha));
        assertEquals(YamlTree.ANON_TYPE, alpha.mapGet0C(YamlTree.ASDF_CLASS));
        KeyMap mid = sub(km, "mid");
        assertEquals(Arrays.asList("y", "x", YamlTree.ASDF_CLASS), keys(mid));
        assertEquals("tag:example.org:thing-1.0", mid.mapGet0C(YamlTree.ASDF_CLASS));
    }

    @Test
    void sequenceBecomesAVector() {
        KeyMap km = treeOf("nums: [1, 2.5, 3]\nstrs: [a, b]\nmaps: [{x: 1}, {y: 2}]\nmixed: [1, a]\n"
                + "matrix: [[1, 2], [3, 4]]\ncube: [[[1, 2], [3, 4]], [[5, 6], [7, 8]]]\nempty: []\n");
        assertEquals(KeyMap.AST__DOUBLETYPE, km.mapType("nums"));
        assertArrayEquals(new double[] {1.0, 2.5, 3.0}, km.mapGet1D("nums"));
        assertEquals(KeyMap.AST__STRINGTYPE, km.mapType("strs"));
        assertArrayEquals(new String[] {"a", "b"}, km.mapGet1C("strs"));

        assertEquals(KeyMap.AST__OBJECTTYPE, km.mapType("maps"));
        assertEquals(2, km.mapLength("maps"));
        KeyMap second = (KeyMap) km.mapGet1A("maps")[1];
        assertEquals(2, second.mapGet0I("y"));
        assertEquals(YamlTree.ANON_TYPE, second.mapGet0C(YamlTree.ASDF_CLASS));

        KeyMap mixed = sub(km, "mixed");
        assertEquals(Arrays.asList("mixed_0", "PREVIOUS_KEY", "mixed_1", YamlTree.ASDF_CLASS), keys(mixed));
        assertEquals(1, mixed.mapGet0I("mixed_0"));
        assertEquals("a", mixed.mapGet0C("mixed_1"));
        assertEquals(YamlTree.SEQ_TYPE, mixed.mapGet0C(YamlTree.ASDF_CLASS));

        KeyMap matrix = sub(km, "matrix");
        assertArrayEquals(new double[] {1.0, 2.0}, matrix.mapGet1D("matrix_0"));
        assertArrayEquals(new double[] {3.0, 4.0}, matrix.mapGet1D("matrix_1"));
        assertEquals(YamlTree.SEQ_TYPE, matrix.mapGet0C(YamlTree.ASDF_CLASS));

        // The rows of each plane are gathered into one KeyMap, which has no SortBy.
        KeyMap cube = sub(km, "cube");
        assertEquals(KeyMapSort.NONE, cube.getSortBy());
        assertArrayEquals(new double[] {1.0, 2.0}, cube.mapGet1D("cube_0_0"));
        assertArrayEquals(new double[] {3.0, 4.0}, cube.mapGet1D("cube_0_1"));
        assertArrayEquals(new double[] {5.0, 6.0}, cube.mapGet1D("cube_1_0"));
        assertArrayEquals(new double[] {7.0, 8.0}, cube.mapGet1D("cube_1_1"));
        assertEquals(YamlTree.SEQ_TYPE, cube.mapGet0C(YamlTree.ASDF_CLASS));

        // An empty sequence stores nothing.
        assertFalse(km.mapHasKey("empty"));
        assertFalse(km.mapHasKey("PREVIOUS_KEY"));
    }

    @Test
    void repeatedKeyExtendsTheVector() {
        KeyMap km = treeOf("a: 1\na: 2\nb: x\na: 3\na: 4\n");
        assertEquals(Arrays.asList("a", "b", "a%1%"), keys(km));
        assertArrayEquals(new int[] {1, 2}, km.mapGet1I("a"));
        assertEquals("x", km.mapGet0C("b"));
        assertArrayEquals(new int[] {3, 4}, km.mapGet1I("a%1%"));
    }

    // ------------------------------------------------------------------
    // Anchors
    // ------------------------------------------------------------------

    @Test
    void aliasCopiesTheAnchoredEntry() {
        Read read = read("s: &s1 hello\nq: &q1 [1, 2]\nm: &m1 {k: v}\ns2: *s1\nq2: *q1\nm2: *m1\n");
        KeyMap km = read.km;
        assertEquals(Arrays.asList("s", "q", "m", "s2", "q2", "m2"), keys(km));
        assertEquals("hello", km.mapGet0C("s2"));
        assertArrayEquals(new double[] {1.0, 2.0}, km.mapGet1D("q2"));
        KeyMap m2 = sub(km, "m2");
        assertEquals("v", m2.mapGet0C("k"));
        assertEquals(YamlTree.ANON_TYPE, m2.mapGet0C(YamlTree.ASDF_CLASS));
        assertEquals(3, read.tree.anchors.mapSize());
        // Each anchor copies its entry, and each alias the anchor's copy: the value of `s`, the two
        // values of `q`, and the entry for `m` with its two entries.
        assertEquals(2 * (1 + 2 + 1 + 2), read.tree.copiedValues);
    }

    @Test
    void anchorNamesAreDistinctFromKeys() {
        Read read = read("x: &a foo\n1: &b bar\ny: *a\n");
        assertEquals(Arrays.asList("x", "1", "y"), keys(read.km));
        assertEquals("foo", read.km.mapGet0C("x"));
        assertEquals("bar", read.km.mapGet0C("1"));
        assertEquals("foo", read.km.mapGet0C("y"));
        assertEquals(Arrays.asList("a", "b"), keys(read.tree.anchors));

        read = read("1: a\nx: &q b\ny: *q\n");
        assertEquals(Arrays.asList("1", "x", "y"), keys(read.km));
        assertEquals("a", read.km.mapGet0C("1"));
        assertEquals("b", read.km.mapGet0C("x"));
        assertEquals("b", read.km.mapGet0C("y"));
        assertEquals(Collections.singletonList("q"), keys(read.tree.anchors));
    }

    private static void assertUndefinedAnchor(String text, String anchor) {
        AstException e = assertThrows(AstException.class, () -> treeOf(text));
        assertEquals(AstException.AST__BASDF, e.getStatus());
        assertEquals("astRead(YamlChan): No definition found for YAML anchor '" + anchor + "'.", e.getMsgText());
    }

    /**
     * The copy of an anchored entry is made under the entry's key and then renamed, as in C, so an
     * entry whose key is the anchor's name is overwritten by the copy and then renamed with it.
     */
    @Test
    void anAnchorNamedAsAKeyCollides() {
        Read read = read("q: 1\nx: &q b\ny: *q\n");
        assertEquals(Arrays.asList("x", "y"), keys(read.km));
        assertEquals("b", read.km.mapGet0C("x"));
        assertEquals("b", read.km.mapGet0C("y"));
        assertEquals(Collections.singletonList("q"), keys(read.tree.anchors));
        assertUndefinedAnchor("x: &k foo\nk: &m bar\ny: *k\n", "k");
    }

    @Test
    void aRedefinedAnchorReplacesTheEarlierOne() {
        KeyMap km = treeOf("a: &s1 x\nb: *s1\nc: &s1 y\nd: *s1\n");
        assertEquals("x", km.mapGet0C("b"));
        assertEquals("y", km.mapGet0C("d"));
    }

    @Test
    void anAliasWithNoDefinitionIsAnError() {
        assertUndefinedAnchor("e: &e1 []\nf: *e1\n", "e1");
        assertUndefinedAnchor("a: *nope\n", "nope");
    }

    // ------------------------------------------------------------------
    // Where a read stops, and the encoding
    // ------------------------------------------------------------------

    @Test
    void stopsAtTheWcs() {
        List<String> lines = Arrays.asList(
                "#ASDF 1.0.0",
                "%YAML 1.1",
                "%TAG ! tag:stsci.edu:asdf/",
                "--- !core/asdf-1.1.0",
                "before: 1",
                "wcs: !<tag:stsci.edu:gwcs/wcs-1.2.0>",
                "  name: ''",
                "  steps: [1, 2]",
                "after: 2",
                "]]] : [ not YAML {",
                "\u0001\u0002\u0003");
        int[] pos = {0};
        Read read = new Read(() -> lines.get(pos[0]++));
        assertEquals(Arrays.asList("before", "wcs"), keys(read.km));
        KeyMap wcs = sub(read.km, "wcs");
        assertEquals("tag:stsci.edu:gwcs/wcs-1.2.0", wcs.mapGet0C(YamlTree.ASDF_CLASS));
        assertArrayEquals(new int[] {1, 2}, wcs.mapGet1I("steps"));
        // The parser looks ahead for the end of the mapping, but no further than the next key.
        assertTrue(pos[0] <= 10, "read " + pos[0] + " lines");
    }

    @Test
    void theDefaultEncodingFollowsTheTags() {
        assertNull(read("a: {b: 1}\nc: !<tag:starlink.ac.uk:x> 1\n").tree.defaultEncoding());
        assertEquals(
                YamlChan.Encoding.ASDF,
                read("a: !<tag:astropy.org:astropy/x-1.0> {b: 1}\n").tree.defaultEncoding());
        assertEquals(
                YamlChan.Encoding.NATIVE,
                read("a: !<tag:stsci.edu:asdf/x-1.0> {b: 1}\nc: !<tag:starlink.ac.uk:ast/x-1.0> {d: 1}\n")
                        .tree
                        .defaultEncoding());
        // A tag that only contains a prefix counts too.
        assertEquals(
                YamlChan.Encoding.ASDF,
                read("a: !<x-tag:stsci.edu:y> {b: 1}\n").tree.defaultEncoding());
    }

    @Test
    void binaryTrailerThroughAFile() throws IOException {
        YamlChan chan = new YamlChan();
        chan.setSourceFile(Fixtures.root().resolve("yaml/binary-trailer.asdf").toString());
        Read read = new Read(chan::readLine);
        assertEquals(YamlChan.Encoding.ASDF, read.tree.defaultEncoding());
        assertTrue(read.km.mapHasKey("wcs"));
    }

    // ------------------------------------------------------------------
    // Errors and limits
    // ------------------------------------------------------------------

    private static void assertYamlError(String text, String message) {
        AstException e = assertThrows(AstException.class, () -> treeOf(text));
        assertEquals("astRead(YamlChan): " + message, e.getMsgText());
        assertEquals(AstException.AST__YAML, e.getStatus());
    }

    @Test
    void stateErrors() {
        String expected = "Cannot interpret the supplied YAML text: expected a ";
        assertYamlError("%YAML 1.1\n--- a plain scalar\n...\n", expected + "mapping-start event.");
        assertYamlError("%YAML 1.1\n---\n- one\n- two\n...\n", expected + "mapping-start event.");
        assertYamlError("# only a comment\n", expected + "document-start event.");
        assertYamlError("", expected + "document-start event.");
        assertYamlError("a: 1\n---\nb: 2\n", expected + "stream-end event.");
        assertYamlError("? [a]\n: 1\n", "Cannot interpret the supplied YAML text:  unexpected event encountered.");
    }

    private static final String TOO_MANY = "YAML anchors and aliases that copy more than 100000 values cannot be read.";

    private static final String TOO_DEEP = "YAML nested more than 131 deep cannot be read.";

    /**
     * Ten anchors, the first a sequence of ten strings and each other a collection of ten aliases to
     * the one before.
     */
    private static String aliasChain(BiFunction<Integer, List<String>, String> collection) {
        StringBuilder text = new StringBuilder("a0: &a0 [x, x, x, x, x, x, x, x, x, x]\n");
        for (int level = 1; level < 10; level++) {
            List<String> aliases = Collections.nCopies(10, "*a" + (level - 1));
            text.append('a')
                    .append(level)
                    .append(": &a")
                    .append(level)
                    .append(' ')
                    .append(collection.apply(level, aliases))
                    .append('\n');
        }
        return text.toString();
    }

    /** Sequences of sequences merge into one KeyMap whose keys every copy shares, so this does not grow. */
    @Test
    void sequencesOfAliasedSequencesMerge() {
        Read read = read(aliasChain((level, aliases) -> "[" + String.join(", ", aliases) + "]"));
        KeyMap a9 = sub(read.km, "a9");
        assertEquals(YamlTree.SEQ_TYPE, a9.mapGet0C(YamlTree.ASDF_CLASS));
        assertEquals(10, a9.mapGet1C("a1_9").length);
        assertTrue(read.tree.copiedValues < 10_000, "copied " + read.tree.copiedValues);
    }

    @Test
    void anAliasBombIsRefused() {
        String text = aliasChain((level, aliases) -> {
            List<String> items = new ArrayList<>();
            for (int i = 0; i < aliases.size(); i++) {
                items.add("k" + level + "_" + i + ": " + aliases.get(i));
            }
            return "{" + String.join(", ", items) + "}";
        });
        assertTimeout(Duration.ofSeconds(5), () -> assertYamlError(text, TOO_MANY));
    }

    /** Each repeat of a key takes the next free name, without trying again those already taken. */
    @Test
    void manyRepeatedKeysReadQuickly() {
        int n = 100_000;
        String text = String.join("", Collections.nCopies(n, "a: 1\nb: 2\n"));
        KeyMap km = assertTimeoutPreemptively(Duration.ofSeconds(10), () -> treeOf(text));
        assertEquals(2, km.mapGet0I("b%" + (n - 1) + "%").intValue());
        assertFalse(km.mapHasKey("b%" + n + "%"));
    }

    /** A name in the document that is spelled as a repeat's is not taken twice. */
    @Test
    void aRepeatedKeyPassesOverNamesInTheDocument() {
        KeyMap km = treeOf("a: 1\na%2%: 2\nb: 3\na: 4\nb: 5\na: 6\n");
        assertEquals(4, km.mapGet0I("a%1%").intValue());
        assertEquals(2, km.mapGet0I("a%2%").intValue());
        assertEquals(6, km.mapGet0I("a%3%").intValue());
    }

    private static String indent(int level) {
        return String.join("", Collections.nCopies(level, "  "));
    }

    /** Anchors nested {@code depth} deep around 2000 values, each of which copies all within it. */
    private static String nestedAnchors(int depth) {
        StringBuilder text = new StringBuilder();
        for (int level = 0; level < depth; level++) {
            text.append(indent(level)).append("a: &a").append(level).append('\n');
        }
        return text.append(indent(depth))
                .append("v: [")
                .append(String.join(", ", Collections.nCopies(2000, "1")))
                .append("]\n")
                .toString();
    }

    @Test
    void nestedAnchorsCountTowardsTheCopyLimit() {
        int depth = MAX_COPIED / 2000 + 1;
        assertYamlError(nestedAnchors(depth), TOO_MANY);
        assertTrue(read(nestedAnchors(depth - 5)).tree.copiedValues <= MAX_COPIED);
    }

    /** A document of mappings nested {@code depth} deep, counting the top level. */
    private static String nested(int depth) {
        StringBuilder text = new StringBuilder();
        for (int level = 0; level < depth - 1; level++) {
            text.append(indent(level)).append("a:\n");
        }
        return text.append(indent(depth - 1)).append("a: 1\n").toString();
    }

    private static KeyMap descend(KeyMap km, int levels) {
        KeyMap inner = km;
        for (int i = 0; i < levels; i++) {
            inner = sub(inner, "a");
        }
        return inner;
    }

    @Test
    void nestingAtTheLimitReads() {
        assertEquals(131, MAX_NESTING);
        assertEquals(1, descend(treeOf(nested(MAX_NESTING)), MAX_NESTING - 1).mapGet0I("a"));
    }

    @Test
    void nestingBeyondTheLimitIsRefused() {
        assertYamlError(nested(MAX_NESTING + 1), TOO_DEEP);
        assertYamlError(nested(3000), TOO_DEEP);
        // A sequence counts as a level.
        assertYamlError(nested(MAX_NESTING).replace("a: 1\n", "a: [1]\n"), TOO_DEEP);
    }

    /** The depth of the mappings {@link #aliasedAt} anchors, the most an alias at the top may copy. */
    private static final int ANCHORED_DEPTH = MAX_NESTING - 1;

    /** Mappings nested {@link #ANCHORED_DEPTH} deep, anchored, with an alias to them {@code depth} deep. */
    private static String aliasedAt(int depth) {
        StringBuilder text = new StringBuilder("x: &x1\n");
        for (String line : nested(ANCHORED_DEPTH).split("\n", 0)) {
            text.append("  ").append(line).append('\n');
        }
        for (int level = 0; level < depth - 1; level++) {
            text.append(indent(level)).append("b:\n");
        }
        return text.append(indent(depth - 1)).append("c: *x1\n").toString();
    }

    @Test
    void aliasCopiesCountTowardsTheNestingLimit() {
        assertTrue(treeOf(aliasedAt(1)).mapHasKey("c"));
        assertYamlError(aliasedAt(2), TOO_DEEP);
    }

    /** A tree nested as deeply as a read allows, anchored and aliased, is read and copied. */
    @Test
    void theDeepestTreeFitsASmallStack() {
        KeyMap copy = NestingLimitsTest.onSmallStack(
                () -> (KeyMap) treeOf(aliasedAt(1)).copy());
        assertEquals(1, descend(sub(copy, "c"), ANCHORED_DEPTH - 1).mapGet0I("a"));
    }

    private static int copied(String entries) {
        return read("a: &a\n" + entries + "b: *a\n").tree.copiedValues;
    }

    @Test
    void keptTextsCountTowardsNoLimit() {
        String quoted = aliasedAt(1).replace("a: 1\n", "a: '1'\n");
        assertNotEquals(aliasedAt(1), quoted);
        Read read = read(quoted);
        assertTrue(descend(sub(read.km, "c"), ANCHORED_DEPTH - 1).mapHasKey(YamlTree.SOURCE_TEXT));
        assertEquals(read(aliasedAt(1)).tree.copiedValues, read.tree.copiedValues);
        assertEquals(copied("  x: 1\n  y: two\n  z: 3\n"), copied("  x: '1'\n  y: 'two'\n  z: 3\n"));
    }

    /** A mapping a document gives under the key of the kept texts counts unless it has their form. */
    @Test
    void anItemOfADocumentsOwnNamedSourceTextCounts() {
        int plain = copied("  x: 1\n  SOURCE_TEXT: 1\n");
        assertTrue(copied("  x: 1\n  SOURCE_TEXT:\n    y: '1'\n") > plain);
        assertTrue(copied("  x: 1\n  SOURCE_TEXT:\n    x: [1, 2]\n") > plain);
        assertTrue(copied("  x: 1\n  SOURCE_TEXT:\n    x: [a]\n    y: b\n") > plain);
    }

    // ------------------------------------------------------------------
    // Numbers
    // ------------------------------------------------------------------

    @Test
    void chr2DoubleReadsNumbersAsCDoes() {
        assertEquals(1.5, CScan.chr2Double("1.5"));
        assertEquals(-3.0, CScan.chr2Double("  -3  "));
        assertEquals(1000.0, CScan.chr2Double("1e3"));
        assertEquals(1.0, CScan.chr2Double("1."));
        assertEquals(7.0, CScan.chr2Double(" 7. "));
        assertEquals(16.0, CScan.chr2Double("0x10"));
        assertEquals(Double.POSITIVE_INFINITY, CScan.chr2Double("inf"));
        assertTrue(Double.isNaN(CScan.chr2Double("nan")));
        assertEquals(1.5, CScan.chr2Double("1.5\t\n"));
        for (String s : new String[] {"", "   ", "abc", "1.5 x", "3m", "1.2.3", "<bad>", ".inf", ".", "-."}) {
            assertEquals(AstObject.AST__BAD, CScan.chr2Double(s), s);
        }
    }
}
