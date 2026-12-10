/* table_put1a_bypass: astMapPut1A on a Table. The public astMapPut1A
   (keymap.h) calls astMapPut1AId_ (keymap.c), KeyMap's own store, rather
   than the virtual MapPut1A that a Table overrides, so the Table's checks
   of the cell are skipped: a vector of three Objects is stored in row 2 of
   a column of scalar ints, with no error, and Nrow stays 0. astMapPut0A,
   which is virtual, refuses the same cell. */
#include <stdio.h>
#include "ast.h"
int main( void ) {
   int status = 0;
   astWatch( &status );
   AstTable *table = astTable( " " );
   astAddColumn( table, "Fred", AST__INTTYPE, 0, NULL, " " );
   AstObject *objs[ 3 ];
   for( int i = 0; i < 3; i++ ) objs[ i ] = (AstObject *) astUnitMap( 1, " " );
   astMapPut1A( table, "Fred(2)", 3, objs, NULL );
   printf( "astMapPut1A: status %d Nrow %d type %d length %d\n", status,
           astGetI( table, "Nrow" ), astMapType( table, "Fred(2)" ),
           astMapLength( table, "Fred(2)" ) );
   astMapPut0A( table, "Fred(3)", objs[ 0 ], NULL );
   printf( "astMapPut0A: status %d\n", status );
   return 0;
}
