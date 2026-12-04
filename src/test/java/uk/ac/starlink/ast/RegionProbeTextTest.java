package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Collections;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

/** The comparisons of {@link RegionProbeText}. */
class RegionProbeTextTest {

    /** A probe of one case, {@code c}, whose text is {@code text}. */
    private static Map<String, String> probe(String text) {
        return Collections.singletonMap("c", text);
    }

    /** The sign of a NaN, which depends on the platform, is not compared. */
    @Test
    void nanMatchesWhateverItsSign() {
        RegionProbeText.check(probe("bounds 2 inf inf nan\n"), "c", "bounds 2 inf inf -nan\n");
        RegionProbeText.check(probe("-nan nan\n"), "c", "nan -nan\n");
        RegionProbeText.checkCloseText("bounds\t-nan 1\n", "bounds\tnan 1.0000001\n", 1.0e-6, "c");
        RegionProbeText.check(
                probe("!  astRead(Channel): Illegal double precision floating point value \"nan\" read for \"x3\".\n"),
                "c",
                "!  astRead(Channel): Illegal double precision floating point value \"-nan\" read for \"x3\".\n");
    }

    /** Everything else is compared as it is. */
    @Test
    void otherWordsMustMatch() {
        assertThrows(AssertionFailedError.class, () -> RegionProbeText.check(probe("a nan\n"), "c", "a 1\n"));
        assertThrows(AssertionFailedError.class, () -> RegionProbeText.check(probe("a inf\n"), "c", "a -inf\n"));
        assertThrows(AssertionFailedError.class, () -> RegionProbeText.check(probe("a nan\n"), "c", "a -nanx\n"));
        assertThrows(AssertionFailedError.class, () -> RegionProbeText.check(probe("a-nan\n"), "c", "anan\n"));
        assertThrows(AssertionFailedError.class, () -> RegionProbeText.check(probe("\"a-nan\"\n"), "c", "\"anan\"\n"));
        assertThrows(AssertionFailedError.class, () -> RegionProbeText.checkCloseText("a -nan\n", "a 0\n", 1.0, "c"));
    }
}
