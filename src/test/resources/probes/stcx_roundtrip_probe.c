/* stcx_roundtrip_probe -- an Stc read from an STC-X document, written
 * through a Channel and read back, by the pinned C library.
 *
 * Each document named on the command line, a path below the fixtures
 * directory given first, is read a line at a time, without its line
 * ending, by an XmlChan with default attributes.  The Object read is
 * written by a Channel with default attributes, the text read back by
 * another, and the Object read back written by a third to standard output.
 *
 * Reading the text back is not the identity: stc.c's Load gives each
 * Region of an AstroCoords KeyMap that was written without its FrameSet the
 * Stc's Frame and stores it again with astMapPut0A and its comment, so
 * that KeyMap gains a "Com" item for the entry and a member count one
 * larger; and polygon.c's Load runs EnsureInside while the encapsulated
 * Polygon still has the dummy FrameSet of a Region written without its
 * Frame, so that a Polygon whose vertices go clockwise in the plane, though
 * anticlockwise on the sky, is read back negated with its vertices
 * reversed.
 *
 * Each case starts with a line "== <document>", followed by the dump of the
 * Object read back.  A document that cannot be read or read back gives
 * "fails" and the status.  C's error messages go to standard error, with
 * standard output unbuffered so that they fall within their case.
 *
 * Built against the C library at 25a8d20c with its static libraries:
 *   cc -std=c11 -ffp-contract=off -I<build> -o stcx_roundtrip_probe
 *      stcx_roundtrip_probe.c <build>/libast.a
 *      <build>/libast_pal.a <build>/libast_err.a <build>/libast_grf3d.a
 *      <build>/libast_grf_2.0.a <build>/libast_grf_3.2.a
 *      <build>/libast_grf_5.6.a <build>/libast_cminpack.a
 *      -L<libyaml>/lib -lyaml -lm
 * and run, through tools/probes.sh, as
 *   ./stcx_roundtrip_probe <fixtures> <document>...
 *      > stcx_roundtrip_probe.json 2>&1
 * with trailing white space then removed from every line, the output being
 * the "output" string of the JSON file, since the dumps hold C's item
 * names, which the spelling check rejects. */

#include "ast.h"
#include <limits.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define MAXLINES 5000
#define LINELEN 4000

static char *lines[ MAXLINES ];
static int nlines;
static int next;

static void clear_lines( void ) {
   int i;
   for( i = 0; i < nlines; i++ ) free( lines[ i ] );
   nlines = 0;
   next = 0;
}

static void add_line( const char *text ) {
   if( nlines < MAXLINES ) {
      lines[ nlines ] = malloc( strlen( text ) + 1 );
      if( lines[ nlines ] ) strcpy( lines[ nlines++ ], text );
   }
}

static const char *source( void ) {
   return ( next < nlines ) ? lines[ next++ ] : NULL;
}

static char **written;
static int nwritten;

static void sink( const char *text ) {
   char **more = realloc( written, ( nwritten + 1 ) * sizeof( char * ) );
   if( more ) {
      written = more;
      written[ nwritten ] = malloc( strlen( text ) + 1 );
      if( written[ nwritten ] ) strcpy( written[ nwritten++ ], text );
   }
}

static void print_line( const char *text ) {
   printf( "%s\n", text );
}

static int load( const char *path ) {
   FILE *fp;
   char buf[ LINELEN ];
   size_t len;
   clear_lines();
   fp = fopen( path, "r" );
   if( !fp ) return 0;
   while( fgets( buf, sizeof( buf ), fp ) ) {
      len = strlen( buf );
      if( len > 0 && buf[ len - 1 ] == '\n' ) buf[ len - 1 ] = '\0';
      add_line( buf );
   }
   fclose( fp );
   return 1;
}

int main( int argc, char **argv ) {
   int status_value = 0;
   int *status = &status_value;
   int iarg;
   int i;
   char path[ PATH_MAX ];

   setvbuf( stdout, NULL, _IONBF, 0 );
   astWatch( status );

   for( iarg = 2; iarg < argc; iarg++ ) {
      AstXmlChan *xml;
      AstChannel *out;
      AstChannel *in;
      AstChannel *show;
      AstObject *obj;
      AstObject *back;

      printf( "== %s\n", argv[ iarg ] );
      snprintf( path, sizeof( path ), "%s/%s", argv[ 1 ], argv[ iarg ] );
      if( !load( path ) ) {
         printf( "fails: cannot open %s\n", path );
         continue;
      }

      astBegin;
      xml = astXmlChan( source, NULL, " " );
      obj = astRead( xml );

      for( i = 0; i < nwritten; i++ ) free( written[ i ] );
      nwritten = 0;
      out = astChannel( NULL, sink, " " );
      if( obj ) astWrite( out, obj );

      clear_lines();
      for( i = 0; i < nwritten; i++ ) add_line( written[ i ] );
      in = astChannel( source, NULL, " " );
      back = obj ? astRead( in ) : NULL;

      if( back && astOK ) {
         show = astChannel( NULL, print_line, " " );
         astWrite( show, back );
      } else {
         printf( "fails: status %d\n", astStatus );
         astClearStatus;
      }
      astEnd;
   }
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off
 * probes.sh source: name
 * probes.sh args: <fixtures> xml/ivoa/corruptinput-stc.xml xml/ivoa/jniast-chandra.xml xml/ivoa/jniast-m81kpno.xml xml/ivoa/teststc-eg1.xml xml/ivoa/teststc-eg2.xml xml/ivoa/teststc-eg3.xml xml/ivoa/teststc-eg4.xml xml/ivoa/teststc-eg5.xml xml/ivoa/teststc-eg6.xml xml/ivoa/teststc-eg7.xml xml/ivoa/teststc-eg8.xml xml/ivoa/teststc-eg9.xml xml/ivoa/teststc-eg10.xml
 * probes.sh stderr: merged
 * probes.sh output: stcx_roundtrip_probe.json build-ast-nofma
 */
