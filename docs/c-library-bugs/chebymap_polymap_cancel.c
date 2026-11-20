/* chebymap_polymap_cancel: a ChebyMap followed by an inverted PolyMap with
   the same coefficients simplifies to a UnitMap.  PolyMap's MapMerge
   cancels a PolyMap with a neighbouring PolyMap applied the other way when
   astEqual finds them equal, and a ChebyMap is a PolyMap.  ChebyMap's Equal
   calls PolyMap's, which compares only the coefficients, and compares the
   bounding boxes only when the second Object is a ChebyMap too, so the
   ChebyMap 1 + T1(x') + 0.5 T2(x') over [0, 10] and the PolyMap
   1 + x + 0.5 x^2 are equal, and the pair, which maps 0 to -0.96875, is
   replaced by a UnitMap, which maps 0 to 0.  The other order, the PolyMap
   nominated first, is replaced too. */
#include <stdio.h>
#include "ast.h"

int main( void ) {
   int status = 0;
   double c[] = { 1.0, 1, 0, 1.0, 1, 1, 0.5, 1, 2 };
   double lb = 0.0, ub = 10.0;
   double x[ 3 ] = { 0.0, 5.0, 10.0 }, y[ 3 ], z[ 3 ];
   astWatch( &status );
   AstChebyMap *cm = astChebyMap( 1, 1, 3, c, 0, NULL, &lb, &ub, NULL, NULL, " " );
   AstPolyMap *pm = astPolyMap( 1, 1, 3, c, 0, NULL, " " );
   printf( "equal %d %d\n", astEqual( cm, pm ), astEqual( pm, cm ) );
   astInvert( pm );
   AstMapping *pair = (AstMapping *) astCmpMap( cm, pm, 1, " " );
   AstMapping *simp = astSimplify( pair );
   printf( "simplified class %s\n", astGetC( simp, "Class" ) );
   astTran1( pair, 3, x, 1, y );
   astTran1( simp, 3, x, 1, z );
   for( int i = 0; i < 3; i++ ) {
      printf( "x %.17g: pair %.17g simplified %.17g\n", x[ i ], y[ i ], z[ i ] );
   }
   astInvert( pm );
   astInvert( cm );
   simp = astSimplify( astCmpMap( pm, cm, 1, " " ) );
   printf( "reversed simplified class %s\n", astGetC( simp, "Class" ) );
   printf( "status %d\n", status );
   return 0;
}
