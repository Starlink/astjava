package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Translation of Rust {@code tests/test_hardening_oracle.rs}: every corrupt dump the C hardening
 * tests read must be refused with the C library's error code and its whole ordered list of
 * messages, or loaded where C loads it, and never fail with anything but an {@link AstException} or
 * take more than 10 s.
 *
 * <p>The cases are every {@code astFromString} call of {@code ast_tester/} {@code
 * testcorruptinput.c}, {@code testloaderhardening.c}, {@code testframeperm.c}, {@code
 * testframesetload.c} and {@code testdssmap.c}, recorded with the C library's status and messages
 * by the Rust repository's {@code tools/oracle_fixtures/hardening_probe.c}; {@code
 * oracle/hardening.json} is their conversion. C's first message, "AST: Error in routine ...", names
 * the calling C function and is not recorded.
 */
class HardeningOracleTest {

    /** The cases of classes this library does not have, each with the reason. */
    private static final Map<String, String> EXCLUDED = excludedCases();

    /**
     * Cases this library does not yet match because the change they need belongs to another part
     * of the work, each with the reason.
     */
    private static final Map<String, String> DEFERRED = deferredCases();

    /**
     * Cases whose first message C cuts to fit its 1023-character buffer, which this library does
     * not: the message here must begin with C's and go on with the rest of the value C left out.
     */
    private static final Map<String, String> CUT_BY_C = cutByC();

    private static Map<String, String> excludedCases() {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i : new int[] {24, 25, 120}) {
            m.put("testcorruptinput#" + i, "needs Table");
        }
        m.put("testcorruptinput#26", "needs FitsTable");
        for (int i = 38; i <= 44; i++) {
            m.put("testloaderhardening#" + i, "needs Plot");
        }
        for (int i = 45; i <= 51; i++) {
            m.put("testloaderhardening#" + i, "needs Plot3D");
        }
        for (int i = 52; i <= 57; i++) {
            m.put("testloaderhardening#" + i, "needs Moc");
        }
        return Collections.unmodifiableMap(m);
    }

    private static Map<String, String> deferredCases() {
        Map<String, String> m = new LinkedHashMap<>();
        String mxaxes = "pin 51123135: Task 3 (AST__MXAXES, b3a1143b: more than 65536 axes are refused)";
        for (int i : new int[] {9, 10, 11, 12, 13, 14, 60}) {
            m.put("testcorruptinput#" + i, mxaxes);
        }
        String mxloadval = "pin 51123135: Task 3 (PointSet MXLOADVAL, 63c9f42f: more than 9999999 values are refused)";
        for (int i : new int[] {31, 72, 73, 74}) {
            m.put("testcorruptinput#" + i, mxloadval);
        }
        m.put(
                "testcorruptinput#102",
                "pin 51123135: Task 3 (PermMap MXLOADCON, c6932471: more than 99999 constants are refused)");
        String mxloadel = "pin 51123135: Task 3 (MatrixMap MXLOADEL, da7d3330: more than 9999999 elements are refused)";
        m.put("testcorruptinput#110", mxloadel);
        m.put("testcorruptinput#111", mxloadel);
        for (int i = 6; i <= 9; i++) {
            m.put(
                    "testdssmap#" + i,
                    "pin 51123135: Task 8 (row 7.4, cba0743a: a plate centre or offset too large for the DSS"
                            + " keywords is refused)");
        }
        return Collections.unmodifiableMap(m);
    }

    private static Map<String, String> cutByC() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("testcorruptinput#117", "a Naxes of 5000 digits, which the message quotes");
        m.put("testcorruptinput#118", "a System of 5000 characters, which the message quotes");
        return Collections.unmodifiableMap(m);
    }

    private static List<JsonNode> cases() {
        List<JsonNode> out = new ArrayList<>();
        for (JsonNode c : ProbeData.load("hardening").get("CASES")) {
            out.add(c);
        }
        return out;
    }

    private static String name(JsonNode c) {
        return c.get("test").asText() + "#" + c.get("ordinal").asInt();
    }

    private static List<String> strings(JsonNode array) {
        List<String> out = new ArrayList<>();
        for (JsonNode n : array) {
            out.add(n.asText());
        }
        return out;
    }

    /** The messages of {@code e} in C's order. */
    static List<String> messages(AstException e) {
        return Arrays.asList(e.getMsgText().split("\n", -1));
    }

    /** Whether {@code got} is C's {@code want}, allowing for C's cut of the first message. */
    private static boolean sameMessages(String name, List<String> got, List<String> want) {
        return got.equals(want)
                || (CUT_BY_C.containsKey(name)
                        && got.size() == want.size()
                        && got.get(0).length() > want.get(0).length()
                        && want.get(0).length() >= 1023
                        && got.get(0).startsWith(want.get(0))
                        && got.subList(1, got.size()).equals(want.subList(1, want.size())));
    }

    /**
     * Reads {@code dump} on its own thread, giving null if it loaded, the AstException if it was
     * refused, or a String saying what went wrong if it threw anything else, read nothing or took
     * more than 10 s.
     */
    private static Object read(String dump) {
        AtomicReference<Object> result = new AtomicReference<>();
        Thread t = new Thread(
                () -> {
                    try {
                        AstObject obj = ChannelText.reader(dump).read();
                        result.set(obj == null ? "no Object read" : null);
                    } catch (AstException e) {
                        result.set(e);
                    } catch (IOException e) {
                        result.set("threw " + e);
                    }
                },
                "hardening case");
        t.setDaemon(true);
        t.setUncaughtExceptionHandler((th, e) -> result.set("threw " + e));
        t.start();
        try {
            t.join(10_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "interrupted";
        }
        return t.isAlive() ? "took more than 10 s" : result.get();
    }

    /** How the result of reading {@code c} differs from C's, or null if it matches. */
    private static String difference(JsonNode c) {
        String name = name(c);
        int code = c.get("code").asInt();
        List<String> want = strings(c.get("messages"));
        Object got = read(c.get("dump").asText());
        if (got == null) {
            return code == 0 ? null : "loaded, where C gave " + code + " " + want;
        }
        if (got instanceof String) {
            return (String) got;
        }
        AstException error = (AstException) got;
        List<String> msgs = messages(error);
        if (code == 0) {
            return "refused with " + error.getStatus() + " " + msgs + ", where C loads it";
        }
        if (error.getStatus() != code || !sameMessages(name, msgs, want)) {
            return "gave " + error.getStatus() + " " + msgs + ", where C gave " + code + " " + want;
        }
        return null;
    }

    @Test
    void casesMatchTheCLibrary() {
        List<String> failures = new ArrayList<>();
        int run = 0;
        for (JsonNode c : cases()) {
            if (EXCLUDED.containsKey(name(c)) || DEFERRED.containsKey(name(c))) {
                continue;
            }
            run++;
            String d = difference(c);
            if (d != null) {
                failures.add(name(c) + ": " + d);
            }
        }
        assertEquals(261 - EXCLUDED.size() - DEFERRED.size(), run);
        assertTrue(failures.isEmpty(), failures.size() + " cases differ:\n" + String.join("\n", failures));
    }

    /**
     * The case named by the system property {@code ast.hardeningCase} ({@code <test>#<ordinal>}),
     * failing with how this library differs from C, so that one case can be looked at alone;
     * otherwise nothing.
     */
    @Test
    void runOneCase() {
        String wanted = System.getProperty("ast.hardeningCase");
        if (wanted == null) {
            return;
        }
        for (JsonNode c : cases()) {
            if (name(c).equals(wanted)) {
                String d = difference(c);
                assertNull(d, d);
                return;
            }
        }
        throw new AssertionError("no case " + wanted);
    }

    /** Each excluded case is a case, and its dump is of the class the reason names. */
    @Test
    void excludedCasesNeedAClassThisLibraryLacks() {
        Map<String, JsonNode> byName = new LinkedHashMap<>();
        for (JsonNode c : cases()) {
            byName.put(name(c), c);
        }
        for (Map.Entry<String, String> e : EXCLUDED.entrySet()) {
            JsonNode c = byName.get(e.getKey());
            assertNotNull(c, e.getKey() + " is not a case");
            String cls = e.getValue().substring("needs ".length());
            assertTrue(
                    c.get("dump").asText().trim().startsWith("Begin " + cls + "\n"),
                    e.getKey() + " is not a " + cls + " dump");
        }
    }

    /** Each deferred case is a case this library still does not match. */
    @Test
    void deferredCasesStillDiffer() {
        List<String> nowMatching = new ArrayList<>();
        int found = 0;
        for (JsonNode c : cases()) {
            String reason = DEFERRED.get(name(c));
            if (reason != null) {
                found++;
                if (difference(c) == null) {
                    nowMatching.add(name(c) + " (" + reason + ")");
                }
            }
        }
        assertEquals(DEFERRED.size(), found, "a deferred case is not a case");
        assertTrue(nowMatching.isEmpty(), "now match C; remove from DEFERRED: " + nowMatching);
    }

    /**
     * Each case in {@link #CUT_BY_C} is one whose message C cut: were it not, the relaxation would
     * be hiding a difference.
     */
    @Test
    void cutCasesAreCutByC() {
        for (JsonNode c : cases()) {
            String what = CUT_BY_C.get(name(c));
            if (what != null) {
                JsonNode first = c.get("messages").get(0);
                assertTrue(
                        first != null && first.asText().length() >= 1023,
                        name(c) + " (" + what + "): C did not cut its message");
            }
        }
    }
}
