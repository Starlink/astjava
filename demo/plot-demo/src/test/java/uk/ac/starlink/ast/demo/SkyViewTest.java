package uk.ac.starlink.ast.demo;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The part of the picture in view. */
class SkyViewTest {

    /** Where a point of the image is in the view, as fractions of its width and height. */
    private static double[] place(SkyView v, double x, double y) {
        double[] b = v.pbox();
        return new double[] {(x - b[0]) / (b[2] - b[0]), (y - b[1]) / (b[3] - b[1])};
    }

    @Test
    void theWholePictureIsInViewAtFirst() {
        assertArrayEquals(new double[] {0.5, 0.5, 1000.5, 1000.5}, SkyView.WHOLE.pbox(), 0.0);
        assertEquals(1.0, SkyView.WHOLE.zoom(), 0.0);
    }

    @Test
    void aZoomKeepsThePointItIsAbout() {
        SkyView v = SkyView.WHOLE.zoomed(12, 300, 700);
        assertEquals(Math.pow(1.1, 12), v.zoom(), 1e-12);
        assertArrayEquals(place(SkyView.WHOLE, 300, 700), place(v, 300, 700), 1e-12);
        SkyView w = v.zoomed(7, 350, 690);
        assertArrayEquals(place(v, 350, 690), place(w, 350, 690), 1e-12);
    }

    @Test
    void theZoomStopsAtOneAndFifty() {
        SkyView v = SkyView.WHOLE.zoomed(1000, 500, 500);
        assertEquals(50.0, v.zoom(), 0.0);
        assertSame(SkyView.WHOLE, v.zoomed(-1000, 510, 505));
        SkyView back = SkyView.WHOLE.zoomed(3, 200, 200).zoomed(-3, 400, 100);
        assertSame(SkyView.WHOLE, back);
        assertSame(SkyView.WHOLE, SkyView.WHOLE.zoomed(-1, 200, 200));
    }

    @Test
    void zoomingOutStaysInThePicture() {
        SkyView v = SkyView.WHOLE.zoomed(20, 1, 1).zoomed(-10, 100, 100);
        double[] b = v.pbox();
        assertTrue(b[0] >= 0.5 && b[1] >= 0.5 && b[2] <= 1000.5 && b[3] <= 1000.5);
        assertEquals(1000 / v.zoom(), b[2] - b[0], 1e-9);
    }

    @Test
    void aPanStopsAtTheEdges() {
        SkyView v = SkyView.WHOLE.zoomed(10, 500, 500);
        double[] b = v.pbox();
        double[] p = v.panned(5, -7).pbox();
        assertArrayEquals(new double[] {b[0] + 5, b[1] - 7, b[2] + 5, b[3] - 7}, p, 1e-9);
        p = v.panned(1e6, -1e6).pbox();
        assertEquals(1000.5, p[2], 1e-9);
        assertEquals(0.5, p[1], 1e-9);
        assertSame(SkyView.WHOLE, SkyView.WHOLE.panned(50, 50));
    }
}
