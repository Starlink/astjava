package uk.ac.starlink.ast.demo;

/** One grid test case of {@code fixtures/plot/cases.txt}, with its FITS header read. */
public final class GridCase {

    private final String name;
    private final String head;
    private final String header;
    private final String attr;
    private final String fattr;
    private final double[] pbox;
    private final String reference;

    /**
     * Creates a case.
     *
     * @param name the case's name
     * @param head the FITS header's file name
     * @param header the FITS header's text
     * @param attr Plot attributes, in {@code astSet} syntax
     * @param fattr FitsChan attributes for reading the header
     * @param pbox the plot box, or null for the header's pixel grid
     * @param reference the path of C's reference SVG under the fixtures directory, or empty
     */
    public GridCase(
            String name, String head, String header, String attr, String fattr, double[] pbox, String reference) {
        this.name = name;
        this.head = head;
        this.header = header;
        this.attr = attr;
        this.fattr = fattr;
        this.pbox = pbox == null ? null : pbox.clone();
        this.reference = reference;
    }

    /** Returns the case's name. */
    public String name() {
        return name;
    }

    /** Returns the FITS header's file name. */
    public String head() {
        return head;
    }

    /** Returns the FITS header's text. */
    public String header() {
        return header;
    }

    /** Returns the case's own Plot attributes, in {@code astSet} syntax. */
    public String attr() {
        return attr;
    }

    /** Returns the FitsChan attributes for reading the header. */
    public String fattr() {
        return fattr;
    }

    /** Returns the plot box the case gives, or null when it uses the header's pixel grid. */
    public double[] pbox() {
        return pbox == null ? null : pbox.clone();
    }

    /** Returns the path of C's reference SVG under the fixtures directory, or empty. */
    public String reference() {
        return reference;
    }

    @Override
    public String toString() {
        return name;
    }
}
