/* yamlchan_strings_probe -- how a YamlChan writes a string in the NATIVE
 * encoding, in the pinned C library with libyaml.
 *
 * argv[ 1 ] is yamlchan_strings_cases.txt, whose head describes it. Each case
 * is a string in a KeyMap, written with the Indent of the case. The output
 * has a line "== <number>", counting the cases from zero, and then the
 * document. */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "ast.h"

#define MAXLINE 16384

static void sink( const char *line ) {
   printf( "%s\n", line );
}

/* Replace the escapes of "text" in place. */
static void unescape( char *text ) {
   const char *in = text;
   char *out = text;
   unsigned int c;
   while( *in ) {
      if( in[ 0 ] == '\\' && in[ 1 ] == 'x' ) {
         sscanf( in + 2, "%2x", &c );
         *( out++ ) = (char) c;
         in += 4;
      } else {
         *( out++ ) = *( in++ );
      }
   }
   *out = 0;
}

int main( int argc, char *argv[] ) {
   static char line[ MAXLINE ];
   AstKeyMap *km;
   AstYamlChan *chan;
   FILE *fd = argc > 1 ? fopen( argv[ 1 ], "r" ) : NULL;
   char *text;
   int icase = 0;

   if( !fd ) return 1;
   while( fgets( line, sizeof( line ), fd ) ) {
      line[ strcspn( line, "\n" ) ] = 0;
      if( line[ 0 ] == '#' ) continue;
      text = strchr( line, ' ' );
      if( !text ) return 1;
      *( text++ ) = 0;
      unescape( text );
      printf( "== %d\n", icase++ );
      astBegin;
      km = astKeyMap( " " );
      astMapPut0C( km, "S", text, NULL );
      chan = astYamlChan( NULL, sink, "YamlEncoding=NATIVE" );
      astSetI( chan, "Indent", atoi( line ) );
      astWrite( chan, km );
      astEnd;
      if( !astOK ) return 1;
   }
   fclose( fd );
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11
 * probes.sh source: name
 * probes.sh args: src/test/resources/probes/yamlchan_strings_cases.txt
 * probes.sh stderr: merged
 * probes.sh output: yamlchan_strings_probe.json build-ast-nofma
 */
