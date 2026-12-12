package uk.ac.starlink.ast;

import java.util.List;
import uk.ac.starlink.ast.internal.pal.Pal;

/**
 * The readers of the STC-X elements that describe a Region (Rust {@code
 * channel/xmlchan/ivoa/regions.rs}): the shapes ({@code AllSky}, {@code Circle}, {@code Ellipse},
 * {@code Polygon}, {@code Box}, {@code Convex}), their combinations ({@code Intersection}, {@code
 * Union}, {@code Negation}), and the intervals on the axes of each kind of coordinate ({@code
 * Sphere}, {@code PositionInterval}, {@code TimeInterval}, {@code SpectralInterval} and {@code
 * RedshiftInterval}).
 *
 * <p>Each reader makes its Region in the Frame it is given, or in a copy of it with the units the
 * element gives. The Frame takes those units, and the System the element implies, when it has none
 * of its own; when it has some, the Region is mapped into them. So a reader changes the Frame it is
 * given, and the readers of {@code AstroCoordArea}, which hand each reader a component of one
 * compound Frame, leave that Frame with what the elements gave.
 */
// C: xmlchan.c. One method here for each C reader, of the same name; the ranges are on each method.
//
// C sets the Unit, System and Title of a Region with the protected astSetUnit, astSetSystem and
// astSetTitle, which set the attribute on its FrameSet with the public astSet and so remap the
// Region; Region.setUnit, setSystem and setTitle do that for a Region whose Adaptive is set, as it
// is for every Region a reader makes.
//
// A reader's Report( FAILURE ) is a throw of chan.fail(..): C goes on with the status set, and every
// later call is then a no-op, so the first failure is the one reported either way.
//
// C makes its shapes with the public astCircle, astEllipse and astBox, which refuse only a value
// equal to AST__BAD; the readers call the internal constructors that do the same.
final class IvoaRegions {

    /** The names of the elements that describe a Region, as one set of names for {@link IvoaReader#scanIvoaElement}. */
    // C: xmlchan.c:11003-11004, :5182-5183, :5720-5721 and :11786-11787.
    private static final String REGION_NAMES = "Intersection|Union|Negation|AllSky|Circle|Ellipse|Polygon|Convex|Box";

    /** The size of the buffers C formats its report messages into. */
    private static final int BUFF_LEN = 200;

    private IvoaRegions() {}

    /**
     * The {@code unit} attribute of {@code elem}.
     *
     * @throws AstException with status {@code AST__BADIN} when {@code elem} has none
     */
    // C: the astXmlGetAttributeValue( elem, "unit" ) and FAILURE report that most readers open with,
    // e.g. xmlchan.c:2599-2603.
    private static String unitAttribute(XmlChan chan, XmlElement elem) {
        String unit = elem.attribute("unit");
        if (unit == null) {
            throw chan.fail(elem, "contains no unit attribute");
        }
        return unit;
    }

    /**
     * {@code vals} converted from the units {@code unit} to radians.
     *
     * @throws AstException with status {@code AST__BADIN} when {@code unit} cannot be converted to
     *     radians, and the errors of the conversion
     */
    // C: the astUnitMapper( unit, "rad", NULL, NULL ) and astTran1 that the readers apply in a
    // SkyFrame, e.g. xmlchan.c:2622-2628.
    private static double[] toRadians(XmlChan chan, XmlElement elem, String unit, double[] vals) {
        Mapping map = Units.unitMapper(unit, "rad");
        if (map == null) {
            throw chan.fail(elem, "contains unusable units");
        }
        return map.tran1(vals.length, vals, true);
    }

    /** A copy of {@code frm} with the Unit of each of its first {@code naxes} axes set to {@code unit}. */
    // C: cfrm = astCopy( frm ) and astSetUnit( cfrm, i, unit ) for each axis.
    private static Frame withUnits(Frame frm, String unit, int naxes) {
        Frame cfrm = (Frame) frm.copy();
        for (int axis = 1; axis <= naxes; axis++) {
            cfrm.setUnit(axis, unit);
        }
        return cfrm;
    }

    /**
     * Brings the units of {@code region}, made with the units {@code unit} on its first {@code naxes}
     * axes, into those of {@code frm}: each axis of {@code frm} with a Unit set that differs from
     * {@code unit} is given to {@code region}, which is remapped into it, and each axis of {@code frm}
     * with no Unit set takes {@code unit}.
     */
    // C: the loop over the axes that ends most readers, e.g. xmlchan.c:2662-2669 and :2812-2819.
    private static void adoptUnits(Frame frm, Region region, String unit, int naxes) {
        for (int axis = 1; axis <= naxes; axis++) {
            if (frm.testUnit(axis)) {
                String funit = frm.getUnit(axis);
                if (!funit.equals(unit)) {
                    region.setUnit(axis, funit);
                }
            } else {
                frm.setUnit(axis, unit);
            }
        }
    }

    /** A negated NullRegion in {@code frame}: the Region of every point in it. */
    // C: astNullRegion( frm, NULL, "negated=1", status ).
    private static Region everywhere(Frame frame) {
        NullRegion result = new NullRegion(frame, null);
        result.setNegated(true);
        return result;
    }

    /**
     * The Region of an Interval from {@code lbnd} to {@code ubnd} in {@code frame}, or of all of
     * {@code frame} when every limit is bad.
     */
    // C: the astInterval or astNullRegion choice of the interval readers, e.g. xmlchan.c:3227-3232.
    private static Region intervalOrEverywhere(Frame frame, double[] lbnd, double[] ubnd) {
        boolean any = false;
        for (double v : lbnd) {
            any |= v != AstObject.AST__BAD;
        }
        for (double v : ubnd) {
            any |= v != AstObject.AST__BAD;
        }
        return any ? new Interval(frame, lbnd, ubnd, null) : everywhere(frame);
    }

    /**
     * The Region an element describing one, {@code Intersection}, {@code Union}, {@code Negation},
     * {@code AllSky}, {@code Circle}, {@code Ellipse}, {@code Polygon}, {@code Box} or {@code
     * Convex}, gives in {@code frm}.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param frm the Frame of the Region
     * @return the Region
     * @throws AstException with status {@code AST__INTER} for an element of any other name, and the
     *     errors of the element's reader
     */
    // C: xmlchan.c RegionReader (:8807-8899).
    static Region regionReader(XmlChan chan, XmlElement elem, Frame frm) {
        String name = elem.name;
        switch (name) {
            case "Intersection":
                return intersectionReader(chan, elem, frm);
            case "Union":
                return unionReader(chan, elem, frm);
            case "Negation":
                return negationReader(chan, elem, frm);
            case "AllSky":
                return allSkyReader(chan, elem, frm);
            case "Circle":
                return circleReader(chan, elem, frm);
            case "Ellipse":
                return ellipseReader(chan, elem, frm);
            case "Polygon":
                return polygonReader(chan, elem, frm);
            case "Box":
                return boxReader(chan, elem, frm);
            case "Convex":
                return convexReader(chan, elem, frm);
            default:
                throw Ast.err(
                        AstException.AST__INTER,
                        "RegionReader(XmlChan): Does not yet support \"" + name
                                + "\" regions (internal AST programming error).");
        }
    }

    /**
     * The Region a {@code Region} element gives in {@code frm}: that of the one element describing a
     * Region it holds.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param frm the Frame of the Region
     * @return the Region
     * @throws AstException with status {@code AST__BADIN} when it does not hold exactly one, and the
     *     errors of {@link #regionReader}
     */
    // C: xmlchan.c StcRegionReader (:10948-11025).
    static Region stcRegionReader(XmlChan chan, XmlElement elem, Frame frm) {
        IvoaScan scan =
                IvoaReader.scanIvoaElement(chan, elem, new String[] {REGION_NAMES}, new int[] {1}, new int[] {1});
        return regionReader(chan, scan.get(0).get(0), frm);
    }

    /**
     * The Region an {@code AllSky} element gives: every point of {@code frm}, with the element's fill
     * factor.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param frm the Frame of the Region
     * @return the Region
     * @throws AstException the errors of {@link IvoaReader#fillAndLims}
     */
    // C: xmlchan.c AllSkyReader (:498-561).
    static Region allSkyReader(XmlChan chan, XmlElement elem, Frame frm) {
        Region result = everywhere(frm);
        IvoaReader.fillAndLims(chan, elem, result);
        return result;
    }

    /**
     * The Region a {@code Box} element gives: the Polygon of the four corners of the box of its
     * {@code Center} and {@code Size}.
     *
     * <p>In a SkyFrame the corners go round from the one with the lowest axis values, in radians; in
     * any other Frame they go round the other way from the corner with the highest first and lowest
     * second axis value, and {@code frm} takes the element's units on any axis without a Unit.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param frm the Frame of the Region
     * @return the Region
     * @throws AstException with status {@code AST__BADIN} for a missing {@code Center}, {@code Size}
     *     or {@code unit}, and for units that do not convert to radians in a SkyFrame, and the errors
     *     of the values and of making the Polygon
     */
    // C: xmlchan.c BoxReader (:2511-2689). Outside a SkyFrame C makes a copy of frm with the
    // element's units and then makes the Polygon in frm, not in the copy, so the copy has no effect
    // beyond the errors of setting its units, which are kept (Rust's docs/issues/c-library-quirks.md;
    // Rust leaves the copy out).
    static Region boxReader(XmlChan chan, XmlElement elem, Frame frm) {
        IvoaScan scan = IvoaReader.scanIvoaElement(
                chan, elem, new String[] {"Center", "Size"}, new int[] {1, 1}, new int[] {1, 1});
        double[] cen = new double[2];
        IvoaReader.elemListD(chan, scan.get(0).get(0), cen);
        double[] size = new double[2];
        IvoaReader.elemListD(chan, scan.get(1).get(0), size);
        String unit = unitAttribute(chan, elem);

        Region result;
        double[] x = new double[4];
        double[] y = new double[4];
        if (frm instanceof SkyFrame) {
            // x then y, anti-clockwise from the corner of the lowest values.
            x[3] = cen[0] + 0.5 * size[0];
            y[3] = cen[1] - 0.5 * size[1];
            x[2] = cen[0] + 0.5 * size[0];
            y[2] = cen[1] + 0.5 * size[1];
            x[1] = cen[0] - 0.5 * size[0];
            y[1] = cen[1] + 0.5 * size[1];
            x[0] = cen[0] - 0.5 * size[0];
            y[0] = cen[1] - 0.5 * size[1];
            double[] pos = toRadians(chan, elem, unit, concat(x, y));
            result = new Polygon(frm, 4, slice(pos, 0, 4), slice(pos, 4, 4), null);
        } else {
            x[0] = cen[0] + 0.5 * size[0];
            y[0] = cen[1] - 0.5 * size[1];
            x[1] = cen[0] + 0.5 * size[0];
            y[1] = cen[1] + 0.5 * size[1];
            x[2] = cen[0] - 0.5 * size[0];
            y[2] = cen[1] + 0.5 * size[1];
            x[3] = cen[0] - 0.5 * size[0];
            y[3] = cen[1] - 0.5 * size[1];
            withUnits(frm, unit, 2);
            result = new Polygon(frm, 4, x, y, null);
            adoptUnits(frm, result, unit, 2);
        }
        IvoaReader.fillAndLims(chan, elem, result);
        return result;
    }

    /** The values of {@code a} followed by those of {@code b}, as C's x and y halves of one array. */
    private static double[] concat(double[] a, double[] b) {
        double[] result = new double[a.length + b.length];
        System.arraycopy(a, 0, result, 0, a.length);
        System.arraycopy(b, 0, result, a.length, b.length);
        return result;
    }

    /** The {@code n} values of {@code a} from index {@code from}. */
    private static double[] slice(double[] a, int from, int n) {
        double[] result = new double[n];
        System.arraycopy(a, from, result, 0, n);
        return result;
    }

    /**
     * The Region a {@code Circle} element gives: the Circle of its {@code Center} and {@code Radius},
     * in radians in a SkyFrame and otherwise in a copy of {@code frm} with the element's units, which
     * {@code frm} takes on any axis without a Unit.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param frm the Frame of the Region
     * @return the Region
     * @throws AstException with status {@code AST__BADIN} for a missing {@code Center}, {@code
     *     Radius} or {@code unit}, and for units that do not convert to radians in a SkyFrame, and the
     *     errors of the values and of making the Circle
     */
    // C: xmlchan.c CircleReader (:2690-2840). C applies the unit Mapping to the centre and radius in
    // place, which since 25a8d20c gives the values an out-of-place transformation gives;
    // Mapping.tran1 returns new arrays.
    static Region circleReader(XmlChan chan, XmlElement elem, Frame frm) {
        IvoaScan scan = IvoaReader.scanIvoaElement(
                chan, elem, new String[] {"Radius", "Center"}, new int[] {1, 1}, new int[] {1, 1});
        double[] rad = {IvoaReader.elemValueD(chan, scan.get(0).get(0), 0.0)};
        double[] cen = new double[2];
        IvoaReader.elemListD(chan, scan.get(1).get(0), cen);
        String unit = unitAttribute(chan, elem);

        Region result;
        if (frm instanceof SkyFrame) {
            cen = toRadians(chan, elem, unit, cen);
            rad = toRadians(chan, elem, unit, rad);
            result = Circle.internal(frm, 1, cen, rad, null);
        } else {
            Frame cfrm = withUnits(frm, unit, 2);
            result = Circle.internal(cfrm, 1, cen, rad, null);
            adoptUnits(frm, result, unit, 2);
        }
        IvoaReader.fillAndLims(chan, elem, result);
        return result;
    }

    /**
     * The Region a {@code Constraint} element of a {@code Convex} gives in the SkyFrame {@code frm}:
     * the Circle centred on the direction of its {@code Vector}, whose radius is the arc cosine of
     * its {@code Offset}.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param frm the Frame of the Region, whose Unit is assumed to be radians
     * @return the Region
     * @throws AstException with status {@code AST__BADIN} for a missing {@code Vector} or {@code
     *     Offset}, and the errors of the values and of making the Circle
     */
    // C: xmlchan.c ConstraintReader (:2908-3004).
    static Region constraintReader(XmlChan chan, XmlElement elem, Frame frm) {
        IvoaScan scan = IvoaReader.scanIvoaElement(
                chan, elem, new String[] {"Vector", "Offset"}, new int[] {1, 1}, new int[] {1, 1});
        double[] vec = {1.0, 0.0, 0.0};
        IvoaReader.elemListD(chan, scan.get(0).get(0), vec);
        double[] cen = Pal.dcc2s(vec);
        double rad = Math.acos(IvoaReader.elemValueD(chan, scan.get(1).get(0), 1.0));
        Region result = Circle.internal(frm, 1, cen, new double[] {rad}, null);
        IvoaReader.fillAndLims(chan, elem, result);
        return result;
    }

    /**
     * The Region a {@code Convex} element gives: the intersection of the Circles of its {@code
     * Constraint} elements, nested from the left.
     *
     * <p>A {@code unit} attribute is reported as a warning, as the constraints are on the unit
     * sphere. In a SkyFrame the Circles are in a copy of {@code frm} in radians; in any other Frame
     * the Region is mapped into the Units {@code frm} has set.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param frm the Frame of the Region
     * @return the Region
     * @throws AstException with status {@code AST__BADIN} for an element with no {@code Constraint},
     *     and the errors of {@link #constraintReader} and of combining the Circles
     */
    // C: xmlchan.c ConvexReader (:3005-3127). Outside a SkyFrame C clones frm.
    static Region convexReader(XmlChan chan, XmlElement elem, Frame frm) {
        IvoaScan scan = IvoaReader.scanIvoaElement(
                chan, elem, new String[] {"Constraint"}, new int[] {1}, new int[] {Integer.MAX_VALUE});
        if (elem.attribute("unit") != null) {
            chan.report(elem, IvoaReader.Severity.WARNING, "contains unnecessary unit attribute");
        }
        boolean issky = frm instanceof SkyFrame;
        Frame cfrm = issky ? withUnits(frm, "rad", 2) : frm;
        List<XmlElement> constraints = scan.get(0);
        Region result = constraintReader(chan, constraints.get(0), cfrm);
        for (int i = 1; i < constraints.size(); i++) {
            Region reg = constraintReader(chan, constraints.get(i), cfrm);
            result = new CmpRegion(result, reg, CmpRegion.AST__AND);
        }
        if (!issky) {
            for (int axis = 1; axis <= 2; axis++) {
                if (frm.testUnit(axis)) {
                    result.setUnit(axis, frm.getUnit(axis));
                }
            }
        }
        IvoaReader.fillAndLims(chan, elem, result);
        return result;
    }

    /**
     * The Region a {@code Coord2VecInterval} element gives on the two axes of {@code frm}, its {@code
     * LoLimit2Vec} and {@code HiLimit2Vec} in the units {@code unit}: an Interval, or all of the
     * Frame when it has neither limit.
     *
     * <p>In a SkyFrame the limits are converted to radians; in any other Frame the Region is made in
     * a copy of {@code frm} with {@code unit} on its first axis, and {@code frm} takes {@code unit} on
     * its first axis if it has no Unit there.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param unit the units of the limits
     * @param frm the Frame of the Region
     * @return the Region
     * @throws AstException with status {@code AST__BADIN} for units that do not convert to radians
     *     in a SkyFrame, and the errors of the values and of making the Region
     */
    // C: xmlchan.c Coord2VecIntervalReader (:3128-3280). Outside a SkyFrame C gives the unit to the
    // first axis only (Rust's docs/issues/c-library-quirks.md).
    static Region coord2VecIntervalReader(XmlChan chan, XmlElement elem, String unit, Frame frm) {
        IvoaScan scan = IvoaReader.scanIvoaElement(
                chan, elem, new String[] {"LoLimit2Vec", "HiLimit2Vec"}, new int[] {0, 0}, new int[] {1, 1});
        double[] lolimit = {AstObject.AST__BAD, AstObject.AST__BAD};
        if (scan.count(0) > 0) {
            IvoaReader.elemListD(chan, scan.get(0).get(0), lolimit);
        }
        double[] hilimit = {AstObject.AST__BAD, AstObject.AST__BAD};
        if (scan.count(1) > 0) {
            IvoaReader.elemListD(chan, scan.get(1).get(0), hilimit);
        }
        Region result;
        if (frm instanceof SkyFrame) {
            lolimit = toRadians(chan, elem, unit, lolimit);
            hilimit = toRadians(chan, elem, unit, hilimit);
            result = intervalOrEverywhere(frm, lolimit, hilimit);
        } else {
            Frame cfrm = withUnits(frm, unit, 1);
            result = intervalOrEverywhere(cfrm, lolimit, hilimit);
            adoptUnits(frm, result, unit, 1);
        }
        IvoaReader.fillAndLims(chan, elem, result);
        return result;
    }

    /**
     * The Region a {@code Coord3VecInterval} element gives on the three axes of {@code frm}, its
     * {@code LoLimit3Vec} and {@code HiLimit3Vec} in the units {@code unit}: an Interval, or all of
     * the Frame when it has neither limit, made in a copy of {@code frm} with {@code unit} on its
     * first axis; {@code frm} takes {@code unit} on its first axis if it has no Unit there.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param unit the units of the limits
     * @param frm the Frame of the Region
     * @return the Region
     * @throws AstException the errors of the values and of making the Region
     */
    // C: xmlchan.c Coord3VecIntervalReader (:3281-3407), which gives the unit to the first axis only
    // (Rust's docs/issues/c-library-quirks.md).
    static Region coord3VecIntervalReader(XmlChan chan, XmlElement elem, String unit, Frame frm) {
        IvoaScan scan = IvoaReader.scanIvoaElement(
                chan, elem, new String[] {"LoLimit3Vec", "HiLimit3Vec"}, new int[] {0, 0}, new int[] {1, 1});
        double[] lolimit = {AstObject.AST__BAD, AstObject.AST__BAD, AstObject.AST__BAD};
        if (scan.count(0) > 0) {
            IvoaReader.elemListD(chan, scan.get(0).get(0), lolimit);
        }
        double[] hilimit = {AstObject.AST__BAD, AstObject.AST__BAD, AstObject.AST__BAD};
        if (scan.count(1) > 0) {
            IvoaReader.elemListD(chan, scan.get(1).get(0), hilimit);
        }
        Frame cfrm = withUnits(frm, unit, 1);
        Region result = intervalOrEverywhere(cfrm, lolimit, hilimit);
        adoptUnits(frm, result, unit, 1);
        IvoaReader.fillAndLims(chan, elem, result);
        return result;
    }

    /**
     * The Region a {@code CoordScalarInterval} element gives on the one axis of {@code frm}, its
     * {@code LoLimit} and {@code HiLimit} in the units {@code unit}: an Interval, or all of the Frame
     * when it has neither limit, made in a copy of {@code frm} with {@code unit}; {@code frm} takes
     * {@code unit} if it has no Unit.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param unit the units of the limits
     * @param frm the Frame of the Region
     * @return the Region
     * @throws AstException the errors of the values and of making the Region
     */
    // C: xmlchan.c CoordScalarIntervalReader (:3408-3524).
    static Region coordScalarIntervalReader(XmlChan chan, XmlElement elem, String unit, Frame frm) {
        double[][] limits = scalarLimits(chan, elem);
        Frame cfrm = withUnits(frm, unit, 1);
        Region result = intervalOrEverywhere(cfrm, limits[0], limits[1]);
        adoptUnits(frm, result, unit, 1);
        IvoaReader.fillAndLims(chan, elem, result);
        return result;
    }

    /**
     * The {@code LoLimit} and {@code HiLimit} of {@code elem}, each bad when the element has none, as
     * one-element arrays.
     */
    // C: the scan and ElemValueD calls that open CoordScalarIntervalReader (:3470-3483),
    // SpectralIntervalReader (:10297-10310) and RedshiftIntervalReader (:8318-8331).
    private static double[][] scalarLimits(XmlChan chan, XmlElement elem) {
        IvoaScan scan = IvoaReader.scanIvoaElement(
                chan, elem, new String[] {"LoLimit", "HiLimit"}, new int[] {0, 0}, new int[] {1, 1});
        double lolimit =
                scan.count(0) > 0 ? IvoaReader.elemValueD(chan, scan.get(0).get(0), 0.0) : AstObject.AST__BAD;
        double hilimit =
                scan.count(1) > 0 ? IvoaReader.elemValueD(chan, scan.get(1).get(0), 0.0) : AstObject.AST__BAD;
        return new double[][] {{lolimit}, {hilimit}};
    }

    /**
     * The Region an {@code Ellipse} element gives: the Ellipse of its {@code Center}, {@code Radius}
     * and {@code MinorRadius}, and of its {@code PosAngle}, in radians in a SkyFrame and otherwise in
     * a copy of {@code frm} with the element's units, which {@code frm} takes on any axis without a
     * Unit.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param frm the Frame of the Region
     * @return the Region
     * @throws AstException with status {@code AST__BADIN} for a missing sub-element or {@code unit},
     *     and for units that do not convert to radians in a SkyFrame, and the errors of the values
     *     and of making the Ellipse
     */
    // C: xmlchan.c EllipseReader (:3736-3901).
    static Region ellipseReader(XmlChan chan, XmlElement elem, Frame frm) {
        String[] names = {"Radius", "Center", "MinorRadius", "PosAngle"};
        IvoaScan scan = IvoaReader.scanIvoaElement(chan, elem, names, new int[] {1, 1, 1, 1}, new int[] {1, 1, 1, 1});
        double[] rad = new double[2];
        rad[0] = IvoaReader.elemValueD(chan, scan.get(0).get(0), 0.0);
        rad[1] = IvoaReader.elemValueD(chan, scan.get(2).get(0), 0.0);
        double[] cen = new double[2];
        IvoaReader.elemListD(chan, scan.get(1).get(0), cen);
        double pa = IvoaCoords.posAngleReader(chan, scan.get(3).get(0));
        String unit = unitAttribute(chan, elem);

        Region result;
        if (frm instanceof SkyFrame) {
            cen = toRadians(chan, elem, unit, cen);
            rad = toRadians(chan, elem, unit, rad);
            result = Ellipse.internal(frm, 1, cen, rad, new double[] {pa}, null);
        } else {
            Frame cfrm = withUnits(frm, unit, 2);
            result = Ellipse.internal(cfrm, 1, cen, rad, new double[] {pa}, null);
            adoptUnits(frm, result, unit, 2);
        }
        IvoaReader.fillAndLims(chan, elem, result);
        return result;
    }

    /**
     * The Region an {@code Intersection} element gives: the intersection of the Regions of the two
     * or more elements describing a Region it holds, nested from the left.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param frm the Frame of the Region
     * @return the Region
     * @throws AstException with status {@code AST__BADIN} when it holds fewer than two, and the errors
     *     of {@link #regionReader} and of combining the Regions
     */
    // C: xmlchan.c IntersectionReader (:5124-5216).
    static Region intersectionReader(XmlChan chan, XmlElement elem, Frame frm) {
        return combined(chan, elem, frm, CmpRegion.AST__AND);
    }

    /**
     * The Region a {@code Union} element gives: the union of the Regions of the two or more elements
     * describing a Region it holds, nested from the left.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param frm the Frame of the Region
     * @return the Region
     * @throws AstException with status {@code AST__BADIN} when it holds fewer than two, and the errors
     *     of {@link #regionReader} and of combining the Regions
     */
    // C: xmlchan.c UnionReader (:11728-11820).
    static Region unionReader(XmlChan chan, XmlElement elem, Frame frm) {
        return combined(chan, elem, frm, CmpRegion.AST__OR);
    }

    /** The Regions of the members of {@code elem}, nested from the left in CmpRegions of {@code oper}. */
    // C: the bodies of IntersectionReader (:5182-5204) and UnionReader (:11786-11808), which differ
    // only in the operator.
    private static Region combined(XmlChan chan, XmlElement elem, Frame frm, int oper) {
        IvoaScan scan = IvoaReader.scanIvoaElement(
                chan, elem, new String[] {REGION_NAMES}, new int[] {2}, new int[] {Integer.MAX_VALUE});
        List<XmlElement> members = scan.get(0);
        Region result = regionReader(chan, members.get(0), frm);
        for (int i = 1; i < members.size(); i++) {
            Region reg = regionReader(chan, members.get(i), frm);
            result = new CmpRegion(result, reg, oper);
        }
        IvoaReader.fillAndLims(chan, elem, result);
        return result;
    }

    /**
     * The Region a {@code Negation} element gives: the negation of the Region of the one element
     * describing a Region it holds.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param frm the Frame of the Region
     * @return the Region
     * @throws AstException with status {@code AST__BADIN} when it does not hold exactly one, and the
     *     errors of {@link #regionReader}
     */
    // C: xmlchan.c NegationReader (:5665-5746).
    static Region negationReader(XmlChan chan, XmlElement elem, Frame frm) {
        IvoaScan scan =
                IvoaReader.scanIvoaElement(chan, elem, new String[] {REGION_NAMES}, new int[] {1}, new int[] {1});
        Region result = regionReader(chan, scan.get(0).get(0), frm);
        result.negate();
        IvoaReader.fillAndLims(chan, elem, result);
        return result;
    }

    /**
     * The Region a {@code Polygon} element gives: a Polygon through its {@code Vertex} elements, or a
     * Box when there are four whose edges each keep one axis constant (in a SkyFrame, an edge ending
     * at a vertex with a {@code SmallCircle} keeps the latitude constant).
     *
     * <p>In a SkyFrame the values are converted to radians; in any other Frame the Region is made in
     * a copy of {@code frm} with the element's units, which {@code frm} takes on any axis without a
     * Unit.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param frm the Frame of the Region
     * @return the Region
     * @throws AstException with status {@code AST__BADIN} for an element with no {@code Vertex} or no
     *     {@code unit}, and for units that do not convert to radians in a SkyFrame, and the errors of
     *     {@link #vertexReader} and of making the Region
     */
    // C: xmlchan.c PolygonReader (:6197-6449). C's small array is not initialised; it is read only
    // for four vertices, which set all of it.
    static Region polygonReader(XmlChan chan, XmlElement elem, Frame frm) {
        IvoaScan scan = IvoaReader.scanIvoaElement(
                chan, elem, new String[] {"Vertex"}, new int[] {1}, new int[] {Integer.MAX_VALUE});
        boolean isSky = frm instanceof SkyFrame;
        // C's astGetLonAxis is 0-based.
        int axlon = isSky ? ((SkyFrame) frm).getLonAxis() - 1 : -1;
        String unit = unitAttribute(chan, elem);

        List<XmlElement> vertices = scan.get(0);
        int nv = vertices.size();
        double[] pos = new double[2 * nv];
        int[] small = new int[4];
        for (int i = 0; i < nv; i++) {
            double[] v = vertexReader(chan, vertices.get(i));
            small[i % 4] = (int) v[0];
            pos[i] = v[1];
            pos[nv + i] = v[2];
        }
        if (isSky) {
            pos = toRadians(chan, elem, unit, pos);
        }
        double[] x0 = slice(pos, 0, nv);
        double[] y0 = slice(pos, nv, nv);

        boolean isBox = false;
        double[] lbnd = {x0[0], y0[0]};
        double[] ubnd = {x0[0], y0[0]};
        if (nv == 4) {
            isBox = true;
            int laxcon = 0;
            if (isSky && small[0] != 0) {
                laxcon = 1 - axlon;
            } else if (MappingHelpers.astEqual(x0[0], x0[3])) {
                laxcon = 0;
            } else if (MappingHelpers.astEqual(y0[0], y0[3])) {
                laxcon = 1;
            } else {
                isBox = false;
            }
            if (isBox) {
                for (int i = 1; i < 4; i++) {
                    int axcon;
                    if (isSky && small[i] != 0) {
                        axcon = 1 - axlon;
                    } else if (MappingHelpers.astEqual(x0[i], x0[i - 1])) {
                        axcon = 0;
                    } else if (MappingHelpers.astEqual(y0[i], y0[i - 1])) {
                        axcon = 1;
                    } else {
                        isBox = false;
                        break;
                    }
                    if (axcon != 1 - laxcon) {
                        isBox = false;
                        break;
                    }
                    if (x0[i] > ubnd[0]) {
                        ubnd[0] = x0[i];
                    } else if (x0[i] < lbnd[0]) {
                        lbnd[0] = x0[i];
                    }
                    if (y0[i] > ubnd[1]) {
                        ubnd[1] = y0[i];
                    } else if (y0[i] < lbnd[1]) {
                        lbnd[1] = y0[i];
                    }
                    laxcon = axcon;
                }
            }
        }

        Region result;
        if (isSky) {
            result = isBox ? Box.internal(frm, 1, lbnd, ubnd, null) : new Polygon(frm, nv, x0, y0, null);
        } else {
            Frame cfrm = withUnits(frm, unit, 2);
            result = isBox ? Box.internal(cfrm, 1, lbnd, ubnd, null) : new Polygon(cfrm, nv, x0, y0, null);
            adoptUnits(frm, result, unit, 2);
        }
        IvoaReader.fillAndLims(chan, elem, result);
        return result;
    }

    /**
     * The values a {@code Vertex} element of a {@code Polygon} gives: the number of {@code
     * SmallCircle} elements it holds (0 or 1), and the two axis values of its {@code Position}, bad
     * where it has none.
     *
     * <p>A {@code SmallCircle} with a {@code Pole} is reported as a warning, as AST does not support
     * poles.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @return the number of {@code SmallCircle} elements, and the two axis values
     * @throws AstException with status {@code AST__BADIN} for a vertex with no {@code Position}, and
     *     the errors of the values
     */
    // C: xmlchan.c VertexReader (:12066-12155), whose x and y are returned here after the count.
    static double[] vertexReader(XmlChan chan, XmlElement elem) {
        IvoaScan scan = IvoaReader.scanIvoaElement(
                chan, elem, new String[] {"Position", "SmallCircle"}, new int[] {1, 0}, new int[] {1, 1});
        double[] xy = {AstObject.AST__BAD, AstObject.AST__BAD};
        IvoaReader.elemListD(chan, scan.get(0).get(0), xy);
        int result = scan.count(1);
        if (result > 0 && IvoaReader.findElement(chan, scan.get(1).get(0), "Pole") != null) {
            chan.report(
                    scan.get(1).get(0),
                    IvoaReader.Severity.WARNING,
                    "contains a <Pole> tag (poles are not supported by AST)");
        }
        return new double[] {result, xy[0], xy[1]};
    }

    /**
     * The Region a {@code PositionInterval} element gives on the 1, 2 or 3 axes of {@code frm}: that
     * of its {@code CoordScalarInterval}, {@code Coord2VecInterval} or {@code Coord3VecInterval}, in
     * the units of its {@code unit} attribute.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param frm the Frame of the Region
     * @return the Region
     * @throws AstException with status {@code AST__INTER} for a Frame of more than 3 axes, {@code
     *     AST__BADIN} for a missing interval or {@code unit}, and the errors of the interval's reader
     */
    // C: xmlchan.c PositionIntervalReader (:6936-7047).
    static Region positionIntervalReader(XmlChan chan, XmlElement elem, Frame frm) {
        int ndim = frm.getNaxes();
        String name;
        switch (ndim) {
            case 1:
                name = "CoordScalarInterval";
                break;
            case 2:
                name = "Coord2VecInterval";
                break;
            case 3:
                name = "Coord3VecInterval";
                break;
            default:
                throw tooManyAxes();
        }
        IvoaScan scan = IvoaReader.scanIvoaElement(chan, elem, new String[] {name}, new int[] {1}, new int[] {1});
        String unit = unitAttribute(chan, elem);
        XmlElement interval = scan.get(0).get(0);
        switch (ndim) {
            case 1:
                return coordScalarIntervalReader(chan, interval, unit, frm);
            case 2:
                return coord2VecIntervalReader(chan, interval, unit, frm);
            case 3:
                return coord3VecIntervalReader(chan, interval, unit, frm);
            default:
                throw tooManyAxes();
        }
    }

    /** C's error for a PositionInterval in a Frame of more than 3 axes. */
    private static AstException tooManyAxes() {
        return Ast.err(
                AstException.AST__INTER,
                "PositionIntervalReader(XmlChan): Supplied Frame has more than 3 axes (internal AST programming error"
                        + " ).");
    }

    /**
     * The Region a {@code Sphere} element gives in the 3-axis {@code frm}: the Circle of its {@code
     * Center} and {@code Radius}, the radius converted from the units of its {@code radius_unit}
     * attribute to those of its {@code unit}, made in a copy of {@code frm} with those units, which
     * {@code frm} takes on any axis without a Unit.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param frm the Frame of the Region
     * @return the Region
     * @throws AstException with status {@code AST__INTER} when {@code frm} does not have 3 axes,
     *     {@code AST__BADIN} for a missing sub-element or {@code unit} and for a {@code radius_unit}
     *     that does not convert to the {@code unit}, and the errors of the values and of making the
     *     Circle
     */
    // C: xmlchan.c SphereReader (:10388-10546). The failure message is formatted into a 200-byte
    // buffer.
    static Region sphereReader(XmlChan chan, XmlElement elem, Frame frm) {
        if (frm.getNaxes() != 3) {
            throw Ast.err(
                    AstException.AST__INTER,
                    "SphereReader(XmlChan): Supplied Frame does not have 3 axes (internal AST programming error ).");
        }
        IvoaScan scan = IvoaReader.scanIvoaElement(
                chan, elem, new String[] {"Radius", "Center"}, new int[] {1, 1}, new int[] {1, 1});
        double rad = IvoaReader.elemValueD(chan, scan.get(0).get(0), 0.0);
        double[] cen = new double[3];
        IvoaReader.elemListD(chan, scan.get(1).get(0), cen);
        String unit = unitAttribute(chan, elem);
        String runit = elem.attribute("radius_unit");
        if (runit != null && !unit.equals(runit)) {
            Mapping map = Units.unitMapper(runit, unit);
            if (map == null) {
                throw chan.fail(
                        elem,
                        IvoaReader.cBuffer(
                                "has inconsistent units attributes \"" + unit + "\" and \"" + runit + "\"", BUFF_LEN));
            }
            rad = map.tran1(1, new double[] {rad}, true)[0];
        }
        Frame cfrm = withUnits(frm, unit, 3);
        Region result = Circle.internal(cfrm, 1, cen, new double[] {rad}, null);
        adoptUnits(frm, result, unit, 3);
        IvoaReader.fillAndLims(chan, elem, result);
        return result;
    }

    /**
     * The Region a {@code TimeInterval} element gives on the TimeFrame {@code frm}: an Interval from
     * its {@code StartTime} to its {@code StopTime}, or all of the Frame when it has neither.
     *
     * <p>{@code frm} takes as its Epoch the start time, or the stop time when there is no start,
     * before the Interval is made in it.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param frm the TimeFrame of the Region
     * @return the Region
     * @throws AstException the errors of {@link IvoaCoords#astronTimeReader} and of making the Region
     */
    // C: xmlchan.c TimeIntervalReader (:11200-11302). C's astSetEpoch is the protected setter, a
    // Modified Julian Date.
    static Region timeIntervalReader(XmlChan chan, XmlElement elem, TimeFrame frm) {
        IvoaScan scan = IvoaReader.scanIvoaElement(
                chan, elem, new String[] {"StartTime", "StopTime"}, new int[] {0, 0}, new int[] {1, 1});
        double start = scan.count(0) > 0
                ? IvoaCoords.astronTimeReader(chan, scan.get(0).get(0), frm)
                : AstObject.AST__BAD;
        double stop = scan.count(1) > 0
                ? IvoaCoords.astronTimeReader(chan, scan.get(1).get(0), frm)
                : AstObject.AST__BAD;
        Region result;
        if (start != AstObject.AST__BAD || stop != AstObject.AST__BAD) {
            if (start != AstObject.AST__BAD) {
                frm.setEpochMjd(IvoaCoords.makeMjd(frm, start));
            } else {
                frm.setEpochMjd(IvoaCoords.makeMjd(frm, stop));
            }
            result = new Interval(frm, new double[] {start}, new double[] {stop}, null);
        } else {
            result = everywhere(frm);
        }
        IvoaReader.fillAndLims(chan, elem, result);
        return result;
    }

    /**
     * The Region a {@code SpectralInterval} element gives on the SpecFrame {@code frm}: an Interval
     * from its {@code LoLimit} to its {@code HiLimit}, or all of the Frame when it has neither, in
     * the System its {@code unit} implies and in that unit.
     *
     * <p>The Region is made in a copy of {@code frm} with that System and unit, and is then mapped
     * into the System and Unit {@code frm} has set; {@code frm} takes each it does not have. The
     * Title of {@code frm}, if set, is kept on both.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param frm the SpecFrame of the Region
     * @return the Region
     * @throws AstException with status {@code AST__BADIN} for a missing {@code unit} and for one that
     *     is not spectral, and the errors of the values and of making the Region
     */
    // C: xmlchan.c SpectralIntervalReader (:10233-10387). C reads the Frame through an AstFrame
    // pointer; it is the spectral component of an AstroCoordSystem, so a SpecFrame here.
    static Region spectralIntervalReader(XmlChan chan, XmlElement elem, SpecFrame frm) {
        double[][] limits = scalarLimits(chan, elem);
        String unit = unitAttribute(chan, elem);
        String sys = IvoaFrames.specSys(chan, elem, unit);

        SpecFrame cfrm = (SpecFrame) frm.copy();
        String title = frm.testTitle() ? frm.getTitle() : null;
        cfrm.setSystem(sys);
        cfrm.setUnit(1, unit);
        if (title != null) {
            cfrm.setTitle(title);
        }
        Region result = intervalOrEverywhere(cfrm, limits[0], limits[1]);

        if (frm.testSystem()) {
            int fsys = frm.systemValue();
            if (fsys != frm.systemCode(sys)) {
                result.setSystem(frm.systemString(fsys));
            }
        } else {
            frm.setSystem(sys);
        }
        adoptUnits(frm, result, unit, 1);
        if (title != null) {
            result.setTitle(title);
            frm.setTitle(title);
        }
        IvoaReader.fillAndLims(chan, elem, result);
        return result;
    }

    /**
     * The Region a {@code RedshiftInterval} element gives on the redshift SpecFrame {@code frm}: an
     * Interval from its {@code LoLimit} to its {@code HiLimit}, or all of the Frame when it has
     * neither, in the units its {@code unit} and {@code vel_time_unit} attributes give.
     *
     * <p>{@code frm} takes the System those attributes imply if it has none (radio velocity with
     * both, redshift otherwise). The Region is made in a copy of {@code frm} with those units, and is
     * mapped into the Unit {@code frm} has set; {@code frm} takes the units if it has none.
     *
     * @param chan the XmlChan reading
     * @param elem the element
     * @param frm the redshift SpecFrame of the Region
     * @return the Region
     * @throws AstException with status {@code AST__BADIN} for a {@code unit} without a {@code
     *     vel_time_unit} or the other way round, and the errors of the values and of making the Region
     */
    // C: xmlchan.c RedshiftIntervalReader (:8256-8393). When frm has a System and the units are a
    // velocity, C assigns the velocity System of frm to sys, which nothing then reads; that has no
    // effect and is not done here. Without units C passes a NULL unit to astSetUnit and strcmp,
    // which is "" here, as in Rust (Rust's docs/issues/c-library-quirks.md).
    static Region redshiftIntervalReader(XmlChan chan, XmlElement elem, SpecFrame frm) {
        double[][] limits = scalarLimits(chan, elem);
        String[] units = new String[1];
        String sys = IvoaFrames.redshiftSys(chan, elem, units);
        String unit = units[0] != null ? units[0] : "";
        if (!frm.testSystem()) {
            frm.setSystem(sys);
        }
        SpecFrame cfrm = (SpecFrame) frm.copy();
        cfrm.setUnit(1, unit);
        Region result = intervalOrEverywhere(cfrm, limits[0], limits[1]);
        adoptUnits(frm, result, unit, 1);
        IvoaReader.fillAndLims(chan, elem, result);
        return result;
    }
}
