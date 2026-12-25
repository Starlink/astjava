package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.function.BiConsumer;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

/** The flags of {@code rebinSeq}, whose values are those of {@code mapping.h}. */
class RebinFlagsTest {

    private static void check(int value, BiConsumer<RebinFlags, Boolean> set, Predicate<RebinFlags> get) {
        RebinFlags flags = new RebinFlags();
        assertFalse(get.test(flags), "flag " + value + " before it is set");
        set.accept(flags, true);
        assertTrue(get.test(flags), "flag " + value);
        assertEquals(value, flags.getFlagsInt());
        set.accept(flags, false);
        assertEquals(0, flags.getFlagsInt(), "flag " + value + " cleared");
    }

    @Test
    void eachFlagHasTheValueOfC() {
        check(128, RebinFlags::setRebinInit, RebinFlags::getRebinInit);
        check(256, RebinFlags::setRebinEnd, RebinFlags::getRebinEnd);
        check(32, RebinFlags::setUseBad, RebinFlags::getUseBad);
        check(16, RebinFlags::setUseVar, RebinFlags::getUseVar);
        check(512, RebinFlags::setGenVar, RebinFlags::getGenVar);
        check(1024, RebinFlags::setVarWgt, RebinFlags::getVarWgt);
        check(4096, RebinFlags::setDisVar, RebinFlags::getDisVar);
        check(8192, RebinFlags::setNoNorm, RebinFlags::getNoNorm);
        check(16384, RebinFlags::setParWgt, RebinFlags::getParWgt);
        check(64, RebinFlags::setConserveFlux, RebinFlags::getConserveFlux);
    }

    @Test
    void theFlagsAreCombined() {
        RebinFlags flags = new RebinFlags();
        flags.setRebinInit(true);
        flags.setRebinEnd(true);
        flags.setUseBad(true);
        flags.setUseVar(true);
        flags.setGenVar(true);
        flags.setVarWgt(true);
        flags.setDisVar(true);
        flags.setNoNorm(true);
        flags.setParWgt(true);
        flags.setConserveFlux(true);
        assertEquals(128 + 256 + 32 + 16 + 512 + 1024 + 4096 + 8192 + 16384 + 64, flags.getFlagsInt());
    }

    @Test
    void theInputWeightIsOneUnlessSet() {
        RebinFlags flags = new RebinFlags();
        assertEquals(1.0, flags.getInputWeight());
        flags.setInputWeight(0.25);
        assertEquals(0.25, flags.getInputWeight());
        assertEquals(0, flags.getFlagsInt(), "the weight is not a flag");
    }
}
