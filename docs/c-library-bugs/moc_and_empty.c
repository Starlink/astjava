/* moc_and_empty: combining an area with a Moc by AST__AND gives something
   other than their intersection if there are fewer than two ranges of cells
   in the two together.  CombineRanges (moc.c) then leaves the ranges as they
   are, whatever "cmode" is.  That is right for AST__OR and AST__XOR, but the
   intersection of an empty area and any other is empty. */
#include <stdio.h>
#include <string.h>
#include "ast.h"

static void show( const char *what, AstMoc *moc ) {
   char text[ 200 ];
   size_t len;
   astGetMocString( moc, 0, sizeof( text ) - 1, text, &len );
   text[ len < sizeof( text ) ? len : sizeof( text ) - 1 ] = 0;
   printf( "%s: '%s'\n", what, text );
}

static void and_text( AstMoc *moc, const char *text ) {
   int json;
   astAddMocString( moc, AST__AND, 0, -1, strlen( text ), text, &json );
}

int main( void ) {
   AstMoc *moc;
   int json;

   astBegin;
   moc = astMoc( "MaxOrder=3" );
   and_text( moc, "3/20" );
   show( "nothing AND 3/20", moc );

   moc = astMoc( "MaxOrder=3" );
   and_text( moc, "3/20 22" );
   show( "nothing AND 3/20 22", moc );

   moc = astMoc( "MaxOrder=3" );
   astAddMocString( moc, AST__OR, 0, -1, 3, "3/7", &json );
   and_text( moc, "3/9 11" );
   show( "3/7 AND 3/9 11", moc );
   and_text( moc, "3/20" );
   show( "3/7 AND 3/9 11 AND 3/20", moc );

   moc = astMoc( "MaxOrder=3" );
   astAddMocString( moc, AST__OR, 0, -1, 3, "3/7", &json );
   and_text( moc, "3/" );
   show( "3/7 AND nothing", moc );

   moc = astMoc( "MaxOrder=3" );
   astAddMocString( moc, AST__OR, 0, -1, 5, "3/7 9", &json );
   and_text( moc, "3/" );
   show( "3/7 9 AND nothing", moc );

   moc = astMoc( "MaxOrder=3" );
   astAddCell( moc, AST__AND, 3, 0 );
   show( "nothing without cell 3/0", moc );

   moc = astMoc( "MaxOrder=3" );
   astAddCell( moc, AST__AND, 3, 7 );
   show( "nothing without cell 3/7", moc );
   printf( "status %d\n", astStatus );
   astEnd;
   return 0;
}
