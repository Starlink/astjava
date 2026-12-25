/* from_string_probe.c: astFromString on text that holds an Object, more than
 * one, none, or part of one. Each case gives the status
 * and the text a default Channel writes for the Object that is returned.
 */
#include <stdio.h>
#include "ast.h"

static void read( const char *name, const char *text ) {
   AstObject *obj = astFromString( text );
   printf( "== %s\nstatus %d\n", name, astStatus );
   astClearStatus;
   if( obj ) {
      astShow( obj );
   } else {
      printf( "none\n" );
   }
}

int main( void ) {
   int status = 0;
   const char *zoom = " Begin ZoomMap\n    Nin = 2\n IsA Mapping\n    Zoom = 5\n End ZoomMap\n";
   const char *two = " Begin ZoomMap\n    Nin = 2\n IsA Mapping\n    Zoom = 5\n End ZoomMap\n"
                     " Begin UnitMap\n    Nin = 1\n IsA Mapping\n End UnitMap\n";

   astWatch( &status );
   astBegin;
   read( "object", zoom );
   read( "first of two", two );
   read( "text before", "a line that is not part of an Object\n Begin UnitMap\n    Nin = 1\n IsA Mapping\n End UnitMap\n" );
   read( "empty", "" );
   read( "no object", "nothing here\n" );
   read( "cut short", " Begin ZoomMap\n    Nin = 2\n IsA Mapping\n" );
   read( "unknown class", " Begin NoSuchMap\n End NoSuchMap\n" );
   astEnd;
   return status;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11
 * probes.sh source: name
 * probes.sh stderr: dropped
 * probes.sh output: from_string_probe.out build-ast-nofma
 */
