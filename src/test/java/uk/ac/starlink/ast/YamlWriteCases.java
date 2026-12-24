package uk.ac.starlink.ast;

import java.io.IOException;
import java.io.UncheckedIOException;
import uk.ac.starlink.ast.testsupport.Fixtures;

/**
 * The Objects of the write oracle that are built in code, as C's probe {@code yaml_write_probe.c} builds
 * them.
 */
final class YamlWriteCases {

    private static final double[] ROTATION_MATRIX = {0.6, -0.8, 0.8, 0.6};

    private YamlWriteCases() {}

    /** The Object of the case {@code name}. */
    static AstObject built(String name) {
        if (name.startsWith("value-") && name.endsWith("-shift")) {
            return plain(new ShiftMap(new double[] {value(between(name, "value-", "-shift"))}));
        } else if (name.startsWith("value-") && name.endsWith("-matrix")) {
            double[] matrix = {value(between(name, "value-", "-matrix")), 1.0, -1.0, 2.0};
            return plain(new MatrixMap(2, 2, 0, matrix));
        } else if (name.startsWith("size-poly-")) {
            String[] parts = name.substring("size-poly-".length()).split("-dom", 2);
            StringBuilder domain = new StringBuilder("PIXEL");
            for (int i = parts.length < 2 ? 0 : Integer.parseInt(parts[1]); i > 0; i--) {
                domain.append('X');
            }
            return joined(domain.toString(), polynomial(Integer.parseInt(parts[0])));
        } else if (name.startsWith("size-chain-")) {
            return plain(chain(Integer.parseInt(name.substring("size-chain-".length()))));
        } else {
            return sequence(name);
        }
    }

    private static String between(String name, String prefix, String suffix) {
        return name.substring(prefix.length(), name.length() - suffix.length());
    }

    private static double value(String name) {
        switch (name) {
            case "bad":
                return AstObject.AST__BAD;
            case "nan":
                return Double.NaN;
            case "inf":
                return Double.POSITIVE_INFINITY;
            case "minus-inf":
                return Double.NEGATIVE_INFINITY;
            case "minus-zero":
                return -0.0;
            default:
                throw new IllegalArgumentException(name);
        }
    }

    /** {@code map} from a Frame of the Domain {@code domain} to one of WORLD. */
    private static FrameSet joined(String domain, Mapping map) {
        Frame base = new Frame(map.getNin());
        base.setDomain(domain);
        Frame current = new Frame(map.getNout());
        current.setDomain("WORLD");
        FrameSet fs = new FrameSet(base);
        fs.addFrame(FrameSet.AST__BASE, map, current);
        return fs;
    }

    static FrameSet plain(Mapping map) {
        return joined("PIXEL", map);
    }

    /** A PolyMap of one axis with {@code n} coefficients, 1.5 times their power and 0.25. */
    private static PolyMap polynomial(int n) {
        double[] coeffs = new double[3 * n];
        for (int i = 0; i < n; i++) {
            coeffs[3 * i] = 1.5 * i + 0.25;
            coeffs[3 * i + 1] = 1.0;
            coeffs[3 * i + 2] = i;
        }
        return new PolyMap(1, 1, n, coeffs, 0, new double[0]);
    }

    /** A CmpMap of {@code n} ShiftMaps and ZoomMaps in turn, each after the CmpMap of those before. */
    static Mapping chain(int n) {
        Mapping map = new ShiftMap(new double[] {0.5});
        for (int i = 1; i < n; i++) {
            map = series(map, i % 2 == 1 ? new ZoomMap(1, i + 2.0) : new ShiftMap(new double[] {i + 0.5}));
        }
        return map;
    }

    private static CmpMap series(Mapping first, Mapping second) {
        return new CmpMap(first, second, true);
    }

    private static MatrixMap rotation() {
        return new MatrixMap(2, 2, 0, ROTATION_MATRIX);
    }

    /** Writes {@code obj} and forgets what was written. */
    private static void write(AstObject obj) {
        try {
            new MemoryYamlChan().write(obj);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static AstObject sequence(String name) {
        ShiftMap shift = new ShiftMap(new double[] {1.0, 2.0});
        switch (name) {
            case "notasdf-affine-after-inverted-write": {
                CmpMap map = series(rotation(), new ShiftMap(new double[] {100.0, -50.0}));
                map.invert();
                write(map);
                map.invert();
                return map;
            }
            case "notasdf-component-after-write": {
                CmpMap affine = series(shift, rotation());
                CmpMap parallel = new CmpMap(affine, new UnitMap(1), false);
                parallel.invert();
                write(series(parallel, new ZoomMap(3, 2.0)));
                CmpMap inverse = (CmpMap) affine.copy();
                inverse.invert();
                return inverse;
            }
            case "ident-affine-after-write": {
                CmpMap affine = series(shift, rotation());
                CmpMap inverse = (CmpMap) affine.copy();
                inverse.invert();
                CmpMap kept = series(inverse, new ZoomMap(2, 2.0));
                kept.setIdent("keep");
                write(kept);
                write(series(affine, new ZoomMap(2, 3.0)));
                return kept;
            }
            case "repeated-matrixmap": {
                MatrixMap diagonal = new MatrixMap(2, 2, 1, new double[] {2.0, 3.0});
                MatrixMap inverse = (MatrixMap) diagonal.copy();
                inverse.invert();
                return series(diagonal, series(series(inverse, rotation()), shift));
            }
            case "fitswcs-imaging-inverted": {
                FrameSet fs = (FrameSet) ChannelText.read(Fixtures.read("yaml/fitswcs_imaging.native"));
                Mapping map = fs.getMapping(FrameSet.AST__BASE, FrameSet.AST__CURRENT);
                map.invert();
                return map;
            }
            default:
                throw new IllegalArgumentException(name);
        }
    }
}
