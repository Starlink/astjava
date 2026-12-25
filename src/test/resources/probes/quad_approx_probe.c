/* quad_approx_probe.c: astQuadApprox where some or all of the outputs of the
 * Mapping are bad or infinite, for a box of no width, and for fewer than three
 * points on an axis.
 */
#include <math.h>
#include <stdio.h>
#include "ast.h"

static void fit( const char *name, void *map, double x0, double x1, int nx, int ny ) {
   double lbnd[ 2 ] = { x0, -1.0 }, ubnd[ 2 ] = { x1, 2.0 }, coeffs[ 12 ], rms = -1.0;
   int i, ok, nc = 6*astGetI( map, "Nout" );

   for( i = 0; i < 12; i++ ) coeffs[ i ] = -99.0;
   ok = astQuadApprox( map, lbnd, ubnd, nx, ny, coeffs, &rms );
   printf( "== %s\nreturned %d status %d\nrms %.17g\nfit", name, ok, astStatus, rms );
   for( i = 0; i < nc; i++ ) printf( " %.17g", coeffs[ i ] );
   printf( "\n" );
   astClearStatus;
}

int main( void ) {
   int status = 0;
   int inperm[ 2 ] = { 1, 2 }, allbad[ 2 ] = { -1, -1 };
   int second[ 2 ] = { 1, -1 }, first[ 2 ] = { -1, 2 };
   double bad = AST__BAD, shifts[ 2 ] = { INFINITY, 1.0 };
   double row[] = { 2.0, 1.0, 0.0, 0.0, 3.0, 1.0, 1.0, 0.0, 4.0, 1.0, 0.0, 1.0,
                    5.0, 1.0, 1.0, 1.0, 6.0, 1.0, 2.0, 0.0, 7.0, 1.0, 0.0, 2.0 };
   AstPolyMap *poly;

   astWatch( &status );
   astBegin;
   fit( "all_bad", astPermMap( 2, inperm, 2, allbad, &bad, " " ), 0.0, 4.0, 5, 5 );
   fit( "second_bad", astPermMap( 2, inperm, 2, second, &bad, " " ), 0.0, 4.0, 5, 5 );
   fit( "first_bad", astPermMap( 2, inperm, 2, first, &bad, " " ), 0.0, 4.0, 5, 5 );
   fit( "no_width", astUnitMap( 2, " " ), 3.0, 3.0, 5, 5 );
   fit( "infinite", astShiftMap( 2, shifts, " " ), 0.0, 4.0, 3, 3 );
   poly = astPolyMap( 2, 1, 6, row, 0, NULL, " " );
   fit( "three_points", poly, 0.0, 4.0, 3, 3 );
   fit( "one_point", poly, 0.0, 4.0, 1, 1 );
   fit( "no_points", poly, 0.0, 4.0, 0, -5 );
   fit( "reversed", poly, 4.0, 0.0, 4, 6 );
   astEnd;
   return status;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off
 * probes.sh source: name
 * probes.sh stderr: dropped
 * probes.sh output: quad_approx_probe.out build-ast-nofma
 */
