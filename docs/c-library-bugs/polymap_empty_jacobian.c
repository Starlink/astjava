/* polymap_empty_jacobian: the iterative inverse of a PolyMap whose forward
   transformation has no terms writes through a null pointer.  A forward
   coefficient of zero is not kept, but the transformation is still
   defined, so the PolyMap has an iterative inverse by default.  GetJacobian
   allocates room for as many coefficients as the forward transformation
   holds, none here, and astMalloc gives a null pointer for none; each
   column then has no terms, and GetJacobian writes the single zero
   coefficient that describes an empty column into that buffer.  The
   sanitiser build reports a store to a null pointer in GetJacobian and
   stops; the intended result is a bad position, as for any singular
   Jacobian. */
#include <stdio.h>
#include "ast.h"

int main( void ) {
   int status = 0;
   double cf[] = { 0.0, 1, 1 };
   double y = 1.0, x = 0.0;
   astWatch( &status );
   AstPolyMap *pm = astPolyMap( 1, 1, 1, cf, 0, NULL, " " );
   printf( "TranInverse %d IterInverse %d\n", astGetI( pm, "TranInverse" ),
           astGetI( pm, "IterInverse" ) );
   astTran1( pm, 1, &y, 0, &x );
   printf( "x %.17g bad %d\n", x, x == AST__BAD );
   printf( "status %d\n", status );
   return 0;
}
