package uk.ac.starlink.ast;

import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.FutureTask;

/**
 * The program {@code ThreadsTest.manyThreadsCanStartTheLibraryTogether} runs in new JVMs: eight
 * tasks, each of which is the first use of a different class, run one after another ({@code one})
 * or by eight threads released together ({@code together}). It prints what each task gives, in the
 * order of the tasks.
 */
final class ThreadsStartChild {

    private ThreadsStartChild() {}

    private static List<Callable<String>> tasks() {
        List<Callable<String>> tasks = new ArrayList<>();
        tasks.add(() -> ChannelText.dump(new SkyFrame().convert(galactic(), "")));
        tasks.add(() -> ChannelText.dump(ThreadsTest.readHeader()));
        tasks.add(() -> {
            Rectangle2D.Float box = new Rectangle2D.Float(0, 0, 1, 1);
            Plot plot = new Plot(new Frame(2), box, new double[] {0.0, 0.0, 1.0, 1.0});
            return ChannelText.dump(plot);
        });
        tasks.add(() -> {
            TimeFrame tt = new TimeFrame();
            tt.setTimeScale("TT");
            return ChannelText.dump(new TimeFrame().convert(tt, ""));
        });
        tasks.add(() -> {
            MathMap map = new MathMap(1, 1, new String[] {"y = sqrt(x) + 3"}, new String[] {"x"});
            return Arrays.toString(map.tran1(2, new double[] {2.0, 3.0}, true));
        });
        tasks.add(() -> {
            Region box = new Box(new Frame(2), 1, new double[] {0.0, 0.0}, new double[] {1.0, 2.0}, null);
            return ChannelText.dump(box)
                    + Arrays.toString(box.tran2(1, new double[] {0.5}, new double[] {3.0}, true)[0]);
        });
        tasks.add(() -> {
            KeyMap km = new KeyMap();
            km.mapPut0D("pi", Math.PI, "a number");
            return ChannelText.dump(km) + km.mapGet0C("pi");
        });
        tasks.add(
                () -> ChannelText.dump(ChannelText.read(" Begin UnitMap\n    Nin = 2\n IsA Mapping\n End UnitMap\n")));
        return tasks;
    }

    private static SkyFrame galactic() {
        SkyFrame sky = new SkyFrame();
        sky.setSystem("Galactic");
        return sky;
    }

    /**
     * Runs the tasks and prints their results.
     *
     * @param args {@code one} or {@code together}
     * @throws Exception if a task fails
     */
    // The parent process reads the results from standard output.
    @SuppressWarnings("PMD.SystemPrintln")
    public static void main(String[] args) throws Exception {
        List<Callable<String>> tasks = tasks();
        boolean together = "together".equals(args[0]);
        CyclicBarrier start = new CyclicBarrier(together ? tasks.size() : 1);
        List<FutureTask<String>> runs = new ArrayList<>();
        for (Callable<String> task : tasks) {
            FutureTask<String> run = new FutureTask<>(() -> {
                start.await();
                return task.call();
            });
            runs.add(run);
            if (together) {
                new Thread(run).start();
            } else {
                run.run();
            }
        }
        for (FutureTask<String> run : runs) {
            System.out.println(run.get());
        }
    }
}
