package uk.ac.starlink.ast.demo;

/** A document of the C library's STC-S corpus that describes a region on the sky. */
public final class StcsCase {

    private final String name;
    private final String text;
    private final int mocOrder;
    private final String cdsOverlap;
    private final String cdsFullin;

    /**
     * Creates a case.
     *
     * @param name the document's name in the corpus
     * @param text its STC-S text
     * @param mocOrder the order of its CDS Mocs, or -1 if it has none
     * @param cdsOverlap the cells the CDS's programs find the region touches, as a string MOC, or null
     * @param cdsFullin the cells they find wholly inside the region, as a string MOC, or null
     */
    public StcsCase(String name, String text, int mocOrder, String cdsOverlap, String cdsFullin) {
        this.name = name;
        this.text = text;
        this.mocOrder = mocOrder;
        this.cdsOverlap = cdsOverlap;
        this.cdsFullin = cdsFullin;
    }

    /** Returns the document's name in the corpus. */
    public String name() {
        return name;
    }

    /** Returns the STC-S text. */
    public String text() {
        return text;
    }

    /** Returns the order of the document's CDS Mocs, or -1 if it has none. */
    public int mocOrder() {
        return mocOrder;
    }

    /** Returns the cells the CDS's programs find the region touches, as a string MOC, or null. */
    public String cdsOverlap() {
        return cdsOverlap;
    }

    /** Returns the cells the CDS's programs find wholly inside the region, as a string MOC, or null. */
    public String cdsFullin() {
        return cdsFullin;
    }

    @Override
    public String toString() {
        return name;
    }
}
