/* unitnormmap_bad_centre: a 1-D UnitNormMap whose centre is AST__BAD,
   transforming three points forward.  Transform's bad-centre branch
   sets ptr_out[ point ][ coord_out ], the indices exchanged, so for the
   third point it reads ptr_out[ 2 ], past the end of the array of two
   output coordinate pointers (AddressSanitizer: a READ of size 8), and
   it would write past the end of a coordinate's values were there more
   output coordinates than points. */
#include <stdio.h>
#include "ast.h"

int main( void ) {
   int status = 0;
   astWatch( &status );
   double centre[ 1 ] = { AST__BAD };
   AstUnitNormMap *m = astUnitNormMap( 1, centre, " " );
   double in[ 3 ] = { 1.0, 2.0, 3.0 };
   double out[ 2 ][ 3 ] = { { 7.0, 7.0, 7.0 }, { 7.0, 7.0, 7.0 } };
   astTranN( m, 3, 1, 3, in, 1, 2, 3, &out[ 0 ][ 0 ] );
   for( int k = 0; k < 3; k++ ) {
      printf( "%.17g -> %.17g %.17g\n", in[ k ], out[ 0 ][ k ], out[ 1 ][ k ] );
   }
   printf( "status %d\n", status );
   return 0;
}
