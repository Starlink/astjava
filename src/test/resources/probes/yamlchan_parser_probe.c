/* yamlchan_parser_probe -- which YAML a YamlChan reads, and what as, in the
 * pinned C library with libyaml.
 *
 * argv[ 1 ] is yamlchan_parser_cases.txt, whose head describes it. Each case
 * makes a document of
 *
 *    %YAML 1.1
 *    %TAG ! tag:starlink.ac.uk:ast/
 *    ---
 *    Z: !ZoomMap
 *      IsA: Object
 *      Nin: 1
 *      IsA: Mapping
 *      Zoom: 2.0
 *    ...
 *
 * with its lines added, which is read through a YamlChan. For each case the
 * output has a line "== <name>" and then the Object read, as a Channel writes
 * it, or "status <name>". C's error messages are dropped, as they are those
 * of libyaml. */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "ast.h"

#define MAXLINE 8192
#define MAXDOC 64

static char *doc[ MAXDOC ];
static int ndoc;
static int next;

static char part[ 4 ][ 16 ][ MAXLINE ];
static int npart[ 4 ];

static const char *source( void ) {
   return next < ndoc ? doc[ next++ ] : NULL;
}

/* Copy "in" to "out", replacing its escapes. */
static void unescape( const char *in, char *out ) {
   unsigned int c;
   while( *in ) {
      if( in[ 0 ] == '\\' && in[ 1 ] == 'x' ) {
         sscanf( in + 2, "%2x", &c );
         *( out++ ) = (char) c;
         in += 4;
      } else if( in[ 0 ] == '\\' ) {
         *( out++ ) = in[ 1 ];
         in += 2;
      } else {
         *( out++ ) = *( in++ );
      }
   }
   *out = 0;
}

static void add( int ipart ) {
   int i;
   for( i = 0; i < npart[ ipart ]; i++ ) doc[ ndoc++ ] = part[ ipart ][ i ];
}

static const char *status_name( int status ) {
   if( status == AST__LYAML ) return "AST__LYAML";
   if( status == AST__YAML ) return "AST__YAML";
   if( status == AST__BASDF ) return "AST__BASDF";
   if( status == AST__BADAT ) return "AST__BADAT";
   if( status == AST__NOTMP ) return "AST__NOTMP";
   if( status == AST__BADIN ) return "AST__BADIN";
   if( status == AST__MPPER ) return "AST__MPPER";
   if( status == AST__BADKEY ) return "AST__BADKEY";
   return "other";
}

static void read_case( const char *name ) {
   AstYamlChan *chan;
   AstChannel *out;
   AstObject *obj;

   ndoc = 0;
   next = 0;
   if( npart[ 0 ] ) {
      add( 0 );
   } else {
      doc[ ndoc++ ] = "%YAML 1.1";
      doc[ ndoc++ ] = "%TAG ! tag:starlink.ac.uk:ast/";
      doc[ ndoc++ ] = "---";
   }
   add( 1 );
   doc[ ndoc++ ] = "Z: !ZoomMap";
   add( 2 );
   doc[ ndoc++ ] = "  IsA: Object";
   doc[ ndoc++ ] = "  Nin: 1";
   doc[ ndoc++ ] = "  IsA: Mapping";
   doc[ ndoc++ ] = "  Zoom: 2.0";
   if( npart[ 3 ] ) {
      add( 3 );
   } else {
      doc[ ndoc++ ] = "...";
   }

   printf( "== %s\n", name );
   astBegin;
   chan = astYamlChan( source, NULL, " " );
   obj = astRead( chan );
   if( astOK ) {
      out = astChannel( NULL, NULL, " " );
      astWrite( out, obj );
   }
   if( !astOK ) {
      printf( "status %s\n", status_name( astStatus ) );
      if( !strcmp( status_name( astStatus ), "other" ) ) printf( "%d\n", astStatus );
      astClearStatus;
   }
   astEnd;
   memset( npart, 0, sizeof( npart ) );
}

int main( int argc, char *argv[] ) {
   static const char *letters = "DTIE";
   static char line[ MAXLINE ];
   static char name[ MAXLINE ] = "";
   const char *p;
   FILE *fd = argc > 1 ? fopen( argv[ 1 ], "r" ) : NULL;
   int ipart;

   if( !fd ) return 1;
   while( fgets( line, sizeof( line ), fd ) ) {
      line[ strcspn( line, "\n" ) ] = 0;
      if( line[ 0 ] == '#' ) continue;
      if( !strncmp( line, "== ", 3 ) ) {
         if( name[ 0 ] ) read_case( name );
         strcpy( name, line + 3 );
      } else {
         p = strchr( letters, line[ 0 ] );
         if( !line[ 0 ] || !p ) return 1;
         ipart = (int) ( p - letters );
         unescape( line[ 1 ] ? line + 2 : "", part[ ipart ][ npart[ ipart ]++ ] );
      }
   }
   read_case( name );
   fclose( fd );
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11
 * probes.sh source: name
 * probes.sh args: src/test/resources/probes/yamlchan_parser_cases.txt
 * probes.sh stderr: dropped
 * probes.sh output: yamlchan_parser_probe.json build-ast-nofma
 */
