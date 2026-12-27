package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Attributes of Mappings that are not Frames, set, read, tested and cleared by name, against the C
 * library: Rust {@code tests/test_mapping_attr_strings.rs}, whose cases come from the Rust
 * repository's {@code tools/oracle_fixtures/mapping_attr_strings_probe.c}. Rust leaves out the
 * operations on UseDefs, which it does not store for a Mapping; this library has it as C does, so
 * nothing is left out.
 */
class MappingAttrStringsOracleTest {

    @Test
    void everyOperationGivesWhatCGives() throws IOException {
        JsonNode cases = ProbeData.load("mapping_attr_strings").get("CASES");
        assertTrue(cases.size() > 10, "too few cases");
        List<String> failures = new ArrayList<>();
        for (JsonNode c : cases) {
            String name = c.get("name").asText();
            String text = c.get("object").asText();
            Channel ch = ChannelText.reader(text);
            ch.registerIntra("double", 1, 1, new IntraMapTest.Doubler());
            AstObject obj = ch.read();
            assertEquals(text, ChannelText.dump(obj), name);
            int i = 0;
            for (JsonNode pair : c.get("ops")) {
                String want = AttrStringsOracleTest.outcome(pair.get(1));
                String got = AttrStringsOracleTest.apply(obj, pair.get(0));
                if (!want.equals(got)) {
                    failures.add(name + " op " + i + " " + pair.get(0) + ":\n      C: " + want + "\n   Java: " + got);
                }
                i++;
            }
            String dump = ChannelText.dump(obj);
            if (!c.get("dump").asText().equals(dump)) {
                failures.add(name + ": dump differs\n--- C\n" + c.get("dump").asText() + "--- Java\n" + dump);
            }
        }
        assertTrue(failures.isEmpty(), failures.size() + " differences from C:\n" + String.join("\n", failures));
    }
}
