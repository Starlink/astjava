package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * What is written for Mappings whose state a merge or a constructor changes, and the messages for
 * some values that are refused, against C ({@code probes/mapping_state_probe.c}).
 */
class MappingStateCTest {

    private static final Map<String, String> PROBE = ProbeOutput.load("mapping_state_probe");

    private static final double INF = Double.POSITIVE_INFINITY;

    private static void check(String name, String actual) {
        assertEquals(PROBE.get(name), actual.replaceAll("[ \t]+\n", "\n"), name);
    }

    private static void checkDump(String name, Mapping map) {
        check(name, ChannelText.dump(map));
    }

    /** The dump of {@code map} and of its simplification. */
    private static void checkSimplified(String name, Mapping map) {
        checkDump(name, map);
        checkDump(name + "_simplified", map.simplify());
    }

    private static void checkRefused(String name, Executable call) {
        AstException e = assertThrows(AstException.class, call, name);
        check(name, e.getMsgText() + "\nstatus " + e.getStatus() + "\n");
    }

    private static CmpMap zoomThenZoom() {
        return new CmpMap(new ZoomMap(1, 2.0), new ZoomMap(1, 3.0), true);
    }

    /** The components of a TranMap, and the Mapping of a RateMap, keep the record of their simplification. */
    @Test
    void componentsKeepTheRecordOfTheirSimplification() {
        TranMap plain = new TranMap(new ZoomMap(1, 6.0), new ZoomMap(1, 7.0));
        checkSimplified("tranmap_unreduced", plain);
        checkSimplified("tranmap_first_reduced", new TranMap(zoomThenZoom(), new ZoomMap(1, 7.0)));
        checkSimplified("tranmap_second_reduced", new TranMap(new ZoomMap(1, 7.0), zoomThenZoom()));
        TranMap again = new TranMap(new ZoomMap(1, 6.0), new ZoomMap(1, 7.0));
        checkSimplified("tranmap_in_parallel", new CmpMap(again, new PcdMap(0.2, new double[] {0.0, 0.0}), false));
        checkSimplified("ratemap", new RateMap(new ZoomMap(2, 6.0), 1, 1));
    }

    private static MatrixMap withIdent(MatrixMap map) {
        map.setIdent("mtx");
        return map;
    }

    /** A MatrixMap a ZoomMap is merged into keeps its Ident and its Invert attribute. */
    @Test
    void aZoomedMatrixMapKeepsItsState() {
        double[][] full = {{1.0, 2.0}, {3.0, 4.0}};
        ZoomMap zoom = new ZoomMap(2, 3.0);
        checkSimplified("matrix_then_zoom", new CmpMap(withIdent(new MatrixMap(2, 2, full)), zoom, true));
        MatrixMap inverted = withIdent(new MatrixMap(2, 2, full));
        inverted.invert();
        checkSimplified("inverted_matrix_then_zoom", new CmpMap(inverted, zoom, true));
        Mapping diagonal =
                withIdent(new MatrixMap(2, 2, new double[] {2.0, 4.0})).simplify();
        checkSimplified("simplified_diagonal_then_zoom", new CmpMap(diagonal, zoom, true));
    }

    /** An entry naming a coordinate that does not exist is bad, and a Nin of zero is not written. */
    @Test
    void permMapsWithoutACoordinate() {
        double[] con = {2.5};
        checkDump("permmap_missing", new PermMap(2, new int[] {3, 1}, 2, new int[] {-1, 4}, con));
        PermMap inverted = new PermMap(1, new int[] {4}, 3, new int[] {1, 2, -1}, con);
        inverted.invert();
        checkDump("permmap_missing_inverted", inverted);
        checkDump("permmap_no_inputs", new PermMap(0, new int[0], 1, new int[] {-1}, con));
    }

    @Test
    void infiniteMatrixElementsAreStoredAsBad() {
        checkDump("matrix_infinite", new MatrixMap(2, 2, new double[][] {{INF, 1.0}, {-1.0, 2.0}}));
        checkDump("matrix_infinite_diagonal", new MatrixMap(2, 2, new double[] {-INF, 2.0}));
    }

    @Test
    void refusalsHaveTheMessagesOfC() {
        FrameSet fs = new FrameSet(new Frame(2));
        checkRefused("addframe_inputs", () -> fs.addFrame(1, new ZoomMap(1, 2.0), new Frame(1)));
        checkRefused("addframe_outputs", () -> fs.addFrame(1, new ZoomMap(2, 2.0), new Frame(1)));
        checkRefused("zoom_zero", () -> new ZoomMap(1, 0.0));
        checkRefused("zoom_set_zero", () -> new ZoomMap(1, 2.0).setZoom(0.0));
    }

    /** A value that cannot be appended to an entry leaves the entry as it is. */
    @Test
    void aFailedAppendAddsNoElement() {
        KeyMap km = new KeyMap();
        km.mapPut0C("S", "text", null);
        AstException e = assertThrows(AstException.class, () -> km.mapPutElemA("S", 1, new KeyMap()));
        check("failed_append", e.getMsgText() + "\nstatus " + e.getStatus() + "\nlength " + km.mapLength("S") + "\n");
    }
}
