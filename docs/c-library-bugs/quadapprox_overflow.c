/* quadapprox_overflow.c: astQuadApprox with more grid points than an int holds. */
#include <stdio.h>
#include "ast.h"

int main( void ) {
   int status = 0, ok;
   double lbnd[ 2 ] = { 0.0, 0.0 }, ubnd[ 2 ] = { 1.0, 1.0 }, fit[ 12 ], rms;

   astWatch( &status );
   ok = astQuadApprox( astUnitMap( 2, " " ), lbnd, ubnd, 65536, 65537, fit, &rms );
   printf( "returned %d, status %d\n", ok, status );
   return 0;
}
