package uk.ac.starlink.ast.demo;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import uk.ac.starlink.ast.AstException;
import uk.ac.starlink.ast.AstObject;
import uk.ac.starlink.ast.Channel;
import uk.ac.starlink.ast.FitsChan;
import uk.ac.starlink.ast.Frame;

/** One case of {@code fixtures/plot3d/cases.txt} that draws a grid, with its files read. */
public final class Case3D {

    private final String name;
    private final boolean fits;
    private final String input;
    private final String attributes;
    private final float[] graphicsBox;
    private final double[] baseBox;
    private final String cSvg;

    /**
     * Creates a case.
     *
     * @param name the case's name
     * @param fits whether {@code input} is a FITS header, and otherwise a dump of a Frame
     * @param input the text that describes the coordinates
     * @param attributes Plot3D attributes, in {@code astSet} syntax
     * @param graphicsBox two corners of the box in graphics coordinates
     * @param baseBox the same corners in the base Frame of the coordinates
     * @param cSvg C's picture of the case, as an SVG document
     */
    public Case3D(
            String name,
            boolean fits,
            String input,
            String attributes,
            float[] graphicsBox,
            double[] baseBox,
            String cSvg) {
        this.name = name;
        this.fits = fits;
        this.input = input;
        this.attributes = attributes;
        this.graphicsBox = graphicsBox.clone();
        this.baseBox = baseBox.clone();
        this.cSvg = cSvg;
    }

    /** Returns the case's name. */
    public String name() {
        return name;
    }

    /** Returns the case's own Plot3D attributes, in {@code astSet} syntax. */
    public String attributes() {
        return attributes;
    }

    /** Returns two corners of the box in graphics coordinates. */
    public float[] graphicsBox() {
        return graphicsBox.clone();
    }

    /** Returns the same corners in the base Frame of the coordinates. */
    public double[] baseBox() {
        return baseBox.clone();
    }

    /** Returns C's picture of the case from the automatic viewpoint, as an SVG document. */
    public String cSvg() {
        return cSvg;
    }

    /**
     * Reads the coordinates to plot.
     *
     * @return a new Frame, which may be a FrameSet
     * @throws DrawException if the case's file does not describe one
     */
    public Frame frame() throws DrawException {
        try {
            AstObject object = fits ? readFits() : new Channel(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)), null).read();
            if (object instanceof Frame) {
                return (Frame) object;
            }
        } catch (AstException | IOException e) {
            throw new DrawException(e.getMessage(), e);
        }
        throw new DrawException(name + " holds no coordinate system", null, AstException.AST__BADIN);
    }

    private AstObject readFits() {
        FitsChan fc = new FitsChan();
        for (String card : input.split("\r?\n")) {
            fc.putFits(card, false);
        }
        fc.clear("Card");
        return fc.read();
    }

    @Override
    public String toString() {
        return name;
    }
}
