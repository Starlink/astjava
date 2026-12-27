package uk.ac.starlink.ast.demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import uk.ac.starlink.ast.grf.Camera3D;

/** The grids of the 3-D tab, and the command that writes one. */
class Grid3DTest {

    private static List<Case3D> cases;

    @BeforeAll
    static void load() throws Exception {
        cases = Cases3D.load(Fixtures.locate());
    }

    /** The number of pixels that are not black. */
    static int ink(BufferedImage im) {
        int n = 0;
        for (int y = 0; y < im.getHeight(); y++) {
            for (int x = 0; x < im.getWidth(); x++) {
                n += (im.getRGB(x, y) & 0xffffff) == 0 ? 0 : 1;
            }
        }
        return n;
    }

    private static BufferedImage paint(Grid3D grid, Camera3D camera) {
        BufferedImage im = new BufferedImage(300, 260, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = im.createGraphics();
        grid.paint(g, 300, 260, camera);
        g.dispose();
        return im;
    }

    @Test
    void everyCaseIsDrawnFromSeveralViewpoints() throws Exception {
        for (Case3D c : cases) {
            Grid3D grid = Grid3D.draw(c, c.attributes(), 1.0);
            Camera3D auto = grid.automatic();
            for (Camera3D v : new Camera3D[] {
                auto, auto.withAzimuth(120), auto.withAzimuth(215).withElevation(-30), auto.withPerspective(false)
            }) {
                assertTrue(ink(paint(grid, v)) > 1000, c.name());
            }
        }
    }

    @Test
    void theTextSizeChangesTheText() throws Exception {
        Case3D c = Cases3D.named(cases, "cube");
        int small = ink(paint(Grid3D.draw(c, "", 0.5), Grid3D.draw(c, "", 0.5).automatic()));
        Grid3D large = Grid3D.draw(c, "", 2.0);
        assertTrue(ink(paint(large, large.automatic())) > 1.2 * small);
    }

    @Test
    void anAttributeThatIsRefusedGivesTheLibrarysMessage() {
        Case3D c = cases.get(0);
        DrawException e = assertThrows(DrawException.class, () -> Grid3D.draw(c, "NoSuch=1", 1.0));
        assertTrue(e.getMessage().contains("nosuch"), e.getMessage());
    }

    private static String run(int status, String... args) {
        ByteArrayOutputStream text = new ByteArrayOutputStream();
        PrintStream stream = new PrintStream(text);
        assertEquals(status, PlotDemo.command(args, stream, stream));
        return text.toString();
    }

    @Test
    void theCommandWritesAPicture(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("cube.png");
        assertEquals("", run(0, "3d", "cube", file.toString()));
        BufferedImage im = ImageIO.read(file.toFile());
        assertEquals(Color.BLACK.getRGB(), im.getRGB(0, 0));
        assertTrue(ink(im) > 5000);
        assertTrue(run(1, "3d", "nosuch", file.toString()).contains("rootcorner5"));
        assertTrue(run(1, "3d", "cube", dir.resolve("none/cube.png").toString()).contains("none"));
        assertTrue(run(1, "3d", "cube").contains("3d <case> <file.png>"));
        assertTrue(run(1).contains("moc <document> <order>"));
    }
}
