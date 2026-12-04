/* ellipse_nan_axis: ellipse.c Cache and CalcPars: the Ellipse centred on (inf, 0) with half-axes
   1 and 0.5, which astInitEllipse accepts, has a primary axis whose length, the distance from the
   centre to its end at infinity, is not a number. CalcPars sets the half-length of the secondary
   axis and the angle only when the primary half-length is greater than zero, which a NaN is not,
   so Cache goes on with them uninitialised, and its check "a <= 0.0 || b <= 0.0" passes a NaN.
   The program prints the bounds and the membership of (0, 0), which come from those values. */
#include <math.h>
#include <stdio.h>
#include "ast.h"
int main( void ) {
  double c[ 2 ] = { INFINITY, 0.0 }, ax[ 2 ] = { 1.0, 0.5 }, ang = 0.3, lb[ 2 ], ub[ 2 ];
  double x = 0.0, y = 0.0, xo, yo;
  AstRegion *e;
  astBegin;
  e = (AstRegion *) astEllipse( astFrame( 2, " " ), 1, c, ax, &ang, NULL, " " );
  astGetRegionBounds( e, lb, ub );
  printf( "bounds %.17g %.17g %.17g %.17g status %d\n", lb[ 0 ], lb[ 1 ], ub[ 0 ], ub[ 1 ], astStatus );
  astTran2( e, 1, &x, &y, 1, &xo, &yo );
  printf( "inside %d status %d\n", xo != AST__BAD, astStatus );
  astEnd;
  return 0;
}
