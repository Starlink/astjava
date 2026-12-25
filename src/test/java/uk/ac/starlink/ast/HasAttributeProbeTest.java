package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * {@link AstObject#hasAttribute} against C ({@code probes/has_attribute_probe}): every attribute C
 * documents, and names that are not attributes, asked of an Object of each class.
 */
class HasAttributeProbeTest {

    @Test
    void theAttributesOfEachClassAreThoseOfC() throws IOException {
        JsonNode root;
        try (InputStream in = getClass().getResourceAsStream("/probes/has_attribute_probe.json")) {
            ObjectMapper mapper = new ObjectMapper();
            // The probe writes JSON, which tools/probes.sh keeps as a string.
            root = mapper.readTree(mapper.readTree(in).get("output").textValue());
        }
        JsonNode names = root.get("NAMES");
        List<String> wrong = new ArrayList<>();
        for (JsonNode c : root.get("CASES")) {
            AstObject obj = ChannelText.read(c.get(1).textValue());
            String cls = c.get(0).textValue();
            assertEquals(cls, obj.getC("Class"));
            String want = c.get(2).textValue();
            for (int i = 0; i < names.size(); i++) {
                // C cannot give the ObjSize of a SwitchMap without reading past an array.
                boolean has = want.charAt(i) != '0';
                String name = names.get(i).textValue();
                if (obj.hasAttribute(name) != has) {
                    wrong.add(cls + " \"" + name + "\" is " + has + " in C");
                }
            }
        }
        assertEquals(54, root.get("CASES").size());
        assertEquals(Collections.emptyList(), wrong);
    }
}
