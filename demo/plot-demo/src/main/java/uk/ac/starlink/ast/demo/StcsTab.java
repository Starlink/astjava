package uk.ac.starlink.ast.demo;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import uk.ac.starlink.ast.Moc;

/**
 * The tab that shows the region of an STC-S document and the cells of its Moc. The shapes are made by
 * one executor, as that may take seconds, and shown by another, which runs in the event thread.
 */
public final class StcsTab extends JPanel {

    private static final long serialVersionUID = 1L;

    private static final int MIN_ORDER = 3;
    private static final int MAX_ORDER = 12;

    private final JList<StcsCase> list;
    private final SkyPanel panel = new SkyPanel();
    private final JCheckBox moc = new JCheckBox("MOC, order:", true);
    private final JSlider order = new JSlider(MIN_ORDER, MAX_ORDER, 8);
    private final JCheckBox minEqualsMax = new JCheckBox("MinOrder = MaxOrder", true);
    private final JCheckBox cds = new JCheckBox("CDS bracket");
    private final JButton copyMoc = new JButton("Copy MOC");
    private final JButton copyJson = new JButton("Copy JSON");
    private final JTextField attributes = new JTextField(30);
    private final JTextArea text = new JTextArea();
    private final JLabel status = new JLabel(" ");
    private final JLabel errors = new JLabel(" ");

    private final transient Executor worker;
    private final transient Executor ui;

    /** The number of the last request; a result for another is no longer wanted. */
    private volatile int wanted;

    private boolean busy;

    /** Why the document chosen has no picture, or an empty string. */
    private String failure = "";

    /**
     * Creates the tab, with nothing chosen.
     *
     * @param cases the documents
     * @param worker runs what may take a while, such as {@link #workers} gives
     * @param ui runs what changes the tab, in the event thread
     */
    public StcsTab(List<StcsCase> cases, Executor worker, Executor ui) {
        super(new BorderLayout());
        this.worker = worker;
        this.ui = ui;
        list = new JList<>(cases.toArray(new StcsCase[0]));
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        layOut();
        listen();
        showStatus();
    }

    /**
     * Makes daemon threads to run what may take a while. There are several, so that what is chosen
     * while a large Moc is being made need not wait for it, and few, as such a Moc cannot be stopped.
     */
    static ExecutorService workers() {
        return Executors.newFixedThreadPool(3, r -> {
            Thread t = new Thread(r, "regions");
            t.setDaemon(true);
            return t;
        });
    }

    private void layOut() {
        order.setMajorTickSpacing(1);
        order.setPaintTicks(true);
        order.setPaintLabels(true);
        order.setSnapToTicks(true);
        minEqualsMax.setToolTipText("Test every cell in the region's box, and not only those on its boundary");
        errors.setForeground(new Color(190, 0, 0));

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT));
        controls.add(moc);
        controls.add(order);
        controls.add(minEqualsMax);
        controls.add(cds);
        controls.add(copyMoc);
        controls.add(copyJson);
        JPanel attrs = new JPanel(new BorderLayout(6, 0));
        attrs.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        attrs.add(new JLabel("Attributes:"), BorderLayout.WEST);
        attrs.add(attributes, BorderLayout.CENTER);
        JPanel lines = new JPanel(new GridLayout(2, 1));
        lines.add(status);
        lines.add(errors);
        JPanel north = new JPanel(new BorderLayout());
        north.add(controls, BorderLayout.NORTH);
        north.add(attrs, BorderLayout.CENTER);
        north.add(lines, BorderLayout.SOUTH);

        text.setEditable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane document = new JScrollPane(text);
        document.setPreferredSize(new Dimension(320, 200));

        add(north, BorderLayout.NORTH);
        add(new JScrollPane(list), BorderLayout.WEST);
        add(panel, BorderLayout.CENTER);
        add(document, BorderLayout.EAST);
    }

    private void listen() {
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                request();
            }
        });
        order.addChangeListener(e -> {
            if (!order.getValueIsAdjusting()) {
                request();
            }
        });
        moc.addActionListener(e -> request());
        minEqualsMax.addActionListener(e -> request());
        cds.addActionListener(e -> request());
        attributes.addActionListener(e -> panel.setAttributes(attributes.getText()));
        copyMoc.addActionListener(e -> copy(false));
        copyJson.addActionListener(e -> copy(true));
        panel.onDrawn(this::showStatus);
    }

    /** Asks for the shapes that the controls describe. */
    private void request() {
        StcsCase chosen = list.getSelectedValue();
        if (chosen == null) {
            return;
        }
        int number = ++wanted;
        busy = true;
        failure = "";
        SkyPicture shown = panel.picture();
        SkyPicture same = shown != null && shown.stcsCase() == chosen ? shown : null;
        if (same == null) {
            text.setText(chosen.text().trim());
            panel.show(null, null);
        }
        SkyPicture.Settings settings =
                new SkyPicture.Settings(moc.isSelected(), order.getValue(), minEqualsMax.isSelected(), cds.isSelected());
        showStatus();
        worker.execute(() -> {
            if (number != wanted) {
                return;
            }
            SkyPicture picture = same;
            SkyPicture.Layers layers = null;
            String refusal = "";
            try {
                if (picture == null) {
                    picture = new SkyPicture(chosen, SkyDocument.read(chosen.text()));
                }
                layers = picture.layers(settings);
            } catch (DrawException e) {
                refusal = e.getMessage();
            } catch (RuntimeException e) {
                // Nobody else sees what a task of an executor throws.
                refusal = e.toString();
            }
            SkyPicture made = layers == null ? null : picture;
            SkyPicture.Layers shapes = layers;
            String why = refusal;
            ui.execute(() -> {
                if (number == wanted) {
                    accept(made, shapes, why);
                }
            });
        });
    }

    private void accept(SkyPicture made, SkyPicture.Layers shapes, String why) {
        busy = false;
        failure = why;
        panel.show(made, shapes);
        if (made != null) {
            StringBuilder all = new StringBuilder(made.stcsCase().text().trim());
            for (String warning : made.document().warnings()) {
                all.append("\n\nWarning: ").append(warning);
            }
            text.setText(all.toString());
            text.setCaretPosition(0);
        }
        showStatus();
    }

    /** Shows what is drawn, and which controls can be used. */
    private void showStatus() {
        boolean canCopy = !busy && panel.layers() != null && panel.layers().moc() != null;
        copyMoc.setEnabled(canCopy);
        copyJson.setEnabled(canCopy);

        StcsCase chosen = list.getSelectedValue();
        int cdsOrder = chosen == null ? -1 : chosen.mocOrder();
        cds.setEnabled(cdsOrder == order.getValue());
        if (cds.isEnabled()) {
            cds.setToolTipText("Fill the cells the CDS's programs find inside the region, and outline those it touches");
        } else if (cdsOrder < 0) {
            cds.setToolTipText("There are no cells from the CDS's programs for this document");
        } else {
            cds.setToolTipText("The cells from the CDS's programs are at order " + cdsOrder + " only");
        }

        SkyPicture.Drawing drawing = panel.drawing();
        if (busy) {
            // Four times the cells for each order: a large region takes a minute at order 12.
            boolean slow = moc.isSelected() && minEqualsMax.isSelected() && order.getValue() > 10;
            status.setText("Working on order " + order.getValue()
                    + (slow ? "; testing every cell may take a minute, without MinOrder = MaxOrder a second" : "")
                    + "...");
        } else {
            status.setText(drawing == null ? " " : drawing.status());
        }
        String message = failure.isEmpty() ? panel.message() : failure;
        errors.setText(message.isEmpty() ? " " : message.replace('\n', ' '));
    }

    /** The Moc shown, as a string or JSON MOC. */
    String mocText(boolean json) {
        Moc shown = panel.layers().moc();
        return shown.getMocString(json);
    }

    private void copy(boolean json) {
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(mocText(json)), null);
    }

    JList<StcsCase> documents() {
        return list;
    }

    SkyPanel panel() {
        return panel;
    }

    JCheckBox moc() {
        return moc;
    }

    JSlider order() {
        return order;
    }

    JCheckBox minEqualsMax() {
        return minEqualsMax;
    }

    JCheckBox cds() {
        return cds;
    }

    JButton copyMoc() {
        return copyMoc;
    }

    JButton copyJson() {
        return copyJson;
    }

    JTextField attributes() {
        return attributes;
    }

    JTextArea text() {
        return text;
    }

    JLabel status() {
        return status;
    }

    JLabel errors() {
        return errors;
    }
}
