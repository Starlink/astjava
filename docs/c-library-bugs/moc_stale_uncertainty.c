/* moc_stale_uncertainty: a Moc keeps the default uncertainty it had before
   its cells changed.  The default uncertainty of a Moc is a Circle whose
   radius is the resolution of the Moc (GetDefUnc, moc.c).  ClearCache
   (moc.c) annuls the copy in the Moc structure when the Moc changes, but
   not the pointer to it that astGetUncFrm (region.c) keeps in the parent
   Region structure ("defunc"), which is what is used from then on.

   The uncertainty of an empty Moc has no radius.  One is asked for its
   uncertainty before a cell is added to it, and the other is not. */
#include <stdio.h>
#include "ast.h"

static double radius( AstMoc *moc ) {
   AstCircle *unc = (AstCircle *) astGetUnc( moc, 1 );
   double centre[ 2 ], r = AST__BAD;
   astCirclePars( unc, centre, &r, NULL );
   return r;
}

int main( void ) {
   AstMoc *moc;

   astBegin;
   moc = astMoc( " " );
   printf( "empty Moc: radius %.17g\n", radius( moc ) );
   astAddCell( moc, AST__OR, 3, 7 );
   printf( "after adding a cell at order 3: radius %.17g\n", radius( moc ) );

   moc = astMoc( " " );
   astAddCell( moc, AST__OR, 3, 7 );
   printf( "the same Moc, not asked before: radius %.17g\n", radius( moc ) );
   printf( "status %d\n", astStatus );
   astEnd;
   return 0;
}
