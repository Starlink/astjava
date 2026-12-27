package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.ProbeOutput;

/**
 * Mocs made by combining random Regions and pixel masks, near longitude zero, near the poles and
 * elsewhere, against those the C library makes ({@code probes/moc_combine_probe.c}, which says what
 * its output holds and leaves out cases that rounding could decide).
 */
class MocCombineTest {

    private static final Map<String, String> C = ProbeOutput.load("moc_combine_probe");

    /** The numbers in {@code words} from index {@code first}. */
    private static double[] values(String[] words, int first) {
        double[] out = new double[words.length - first];
        for (int i = 0; i < out.length; i++) {
            out[i] = Double.parseDouble(words[first + i]);
        }
        return out;
    }

    private static Region region(String kind, SkyFrame sky, double[] v) {
        double[] first = Arrays.copyOf(v, 2);
        switch (kind) {
            case "Circle":
                return new Circle(sky, 1, first, new double[] {v[2]}, null);
            case "Box":
                return new Box(sky, 0, first, new double[] {v[2], v[3]}, null);
            case "Ellipse":
                return new Ellipse(sky, 1, first, new double[] {v[2], v[3]}, new double[] {v[4]}, null);
            case "Interval":
                return new Interval(sky, first, new double[] {v[2], v[3]}, null);
            case "Polygon":
                int n = v.length / 2;
                return new Polygon(sky, n, Arrays.copyOf(v, n), Arrays.copyOfRange(v, n, 2 * n), null);
            default:
                throw new IllegalStateException(kind);
        }
    }

    private static void addRegion(Moc moc, String[] words) {
        SkyFrame sky = new SkyFrame();
        sky.setSystem(words[3]);
        Region region = region(words[2], sky, values(words, 6));
        region.setClosed("1".equals(words[5]));
        if ("1".equals(words[4])) {
            region.negate();
        }
        moc.addRegion(Integer.parseInt(words[1]), region);
    }

    private static void addMask(Moc moc, String[] words) {
        double[] v = values(words, 3);
        int nx = (int) v[3];
        int ny = (int) v[4];
        boolean decFirst = v[10] != 0.0;
        FitsChan fc = new FitsChan();
        for (int axis = 1; axis <= 2; axis++) {
            boolean ra = (axis == 2) == decFirst;
            fc.putFits("CTYPE" + axis + "  = '" + (ra ? "RA---" : "DEC--") + words[2] + "'", false);
            fc.setFits("CRVAL" + axis, ra ? v[0] : v[1], " ", false);
            fc.setFits("CRPIX" + axis, 0.5 * ((axis == 1 ? nx : ny) + 1), " ", false);
            fc.setFits("CDELT" + axis, ra ? -v[2] : v[2], " ", false);
        }
        fc.clear("Card");
        double[] data = new double[nx * ny];
        for (int i = 0; i < data.length; i++) {
            int row = i / nx;
            double dx = i - row * nx - v[5];
            double dy = row - v[6];
            data[i] = dx * dx + dy * dy;
        }
        moc.addPixelMaskD(
                Integer.parseInt(words[1]),
                (FrameSet) fc.read(),
                v[7],
                (int) v[8],
                v[9] != 0.0,
                data[0],
                data,
                new int[] {nx, ny});
    }

    /** The Moc a case makes, as the last line of its text gives it. */
    private static String made(String text) {
        Moc moc = new Moc();
        for (String line : text.split("\n", -1)) {
            String[] words = line.split(" ", -1);
            if ("set".equals(words[0])) {
                if (!"-1".equals(words[1])) {
                    moc.setMaxOrder(Integer.parseInt(words[1]));
                }
                if (!"-1".equals(words[2])) {
                    moc.setMinOrder(Integer.parseInt(words[2]));
                }
            } else if ("region".equals(words[0])) {
                addRegion(moc, words);
            } else if ("mask".equals(words[0])) {
                addMask(moc, words);
            }
        }
        long hash = 0xcbf29ce484222325L;
        String string = moc.getMocString(false);
        for (int i = 0; i < string.length(); i++) {
            hash = (hash ^ string.charAt(i)) * 0x100000001b3L;
        }
        return String.format("moc %d %d %016x", moc.getMaxOrder(), moc.getMocLength(), hash);
    }

    @Test
    void theCellsAreThoseOfTheCLibrary() {
        List<String> wrong = new ArrayList<>();
        for (Map.Entry<String, String> e : C.entrySet()) {
            String text = e.getValue();
            String want = text.substring(text.lastIndexOf("moc ")).trim();
            String got = made(text);
            if (!want.equals(got)) {
                wrong.add("case " + e.getKey() + ": " + got + ", C " + want);
            }
        }
        assertEquals(Collections.emptyList(), wrong);
        assertEquals(250, C.size());
    }
}
