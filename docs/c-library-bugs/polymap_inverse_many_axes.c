/* polymap_inverse_many_axes: a PolyMap that doubles each of 256 axes has an
   iterative inverse, but using it is an error, where a PolyMap of 255 axes
   gives the right position.  GetJacobian makes one PolyMap whose outputs are
   those of the original and all their derivatives, 256*257 = 65792 of them,
   and no Mapping can have more than AST__MXAXES, 65536. */
#include <stdio.h>
#include <stdlib.h>
#include "ast.h"

int main( void ) {
   int status = 0;
   astWatch( &status );
   for( int n = 255; n <= 256; n++ ) {
      double *cf = calloc( n*( n + 2 ), sizeof( *cf ) );
      double *y = calloc( n, sizeof( *y ) );
      double *x = calloc( n, sizeof( *x ) );
      for( int i = 0; i < n; i++ ) {
         cf[ i*( n + 2 ) ] = 2.0;
         cf[ i*( n + 2 ) + 1 ] = i + 1;
         cf[ i*( n + 2 ) + 2 + i ] = 1;
         y[ i ] = i;
      }
      AstPolyMap *pm = astPolyMap( n, n, n, cf, 0, NULL, " " );
      printf( "%d axes: TranInverse %d\n", n, astGetI( pm, "TranInverse" ) );
      astTranN( pm, 1, n, 1, y, 0, n, 1, x );
      printf( "x[3] %.17g (1.5 is right) status %d\n", x[ 3 ], status );
      astClearStatus;
      free( cf );
      free( y );
      free( x );
   }
   return 0;
}
