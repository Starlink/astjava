/* yamlchan_asdf_probe -- what a YamlChan of the pinned C library reads from
 * ASDF documents, and the errors it gives.
 *
 * argv[ 1 ] is yamlchan_asdf_cases.txt, whose head describes it. For each case
 * the output has a line "== <name>" and then, for each read, the Object read,
 * as a Channel writes it, "null", or "status <name>" and each message of the
 * error, and last "encoding" with the YamlEncoding of the YamlChan, or
 * "unset". The message that names the line of this program which called the
 * library is left out. */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "ast.h"

#define MAXLINE 8192
#define MAXDOC 64
#define MAXTEXT 65536

static const char *letters = "WNFTGE";
static const char *defaults[] = {
   "@g/wcs-1.4.0", "''", "!<@g/frame-1.2.0> {name: in}",
   "!transform/identity-1.2.0 {n_dims: 2}", "!<@g/frame-1.2.0> {name: out}",
   "null"
};
static char part[ 6 ][ MAXLINE ];
static char settings[ MAXLINE ];
static char raw[ MAXDOC ][ MAXLINE ];
static int nraw;
static int twice;

static char doc[ MAXDOC ][ 2*MAXLINE ];
static int ndoc;
static int next;
static char messages[ MAXTEXT ];

static const char *source( void ) {
   return next < ndoc ? doc[ next++ ] : NULL;
}

/* Add a line to the document, with the two abbreviations written out. */
static void add( const char *before, const char *text, const char *after ) {
   char line[ 2*MAXLINE ];
   char *out = doc[ ndoc++ ];
   const char *in = line;
   snprintf( line, sizeof( line ), "%s%s%s", before, text, after );
   while( *in ) {
      if( !strncmp( in, "@a/", 3 ) || !strncmp( in, "@g/", 3 ) ) {
         strcpy( out, in[ 1 ] == 'a' ? "tag:astropy.org:astropy/coordinates/"
                                     : "tag:stsci.edu:gwcs/" );
         out += strlen( out );
         in += 3;
      } else {
         *( out++ ) = *( in++ );
      }
   }
   *out = 0;
}

static void put_err( int status_value, const char *message ) {
   (void) status_value;
   if( strncmp( message, "AST: Error", 10 ) ) {
      strncat( messages, message, sizeof( messages ) - strlen( messages ) - 2 );
      strcat( messages, "\n" );
   }
}

static const char *status_name( int status ) {
   static char number[ 40 ];
#define NAME(code) if( status == code ) return #code
   NAME( AST__LYAML ); NAME( AST__YAML ); NAME( AST__BASDF ); NAME( AST__BYAML );
   NAME( AST__BADAT ); NAME( AST__NOTMP ); NAME( AST__BADIN ); NAME( AST__INTER );
   NAME( AST__MPGER ); NAME( AST__MPPER ); NAME( AST__BADNI ); NAME( AST__BADNO );
   NAME( AST__ZOOMI ); NAME( AST__INNCO ); NAME( AST__NAXIN ); NAME( AST__BDPAR );
   NAME( AST__MTRMT ); NAME( AST__MTRML ); NAME( AST__BADUN );
   NAME( AST__ATTIN ); NAME( AST__NODEF ); NAME( AST__NCHIN );
   NAME( AST__BADSM ); NAME( AST__BADCI ); NAME( AST__BADBX );
#undef NAME
   sprintf( number, "%d", status );
   return number;
}

static void read_case( const char *name ) {
   AstYamlChan *chan;
   AstObject *obj;
   int i;

   ndoc = 0;
   next = 0;
   add( "%YAML 1.1", "", "" );
   add( "%TAG ! tag:stsci.edu:asdf/", "", "" );
   add( "--- !core/asdf-1.1.0", "", "" );
   if( nraw ) {
      for( i = 0; i < nraw; i++ ) add( raw[ i ], "", "" );
   } else {
      for( i = 0; i < 6; i++ ) if( !part[ i ][ 0 ] ) strcpy( part[ i ], defaults[ i ] );
      add( "wcs: !<", part[ 0 ], ">" );
      add( "  name: ", part[ 1 ], "" );
      add( "  steps:", "", "" );
      for( i = 0; i < 2; i++ ) {
         add( "  - !<@g/step-1.3.0>", "", "" );
         add( "    frame: ", part[ 2 + 2*i ], "" );
         add( "    transform: ", part[ 3 + 2*i ], "" );
      }
   }
   add( "...", "", "" );

   printf( "== %s\n", name );
   astBegin;
   chan = astYamlChan( source, NULL, "%s", settings );
   for( i = 0; i <= twice; i++ ) {
      messages[ 0 ] = 0;
      obj = astRead( chan );
      if( !astOK ) {
         printf( "status %s\n%s", status_name( astStatus ), messages );
         astClearStatus;
      } else if( obj ) {
         fflush( stdout );
         astWrite( astChannel( NULL, NULL, " " ), obj );
      } else {
         printf( "null\n" );
      }
   }
   printf( "encoding %s\n",
           astTest( chan, "YamlEncoding" ) ? astGetC( chan, "YamlEncoding" ) : "unset" );
   astEnd;

   memset( part, 0, sizeof( part ) );
   settings[ 0 ] = 0;
   nraw = 0;
   twice = 0;
}

int main( int argc, char *argv[] ) {
   static char line[ MAXLINE ];
   static char name[ MAXLINE ] = "";
   const char *p;
   const char *text;
   FILE *fd = argc > 1 ? fopen( argv[ 1 ], "r" ) : NULL;

   if( !fd ) return 1;
   astSetPutErr( put_err );
   while( fgets( line, sizeof( line ), fd ) ) {
      line[ strcspn( line, "\n" ) ] = 0;
      if( line[ 0 ] == '#' ) continue;
      text = strlen( line ) > 1 ? line + 2 : "";
      if( !strncmp( line, "== ", 3 ) ) {
         if( name[ 0 ] ) read_case( name );
         strcpy( name, line + 3 );
      } else if( line[ 0 ] == 'A' ) {
         strcpy( settings, text );
      } else if( line[ 0 ] == 'R' ) {
         twice = 1;
      } else if( line[ 0 ] == 'D' ) {
         strcpy( raw[ nraw++ ], text );
      } else {
         p = strchr( letters, line[ 0 ] );
         if( !line[ 0 ] || !p ) return 1;
         strcpy( part[ p - letters ], text );
      }
   }
   read_case( name );
   fclose( fd );
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11
 * probes.sh source: name
 * probes.sh args: src/test/resources/probes/yamlchan_asdf_cases.txt
 * probes.sh stderr: dropped
 * probes.sh output: yamlchan_asdf_probe.json build-ast-nofma
 */
