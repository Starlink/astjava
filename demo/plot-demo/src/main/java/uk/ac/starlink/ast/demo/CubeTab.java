package uk.ac.starlink.ast.demo;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;

/** The tab that shows the grid of a Plot3D, which the user can turn, beside C's picture of it. */
public final class CubeTab extends JPanel {

    private static final long serialVersionUID = 1L;

    private final JList<Case3D> list;
    private final CubePanel panel = new CubePanel();
    private final SvgPanel cPicture = new SvgPanel();
    private final JCheckBox perspective = new JCheckBox("Perspective", true);
    private final JButton resetView = new JButton("Reset view");

    /** The size of the text, in hundredths of the usual one. */
    private final JSlider textSize = new JSlider(50, 200, 100);

    private final JTextField attributes = new JTextField(30);
    private final JButton apply = new JButton("Apply");
    private final JButton resetAttributes = new JButton("Reset");
    private final JLabel status = new JLabel(" ");
    private final JLabel errors = new JLabel(" ");

    /** The attributes of the grid shown. */
    private String applied = "";

    /**
     * Creates the tab, with nothing chosen.
     *
     * @param cases the cases
     */
    public CubeTab(List<Case3D> cases) {
        super(new BorderLayout());
        list = new JList<>(cases.toArray(new Case3D[0]));
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        layOut();
        listen();
    }

    private void layOut() {
        textSize.setMajorTickSpacing(50);
        textSize.setPaintTicks(true);
        textSize.setPaintLabels(true);
        errors.setForeground(new Color(190, 0, 0));

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT));
        controls.add(perspective);
        controls.add(resetView);
        controls.add(new JLabel("Text size, %:"));
        controls.add(textSize);
        JPanel buttons = new JPanel(new GridLayout(1, 2, 4, 0));
        buttons.add(apply);
        buttons.add(resetAttributes);
        JPanel attrs = new JPanel(new BorderLayout(6, 0));
        attrs.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        attrs.add(new JLabel("Attributes:"), BorderLayout.WEST);
        attrs.add(attributes, BorderLayout.CENTER);
        attrs.add(buttons, BorderLayout.EAST);
        JPanel lines = new JPanel(new GridLayout(2, 1));
        lines.add(status);
        lines.add(errors);
        JPanel north = new JPanel(new BorderLayout());
        north.add(controls, BorderLayout.NORTH);
        north.add(attrs, BorderLayout.CENTER);
        north.add(lines, BorderLayout.SOUTH);

        JPanel pictures = new JPanel(new GridLayout(1, 2, 4, 0));
        pictures.add(titled("Java: DefaultGrf3D. Drag to turn, wheel to zoom, double click for the first view", panel));
        pictures.add(titled(
                "C: the case's own attributes from the first view. C's module draws text facing the screen", cPicture));

        add(north, BorderLayout.NORTH);
        add(new JScrollPane(list), BorderLayout.WEST);
        add(pictures, BorderLayout.CENTER);
    }

    private static JPanel titled(String title, JComponent picture) {
        JPanel p = new JPanel(new BorderLayout());
        p.add(new JLabel(title), BorderLayout.NORTH);
        p.add(picture, BorderLayout.CENTER);
        return p;
    }

    private void listen() {
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && list.getSelectedValue() != null) {
                cPicture.setSvg(list.getSelectedValue().cSvg());
                attributes.setText(list.getSelectedValue().attributes());
                draw(attributes.getText(), false);
            }
        });
        apply.addActionListener(e -> draw(attributes.getText(), true));
        attributes.addActionListener(e -> draw(attributes.getText(), true));
        resetAttributes.addActionListener(e -> {
            if (list.getSelectedValue() != null) {
                attributes.setText(list.getSelectedValue().attributes());
                draw(attributes.getText(), true);
            }
        });
        textSize.addChangeListener(e -> draw(applied, true));
        perspective.addActionListener(e -> panel.setPerspective(perspective.isSelected()));
        resetView.addActionListener(e -> panel.reset());
        panel.onPainted(() -> status.setText(panel.status()));
    }

    /** Draws the case chosen; if it cannot be drawn, the picture stays as it was and the reason is shown. */
    private void draw(String settings, boolean keepView) {
        Case3D chosen = list.getSelectedValue();
        if (chosen == null) {
            return;
        }
        try {
            panel.show(Grid3D.draw(chosen, settings, textSize.getValue() / 100.0), keepView);
            applied = settings;
            errors.setText(" ");
        } catch (DrawException e) {
            errors.setText(e.getMessage().replace('\n', ' '));
        }
    }

    JList<Case3D> cases() {
        return list;
    }

    CubePanel panel() {
        return panel;
    }

    JCheckBox perspective() {
        return perspective;
    }

    JSlider textSize() {
        return textSize;
    }

    JTextField attributes() {
        return attributes;
    }

    JLabel status() {
        return status;
    }

    JLabel errors() {
        return errors;
    }
}
