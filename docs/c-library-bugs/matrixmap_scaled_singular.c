/* matrixmap_scaled_singular: MatrixMaps of the singular matrix
   [ 1, s ; 1/s, 1 ], for scales s on each side of the limit at which the
   element 1/s is taken to be zero. */
#include <stdio.h>
#include "ast.h"

int main( void ) {
   static const double scales[] = { 1.0, 1.0e6, 1.0e12, 1.0e13 };
   int status = 0;
   astWatch( &status );
   for( int i = 0; i < 4; i++ ) {
      double s = scales[ i ], m[] = { 1.0, s, 1.0/s, 1.0 };
      AstMatrixMap *map = astMatrixMap( 2, 2, 0, m, " " );
      int inv = astGetI( map, "TranInverse" );
      printf( "scale %.0e: TranInverse %d", s, inv );
      if( inv ) {
         double x = 1.0, y = 3.0, a, b;
         astTran2( map, 1, &x, &y, 0, &a, &b );
         printf( ", inverse of (1,3) is (%.17g,%g)", a, b );
      }
      printf( "\n" );
   }
   return 0;
}
