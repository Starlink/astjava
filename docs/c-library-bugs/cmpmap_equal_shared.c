/* cmpmap_equal_shared: comparing two CmpMaps that hold the same component
   object gives a wrong answer and changes that object.  CmpMap's Equal
   (cmpmap.c), without its expanded lists, sets each component's Invert
   attribute to the value its list gives, calls astEqual, and sets the
   attributes back in the same order.  When the two components are one
   object, astEqual (object.c) returns 1 at once, whatever Invert values
   the two lists apply it with, and the object is left with the first
   list's value, set where it may have been unset.

   c1 is the series CmpMap of a ZoomMap a (factor 2) and a UnitMap; c2 is
   the same with a inverted when c2 was made, so c1 doubles and c2 halves.
   a is inverted back before the comparison. */
#include <stdio.h>
#include "ast.h"

int main( void ) {
   AstZoomMap *a;
   AstUnitMap *u;
   AstCmpMap *c1, *c2;
   double in = 1.0, out1, out2;
   int equal;

   astBegin;
   a = astZoomMap( 1, 2.0, " " );
   u = astUnitMap( 1, " " );
   c1 = astCmpMap( a, u, 1, " " );
   astInvert( a );
   c2 = astCmpMap( a, u, 1, " " );
   astInvert( a );
   astClear( a, "Invert" );

   astTran1( c1, 1, &in, 1, &out1 );
   astTran1( c2, 1, &in, 1, &out2 );
   printf( "before: c1(1) = %g, c2(1) = %g, a Invert %d, set %d\n", out1, out2,
           astGetI( a, "Invert" ), astTest( a, "Invert" ) );

   equal = astEqual( c1, c2 );
   printf( "astEqual(c1, c2) = %d\n", equal );
   printf( "after: a Invert %d, set %d\n", astGetI( a, "Invert" ),
           astTest( a, "Invert" ) );

   astEnd;
   printf( "status %d\n", astOK ? 0 : astStatus );
   return 0;
}
