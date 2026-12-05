package uk.ac.starlink.ast.demo;

import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.Objects;
import javax.swing.JPanel;
import uk.ac.starlink.ast.grf.DefaultGrf;

/**
 * A panel that draws a case through {@link DefaultGrf}. A new Plot is built for the panel's size
 * whenever the size, the case or the attributes change.
 */
public final class LivePanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private transient GridCase gridCase;
    private String attr = "";
    private transient DefaultGrf grf;
    private String error = "";
    private transient GridCase drawnCase;
    private String drawnAttr;
    private int drawnWidth = -1;
    private int drawnHeight = -1;

    /** Creates an empty panel. */
    public LivePanel() {
        setBackground(Color.BLACK);
        setOpaque(true);
    }

    /**
     * Sets what to draw.
     *
     * @param c the case, or null for none
     * @param attributes Plot attributes to apply, in {@code astSet} syntax
     */
    public void show(GridCase c, String attributes) {
        gridCase = c;
        attr = attributes;
        repaint();
    }

    /** Returns the error the last drawing gave, or an empty string. */
    public String error() {
        return error;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            if (gridCase == null) {
                return;
            }
            if (gridCase != drawnCase
                    || !Objects.equals(attr, drawnAttr)
                    || getWidth() != drawnWidth
                    || getHeight() != drawnHeight) {
                drawnCase = gridCase;
                drawnAttr = attr;
                drawnWidth = getWidth();
                drawnHeight = getHeight();
                try {
                    grf = Plots.drawLive(gridCase, attr, getWidth(), getHeight(), g2.getFontRenderContext());
                    error = "";
                } catch (DrawException e) {
                    grf = null;
                    error = e.getMessage();
                }
            }
            if (grf != null) {
                // DefaultGrf blanks the box under each text with the background it paints onto.
                g2.setBackground(getBackground());
                grf.paint(g2);
            } else {
                g2.setColor(Color.LIGHT_GRAY);
                g2.drawString(error, 10, 20);
            }
        } finally {
            g2.dispose();
        }
    }
}
