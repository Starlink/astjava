/* regiondisc_negated_error.c: astGetRegionDisc of a negated NullRegion fails,
   and leaves the Region no longer negated. */
#include <stdio.h>
#include "ast.h"

int main( void ) {
   int status = 0, error;
   double centre[ 2 ] = { 0.0, 0.0 }, radius = 0.0;
   AstNullRegion *reg;

   astWatch( &status );
   reg = astNullRegion( astFrame( 2, " " ), NULL, "Negated=1" );
   printf( "Negated %d\n", astGetI( reg, "Negated" ) );
   astGetRegionDisc( reg, centre, &radius );
   error = status;
   astClearStatus;
   printf( "status %d, Negated %d\n", error, astGetI( reg, "Negated" ) );
   return 0;
}
