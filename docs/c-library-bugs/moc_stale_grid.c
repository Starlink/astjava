/* moc_stale_grid: a Moc keeps the grid of points inside it that it had
   before its cells changed.  RegBaseGrid (region.c) keeps the grid it makes
   in the parent Region structure ("basegrid"), and ClearCache (moc.c), which
   is called when a Moc changes, does not annul it.

   One Moc is asked for its grid before a second cell is added to it, and
   again after it has been emptied; the other only when it holds both. */
#include <stdio.h>
#include "ast.h"

static int grid( AstMoc *moc ) {
   int npoint = 0;
   astGetRegionMesh( moc, 0, 0, 0, &npoint, NULL );
   return npoint;
}

int main( void ) {
   AstMoc *moc;

   astBegin;
   moc = astMoc( "MaxOrder=5" );
   astAddCell( moc, AST__OR, 3, 100 );
   printf( "one cell: %d points\n", grid( moc ) );
   astAddCell( moc, AST__OR, 3, 400 );
   printf( "after adding another: %d points\n", grid( moc ) );
   astAddCell( moc, AST__AND, 3, 100 );
   astAddCell( moc, AST__AND, 3, 400 );
   printf( "with %d cells: %d points\n", astGetI( moc, "MocLength" ),
           grid( moc ) );

   moc = astMoc( "MaxOrder=5" );
   astAddCell( moc, AST__OR, 3, 100 );
   astAddCell( moc, AST__OR, 3, 400 );
   printf( "both cells, not asked before: %d points\n", grid( moc ) );
   printf( "status %d\n", astStatus );
   astEnd;
   return 0;
}
