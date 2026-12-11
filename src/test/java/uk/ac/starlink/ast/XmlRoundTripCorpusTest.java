package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.Deferred;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * The XmlChan counterpart of {@link SerialisationCorpusTest} (Rust {@code
 * xml_round_trip_simplify_fixtures}, {@code xml_round_trip_frameset_fixtures} and {@code
 * xml_round_trip_serialisation_fixtures}): each native fixture that round-trips through a Channel
 * is read through a Channel, written through an XmlChan in each of the seven settings of {@link
 * #VARIANTS}, read back through a default XmlChan with the IntraMap functions of the fixtures
 * registered, and dumped through a Channel; the dump must equal the fixture after its leading
 * comments, numbers within 4 units in the last place.
 *
 * <p>The fixtures {@code deferred/serialisation.txt} lists do not read through a Channel, so they
 * have no Object to write and are not swept. A fixture that cannot round-trip through an XmlChan is
 * listed, with the reason, in {@code deferred/xml-round-trip.txt}, and {@link
 * #theDeferredFixturesStillFail} checks that it still fails.
 */
class XmlRoundTripCorpusTest {

    /** The largest distance in units in the last place between two numbers written differently. */
    private static final long NUMERIC_TOLERANCE_ULPS = 4;

    private static final String DEFERRED = "xml-round-trip";

    /** A name and the attribute settings of an XmlChan that writes. */
    private static final class Variant {
        final String name;
        final String settings;

        Variant(String name, String settings) {
            this.name = name;
            this.settings = settings;
        }
    }

    /** The settings Rust's {@code XML_VARIANTS} writes each fixture through. */
    private static final List<Variant> VARIANTS = Arrays.asList(
            new Variant("default", ""),
            new Variant("quoted", "XmlFormat=QUOTED"),
            new Variant("indent-comment", "Indent=1,Comment=1"),
            new Variant("prefix", "XmlPrefix=ast"),
            new Variant("full1", "Full=1"),
            new Variant("full-1", "Full=-1"),
            new Variant("len60", "XmlLength=60"));

    /**
     * Reads the fixture at {@code relpath}, writes it through an XmlChan set up by {@code variant},
     * reads it back and dumps it; gives what differs from the fixture, or null if nothing does.
     */
    private static String failure(String relpath, Variant variant) {
        String text = Fixtures.read(relpath);
        String output;
        try {
            AstObject obj = ChannelText.read(text);
            String xml = XmlChanWriteTest.writeXml(obj, c -> {
                if (!variant.settings.isEmpty()) {
                    c.set(variant.settings);
                }
            });
            XmlChan reader = XmlChanReadTest.reading(xml);
            FixtureIntraTransformers.register(reader);
            AstObject back = reader.read();
            if (back == null) {
                return "[" + variant.name + "] read back: no Object";
            }
            output = ChannelText.dump(back);
        } catch (AstException e) {
            return "[" + variant.name + "] " + e.getMessage();
        } catch (IOException e) {
            return "[" + variant.name + "] " + e;
        }
        String want = SerialisationCorpusTest.stripLeadingComments(text);
        String got = SerialisationCorpusTest.stripLeadingComments(output);
        if (CValues.nativeStringsEquivalent(got, want, NUMERIC_TOLERANCE_ULPS)) {
            return null;
        }
        List<String> g = CValues.lines(got);
        List<String> w = CValues.lines(want);
        for (int i = 0; i < Math.min(g.size(), w.size()); i++) {
            if (!CValues.nativeStringsEquivalent(g.get(i), w.get(i), NUMERIC_TOLERANCE_ULPS)) {
                return "[" + variant.name + "] line " + (i + 1) + " differs:\n  got:  \"" + g.get(i) + "\"\n  want: \""
                        + w.get(i) + "\"";
            }
        }
        return "[" + variant.name + "] line count differs: got " + g.size() + ", want " + w.size();
    }

    /** The first failure of {@code relpath} in any variant, or null. */
    private static String anyFailure(String relpath) {
        for (Variant v : VARIANTS) {
            String f = failure(relpath, v);
            if (f != null) {
                return f;
            }
        }
        return null;
    }

    /**
     * One sweep: each fixture a Channel reads round-trips through an XmlChan in every variant or is
     * deferred, and the sweep holds {@code nfixtures} fixtures. Gives what is wrong.
     */
    private static List<String> sweep(List<String> relpaths, int nfixtures) {
        Map<String, String> channelDeferred = Deferred.load("serialisation");
        Map<String, String> deferred = Deferred.load(DEFERRED);
        List<String> problems = new ArrayList<>();
        for (String relpath : relpaths) {
            if (channelDeferred.containsKey(relpath) || deferred.containsKey(relpath)) {
                continue;
            }
            for (Variant v : VARIANTS) {
                String f = failure(relpath, v);
                if (f != null) {
                    problems.add(relpath + " " + f);
                }
            }
        }
        if (relpaths.size() != nfixtures) {
            problems.add("the sweep read " + relpaths.size() + " fixtures, not " + nfixtures);
        }
        return problems;
    }

    @Test
    void xmlRoundTripSimplifyFixtures() {
        List<String> problems =
                sweep(SerialisationCorpusTest.simplifyFixtures(), SerialisationCorpusTest.SIMPLIFY_FIXTURES);
        assertTrue(problems.isEmpty(), "simplify_fixtures:\n" + String.join("\n", problems));
    }

    @Test
    void xmlRoundTripFramesetFixtures() {
        List<String> problems =
                sweep(SerialisationCorpusTest.framesetFixtures(), SerialisationCorpusTest.FRAMESET_FIXTURES);
        assertTrue(problems.isEmpty(), "frameset_fixtures:\n" + String.join("\n", problems));
    }

    @Test
    void xmlRoundTripSerialisationFixtures() {
        List<String> problems =
                sweep(SerialisationCorpusTest.serialisationFixtures(), SerialisationCorpusTest.SERIALISATION_FIXTURES);
        assertTrue(problems.isEmpty(), "serialisation + programs:\n" + String.join("\n", problems));
    }

    /** Every fixture on the deferred list is in a sweep, is not deferred for Channels, and still fails. */
    @Test
    void theDeferredFixturesStillFail() {
        List<String> all = new ArrayList<>(SerialisationCorpusTest.simplifyFixtures());
        all.addAll(SerialisationCorpusTest.framesetFixtures());
        all.addAll(SerialisationCorpusTest.serialisationFixtures());
        Map<String, String> channelDeferred = Deferred.load("serialisation");
        for (String key : Deferred.load(DEFERRED).keySet()) {
            assertTrue(all.contains(key), DEFERRED + ".txt names " + key + ", which no sweep reads");
            assertFalse(channelDeferred.containsKey(key), key + " is deferred for Channels as well");
            assertNotNull(anyFailure(key), key + " is deferred but round-trips; remove it from " + DEFERRED);
        }
    }
}
