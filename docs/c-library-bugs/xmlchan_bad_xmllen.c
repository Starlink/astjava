/* xmlchan_bad_xmllen: read the dump of an XmlChan whose XmlLen is not an
   integer.  The loader compares the null XmlFmt it then reads. */
#include <stdio.h>
#include "ast.h"

static const char *const lines[] = {
   " Begin XmlChan", " IsA Object", " IsA Channel", "    XmlLen = 6!",
   " End XmlChan", NULL };
static int next = 0;

static const char *source( void ) {
   return lines[ next ] ? lines[ next++ ] : NULL;
}

int main( void ) {
   int status = 0;
   astWatch( &status );
   AstObject *obj = astRead( astChannel( source, NULL, " " ) );
   printf( "read %s status %d\n", obj ? astGetC( obj, "Class" ) : "(null)", status );
   return 0;
}
