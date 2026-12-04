/* region_overflow_probe -- Regions whose extent overflows, by the pinned C
 * library: a Box, an Interval, a PointList, a Polygon and an Ellipse
 * reaching +-1.7e308, a Prism of such a Box and Interval, and a Box mapped
 * by a ZoomMap of 100 to bounds that overflow.  Their default uncertainty
 * (region.c GetDefUnc) is a Box over bounds that are infinite or not a
 * number, which astInitBox accepts, as it refuses only AST__BAD.
 *
 * Each case starts with a line "== <name>".  A "bounds" line gives the
 * lower then upper bound on each axis from astGetRegionBounds; "unc" the
 * class, Negated and bounds of astGetUnc( region, 1 ); "overlap" one value
 * of astOverlap; "class" the class of the result of astMapRegion (by a
 * ZoomMap of 2, into a plain Frame) or of astSimplify, followed by its
 * bounds.  A "status" line gives the status of a failed call.  Values are
 * written with %.17g. */
#include <math.h>
#include <stdio.h>
#include "ast.h"

static int failed( void ) {
   if( !astOK ) {
      printf( "status %d\n", astStatus );
      astClearStatus;
      return 1;
   }
   return 0;
}

static void title( const char *name, const char *what ) {
   printf( "== %s_%s\n", name, what );
}

static void bounds( AstRegion *r ) {
   double lb[ 3 ], ub[ 3 ];
   int i, n = astGetI( r, "Naxes" );
   astGetRegionBounds( r, lb, ub );
   if( failed() ) return;
   printf( "bounds" );
   for( i = 0; i < n; i++ ) printf( " %.17g", lb[ i ] );
   for( i = 0; i < n; i++ ) printf( " %.17g", ub[ i ] );
   printf( "\n" );
}

static void classbounds( AstObject *o ) {
   if( failed() ) return;
   printf( "class %s\n", astGetC( o, "Class" ) );
   bounds( (AstRegion *) o );
}

static AstRegion *unitbox( int n ) {
   double lo[ 3 ] = { 0.0, 0.0, 0.0 }, hi[ 3 ] = { 1.0, 1.0, 1.0 };
   return (AstRegion *) astBox( astFrame( n, " " ), 1, lo, hi, NULL, " " );
}

static void cases( const char *name, AstRegion *r ) {
   AstRegion *u, *unit;
   int ov, n;
   title( name, "make" );
   if( failed() ) return;
   n = astGetI( r, "Naxes" );
   bounds( r );

   title( name, "unc" );
   u = astGetUnc( r, 1 );
   if( !failed() ) {
      printf( "unc %s %d\n", astGetC( u, "Class" ), astGetI( u, "Negated" ) );
      bounds( u );
   }

   unit = unitbox( n );
   title( name, "overlap_unit" );
   ov = astOverlap( r, unit );
   if( !failed() ) printf( "overlap %d\n", ov );
   title( name, "unit_overlap" );
   ov = astOverlap( unit, r );
   if( !failed() ) printf( "overlap %d\n", ov );
   title( name, "overlap_self" );
   ov = astOverlap( r, r );
   if( !failed() ) printf( "overlap %d\n", ov );

   if( n == 2 ) {
      title( name, "mapped" );
      classbounds( (AstObject *) astMapRegion( r, astZoomMap( 2, 2.0, " " ), astFrame( 2, " " ) ) );
   }
   title( name, "simplify" );
   classbounds( astSimplify( r ) );
}

int main( void ) {
   double big = 1.7e308;
   double l[ 2 ] = { -big, -big }, u[ 2 ] = { big, big }, z[ 2 ] = { 0.0, 0.0 };
   double pl[ 4 ] = { -big, big, -big, big };
   double poly[ 6 ] = { -big, big, 0.0, -big, -big, big };
   double ec[ 2 ] = { 0.0, 0.0 }, ea[ 2 ] = { big, big/2 }, eang = 0.3;
   double l1 = -big, u1 = big;
   double l7[ 2 ] = { -1e307, -1e307 }, u7[ 2 ] = { 1e307, 1e307 };
   AstRegion *zoomed;

   setvbuf( stdout, NULL, _IONBF, 0 );
   astBegin;
   cases( "box", (AstRegion *) astBox( astFrame( 2, " " ), 1, l, u, NULL, " " ) );
   cases( "box0", (AstRegion *) astBox( astFrame( 2, " " ), 0, z, u, NULL, " " ) );
   cases( "interval", (AstRegion *) astInterval( astFrame( 2, " " ), l, u, NULL, " " ) );
   cases( "pointlist", (AstRegion *) astPointList( astFrame( 2, " " ), 2, 2, 2, pl, NULL, " " ) );
   cases( "polygon", (AstRegion *) astPolygon( astFrame( 2, " " ), 3, 3, poly, NULL, " " ) );
   cases( "ellipse", (AstRegion *) astEllipse( astFrame( 2, " " ), 1, ec, ea, &eang, NULL, " " ) );
   cases( "prism", (AstRegion *) astPrism( astBox( astFrame( 2, " " ), 1, l, u, NULL, " " ),
                                           astInterval( astFrame( 1, " " ), &l1, &u1, NULL, " " ), " " ) );
   zoomed = astMapRegion( astBox( astFrame( 2, " " ), 1, l7, u7, NULL, " " ),
                          astZoomMap( 2, 100.0, " " ), astFrame( 2, " " ) );
   cases( "zoomed", zoomed );
   astEnd;
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off
 * probes.sh source: path
 * probes.sh stderr: merged
 * probes.sh output: region_overflow_probe.out build-ast-nofma
 */
