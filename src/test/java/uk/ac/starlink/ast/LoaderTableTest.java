package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Translation of Rust {@code has_loader_knows_every_class_c_loads} (serial/mod.rs). */
class LoaderTableTest {

    /** The classes of {@code astGetLoader} (loader.c lines 131 to 200), in C's order, with Object. */
    private static final List<String> LOADED = Arrays.asList(
            "Axis",
            "Box",
            "Channel",
            "ChebyMap",
            "Circle",
            "CmpFrame",
            "CmpMap",
            "CmpRegion",
            "DSBSpecFrame",
            "DssMap",
            "Ellipse",
            "FitsChan",
            "FitsTable",
            "FluxFrame",
            "Frame",
            "FrameSet",
            "GrismMap",
            "Interval",
            "IntraMap",
            "KeyMap",
            "LutMap",
            "Mapping",
            "MathMap",
            "MatrixMap",
            "Moc",
            "MocChan",
            "NullRegion",
            "Object",
            "PcdMap",
            "PermMap",
            "Plot",
            "Plot3D",
            "PointList",
            "PointSet",
            "PolyMap",
            "Polygon",
            "Prism",
            "NormMap",
            "RateMap",
            "Region",
            "ShiftMap",
            "SkyAxis",
            "SkyFrame",
            "SlaMap",
            "SpecFluxFrame",
            "SpecFrame",
            "SpecMap",
            "SphMap",
            "SplineMap",
            "SelectorMap",
            "SwitchMap",
            "Table",
            "TimeFrame",
            "TimeMap",
            "TranMap",
            "UnitMap",
            "UnitNormMap",
            "WcsMap",
            "WinMap",
            "XmlChan",
            "YamlChan",
            "XphMap",
            "ZoomMap",
            "StcsChan",
            "Stc",
            "StcResourceProfile",
            "StcSearchLocation",
            "StcCatalogEntryLocation",
            "StcObsDataLocation");

    @Test
    void hasLoaderKnowsEveryClassCLoads() {
        assertEquals(69, LOADED.size());
        assertEquals(69, new HashSet<>(LOADED).size());
        for (String cls : LOADED) {
            assertTrue(NativeStream.hasLoader(cls), cls);
        }
        for (String name : new String[] {"Nonesuch", "_attribute", "_isa", "frame", ""}) {
            assertFalse(NativeStream.hasLoader(name), name);
        }
    }
}
