/* xphmap_off_grid: positions left of or below the HEALPix grid that an
   XphMap accepts as positions in its bottom-left facets.  Transform finds
   a position's facet indices by dividing its zero-based cell indices by
   the facet size, nppf, in integer arithmetic, which rounds towards zero,
   so cell indices from -(nppf - 1) to -1 give facet index 0 and the
   position passes the test on the facet indices.  At order 1 (nppf 2),
   (0, 4) is in cell (-1, 3), which is outside the grid, yet HPX12 forward
   copies it and HPX0 forward moves it to (4, 8); at order 2 (nppf 4),
   (-2, 8.5), three cells left of the grid, is copied too.  A position one
   more cell to the left, (-3, 8.5), is bad. */
#include <stdio.h>
#include "ast.h"

static void show( int order, const char *type, double x, double y ) {
   char dump[ 256 ];
   double u, v;
   snprintf( dump, sizeof dump, " Begin XphMap\n    Nin = 2\n IsA Mapping\n"
             "    Order = %d\n    Type = \"%s\"\n End XphMap\n", order, type );
   AstMapping *m = astFromString( dump );
   astTran2( m, 1, &x, &y, 1, &u, &v );
   printf( "order %d %s forward %.17g %.17g -> %.17g %.17g\n", order, type, x, y, u, v );
   m = astAnnul( m );
}

int main( void ) {
   int status = 0;
   astWatch( &status );
   show( 1, "HPX12", 0.0, 4.0 );
   show( 1, "HPX0", 0.0, 4.0 );
   show( 2, "HPX12", -2.0, 8.5 );
   show( 2, "HPX12", -3.0, 8.5 );
   printf( "status %d\n", status );
   return 0;
}
