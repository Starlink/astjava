/* yamlchan_source_text_object: read a NATIVE YAML document with an entry of
   its own called SOURCE_TEXT, which holds an Object under the name of an
   item.  GetNextData takes the length of the null text it gets for it. */
#include <stdio.h>
#include "ast.h"

static const char *const lines[] = {
   "%YAML 1.1", "%TAG ! tag:starlink.ac.uk:ast/", "---", "Z: !ZoomMap",
   "  Nin: 1", "  IsA: Mapping", "  SOURCE_TEXT: {Zoom: !UnitMap {Nin: 1}}",
   "  Zoom: 2.0", "...", NULL };
static int next = 0;

static const char *source( void ) {
   return lines[ next ] ? lines[ next++ ] : NULL;
}

int main( void ) {
   int status = 0;
   astWatch( &status );
   AstObject *obj = astRead( astYamlChan( source, NULL, " " ) );
   printf( "read %s status %d\n", obj ? astGetC( obj, "Class" ) : "(null)", status );
   return 0;
}
