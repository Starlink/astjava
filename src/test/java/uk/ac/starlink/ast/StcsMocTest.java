package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import uk.ac.starlink.ast.testsupport.ProbeData;
import uk.ac.starlink.ast.testsupport.StcsCorpus;

/**
 * The Mocs of the Regions the STC-S corpus describes: against C ({@code oracle/stcs_moc.json}, from
 * {@code tools/oracle_fixtures/stcs_moc_probe.c}), and between the cells that the CDS's own
 * programs find inside each Region and those they find overlapping it.
 */
class StcsMocTest {

    private static final JsonNode DATA = ProbeData.load("stcs_moc");

    /** The documents whose area is the whole sky, of which C makes an empty Moc. */
    private static final List<String> WHOLE_SKY =
            Arrays.asList("allsky", "allsky-fillfactor", "union-allsky", "timeinterval-allsky");

    /** The Moc of a document's area, with MinOrder set to MaxOrder or not set. */
    private static Moc mocOf(String name, int order, boolean everyCell) throws IOException {
        Region region = (Region)
                StcsCorpusTest.reader(StcsCorpus.text(name), true, false, false).read();
        Moc moc = new Moc();
        moc.setMaxOrder(order);
        if (everyCell) {
            moc.setMinOrder(order);
        }
        moc.addRegion(Moc.AST__OR, region);
        return moc;
    }

    @Test
    void theMocsAreThoseOfC() throws IOException {
        int rows = 0;
        for (JsonNode row : DATA.get("CASES")) {
            String name = row.get(0).textValue();
            int order = row.get(1).intValue();
            String what = name + " at order " + order;
            Moc moc = mocOf(name, order, false);
            assertEquals(row.get(4).textValue(), moc.getMocString(false), what);
            assertEquals(row.get(2).intValue(), moc.getMinOrder(), what);
            assertEquals(row.get(3).intValue(), moc.getMocLength(), what);
            if (order == 8) {
                assertEquals(row.get(4).textValue(), mocOf(name, order, true).getMocString(false), what);
            }
            rows++;
        }
        assertEquals(3 * 25, rows);
    }

    @Test
    void whatIsNotAnAreaOfTheSkyIsRefusedAsInC() throws IOException {
        assertTrue(DATA.get("NO_MOC").size() > 0);
        for (JsonNode row : DATA.get("NO_MOC")) {
            String name = row.get(0).textValue();
            AstException e = assertThrows(AstException.class, () -> mocOf(name, 8, false), name);
            assertEquals(row.get(1).intValue(), e.getStatus(), name);
            assertEquals(row.get(2).textValue(), e.getMsgText(), name);
        }
    }

    static Stream<StcsCorpus.Row> cdsRows() {
        return StcsCorpus.rows().stream().filter(r -> r.mocOrder >= 0);
    }

    /** Every cell inside the Region is in its Moc, and none that does not overlap it. */
    @ParameterizedTest
    @MethodSource("cdsRows")
    void aMocLiesBetweenThoseOfTheCds(StcsCorpus.Row row) throws IOException {
        Moc moc = mocOf(row.name, row.mocOrder, true);
        if (WHOLE_SKY.contains(row.name)) {
            assertEquals(0, moc.getMocLength());
            return;
        }
        List<String> wrong = new ArrayList<>();
        Moc inside = cds(row, ".fullin.moc");
        inside.addRegion(Moc.AST__AND, negated(moc));
        if (inside.getMocLength() != 0) {
            wrong.add("missing " + inside.getMocString(false));
        }
        Moc extra = (Moc) moc.copy();
        extra.addRegion(Moc.AST__AND, negated(cds(row, ".moc")));
        if (extra.getMocLength() != 0) {
            wrong.add("outside " + extra.getMocString(false));
        }
        assertEquals(new ArrayList<>(), wrong);
        assertTrue(moc.getMocLength() > 0);
    }

    private static Moc cds(StcsCorpus.Row row, String suffix) {
        Moc moc = new Moc();
        moc.setMaxOrder(row.mocOrder);
        moc.addMocString(Moc.AST__OR, false, row.mocOrder, StcsCorpus.file(row.name, suffix));
        return moc;
    }

    private static Moc negated(Moc moc) {
        Moc result = (Moc) moc.copy();
        result.negate();
        return result;
    }
}
