package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The initial state of the attributes of a new Plot: a translation of C {@code
 * ast_tester/testplotattr.c}. An attribute that has not been assigned reports itself as unset, so
 * that {@code test} is false and the attribute is absent from a Native dump; ForceExterior was once
 * left out of the initialisation and appeared set, to zero, on every new Plot.
 *
 * <p>The C test registers the logging graphics module as a stand-in for a graphics library; none
 * is needed here, as nothing is drawn.
 */
class PlotAttrCTest {

    @Test
    void aNewPlotHasNoAttributeSet() {
        Frame frame = new Frame(2);
        frame.setDomain("PIXEL");
        Plot plot = new Plot(frame, new float[] {0f, 0f, 1f, 1f}, new double[] {0.5, 0.5, 100.5, 100.5});

        assertFalse(plot.test("ForceExterior"), "ForceExterior is reported as set on a new Plot");
        assertEquals(0, plot.getI("ForceExterior"), "ForceExterior does not default to 0");
        assertFalse(ChannelText.toCString(plot).contains("FrcExt"), "the dump of a new Plot records ForceExterior");

        // A value that is set survives, and clearing it restores the default.
        plot.setI("ForceExterior", 1);
        assertTrue(plot.test("ForceExterior") && plot.getI("ForceExterior") == 1, "ForceExterior=1 was not stored");
        plot.clear("ForceExterior");
        assertFalse(plot.test("ForceExterior"), "ForceExterior is still set after astClear");

        // The neighbouring attributes behave the same way.
        assertFalse(
                plot.test("TickAll") || plot.test("Border") || plot.test("Invisible") || plot.test("Clip"),
                "another Plot attribute is reported as set on a new Plot");
    }
}
