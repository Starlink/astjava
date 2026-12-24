package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.CValues;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * Headers in which a keyword holds the bad value, which FITS-WCS readers take as a keyword that is not
 * there, compared with what {@code fitschan_bad_value_probe.c} reads from them.
 */
class FitsBadValueTest {

    private static final String[] BASE = {
        "WCSAXES =                    3",
        "CTYPE1  = 'RA---AZP'",
        "CTYPE2  = 'DEC--AZP'",
        "CTYPE3  = 'FREQ'",
        "CRPIX1  =                 12.0",
        "CRPIX2  =                 -4.0",
        "CRPIX3  =                  5.0",
        "CRVAL1  =                 40.0",
        "CRVAL2  =                 30.0",
        "CRVAL3  =                1.4E9",
        "CDELT1  =                -0.01",
        "CDELT2  =                 0.02",
        "CDELT3  =                1.0E6",
        "CUNIT3  = 'Hz'",
        "PC1_1   =                  0.9",
        "PC1_2   =                  0.1",
        "PC2_1   =                 -0.1",
        "PV2_1   =                  2.0",
        "PV2_2   =                 30.0",
        "LONPOLE =                170.0",
        "LATPOLE =                 20.0",
        "RADESYS = 'FK5'",
        "EQUINOX =               1990.0",
        "MJD-OBS =              52000.0",
        "MJD-AVG =              53000.0",
        "RESTFRQ =               1.42E9",
        "SPECSYS = 'LSRK'",
        "OBSGEO-X=           -5464487.8",
        "OBSGEO-Y=           -2492695.0",
        "OBSGEO-Z=            2151240.2",
        "DUT1    =                1.0E-6"
    };

    private static final String[] ATTRIBUTES = {"Epoch", "Equinox(1)", "RestFreq(3)", "Dut1"};

    /** Two positions: the values of the first axis, then of the next, for as many as there are. */
    private static final double[] IN = {1.0, 20.0, 2.0, -3.0, 3.0, 9.0, 4.0, 5.0};

    private static FitsChan header(String key) {
        String bad = String.format("%-8s= -1.7976931348623157E+308", key);
        FitsChan fc = new FitsChan();
        boolean found = false;
        for (String card : BASE) {
            boolean here = card.startsWith(bad.substring(0, 8));
            fc.putFits(here ? bad : card, false);
            found |= here;
        }
        if (!found && !"NONE".equals(key)) {
            fc.putFits(bad, false);
        }
        fc.clear("Card");
        return fc;
    }

    /** What the probe prints for the header, a line at a time. */
    private static List<String> read(String key) {
        List<String> out = new ArrayList<>();
        try {
            FrameSet fs = (FrameSet) header(key).read();
            out.add("status 0");
            if (fs == null) {
                out.add("null");
                return out;
            }
            int nin = fs.getNin();
            out.add("Nframe " + fs.getNframe());
            out.add("Nin " + nin);
            out.add("ObsLon " + fs.getC("ObsLon"));
            out.add("ObsLat " + fs.getC("ObsLat"));
            for (String name : ATTRIBUTES) {
                out.add(name + " " + fs.getD(name));
            }
            for (double v : fs.tranN(2, nin, Arrays.copyOf(IN, 2 * nin), true, 3)) {
                out.add("out " + v);
            }
        } catch (AstException e) {
            out.add("status " + e.getStatus());
            out.add("error");
        }
        return out;
    }

    private static boolean matches(List<String> got, List<String> want) {
        if (got.size() != want.size()) {
            return false;
        }
        for (int i = 0; i < got.size(); i++) {
            String g = got.get(i);
            String w = want.get(i);
            int at = g.indexOf(' ') + 1;
            boolean number = at > 0 && !g.startsWith("status ") && !g.startsWith("Obs");
            if (!g.equals(w)
                    && !(number
                            && w.startsWith(g.substring(0, at))
                            && CValues.withinLibmRounding(
                                    Double.parseDouble(g.substring(at)), Double.parseDouble(w.substring(at))))) {
                return false;
            }
        }
        return true;
    }

    @Test
    void aBadValueIsReadAsAKeywordThatIsNotThere() {
        List<String> failures = new ArrayList<>();
        for (Map.Entry<String, String> e :
                ProbeOutput.load("fitschan_bad_value_probe").entrySet()) {
            List<String> want = CValues.lines(e.getValue());
            List<String> got = read(e.getKey());
            if (!matches(got, want)) {
                failures.add(e.getKey() + ":\n  C    " + want + "\n  here " + got);
            }
        }
        assertEquals(Collections.emptyList(), failures);
    }
}
