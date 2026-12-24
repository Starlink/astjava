/* polymap_bad_target: polymap.c IterInverse on a target that is bad on one axis.  The bad value
   runs through the iteration as the number -DBL_MAX, so the inverse of (4, bad) and (bad, 6)
   through x + 1, y + 2 has minus infinity on the bad axis, where any other Mapping gives
   AST__BAD. */
#include <stdio.h>
#include "ast.h"
int main( void ) {
  double coeffs[ 16 ] = { 1.0, 1, 1, 0,  1.0, 1, 0, 0,  1.0, 2, 0, 1,  2.0, 2, 0, 0 };
  double u[ 2 ] = { 4.0, AST__BAD }, v[ 2 ] = { AST__BAD, 6.0 }, x[ 2 ], y[ 2 ];
  AstPolyMap *map;
  int i;
  astBegin;
  map = astPolyMap( 2, 2, 4, coeffs, 0, NULL, "IterInverse=1,NiterInverse=20,TolInverse=1.0E-10" );
  astTran2( map, 2, u, v, 0, x, y );
  for( i = 0; i < 2; i++ ) {
    printf( "(%g, %g) bad %d %d\n", x[ i ], y[ i ], x[ i ] == AST__BAD, y[ i ] == AST__BAD );
  }
  astEnd;
  return 0;
}
