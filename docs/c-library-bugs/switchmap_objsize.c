/* switchmap_objsize: the ObjSize attribute of a SwitchMap. */
#include <stdio.h>
#include "ast.h"

int main( void ) {
   int status = 0;
   double lbnd = 0.0, ubnd = 1.0;
   astWatch( &status );
   void *region = astInterval( astFrame( 1, " " ), &lbnd, &ubnd, NULL, " " );
   void *route = astZoomMap( 1, 2.0, " " );
   AstSelectorMap *selector = astSelectorMap( 1, &region, AST__BAD, " " );
   AstSwitchMap *map = astSwitchMap( selector, NULL, 1, &route, " " );
   printf( "ObjSize = %d\n", astGetI( map, "ObjSize" ) );
   return 0;
}
