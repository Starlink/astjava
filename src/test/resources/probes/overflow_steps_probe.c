/* What the C library gives for values that overflow or are infinite where the port computes them
   in several steps: the iterative inverse of PolyMaps and a ChebyMap for infinite targets, and
   astTranGrid, astResampleD and astRebinD through a linear fit whose Mapping overflows inside the grid. */
#include <math.h>
#include <stdio.h>
#include "ast.h"

static void inverse( const char *name, int iter, void *map, int npoint, const double *u, const double *v ) {
   double x[ 16 ], y[ 16 ];
   int i;
   if( v ) {
      astTran2( map, npoint, u, v, 0, x, y );
   } else {
      astTran1( map, npoint, u, 0, x );
   }
   printf( "== %s_%d\n", name, iter );
   for( i = 0; i < npoint; i++ ) {
      if( v ) {
         printf( "%.17g %.17g -> %.17g %.17g\n", u[ i ], v[ i ], x[ i ], y[ i ] );
      } else {
         printf( "%.17g -> %.17g\n", u[ i ], x[ i ] );
      }
   }
}

/* The numbers of values that are NaN, bad, infinite and other. */
static void count( const char *name, int n, const double *z ) {
   int i, nnan = 0, nbad = 0, ninf = 0;
   for( i = 0; i < n; i++ ) {
      if( z[ i ] == AST__BAD ) nbad++; else if( isnan( z[ i ] ) ) nnan++; else if( isinf( z[ i ] ) ) ninf++;
   }
   printf( "== %s\nnan %d bad %d inf %d other %d\n", name, nnan, nbad, ninf, n - nnan - nbad - ninf );
}

int main( void ) {
   double separate[ 16 ] = { 1.5, 1, 0, 0,  2.0, 1, 1, 0,  1.0, 2, 0, 0,  2.5, 2, 0, 1 };
   double mixed[ 24 ] = { 1.5, 1, 0, 0,  2.0, 1, 1, 0,  0.5, 1, 0, 1,  1.0, 2, 0, 0,  2.5, 2, 0, 1,  0.1, 2, 1, 1 };
   double square[ 6 ] = { 2.0, 1, 1,  1.0, 1, 2 };
   double cheb[ 6 ] = { 0.5, 1, 0,  2.0, 1, 1 };
   double lbnd[ 1 ] = { 0.0 }, ubnd[ 1 ] = { 10.0 };
   double u[ 8 ] = { -100.0, -100.0, INFINITY, -INFINITY, INFINITY, AST__BAD, 4.0, AST__BAD };
   double v[ 8 ] = { -INFINITY, INFINITY, 3.0, 3.0, -INFINITY, 6.0, 6.0, INFINITY };
   double w[ 5 ] = { -INFINITY, INFINITY, AST__BAD, 8.0, 1.0 };
   static double grid[ 2*3721 ], in[ 3721 ], out[ 3721 ];
   int lb[ 2 ] = { -20, -20 }, ub[ 2 ] = { 40, 40 }, i, nbad, iter;
   char opts[ 80 ];

   astBegin;
   for( iter = 1; iter <= 20; iter += 19 ) {
      sprintf( opts, "IterInverse=1,NiterInverse=%d,TolInverse=1.0E-10", iter );
      inverse( "separate", iter, astPolyMap( 2, 2, 4, separate, 0, NULL, "%s", opts ), 8, u, v );
      inverse( "mixed", iter, astPolyMap( 2, 2, 6, mixed, 0, NULL, "%s", opts ), 8, u, v );
      inverse( "square", iter, astPolyMap( 1, 1, 2, square, 0, NULL, "%s", opts ), 5, w, NULL );
      inverse( "cheby", iter, astChebyMap( 1, 1, 2, cheb, 0, NULL, lbnd, ubnd, NULL, NULL, "%s", opts ), 5, w, NULL );
   }
   for( i = 0; i < 3721; i++ ) in[ i ] = 1.0;
   for( iter = 0; iter < 2; iter++ ) {
      double fit[ 6 ], dlb[ 2 ] = { -20.0, -20.0 }, dub[ 2 ] = { 40.0, 40.0 }, tol = iter ? 0.5 : 0.0;
      const char *with = iter ? "fit" : "exact";
      char name[ 40 ];
      if( iter ) {
         i = astLinearApprox( astZoomMap( 2, 1.0E307, " " ), dlb, dub, tol, fit );
         count( "linearapprox", 6, fit );
         printf( "result %d\n", i );
      }
      astTranGrid( astZoomMap( 2, 1.0E307, " " ), 2, lb, ub, tol, 50, 1, 2, 3721, grid );
      sprintf( name, "trangrid_%s", with );
      count( name, 2*3721, grid );
      for( i = 0; i < 2; i++ ) {
         int j, k;
         nbad = astResampleD( astZoomMap( 2, 1.0E-307, " " ), 2, lb, ub, in, NULL, i ? AST__LINEAR : AST__NEAREST,
                              NULL, NULL, AST__USEBAD, tol, 50, AST__BAD, 2, lb, ub, lb, ub, out, NULL );
         sprintf( name, "resample_%s_%s", i ? "linear" : "nearest", with );
         count( name, 3721, out );
         printf( "nbad %d\n", nbad );
         for( j = 0; j < 3721; j++ ) out[ j ] = 0.0;
         astRebinD( astZoomMap( 2, 1.0E307, " " ), 0.0, 2, lb, ub, in, NULL, i ? AST__LINEAR : AST__NEAREST, NULL,
                    AST__USEBAD, tol, 50, AST__BAD, 2, lb, ub, lb, ub, out, NULL );
         sprintf( name, "rebin_%s_%s", i ? "linear" : "nearest", with );
         count( name, 3721, out );
         for( j = 0, k = 0; j < 3721; j++ ) if( out[ j ] != 0.0 ) { k = j; break; }
         printf( "first not zero %d value %.17g\n", k, out[ k ] );
      }
   }
   astEnd;
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off
 * probes.sh source: name
 * probes.sh stderr: merged
 * probes.sh output: overflow_steps_probe.out build-ast-nofma
 */
