package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * The dumps the C hardening tests read with {@code astFromString}, each identified by the test
 * program and the number of the call in it, from 0, with what the C library reported for it ({@code
 * oracle/hardening.json}, see {@link HardeningOracleTest}). A translation of one of those programs
 * reads each dump as C does, checks the status as the C test checks it, and checks that its dump
 * is the one C read and that the messages are C's.
 */
final class CHardening {

    private static final Map<String, JsonNode> CASES = load();

    private CHardening() {}

    private static Map<String, JsonNode> load() {
        Map<String, JsonNode> m = new HashMap<>();
        for (JsonNode c : ProbeData.load("hardening").get("CASES")) {
            m.put(c.get("test").asText() + "#" + c.get("ordinal").asInt(), c);
        }
        return Collections.unmodifiableMap(m);
    }

    /** C's record of call {@code ordinal} of {@code test}. */
    private static JsonNode cCase(String test, int ordinal) {
        JsonNode c = CASES.get(test + "#" + ordinal);
        assertNotNull(c, test + "#" + ordinal + " is not a case");
        return c;
    }

    /**
     * Reads {@code dump}, which must be the dump of call {@code ordinal} of {@code test}, and checks
     * that it is refused with status {@code expected}, as the C test checks, and with C's messages.
     */
    static AstException assertRejected(String test, int ordinal, String dump, int expected) {
        JsonNode c = cCase(test, ordinal);
        String name = test + "#" + ordinal;
        assertEquals(c.get("dump").asText(), dump, name + ": the dump C read");
        assertEquals(expected, c.get("code").asInt(), name + ": C's status");
        AstException e = assertThrows(AstException.class, () -> ChannelText.read(dump), name);
        assertEquals(expected, e.getStatus(), name + ": " + e.getMsgText());
        List<String> want = new ArrayList<>();
        for (JsonNode m : c.get("messages")) {
            want.add(m.asText());
        }
        assertEquals(want, HardeningOracleTest.messages(e), name + ": the messages");
        return e;
    }

    /**
     * Reads {@code dump}, which must be the dump of call {@code ordinal} of {@code test}, and checks
     * that it loads as an Object of class {@code cls}, as the C test checks.
     */
    static AstObject assertAccepted(String test, int ordinal, String dump, String cls) {
        JsonNode c = cCase(test, ordinal);
        String name = test + "#" + ordinal;
        assertEquals(c.get("dump").asText(), dump, name + ": the dump C read");
        assertEquals(0, c.get("code").asInt(), name + ": C's status");
        AstObject obj = ChannelText.read(dump);
        assertEquals(cls, obj.astClass(), name);
        return obj;
    }
}
