/* stcx_reader_defects: reads an STC-X document through an XmlChan after
   replacing text in it, to show what C's STC-X readers do with an element
   the corpus documents do not hold.

     stcx_reader_defects FILE [FROM TO]...

   FILE is read whole; each FROM is replaced by its TO, at its first
   occurrence, in the order given (the program stops if a FROM is not
   there).  The document is then given to an XmlChan, a line at a time,
   and the program prints the class of the Object read, or "read
   none", or the error status after AST's messages on standard error, and
   then each warning the read made.  The entries of c-library-bugs.md give
   the FILE and the replacements of each case. */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "ast.h"

static char *text = NULL;
static char *next = NULL;

/* Gives the document a line at a time, as an XmlChan reading a file is
   given it. */
static const char *source( void ) {
   static char line[ 4096 ];
   char *end;
   size_t n;
   if( !next || !*next ) return NULL;
   end = strchr( next, '\n' );
   n = end ? (size_t)( end - next ) : strlen( next );
   if( n >= sizeof( line ) ) n = sizeof( line ) - 1;
   memcpy( line, next, n );
   line[ n ] = 0;
   next = end ? end + 1 : next + n;
   return line;
}

static char *read_file( const char *path ) {
   FILE *f = fopen( path, "rb" );
   long size;
   char *buf;
   if( !f ) {
      perror( path );
      exit( 2 );
   }
   fseek( f, 0, SEEK_END );
   size = ftell( f );
   fseek( f, 0, SEEK_SET );
   buf = malloc( (size_t) size + 1 );
   if( fread( buf, 1, (size_t) size, f ) != (size_t) size ) {
      perror( path );
      exit( 2 );
   }
   buf[ size ] = 0;
   fclose( f );
   return buf;
}

static char *replace( char *doc, const char *from, const char *to ) {
   char *at = strstr( doc, from );
   char *result;
   size_t before, nfrom = strlen( from ), nto = strlen( to );
   if( !at ) {
      fprintf( stderr, "\"%s\" is not in the document\n", from );
      exit( 2 );
   }
   before = (size_t)( at - doc );
   result = malloc( strlen( doc ) - nfrom + nto + 1 );
   memcpy( result, doc, before );
   memcpy( result + before, to, nto );
   strcpy( result + before + nto, at + nfrom );
   free( doc );
   return result;
}

int main( int argc, char **argv ) {
   AstXmlChan *chan;
   AstObject *obj;
   AstKeyMap *warnings;
   int i;
   char key[ 20 ];
   const char *msg;

   setvbuf( stdout, NULL, _IONBF, 0 );
   if( argc < 2 || argc % 2 != 0 ) {
      fprintf( stderr, "usage: %s FILE [FROM TO]...\n", argv[ 0 ] );
      return 2;
   }
   text = read_file( argv[ 1 ] );
   for( i = 2; i + 1 < argc; i += 2 ) text = replace( text, argv[ i ], argv[ i + 1 ] );
   next = text;

   chan = astXmlChan( source, NULL, "ReportLevel=1" );
   obj = astRead( chan );
   if( !astOK ) {
      printf( "status %d\n", astStatus );
      astClearStatus;
   } else if( obj ) {
      printf( "read %s\n", astGetC( obj, "Class" ) );
   } else {
      printf( "read none\n" );
   }
   warnings = astWarnings( chan );
   if( warnings ) {
      for( i = 1; ; i++ ) {
         snprintf( key, sizeof( key ), "Warning_%d", i );
         if( !astMapGet0C( warnings, key, &msg ) ) break;
         printf( "warning: %s\n", msg );
      }
   }
   return 0;
}
