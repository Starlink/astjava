/* moc_added_to_itself: astAddRegion given the Moc itself as the Region to
   add.  AddRegion (moc.c) reads the ranges of the Region through a pointer
   while it adds each to the array of ranges of the Moc, which astGrow
   moves.  Here the two are one array, so the pointer is left at memory that
   has been freed, and the count that ends the loop grows with it.  The
   argument is the way of combining: 0 for AST__AND, 1 for AST__OR and 2 for
   AST__XOR. */
#include <stdio.h>
#include <stdlib.h>
#include "ast.h"

int main( int argc, char **argv ) {
   const int modes[ 3 ] = { AST__AND, AST__OR, AST__XOR };
   const double centre[ 2 ] = { 1.0, 0.5 };
   const double radius = 0.2;
   int mode = argc > 1 ? atoi( argv[ 1 ] ) : 1;
   AstMoc *moc;

   if( mode < 0 || mode > 2 ) return 1;
   astBegin;
   moc = astMoc( "MaxOrder=6" );
   astAddRegion( moc, AST__OR,
                 astCircle( astSkyFrame( "System=ICRS" ), 1, centre, &radius,
                            NULL, " " ) );
   printf( "MocLength %d\n", astGetI( moc, "MocLength" ) );
   fflush( stdout );
   astAddRegion( moc, modes[ mode ], moc );
   printf( "added to itself: MocLength %d, status %d\n",
           astGetI( moc, "MocLength" ), astStatus );
   astEnd;
   return 0;
}
