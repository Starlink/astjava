/* switchmap_selector: a 1-D SwitchMap whose selectors are UnitMaps (so the input is
   the selector value) and whose two routes are ZoomMaps by 2 and 3,
   transformed and differentiated at selector values outside the range of
   int.  Transform and GetRoute convert round( sel ) to int unchecked. */
#include <math.h>
#include <stdio.h>
#include "ast.h"

int main( void ) {
   int status = 0;
   astWatch( &status );
   AstMapping *rm[ 2 ];
   rm[ 0 ] = (AstMapping *) astZoomMap( 1, 2.0, " " );
   rm[ 1 ] = (AstMapping *) astZoomMap( 1, 3.0, " " );
   AstSwitchMap *sw = astSwitchMap( astUnitMap( 1, " " ), astUnitMap( 1, " " ),
                                    2, (void **) rm, " " );
   double v[] = { 1.0, 2.0, -1.0e30, 4294967297.0, 1.0e30, NAN };
   int n = sizeof( v ) / sizeof( v[ 0 ] );
   double f[ 6 ];
   astTran1( sw, n, v, 1, f );
   for( int k = 0; k < n; k++ ) {
      double r = astRate( sw, &v[ k ], 1, 1 );
      printf( "%.17g fwd %.17g rate %.17g\n", v[ k ], f[ k ], r );
   }
   printf( "status %d\n", status );
   return 0;
}
