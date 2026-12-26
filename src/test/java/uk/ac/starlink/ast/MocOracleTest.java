package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeData;

/**
 * Translation of Rust {@code tests/test_region_moc_oracle.rs}: Mocs built cell by cell, one whose
 * MaxOrder needs 8 byte values, one in Galactic coordinates and an empty one, against C ({@code
 * oracle/region_moc.json}, from {@code tools/oracle_fixtures/region_moc_probe.c}).
 */
class MocOracleTest {

    private static final JsonNode DATA = ProbeData.load("region_moc");

    /** The Moc the probe builds from cells at orders 0 to 2, by each way of combining them. */
    private static Moc low() {
        Moc moc = new Moc();
        moc.addCell(Moc.AST__OR, 2, 37);
        moc.addCell(Moc.AST__OR, 1, 3);
        moc.addCell(Moc.AST__OR, 2, 100);
        moc.addCell(Moc.AST__XOR, 1, 25);
        moc.addCell(Moc.AST__XOR, 2, 101);
        moc.addCell(Moc.AST__AND, 2, 13);
        moc.addCell(Moc.AST__OR, 0, 7);
        moc.addCell(Moc.AST__AND, 2, 30);
        return moc;
    }

    /** The Moc the probe builds for {@code name}. */
    private static Moc built(String name) {
        Moc moc;
        switch (name) {
            case "low":
                return low();
            case "high":
                moc = new Moc();
                moc.addCell(Moc.AST__OR, 15, 1234567890L);
                moc.addCell(Moc.AST__OR, 10, 5);
                moc.addCell(Moc.AST__OR, 3, 700);
                return moc;
            case "galactic":
                moc = low();
                moc.set("System=Galactic");
                return moc;
            case "empty":
                return new Moc();
            default:
                throw new IllegalArgumentException("no case " + name);
        }
    }

    @Test
    void cellsMatchC() {
        int checked = 0;
        for (JsonNode c : DATA.get("CASES")) {
            String name = c.get(0).textValue();
            Moc moc = built(name);
            assertEquals(c.get(3).intValue(), moc.getMocLength(), name + ": MocLength");
            assertEquals(c.get(4).intValue(), moc.getMocType(), name + ": MocType");
            assertEquals(ProbeData.toDouble(c.get(5)), moc.getMocArea(), name + ": MocArea");
            JsonNode cells = c.get(6);
            for (int i = 0; i < cells.size(); i++) {
                long[] want = {
                    cells.get(i).get(0).longValue(), cells.get(i).get(1).longValue()
                };
                assertArrayEquals(want, moc.getCell(i), name + ": cell " + i);
            }
            checked++;
        }
        assertEquals(4, checked);
    }

    @Test
    void dumpsMatchC() {
        for (JsonNode c : DATA.get("CASES")) {
            String name = c.get(0).textValue();
            assertEquals(c.get(1).textValue(), ChannelText.dump(built(name)), name);
            assertEquals(
                    c.get(2).textValue(),
                    ChannelText.dump(ChannelText.read(c.get(1).textValue())),
                    name + ": read back");
        }
    }

    @Test
    void fullDumpsMatchC() throws IOException {
        for (JsonNode c : DATA.get("FULL_DUMPS")) {
            String name = c.get(0).textValue();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Channel ch = new Channel(null, out);
            ch.setFull(1);
            ch.write(built(name));
            assertEquals(c.get(1).textValue(), new String(out.toByteArray(), StandardCharsets.UTF_8), name);
        }
    }

    @Test
    void testCellMatchesC() {
        Moc moc = low();
        for (JsonNode c : DATA.get("TEST_CELLS")) {
            assertEquals(
                    c.get(3).booleanValue(),
                    moc.testCell(
                            c.get(0).intValue(), c.get(1).longValue(), c.get(2).booleanValue()),
                    c.toString());
        }
    }

    @Test
    void errorsMatchC() {
        Moc moc = low();
        AstException e = assertThrows(AstException.class, () -> moc.addCell(Moc.AST__OR, 3, 5));
        assertEquals(DATA.get("CELL_ORDER").intValue(), e.getStatus());
        e = assertThrows(AstException.class, () -> moc.setMaxOrder(3));
        assertEquals(DATA.get("MAX_ORDER_SET").intValue(), e.getStatus());
    }

    /** What moc.c {@code astLoadMoc} refuses. */
    @Test
    void anIllFormedDescriptionIsRefused() {
        String good = DATA.get("CASES").get(0).get(1).textValue();
        String[][] changes = {
            {"NRange = 5", "NRange = -1"},
            {"    MaxOrder = 2 \t# Maximum HEALPix order\n", ""},
            {"NRange = 5", "NRange = 6"},
            {"I0 = 12", "J0 = -1"},
            {"K4 = 127", "K4 = 192"},
            {"I4 = 112", "I4 = 128"},
            {"I1 = 14", "I1 = 12"},
        };
        for (String[] change : changes) {
            String text = good.replace(change[0], change[1]);
            AstException e = assertThrows(AstException.class, () -> ChannelText.read(text), change[1]);
            assertEquals(AstException.AST__LDERR, e.getStatus(), change[1]);
        }
        AstException e =
                assertThrows(AstException.class, () -> ChannelText.read(good.replace("MaxOrder = 2", "MaxOrder = 28")));
        assertEquals(AstException.AST__INVAR, e.getStatus());
    }
}
