/* has_attribute_probe.c: astHasAttribute for every attribute C documents, and
 * some names that are not attributes or are written unusually, on an Object of
 * each class. The output is JSON: the names, then for each Object its class,
 * its dump, and a string holding 1 or 0 for each name, or x for the ObjSize of
 * a SwitchMap, which is not asked for: C reads past an array to find it.
 */
#include <stdio.h>
#include <string.h>
#include "ast.h"

static const char *names[] = {
   "Abbrev", "Abbrev(1)", "Adaptive", "AlignOffset", "AlignSideBand",
   "AlignSpecOffset", "AlignStdOfRest", "AlignSystem", "AlignTimeScale", "AllVariants",
   "AllWarnings", "AltAxes", "AsTime", "AsTime(1)", "Base",
   "Border", "Bottom", "Bottom(1)", "Bounded", "CDMatrix",
   "CarLin", "Card", "CardComm", "CardName", "CardType",
   "Class", "Clean", "Clip", "ClipOp", "Closed",
   "Colour", "Colour(border)", "ColumnLenC", "ColumnLenC(A)", "ColumnLength",
   "ColumnLength(A)", "ColumnNdim", "ColumnNdim(A)", "ColumnType", "ColumnType(A)",
   "Comment", "Current", "DSBCentre", "DefB1950", "Digits",
   "Digits(1)", "Direction", "Direction(1)", "Disco", "Domain",
   "DrawAxes", "DrawAxes(1)", "DrawTitle", "Dtai", "Dut1",
   "Edge", "Edge(1)", "Encoding", "Epoch", "Equinox",
   "Escape", "FillFactor", "FitsAxisOrder", "FitsDigits", "FitsRounding",
   "FitsTol", "Font", "Font(border)", "ForceTab", "Format",
   "Format(1)", "Full", "Gap", "Gap(1)", "Grf",
   "Grid", "GrismAlpha", "GrismEps", "GrismG", "GrismM",
   "GrismNR", "GrismNRP", "GrismTheta", "GrismWaveR", "ID",
   "IF", "Ident", "IgnoreBadAlt", "ImagFreq", "Indent",
   "InternalUnit", "InternalUnit(1)", "IntraFlag", "InvNiter", "InvTol",
   "Invert", "Invisible", "IsLatAxis", "IsLatAxis(1)", "IsLinear",
   "IsLonAxis", "IsLonAxis(1)", "IsSimple", "IterInverse", "Iwc",
   "KeyCase", "KeyError", "LTOffset", "Label", "Label(1)",
   "LabelAt", "LabelAt(1)", "LabelUnits", "LabelUnits(1)", "LabelUp",
   "LabelUp(1)", "Labelling", "LatAxis", "ListSize", "LogGap",
   "LogGap(1)", "LogLabel", "LogLabel(1)", "LogPlot", "LogPlot(1)",
   "LogTicks", "LogTicks(1)", "LonAxis", "LutEpsilon", "LutInterp",
   "MajTickLen", "MajTickLen(1)", "MapLocked", "MatchEnd", "MaxAxes",
   "MaxOrder", "MaxRes", "MeshSize", "MinAxes", "MinOrder",
   "MinRes", "MinTick", "MinTick(1)", "MinTickLen", "MinTickLen(1)",
   "MocArea", "MocFormat", "MocLength", "MocLineLen", "MocType",
   "NatLat", "NatLon", "Naxes", "Ncard", "Ncolumn",
   "NegLon", "Negated", "Nframe", "Nin", "NiterInverse",
   "Nkey", "Nobject", "Norm", "Norm(1)", "NormUnit",
   "NormUnit(1)", "Nout", "Nparameter", "Nrow", "NumLab",
   "NumLab(1)", "NumLabGap", "NumLabGap(1)", "ObjSize", "ObsAlt",
   "ObsLat", "ObsLon", "OutUnit", "PVMax", "PVMax(1)",
   "PV1_1", "PcdCen", "PcdCen(1)", "Permute", "PolarLong",
   "PolyTan", "PreserveAxes", "PreserveName", "ProjP", "ProjP(1)",
   "Projection", "RefCount", "RefDec", "RefRA", "RegionClass",
   "Report", "ReportLevel", "RestFreq", "RootCorner", "Seed",
   "SideBand", "SimpFI", "SimpIF", "SimpVertices", "SinkFile",
   "SipOK", "SipReplace", "Size", "Size(border)", "SizeGuess",
   "Skip", "SkyRef", "SkyRef(1)", "SkyRefIs", "SkyRefP",
   "SkyRefP(1)", "SkyTol", "SortBy", "SourceFile", "SourceSys",
   "SourceVRF", "SourceVel", "SpecOrigin", "SpecVal", "SplineKx",
   "SplineKy", "SplineNx", "SplineNy", "StcsArea", "StcsCoords",
   "StcsLength", "StcsProps", "StdOfRest", "Strict", "Style",
   "Style(border)", "Symbol", "Symbol(1)", "System", "TabOK",
   "TextGapType", "TextLab", "TextLab(1)", "TextLabGap", "TextLabGap(1)",
   "TickAll", "TimeOrigin", "TimeScale", "Title", "TitleGap",
   "Tol", "TolInverse", "Top", "Top(1)", "TranForward",
   "TranInverse", "Unit", "Unit(1)", "UnitRadius", "UseDefs",
   "Variant", "VerboseRead", "Warnings", "WcsAxis", "WcsAxis(1)",
   "WcsType", "Width", "Width(border)", "XmlFormat", "XmlLength",
   "XmlPrefix", "YamlEncoding", "Zoom", "Label(9)", "Label(0)",
   "Epoch(1)", "NoSuch", "", " Naxes ", "naxes",
   "Naxes(1)", "Unit(2)", "System(1)", "ObsLat(1)", "Label(1)x"
};
#define NNAME ( (int) ( sizeof( names )/sizeof( names[ 0 ] ) ) )

static int first = 1;

static void quote( const char *s ) {
   putchar( '"' );
   for( ; *s; s++ ) {
      if( *s == '\n' ) printf( "\\n" );
      else if( *s == '\t' ) printf( "\\t" );
      else if( *s == '"' || *s == '\\' ) printf( "\\%c", *s );
      else putchar( *s );
   }
   putchar( '"' );
}

static void show( AstObject *obj ) {
   int i;
   char *dump;
   if( !astOK ) {
      fprintf( stderr, "failed after %d\n", first );
      astClearStatus;
      return;
   }
   dump = astToString( obj );
   printf( "%s  [", first ? "" : ",\n" );
   first = 0;
   quote( astGetC( obj, "Class" ) );
   printf( ", " );
   quote( dump );
   printf( ", \"" );
   for( i = 0; i < NNAME; i++ ) {
      if( astIsASwitchMap( obj ) && !strcmp( names[ i ], "ObjSize" ) ) {
         putchar( 'x' );
      } else {
         putchar( astHasAttribute( obj, names[ i ] ) ? '1' : '0' );
      }
   }
   printf( "\"]" );
   astFree( dump );
   if( !astOK ) astClearStatus;
}
#define SHOW(x) show( (AstObject *) ( x ) )

int main( void ) {
   int status = 0, i, perm[ 2 ] = { 2, 1 };
   double m[ 4 ] = { 1.0, 0.5, 0.0, 2.0 }, z[ 2 ] = { 0.0, 0.0 };
   double one[ 2 ] = { 1.0, 1.0 }, two[ 2 ] = { 2.0, 3.0 }, disc[ 2 ] = { 0.0, 0.0 };
   double lut[ 4 ] = { 1.0, 2.0, 4.0, 8.0 };
   double cof[] = { 1.0, 1, 1, 0, 1.0, 2, 0, 1 };
   double tri[] = { 0.0, 1.0, 1.0, 0.0, 0.0, 1.0 };
   const char *fwd[] = { "y=x*2" }, *inv[] = { "x=y/2" };
   AstFrame *f2, *f1, *f3;
   AstSkyFrame *sky;
   AstSpecFrame *spec;
   AstFluxFrame *flux;
   AstMapping *zoom, *routes[ 1 ];
   AstRegion *circle, *regs[ 2 ];
   AstKeyMap *km;
   AstTable *table;

   astWatch( &status );
   astBegin;
   printf( "{\n\"NAMES\": [" );
   for( i = 0; i < NNAME; i++ ) {
      printf( "%s", i ? ( i % 8 ? ", " : ",\n  " ) : "\n  " );
      quote( names[ i ] );
   }
   printf( "],\n\"CASES\": [\n" );

   f1 = astFrame( 1, " " );
   f2 = astFrame( 2, " " );
   f3 = astFrame( 3, " " );
   sky = astSkyFrame( " " );
   spec = astSpecFrame( " " );
   zoom = (AstMapping *) astZoomMap( 2, 2.0, " " );
   SHOW( zoom );
   SHOW( astUnitMap( 2, " " ) );
   SHOW( astShiftMap( 2, two, " " ) );
   SHOW( astWinMap( 2, z, one, z, two, " " ) );
   SHOW( astMatrixMap( 2, 2, 0, m, " " ) );
   SHOW( astPermMap( 2, perm, 2, perm, NULL, " " ) );
   SHOW( astPcdMap( 0.1, disc, " " ) );
   SHOW( astSlaMap( 0, " " ) );
   SHOW( astSpecMap( 1, 0, " " ) );
   SHOW( astTimeMap( 0, " " ) );
   SHOW( astLutMap( 4, lut, 1.0, 1.0, " " ) );
   SHOW( astMathMap( 1, 1, 1, fwd, 1, inv, " " ) );
   SHOW( astPolyMap( 2, 2, 2, cof, 0, NULL, " " ) );
   SHOW( astChebyMap( 2, 2, 2, cof, 0, NULL, z, one, NULL, NULL, " " ) );
   SHOW( astSphMap( " " ) );
   SHOW( astWcsMap( 2, AST__TAN, 1, 2, " " ) );
   SHOW( astGrismMap( " " ) );
   SHOW( astNormMap( f2, " " ) );
   SHOW( astUnitNormMap( 2, z, " " ) );
   SHOW( astRateMap( zoom, 1, 1, " " ) );
   SHOW( astCmpMap( zoom, astShiftMap( 2, two, " " ), 1, " " ) );
   SHOW( astTranMap( zoom, zoom, " " ) );
   SHOW( f2 );
   SHOW( sky );
   SHOW( spec );
   SHOW( astDSBSpecFrame( " " ) );
   SHOW( astTimeFrame( " " ) );
   flux = astFluxFrame( AST__BAD, NULL, " " );
   SHOW( flux );
   SHOW( astSpecFluxFrame( spec, flux, " " ) );
   SHOW( astCmpFrame( sky, spec, " " ) );
   SHOW( astFrameSet( f2, " " ) );
   SHOW( astFrameSet( sky, " " ) );
   SHOW( astBox( f2, 1, z, one, NULL, " " ) );
   circle = (AstRegion *) astCircle( sky, 1, z, one, NULL, " " );
   SHOW( circle );
   SHOW( astEllipse( f2, 1, z, two, z, NULL, " " ) );
   SHOW( astInterval( f2, z, one, NULL, " " ) );
   SHOW( astNullRegion( f2, NULL, " " ) );
   SHOW( astPointList( f2, 1, 2, 1, z, NULL, " " ) );
   SHOW( astPolygon( f2, 3, 3, tri, NULL, " " ) );
   SHOW( astPrism( circle, astInterval( spec, one, two, NULL, " " ), " " ) );
   SHOW( astCmpRegion( circle, astCircle( sky, 1, z, two, NULL, " " ), AST__AND, " " ) );
   SHOW( astStcResourceProfile( circle, 0, NULL, " " ) );
   SHOW( astStcSearchLocation( circle, 0, NULL, " " ) );
   SHOW( astStcCatalogEntryLocation( circle, 0, NULL, " " ) );
   SHOW( astStcObsDataLocation( circle, 0, NULL, " " ) );
   routes[ 0 ] = zoom;
   regs[ 0 ] = (AstRegion *) astInterval( f2, z, one, NULL, " " );
   SHOW( astSelectorMap( 1, (void **) regs, AST__BAD, " " ) );
   SHOW( astSwitchMap( astSelectorMap( 1, (void **) regs, AST__BAD, " " ), NULL, 1,
                       (void **) routes, " " ) );
   km = astKeyMap( " " );
   astMapPut0I( km, "A", 1, NULL );
   SHOW( km );
   table = astTable( " " );
   astAddColumn( table, "A", AST__DOUBLETYPE, 0, NULL, "m" );
   SHOW( table );
   SHOW( astFitsTable( NULL, " " ) );
   SHOW( astChannel( NULL, NULL, " " ) );
   SHOW( astFitsChan( NULL, NULL, " " ) );
   SHOW( astXmlChan( NULL, NULL, " " ) );
   SHOW( astYamlChan( NULL, NULL, " " ) );
   (void) f1; (void) f3;
   printf( "\n]\n}\n" );
   astEnd;
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off
 * probes.sh source: name
 * probes.sh stderr: dropped
 * probes.sh output: has_attribute_probe.json build-ast-nofma
 */
