/* frame_checks_probe -- Frame behaviour of the pinned C library that the
 * Frame, CmpFrame, TimeFrame, SkyFrame, unit and Format tests check and that
 * no C test program asserts: conversions involving CmpFrames, values
 * formatted and read, and the default Labels, Symbols and Titles that Units
 * give.
 *
 * Each case starts with a line "== <name>", followed by the lines the case
 * prints: a conversion as "none" or "conv" with the transformed values, a
 * comparison as "equal 0" or "equal 1", a formatted value or attribute as
 * the text between "[" and "]", and a failure as "status <code>" with the
 * error reports before it, which the error module writes to standard error
 * and which are merged in order (stdout unbuffered).
 */
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "ast.h"

static void head( const char *name ) {
   printf( "== %s\n", name );
}

/* Reports a failed call, then clears the status. */
static int failed( void ) {
   if( !astOK ) {
      printf( "status %d\n", astStatus );
      astClearStatus;
      return 1;
   }
   return 0;
}

/* The conversion from "from" to "to", and the transformation of the point
   "in" of "nin" values by it. */
static void conv( const char *label, void *from, void *to, int nin,
                  const double *in ) {
   double out[ 8 ];
   int i, nout;
   AstFrameSet *fs = astConvert( from, to, " " );
   if( failed() ) return;
   if( !fs ) {
      printf( "%s none\n", label );
      return;
   }
   nout = astGetI( fs, "Nout" );
   astTranN( fs, 1, nin, 1, in, 1, nout, 1, out );
   if( failed() ) return;
   printf( "%s conv", label );
   for( i = 0; i < nout; i++ ) printf( " %.17g", out[ i ] );
   printf( "\n" );
   fs = astAnnul( fs );
}

static void equal( void *a, void *b ) {
   int r = astEqual( a, b );
   if( failed() ) return;
   printf( "equal %d\n", r );
}

/* The text of attribute "attrib" of "obj". */
static void attr( void *obj, const char *attrib ) {
   const char *text = astGetC( obj, attrib );
   if( failed() ) return;
   printf( "%s [%s]\n", attrib, text ? text : "(null)" );
}

/* The value "value" formatted for axis "axis" of "frm". */
static void fmt( void *frm, int axis, double value ) {
   const char *text = astFormat( frm, axis, value );
   if( failed() ) return;
   printf( "format %.17g [%s]\n", value, text ? text : "(null)" );
}

/* The value read from "text" for axis "axis" of "frm", and the number of
   characters read. */
static void unfmt( void *frm, int axis, const char *text ) {
   double value = AST__BAD;
   int n = astUnformat( frm, axis, text, &value );
   if( failed() ) return;
   printf( "unformat [%s] %d %.17g\n", text, n, value );
}

static void cmpframes( void ) {
   double five[ 1 ] = { 5.0 };
   double lo1[ 1 ] = { 70.0 }, hi1[ 1 ] = { 120.0 };
   double lo2[ 1 ] = { 750.0 }, hi2[ 1 ] = { 1200.0 };
   double lo3[ 1 ] = { 750.0 }, hi3[ 1 ] = { 1300.0 };
   double x[ 2 ] = { 100.0, 130.0 }, y[ 2 ] = { 5.0, 5.0 };
   double xo[ 2 ], yo[ 2 ];
   AstFrame *nested, *fa, *fb;
   AstBox *ba, *bb, *bc;
   AstCmpFrame *cf1, *cf;
   AstFrameSet *fs;
   char *dump;

/* testcmpframe.c check_match_no_axes, and a 1-D Frame that matches the
   first axis of the nested CmpFrame. */
   head( "cmpframe_match_no_axes" );
   nested = (AstFrame *) astCmpFrame( astCmpFrame( astFrame( 1, "Domain=A" ),
                                                   astFrame( 1, "Domain=B" ),
                                                   " " ),
                                      astFrame( 1, "Domain=C" ), " " );
   conv( "one_to_nested", astFrame( 1, " " ), nested, 1, five );
   conv( "nested_to_one", nested, astFrame( 1, " " ), 3, five );
   conv( "a_to_nested", astFrame( 1, "Domain=A" ), nested, 1, five );

/* testcmpframe.c check_region_components_equal. */
   head( "cmpframe_region_components_equal" );
   fa = astFrame( 1, "Domain=PIXEL" );
   fb = astFrame( 1, "Domain=PIXEL" );
   ba = astBox( fa, 1, lo1, hi1, NULL, " " );
   bb = astBox( fb, 1, lo2, hi2, NULL, " " );
   bc = astBox( fb, 1, lo3, hi3, NULL, " " );
   cf1 = astCmpFrame( ba, bb, " " );
   dump = astToString( cf1 );
   equal( cf1, astCmpFrame( ba, bb, " " ) );
   equal( cf1, astCopy( cf1 ) );
   equal( cf1, astFromString( dump ) );
   equal( cf1, astCmpFrame( ba, bc, " " ) );
   equal( cf1, astCmpFrame( bb, ba, " " ) );
   equal( astCmpFrame( fa, fb, " " ), astCmpFrame( fa, fb, " " ) );
   dump = astFree( dump );

/* A FrameSet whose Frame is a CmpFrame holding a Region. */
   head( "frameset_through_cmpframe_region" );
   cf = astCmpFrame( astBox( astFrame( 1, "Domain=PIXEL" ), 1, lo1, hi1,
                             NULL, " " ),
                     astFrame( 1, "Domain=PIXEL" ), " " );
   fs = astFrameSet( cf, " " );
   astTran2( fs, 2, x, y, 1, xo, yo );
   if( !failed() ) {
      printf( "tran %.17g %.17g %.17g %.17g\n", xo[ 0 ], yo[ 0 ], xo[ 1 ],
              yo[ 1 ] );
   }
   astSet( fs, "Title=x" );
   attr( fs, "Title" );
}

/* Prints "label" and the "n" values of "v". */
static void vals( const char *label, const double *v, int n ) {
   int i;
   if( failed() ) return;
   printf( "%s", label );
   for( i = 0; i < n; i++ ) printf( " %.17g", v[ i ] );
   printf( "\n" );
}

/* Frame geometry with an infinite coordinate, which C takes to be a number,
   as it tests a coordinate only for being AST__BAD: the cases of the Rust
   port's tests/test_frame_infinity.rs. */
static void infinity( const char *name, AstFrame *frm ) {
   double inf = INFINITY;
   double a[ 2 ] = { 0.0, 0.0 }, b[ 2 ] = { inf, 0.0 };
   double c[ 2 ] = { 0.0, 1.0 }, d[ 2 ] = { 1.0, 0.0 };
   double p3[ 2 ] = { inf, 1.0 }, q1[ 2 ] = { 0.5, -1.0 }, q2[ 2 ] = { 0.5, 1.0 };
   double out[ 4 ], v;
   head( name );
   v = astDistance( frm, a, b ); vals( "distance_a_b", &v, 1 );
   v = astDistance( frm, b, b ); vals( "distance_b_b", &v, 1 );
   v = astAngle( frm, c, a, b ); vals( "angle", &v, 1 );
   v = astAxAngle( frm, a, b, 1 ); vals( "axangle", &v, 1 );
   v = astAxDistance( frm, 1, 0.0, inf ); vals( "axdistance", &v, 1 );
   v = astAxOffset( frm, 1, 0.0, inf ); vals( "axoffset_0_inf", &v, 1 );
   v = astAxOffset( frm, 1, inf, 1.0 ); vals( "axoffset_inf_1", &v, 1 );
   astOffset( frm, a, b, 1.0, out ); vals( "offset_a_b", out, 2 );
   astOffset( frm, a, d, inf, out ); vals( "offset_a_d", out, 2 );
   out[ 2 ] = astOffset2( frm, a, 0.5, inf, out ); vals( "offset2_a", out, 3 );
   out[ 2 ] = astOffset2( frm, b, 0.5, 1.0, out ); vals( "offset2_b", out, 3 );
   astResolve( frm, a, d, p3, out, out + 2, out + 3 ); vals( "resolve", out, 4 );
   out[ 0 ] = inf;
   out[ 1 ] = 0.5;
   astNorm( frm, out ); vals( "norm", out, 2 );
   astIntersect( frm, a, b, q1, q2, out ); vals( "intersect", out, 2 );
}

/* TimeFrame dates: the decimal places of the seconds, a time with no
   calendar date, and a TimeOrigin with none in the default Label and
   Title. */
static void timeframes( void ) {
   AstTimeFrame *tf;
   head( "timeframe_dates" );
   tf = astTimeFrame( "System=MJD,Format=iso.99999999" );
   fmt( tf, 1, 55000.25 );
   astSet( tf, "Format=iso.200" );
   fmt( tf, 1, 55000.25 );
   astSet( tf, "Format=iso.9" );
   fmt( tf, 1, 55000.25 );
   astSet( tf, "Format=iso.10T" );
   fmt( tf, 1, 55000.123456789 );
   fmt( tf, 1, 1.0E300 );
   fmt( tf, 1, -1.0E300 );
   fmt( tf, 1, INFINITY );
   fmt( tf, 1, NAN );
   astSet( tf, "Format=iso" );
   fmt( tf, 1, 1.0E300 );
   tf = astTimeFrame( "System=MJD,TimeOrigin=1.0E300" );
   attr( tf, "Label(1)" );
   attr( tf, "Title" );
   tf = astTimeFrame( "System=MJD,TimeScale=LT,LTOffset=2" );
   attr( tf, "Label(1)" );
}

/* The cases of testfields.c's test_dates, and the date Formats, sky
   values and Formats of the Rust port's tests/test_fields.rs. */
static void fields( void ) {
   static const char *isofmts[] = { "iso.9", "iso.10", "iso.12", "iso.80",
                                    "iso.200T" };
   static const double nodates[] = { 1.0E30, 1.0E10, -1.0E10, -3.0E8, 3.0E8 };
   static const char *skyfmts[] = { "d", "d", "dms.3", "dms.3", "dms.3",
                                    "lhms.2", "lhms.2", "hms", "dm", "+d.5" };
   static const double skyvals[] = { 1.0E300, -1.0E300, 1.0E59, -1.0E58,
                                     1.0E58, 1.0E60, -1.0E58, 1.0E60,
                                     1.0E300, 1.0 };
   static const char *badfmts[] = { "%s", "%n", "%d%d", "%ld", "%hd", "%*d",
                                    "%", "abc%", "%Lf", "%p", "%10s",
                                    "%s%s%s%s", "%.2f and %s", "%.2f %.2f",
                                    "%.500f", "%500.1f", "%200f" };
   static const char *goodfmts[] = { "%a", "%A", "%'d", "%'.3f", "%.1a",
                                     "%20a", "%+a", "%la", "%.3lf metres",
                                     "%5d%%" };
   static const char *cfmts[] = { "%c", "%3c", "x%c" };
   static const double cvals[] = { 65.0, 66.0, 0.0 };
   AstFrame *frm, *plain;
   AstSkyFrame *sky;
   AstTimeFrame *tf;
   int i;

   head( "fields_dates" );
   frm = (AstFrame *) astTimeFrame( "Format=iso.0" );
   unfmt( frm, 1, "2012-03-05" );
   unfmt( frm, 1, "2012-03-00" );
   unfmt( frm, 1, "2012-00-01" );
   unfmt( frm, 1, "2012-13-01" );
   plain = astFrame( 1, " " );
   astSetC( plain, "Epoch", "2012-13-01" );
   failed();
   astSetC( plain, "Epoch", "-4800-01-01" );
   failed();

   head( "fields_date_formats" );
   tf = astTimeFrame( "System=MJD" );
   for( i = 0; i < 5; i++ ) {
      astSetC( tf, "Format", isofmts[ i ] );
      fmt( tf, 1, 56000.12345 );
   }
   astSetC( tf, "Format", "iso.2" );
   for( i = 0; i < 5; i++ ) fmt( tf, 1, nodates[ i ] );

   head( "fields_huge_sky_values" );
   for( i = 0; i < 10; i++ ) {
      sky = astSkyFrame( " " );
      astSetC( sky, "Format(1)", skyfmts[ i ] );
      printf( "%s ", skyfmts[ i ] );
      fmt( sky, 1, skyvals[ i ] );
   }

   head( "fields_formats" );
   for( i = 0; i < (int)( sizeof( badfmts )/sizeof( badfmts[ 0 ] ) ); i++ ) {
      frm = astFrame( 1, " " );
      astSetC( frm, "Format(1)", badfmts[ i ] );
      printf( "%s ", badfmts[ i ] );
      fmt( frm, 1, 65.25 );
   }
   for( i = 0; i < (int)( sizeof( goodfmts )/sizeof( goodfmts[ 0 ] ) ); i++ ) {
      frm = astFrame( 1, " " );
      astSetC( frm, "Format(1)", goodfmts[ i ] );
      printf( "%s ", goodfmts[ i ] );
      fmt( frm, 1, 65.25 );
   }
   for( i = 0; i < 3; i++ ) {
      frm = astFrame( 1, " " );
      astSetC( frm, "Format(1)", cfmts[ i ] );
      printf( "%s ", cfmts[ i ] );
      fmt( frm, 1, cvals[ i ] );
   }
   frm = (AstFrame *) astFromString( " Begin Frame\n Naxes = 1\n"
                                     " Fmt1 = \"%s%n\"\n End Frame\n" );
   printf( "dump " );
   fmt( frm, 1, 1.5 );
}

/* A SpecFrame Unit set with trailing spaces, and a CmpFrame whose System
   and AlignSystem are set, as their dumps record them. */
static void dumps( void ) {
   AstFrame *frm;
   char *dump;
   head( "specframe_unit_trailing_spaces" );
   frm = (AstFrame *) astSpecFrame( "System=FREQ" );
   astSet( frm, "Unit(1)=GHz  " );
   attr( frm, "Unit(1)" );
   dump = astToString( frm );
   if( !failed() ) printf( "%s", dump );
   dump = astFree( dump );
   head( "cmpframe_system_set" );
   frm = (AstFrame *) astCmpFrame( astFrame( 1, " " ), astFrame( 1, " " ), " " );
   astSet( frm, "System=Compound,AlignSystem=Compound" );
   attr( frm, "System" );
   dump = astToString( frm );
   if( !failed() ) printf( "%s", dump );
   dump = astFree( dump );
}

/* A FluxFrame Unit whose expression takes the logarithm of a value that
   is not positive, set and then read through the System; and days outside
   their month read by a TimeFrame. */
static void units( void ) {
   AstFrame *frm;
   head( "fluxframe_unusable_unit" );
   frm = (AstFrame *) astFluxFrame( AST__BAD, NULL, " " );
   astSetC( frm, "Unit(1)", "log(log(log(log(log(Jy)))))" );
   failed();
   attr( frm, "Unit(1)" );
   attr( frm, "System" );
   head( "timeframe_days_outside_the_month" );
   frm = (AstFrame *) astTimeFrame( "Format=iso.0" );
   unfmt( frm, 1, "2012-03-00 00:00:00" );
   unfmt( frm, 1, "2012-02-30" );
   unfmt( frm, 1, "2012-00-01" );
}

/* The grid of a Box in a CmpFrame of two 2-D Frames, each component's
   grid within what a PointSet can hold, but not their product. */
static void grids( void ) {
   double lo[ 4 ] = { 0.0, 0.0, 0.0, 0.0 };
   double hi[ 4 ] = { 1.0E5, 1.0E-5, 1.0E5, 1.0E-5 };
   int np = 0;
   AstBox *box;
   head( "grid_cmpframe_too_large" );
   box = astBox( astCmpFrame( astFrame( 2, " " ), astFrame( 2, " " ), " " ),
                 1, lo, hi, NULL, "MeshSize=30" );
   astGetRegionMesh( box, 0, 0, 4, &np, NULL );
   if( !failed() ) printf( "npoint %d\n", np );
}

/* SkyRef, SkyRefP and the default Title of a SkyFrame whose Formats give
   the longest values a sky axis formats (70 characters at most), which C
   joins in buffers of 200 characters. */
static void longsky( void ) {
   AstSkyFrame *sky;
   head( "skyframe_long_reference_text" );
   sky = astSkyFrame( " " );
   astSetC( sky, "Format(1)", "dms.60" );
   astSetC( sky, "Format(2)", "dms.60" );
   astSetD( sky, "SkyRef(1)", 0.1 );
   astSetD( sky, "SkyRef(2)", 0.2 );
   astSetD( sky, "SkyRefP(1)", 0.3 );
   astSetD( sky, "SkyRefP(2)", 0.4 );
   astSet( sky, "SkyRefIs=Origin" );
   attr( sky, "SkyRef" );
   attr( sky, "SkyRefP" );
   attr( sky, "Title" );
}

int main( void ) {
   setvbuf( stdout, NULL, _IONBF, 0 );
   astBegin;
   cmpframes();
   timeframes();
   grids();
   fields();
   dumps();
   units();
   longsky();
   infinity( "infinity_frame", astFrame( 2, " " ) );
   infinity( "infinity_sky", (AstFrame *) astSkyFrame( " " ) );
   infinity( "infinity_cmp", (AstFrame *) astCmpFrame( astFrame( 1, " " ),
                                                     astFrame( 1, " " ),
                                                     " " ) );
   astEnd;
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11
 * probes.sh source: path
 * probes.sh stderr: merged
 * probes.sh output: frame_checks_probe.out build-ast-nofma
 */
