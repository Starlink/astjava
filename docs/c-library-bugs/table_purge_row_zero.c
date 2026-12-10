/* table_purge_row_zero: astPurgeRows on a Table holding a key whose row
   index is below 1. PurgeRows (table.c) counts the values in each row in
   an array indexed by the row index read from each key, less one; it
   refuses an index beyond the last row but not one below the first, so
   the key "FRED(0)", which astMapRename gives without checking it, is
   counted one element before the start of the array. */
#include <stdio.h>
#include "ast.h"
int main( void ) {
   int status = 0;
   astWatch( &status );
   AstTable *table = astTable( " " );
   astAddColumn( table, "Fred", AST__INTTYPE, 0, NULL, " " );
   astMapPut0I( table, "Fred(1)", 1, NULL );
   astMapPut0I( table, "Fred(2)", 2, NULL );
   astMapRename( table, "Fred(1)", "Fred(0)" );
   astPurgeRows( table );
   printf( "Nrow %d status %d\n", astGetI( table, "Nrow" ), status );
   return 0;
}
