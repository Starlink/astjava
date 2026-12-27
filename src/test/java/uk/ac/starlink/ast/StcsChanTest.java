package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The attributes of a {@link StcsChan} (module {@code attributes} of Rust's {@code test_stcschan.rs}). */
class StcsChanTest {

    @Test
    void theDefaultsAreCs() {
        StcsChan chan = new StcsChan();
        assertTrue(chan.getStcsArea());
        assertFalse(chan.getStcsCoords());
        assertFalse(chan.getStcsProps());
        assertEquals(70, chan.getStcsLength());
        assertEquals("0", chan.getC("Indent"));
        for (String name : new String[] {"StcsArea", "StcsCoords", "StcsProps", "StcsLength", "Indent"}) {
            assertFalse(chan.test(name), name);
        }
    }

    @Test
    void eachAttributeIsSetTestedAndCleared() {
        StcsChan chan = new StcsChan();
        chan.setStcsArea(false);
        chan.setStcsCoords(true);
        chan.setStcsProps(true);
        chan.setStcsLength(40);
        assertFalse(chan.getStcsArea());
        assertTrue(chan.getStcsCoords());
        assertTrue(chan.getStcsProps());
        assertEquals(40, chan.getStcsLength());
        String[][] defaults = {{"StcsArea", "1"}, {"StcsCoords", "0"}, {"StcsProps", "0"}, {"StcsLength", "70"}};
        for (String[] d : defaults) {
            assertTrue(chan.test(d[0]), d[0]);
            chan.clear(d[0]);
            assertFalse(chan.test(d[0]), d[0]);
            assertEquals(d[1], chan.getC(d[0]), d[0]);
        }
        chan.set("StcsArea=0,StcsCoords=5,StcsProps=1,StcsLength=12,Indent=2");
        assertEquals(
                "0 1 1 12 2",
                String.join(
                        " ",
                        chan.getC("StcsArea"),
                        chan.getC("StcsCoords"),
                        chan.getC("StcsProps"),
                        chan.getC("StcsLength"),
                        chan.getC("Indent")));
    }

    @Test
    void aNegativeLengthIsStoredAsZero() {
        StcsChan chan = new StcsChan();
        chan.setStcsLength(-5);
        assertEquals(0, chan.getStcsLength());
        assertTrue(chan.test("StcsLength"));
    }
}
