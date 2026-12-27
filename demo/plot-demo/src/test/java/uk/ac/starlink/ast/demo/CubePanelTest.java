package uk.ac.starlink.ast.demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Graphics2D;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.grf.Camera3D;

/** The 3-D tab and its panel, driven without a window. */
class CubePanelTest {

    private static List<Case3D> cases;

    @BeforeAll
    static void load() throws Exception {
        cases = Cases3D.load(Fixtures.locate());
    }

    private static CubeTab tab(String name) throws DrawException {
        CubeTab tab = new CubeTab(cases);
        tab.panel().setSize(400, 350);
        tab.cases().setSelectedValue(Cases3D.named(cases, name), false);
        return tab;
    }

    private static BufferedImage paint(CubePanel panel) {
        BufferedImage im = new BufferedImage(400, 350, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = im.createGraphics();
        panel.paint(g);
        g.dispose();
        return im;
    }

    private static void mouse(CubePanel panel, int id, int x, int y, int clicks) {
        panel.dispatchEvent(
                new MouseEvent(panel, id, 0L, InputEvent.BUTTON1_DOWN_MASK, x, y, clicks, false, MouseEvent.BUTTON1));
    }

    @Test
    void aDragTurnsTheCube() throws Exception {
        CubePanel panel = tab("cube").panel();
        Camera3D before = panel.camera();
        mouse(panel, MouseEvent.MOUSE_PRESSED, 100, 100, 1);
        mouse(panel, MouseEvent.MOUSE_DRAGGED, 106, 100, 0);
        mouse(panel, MouseEvent.MOUSE_DRAGGED, 110, 104, 0);
        assertEquals(before.getAzimuth() - 5.0, panel.camera().getAzimuth(), 1e-12);
        assertEquals(before.getElevation() + 2.0, panel.camera().getElevation(), 1e-12);
        panel.turn(0, 1000);
        assertEquals(89.0, panel.camera().getElevation());
        panel.turn(0, -1000);
        assertEquals(-89.0, panel.camera().getElevation());
        mouse(panel, MouseEvent.MOUSE_CLICKED, 110, 104, 2);
        assertEquals(before.getAzimuth(), panel.camera().getAzimuth());
        assertEquals(before.getElevation(), panel.camera().getElevation());
    }

    @Test
    void theWheelZooms() throws Exception {
        CubePanel panel = tab("cube").panel();
        panel.dispatchEvent(new MouseWheelEvent(
                panel, MouseEvent.MOUSE_WHEEL, 0L, 0, 9, 9, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 1, -3));
        assertEquals(Math.pow(1.1, 3), panel.camera().getZoom(), 1e-12);
        panel.zoom(3);
        assertEquals(1.0, panel.camera().getZoom(), 1e-12);
        panel.zoom(-1000);
        assertEquals(20.0, panel.camera().getZoom());
        panel.reset();
        assertEquals(1.0, panel.camera().getZoom());
    }

    @Test
    void thePictureAndTheStatusFollowTheView() throws Exception {
        CubeTab tab = tab("cube");
        assertTrue(Grid3DTest.ink(paint(tab.panel())) > 1000);
        assertTrue(
                tab.status().getText().matches("Azimuth 35\\.5, elevation 30\\.2, zoom 1\\.00; .* ms a frame"),
                tab.status().getText());
        tab.panel().turn(-10, 0);
        paint(tab.panel());
        assertTrue(tab.status().getText().startsWith("Azimuth 40.5,"), tab.status().getText());
        // Any number of turns reads as an angle from 0 to 360.
        tab.panel().turn(200, 0);
        paint(tab.panel());
        assertTrue(tab.status().getText().startsWith("Azimuth 300.5,"), tab.status().getText());
    }

    @Test
    void refusedAttributesLeaveTheLastPicture() throws Exception {
        CubeTab tab = tab("cube");
        tab.panel().turn(40, 10);
        Grid3D good = tab.panel().grid();
        Camera3D view = tab.panel().camera();
        tab.attributes().setText("NoSuch=1");
        tab.attributes().postActionEvent();
        assertTrue(tab.errors().getText().contains("nosuch"), tab.errors().getText());
        assertSame(good, tab.panel().grid());
        assertSame(view, tab.panel().camera());
        assertTrue(Grid3DTest.ink(paint(tab.panel())) > 1000);
        // Settings that are accepted show from the same viewpoint, and take the message away.
        tab.attributes().setText("Grid=1");
        tab.attributes().postActionEvent();
        assertEquals("", tab.errors().getText().trim());
        assertFalse(good == tab.panel().grid());
        assertSame(view, tab.panel().camera());
    }

    @Test
    void anotherCaseResetsTheViewAndTheAttributes() throws Exception {
        CubeTab tab = tab("cube");
        tab.panel().turn(40, 10);
        tab.perspective().doClick();
        assertFalse(tab.panel().camera().isPerspective());
        tab.attributes().setText("Grid=1");
        tab.cases().setSelectedValue(Cases3D.named(cases, "rootcorner5"), false);
        assertEquals("RootCorner=ULU", tab.attributes().getText());
        assertEquals(35.5, tab.panel().camera().getAzimuth(), 0.05);
        // The kind of projection is a setting of the tab.
        assertFalse(tab.panel().camera().isPerspective());
        tab.perspective().doClick();
        assertTrue(tab.panel().camera().isPerspective());
    }

    @Test
    void theTextSizeRedrawsWithTheSameView() throws Exception {
        CubeTab tab = tab("cube");
        tab.panel().turn(40, 10);
        Camera3D view = tab.panel().camera();
        int before = Grid3DTest.ink(paint(tab.panel()));
        tab.textSize().setValue(200);
        assertSame(view, tab.panel().camera());
        assertTrue(Grid3DTest.ink(paint(tab.panel())) > before);
    }
}
