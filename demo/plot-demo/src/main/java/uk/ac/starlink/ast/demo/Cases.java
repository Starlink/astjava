package uk.ac.starlink.ast.demo;

import java.awt.geom.Rectangle2D;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** The grid test cases and the boxes they are drawn in. */
public final class Cases {

    private static final String CASE_LIST = "plot/cases.txt";

    private Cases() {}

    /**
     * Reads the case list {@code plot/cases.txt} and the header each case names. A line starting
     * with {@code #} or without a {@code |} is not a case; a blank plot box means the header's
     * pixel grid.
     *
     * @param fixtures the fixtures directory
     * @return the cases, in the file's order
     * @throws IOException if the list or a header cannot be read, or a plot box is malformed
     */
    public static List<GridCase> load(Path fixtures) throws IOException {
        List<GridCase> cases = new ArrayList<>();
        for (String line : Fixtures.read(fixtures, CASE_LIST).split("\r?\n")) {
            if (line.startsWith("#") || line.indexOf('|') < 0) {
                continue;
            }
            String[] f = line.split("\\|", -1);
            for (int i = 0; i < f.length; i++) {
                f[i] = f[i].trim();
            }
            if (f.length < 5) {
                throw new IOException("Too few fields in the case \"" + line + "\"");
            }
            String path = f[1];
            String head = path.substring(path.lastIndexOf('/') + 1);
            double[] pbox = null;
            if (!f[4].isEmpty()) {
                String[] v = f[4].split("\\s+");
                if (v.length != 4) {
                    throw new IOException("The plot box of " + f[0] + " is not four numbers: " + f[4]);
                }
                pbox = new double[4];
                try {
                    for (int i = 0; i < 4; i++) {
                        pbox[i] = Double.parseDouble(v[i]);
                    }
                } catch (NumberFormatException e) {
                    throw new IOException("The plot box of " + f[0] + " is not four numbers: " + f[4], e);
                }
            }
            cases.add(new GridCase(
                    f[0], head, Fixtures.read(fixtures, path), f[2], f[3], pbox, f.length > 5 ? f[5] : ""));
        }
        return cases;
    }

    /**
     * The case's plot box: the one it gives, or else the header's pixel grid, from {@code NAXIS1}
     * and {@code NAXIS2}, each 100 if absent, from half a pixel before the first to half a pixel
     * after the last.
     *
     * @param c the case
     * @return {@code {x1, y1, x2, y2}}
     */
    public static double[] plotBox(GridCase c) {
        double[] given = c.pbox();
        if (given != null) {
            return given;
        }
        return new double[] {0.5, 0.5, naxis(c.header(), "NAXIS1  =") + 0.5, naxis(c.header(), "NAXIS2  =") + 0.5};
    }

    private static int naxis(String header, String key) {
        for (String line : header.split("\r?\n")) {
            if (line.startsWith(key) && line.length() > 10) {
                String[] words = line.substring(10).trim().split("\\s+");
                try {
                    return Integer.parseInt(words[0]);
                } catch (NumberFormatException e) {
                    return 100;
                }
            }
        }
        return 100;
    }

    /**
     * The graphics box, in pixels with y downward, for a drawing area {@code width} by {@code
     * height}: the area less a tenth of it on each side, shrunk on one axis to keep the aspect
     * ratio of {@code pbox}, and centred. An aspect ratio outside 0.05 to 20 counts as 1.
     *
     * @param width the area's width
     * @param height the area's height
     * @param pbox the plot box
     * @return the box as x, y, width and height
     */
    public static Rectangle2D.Float graphicsBox(float width, float height, double[] pbox) {
        float x0 = 0.1f * width;
        float y0 = 0.1f * height;
        float w = 0.8f * width;
        float h = 0.8f * height;
        float asp = (float) ((pbox[3] - pbox[1]) / (pbox[2] - pbox[0]));
        if (!(asp >= 0.05f && asp <= 20.0f)) {
            asp = 1.0f;
        }
        if (h > asp * w) {
            float gh = asp * w;
            return new Rectangle2D.Float(x0, y0 + 0.5f * (h - gh), w, gh);
        }
        float gw = h / asp;
        return new Rectangle2D.Float(x0 + 0.5f * (w - gw), y0, gw, h);
    }

    /**
     * The graphics box {@code ast_tester/testgrid.c} gives a plot box, on its page of 0 to 1 with y
     * upward: 0.1 to 0.9, shrunk on one axis to keep the aspect ratio, in single precision as C
     * computes it.
     *
     * @param pbox the plot box
     * @return {@code {x1, y1, x2, y2}}
     */
    public static float[] testgridBox(double[] pbox) {
        float[] gbox = {0.1f, 0.1f, 0.9f, 0.9f};
        float asp = (float) ((pbox[3] - pbox[1]) / (pbox[2] - pbox[0]));
        if (!(asp >= 0.05f && asp <= 20.0f)) {
            asp = 1.0f;
        }
        if (asp > 1.0f) {
            float delta = 0.5f * ((gbox[2] - gbox[0]) - (gbox[3] - gbox[1]) / asp);
            gbox[2] -= delta;
            gbox[0] += delta;
        } else {
            float delta = 0.5f * ((gbox[3] - gbox[1]) - asp * (gbox[2] - gbox[0]));
            gbox[3] -= delta;
            gbox[1] += delta;
        }
        return gbox;
    }
}
