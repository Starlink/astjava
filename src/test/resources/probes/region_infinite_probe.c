/* region_infinite_probe -- Boxes, Circles and Ellipses with a coordinate at
 * infinity, by the pinned C library: astInitBox, astInitCircle and
 * astInitEllipse refuse a value equal to AST__BAD alone, so an infinite
 * value is a coordinate, and the Region's membership, bounds, defining
 * points, uncertainty, boundary mesh and grid, overlaps, masks, mapping and
 * simplification, and its dump read back, take it as a number.
 *
 * The output is that of region_polygon_infinite_probe: each "tran" line
 * gives, for each test point, 1 if astTran2 leaves it good and 0 if it makes
 * it bad; "bounded" is astGetBounded; "negated" is the Negated attribute;
 * "bounds" the lower then upper bound on each axis from astGetRegionBounds;
 * "unc" the class, Negated and bounds of astGetUnc; "points" the number of
 * points then their values from astGetRegionPoints; "mesh" the number of
 * points then their values from astGetRegionMesh, and "grid" the same for
 * the grid of points inside (surface 0); "mask" the count astMaskD returns
 * and then the array, for the grid of pixel centres 0 to 5 on the first
 * axis and 0 to 4 on the second, the array starting as 0, 1, 2 in turn and
 * the pixels inside set to 9; "overlap" astOverlap( a, b ), then
 * astOverlap( b, a ); "class" the class of an astSimplify. Mapped Regions
 * are made by the protected astMapRegion, so that they keep their
 * FrameSets. A "dump" case gives astShow of the Region, and a "reload"
 * case astShow of the Region written by a Channel and read back, then the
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
AstPointSet *astRegMesh_( AstRegion *, int * );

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

static void overlap( const char *name, AstRegion *a, AstRegion *b ) {
   int ab, ba;
   title( name );
   ab = astOverlap( a, b );
   if( failed() ) return;
   ba = astOverlap( b, a );
   if( failed() ) return;
   printf( "overlap %d %d\n", ab, ba );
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

/* The Region "r" written by a Channel and read back, shown. */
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

static void cases( const char *name, AstRegion *p, int np, const double *pts ) {
   char ttl[ 80 ];
   AstRegion *q, *u, *v;
   sprintf( ttl, "%s", name );
   title( ttl );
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

static AstRegion *box( int form, double x1, double y1, double x2, double y2 ) {
   double p1[ 2 ], p2[ 2 ];
   p1[ 0 ] = x1;
   p1[ 1 ] = y1;
   p2[ 0 ] = x2;
   p2[ 1 ] = y2;
   return (AstRegion *) astBox( frame( 2, NULL ), form, p1, p2, NULL, " " );
}

static AstRegion *circle( int form, double cx, double cy, double px, double py ) {
   double c[ 2 ], p[ 2 ];
   c[ 0 ] = cx;
   c[ 1 ] = cy;
   p[ 0 ] = px;
   p[ 1 ] = py;
   return (AstRegion *) astCircle( frame( 2, NULL ), form, c, p, NULL, " " );
}

static AstRegion *ellipse( int form, double cx, double cy, double p1x, double p1y,
                           double p2x, double p2y ) {
   double c[ 2 ], p1[ 2 ], p2[ 2 ];
   c[ 0 ] = cx;
   c[ 1 ] = cy;
   p1[ 0 ] = p1x;
   p1[ 1 ] = p1y;
   p2[ 0 ] = p2x;
   p2[ 1 ] = p2y;
   return (AstRegion *) astEllipse( frame( 2, NULL ), form, c, p1, p2, NULL, " " );
}

/* astOverlap of "a" and "b" both ways. */
static void pair( const char *name, AstRegion *a, AstRegion *b ) {
   int ab, ba;
   title( name );
   ab = astOverlap( a, b );
   if( !failed() ) printf( "overlap %d\n", ab );
   ba = astOverlap( b, a );
   if( !failed() ) printf( "overlap %d\n", ba );
}

/* astMaskD of a copy of "r0" through a ZoomMap of 2, inside, over pixels 0 to
   5 by 0 to 4, the array starting as 0, 1, 2 in turn. */
static void maskzoom( const char *name, AstRegion *r0 ) {
   double d[ 30 ];
   int lbnd[ 2 ] = { 0, 0 }, ubnd[ 2 ] = { 5, 4 };
   int i, count;
   AstRegion *r = astCopy( r0 );
   title( name );
   for( i = 0; i < 30; i++ ) d[ i ] = i % 3;
   count = astMaskD( r, (AstMapping *) astZoomMap( 2, 2.0, " " ), 1, 2, lbnd, ubnd, d, 9.0 );
   if( failed() ) return;
   printf( "mask %d", count );
   for( i = 0; i < 30; i++ ) printf( " %.17g", d[ i ] );
   printf( "\n" );
}

/* The bounds of the Prism of "r" and the Interval 0 to 1. */
static void prism( const char *name, AstRegion *r ) {
   double l = 0.0, h = 1.0;
   AstRegion *pr;
   title( name );
   pr = (AstRegion *) astPrism( r, astInterval( astFrame( 1, " " ), &l, &h, NULL, " " ), " " );
   if( failed() ) return;
   bounds( pr );
}

int main( void ) {
   double inf = INFINITY;
   double pts[ 20 ] = { 1.0, 2.0, 50.0, 50.0, 0.0, 0.0, -1.0, -1.0, 0.1, 0.1,
                        0.5, 0.25, 0.0, 0.5, 3.0, 0.5, 0.5, 3.0, 1.0e300, 0.5 };

   setvbuf( stdout, NULL, _IONBF, 0 );
   astBegin;

   cases( "box_corners", box( 1, 0.0, 0.0, inf, 1.0 ), 10, pts );
   cases( "box_centre", box( 0, 0.0, 0.0, inf, 1.0 ), 10, pts );
   cases( "box_negative", box( 1, -inf, -inf, 1.0, 1.0 ), 10, pts );
   cases( "circle_radius", circle( 1, 0.0, 0.0, inf, 0.0 ), 10, pts );
   cases( "circle_centre", circle( 1, inf, 0.0, 1.0, 0.0 ), 10, pts );
   cases( "circle_point", circle( 0, 0.0, 0.0, inf, 0.0 ), 10, pts );
   cases( "ellipse_axis", ellipse( 1, 0.0, 0.0, inf, 1.0, 0.0, 0.0 ), 10, pts );
   cases( "ellipse_point", ellipse( 0, 0.0, 0.0, inf, 0.0, 0.0, 1.0 ), 10, pts );
   cases( "ellipse_centre", ellipse( 1, inf, 0.0, 1.0, 0.5, 0.3, 0.0 ), 10, pts );

/* Two such Regions together, a mask through a Mapping, and a Prism. */
   pair( "pair_circle_radius_ellipse_axis", circle( 1, 0.0, 0.0, inf, 0.0 ),
         ellipse( 1, 0.0, 0.0, inf, 1.0, 0.0, 0.0 ) );
   pair( "pair_box_whole_circle_radius", box( 1, -inf, -inf, inf, inf ), circle( 1, 0.0, 0.0, inf, 0.0 ) );
   pair( "pair_box_corners_circle_radius", box( 1, 0.0, 0.0, inf, 1.0 ), circle( 1, 0.0, 0.0, inf, 0.0 ) );
   pair( "pair_box_corners_circle_point", box( 1, 0.0, 0.0, inf, 1.0 ), circle( 0, 0.0, 0.0, inf, 0.0 ) );
   pair( "pair_box_corners_box_centre", box( 1, 0.0, 0.0, inf, 1.0 ), box( 0, 0.0, 0.0, inf, 1.0 ) );
   maskzoom( "maskzoom_box_whole", box( 1, -inf, -inf, inf, inf ) );
   maskzoom( "maskzoom_box_corners", box( 1, 0.0, 0.0, inf, 1.0 ) );
   maskzoom( "maskzoom_circle_radius", circle( 1, 0.0, 0.0, inf, 0.0 ) );
   prism( "prism_circle_radius", circle( 1, 0.0, 0.0, inf, 0.0 ) );
   prism( "prism_box_whole", box( 1, -inf, -inf, inf, inf ) );

   astEnd;
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off
 * probes.sh source: path
 * probes.sh stderr: merged
 * probes.sh output: region_infinite_probe.out build-ast-nofma
 */
