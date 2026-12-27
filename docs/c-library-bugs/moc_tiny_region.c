/* moc_tiny_region: astAddRegion given a Region so small that the MaxOrder
   it would give a Moc is above the highest there is, 27.  AddRegion (moc.c)
   reports that order through astSetMaxOrder, but goes on to use it as an
   index into "maps", an array on the stack with an element for each order
   from 0 to 27. */
#include <stdio.h>
#include "ast.h"

int main( void ) {
   const double centre[ 2 ] = { 1.0, 0.5 };
   const double radius = 1.0E-7;
   AstMoc *moc;

   astBegin;
   moc = astMoc( " " );
   astAddRegion( moc, AST__OR,
                 astCircle( astSkyFrame( "System=ICRS" ), 1, centre, &radius,
                            NULL, " " ) );
   printf( "status %d\n", astStatus );
   astEnd;
   return 0;
}
