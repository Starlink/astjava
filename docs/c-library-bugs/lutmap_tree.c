/* lutmap_tree: lutmap.c astLoadLutMap: a dump of a CmpMap tree DEPTH levels deep (default 5)
   whose 2^DEPTH leaves are each a LutMap with Nlut = 9999999 and two elements given. The dump,
   of a few kilobytes, is made in memory, read through a Channel and transformed; the program
   prints the size of the dump, the time the read takes and the largest resident set size of the
   process. */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <sys/resource.h>
#include "ast.h"

static char *text;
static size_t len;
static size_t pos;

static void add( const char *line ) {
   size_t n = strlen( line );
   text = realloc( text, len + n + 2 );
   memcpy( text + len, line, n );
   len += n;
   text[ len++ ] = '\n';
   text[ len ] = '\0';
}

static void tree( int depth ) {
   if( depth == 0 ) {
      add( " Begin LutMap" );
      add( " Nin = 1" );
      add( " IsA Mapping" );
      add( " Nlut = 9999999" );
      add( " L1 = 0" );
      add( " L2 = 1" );
      add( " End LutMap" );
   } else {
      add( " Begin CmpMap" );
      add( " Nin = 1" );
      add( " IsA Mapping" );
      add( " MapA =" );
      tree( depth - 1 );
      add( " MapB =" );
      tree( depth - 1 );
      add( " End CmpMap" );
   }
}

static const char *source( void ) {
   static char line[ 64 ];
   size_t end = pos;
   if( pos >= len ) return NULL;
   while( end < len && text[ end ] != '\n' ) end++;
   memcpy( line, text + pos, end - pos );
   line[ end - pos ] = '\0';
   pos = end + 1;
   return line;
}

static double now( void ) {
   struct timespec ts;
   clock_gettime( CLOCK_MONOTONIC, &ts );
   return ts.tv_sec + 1.0e-9*ts.tv_nsec;
}

int main( int argc, char **argv ) {
   struct rusage usage;
   double in = 0.5, out = 0.0, t;
   int depth = argc > 1 ? atoi( argv[ 1 ] ) : 5;
   tree( depth );
   setvbuf( stdout, NULL, _IOLBF, 0 );
   astBegin;
   AstChannel *ch = astChannel( source, NULL, " " );
   t = now();
   AstMapping *map = astRead( ch );
   printf( "read a %s of %d LutMaps from %zu bytes in %.3f s, status %d\n",
           map ? astGetC( map, "Class" ) : "nothing", 1 << depth, len, now() - t, astStatus );
   if( map ) {
      astTran1( map, 1, &in, 1, &out );
      printf( "transformed %g to %g, status %d\n", in, out, astStatus );
   }
   getrusage( RUSAGE_SELF, &usage );
   /* ru_maxrss is in bytes on macOS and in kilobytes on Linux. */
#ifdef __APPLE__
   printf( "maximum resident set size %.0f MB\n", usage.ru_maxrss/1.0e6 );
#else
   printf( "maximum resident set size %.0f MB\n", usage.ru_maxrss/1.0e3 );
#endif
   astEnd;
   return 0;
}
