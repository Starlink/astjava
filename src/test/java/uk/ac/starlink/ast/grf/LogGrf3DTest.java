package uk.ac.starlink.ast.grf;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.StringWriter;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.AstException;
import uk.ac.starlink.ast.AstObject;
import uk.ac.starlink.ast.Grf;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * {@link LogGrf3D} against C's {@code grf3d_log.c}: the checks of C's {@code
 * ast_tester/testgrf3dlog.c} and of Rust {@code tests/test_grf3d.rs}, and the calls of the Rust
 * repository's {@code tools/oracle_fixtures/grf3d_log_probe.c}, whose returned values are compared
 * bit for bit and whose log is compared byte for byte.
 */
class LogGrf3DTest {

    private static final float[] UP = {0f, 1f, 0f};
    private static final float[] NORM = {0f, 0f, 1f};
    private static final float[] ORIGIN = {0f, 0f, 0f};

    /** Half a unit in the sixth decimal place, the tolerance of {@code testgrf3dlog.c}. */
    private static final float TOL = 1e-6f;

    private final StringWriter log = new StringWriter();
    private final LogGrf3D grf = new LogGrf3D(log);

    /** Checks the four corners, then the left end of the baseline, each {@code {x, y, z}}. */
    private static void assertBox(float[][] want, float[][] got) {
        assertEquals(4, got.length);
        for (int axis = 0; axis < 3; axis++) {
            float[] corners = {want[0][axis], want[1][axis], want[2][axis], want[3][axis]};
            assertArrayEquals(corners, got[axis], TOL, "corners, axis " + axis);
        }
        assertArrayEquals(want[4], got[3], TOL, "baseline");
    }

    private static final float[][] BL_BOX = {
        {0f, -0.004f, 0f}, {0.028f, -0.004f, 0f}, {0.028f, 0.020f, 0f}, {0f, 0.020f, 0f}, {0f, 0f, 0f}
    };

    private static final float[][] CC_BOX = {
        {-0.014f, -0.014f, 0f},
        {0.014f, -0.014f, 0f},
        {0.014f, 0.010f, 0f},
        {-0.014f, 0.010f, 0f},
        {-0.014f, -0.010f, 0f}
    };

    @Test
    void theReferencePointIsWhereTheJustificationSays() {
        assertBox(BL_BOX, grf.txExt("ab", ORIGIN, "BL", UP, NORM));
        assertBox(CC_BOX, grf.txExt("ab", ORIGIN, "CC", UP, NORM));
        assertBox(
                new float[][] {
                    {-0.028f, -0.024f, 0f}, {0f, -0.024f, 0f}, {0f, 0f, 0f}, {-0.028f, 0f, 0f}, {-0.028f, -0.020f, 0f}
                },
                grf.txExt("ab", ORIGIN, "TR", UP, NORM));
        assertBox(
                new float[][] {
                    {0f, -0.024f, 0f}, {0.028f, -0.024f, 0f}, {0.028f, 0f, 0f}, {0f, 0f, 0f}, {0f, -0.020f, 0f}
                },
                grf.txExt("ab", ORIGIN, "TL", UP, NORM));
        assertBox(
                new float[][] {
                    {-0.028f, -0.004f, 0f},
                    {0f, -0.004f, 0f},
                    {0f, 0.020f, 0f},
                    {-0.028f, 0.020f, 0f},
                    {-0.028f, 0f, 0f}
                },
                grf.txExt("ab", ORIGIN, "BR", UP, NORM));
    }

    /** C's module takes a justification it does not know, M among them, and a missing one, as centred. */
    @Test
    void anUnknownJustificationIsCentred() {
        assertBox(CC_BOX, grf.txExt("ab", ORIGIN, "MC", UP, NORM));
        assertBox(CC_BOX, grf.txExt("ab", ORIGIN, null, UP, NORM));
        assertBox(CC_BOX, grf.txExt("ab", ORIGIN, "", UP, NORM));
        assertEquals(3, log.toString().split("\n", -1).length - 1);
        assertTrue(log.toString().startsWith("G3DTxExt \"ab\" ref=(0.000,0.000,0.000) just=MC "), log.toString());
        assertEquals(2, log.toString().split(" just=\\?\\? ", -1).length - 1);
    }

    /** C's {@code test_short_just}: a missing second character is ? in the log and centred in the box. */
    @Test
    void aShortJustificationIsCompletedWithTheCentre() {
        assertBox(
                new float[][] {
                    {-0.014f, -0.004f, 0f},
                    {0.014f, -0.004f, 0f},
                    {0.014f, 0.020f, 0f},
                    {-0.014f, 0.020f, 0f},
                    {-0.014f, 0f, 0f}
                },
                grf.txExt("ab", ORIGIN, "B", UP, NORM));
        assertTrue(log.toString().contains(" just=B? "), log.toString());
    }

    @Test
    void theBoxFollowsTheReferencePointAndTheTextPlane() {
        assertBox(
                new float[][] {
                    {1f, 1.996f, 3f}, {1.028f, 1.996f, 3f}, {1.028f, 2.020f, 3f}, {1f, 2.020f, 3f}, {1f, 2f, 3f}
                },
                grf.txExt("ab", new float[] {1f, 2f, 3f}, "BL", UP, NORM));
        // An up vector out of the text plane is projected onto it.
        assertBox(BL_BOX, grf.txExt("ab", ORIGIN, "BL", new float[] {0f, 1f, 1f}, NORM));
        // Seen from the other side, the text runs the other way.
        assertBox(
                new float[][] {
                    {0f, -0.004f, 0f}, {-0.028f, -0.004f, 0f}, {-0.028f, 0.020f, 0f}, {0f, 0.020f, 0f}, {0f, 0f, 0f}
                },
                grf.txExt("ab", ORIGIN, "BL", UP, new float[] {0f, 0f, -1f}));
        // Neither vector need be a unit vector.
        assertBox(
                new float[][] {
                    {0f, 0f, -0.004f}, {0f, 0.028f, -0.004f}, {0f, 0.028f, 0.020f}, {0f, 0f, 0.020f}, {0f, 0f, 0f}
                },
                grf.txExt("ab", ORIGIN, "BL", new float[] {0f, 0f, 2f}, new float[] {5f, 0f, 0f}));
    }

    @Test
    void theTextSizeScalesTheBoxAndTheCharacterHeight() {
        assertEquals(1.0, grf.attr(Grf.GRF__SIZE, 2.0, Grf.GRF__TEXT), 0.0);
        assertBox(
                new float[][] {
                    {0f, -0.008f, 0f}, {0.056f, -0.008f, 0f}, {0.056f, 0.040f, 0f}, {0f, 0.040f, 0f}, {0f, 0f, 0f}
                },
                grf.txExt("ab", ORIGIN, "BL", UP, NORM));
        assertEquals(0.04f, grf.qch(), TOL);
        // A size of zero or less counts as 1.
        grf.attr(Grf.GRF__SIZE, 0.0, Grf.GRF__TEXT);
        assertEquals(0.02f, grf.qch(), TOL);
        grf.attr(Grf.GRF__SIZE, -1.0, Grf.GRF__TEXT);
        assertEquals(0.02f, grf.qch(), TOL);
    }

    @Test
    void theScaleSetsTheSizeOfAMillimetre() {
        assertEquals(200.0, grf.getScale(), 0.0);
        assertEquals(0.02f, grf.qch(), TOL);
        grf.setScale(100.0);
        assertEquals(0.04f, grf.qch(), TOL);
        assertEquals(100.0, grf.getScale(), 0.0);
    }

    /** A measurement that fails logs nothing. */
    @Test
    void vectorsWithoutAPlaneAreRefused() {
        AstException e = assertThrows(AstException.class, () -> grf.txExt("ab", ORIGIN, "BL", UP, ORIGIN));
        assertEquals(AstException.AST__GRFER, e.getStatus());
        assertEquals("astG3DTxExt: Zero length normal vector supplied. (AST__GRFER)", e.getMessage());
        e = assertThrows(AstException.class, () -> grf.txExt("ab", ORIGIN, "BL", NORM, NORM));
        assertEquals(AstException.AST__GRFER, e.getStatus());
        assertEquals(
                "astG3DTxExt: Zero length up-vector supplied (or the up-vector is parallel to the normal vector). (AST__GRFER)",
                e.getMessage());
        assertEquals("", log.toString());
    }

    @Test
    void emptyTextHasABoxOfZeros() {
        for (String text : new String[] {"", null}) {
            float[][] box = grf.txExt(text, new float[] {1f, 2f, 3f}, "BL", UP, NORM);
            assertBox(new float[5][3], box);
        }
    }

    @Test
    void attributesAreQueriedAndSet() {
        assertEquals(1.0, grf.attr(Grf.GRF__COLOUR, 3.0, Grf.GRF__LINE), 0.0);
        assertEquals(3.0, grf.attr(Grf.GRF__COLOUR, AstObject.AST__BAD, Grf.GRF__LINE), 0.0);
        assertEquals(1.0, grf.attr(Grf.GRF__COLOUR, AstObject.AST__BAD, Grf.GRF__MARK), 0.0);
        assertEquals("G3DAttr COLOUR=3.0000 prim=LINE\n", log.toString());
        AstException e = assertThrows(AstException.class, () -> grf.attr(99, 1.0, Grf.GRF__TEXT));
        assertEquals(AstException.AST__GRFER, e.getStatus());
        assertEquals("astG3DAttr: Unknown graphics attribute '99' requested. (AST__GRFER)", e.getMessage());
        for (int cap : new int[] {Grf.GRF__ESC, Grf.GRF__MJUST, Grf.GRF__SCALES}) {
            assertEquals(0, grf.cap(cap, 1));
        }
    }

    /** The lines {@code testgrf3dlog.c} pins. */
    @Test
    void callsAreLoggedAsCLogsThem() {
        float[] x = {0f, 1f, 0.5f};
        float[] y = {0f, 0.5f, 0.5f};
        float[] z = {0f, 0.25f, 0.125f};
        float[] ref = {0.1f, 0.2f, 0.3f};
        grf.flush();
        grf.line(3, x, y, z);
        grf.mark(2, x, y, z, 2, NORM);
        grf.text("hi", ref, "CC", UP, NORM);
        grf.text("hi", ref, null, UP, NORM);
        grf.line(0, new float[0], new float[0], new float[0]);
        grf.txExt("ab", ORIGIN, null, UP, NORM);
        assertEquals(
                "G3DFlush\n"
                        + "G3DLine n=3 (0.000,0.000,0.000) (1.000,0.500,0.250) (0.500,0.500,0.125)\n"
                        + "G3DMark type=2 norm=(0.000,0.000,1.000) n=2 (0.000,0.000,0.000) (1.000,0.500,0.250)\n"
                        + "G3DText \"hi\" ref=(0.100,0.200,0.300) just=CC up=(0.000,1.000,0.000) norm=(0.000,0.000,1.000)\n"
                        + "G3DText \"hi\" ref=(0.100,0.200,0.300) just=?? up=(0.000,1.000,0.000) norm=(0.000,0.000,1.000)\n"
                        + "G3DLine n=0\n"
                        + "G3DTxExt \"ab\" ref=(0.000,0.000,0.000) just=?? box=(-0.014,-0.014,0.000)-(0.014,-0.014,0.000)-"
                        + "(0.014,0.010,0.000)-(-0.014,0.010,0.000) bl=(-0.014,-0.010,0.000)\n",
                log.toString());
    }

    /** A call with fewer values than points is refused, and not logged. */
    @Test
    void shortArraysAreRefused() {
        float[] two = {0f, 1f};
        float[] one = {0f};
        AstException e = assertThrows(AstException.class, () -> grf.line(2, two, one, two));
        assertEquals(AstException.AST__GRFER, e.getStatus());
        assertEquals(
                "astG3DLine: 2 points were given with 2 x values, 1 y values and 2 z values. (AST__GRFER)",
                e.getMessage());
        e = assertThrows(AstException.class, () -> grf.mark(2, two, two, null, 1, NORM));
        assertEquals(
                "astG3DMark: 2 points were given with 2 x values, 2 y values and 0 z values. (AST__GRFER)",
                e.getMessage());
        assertEquals("", log.toString());
    }

    /** A writer that fails is a graphics error, as for {@link LogGrf}. */
    @Test
    void aFailedWriteIsAGraphicsError() {
        Appendable full = new Appendable() {
            @Override
            public Appendable append(CharSequence s) throws IOException {
                throw new IOException("disc full");
            }

            @Override
            public Appendable append(CharSequence s, int start, int end) throws IOException {
                throw new IOException("disc full");
            }

            @Override
            public Appendable append(char c) throws IOException {
                throw new IOException("disc full");
            }
        };
        AstException e = assertThrows(AstException.class, () -> {
            try (LogGrf3D broken = new LogGrf3D(full)) {
                broken.flush();
            }
        });
        assertEquals(AstException.AST__GRFER, e.getStatus());
        assertEquals("Cannot write graphics output: disc full (AST__GRFER)", e.getMessage());
    }

    private static float[] floats(JsonNode n) {
        float[] out = new float[n.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = (float) ProbeData.toDouble(n.get(i));
        }
        return out;
    }

    private static int index(String name, String... names) {
        for (int i = 0; i < names.length; i++) {
            if (names[i].equals(name)) {
                return i;
            }
        }
        throw new IllegalStateException("unknown name " + name);
    }

    /** What the call gave, written as {@link #wanted} writes C's result. */
    private String replay(JsonNode call) {
        JsonNode v = call.get("value");
        switch (call.get("variant").asText()) {
            case "Qch":
                return "Value " + grf.qch();
            case "TxExt":
                try {
                    float[][] b = grf.txExt(
                            v.get(0).asText(), floats(v.get(1)), v.get(2).asText(), floats(v.get(3)), floats(v.get(4)));
                    return "Box " + Arrays.deepToString(b);
                } catch (AstException e) {
                    return "Error " + e.getStatusName();
                }
            case "Text":
                grf.text(v.get(0).asText(), floats(v.get(1)), v.get(2).asText(), floats(v.get(3)), floats(v.get(4)));
                return "Done";
            case "Line":
                grf.line(v.get(0).size(), floats(v.get(0)), floats(v.get(1)), floats(v.get(2)));
                return "Done";
            case "Mark":
                grf.mark(
                        v.get(0).size(),
                        floats(v.get(0)),
                        floats(v.get(1)),
                        floats(v.get(2)),
                        v.get(3).asInt(),
                        floats(v.get(4)));
                return "Done";
            case "Attr":
                return "Previous "
                        + grf.attr(
                                index(v.get(0).asText(), "Style", "Width", "Size", "Font", "Colour"),
                                v.get(1).isNull() ? AstObject.AST__BAD : ProbeData.toDouble(v.get(1)),
                                index(v.get(2).asText(), "Text", "Line", "Mark"));
            case "Cap":
                int[] caps = {Grf.GRF__ESC, Grf.GRF__MJUST, Grf.GRF__SCALES};
                return "Cap "
                        + (grf.cap(
                                        caps[index(v.get(0).asText(), "Escapes", "MJust", "Scales")],
                                        v.get(1).asInt())
                                != 0);
            case "Flush":
                grf.flush();
                return "Done";
            case "SetScale":
                grf.setScale(ProbeData.toDouble(v));
                return "Done";
            default:
                throw new IllegalStateException("unknown call " + call);
        }
    }

    private static String wanted(JsonNode want) {
        JsonNode v = want.get("value");
        switch (want.get("variant").asText()) {
            case "Done":
                return "Done";
            case "Value":
                return "Value " + (float) ProbeData.toDouble(v);
            case "Box3d":
                float[][] b = {floats(v.get(0)), floats(v.get(1)), floats(v.get(2)), floats(v.get(3))};
                return "Box " + Arrays.deepToString(b);
            case "Previous":
                return "Previous " + ProbeData.toDouble(v);
            case "Cap":
                return "Cap " + v.asBoolean();
            case "Error":
                return "Error AST__GRFER";
            default:
                throw new IllegalStateException("unknown result " + want);
        }
    }

    /**
     * The probe's calls give C's values, each float the same to the last bit, and C's log. The one
     * text that is not ASCII, {@code a°}, is measured by its two characters here and by its three
     * bytes in C, so its box is left out here.
     */
    @Test
    void theProbesCallsGiveCsValuesAndLog() {
        JsonNode table = ProbeData.load("grf3d_log");
        JsonNode calls = table.get("CALLS");
        assertEquals(table.get("NCALLS").asInt(), calls.size());
        int i = 0;
        int accented = 0;
        for (JsonNode pair : calls) {
            String want = wanted(pair.get(1));
            String got = replay(pair.get(0));
            if (isMeasuredInBytes(pair.get(0))) {
                accented++;
                assertNotEquals(want, got, "call " + i + " now matches C");
            } else {
                assertEquals(want, got, "call " + i + " " + pair.get(0));
            }
            i++;
        }
        assertEquals(1, accented);
        String[] c = table.get("LOG").asText().split("\n", -1);
        String[] java = log.toString().split("\n", -1);
        assertEquals(c.length, java.length);
        for (int k = 0; k < c.length; k++) {
            if (!c[k].startsWith("G3DTxExt \"a°\"")) {
                assertEquals(c[k], java[k], "line " + k);
            }
        }
    }

    private static boolean isMeasuredInBytes(JsonNode call) {
        return "TxExt".equals(call.get("variant").asText())
                && call.get("value").get(0).asText().chars().anyMatch(ch -> ch > 127);
    }

    /** An accented letter is as wide as any other, where C counts the bytes of its UTF-8. */
    @Test
    void textIsMeasuredInCharacters() {
        assertArrayEquals(grf.txExt("ab", ORIGIN, "BL", UP, NORM), grf.txExt("a°", ORIGIN, "BL", UP, NORM));
    }
}
