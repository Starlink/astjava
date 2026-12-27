package uk.ac.starlink.ast.demo;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Graphics2D;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The STC-S tab, driven without a window. */
class StcsTabTest {

    private static final int WIDTH = 700;
    private static final int HEIGHT = 600;

    private static List<StcsCase> cases;

    @BeforeAll
    static void load() throws Exception {
        cases = StcsCases.load(Fixtures.locate());
    }

    private static StcsTab tab() {
        StcsTab tab = new StcsTab(cases, Runnable::run, Runnable::run);
        tab.panel().setSize(WIDTH, HEIGHT);
        return tab;
    }

    private static void choose(StcsTab tab, String name) throws DrawException {
        tab.documents().setSelectedValue(StcsCases.named(cases, name), false);
        paint(tab);
    }

    private static BufferedImage paint(StcsTab tab) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        tab.panel().paint(g);
        g.dispose();
        return image;
    }

    private static void wheel(SkyPanel panel, int x, int y, int turns) {
        panel.dispatchEvent(new MouseWheelEvent(
                panel, MouseEvent.MOUSE_WHEEL, 0L, 0, x, y, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 1, turns));
    }

    private static void mouse(SkyPanel panel, int id, int x, int y, int clicks) {
        panel.dispatchEvent(
                new MouseEvent(panel, id, 0L, InputEvent.BUTTON1_DOWN_MASK, x, y, clicks, false, MouseEvent.BUTTON1));
    }

    /** The point of the image at a place in the panel. */
    private static Point2D under(SkyPanel panel, int x, int y) throws Exception {
        Rectangle2D.Float gbox = Cases.graphicsBox(WIDTH, HEIGHT, SkyPlots.PLOT_BOX);
        return SkyPicture.toFrame(panel.view(), gbox).inverseTransform(new Point2D.Double(x, y), null);
    }

    @Test
    void theWheelZoomsAboutThePointer() throws Exception {
        StcsTab tab = tab();
        choose(tab, "ellipse");
        SkyPanel panel = tab.panel();
        Point2D before = under(panel, 300, 200);
        // Turning the wheel away from the user, which is negative, magnifies.
        wheel(panel, 300, 200, -5);
        assertEquals(Math.pow(1.1, 5), panel.view().zoom(), 1e-9);
        assertEquals(0.0, before.distance(under(panel, 300, 200)), 1e-3);
        wheel(panel, 400, 300, 5);
        assertSame(SkyView.WHOLE, panel.view());
        // Outside the frame the wheel does nothing.
        wheel(panel, 2, 2, -5);
        assertSame(SkyView.WHOLE, panel.view());
    }

    @Test
    void aDragMovesThePictureWithThePointer() throws Exception {
        StcsTab tab = tab();
        choose(tab, "ellipse");
        SkyPanel panel = tab.panel();
        wheel(panel, 350, 300, -20);
        Point2D held = under(panel, 340, 310);
        mouse(panel, MouseEvent.MOUSE_PRESSED, 340, 310, 1);
        mouse(panel, MouseEvent.MOUSE_DRAGGED, 350, 300, 0);
        mouse(panel, MouseEvent.MOUSE_DRAGGED, 370, 280, 0);
        mouse(panel, MouseEvent.MOUSE_RELEASED, 370, 280, 1);
        assertEquals(0.0, held.distance(under(panel, 370, 280)), 1e-3);
        mouse(panel, MouseEvent.MOUSE_CLICKED, 370, 280, 2);
        assertSame(SkyView.WHOLE, panel.view());
    }

    @Test
    void onlyAnotherDocumentResetsTheView() throws Exception {
        StcsTab tab = tab();
        choose(tab, "ellipse");
        wheel(tab.panel(), 350, 200, -10);
        double[] box = tab.panel().view().pbox();
        tab.order().setValue(10);
        assertEquals(10, tab.panel().layers().order());
        tab.minEqualsMax().doClick();
        tab.cds().doClick();
        tab.moc().doClick();
        tab.attributes().setText("Grid=1");
        tab.attributes().postActionEvent();
        paint(tab);
        assertArrayEquals(box, tab.panel().view().pbox(), 0.0);
        choose(tab, "polygon");
        assertSame(SkyView.WHOLE, tab.panel().view());
    }

    @Test
    void theCdsBoxSaysWhyItCannotBeUsed() throws Exception {
        StcsTab tab = tab();
        choose(tab, "ellipse");
        assertTrue(tab.cds().isEnabled());
        tab.order().setValue(9);
        assertFalse(tab.cds().isEnabled());
        assertTrue(tab.cds().getToolTipText().contains("order 8"), tab.cds().getToolTipText());
        tab.order().setValue(8);
        assertTrue(tab.cds().isEnabled());
        choose(tab, "circle-arcsec");
        assertFalse(tab.cds().isEnabled());
        assertTrue(tab.cds().getToolTipText().contains("no "), tab.cds().getToolTipText());
    }

    @Test
    void aResultNoLongerWantedIsDropped() throws Exception {
        Deque<Runnable> work = new ArrayDeque<>();
        Deque<Runnable> ui = new ArrayDeque<>();
        StcsTab tab = new StcsTab(cases, work::add, ui::add);
        tab.panel().setSize(WIDTH, HEIGHT);
        tab.documents().setSelectedValue(StcsCases.named(cases, "ellipse"), false);
        while (!work.isEmpty()) {
            work.remove().run();
        }
        assertEquals(1, ui.size());
        assertTrue(tab.status().getText().startsWith("Working on order 8"), tab.status().getText());
        // The result is made, and another document chosen before it is shown.
        tab.documents().setSelectedValue(StcsCases.named(cases, "polygon"), false);
        ui.remove().run();
        assertSame(null, tab.panel().picture());
        assertFalse(tab.copyMoc().isEnabled());
        // Another order is chosen before the work is begun.
        tab.order().setValue(9);
        while (!work.isEmpty()) {
            work.remove().run();
        }
        assertEquals(1, ui.size());
        ui.remove().run();
        assertEquals("polygon", tab.panel().picture().stcsCase().name());
        assertEquals(9, tab.panel().layers().order());
        assertTrue(tab.copyMoc().isEnabled());
        // The picture goes when another document is chosen, and stays when another order is.
        tab.order().setValue(8);
        assertEquals("polygon", tab.panel().picture().stcsCase().name());
        tab.documents().setSelectedValue(StcsCases.named(cases, "ellipse"), false);
        assertSame(null, tab.panel().picture());
    }

    @Test
    void aMocCanBeCopiedWhileItIsShown() throws Exception {
        StcsTab tab = tab();
        choose(tab, "polygon");
        assertTrue(tab.copyMoc().isEnabled() && tab.copyJson().isEnabled());
        assertEquals(tab.panel().layers().moc().getMocString(false), tab.mocText(false));
        assertTrue(tab.mocText(true).startsWith("{"), tab.mocText(true));
        tab.moc().doClick();
        assertFalse(tab.copyMoc().isEnabled() || tab.copyJson().isEnabled());
    }

    @Test
    void theTextAndItsWarningsAreShown() throws Exception {
        StcsTab tab = tab();
        choose(tab, "misspelt-keyword");
        String text = tab.text().getText();
        assertTrue(text.contains(StcsCases.named(cases, "misspelt-keyword").text().trim()), text);
        for (String warning : tab.panel().picture().document().warnings()) {
            assertTrue(text.contains(warning), text);
        }
    }

    @Test
    void anAttributeErrorIsShownAndTheCellsStay() throws Exception {
        StcsTab tab = tab();
        choose(tab, "polygon");
        tab.attributes().setText("nosuch=1");
        tab.attributes().postActionEvent();
        BufferedImage image = paint(tab);
        assertTrue(tab.errors().getText().contains("nosuch"), tab.errors().getText());
        assertTrue((image.getRGB(WIDTH / 2, HEIGHT / 2) & 0xffffff) != 0);
    }

    /** A task that is not wanted any more, and has not ended, does not hold up the next. */
    @Test
    void aSlowMocDoesNotHoldUpTheNextChoice() throws Exception {
        ExecutorService workers = StcsTab.workers();
        CountDownLatch slow = new CountDownLatch(1);
        CountDownLatch next = new CountDownLatch(1);
        try {
            workers.execute(() -> {
                try {
                    slow.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            workers.execute(next::countDown);
            assertTrue(next.await(10, TimeUnit.SECONDS));
        } finally {
            slow.countDown();
            workers.shutdown();
        }
    }

    @Test
    void whyThereIsNoPictureStaysOnTheScreen() {
        StcsCase broken = new StcsCase("broken", "Circle ICRS 1 2", -1, null, null);
        StcsTab tab = new StcsTab(Collections.singletonList(broken), Runnable::run, Runnable::run);
        tab.panel().setSize(WIDTH, HEIGHT);
        tab.documents().setSelectedIndex(0);
        String why = tab.errors().getText();
        assertTrue(why.contains("AST__BADIN"), why);
        paint(tab);
        assertEquals(why, tab.errors().getText());
    }

    @Test
    void everyDocumentIsPaintedWithEveryLayer() throws Exception {
        StcsTab tab = tab();
        choose(tab, "ellipse");
        tab.cds().doClick();
        for (StcsCase c : cases) {
            choose(tab, c.name());
            assertEquals("", tab.errors().getText().trim(), c.name());
            assertEquals(c.mocOrder() == 8, tab.status().getText().contains("CDS limits"), c.name());
            assertTrue(tab.status().getText().startsWith("Order 8: "), tab.status().getText());
        }
    }

    @Test
    void anUnchangedPictureIsNotDrawnAgain() throws Exception {
        StcsTab tab = tab();
        choose(tab, "polygon");
        SkyPicture.Drawing first = tab.panel().drawing();
        paint(tab);
        assertSame(first, tab.panel().drawing());
        tab.panel().setSize(WIDTH + 10, HEIGHT);
        paint(tab);
        assertNotSame(first, tab.panel().drawing());
    }
}
