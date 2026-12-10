/* table_get_a_bypass: astMapGet0A, astMapGet1A and astMapGetElemA on a
   Table. The public macros (keymap.h) call astMapGet0AId_, astMapGet1AId_
   and astMapGetElemAId_ (keymap.c), KeyMap's own reads, rather than the
   virtual MapGet0A, MapGet1A and MapGetElemA that a Table overrides, so the
   Table's checks of the key are skipped. Each case is read with an Object
   getter from an Object column and with astMapGet0I, which is virtual,
   from an int column. */
#include <stdio.h>
#include "ast.h"

static void show( const char *what, int found, int *status ) {
   printf( "%-36s found %d status %d\n", what, found, *status );
   astClearStatus;
}

int main( void ) {
   int status = 0;
   astWatch( &status );
   AstTable *table = astTable( "KeyError=1" );
   astAddColumn( table, "Obj", AST__OBJECTTYPE, 0, NULL, " " );
   astAddColumn( table, "Int", AST__INTTYPE, 0, NULL, " " );
   AstObject *obj = (AstObject *) astUnitMap( 1, " " );
   AstObject *got[ 3 ];
   int ival, nval;
   astMapPut0A( table, "Obj(1)", obj, NULL );
   astMapPut0I( table, "Int(1)", 1, NULL );

   /* A cell of a column the Table does not have. */
   show( "astMapGet0A Nocol(1)", astMapGet0A( table, "Nocol(1)", got ), &status );
   show( "astMapGet0I Nocol(1)", astMapGet0I( table, "Nocol(1)", &ival ), &status );

   /* A key that is not a cell key. */
   show( "astMapGet1A Obj", astMapGet1A( table, "Obj", 3, &nval, got ), &status );
   show( "astMapGet0I Int", astMapGet0I( table, "Int", &ival ), &status );

   /* A cell beyond Nrow. */
   show( "astMapGetElemA Obj(5)", astMapGetElemA( table, "Obj(5)", 0, got ), &status );
   show( "astMapGet0I Int(5)", astMapGet0I( table, "Int(5)", &ival ), &status );

   /* A cell beyond Nrow that astMapPut1A stored. */
   astMapPut1A( table, "Obj(3)", 1, &obj, NULL );
   printf( "after astMapPut1A Obj(3): Nrow %d\n", astGetI( table, "Nrow" ) );
   show( "astMapGet0A Obj(3)", astMapGet0A( table, "Obj(3)", got ), &status );
   show( "astMapHasKey Obj(3)", astMapHasKey( table, "Obj(3)" ), &status );
   return 0;
}
