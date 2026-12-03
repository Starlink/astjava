/* chebymap_inverted_domain: astChebyDomain of an inverted ChebyMap with
   different numbers of inputs and outputs.  ChebyDomain chooses the box
   of the ChebyMap as created that the requested direction of the inverted
   ChebyMap uses, but takes its number of axes from the inverted ChebyMap
   (astGetNin for one branch and astGetNout for the other) where it should
   take that of the box.  For ChebyMap(1, 2) with both boxes, inverted,
   forward gives one bound where the box and the caller's arrays have two,
   and inverse reads two values of the one-axis forward box, beyond its
   end.  For a forward-only ChebyMap(2, 1), inverted, forward asks
   astMapBox for output 2 of a Mapping with one, and fails with
   AST__BADCI.  The arrays are filled with -77 first, so an unwritten
   bound shows as -77. */
#include <stdio.h>
#include "ast.h"

static void domain( AstChebyMap *c, int forward ) {
   double lb[ 2 ] = { -77, -77 }, ub[ 2 ] = { -77, -77 };
   int n = astGetI( c, forward ? "Nin" : "Nout" );
   astChebyDomain( c, forward, lb, ub );
   printf( "forward %d axes %d: %g %g : %g %g status %d\n", forward, n, lb[ 0 ], lb[ 1 ],
           ub[ 0 ], ub[ 1 ], astStatus );
   astClearStatus;
}

int main( void ) {
   int status = 0;
   double fc[] = { 1.0, 1, 1, 2.0, 2, 1 };
   double ic[] = { 1.0, 1, 1, 0 };
   double flb[] = { 0 }, fub[] = { 10 }, ilb[] = { -1, -2 }, iub[] = { 1, 2 };
   double fc2[] = { 1.0, 1, 1, 0, 1.0, 1, 0, 1 };
   double lb2[] = { 0, 0 }, ub2[] = { 1, 1 };
   astWatch( &status );
   setvbuf( stdout, NULL, _IONBF, 0 );
   AstChebyMap *c = astChebyMap( 1, 2, 2, fc, 1, ic, flb, fub, ilb, iub, " " );
   printf( "ChebyMap(1, 2), both boxes\n" );
   domain( c, 1 );
   domain( c, 0 );
   astInvert( c );
   printf( "inverted\n" );
   domain( c, 1 );
   domain( c, 0 );
   AstChebyMap *d = astChebyMap( 2, 1, 2, fc2, 0, NULL, lb2, ub2, NULL, NULL, " " );
   printf( "ChebyMap(2, 1), forward box only\n" );
   domain( d, 1 );
   domain( d, 0 );
   astInvert( d );
   printf( "inverted\n" );
   domain( d, 1 );
   domain( d, 0 );
   return 0;
}
