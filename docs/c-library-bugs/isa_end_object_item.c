/* isa_end_object_item: a dump holding an item called IsA or End whose
   value is an Object. ReadClassData (channel.c) takes the item for the
   keyword without checking that it has a class name, and passes the null
   value to strcmp. Give "isa" as the argument for the IsA form. */
#include <stdio.h>
#include <string.h>
#include "ast.h"
int main( int argc, char **argv ) {
   int status = 0;
   const char *dump = ( argc > 1 && !strcmp( argv[ 1 ], "isa" ) ) ?
      " Begin UnitMap\n Nin = 1\n IsA =\n End UnitMap\n" :
      " Begin UnitMap\n Nin = 1\n End =\n End UnitMap\n";
   astWatch( &status );
   AstObject *obj = astFromString( dump );
   printf( "read %s\n", obj ? astGetC( obj, "Class" ) : "nothing" );
   printf( "status %d\n", status );
   return 0;
}
