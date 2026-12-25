package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * The text of numerical attributes, and of the angles in a warning, against C ({@code
 * probes/attribute_digits_probe}). C gives them {@code AST__DBL_DIG} significant digits, enough to tell any two
 * values apart, and {@link AstObject#getD} reads the value from that text.
 */
class AttributeDigitsTest {

    private static String line(AstObject obj, String attrib) {
        return obj.getC("Class") + " " + attrib + " " + obj.getC(attrib);
    }

    @Test
    void numbersHaveTheDigitsOfC() {
        List<String> lines = new ArrayList<>();
        SphMap sph = new SphMap();
        sph.set("PolarLong=0.1");
        lines.add(line(sph, "PolarLong"));
        PolyMap poly = new PolyMap(1, 1, 1, new double[] {1.0, 1.0, 1.0}, 0, null);
        poly.set("TolInverse=1.1E-7");
        lines.add(line(poly, "TolInverse"));
        Circle circle = new Circle(new Frame(2), 1, new double[] {0.0, 0.0}, new double[] {1.0}, null);
        circle.set("FillFactor=0.7");
        lines.add(line(circle, "FillFactor"));
        WcsMap sin = new WcsMap(2, WcsMap.AST__SIN, 1, 2);
        sin.set("ProjP(1)=0.1,PV2_2=0.7");
        lines.add(line(sin, "ProjP(1)"));
        lines.add(line(sin, "PV2_1"));
        lines.add(line(sin, "PV2_2"));
        lines.add(line(sin, "NatLat"));
        WcsMap car = new WcsMap(2, WcsMap.AST__CAR, 1, 2);
        car.set("PV1_0=1,PV1_1=0.1,PV1_2=0.7");
        lines.add(line(car, "NatLon"));

        FitsChan fc = FitsHeaders.chan(
                "NAXIS   = 2",
                "NAXIS1  = 100",
                "NAXIS2  = 100",
                "CTYPE1  = 'RA---CAR'",
                "CTYPE2  = 'DEC--CAR'",
                "CRVAL1  = 10.1",
                "CRVAL2  = 95.3",
                "CRPIX1  = 50.5",
                "CRPIX2  = 50.5",
                "CDELT1  = -0.01",
                "CDELT2  = 0.01",
                "LONPOLE = 10.1",
                "LATPOLE = 77.7");
        fc.set("Warnings=BadLat");
        fc.clear("Card");
        assertEquals(
                AstException.AST__BDFTS,
                assertThrows(AstException.class, fc::read).getStatus());
        for (String card : FitsHeaders.foundCards(fc)) {
            if (card.startsWith("ASTWARN")) {
                String value = card.substring(card.indexOf('\'') + 1, card.lastIndexOf('\''))
                        .replaceAll(" +$", "");
                if (!value.isEmpty()) {
                    lines.add("ASTWARN " + value);
                }
            }
        }
        assertEquals(ProbeOutput.load("attribute_digits_probe").get("digits"), String.join("\n", lines) + "\n");
    }

    @Test
    void aNumberReadBackFromItsTextIsTheSame() {
        WcsMap tan = new WcsMap(2, WcsMap.AST__TAN, 1, 2);
        assertEquals(Math.PI / 2, tan.getD("NatLat"));
        SphMap sph = new SphMap();
        sph.setD("PolarLong", 1.0 / 3.0);
        assertEquals(1.0 / 3.0, sph.getD("PolarLong"));
    }
}
