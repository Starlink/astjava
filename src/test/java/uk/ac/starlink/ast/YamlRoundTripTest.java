package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.Deferred;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * Every native fixture written through a YamlChan in the NATIVE encoding and read back through
 * another gives an Object with the same Native dump, as C's {@code testchanroundtrip.c} and Rust's
 * {@code every_native_fixture_round_trips} check. The dumps are compared exactly.
 */
class YamlRoundTripTest {

    /** The number of {@code .map}, {@code .simp} and {@code .ast} files of the C library's fixtures. */
    private static final int FIXTURES = 1072;

    /** What a YamlChan reads back from what another with the Full {@code full} writes for {@code obj}. */
    private static AstObject throughYaml(AstObject obj, int full) throws IOException {
        YamlChan reader = new MemoryYamlChan(YamlNativeOracleTest.writeNative(obj, full));
        reader.setYamlEncoding("NATIVE");
        FixtureIntraTransformers.register(reader);
        AstObject back = reader.read();
        assertEquals(Collections.emptyList(), reader.warningTexts());
        return back;
    }

    private static void assertEveryFixtureRoundTrips(int full) throws IOException {
        List<String> fixtures = SerialisationCorpusTest.fixtures(Fixtures.root(), true, "map", "simp", "ast");
        Map<String, String> unreadable = Deferred.load("serialisation");
        List<String> problems = new ArrayList<>();
        int compared = 0;
        for (String fixture : fixtures) {
            if (unreadable.containsKey(fixture)) {
                continue;
            }
            AstObject obj = ChannelText.read(Fixtures.read(fixture));
            String want = ChannelText.dump(obj);
            try {
                if (!want.equals(ChannelText.dump(throughYaml(obj, full)))) {
                    problems.add(fixture + " differs");
                }
            } catch (AstException e) {
                problems.add(fixture + ": " + e.getMessage());
            }
            compared++;
        }
        assertEquals(Collections.emptyList(), problems);
        assertEquals(FIXTURES, fixtures.size());
        assertEquals(FIXTURES - unreadable.size(), compared);
    }

    @Test
    void everyFixtureRoundTrips() throws IOException {
        assertEveryFixtureRoundTrips(0);
    }

    @Test
    void everyFixtureRoundTripsWithoutDefaults() throws IOException {
        assertEveryFixtureRoundTrips(-1);
    }

    @Test
    void everyFixtureRoundTripsWithDefaults() throws IOException {
        assertEveryFixtureRoundTrips(1);
    }
}
