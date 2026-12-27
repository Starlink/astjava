package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * MocChan against C's (mocchan.c), as Rust {@code tests/test_mocchan_oracle.rs} compares it: the
 * lines written for Mocs in each form at several values of MocLineLen, including lengths too short
 * for a value; the Moc read from text divided between lines, blank lines, no text and malformed
 * text, with the MocFormat left behind; a read after one that failed; and the attribute defaults.
 *
 * <p>{@code oracle/mocchan.json} comes from {@code tools/oracle_fixtures/mocchan_probe.c}. Where a
 * line is too short, C reports the error and passes no more lines to the sink; the exception here
 * follows the same lines.
 */
class MocChanOracleTest {

    private static final JsonNode DATA = ProbeData.load("mocchan");

    private static AstObject object(String name) {
        switch (name) {
            case "low":
                Moc low = new Moc();
                low.addCell(Moc.AST__OR, 2, 37);
                low.addCell(Moc.AST__OR, 1, 3);
                low.addCell(Moc.AST__OR, 2, 100);
                low.addCell(Moc.AST__XOR, 1, 25);
                low.addCell(Moc.AST__OR, 0, 7);
                return low;
            case "high":
                Moc high = new Moc();
                high.addCell(Moc.AST__OR, 15, 1234567890);
                high.addCell(Moc.AST__OR, 10, 5);
                high.addCell(Moc.AST__OR, 3, 700);
                high.addCell(Moc.AST__OR, 3, 702);
                high.addCell(Moc.AST__OR, 8, 99999);
                return high;
            case "zoommap":
                return new ZoomMap(2, 2.0);
            default:
                throw new IllegalArgumentException("no object " + name);
        }
    }

    private static String[] strings(JsonNode array) {
        String[] out = new String[array.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = array.get(i).textValue();
        }
        return out;
    }

    @Test
    void writesMatchC() throws IOException {
        for (JsonNode c : DATA.get("WRITES")) {
            String name = c.get(0).textValue();
            final AstObject obj = object(c.get(1).textValue());
            MemoryMocChan ch = new MemoryMocChan();
            if (!c.get(2).textValue().isEmpty()) {
                ch.setMocFormat(c.get(2).textValue());
            }
            if (c.get(3).intValue() > -100) {
                ch.setMocLineLen(c.get(3).intValue());
            }
            int status = c.get(6).intValue();
            if (status == 0) {
                assertEquals(c.get(5).intValue(), ch.write(obj), name);
            } else {
                AstException e = assertThrows(AstException.class, () -> ch.write(obj), name);
                assertEquals(status, e.getStatus(), name);
            }
            List<String> want = new ArrayList<>();
            for (JsonNode line : c.get(4)) {
                want.add(line.textValue());
            }
            assertEquals(want, ch.written, name);
        }
    }

    @Test
    void readsMatchC() throws IOException {
        for (JsonNode c : DATA.get("READS")) {
            String name = c.get(0).textValue();
            MemoryMocChan ch = new MemoryMocChan(strings(c.get(1)));
            if (!c.get(2).textValue().isEmpty()) {
                ch.setMocFormat(c.get(2).textValue());
            }
            if (c.get(3).booleanValue()) {
                Moc moc = (Moc) ch.read();
                assertEquals(c.get(4).intValue(), moc.getMaxOrder(), name);
                assertEquals(c.get(5).textValue(), moc.getMocString(false), name);
            } else {
                AstException e = assertThrows(AstException.class, ch::read, name);
                assertEquals(c.get(7).intValue(), e.getStatus(), name);
            }
            assertEquals(c.get(6).textValue(), ch.getMocFormat(), name + ": MocFormat after");
        }
    }

    @Test
    void aReadAfterAFailedReadContinuesWithTheNextLine() throws IOException {
        JsonNode want = DATA.get("RETRY");
        MemoryMocChan ch = new MemoryMocChan("2/7 x", "3/1");
        assertEquals(
                want.get(0).intValue(),
                assertThrows(AstException.class, ch::read).getStatus());
        assertEquals(want.get(1).textValue(), ((Moc) ch.read()).getMocString(false));
    }

    @Test
    void attributesMatchC() {
        JsonNode want = DATA.get("ATTRS");
        MocChan ch = new MemoryMocChan();
        assertEquals(want.get(0).intValue(), ch.getMocLineLen());
        assertFalse(ch.test("MocLineLen"));
        ch.setMocLineLen(-5);
        assertEquals(want.get(1).intValue(), ch.getMocLineLen());
        assertEquals(want.get(2).booleanValue(), ch.test("MocLineLen"));
        ch.clear("MocLineLen");
        assertEquals(want.get(3).intValue(), ch.getMocLineLen());
        assertEquals(want.get(4).textValue(), ch.getMocFormat());
        assertFalse(ch.test("MocFormat"));
        ch.setMocFormat("JSON");
        assertEquals(want.get(5).textValue(), ch.getMocFormat());
        assertEquals(want.get(6).booleanValue(), ch.test("MocFormat"));
        ch.setMocFormat("UNKNOWN");
        assertEquals(want.get(7).textValue(), ch.getMocFormat());
        assertEquals(want.get(8).booleanValue(), ch.test("MocFormat"));
        assertEquals(ch.getMocFormat(), ch.getC("mocformat"));
    }
}
