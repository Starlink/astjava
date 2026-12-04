/* region_grid_probe -- the grid of a PointList in the pinned C library
 * (astGetRegionMesh with surface 0: region.c RegBaseGrid, which transforms
 * the grid over the bounding box with the PointList in one call to
 * astTransform; pointlist.c Transform, which moves the PointList's
 * uncertainty to each of its points and back), and the uncertainty the
 * PointList is left with.
 *
 * The "edge" cases are the PointList (0, 0), (-99, -99) with MeshSize 10000,
 * whose first grid is 100 by 100 points at whole numbers, and a Box
 * uncertainty of half-width w a little more than a whole number.  Moving
 * the uncertainty to (-99, -99) and back leaves its half-width the whole
 * number, so a grid point at distance w from (0, 0), near the end of the
 * grid, is inside the uncertainty as it is set and on its edge after one
 * transformation.  The other cases are PointLists whose uncertainty is the
 * default one, at MeshSize 200, whose grids grow to about two million
 * points.
 *
 * Each case starts with a line "== <name>".  A "grid" line gives the number
 * of grid points and a 64-bit FNV-1a hash of the bytes of their values,
 * axis by axis, each value's bytes taken from the least significant.  An
 * "unc" line gives astGetRegionPoints of astGetUnc( region, 1 ): the number
 * of points, then each axis's values.  A "status" line reports a failed
 * call.  Values are written with %.17g. */
#include <math.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "ast.h"

static int failed( void ) {
   if( !astOK ) {
      printf( "status %d\n", astStatus );
      astClearStatus;
      return 1;
   }
   return 0;
}

static void title( const char *name ) {
   printf( "== %s\n", name );
}

static void grid( AstRegion *r ) {
   double *pts;
   int n, i, k;
   uint64_t h = 0xcbf29ce484222325ULL, b;
   astGetRegionMesh( r, 0, 0, 2, &n, NULL );
   if( failed() ) return;
   pts = malloc( sizeof( double )*2*n );
   astGetRegionMesh( r, 0, n, 2, &n, pts );
   if( failed() ) {
      free( pts );
      return;
   }
   for( i = 0; i < 2*n; i++ ) {
      memcpy( &b, pts + i, sizeof( b ) );
      for( k = 0; k < 8; k++ ) {
         h ^= ( b >> ( 8*k ) ) & 0xff;
         h *= 0x100000001b3ULL;
      }
   }
   printf( "grid %d %016llx\n", n, (unsigned long long) h );
   free( pts );
}

static void unc( AstRegion *r ) {
   double pts[ 2 ][ 2 ];
   int n, i, j;
   AstRegion *u = astGetUnc( r, 1 );
   astGetRegionPoints( u, 2, 2, &n, (double *) pts );
   if( failed() ) return;
   printf( "unc %d", n );
   for( j = 0; j < 2; j++ ) {
      for( i = 0; i < n; i++ ) printf( " %.17g", pts[ j ][ i ] );
   }
   printf( "\n" );
   u = astAnnul( u );
}

static void edge( const char *name, double w ) {
   double cen[ 2 ] = { 0.0, 0.0 }, corner[ 2 ], pts[ 4 ] = { 0.0, -99.0, 0.0, -99.0 };
   AstRegion *u, *pl;
   corner[ 0 ] = w;
   corner[ 1 ] = w;
   title( name );
   u = (AstRegion *) astBox( astFrame( 2, " " ), 0, cen, corner, NULL, " " );
   pl = (AstRegion *) astPointList( astFrame( 2, " " ), 2, 2, 2, pts, u, " " );
   astSetI( pl, "MeshSize", 10000 );
   grid( pl );
   unc( pl );
}

static void plist( const char *name, int n, const double *xy ) {
   double pts[ 6 ];
   int i;
   AstRegion *pl;
   for( i = 0; i < n; i++ ) {
      pts[ i ] = xy[ 2*i ];
      pts[ n + i ] = xy[ 2*i + 1 ];
   }
   title( name );
   pl = (AstRegion *) astPointList( astFrame( 2, " " ), n, 2, n, pts, NULL, " " );
   astSetI( pl, "MeshSize", 200 );
   grid( pl );
   unc( pl );
}

int main( void ) {
   astBegin;
   edge( "edge_2", nextafter( 2.0, 3.0 ) );
   edge( "edge_3", nextafter( 3.0, 4.0 ) );
   {
      double a[ 4 ] = { 1.0, 1.0, 2.0, 2.0 };
      double b[ 4 ] = { 0.1, 0.3, 0.7, 0.9 };
      double c[ 4 ] = { 1000.0, -7.3, 1001.0, -6.3 };
      double d[ 6 ] = { 0.0, 0.0, 1.0, 1.0, 0.5, 0.5 };
      double e[ 4 ] = { 3.3, 1.7, 5.9, 2.2 };
      plist( "default_a", 2, a );
      plist( "default_b", 2, b );
      plist( "default_c", 2, c );
      plist( "default_d", 3, d );
      plist( "default_e", 2, e );
   }
   astEnd;
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off
 * probes.sh source: path
 * probes.sh stderr: merged
 * probes.sh output: region_grid_probe.out build-ast-nofma
 */
