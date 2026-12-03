package uk.ac.starlink.ast;

import java.io.IOException;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * The program {@code RegionHardeningCTest} runs in a child JVM to find out whether the grid of a
 * sky Box with no width finishes: it makes the grid, with a MeshSize of 30, of the Box from (0.5,
 * -0.1) to (0.5, 0.1) in a SkyFrame and exits. The grid runs in a loop that does not see an
 * interrupt, so it is run in a process that can be stopped, not on a thread of the test's JVM,
 * where it would go on running after the test.
 */
final class RegionHardeningGridChild {

    private RegionHardeningGridChild() {}

    /**
     * Makes the grid.
     *
     * @param args not used
     */
    // The parent only waits for the process, which ends whether the grid is made or an exception
    // is thrown.
    public static void main(String[] args) {
        Box box = new Box(new SkyFrame(), 1, new double[] {0.5, -0.1}, new double[] {0.5, 0.1}, null);
        box.setMeshSize(30);
        box.regGrid();
    }

    /**
     * Whether the grid is still being made after {@code timeout}, in which case the child JVM is
     * stopped.
     */
    static boolean doesNotFinish(Duration timeout) throws IOException, InterruptedException {
        String java = Paths.get(System.getProperty("java.home"), "bin", "java").toString();
        ProcessBuilder pb = new ProcessBuilder(
                java, "-cp", System.getProperty("java.class.path"), RegionHardeningGridChild.class.getName());
        pb.redirectErrorStream(true);
        Process p = pb.start();
        if (p.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
            return false;
        }
        p.destroyForcibly().waitFor();
        return true;
    }
}
