package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.testsupport.Deferred;
import uk.ac.starlink.ast.testsupport.Fixtures;
import uk.ac.starlink.ast.testsupport.HardenedXml;

/**
 * XmlLength cuts a line only where XML ignores a line break: each Object, written through an
 * XmlChan in each of {@link #SETTINGS}, has its lines cut at each XmlLength from 1 to {@link
 * #MAX_LENGTH} as {@link XmlChan#write} cuts them, each by {@link XmlWriter#outputText}. At every
 * XmlLength the pieces join, with nothing between them, to the text of the lines written with no
 * XmlLength, and a hardened XML parser reads them, joined with line feeds, as it reads the lines
 * written with no XmlLength (the same elements, attribute names and values, comments and white
 * space between elements aside). The parser reads each distinct set of lines once: an XmlLength
 * that gives the lines of a smaller one, in the same setting, gives it nothing new.
 *
 * <p>At each of {@link #READ_BACK_LENGTHS} the Object is also written through an XmlChan with that
 * XmlLength, which must give those lines, and an XmlChan reads them back to the Object it reads
 * from the lines written with no XmlLength. The lengths are 1, 2 and 3, at which a cut is due at
 * every byte (C: xmlchan.c:6139), so that the lines hold the most cuts; {@link #MAX_LENGTH} / 2;
 * and {@link #MAX_LENGTH}. A set of lines already read back, as the lines of 2 and 3 are those of
 * 1, and lines with no cut are those written with no XmlLength, is neither written nor read
 * again. Writing and reading back at every XmlLength would take several times as long, and the
 * parser already reads the lines of every XmlLength.
 *
 * <p>Every check depends only on the lines written with no XmlLength, so an Object whose lines,
 * in a setting, are lines already checked, as some native fixtures' are, is not checked again.
 *
 * <p>The Objects are those of the XML corpus's object rows, the probe's Objects of {@code
 * probes/xmlchan_write_probe.c}, and each Object of the native fixtures that {@link
 * SerialisationCorpusTest} reads and {@link XmlRoundTripCorpusTest} writes through an XmlChan,
 * which are checked in parallel, each on one thread.
 */
class XmlLengthCutsTest {

    /** The largest XmlLength each Object is written at. */
    private static final int MAX_LENGTH = 80;

    /** The XmlLengths at which an XmlChan reads the lines back. */
    private static final List<Integer> READ_BACK_LENGTHS = Arrays.asList(1, 2, 3, MAX_LENGTH / 2, MAX_LENGTH);

    /** The XmlChan settings each Object is written in, with each XmlLength. */
    private static final List<String> SETTINGS = Arrays.asList("Indent=0,Comment=1", "Indent=1,Comment=1");

    /** The lines written with no XmlLength that have been checked, in any setting, for any Object. */
    private final Set<List<String>> checked = ConcurrentHashMap.newKeySet();

    /** An XmlChan reading {@code lines}, with the IntraMap functions of the fixtures registered. */
    private static AstObject readBack(List<String> lines) throws IOException {
        XmlChan reader = XmlChanReadTest.readingLines(lines);
        FixtureIntraTransformers.register(reader);
        return reader.read();
    }

    /** The text of {@code lines} as the lines of a file, each followed by a line feed. */
    private static String file(List<String> lines) {
        int length = 0;
        for (String line : lines) {
            length += line.length() + 1;
        }
        StringBuilder sb = new StringBuilder(length);
        for (String line : lines) {
            sb.append(line).append('\n');
        }
        return sb.toString();
    }

    /** Whether {@code pieces}, joined with nothing between them, are {@code text}. */
    private static boolean joinTo(List<String> pieces, String text) {
        int at = 0;
        for (String piece : pieces) {
            if (!text.startsWith(piece, at)) {
                return false;
            }
            at += piece.length();
        }
        return at == text.length();
    }

    /** What is wrong with the lines of {@code obj}, called {@code name}, at each XmlLength, in each setting. */
    private List<String> problems(String name, AstObject obj) throws IOException {
        HardenedXml.Parser parser = new HardenedXml.Parser();
        List<String> out = new ArrayList<>();
        for (String setting : SETTINGS) {
            List<String> whole = XmlChanWriteTest.writeLines(obj, c -> c.set(setting));
            if (!checked.add(whole)) {
                // Lines that have been checked are cut, parsed and read back as they were.
                continue;
            }
            String text = String.join("", whole);
            String tree = parser.tree(file(whole));
            if (tree == null) {
                out.add(name + " [" + setting + "]: the parser refuses the lines written with no XmlLength");
                continue;
            }
            String back = ChannelText.dump(readBack(whole));
            // Whether the parser reads the tree from each set of lines it has read, and the sets of
            // lines an XmlChan has read back.
            Map<List<String>, Boolean> parsed = new HashMap<>();
            parsed.put(whole, true);
            Set<List<String>> readBack = new HashSet<>();
            readBack.add(whole);
            for (int length = 1; length <= MAX_LENGTH; length++) {
                String where = name + " [" + setting + ",XmlLength=" + length + "]: ";
                List<String> lines = new ArrayList<>();
                for (String line : whole) {
                    XmlWriter.outputText(line, length, lines::add);
                }
                if (!joinTo(lines, text)) {
                    out.add(where + "the lines join to other text");
                    continue;
                }
                Boolean sameTree = parsed.get(lines);
                if (sameTree == null) {
                    sameTree = tree.equals(parser.tree(file(lines)));
                    parsed.put(lines, sameTree);
                }
                if (!sameTree) {
                    out.add(where + "a parser reads other XML from the lines");
                } else if (READ_BACK_LENGTHS.contains(length) && readBack.add(lines)) {
                    int xmlLength = length;
                    List<String> written = XmlChanWriteTest.writeLines(obj, c -> {
                        c.set(setting);
                        c.setXmlLength(xmlLength);
                    });
                    if (!written.equals(lines)) {
                        out.add(where + "an XmlChan writes other lines than its lines cut");
                    } else if (!back.equals(ChannelText.dump(readBack(written)))) {
                        out.add(where + "the lines read back to another Object");
                    }
                }
            }
        }
        return out;
    }

    @Test
    void theCorpusAndProbeObjectsAreCutWhereXmlIgnoresALineBreak() throws IOException {
        Map<String, String> deferred = Deferred.load("xml-corpus");
        List<String> problems = new ArrayList<>();
        int objects = 0;
        for (String row : Fixtures.read("xml/corpus.txt").split("\n", -1)) {
            String[] fields = row.replaceAll("#.*", "").trim().split("\\s+", -1);
            if (fields.length > 1 && "kind=object".equals(fields[1]) && !deferred.containsKey(fields[0])) {
                problems.addAll(problems(fields[0], XmlChanWriteTest.nativeObject(fields[0])));
                objects++;
            }
        }
        // The corpus's 15 object rows but the one deferred.
        assertEquals(14, objects);
        FrameSet fs = new FrameSet(frame(2, "A new title"));
        fs.addFrame(FrameSet.AST__BASE, new UnitMap(2), new SkyFrame());
        problems.addAll(problems("the FrameSet of testxmlchan.c", fs));
        problems.addAll(problems("cmpmap", new CmpMap(new UnitMap(1), new UnitMap(1), true)));
        problems.addAll(problems("frame-words", frame(2, "A new title with several words inside it")));
        problems.addAll(problems("frame-utf8", frame(1, XmlChanWriteTest.UTF8_TITLE)));
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    @Test
    void theNativeFixturesAreCutWhereXmlIgnoresALineBreak() {
        List<String> all = new ArrayList<>(SerialisationCorpusTest.simplifyFixtures());
        all.addAll(SerialisationCorpusTest.framesetFixtures());
        all.addAll(SerialisationCorpusTest.serialisationFixtures());
        Map<String, String> channelDeferred = Deferred.load("serialisation");
        Map<String, String> xmlDeferred = Deferred.load("xml-round-trip");
        // Each fixture is checked on one thread, the fixtures in parallel, as GridGeomCTest checks its
        // rows; the problems keep the fixtures' order.
        List<String> problems = all.parallelStream()
                .filter(relpath -> !channelDeferred.containsKey(relpath) && !xmlDeferred.containsKey(relpath))
                .flatMap(relpath -> {
                    try {
                        return problems(relpath, ChannelText.read(Fixtures.read(relpath))).stream();
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                })
                .collect(Collectors.toList());
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    /** A Frame of {@code naxes} axes with Title {@code title}. */
    private static Frame frame(int naxes, String title) {
        Frame f = new Frame(naxes);
        f.setTitle(title);
        return f;
    }
}
