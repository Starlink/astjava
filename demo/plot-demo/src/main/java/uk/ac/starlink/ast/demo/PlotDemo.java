package uk.ac.starlink.ast.demo;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.GridLayout;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import uk.ac.starlink.ast.AstException;

/**
 * A checking tool for the Plot: for a grid test case of the C library, Java's drawing through
 * {@code DefaultGrf}, the SVG {@code SvgGrf} writes, and C's reference SVG, side by side; and, in
 * another tab, the region of an STC-S document with the cells of its Moc.
 */
public final class PlotDemo {

    private final Path fixtures;
    private final JList<GridCase> list;
    private final JTextField attrField = new JTextField();
    private final JLabel status = new JLabel(" ");
    private final JCheckBox committedBox = new JCheckBox("C's committed reference (colour 1 red)");
    private final JLabel cTitle = new JLabel();
    private final LivePanel live = new LivePanel();
    private final SvgPanel javaSvg = new SvgPanel();
    private final SvgPanel cSvg = new SvgPanel();
    private String applied = "";

    private final StcsTab stcs;

    private PlotDemo(Path fixtures, List<GridCase> cases, List<StcsCase> documents) {
        this.fixtures = fixtures;
        stcs = new StcsTab(documents, StcsTab.workers(), SwingUtilities::invokeLater);
        list = new JList<>(cases.toArray(new GridCase[0]));
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    }

    /**
     * Starts the tool, or carries out a command: {@code moc <document> <order>} prints the Moc of an
     * STC-S document's region. The fixtures directory is found as {@link Fixtures#locate} does.
     *
     * @param args the command, or nothing to open the window
     */
    public static void main(String[] args) {
        if (args.length > 0) {
            System.exit(command(args, System.out, System.err));
        }
        try {
            Path fixtures = Fixtures.locate();
            List<GridCase> cases = Cases.load(fixtures);
            List<StcsCase> documents = StcsCases.load(fixtures);
            SwingUtilities.invokeLater(() -> new PlotDemo(fixtures, cases, documents).open());
        } catch (IOException e) {
            JOptionPane.showMessageDialog(null, e.getMessage(), "Plot checking tool", JOptionPane.ERROR_MESSAGE);
        }
    }

    /**
     * Carries out a command.
     *
     * @param args the command and its arguments
     * @param out where to print what it gives
     * @param err where to print what is wrong
     * @return 0 if it was done, and otherwise 1
     */
    static int command(String[] args, PrintStream out, PrintStream err) {
        if (args.length != 3 || !"moc".equals(args[0])) {
            err.println("The one command is: moc <document> <order>");
            return 1;
        }
        try {
            StcsCase c = StcsCases.named(StcsCases.load(Fixtures.locate()), args[1]);
            int order = Integer.parseInt(args[2]);
            out.println(MocCells.build(SkyDocument.read(c.text()).region(), order, true)
                    .getMocString(false));
            return 0;
        } catch (NumberFormatException e) {
            err.println("The order " + args[2] + " is not a whole number");
        } catch (AstException | DrawException | IOException e) {
            err.println(e.getMessage());
        }
        return 1;
    }

    private void open() {
        JFrame frame = new JFrame("Plot checking tool");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        JButton apply = new JButton("Apply");
        JButton reset = new JButton("Reset");
        JPanel top = new JPanel(new BorderLayout(6, 0));
        top.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        top.add(new JLabel("Attributes:"), BorderLayout.WEST);
        top.add(attrField, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new GridLayout(1, 2, 4, 0));
        buttons.add(apply);
        buttons.add(reset);
        top.add(buttons, BorderLayout.EAST);
        JPanel north = new JPanel(new BorderLayout());
        north.add(top, BorderLayout.NORTH);
        north.add(status, BorderLayout.SOUTH);

        JPanel panels = new JPanel(new GridLayout(1, 3, 4, 0));
        panels.add(titled("Java: DefaultGrf, live (every primitive in Colour=1, white; DefaultGrf alone draws black)", new JLabel(), live));
        panels.add(titled("Java: SvgGrf (equal aspect: PGPLOT's centred square, circles stay round)", new JLabel(), javaSvg));
        panels.add(titled("C reference (720 by 540 page, x and y scaled separately, so circles are ellipses)", committedBox, cSvg, cTitle));

        JPanel grids = new JPanel(new BorderLayout());
        grids.add(north, BorderLayout.NORTH);
        grids.add(new JScrollPane(list), BorderLayout.WEST);
        grids.add(panels, BorderLayout.CENTER);
        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Grids", grids);
        tabs.addTab("STC-S and MOC", stcs);
        frame.add(tabs, BorderLayout.CENTER);

        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                resetAttributes();
            }
        });
        apply.addActionListener(e -> redraw(attrField.getText()));
        attrField.addActionListener(e -> redraw(attrField.getText()));
        reset.addActionListener(e -> resetAttributes());
        committedBox.addActionListener(e -> showC());

        frame.setSize(1500, 700);
        frame.setLocationByPlatform(true);
        list.setSelectedIndex(0);
        stcs.documents().setSelectedIndex(0);
        frame.setVisible(true);
    }

    private static JPanel titled(String title, Component control, Component panel) {
        return titled(title, control, panel, null);
    }

    private static JPanel titled(String title, Component control, Component panel, JLabel note) {
        JPanel head = new JPanel(new BorderLayout());
        head.add(new JLabel(title), BorderLayout.NORTH);
        head.add(control, BorderLayout.CENTER);
        if (note != null) {
            head.add(note, BorderLayout.SOUTH);
        }
        JPanel p = new JPanel(new BorderLayout());
        p.add(head, BorderLayout.NORTH);
        p.add(panel, BorderLayout.CENTER);
        return p;
    }

    private GridCase selected() {
        return list.getSelectedValue();
    }

    private void resetAttributes() {
        GridCase c = selected();
        if (c != null) {
            attrField.setText(c.attr());
            redraw(c.attr());
        }
    }

    private void redraw(String attr) {
        GridCase c = selected();
        if (c == null) {
            return;
        }
        applied = attr;
        live.show(c, attr);
        String message = "";
        try {
            javaSvg.setSvg(Plots.drawSvg(c, attr));
        } catch (DrawException e) {
            javaSvg.setMessage(e.getMessage());
            message = e.getMessage();
        }
        showC();
        status.setText(message.isEmpty() ? " " : message);
    }

    private void showC() {
        GridCase c = selected();
        if (c == null) {
            return;
        }
        String which = committedBox.isSelected()
                ? "as committed (colour 1 red)"
                : "recoloured to PGPLOT colour 1 (white)";
        cTitle.setText(applied.equals(c.attr())
                ? which
                : which + "; the case's own attributes, not the edited ones");
        try {
            String committed = ReferenceSvg.committed(fixtures, c);
            cSvg.setSvg(committedBox.isSelected() ? committed : ReferenceSvg.patched(committed));
        } catch (IOException e) {
            cSvg.setMessage(e.getMessage());
        }
    }
}
