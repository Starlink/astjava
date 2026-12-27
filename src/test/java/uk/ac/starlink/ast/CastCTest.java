package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

/**
 * Casting a Frame into the class of another, and the conversions that cast the template when it
 * does not match: a translation of C {@code ast_tester/testcast.c}, with Rust {@code
 * tests/test_cast.rs}.
 *
 * <p>Divergences from the C and the Rust:
 *
 * <ul>
 *   <li>"a FrameSet into a Plot3D" is Rust's addition.
 *   <li>C reads the class of the cast Frame from its Class attribute; here it is the Java class.
 *   <li>C's note that the SpecFluxFrame case must run before any plain CmpFrame is made concerns
 *       the initialisation of C's virtual function tables, which Java does not have.
 * </ul>
 */
class CastCTest {

    private static Frame frame(int naxes, String domain) {
        Frame f = new Frame(naxes);
        if (!domain.isEmpty()) {
            f.setDomain(domain);
        }
        return f;
    }

    /** A SpecFluxFrame whose SpecFrame has {@code domain}, or the default one. */
    private static SpecFluxFrame specFlux(String domain) {
        SpecFrame spec = new SpecFrame();
        if (!domain.isEmpty()) {
            spec.setDomain(domain);
        }
        return new SpecFluxFrame(spec, new FluxFrame(AstObject.AST__BAD, new SpecFrame()));
    }

    private static Circle unitCircle(Frame frame) {
        return new Circle(frame, 1, new double[] {0.0, 0.0}, new double[] {1.0}, null);
    }

    /** A plain CmpFrame that has a Domain, and components that have Domains. */
    private static CmpFrame cmpAbc() {
        CmpFrame cmp = new CmpFrame(frame(1, "A"), frame(1, "B"));
        cmp.setDomain("C");
        return cmp;
    }

    /** C's {@code check_no_conversion}: converting {@code from} to {@code to} finds nothing and raises nothing. */
    private static void assertNoConversion(String what, Frame from, Frame to) {
        assertNull(from.convert(to, ""), "a conversion was found " + what);
    }

    /** C's {@code check_cast} with no class wanted: the cast gives nothing and raises nothing. */
    private static void assertNoCast(String what, Frame obj, Frame into) {
        assertNull(obj.cast(into), "casting " + what + " gave a Frame");
    }

    /** C's {@code check_cast}: the cast gives a Frame of class {@code wanted}. */
    private static void assertCast(String what, Frame obj, Frame into, Class<?> wanted) {
        Frame cast = obj.cast(into);
        assertNotNull(cast, "casting " + what + " gave nothing");
        assertSame(wanted, cast.getClass(), "casting " + what);
    }

    @Test
    void conversions() {
        // Two SpecFluxFrames whose SpecFrames have different Domains.
        SpecFluxFrame sff1 = specFlux("FOO");
        SpecFluxFrame sff2 = specFlux("");
        assertNoConversion("between SpecFluxFrames with different Domains", sff1, sff2);
        assertNoConversion("between SpecFluxFrames with different Domains, reversed", sff2, sff1);

        // A CmpFrame that holds a Region, and one that holds a Frame with another Domain in its
        // place.
        CmpFrame cmp1 = new CmpFrame(unitCircle(frame(2, "A")), new SpecFrame());
        CmpFrame cmp2 = new CmpFrame(frame(2, "B"), new SpecFrame());
        assertNoConversion("from a CmpFrame that holds a Region", cmp1, cmp2);
        assertNoConversion("to a CmpFrame that holds a Region", cmp2, cmp1);

        // The same, for a Region in a sky coordinate system.
        cmp1 = new CmpFrame(unitCircle(new SkyFrame()), new SpecFrame());
        assertNoConversion("from a CmpFrame that holds a sky Region", cmp1, cmp2);
        assertNoConversion("to a CmpFrame that holds a sky Region", cmp2, cmp1);

        // A plain CmpFrame that has a Domain, and components that have Domains, does not match a
        // SpecFluxFrame, and is then cast into the class of the SpecFluxFrame.
        assertNoConversion("from a CmpFrame to a SpecFluxFrame", cmpAbc(), sff2);
        assertNoConversion("from a SpecFluxFrame to a CmpFrame", sff2, cmpAbc());

        // So is a CmpFrame of three axes that is a component of another CmpFrame.
        CmpFrame nested = new CmpFrame(new CmpFrame(new SkyFrame(), new SpecFrame()), frame(1, "B"));
        assertNoConversion("from a SpecFluxFrame to a CmpFrame that holds a CmpFrame", sff2, nested);
        assertNoConversion("from a CmpFrame that holds a CmpFrame to a SpecFluxFrame", nested, sff2);
    }

    @Test
    void casts() {
        Frame frameA = frame(2, "A");
        Circle circle = unitCircle(frameA);
        Box box = new Box(frameA, 1, new double[] {0.0, 0.0}, new double[] {1.0, 1.0}, null);
        StcSearchLocation search = new StcSearchLocation(circle, new AstroCoords[0]);
        StcObsDataLocation obsdata = new StcObsDataLocation(circle, new AstroCoords[0]);
        FrameSet fset = new FrameSet(frameA);
        Plot plot = new Plot(frameA, new float[] {0f, 0f, 1f, 1f}, new double[] {0, 0, 1, 1});
        Plot3D plot3d = new Plot3D(frame(3, ""), new float[] {0f, 0f, 0f, 1f, 1f, 1f}, new double[] {0, 0, 0, 1, 1, 1});

        // A Frame cannot be cast into a class that it is not an instance of.
        assertNoCast("an StcSearchLocation into an StcObsDataLocation", search, obsdata);
        assertNoCast("an StcObsDataLocation into an StcSearchLocation", obsdata, search);
        assertNoCast("a Circle into a Box", circle, box);
        assertNoCast("a Circle into an StcSearchLocation", circle, search);
        assertNoCast("a CmpFrame into a SpecFluxFrame", cmpAbc(), specFlux(""));
        assertNoCast("a FrameSet into a Plot", fset, plot);
        assertNoCast("a Plot into a Plot3D", plot, plot3d);
        assertNoCast("a FrameSet into a Plot3D", fset, plot3d);
        assertNoCast("a Circle into a SkyFrame", circle, new SkyFrame());

        // It can be cast into its own class and into the classes that its own is derived from. A
        // Region or FrameSet is cast into a class of Frame that is not a Region or FrameSet by
        // casting its current Frame.
        Circle skyCircle = unitCircle(new SkyFrame());
        assertCast(
                "an StcObsDataLocation into its own class", obsdata, (Frame) obsdata.copy(), StcObsDataLocation.class);
        assertCast("a Circle into its own class", circle, skyCircle, Circle.class);
        assertCast("a SpecFluxFrame into a CmpFrame", specFlux(""), cmpAbc(), CmpFrame.class);
        assertCast("a Plot into a FrameSet", plot, fset, FrameSet.class);
        assertCast("a Plot3D into a FrameSet", plot3d, fset, FrameSet.class);
        assertCast("a Plot into its own class", plot, (Frame) plot.copy(), Plot.class);
        assertCast("a Circle into a Frame", circle, frameA, Frame.class);
        assertCast("a sky Circle into a SkyFrame", skyCircle, new SkyFrame(), SkyFrame.class);
        assertCast("a CmpFrame into a Frame", cmpAbc(), frameA, Frame.class);
        assertCast("a FrameSet into a Frame", fset, frameA, Frame.class);
    }
}
