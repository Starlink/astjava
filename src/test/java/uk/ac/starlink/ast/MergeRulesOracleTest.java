package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Merge rules of the simplification against C's: a translation of Rust {@code
 * tests/test_merge_rules_oracle.rs}. The rules are those of a ZoomMap absorbed into a MatrixMap, a
 * ShiftMap or an inverted WinMap beside it (zoommap.c {@code MapMerge}), and of a PermMap merged
 * with the PermMaps and UnitMaps around it (permmap.c {@code MapMerge}).
 *
 * <p>Each case of {@code oracle/merge_rules.json} holds C's dump of a Mapping and that of its
 * simplification, compared whole, so that the record of a simplified Mapping is compared too.
 */
class MergeRulesOracleTest {

    private static final JsonNode CASES = ProbeData.load("merge_rules").get("CASES");

    private final List<String> failures = new ArrayList<>();

    private static JsonNode find(String name) {
        for (JsonNode c : CASES) {
            if (name.equals(c.get(0).textValue())) {
                return c;
            }
        }
        throw new IllegalArgumentException(name);
    }

    private void check(String name, Mapping map) {
        JsonNode c = find(name);
        compare(name + ": built", c.get(1).textValue(), map);
        compare(name + ": simplified", c.get(2).textValue(), map.simplify());
    }

    private void compare(String what, String want, Mapping map) {
        String got = ChannelText.dump(map);
        if (!got.equals(want)) {
            failures.add(what + "\n" + got + "C:\n" + want);
        }
    }

    @Test
    void mergesMatchTheCLibrary() {
        assertEquals(23, CASES.size());
        for (JsonNode c : CASES) {
            check(c.get(0).textValue(), (Mapping) ChannelText.read(c.get(1).textValue()));
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    private static PermMap outOfRange() {
        return new PermMap(2, new int[] {1, 1}, 2, new int[] {2, 4}, null);
    }

    private static PermMap swap() {
        return new PermMap(2, new int[] {2, 1}, 2, new int[] {2, 1}, null);
    }

    private static PermMap nextIndex() {
        return new PermMap(2, new int[] {1, 2}, 3, new int[] {1, 2, 3}, null);
    }

    /**
     * PermMaps built with indices C takes to be a bad coordinate: one outside the coordinates of the
     * PermMap that gives it, and one more than the coordinates on the other side.
     */
    @Test
    void permMapsBuiltWithBadIndicesMatchTheCLibrary() {
        check("out-of-range-perm-alone", outOfRange());
        check("out-of-range-perm-beside-swap", new CmpMap(outOfRange(), swap(), false));
        check("swap-beside-out-of-range-perm", new CmpMap(swap(), outOfRange(), false));
        check("out-of-range-perm-then-swap", new CmpMap(outOfRange(), swap(), true));
        check("next-index-perm-alone", nextIndex());
        check("next-index-perm-then-unit", new CmpMap(nextIndex(), new UnitMap(3), true));
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }
}
