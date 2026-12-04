/* region_polygon_infinite_probe -- Polygons with a vertex at infinity, by
 * the pinned C library: astInitPolygon refuses a vertex equal to AST__BAD
 * alone, so an infinite value is a vertex, and the Polygon's membership,
 * bounds, defining points, uncertainty, boundary mesh, overlaps, masks,
 * mapping and simplification, and its dump read back, take it as a number.
 *
 * The output is that of region_polygon_probe: each "tran" line gives, for
 * each test point, 1 if astTran2 leaves it good and 0 if it makes it bad;
 * "bounded" is astGetBounded; "negated" is the Negated attribute; "bounds"
 * the lower then upper bound on each axis from astGetRegionBounds; "unc"
 * the class, Negated and bounds of astGetUnc; "points" the number of
 * points then their values from astGetRegionPoints; "mesh" the number of
 * points then their values from astGetRegionMesh, and "grid" the same for
 * the grid of points inside (surface 0); "mask" the count astMaskD
 * returns and then the array, for the grid of pixel centres 0 to 5 on the
 * first axis and 0 to 4 on the second, the array starting as 0, 1, 2 in
 * turn and the pixels inside set to 9; "overlap" astOverlap( a, b ), then
 * astOverlap( b, a ); "class" the class of an astSimplify. Mapped Regions
 * are made by the protected astMapRegion, so that they keep their
 * FrameSets. A "dump" case gives astShow of the Polygon, and a "reload"
 * case astShow of the Polygon written by a Channel and read back, then the
 * membership, bounds and points of what was read.
 *
 * The test points are finite: a position with an infinite value is bad in
 * this library, as in the Rust port, whatever the Region.
 *
 * Each case starts with a line "== <name>". A "status" line gives the
 * status of a failed call. Values are written with %.17g. */
#include <math.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "ast.h"

/* Protected functions, which take and give pointers rather than IDs. */
AstRegion *astMapRegion_( AstRegion *, AstMapping *, AstFrame *, int * );
int astRegPins_( AstRegion *, AstPointSet *, AstRegion *, int **, int * );
AstPointSet *astRegMesh_( AstRegion *, int * );
AstPointSet *astPointSet_( AstDim, int, const char *, int *, ... );
double **astGetPoints_( AstPointSet *, int * );
AstDim astGetNpoint_( const AstPointSet *, int * );
void *astFree_( void *, int * );

#define BAD AST__BAD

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

static AstFrame *frame( int n, const char *domain ) {
   AstFrame *f = astFrame( n, " " );
   if( domain ) astSetC( f, "Domain", domain );
   return f;
}

/* A Polygon of "n" vertices given as x, y pairs. */
static AstRegion *poly( AstFrame *f, int n, const double *xy, AstRegion *unc ) {
   double v[ 40 ];
   int i;
   for( i = 0; i < n; i++ ) {
      v[ i ] = xy[ 2*i ];
      v[ n + i ] = xy[ 2*i + 1 ];
   }
   return (AstRegion *) astPolygon( f, n, n, v, unc, " " );
}

static AstRegion *box2( double x1, double y1, double x2, double y2 ) {
   double lb[ 2 ], ub[ 2 ];
   lb[ 0 ] = x1;
   lb[ 1 ] = y1;
   ub[ 0 ] = x2;
   ub[ 1 ] = y2;
   return (AstRegion *) astBox( frame( 2, NULL ), 1, lb, ub, NULL, " " );
}

static AstRegion *circle2( double cx, double cy, double r ) {
   double c[ 2 ];
   c[ 0 ] = cx;
   c[ 1 ] = cy;
   return (AstRegion *) astCircle( frame( 2, NULL ), 1, c, &r, NULL, " " );
}

/* Which of "np" points, given as x, y pairs, "r" leaves good. */
static void tran( AstRegion *r, int np, const double *pts ) {
   double x[ 40 ], y[ 40 ], xo[ 40 ], yo[ 40 ];
   int i;
   for( i = 0; i < np; i++ ) {
      x[ i ] = pts[ 2*i ];
      y[ i ] = pts[ 2*i + 1 ];
   }
   astTran2( r, np, x, y, 1, xo, yo );
   if( failed() ) return;
   printf( "tran" );
   for( i = 0; i < np; i++ ) {
      printf( " %d", ( xo[ i ] != AST__BAD && yo[ i ] != AST__BAD ) ? 1 : 0 );
   }
   printf( "\n" );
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

static void bounded( AstRegion *r ) {
   int b = astGetI( r, "Bounded" );
   if( failed() ) return;
   printf( "bounded %d\n", b );
}

static void negated( AstRegion *r ) {
   int b = astGetI( r, "Negated" );
   if( failed() ) return;
   printf( "negated %d\n", b );
}

static void unc( AstRegion *r, int def ) {
   AstRegion *u = astGetUnc( r, def );
   if( failed() ) return;
   if( !u ) {
      printf( "unc none\n" );
      return;
   }
   printf( "unc %s %d\n", astGetC( u, "Class" ), astGetI( u, "Negated" ) );
   bounds( u );
}

static void points( AstRegion *r ) {
   double pts[ 40 ];
   int n, i, j, nc = astGetI( r, "Naxes" );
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

static void mesh( AstRegion *r ) {
   double *pts;
   int n, i, j;
   astGetRegionMesh( r, 1, 0, 2, &n, NULL );
   if( failed() ) return;
   pts = malloc( sizeof( double )*2*n );
   astGetRegionMesh( r, 1, n, 2, &n, pts );
   if( failed() ) {
      free( pts );
      return;
   }
   printf( "mesh %d", n );
   for( j = 0; j < 2; j++ ) {
      for( i = 0; i < n; i++ ) printf( " %.17g", pts[ j*n + i ] );
   }
   printf( "\n" );
   free( pts );
}

static void domain( AstRegion *r ) {
   const char *d = astGetC( r, "Domain" );
   if( failed() ) return;
   printf( "domain %s\n", d );
}

static void overlap( const char *name, AstRegion *a, AstRegion *b ) {
   int ab, ba;
   title( name );
   ab = astOverlap( a, b );
   if( failed() ) return;
   ba = astOverlap( b, a );
   if( failed() ) return;
   printf( "overlap %d %d\n", ab, ba );
}

/* A PointSet (a pointer, not an ID) of "np" 2-D points given as x, y pairs. */
static AstPointSet *pset2( int np, const double *xy ) {
   AstPointSet *ps = astPointSet_( np, 2, " ", astGetStatusPtr );
   double **ptr = astGetPoints_( ps, astGetStatusPtr );
   int i;
   for( i = 0; i < np; i++ ) {
      ptr[ 0 ][ i ] = xy[ 2*i ];
      ptr[ 1 ][ i ] = xy[ 2*i + 1 ];
   }
   return ps;
}

/* astRegPins of "r" and "ps", and its mask. */
static void pins( AstRegion *r, AstPointSet *ps, AstRegion *u ) {
   int *mask = NULL;
   int i, np, result;
   result = astRegPins_( astMakePointer( r ), ps, u ? astMakePointer( u ) : NULL,
                         &mask, astGetStatusPtr );
   if( failed() ) return;
   np = (int) astGetNpoint_( ps, astGetStatusPtr );
   printf( "pins %d", result );
   for( i = 0; i < np; i++ ) printf( " %d", mask[ i ] );
   printf( "\n" );
   mask = astFree_( mask, astGetStatusPtr );
}

/* astMaskD of a copy of "r0" over pixels 0 to 5 by 0 to 4, with no Mapping. */
static void mask( AstRegion *r0, int inside ) {
   double d[ 30 ];
   int lbnd[ 2 ] = { 0, 0 }, ubnd[ 2 ] = { 5, 4 };
   int i, count;
   AstRegion *r = astCopy( r0 );
   for( i = 0; i < 30; i++ ) d[ i ] = i % 3;
   count = astMaskD( r, NULL, inside, 2, lbnd, ubnd, d, 9.0 );
   if( failed() ) return;
   printf( "mask %d", count );
   for( i = 0; i < 30; i++ ) printf( " %.17g", d[ i ] );
   printf( "\n" );
}

static void simpvertices( AstRegion *r ) {
   int v = astGetI( r, "SimpVertices" );
   int t = astTest( r, "SimpVertices" );
   if( failed() ) return;
   printf( "simpvertices %d %d\n", v, t );
}

static void show( const char *name, AstObject *obj ) {
   title( name );
   astShow( obj );
   failed();
}

/* The Region "r" mapped by "map" into a 2-D Frame, unsimplified. */
static AstRegion *mapped( AstRegion *r, AstMapping *map ) {
   return astMakeId( astMapRegion_( astMakePointer( r ), astMakePointer( map ),
                                    astMakePointer( frame( 2, NULL ) ), astGetStatusPtr ) );
}

static char dumptext[ 200000 ];
static size_t dumppos;

static void sink( const char *line ) {
   strcat( dumptext, line );
   strcat( dumptext, "\n" );
}

static const char *source( void ) {
   static char line[ 1000 ];
   size_t n;
   if( !dumptext[ dumppos ] ) return NULL;
   n = strcspn( dumptext + dumppos, "\n" );
   memcpy( line, dumptext + dumppos, n );
   line[ n ] = 0;
   dumppos += n + 1;
   return line;
}

/* The Polygon "r" written by a Channel and read back, shown. */
static AstRegion *reload( AstRegion *r ) {
   AstChannel *ch;
   AstObject *back;
   dumptext[ 0 ] = 0;
   dumppos = 0;
   ch = astChannel( NULL, sink, " " );
   astWrite( ch, r );
   ch = astAnnul( ch );
   ch = astChannel( source, NULL, " " );
   back = astRead( ch );
   ch = astAnnul( ch );
   if( failed() ) return NULL;
   astShow( back );
   if( failed() ) return NULL;
   return (AstRegion *) back;
}

/* The grid of points inside "r" (astGetRegionMesh with surface 0). */
static void grid( AstRegion *r ) {
   double *pts;
   int n, i, j;
   astGetRegionMesh( r, 0, 0, 2, &n, NULL );
   if( failed() ) return;
   pts = malloc( sizeof( double )*2*n );
   astGetRegionMesh( r, 0, n, 2, &n, pts );
   if( failed() ) {
      free( pts );
      return;
   }
   printf( "grid %d", n );
   for( j = 0; j < 2; j++ ) {
      for( i = 0; i < n; i++ ) printf( " %.17g", pts[ j*n + i ] );
   }
   printf( "\n" );
   free( pts );
}

/* Every case for the Polygon of the "n" vertices "xy". */
static void cases( const char *name, int n, const double *xy, int np, const double *pts ) {
   char ttl[ 80 ];
   AstRegion *p, *q, *u, *v;
   sprintf( ttl, "%s", name );
   title( ttl );
   p = poly( frame( 2, NULL ), n, xy, NULL );
   if( failed() ) return;
   points( p );
   bounded( p );
   bounds( p );
   tran( p, np, pts );
   unc( p, 1 );
   mesh( p );

   sprintf( ttl, "%s_grid", name );
   title( ttl );
   grid( p );

   sprintf( ttl, "%s_negated", name );
   title( ttl );
   q = astCopy( p );
   astNegate( q );
   tran( q, np, pts );
   bounded( q );

   sprintf( ttl, "%s_open", name );
   title( ttl );
   q = astCopy( p );
   astSetI( q, "Closed", 0 );
   tran( q, np, pts );

   sprintf( ttl, "%s_mask", name );
   title( ttl );
   mask( p, 1 );
   mask( p, 0 );

   sprintf( ttl, "%s_overlap_self", name );
   overlap( ttl, p, p );
   sprintf( ttl, "%s_overlap_box", name );
   overlap( ttl, p, box2( 0.0, 0.0, 1.0, 1.0 ) );
   sprintf( ttl, "%s_overlap_far_box", name );
   overlap( ttl, p, box2( 10.0, 10.0, 11.0, 11.0 ) );
   sprintf( ttl, "%s_overlap_circle", name );
   overlap( ttl, p, circle2( 0.2, 0.2, 0.1 ) );

   sprintf( ttl, "%s_mapped_zoom", name );
   title( ttl );
   u = mapped( p, (AstMapping *) astZoomMap( 2, 2.0, " " ) );
   if( !failed() ) {
      tran( u, np, pts );
      bounds( u );
      points( u );
      v = astSimplify( u );
      if( !failed() ) {
         printf( "class %s\n", astGetC( v, "Class" ) );
         negated( v );
         points( v );
         tran( v, np, pts );
      }
   }

   sprintf( ttl, "%s_simplify", name );
   title( ttl );
   v = astSimplify( p );
   if( !failed() ) {
      printf( "class %s\n", astGetC( v, "Class" ) );
      points( v );
   }

   sprintf( ttl, "%s_dump", name );
   show( ttl, (AstObject *) p );

   sprintf( ttl, "%s_reload", name );
   title( ttl );
   q = reload( p );
   if( q ) {
      tran( q, np, pts );
      bounds( q );
      points( q );
   }
}

int main( void ) {
   double inf = INFINITY;
   double right[ 6 ], left[ 6 ], up[ 6 ], diag[ 6 ], corner[ 6 ], all[ 6 ], sq[ 8 ];
   double pts[ 20 ] = { 1.0, 2.0, 50.0, 50.0, 0.0, 0.0, -1.0, -1.0, 0.1, 0.1,
                        0.5, 0.25, 0.0, 0.5, 3.0, 0.5, 0.5, 3.0, 1.0e300, 0.5 };

   setvbuf( stdout, NULL, _IONBF, 0 );
   astBegin;

/* The Rust port's case, (0, 0), (inf, 0), (0, 1), and others with one or
   more vertices at infinity. */
   right[ 0 ] = 0.0; right[ 1 ] = 0.0; right[ 2 ] = inf; right[ 3 ] = 0.0; right[ 4 ] = 0.0; right[ 5 ] = 1.0;
   left[ 0 ] = 0.0; left[ 1 ] = 0.0; left[ 2 ] = 0.0; left[ 3 ] = 1.0; left[ 4 ] = -inf; left[ 5 ] = 0.0;
   up[ 0 ] = 0.0; up[ 1 ] = 0.0; up[ 2 ] = 1.0; up[ 3 ] = 0.0; up[ 4 ] = 0.0; up[ 5 ] = inf;
   diag[ 0 ] = 0.0; diag[ 1 ] = 0.0; diag[ 2 ] = inf; diag[ 3 ] = inf; diag[ 4 ] = 0.0; diag[ 5 ] = 1.0;
   corner[ 0 ] = -inf; corner[ 1 ] = -inf; corner[ 2 ] = 1.0; corner[ 3 ] = 0.0; corner[ 4 ] = 0.0; corner[ 5 ] = 1.0;
   all[ 0 ] = inf; all[ 1 ] = 0.0; all[ 2 ] = 0.0; all[ 3 ] = inf; all[ 4 ] = -inf; all[ 5 ] = -inf;
   sq[ 0 ] = 0.0; sq[ 1 ] = 0.0; sq[ 2 ] = 1.0; sq[ 3 ] = 0.0; sq[ 4 ] = inf; sq[ 5 ] = 1.0; sq[ 6 ] = 0.0; sq[ 7 ] = 1.0;

   cases( "right", 3, right, 10, pts );
   cases( "left", 3, left, 10, pts );
   cases( "up", 3, up, 10, pts );
   cases( "diag", 3, diag, 10, pts );
   cases( "corner", 3, corner, 10, pts );
   cases( "all", 3, all, 10, pts );
   cases( "square", 4, sq, 10, pts );

   astEnd;
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off
 * probes.sh source: path
 * probes.sh stderr: merged
 * probes.sh output: region_polygon_infinite_probe.out build-ast-nofma
 */
