package uk.ac.starlink.ast.testsupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.Test;

class NativeClassesTest {

    private static final String DUMP = " Begin FrameSet \t# Set of inter-related coordinate systems\n"
            + " IsA Object\n"
            + "    Frm1 = \t# Frame number 1\n"
            + "       Begin Plot3D \t# Provide facilities for 3D graphical output\n"
            + "          Ax1 = \n"
            + "             Begin StcsChan\n"
            + "             End StcsChan\n"
            + "       End Plot3D\n"
            + "    Map2 = \n"
            + "       Begin CmpMap\n"
            + "          MapA = \n"
            + "             Begin ZoomMap\n"
            + "             End ZoomMap\n"
            + "          MapB = \n"
            + "             Begin Plot3D\n"
            + "             End Plot3D\n"
            + "       End CmpMap\n"
            + " End FrameSet\n";

    @Test
    void listsTheBegunClassesInOrder() {
        assertEquals(
                Arrays.asList("FrameSet", "Plot3D", "StcsChan", "CmpMap", "ZoomMap", "Plot3D"),
                NativeClasses.begun(DUMP));
    }

    @Test
    void missingClassesAreSortedWithoutRepeats() {
        assertEquals(Arrays.asList("Plot3D", "StcsChan"), NativeClasses.missing(DUMP));
        assertEquals("needs Plot3D, StcsChan", NativeClasses.needs(DUMP));
    }

    @Test
    void aDumpOfLoadableClassesNeedsNothing() {
        String dump = " Begin CmpMap\n  MapA =\n   Begin UnitMap\n   End UnitMap\n End CmpMap\n";
        assertEquals(Collections.emptyList(), NativeClasses.missing(dump));
        assertNull(NativeClasses.needs(dump));
    }

    @Test
    void aFitsHeaderNeedsTheClassesOfItsBegastCards() {
        String header = "BEGAST_A= 'FrameSet'           / Set of inter-related coordinate systems\n"
                + "BEGAST_B= 'Frame   '           / Coordinate system description\n"
                + "BEGAST_C= 'Plot3D  '           / Provide facilities for 3D graphical output\n"
                + "BEGAST_D= 'StcsChan'\n"
                + "BEGAST_E= 'Plot3D  '\n"
                + "CTYPE1  = 'RA---TAN'\n";
        assertEquals("needs Plot3D, StcsChan", NativeClasses.needsInFitsHeader(header));
        assertNull(NativeClasses.needsInFitsHeader("BEGAST_A= 'ZoomMap '\nZOOM_A  =                  2.0\n"));
    }
}
