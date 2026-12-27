package uk.ac.starlink.ast.demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The list of STC-S documents, and what each reads to. */
class StcsCasesTest {

    private static final List<String> LISTED = Arrays.asList(
            "misspelt-keyword",
            "stcs-ex1",
            "compound-with-time",
            "compound-union",
            "two-axis-box",
            "position-interval",
            "position-interval-fillfactor",
            "allsky",
            "allsky-fillfactor",
            "union-allsky",
            "circle-arcsec",
            "timeinterval-allsky",
            "adass2010-figure1",
            "adass2010-figure1-nobox",
            "ellipse",
            "polygon",
            "position",
            "not",
            "nested-intersection-difference",
            "velocity-interval",
            "circle-error-range",
            "circle-position-error",
            "teb-timescale",
            "intersection-not",
            "difference");

    private static Path fixtures;
    private static List<StcsCase> cases;

    @BeforeAll
    static void load() throws IOException {
        fixtures = Fixtures.locate();
        cases = StcsCases.load(fixtures);
    }

    @Test
    void theDocumentsOnTheSkyAreListedInTheCorpusesOrder() {
        assertEquals(LISTED, cases.stream().map(StcsCase::name).collect(Collectors.toList()));
        assertEquals(
                20,
                cases.stream()
                        .filter(c -> c.mocOrder() == 8 && c.cdsOverlap() != null && c.cdsFullin() != null)
                        .count());
    }

    @Test
    void aDocumentWithoutAKnownPlaceOnTheSkyIsNotRead() throws Exception {
        for (String name : new String[] {"geo-c", "time-spectral"}) {
            assertNull(SkyDocument.read(Fixtures.read(fixtures, "stcs/" + name + ".stcs")), name);
        }
    }

    @Test
    void theSkyIsPickedOutOfACompoundRegion() throws Exception {
        SkyDocument doc = SkyDocument.read(StcsCases.named(cases, "compound-with-time").text());
        assertNotNull(doc);
        assertEquals(2, doc.region().getNaxes());
    }

    @Test
    void theWarningsAreKept() throws Exception {
        assertEquals(
                4, SkyDocument.read(StcsCases.named(cases, "misspelt-keyword").text()).warnings().size());
    }
}
