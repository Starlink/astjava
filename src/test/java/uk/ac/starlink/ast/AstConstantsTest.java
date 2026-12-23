package uk.ac.starlink.ast;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import uk.ac.starlink.ast.grf.GrfEscape;

/**
 * Tests of {@code getAstConstantI}, {@code getAstConstantD} and {@code getAstConstantC}: each name
 * in the tables of jniast's {@code AstObject.c} gives the value of the field astjava holds.
 */
class AstConstantsTest {

    /** The integer names of jniast's table, each with the value of astjava's field. */
    private static final Object[][] INTS = {
        {"AST_MAJOR_VERS", 9},
        {"AST_MINOR_VERS", 5},
        {"AST_RELEASE", 0},
        {"JNIAST_MAJOR_VERS", 5},
        {"JNIAST_MINOR_VERS", 1},
        {"JNIAST_RELEASE", 0},
        {"AST__TUNULL", AstObject.AST__TUNULL},
        {"AST__NEAREST", Mapping.AST__NEAREST},
        {"AST__LINEAR", Mapping.AST__LINEAR},
        {"AST__SINC", Mapping.AST__SINC},
        {"AST__SINCSINC", Mapping.AST__SINCSINC},
        {"AST__SINCCOS", Mapping.AST__SINCCOS},
        {"AST__SINCGAUSS", Mapping.AST__SINCGAUSS},
        {"AST__BLOCKAVE", Mapping.AST__BLOCKAVE},
        {"AST__UKERN1", Mapping.AST__UKERN1},
        {"AST__UINTERP", Mapping.AST__UINTERP},
        {"AST__GAUSS", Mapping.AST__GAUSS},
        {"AST__SOMB", Mapping.AST__SOMB},
        {"AST__SOMBCOS", Mapping.AST__SOMBCOS},
        {"AST__NOBAD", ResampleFlags.AST__NOBAD},
        {"AST__USEBAD", ResampleFlags.AST__USEBAD},
        {"AST__CONSERVEFLUX", ResampleFlags.AST__CONSERVEFLUX},
        {"AST__BASE", FrameSet.AST__BASE},
        {"AST__CURRENT", FrameSet.AST__CURRENT},
        {"AST__NOFRAME", FrameSet.AST__NOFRAME},
        {"AST__NOFWD", IntraRegistry.NOFWD},
        {"AST__NOINV", IntraRegistry.NOINV},
        {"AST__SIMPFI", IntraRegistry.SIMPFI},
        {"AST__SIMPIF", IntraRegistry.SIMPIF},
        {"AST__AZP", WcsMap.AST__AZP},
        {"AST__TAN", WcsMap.AST__TAN},
        {"AST__SIN", WcsMap.AST__SIN},
        {"AST__STG", WcsMap.AST__STG},
        {"AST__ARC", WcsMap.AST__ARC},
        {"AST__ZPN", WcsMap.AST__ZPN},
        {"AST__ZEA", WcsMap.AST__ZEA},
        {"AST__AIR", WcsMap.AST__AIR},
        {"AST__CYP", WcsMap.AST__CYP},
        {"AST__CAR", WcsMap.AST__CAR},
        {"AST__MER", WcsMap.AST__MER},
        {"AST__CEA", WcsMap.AST__CEA},
        {"AST__COP", WcsMap.AST__COP},
        {"AST__COD", WcsMap.AST__COD},
        {"AST__COE", WcsMap.AST__COE},
        {"AST__COO", WcsMap.AST__COO},
        {"AST__BON", WcsMap.AST__BON},
        {"AST__PCO", WcsMap.AST__PCO},
        {"AST__GLS", WcsMap.AST__GLS},
        {"AST__SFL", WcsMap.AST__SFL},
        {"AST__PAR", WcsMap.AST__PAR},
        {"AST__AIT", WcsMap.AST__AIT},
        {"AST__MOL", WcsMap.AST__MOL},
        {"AST__CSC", WcsMap.AST__CSC},
        {"AST__QSC", WcsMap.AST__QSC},
        {"AST__NCP", WcsMap.AST__NCP},
        {"AST__TSC", WcsMap.AST__TSC},
        {"AST__TPN", WcsMap.AST__TPN},
        {"AST__SZP", WcsMap.AST__SZP},
        {"AST__WCSBAD", WcsMap.AST__WCSBAD},
        {"AST__INTTYPE", KeyMap.AST__INTTYPE},
        {"AST__DOUBLETYPE", KeyMap.AST__DOUBLETYPE},
        {"AST__STRINGTYPE", KeyMap.AST__STRINGTYPE},
        {"AST__OBJECTTYPE", KeyMap.AST__OBJECTTYPE},
        {"AST__BADTYPE", KeyMap.AST__BADTYPE},
        {"AST__AND", CmpRegion.AST__AND},
        {"AST__OR", CmpRegion.AST__OR},
        {"GRF__STYLE", Grf.GRF__STYLE},
        {"GRF__WIDTH", Grf.GRF__WIDTH},
        {"GRF__SIZE", Grf.GRF__SIZE},
        {"GRF__FONT", Grf.GRF__FONT},
        {"GRF__COLOUR", Grf.GRF__COLOUR},
        {"GRF__TEXT", Grf.GRF__TEXT},
        {"GRF__LINE", Grf.GRF__LINE},
        {"GRF__MARK", Grf.GRF__MARK},
        {"GRF__ESC", Grf.GRF__ESC},
        {"GRF__MJUST", Grf.GRF__MJUST},
        {"GRF__SCALES", Grf.GRF__SCALES},
        {"GRF__ESPER", GrfEscape.GRF__ESPER},
        {"GRF__ESSUP", GrfEscape.GRF__ESSUP},
        {"GRF__ESSUB", GrfEscape.GRF__ESSUB},
        {"GRF__ESGAP", GrfEscape.GRF__ESGAP},
        {"GRF__ESBAC", GrfEscape.GRF__ESBAC},
        {"GRF__ESSIZ", GrfEscape.GRF__ESSIZ},
        {"GRF__ESWID", GrfEscape.GRF__ESWID},
        {"GRF__ESFON", GrfEscape.GRF__ESFON},
        {"GRF__ESCOL", GrfEscape.GRF__ESCOL},
        {"GRF__ESSTY", GrfEscape.GRF__ESSTY},
        {"GRF__ESPOP", GrfEscape.GRF__ESPOP},
        {"GRF__ESPSH", GrfEscape.GRF__ESPSH}
    };

    /** The double names of jniast's table. */
    private static final Object[][] DOUBLES = {
        {"AST__BAD", AstObject.AST__BAD},
        {"AST__AU", SlaMap.AST__AU},
        {"AST__SOLRAD", SlaMap.AST__SOLRAD}
    };

    /** The character names of jniast's table. */
    private static final Object[][] STRINGS = {
        {"AST__XMLNS", XmlChan.AST__XMLNS},
        {"AST__STCNAME", Stc.AST__STCNAME},
        {"AST__STCVALUE", Stc.AST__STCVALUE},
        {"AST__STCERROR", Stc.AST__STCERROR},
        {"AST__STCRES", Stc.AST__STCRES},
        {"AST__STCSIZE", Stc.AST__STCSIZE},
        {"AST__STCPIXSZ", Stc.AST__STCPIXSZ}
    };

    @Test
    void integerConstants() {
        assertEquals(89, INTS.length);
        for (Object[] row : INTS) {
            assertEquals(row[1], AstObject.getAstConstantI((String) row[0]), (String) row[0]);
        }
    }

    @Test
    void doubleConstants() {
        assertEquals(3, DOUBLES.length);
        for (Object[] row : DOUBLES) {
            assertEquals(row[1], AstObject.getAstConstantD((String) row[0]), (String) row[0]);
        }
        assertEquals(AstObject.AST__BAD, AstObject.getAstConstantD("AST__BAD"));
    }

    @Test
    void characterConstants() {
        assertEquals(7, STRINGS.length);
        for (Object[] row : STRINGS) {
            assertEquals(row[1], AstObject.getAstConstantC((String) row[0]), (String) row[0]);
        }
    }

    @Test
    void versionsAgreeWithReportVersions() {
        String report = AstObject.reportVersions();
        assertTrue(
                report.startsWith("AST V" + AstObject.getAstConstantI("AST_MAJOR_VERS") + "."
                        + AstObject.getAstConstantI("AST_MINOR_VERS") + "-"
                        + AstObject.getAstConstantI("AST_RELEASE") + "; "),
                report);
    }

    @Test
    void absentNamesAreRefused() {
        String absent = "ABSENT_CONSTANT";
        IllegalArgumentException e =
                assertThrows(IllegalArgumentException.class, () -> AstObject.getAstConstantI(absent));
        assertTrue(e.getMessage().indexOf(absent) > 0, e.getMessage());
        e = assertThrows(IllegalArgumentException.class, () -> AstObject.getAstConstantD(absent));
        assertTrue(e.getMessage().indexOf(absent) > 0, e.getMessage());
        e = assertThrows(IllegalArgumentException.class, () -> AstObject.getAstConstantC(absent));
        assertTrue(e.getMessage().indexOf(absent) > 0, e.getMessage());
    }
}
