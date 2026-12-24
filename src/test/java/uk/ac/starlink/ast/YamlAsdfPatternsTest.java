package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Tests of {@link YamlAsdfPatterns}, translated from Rust's {@code yamlchan/asdf/write/patterns.rs}. */
class YamlAsdfPatternsTest {

    private static CmpMap series(Mapping first, Mapping second) {
        return new CmpMap(first, second, true);
    }

    private static CmpMap affine() {
        return series(
                new MatrixMap(2, 2, 0, new double[] {0.6, -0.8, 0.8, 0.6}), new ShiftMap(new double[] {1.0, 2.0}));
    }

    private static List<YamlAsdfPatterns.Element> find(CmpMap map) {
        return YamlAsdfPatterns.find(map, YamlAsdfWriter.Proxy.UNSET);
    }

    /** The factors of a list of ZoomMaps, negative for one that the list applies inverted. */
    private static List<Double> zooms(List<YamlAsdfPatterns.Element> list) {
        List<Double> result = new ArrayList<>();
        for (YamlAsdfPatterns.Element e : list) {
            double zoom = ((ZoomMap) e.map).getZoom();
            result.add(e.invert ? -zoom : zoom);
        }
        return result;
    }

    @Test
    void aFlattenedMappingKeepsItsOwnInvert() {
        ZoomMap z3 = new ZoomMap(1, 3.0);
        z3.invert();
        CmpMap map = series(series(new ZoomMap(1, 2.0), z3), new ZoomMap(1, 5.0));
        map.invert();
        List<YamlAsdfPatterns.Element> list = YamlAsdfPatterns.flatten(map);
        assertEquals(Arrays.asList(-5.0, 3.0, -2.0), zooms(list));
        assertSame(z3, list.get(1).map);
        assertTrue(z3.getInvert());
    }

    @Test
    void aCmpMapOfTheOtherKindOrWithAnIdentIsNotFlattened() {
        CmpMap parallel = new CmpMap(new ZoomMap(1, 2.0), new ZoomMap(1, 3.0), false);
        CmpMap named = series(new ZoomMap(2, 5.0), new ZoomMap(2, 7.0));
        named.setIdent("keep");
        List<YamlAsdfPatterns.Element> list = YamlAsdfPatterns.flatten(series(parallel, named));
        assertEquals(2, list.size());
        assertSame(parallel, list.get(0).map);
        assertSame(named, list.get(1).map);
    }

    @Test
    void aCmpMapWithAnIdentIsSearchedForWhatItHolds() {
        CmpMap map = affine();
        map.setIdent("keep");
        assertEquals(1, find(map).size());
        // Inside another it is not expanded, and is matched when it is written.
        assertNull(find(series(map, new ZoomMap(2, 2.0))));

        CmpMap outer = series(affine(), new ZoomMap(2, 2.0));
        outer.setIdent("outer");
        assertEquals(2, find(outer).size());
    }

    @Test
    void aCmpMapKnownToMatchNothingIsNotSearched() {
        assertNull(YamlAsdfPatterns.find(affine(), YamlAsdfWriter.Proxy.NOT_ASDF));
    }

    @Test
    void theSearchGoesOnAfterEachSequenceAndKeepsTheFirstInvert() {
        List<YamlAsdfPatterns.Element> list = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            list.add(new YamlAsdfPatterns.Element(new ZoomMap(1, i), i % 2 != 0));
        }
        // Every pair whose first factor is odd: 1 and 2, and 3 and 4, but not 2 and 3.
        assertTrue(YamlAsdfPatterns.replaceRuns(list, 2, run -> {
            double zoom = ((ZoomMap) run.get(0).map).getZoom();
            return zoom % 2.0 == 1.0 ? new ZoomMap(1, 10.0 * zoom) : null;
        }));
        assertEquals(Arrays.asList(-10.0, -30.0, -5.0), zooms(list));
        assertFalse(YamlAsdfPatterns.replaceRuns(list, 2, run -> null));
        assertEquals(3, list.size());
    }

    /** The Mappings of the CmpMap written are left as they were, and not marked as held by another. */
    @Test
    void aSearchLeavesTheMappingsAsTheyWere() {
        CmpMap map = affine();
        Mapping matrix = map.getMap1();
        boolean shared = matrix.isShared();
        map.invert();
        find(map);
        assertEquals(shared, matrix.isShared());
        assertFalse(matrix.getInvert());
        assertFalse(map.hasAssocKeyMap());
    }
}
