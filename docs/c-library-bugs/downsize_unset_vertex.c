/* downsize_unset_vertex.c: astDownsize of a Polygon whose boundary crosses
 * itself, for which neither of the first two searches for the vertex furthest
 * to the right of a line (polygon.c FindMax) finds one more than one unit to
 * the left of it, so that the index of the vertex found is never set.
 */
#include <stdio.h>
#include "ast.h"

int main( void ) {
   int status = 0;
   double points[ 2 ][ 5 ] = { { 13.0, 23.0, 26.0, 15.0, 16.0 },
                               { 9.0, 18.0, 15.0, 1.0, 10.0 } };
   double out[ 2 ][ 5 ];
   AstPolygon *poly, *small;
   int i, np = 0;

   astWatch( &status );
   poly = astPolygon( astFrame( 2, " " ), 5, 5, (double *) points, NULL, " " );
   small = astDownsize( poly, 0.0, 4 );
   if( astOK ) {
      astGetRegionPoints( small, 5, 2, &np, (double *) out );
      for( i = 0; i < np; i++ ) printf( "(%g,%g)\n", out[ 0 ][ i ], out[ 1 ][ i ] );
   }
   return status;
}
