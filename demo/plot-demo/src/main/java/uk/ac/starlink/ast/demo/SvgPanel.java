package uk.ac.starlink.ast.demo;

import com.github.weisj.jsvg.SVGDocument;
import com.github.weisj.jsvg.parser.LoaderContext;
import com.github.weisj.jsvg.parser.SVGLoader;
import com.github.weisj.jsvg.view.FloatSize;
import com.github.weisj.jsvg.view.ViewBox;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import javax.swing.JPanel;

/** A panel that draws an SVG document with JSVG, scaled to fit with its aspect ratio kept. */
public final class SvgPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private transient SVGDocument document;
    private String message = "";

    /** Creates an empty panel. */
    public SvgPanel() {
        setBackground(Color.BLACK);
        setOpaque(true);
    }

    /**
     * Shows an SVG document.
     *
     * @param svg the document's text
     */
    public void setSvg(String svg) {
        SVGDocument loaded = new SVGLoader()
                .load(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)), null, LoaderContext.createDefault());
        if (loaded == null) {
            setMessage("The SVG could not be loaded.");
        } else {
            document = loaded;
            message = "";
            repaint();
        }
    }

    /**
     * Shows a message in place of any document.
     *
     * @param text what to say
     */
    public void setMessage(String text) {
        document = null;
        message = text;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            if (document != null) {
                FloatSize size = document.size();
                float scale = Math.min(getWidth() / size.width, getHeight() / size.height);
                float w = size.width * scale;
                float h = size.height * scale;
                document.render(this, g2, new ViewBox((getWidth() - w) / 2, (getHeight() - h) / 2, w, h));
            } else {
                g2.setColor(Color.LIGHT_GRAY);
                g2.drawString(message, 10, 20);
            }
        } finally {
            g2.dispose();
        }
    }
}
