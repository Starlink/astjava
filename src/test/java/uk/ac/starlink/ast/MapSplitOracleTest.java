package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Translation of Rust {@code tests/test_map_split_oracle.rs}: {@code mapSplit} against C's {@code
 * astMapSplit} for each class that overrides it, from {@code oracle/map_split.json}: a partial
 * selection, a full permuted one, an index out of range, an index of 0, a repeated index and an
 * empty selection. The base MapSplit and the classes that call it first refuse an index out of
 * range with {@code AST__AXIIN}; the others give no split. A split is compared by its outputs and
 * its dump, byte for byte. Three CmpMaps exercise the decomposition of a CmpMap into the Mappings
 * it applies: an inverted series of three, a series holding a series CmpMap with {@code Ident}
 * set, which is split as one Mapping, and a nested parallel CmpMap split on unsorted inputs.
 *
 * <p>Rust compares {@code tranmap_full_permuted}
 * and {@code ratemap_full_permuted} without their {@code IsSimp} cards, for one card C writes on a
 * component and the port does not. Here a case whose dump differs from C's only in those cards is
 * listed in {@link #ISSIMP_COMPONENT_EXCLUDED}, and {@code
 * issimpComponentExclusionsStillDiffer} fails when it matches; their dumps match C's whole, so
 * the list is empty.
 */
class MapSplitOracleTest {

    /** The cases compared without their {@code IsSimp} cards, with the reason. */
    private static final String[][] ISSIMP_COMPONENT_EXCLUDED = {};

    private static boolean excluded(String name) {
        for (String[] e : ISSIMP_COMPONENT_EXCLUDED) {
            if (e[0].equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** {@code dump} without its {@code IsSimp} lines. */
    private static String withoutIsSimp(String dump) {
        StringBuilder sb = new StringBuilder();
        for (String line : dump.split("\n", -1)) {
            if (!line.trim().startsWith("IsSimp")) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }

    private static Mapping inverted(Mapping m) {
        m.invert();
        return m;
    }

    /** The probe's 2-D ShiftMap. */
    private static Mapping shift2() {
        return new ShiftMap(new double[] {1.0, 2.0});
    }

    /** The probe's MatrixMap that swaps the two axes and scales them. */
    private static Mapping swap() {
        return new MatrixMap(2, 2, new double[][] {{0.0, 2.0}, {3.0, 0.0}});
    }

    /** The probe's Mapping for a case, by the case name's prefix. */
    private static Mapping mapping(String name) {
        if (name.startsWith("unitmap_")) {
            return new UnitMap(3);
        } else if (name.startsWith("zoommap_inverted_")) {
            return inverted(new ZoomMap(3, 2.0));
        } else if (name.startsWith("shiftmap_inverted_")) {
            return inverted(new ShiftMap(new double[] {1.0, 2.0, 3.0}));
        } else if (name.startsWith("winmap_inverted_")) {
            return inverted(new WinMap(
                    2, new double[] {0.0, 0.0}, new double[] {1.0, 1.0}, new double[] {1.0, 2.0}, new double[] {3.0, 6.0
                    }));
        } else if (name.startsWith("permmap_")) {
            int[] p = {2, 1, 3};
            return new PermMap(3, p, 3, p, null);
        } else if (name.startsWith("matrixmap_inverted_")) {
            return inverted(new MatrixMap(2, 2, new double[][] {{2.0, 1.0}, {0.0, 3.0}}));
        } else if (name.startsWith("cmpmap_series_inverted_")) {
            CmpMap first = new CmpMap(new ZoomMap(2, 2.0), shift2(), true);
            return inverted(new CmpMap(first, swap(), true));
        } else if (name.startsWith("cmpmap_series_ident_")) {
            CmpMap inner = new CmpMap(shift2(), swap(), true);
            inner.setIdent("nested");
            return new CmpMap(new ZoomMap(2, 2.0), inner, true);
        } else if (name.startsWith("cmpmap_nested_parallel_")) {
            CmpMap ab = new CmpMap(new ZoomMap(1, 2.0), new ShiftMap(new double[] {1.0}), false);
            WinMap c = new WinMap(1, new double[] {0.0}, new double[] {1.0}, new double[] {1.0}, new double[] {3.0});
            return new CmpMap(ab, c, false);
        } else if (name.startsWith("cmpmap_parallel_")) {
            return new CmpMap(new ZoomMap(1, 2.0), new ShiftMap(new double[] {1.0, 2.0}), false);
        } else if (name.startsWith("wcsmap_")) {
            return new WcsMap(3, WcsMap.AST__TAN, 1, 2);
        } else if (name.startsWith("tranmap_")) {
            return new TranMap(new ZoomMap(3, 2.0), new ZoomMap(3, 2.0));
        } else if (name.startsWith("ratemap_")) {
            return new RateMap(new ZoomMap(2, 2.0), 1, 1);
        } else if (name.startsWith("normmap_")) {
            return new NormMap(new Frame(3));
        }
        throw new IllegalArgumentException("no Java construction for case " + name);
    }

    private static int[] ints(JsonNode n) {
        int[] v = new int[n.size()];
        for (int i = 0; i < v.length; i++) {
            v[i] = n.get(i).asInt();
        }
        return v;
    }

    /** What Java gives for a case: the AST status name, "None", or the outputs and the dump. */
    private static String outcome(Mapping map, int[] inputs) {
        int[] outs = new int[map.getNout()];
        Mapping sub;
        try {
            sub = map.mapSplit(inputs, outs);
        } catch (AstException e) {
            return "Err " + e.getStatusName();
        }
        if (sub == null) {
            return "None";
        }
        return "Split " + Arrays.toString(Arrays.copyOf(outs, sub.getNout())) + "\n" + ChannelText.dump(sub);
    }

    /** C's outcome for a case, in the form of {@link #outcome}. */
    private static String want(JsonNode outcome) {
        String variant = outcome.get("variant").asText();
        switch (variant) {
            case "Err":
                return "Err AST__" + outcome.get("value").asText();
            case "None":
                return "None";
            case "Split":
                return "Split " + Arrays.toString(ints(outcome.get("value").get(0))) + "\n"
                        + outcome.get("value").get(1).asText();
            default:
                throw new IllegalArgumentException("unexpected outcome " + variant);
        }
    }

    @Test
    void mapSplitMatchesTheCLibrary() {
        List<String> failures = new ArrayList<>();
        int ran = 0;
        for (JsonNode c : ProbeData.load("map_split").get("CASES")) {
            String name = c.get(0).asText();
            Mapping map = mapping(name);
            int[] inputs = ints(c.get(1));
            String got = outcome(map, inputs);
            String want = want(c.get(2));
            boolean differs = excluded(name) ? !withoutIsSimp(got).equals(withoutIsSimp(want)) : !got.equals(want);
            if (differs) {
                failures.add(name + " " + Arrays.toString(inputs) + ":\n" + got + "\nC:\n" + want);
            }
            ran++;
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
        assertEquals(71, ran, "cases run");
    }

    /**
     * Rust's {@code issimp_component_exclusions_still_differ}: every case in {@link
     * #ISSIMP_COMPONENT_EXCLUDED} is a split in C whose dump still differs from C's; one that
     * matches has to leave the list.
     */
    @Test
    void issimpComponentExclusionsStillDiffer() {
        for (String[] e : ISSIMP_COMPONENT_EXCLUDED) {
            JsonNode found = null;
            for (JsonNode c : ProbeData.load("map_split").get("CASES")) {
                if (c.get(0).asText().equals(e[0])) {
                    found = c;
                }
            }
            assertNotNull(found, "no case " + e[0]);
            assertEquals("Split", found.get(2).get("variant").asText(), e[0] + " is not a split in C");
            assertNotEquals(
                    want(found.get(2)),
                    outcome(mapping(e[0]), ints(found.get(1))),
                    e[0] + " now matches C; remove it from ISSIMP_COMPONENT_EXCLUDED (" + e[1] + ")");
        }
    }
}
