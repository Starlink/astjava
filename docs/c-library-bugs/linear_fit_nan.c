/* linear_fit_nan: astResampleD through a ZoomMap whose inverse overflows
   inside the output grid, with a tolerance and without.
   The centres of the faces of the grid transform to infinities, so the
   gradients and constants of astLinearApprox's fit are infinite or NaN, and
   so is its error at every test point. LinearApprox (mapping.c) rejects a
   fit with "if( sqrt( err ) > ... )", which a NaN does not satisfy, so it
   reports success. With the tolerance every output pixel is given the value
   of one input pixel and none is reported bad; without it only the pixel at
   the origin is good. */
#include <stdio.h>
#include "ast.h"
int main( void ) {
   static double in[ 3721 ], out[ 3721 ];
   double lbnd[ 2 ] = { -20.0, -20.0 }, ubnd[ 2 ] = { 40.0, 40.0 }, fit[ 6 ];
   int lb[ 2 ] = { -20, -20 }, ub[ 2 ] = { 40, 40 }, status = 0, i, j, nbad, same;
   astWatch( &status );
   for( i = 0; i < 3721; i++ ) in[ i ] = i;
   printf( "astLinearApprox returns %d\n", astLinearApprox( astZoomMap( 2, 1.0E307, " " ), lbnd, ubnd, 0.5, fit ) );
   for( i = 0; i < 6; i++ ) printf( " %g", fit[ i ] );
   printf( "\n" );
   for( i = 0; i < 2; i++ ) {
      nbad = astResampleD( astZoomMap( 2, 1.0E-307, " " ), 2, lb, ub, in, NULL, AST__NEAREST, NULL, NULL,
                           AST__USEBAD, i ? 0.5 : 0.0, 50, AST__BAD, 2, lb, ub, lb, ub, out, NULL );
      for( same = 0, j = 0; j < 3721; j++ ) same += ( out[ j ] == in[ 1240 ] );
      printf( "tolerance %g: %d bad pixels, %d with the value of input pixel 1240\n", i ? 0.5 : 0.0, nbad, same );
   }
   printf( "status %d\n", status );
   return 0;
}
