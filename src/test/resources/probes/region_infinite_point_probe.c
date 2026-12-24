/* region_infinite_point_probe -- which positions with an infinite value each
 * class of Region holds, and Intervals and PointLists given an infinite
 * value, by the pinned C library: every class tests a coordinate for
 * AST__BAD alone, so an infinite one is a position.
 *
 * A case gives four "tran" lines, for the Region closed, open, negated and
 * closed, and negated and open. Each gives, for each test point, 1 if
 * astTranP leaves every value good and 0 if it makes one bad. The case
 * "<name>_attr" gives "bounded", astGetBounded; "bounds", the lower then
 * upper bound on each axis from astGetRegionBounds; and "points", the number
 * of points then their values from astGetRegionPoints, for the Regions with
 * an infinite value of their own.
 *
 * No Region is in a SkyFrame with a Box or Interval in it, since skyaxis.c
 * AxisIn never returns for an infinite angle.
 *
 * Each case starts with a line "== <name>". A "status" line gives the
 * status of a failed call. Values are written with %.17g. */
#include <math.h>
#include <stdio.h>
#include "ast.h"

#define BAD AST__BAD
#define NP 13

static int failed( void ) {
   if( !astOK ) {
      printf( "status %d\n", astStatus );
      astClearStatus;
      return 1;
   }
   return 0;
}

static void tran( AstRegion *r, int nc ) {
   const double inf = INFINITY;
   double x[ 3 ][ NP ] = {
      { 0.5, inf, -inf, 0.5, 0.5, inf, -inf, inf, 5.0, inf, BAD, inf, 0.25 },
      { 0.5, 0.5, 0.5, inf, -inf, inf, -inf, -inf, inf, 5.0, inf, BAD, 0.25 },
      { 0.5, 0.5, 0.5, 0.5, 0.5, inf, 0.5, 0.5, 0.5, -inf, 0.5, 0.5, inf } };
   double y[ 3 ][ NP ];
   const double *in[ 3 ] = { x[ 0 ], x[ 1 ], x[ 2 ] };
   double *out[ 3 ] = { y[ 0 ], y[ 1 ], y[ 2 ] };
   int i, j;
   astTranP( r, NP, nc, in, 1, nc, out );
   if( failed() ) return;
   printf( "tran" );
   for( i = 0; i < NP; i++ ) {
      int good = 1;
      for( j = 0; j < nc; j++ ) if( y[ j ][ i ] == BAD ) good = 0;
      printf( " %d", good );
   }
   printf( "\n" );
}

static void cases( const char *name, void *p ) {
   AstRegion *r = p;
   int nc = astGetI( r, "Naxes" );
   printf( "== %s\n", name );
   if( failed() ) return;
   tran( r, nc );
   astSetI( r, "Closed", 0 );
   tran( r, nc );
   astNegate( r );
   astSetI( r, "Closed", 1 );
   tran( r, nc );
   astSetI( r, "Closed", 0 );
   tran( r, nc );
   astNegate( r );
   astSetI( r, "Closed", 1 );
}

static void attr( const char *name, void *p ) {
   AstRegion *r = p;
   double lb[ 3 ], ub[ 3 ], pts[ 40 ];
   int i, j, n, b, nc;
   cases( name, r );
   nc = astGetI( r, "Naxes" );
   printf( "== %s_attr\n", name );
   b = astGetI( r, "Bounded" );
   if( !failed() ) printf( "bounded %d\n", b );
   astGetRegionBounds( r, lb, ub );
   if( !failed() ) {
      printf( "bounds" );
      for( i = 0; i < nc; i++ ) printf( " %.17g", lb[ i ] );
      for( i = 0; i < nc; i++ ) printf( " %.17g", ub[ i ] );
      printf( "\n" );
   }
   astGetRegionPoints( r, 0, 0, &n, NULL );
   if( failed() ) return;
   astGetRegionPoints( r, n, nc, &n, pts );
   if( failed() ) return;
   printf( "points %d", n );
   for( j = 0; j < nc; j++ ) {
      for( i = 0; i < n; i++ ) printf( " %.17g", pts[ j*n + i ] );
   }
   printf( "\n" );
}

static AstInterval *interval( int nc, double l1, double l2, double u1, double u2 ) {
   double lb[ 2 ], ub[ 2 ];
   lb[ 0 ] = l1;
   lb[ 1 ] = l2;
   ub[ 0 ] = u1;
   ub[ 1 ] = u2;
   return astInterval( astFrame( nc, " " ), lb, ub, NULL, " " );
}

int main( void ) {
   const double inf = INFINITY;
   int status = 0;
   double lo[] = { 0.0, 0.0 }, hi[] = { 1.0, 1.0 }, rad = 1.0;
   double p1[] = { 2.0, 0.0 }, p2[] = { 0.0, 1.0 };
   double verts[] = { 0.0, 2.0, 0.0, 0.0, 0.0, 2.0 };
   double few[] = { 0.5, 1.0, 0.5, 2.0 };
   double pinf[] = { 0.5, inf, 0.5, 0.5, 0.5, -inf };
   AstRegion *box, *circle;

   astWatch( &status );
   astBegin;

   box = (AstRegion *) astBox( astFrame( 2, " " ), 1, lo, hi, NULL, " " );
   circle = (AstRegion *) astCircle( astFrame( 2, " " ), 1, lo, &rad, NULL, " " );
   cases( "box", box );
   cases( "circle", circle );
   cases( "ellipse", astEllipse( astFrame( 2, " " ), 0, lo, p1, p2, NULL, " " ) );
   cases( "polygon", astPolygon( astFrame( 2, " " ), 3, 3, verts, NULL, " " ) );
   cases( "pointlist", astPointList( astFrame( 2, " " ), 2, 2, 2, few, NULL, " " ) );
   cases( "nullregion", astNullRegion( astFrame( 2, " " ), NULL, " " ) );
   cases( "interval", interval( 2, 0.0, 0.0, 1.0, 1.0 ) );
   cases( "interval_half", interval( 2, 0.0, BAD, BAD, 1.0 ) );
   cases( "interval_excluded", interval( 2, 1.0, 0.0, 0.0, 1.0 ) );
   cases( "interval_none", interval( 2, BAD, BAD, BAD, BAD ) );
   cases( "cmpregion_and", astCmpRegion( box, circle, AST__AND, " " ) );
   cases( "cmpregion_or", astCmpRegion( box, circle, AST__OR, " " ) );
   cases( "prism", astPrism( circle, interval( 1, 0.0, 0.0, BAD, 0.0 ), " " ) );
   cases( "sky_circle", astCircle( astSkyFrame( " " ), 1, lo, &rad, NULL, " " ) );
   cases( "sky_polygon", astPolygon( astSkyFrame( " " ), 3, 3, verts, NULL, " " ) );

   attr( "interval_upper_inf", interval( 1, 0.0, 0.0, inf, 0.0 ) );
   attr( "interval_lower_inf", interval( 1, -inf, 0.0, 1.0, 0.0 ) );
   attr( "interval_all_inf", interval( 1, -inf, 0.0, inf, 0.0 ) );
   attr( "interval_inf_and_missing", interval( 1, 0.0, 0.0, BAD, 0.0 ) );
   attr( "interval_missing_to_inf", interval( 1, BAD, 0.0, inf, 0.0 ) );
   attr( "interval_two_axes", interval( 2, 0.0, 0.0, inf, 1.0 ) );
   attr( "pointlist_inf", astPointList( astFrame( 2, " " ), 3, 2, 3, pinf, NULL, " " ) );

   astEnd;
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off
 * probes.sh source: path
 * probes.sh stderr: merged
 * probes.sh output: region_infinite_point_probe.out build-ast-nofma
 */
