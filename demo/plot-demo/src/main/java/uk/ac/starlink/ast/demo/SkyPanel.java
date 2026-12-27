package uk.ac.starlink.ast.demo;

import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.Objects;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * A panel that shows a {@link SkyPicture}. The mouse's wheel zooms about the pointer, dragging moves
 * the picture, and a double click shows the whole of it. The view is kept until there is another
 * picture.
 */
public final class SkyPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private transient SkyPicture picture;
    private transient SkyPicture.Layers layers;
    private transient SkyView view = SkyView.WHOLE;
    private String attr = "";
    private transient Runnable listener = () -> {};

    private transient SkyPicture.Drawing drawing;
    private String message = "";
    private boolean stale = true;
    private int drawnWidth;
    private int drawnHeight;

    /** Creates an empty panel. */
    public SkyPanel() {
        setBackground(SkyPicture.BACKGROUND);
        setOpaque(true);
        MouseAdapter mouse = new Mouse();
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addMouseWheelListener(mouse);
    }

    /**
     * Sets what to run when the picture has been drawn afresh.
     *
     * @param l what to run
     */
    void onDrawn(Runnable l) {
        listener = l;
    }

    /**
     * Sets the picture, and shows the whole of it if it is another.
     *
     * @param newPicture the picture, or null for none
     * @param newLayers its shapes
     */
    public void show(SkyPicture newPicture, SkyPicture.Layers newLayers) {
        if (newPicture != picture) {
            view = SkyView.WHOLE;
        }
        picture = newPicture;
        layers = newLayers;
        changed();
    }

    /**
     * Sets the attributes of the grid.
     *
     * @param attributes the attributes, in {@code astSet} syntax
     */
    public void setAttributes(String attributes) {
        if (!Objects.equals(attr, attributes)) {
            attr = attributes;
            changed();
        }
    }

    private void setView(SkyView v) {
        if (v != view) {
            view = v;
            changed();
        }
    }

    private void changed() {
        stale = true;
        repaint();
    }

    /** Returns the picture, or null if there is none. */
    SkyPicture picture() {
        return picture;
    }

    /** Returns the shapes shown. */
    SkyPicture.Layers layers() {
        return layers;
    }

    /** Returns the part of the picture in view. */
    SkyView view() {
        return view;
    }

    /** Returns the picture as last painted, or null. */
    SkyPicture.Drawing drawing() {
        return drawing;
    }

    /** Returns why nothing is drawn, or what could not be, or an empty string. */
    String message() {
        return message;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            if (stale || getWidth() != drawnWidth || getHeight() != drawnHeight) {
                draw(g2);
            }
            if (drawing != null) {
                drawing.paint(g2);
            } else {
                g2.setColor(Color.LIGHT_GRAY);
                g2.drawString(message, 10, 20);
            }
        } finally {
            g2.dispose();
        }
    }

    private void draw(Graphics2D g2) {
        stale = false;
        drawnWidth = getWidth();
        drawnHeight = getHeight();
        drawing = null;
        message = "";
        if (picture != null) {
            try {
                drawing = picture.draw(layers, view, attr, drawnWidth, drawnHeight, g2.getFontRenderContext());
                message = drawing.errors();
            } catch (DrawException e) {
                message = e.getMessage();
            }
        }
        listener.run();
    }

    /** What the mouse does. */
    private final class Mouse extends MouseAdapter {

        private Point2D held;

        /** From the image's pixels to the panel, or null if there is no picture. */
        private AffineTransform toPanel() {
            return picture == null
                    ? null
                    : SkyPicture.toFrame(view, Cases.graphicsBox(getWidth(), getHeight(), SkyPlots.PLOT_BOX));
        }

        /** The point of the image under the pointer, or null if there is none. */
        private Point2D under(MouseEvent e) {
            AffineTransform t = toPanel();
            // A panel without a size has no point.
            if (t == null || t.getDeterminant() == 0.0) {
                return null;
            }
            double x = (e.getX() - t.getTranslateX()) / t.getScaleX();
            double y = (e.getY() - t.getTranslateY()) / t.getScaleY();
            return new Point2D.Double(x, y);
        }

        private boolean inFrame(MouseEvent e) {
            Rectangle2D.Float frame = Cases.graphicsBox(getWidth(), getHeight(), SkyPlots.PLOT_BOX);
            return frame.contains(e.getX(), e.getY());
        }

        @Override
        public void mouseWheelMoved(MouseWheelEvent e) {
            Point2D p = under(e);
            if (p != null && inFrame(e)) {
                setView(view.zoomed(-e.getPreciseWheelRotation(), p.getX(), p.getY()));
            }
        }

        @Override
        public void mousePressed(MouseEvent e) {
            held = SwingUtilities.isLeftMouseButton(e) && inFrame(e) ? under(e) : null;
        }

        @Override
        public void mouseDragged(MouseEvent e) {
            Point2D p = held == null ? null : under(e);
            if (p != null) {
                setView(view.panned(held.getX() - p.getX(), held.getY() - p.getY()));
            }
        }

        @Override
        public void mouseReleased(MouseEvent e) {
            held = null;
        }

        @Override
        public void mouseClicked(MouseEvent e) {
            if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 2) {
                setView(SkyView.WHOLE);
            }
        }
    }
}
