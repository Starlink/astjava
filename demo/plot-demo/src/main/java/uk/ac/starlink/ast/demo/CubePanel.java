package uk.ac.starlink.ast.demo;

import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.util.Locale;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import uk.ac.starlink.ast.grf.Camera3D;

/**
 * A panel that shows a {@link Grid3D}. Dragging turns it, the wheel zooms, and a double click goes
 * back to the first view.
 */
public final class CubePanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private static final double DEGREES_PER_PIXEL = 0.5;
    private static final double ZOOM_STEP = 1.1;

    private transient Grid3D grid;
    private transient Camera3D camera;
    private boolean perspective = true;

    /** How long the last painting took, in milliseconds. */
    private double took;

    private transient Runnable listener = () -> {};

    /** Creates an empty panel. */
    public CubePanel() {
        setBackground(Color.BLACK);
        setOpaque(true);
        Mouse mouse = new Mouse();
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addMouseWheelListener(mouse);
    }

    /**
     * Sets what to call after each painting.
     *
     * @param action what to call
     */
    public void onPainted(Runnable action) {
        listener = action;
    }

    /**
     * Shows a grid.
     *
     * @param newGrid the grid
     * @param keepView whether to look at it from where the last one is seen
     */
    public void show(Grid3D newGrid, boolean keepView) {
        grid = newGrid;
        if (keepView && camera != null) {
            repaint();
        } else {
            reset();
        }
    }

    private void look(Camera3D newCamera) {
        camera = newCamera;
        repaint();
    }

    /**
     * Turns the view as a drag of the pointer does.
     *
     * @param dx how far the pointer went to the right, in pixels
     * @param dy how far it went down
     */
    public void turn(double dx, double dy) {
        if (camera != null) {
            look(camera.withAzimuth(camera.getAzimuth() - DEGREES_PER_PIXEL * dx)
                    .withElevation(camera.getElevation() + DEGREES_PER_PIXEL * dy));
        }
    }

    /**
     * Zooms as the wheel does.
     *
     * @param notches how far the wheel was turned towards the user, which makes the picture smaller
     */
    public void zoom(double notches) {
        if (camera != null) {
            look(camera.withZoom(camera.getZoom() * Math.pow(ZOOM_STEP, -notches)));
        }
    }

    /** Goes back to the automatic viewpoint, in perspective or not as it is now. */
    public void reset() {
        if (grid != null) {
            look(grid.automatic().withPerspective(perspective));
        }
    }

    /**
     * Sets whether things further away look smaller.
     *
     * @param on true for a perspective view
     */
    public void setPerspective(boolean on) {
        perspective = on;
        if (camera != null) {
            look(camera.withPerspective(on));
        }
    }

    /** Returns where the grid is seen from and how long the last painting took, or a blank. */
    public String status() {
        if (camera == null) {
            return " ";
        }
        double azimuth = camera.getAzimuth() % 360.0;
        return String.format(
                Locale.ROOT,
                "Azimuth %.1f, elevation %.1f, zoom %.2f; %.1f ms a frame",
                azimuth < 0.0 ? azimuth + 360.0 : azimuth,
                camera.getElevation(),
                camera.getZoom(),
                took);
    }

    /** Returns the grid shown, or null. */
    Grid3D grid() {
        return grid;
    }

    /** Returns where it is seen from, or null. */
    Camera3D camera() {
        return camera;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        if (grid == null) {
            return;
        }
        long start = System.nanoTime();
        grid.paint((Graphics2D) g, getWidth(), getHeight(), camera);
        took = (System.nanoTime() - start) / 1e6;
        listener.run();
    }

    /** What the mouse does. */
    private final class Mouse extends MouseAdapter {

        private Point last;

        @Override
        public void mousePressed(MouseEvent e) {
            last = SwingUtilities.isLeftMouseButton(e) ? e.getPoint() : null;
        }

        @Override
        public void mouseDragged(MouseEvent e) {
            if (last != null) {
                turn(e.getX() - last.x, e.getY() - last.y);
                last = e.getPoint();
            }
        }

        @Override
        public void mouseReleased(MouseEvent e) {
            last = null;
        }

        @Override
        public void mouseClicked(MouseEvent e) {
            if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 2) {
                reset();
            }
        }

        @Override
        public void mouseWheelMoved(MouseWheelEvent e) {
            zoom(e.getPreciseWheelRotation());
        }
    }
}
