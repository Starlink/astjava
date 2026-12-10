/* table_column_length_overflow: astAddColumn with axis lengths whose
   product an int cannot hold. AddColumn (table.c) checks only that each
   length is at least 1, and GetColumnLength multiplies the lengths in an
   int, whose overflow is undefined; 65536 x 65536 gives 0 in practice. */
#include <stdio.h>
#include "ast.h"
int main( void ) {
   int status = 0;
   int dims[ 2 ] = { 65536, 65536 };
   astWatch( &status );
   AstTable *table = astTable( " " );
   astAddColumn( table, "Big", AST__BYTETYPE, 2, dims, " " );
   printf( "ColumnLength %d status %d\n",
           astGetI( table, "ColumnLength(Big)" ), status );
   return 0;
}
