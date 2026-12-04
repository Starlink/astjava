package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * The path between two Frames of a FrameSet is found without recursion, as Rust's {@code
 * find_path} finds it, so that a dump whose nodes form a long chain gives its Mapping on a small
 * stack. The Mapping nests one CmpMap for each node on the path, and transforming it recurses as
 * deep in C and in Rust as here, which {@code docs/c-library-bugs.md} records as an open finding.
 */
class FrameSetChainTest {

    private static final long SMALL_STACK = 512 * 1024;

    /**
     * A FrameSet of two 1-axis Frames, the first at node 1 and the second at node {@code nnode},
     * each node derived from the one before by a UnitMap.
     */
    static String chain(int nnode) {
        String head = " Begin FrameSet\n IsA Mapping\n IsA Frame\n Nframe = 2\n Base = 1\n";
        head += " Currnt = 2\n"; // codespell:ignore currnt
        StringBuilder dump = new StringBuilder(head)
                .append(" Nnode = ")
                .append(nnode)
                .append("\n Nod2 = ")
                .append(nnode)
                .append('\n');
        for (int k = 2; k <= nnode; k++) {
            dump.append(" Lnk").append(k).append(" = ").append(k - 1).append('\n');
        }
        for (int f = 1; f <= 2; f++) {
            dump.append(" Frm").append(f).append(" =\n Begin Frame\n Naxes = 1\n End Frame\n");
        }
        for (int k = 2; k <= nnode; k++) {
            dump.append(" Map").append(k).append(" =\n Begin UnitMap\n Nin = 1\n IsA Mapping\n End UnitMap\n");
        }
        return dump.append(" End FrameSet\n").toString();
    }

    private static <T> T onSmallStack(Supplier<T> task) {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        Thread t = new Thread(null, () -> result.set(task.get()), "frameset chain", SMALL_STACK);
        t.setUncaughtExceptionHandler((th, e) -> thrown.set(e));
        t.start();
        try {
            t.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError("interrupted", e);
        }
        if (thrown.get() != null) {
            throw new AssertionError("the task failed with " + thrown.get(), thrown.get());
        }
        return result.get();
    }

    @Test
    void aLongChainOfNodesGivesItsMappingOnASmallStack() {
        FrameSet fs = (FrameSet) ChannelText.read(chain(20000));
        Mapping map = onSmallStack(() -> fs.getMapping(1, 2));
        assertInstanceOf(CmpMap.class, map);
        assertEquals(1, map.getNin());
        Mapping back = onSmallStack(() -> fs.getMapping(2, 1));
        assertInstanceOf(CmpMap.class, back);
    }

    /**
     * The search takes time in proportion to the number of nodes: the Mappings both ways along a
     * chain of 99999 nodes, the most an item name of eight characters can number, take well under
     * the limit, where a search that scans every link for each node visited takes about 8 s for
     * each here.
     */
    @Test
    void theLongestChainADumpCanHoldGivesItsMappingsQuickly() {
        FrameSet fs = (FrameSet) ChannelText.read(chain(99999));
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            assertEquals(1, onSmallStack(() -> fs.getMapping(1, 2)).getNin());
            assertEquals(1, onSmallStack(() -> fs.getMapping(2, 1)).getNin());
        });
    }

    @Test
    void aShortChainTransforms() {
        FrameSet fs = (FrameSet) ChannelText.read(chain(5));
        assertEquals(2.5, fs.tran1(1, new double[] {2.5}, true)[0], 0.0);
        assertEquals(-4.0, fs.tran1(1, new double[] {-4.0}, false)[0], 0.0);
    }
}
