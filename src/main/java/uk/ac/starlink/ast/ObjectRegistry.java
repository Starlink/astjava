package uk.ac.starlink.ast;

/**
 * Makes an Object from its description, choosing the loading constructor by class name, as C's
 * {@code astGetLoader} (loader.c) chooses the loader.
 *
 * <p>Ported from Rust {@code serial/mod.rs} ({@code any_object_from_node}).
 */
final class ObjectRegistry {

    /** A loading constructor: makes an Object of one class from its description. */
    @FunctionalInterface
    interface Loader {

        /** The Object {@code node} describes. */
        AstObject load(NativeNode node);
    }

    private ObjectRegistry() {}

    /**
     * The loading constructor of the class called {@code className}, as C's {@code astGetLoader}
     * gives a class's loader, or null if this library cannot load that class.
     */
    static Loader loader(String className) {
        switch (className) {
            case "Axis":
                return Axis::new;
            case "Box":
                return Box::new;
            case "Channel":
                return Channel::new;
            case "ChebyMap":
                return ChebyMap::new;
            case "Circle":
                return Circle::new;
            case "CmpFrame":
                return CmpFrame::new;
            case "CmpMap":
                return CmpMap::new;
            case "CmpRegion":
                return CmpRegion::new;
            case "DSBSpecFrame":
                return DSBSpecFrame::new;
            case "DssMap":
                return DssMap::new;
            case "Ellipse":
                return Ellipse::new;
            case "FitsChan":
                return FitsChan::new;
            case "FitsTable":
                return FitsTable::new;
            case "FluxFrame":
                return FluxFrame::new;
            case "Frame":
                return Frame::new;
            case "FrameSet":
                return FrameSet::new;
            case "GrismMap":
                return GrismMap::new;
            case "Interval":
                return Interval::new;
            case "IntraMap":
                return IntraMap::new;
            case "KeyMap":
                return KeyMap::new;
            case "LutMap":
                return LutMap::new;
            case "MathMap":
                return MathMap::new;
            case "MatrixMap":
                return MatrixMap::new;
            case "Moc":
                return Moc::new;
            case "MocChan":
                return MocChan::new;
            case "NormMap":
                return NormMap::new;
            case "NullRegion":
                return NullRegion::new;
            case "PcdMap":
                return PcdMap::new;
            case "PermMap":
                return PermMap::new;
            case "Plot":
                return Plot::new;
            case "Plot3D":
                return Plot3D::new;
            case "PointList":
                return PointList::new;
            case "PointSet":
                return PointSet::new;
            case "PolyMap":
                return PolyMap::new;
            case "Polygon":
                return Polygon::new;
            case "Prism":
                return Prism::new;
            case "RateMap":
                return RateMap::new;
            case "SelectorMap":
                return SelectorMap::new;
            case "ShiftMap":
                return ShiftMap::new;
            case "SkyAxis":
                return SkyAxis::new;
            case "SkyFrame":
                return SkyFrame::new;
            case "SlaMap":
                return SlaMap::new;
            case "SpecFluxFrame":
                return SpecFluxFrame::new;
            case "SpecFrame":
                return SpecFrame::new;
            case "SpecMap":
                return SpecMap::new;
            case "SphMap":
                return SphMap::new;
            case "SplineMap":
                return SplineMap::new;
            case "StcCatalogEntryLocation":
                return StcCatalogEntryLocation::new;
            case "StcObsDataLocation":
                return StcObsDataLocation::new;
            case "StcResourceProfile":
                return StcResourceProfile::new;
            case "StcsChan":
                return StcsChan::new;
            case "StcSearchLocation":
                return StcSearchLocation::new;
            case "SwitchMap":
                return SwitchMap::new;
            case "Table":
                return Table::new;
            case "TimeFrame":
                return TimeFrame::new;
            case "TimeMap":
                return TimeMap::new;
            case "TranMap":
                return TranMap::new;
            case "UnitMap":
                return UnitMap::new;
            case "UnitNormMap":
                return UnitNormMap::new;
            case "WcsMap":
                return WcsMap::new;
            case "WinMap":
                return WinMap::new;
            case "XphMap":
                return XphMap::new;
            case "XmlChan":
                return XmlChan::new;
            case "YamlChan":
                return YamlChan::new;
            case "ZoomMap":
                return ZoomMap::new;
            default:
                return null;
        }
    }

    /** Whether this library can load an Object of the class called {@code className}. */
    static boolean isRegistered(String className) {
        return loader(className) != null;
    }

    /**
     * The Object {@code node} describes, once the checks it carries ({@link NativeNode#loadCheck})
     * have passed.
     *
     * @throws AstException with status {@code AST__LDERR} if the class cannot be loaded here, or
     *     the error of a check or of loading it
     */
    static AstObject load(NativeNode node) {
        if (node.loadCheck != null) {
            node.loadCheck.run();
        }
        Loader loader = loader(node.className);
        if (loader == null) {
            if ("Stc".equals(node.className)) {
                // C reads an Stc of the class Stc itself (astLoadStc); jniast's Stc is abstract.
                throw Ast.err(
                        AstException.AST__LDERR,
                        "astLoadStc(Stc): An Object of the abstract class Stc cannot be read; only its "
                                + "subclasses can.");
            }
            throw Ast.err(AstException.AST__LDERR, "unknown AST class: " + node.className);
        }
        return loader.load(node);
    }

    /**
     * The Object {@code node} describes, which is the value of item {@code key} of another
     * Object's description. C loads such an Object while it reads the outer one, and when the
     * load fails adds "Failed to read the "key" Object value." to the error, once, for the
     * innermost such Object (channel.c:2929, 2947-2953); a description read from a stream gets
     * that message here.
     *
     * @throws AstException with status {@code AST__LDERR} if the class cannot be loaded here, or
     *     the error of loading it
     */
    static AstObject loadNested(NativeNode node, String key) {
        NativeNode.Progress progress = node.progress;
        if (progress == null) {
            return load(node);
        }
        progress.nestedMsg = false;
        try {
            return load(node);
        } catch (AstException e) {
            if (progress.nestedMsg) {
                throw e;
            }
            progress.nestedMsg = true;
            throw Ast.withContext(e, "Failed to read the \"" + CScan.toLower(key) + "\" Object value.");
        }
    }
}
