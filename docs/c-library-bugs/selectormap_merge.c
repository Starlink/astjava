/* selectormap_merge: two equal 1-D SelectorMaps applied forward in series.
   MapMerge (selectormap.c) inverts the neighbour, finds it Equal (Equal
   ignores Invert, and a 1-D SelectorMap has as many inputs as its inverse),
   and replaces the pair with a UnitMap, which transforms differently. */
#include <stdio.h>
#include "ast.h"
int main( void ) {
   int status = 0, i;
   double lb = 0.0, ub = 1.0;
   double in[ 4 ] = { -0.5, 0.5, 2.0, 0.25 }, out1[ 4 ], out2[ 4 ];
   astWatch( &status );
   AstRegion *box = (AstRegion *) astBox( astFrame( 1, " " ), 1, &lb, &ub, NULL, " " );
   AstMapping *sm = (AstMapping *) astSelectorMap( 1, (void **) &box, AST__BAD, " " );
   AstMapping *sm2 = astCopy( sm );
   AstMapping *cm = (AstMapping *) astCmpMap( sm, sm2, 1, " " );
   AstMapping *simp = astSimplify( cm );
   astTran1( cm, 4, in, 1, out1 );
   astTran1( simp, 4, in, 1, out2 );
   printf( "simplified class %s\n", astGetC( simp, "Class" ) );
   for( i = 0; i < 4; i++ ) printf( "in %g: pair %g simplified %g\n", in[ i ], out1[ i ], out2[ i ] );
   printf( "status %d\n", status );
   return 0;
}
