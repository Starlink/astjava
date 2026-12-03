/* region_and_open_prism_probe -- astOverlap of a Circle and the AND of a
 * Prism with an open end and another Circle, by the C library.
 *
 * The Prism is the Interval x >= 0 extruded along the Box 0 <= y <= 1,
 * which has no boundary mesh of its own; the AND holds it and the Circle of
 * radius 3 about (5, 0.5), and the other Region is the Circle of radius 3
 * about (0, 0.5). The "overlap" lines give astOverlap( and, circle ), then
 * astOverlap( circle, and ), for which region.c BndBaseMesh, asked for the
 * part of the Prism's boundary inside a box, reports that it cannot find it
 * (93432265). The last case asks for the boundary mesh of the AND of the
 * Prism and the Circle of radius 0.25 about (0, 0.5), whose bounds cross
 * the open end of the Prism.
 *
 * Each case starts with a line "== <name>". A "status" line gives the
 * status of a failed call.
 *
 * Built against the C library at 51123135 with its static libraries, as
 * the recipe at the end says. */
#include <stdio.h>
#include "ast.h"

static AstRegion *circle( double x, double y, double r ) {
   double cen[ 2 ];
   cen[ 0 ] = x;
   cen[ 1 ] = y;
   return (AstRegion *) astCircle( astFrame( 2, " " ), 1, cen, &r, NULL, " " );
}

int main( void ) {
   double lb = 0.0, ub = AST__BAD, l0 = 0.0, u1 = 1.0;
   AstRegion *open, *side, *prism, *and;
   int np, r;

   setvbuf( stdout, NULL, _IONBF, 0 );
   astBegin;
   open = (AstRegion *) astInterval( astFrame( 1, " " ), &lb, &ub, NULL, " " );
   side = (AstRegion *) astBox( astFrame( 1, " " ), 1, &l0, &u1, NULL, " " );
   prism = (AstRegion *) astPrism( open, side, " " );
   and = (AstRegion *) astCmpRegion( prism, circle( 5.0, 0.5, 3.0 ), AST__AND, " " );
   printf( "== and_of_open_prism_and_circle\n" );
   r = astOverlap( and, circle( 0.0, 0.5, 3.0 ) );
   if( astOK ) {
      printf( "overlap %d\n", r );
   } else {
      printf( "status %d\n", astStatus );
      astClearStatus;
   }
   printf( "== circle_and_of_open_prism\n" );
   r = astOverlap( circle( 0.0, 0.5, 3.0 ), and );
   if( astOK ) {
      printf( "overlap %d\n", r );
   } else {
      printf( "status %d\n", astStatus );
      astClearStatus;
   }
   printf( "== mesh_of_and_of_open_prism_and_small_circle\n" );
   and = (AstRegion *) astCmpRegion( prism, circle( 0.0, 0.5, 0.25 ), AST__AND, " " );
   astGetRegionMesh( and, 1, 0, 2, &np, NULL );
   if( astOK ) {
      printf( "npoint %d\n", np );
   } else {
      printf( "status %d\n", astStatus );
      astClearStatus;
   }
   astEnd;
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off
 * probes.sh source: path
 * probes.sh stderr: merged
 * probes.sh output: region_and_open_prism_probe.out build-ast-nofma
 */
