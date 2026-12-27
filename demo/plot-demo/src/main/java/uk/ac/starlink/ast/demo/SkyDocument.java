package uk.ac.starlink.ast.demo;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import uk.ac.starlink.ast.AstException;
import uk.ac.starlink.ast.AstObject;
import uk.ac.starlink.ast.Frame;
import uk.ac.starlink.ast.KeyMap;
import uk.ac.starlink.ast.Region;
import uk.ac.starlink.ast.StcsChan;

/** What an STC-S document says of the sky: its region there, and the reader's warnings. */
public final class SkyDocument {

    private final Region region;
    private final List<String> warnings;

    private SkyDocument(Region region, List<String> warnings) {
        this.region = region;
        this.warnings = warnings;
    }

    /**
     * Reads a document.
     *
     * @param text the STC-S text
     * @return its region on the sky, or null if it has none or its place on the sky is not known
     * @throws DrawException with the library's message if the text cannot be read
     */
    public static SkyDocument read(String text) throws DrawException {
        try {
            StcsChan chan = new StcsChan(
                    new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), new ByteArrayOutputStream());
            chan.setStcsArea(true);
            chan.setReportLevel(3);
            AstObject object = chan.read();
            if (!(object instanceof Region)) {
                return null;
            }
            Region whole = (Region) object;
            Region sky = onSky(whole);
            return sky == null ? null : new SkyDocument(sky, texts(chan.warnings()));
        } catch (AstException | IOException e) {
            throw new DrawException(e.getMessage(), e);
        }
    }

    /** The Region on the sky axes of another, or null if it has none or their system is not known. */
    private static Region onSky(Region whole) {
        Frame frame = whole.getRegionFrame();
        int naxes = frame.getNaxes();
        int[] sky = new int[2];
        int found = 0;
        for (int axis = 1; axis <= naxes; axis++) {
            if ("SKY".equals(frame.getC("Domain(" + axis + ")"))) {
                if ("Unknown".equalsIgnoreCase(frame.getC("System(" + axis + ")"))) {
                    return null;
                }
                if (found < 2) {
                    sky[found] = axis;
                }
                found++;
            }
        }
        if (found != 2) {
            return null;
        }
        if (naxes == 2) {
            return whole;
        }
        Frame picked = whole.pickAxes(2, sky, null);
        return picked instanceof Region ? (Region) picked : null;
    }

    private static List<String> texts(KeyMap warnings) {
        List<String> texts = new ArrayList<>();
        if (warnings != null) {
            for (int i = 1; warnings.mapHasKey("Warning_" + i); i++) {
                texts.add(warnings.mapGet0C("Warning_" + i));
            }
        }
        return Collections.unmodifiableList(texts);
    }

    /** Returns the region, on the two axes of the sky. */
    public Region region() {
        return region;
    }

    /** Returns the warnings the reader gave. */
    public List<String> warnings() {
        return warnings;
    }
}
