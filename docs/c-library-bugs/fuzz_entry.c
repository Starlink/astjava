/* fuzz_entry: what the fuzz targets of the Java and Rust ports do with an
   input, done by the C library, with the time each step takes.

      fuzz_entry native FILE   reads every Object in FILE, a Native dump,
                               through a Channel
      fuzz_entry fits FILE     stores each line of FILE, cut into cards of 80
                               characters, in a FitsChan, and reads every
                               Object from it with the Encoding found

   A character is counted as the Java and Rust harnesses count it, by the
   lead bytes of its UTF-8 form, so the cards C gets hold the bytes of the
   cards they get; a byte that is not UTF-8, which they replace by U+FFFD,
   counts as one character here and stays the byte it is.

   Each Object read is used as the targets use it: a Mapping transforms six
   points forward and backward (every coordinate of a point the same value:
   0, 1, -1, 0.5, 100, -1e10) and is simplified; every Object is written to
   a string and copied; and, for "fits", it is written to a new FitsChan of
   the Encoding that read it. An error is reported, cleared, and the next
   step taken; at most 16 Objects are read. */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include "ast.h"

#define MAX_OBJECTS 16
#define NPOINT 6

static const double values[ NPOINT ] = { 0.0, 1.0, -1.0, 0.5, 100.0, -1.0e10 };
static char *text;
static size_t text_len;
static size_t text_pos;
static int status = 0;

static double now( void ) {
   struct timespec ts;
   clock_gettime( CLOCK_MONOTONIC, &ts );
   return ts.tv_sec + 1.0e-9*ts.tv_nsec;
}

/* Reports the time of a step and its status, and clears the status. */
static void done( const char *step, double start ) {
   printf( "%-28s %10.3f s  status %d\n", step, now() - start, status );
   if( !astOK ) astClearStatus;
}

/* The Channel's source: the next line of the text. */
static const char *source( void ) {
   static char *line = NULL;
   size_t end;
   if( text_pos >= text_len ) return NULL;
   end = text_pos;
   while( end < text_len && text[ end ] != '\n' ) end++;
   free( line );
   line = malloc( end - text_pos + 1 );
   memcpy( line, text + text_pos, end - text_pos );
   line[ end - text_pos ] = '\0';
   text_pos = end + 1;
   return line;
}

static void transform( AstMapping *map, int forward, int nin, int nout ) {
   double *in = malloc( sizeof( double )*nin*NPOINT );
   double *out = malloc( sizeof( double )*( nout > 0 ? nout : 1 )*NPOINT );
   int c, p;
   for( c = 0; c < nin; c++ ) {
      for( p = 0; p < NPOINT; p++ ) in[ c*NPOINT + p ] = values[ p ];
   }
   astTranN( map, NPOINT, nin, NPOINT, in, forward, nout, NPOINT, out );
   free( in );
   free( out );
}

static void exercise( AstObject *obj ) {
   double t;
   if( astIsAMapping( obj ) ) {
      AstMapping *map = (AstMapping *) obj;
      int nin = astGetI( map, "Nin" );
      int nout = astGetI( map, "Nout" );
      t = now();
      if( astGetL( map, "TranForward" ) && nin > 0 ) transform( map, 1, nin, nout );
      done( "  forward transformation", t );
      t = now();
      if( astGetL( map, "TranInverse" ) && nout > 0 ) transform( map, 0, nout, nin );
      done( "  inverse transformation", t );
      t = now();
      AstMapping *simp = astSimplify( map );
      if( simp ) simp = astAnnul( simp );
      done( "  simplify", t );
   }
   t = now();
   char *str = astToString( obj );
   if( str ) str = astFree( str );
   done( "  write to a string", t );
   t = now();
   AstObject *copy = astCopy( obj );
   if( copy ) copy = astAnnul( copy );
   done( "  copy", t );
}

int main( int argc, char **argv ) {
   FILE *f;
   double t;
   int i;
   if( argc != 3 || ( strcmp( argv[ 1 ], "native" ) && strcmp( argv[ 1 ], "fits" ) ) ) {
      fprintf( stderr, "usage: %s native|fits FILE\n", argv[ 0 ] );
      return 2;
   }
   f = fopen( argv[ 2 ], "rb" );
   if( !f ) {
      perror( argv[ 2 ] );
      return 2;
   }
   fseek( f, 0, SEEK_END );
   text_len = (size_t) ftell( f );
   fseek( f, 0, SEEK_SET );
   text = malloc( text_len + 1 );
   if( fread( text, 1, text_len, f ) != text_len ) {
      perror( argv[ 2 ] );
      return 2;
   }
   text[ text_len ] = '\0';
   fclose( f );
   setvbuf( stdout, NULL, _IOLBF, 0 );
   astWatch( &status );

   if( !strcmp( argv[ 1 ], "native" ) ) {
      AstChannel *ch = astChannel( source, NULL, " " );
      for( i = 0; i < MAX_OBJECTS; i++ ) {
         t = now();
         AstObject *obj = astRead( ch );
         printf( "read %s\n", obj ? astGetC( obj, "Class" ) : "nothing" );
         done( "read", t );
         if( !obj ) break;
         exercise( obj );
         obj = astAnnul( obj );
      }
   } else {
      AstFitsChan *fc = astFitsChan( NULL, NULL, " " );
      char card[ 321 ];
      size_t pos = 0;
      while( pos < text_len ) {
         size_t end = pos;
         while( end < text_len && text[ end ] != '\n' ) end++;
         size_t len = end - pos;
         if( len > 0 && text[ end - 1 ] == '\r' ) len--;
         size_t k = 0;
         while( k < len ) {
            size_t n = 0;
            int nchar = 0;
            while( k + n < len && nchar < 80 ) {
               unsigned char lead = (unsigned char) text[ pos + k + n ];
               n++;
               if( lead >= 0xc0 ) {
                  while( k + n < len &&
                         ( (unsigned char) text[ pos + k + n ] & 0xc0 ) == 0x80 ) n++;
               }
               nchar++;
            }
            if( n >= sizeof( card ) ) n = sizeof( card ) - 1;
            memcpy( card, text + pos + k, n );
            card[ n ] = '\0';
            astPutFits( fc, card, 0 );
            if( !astOK ) astClearStatus;
            k += n;
         }
         pos = end + 1;
      }
      astClear( fc, "Card" );
      char encoding[ 40 ];
      const char *enc = astGetC( fc, "Encoding" );
      snprintf( encoding, sizeof( encoding ), "%s", enc ? enc : "NATIVE" );
      if( !astOK ) astClearStatus;
      printf( "Encoding %s\n", encoding );
      for( i = 0; i < MAX_OBJECTS; i++ ) {
         t = now();
         AstObject *obj = astRead( fc );
         printf( "read %s\n", obj ? astGetC( obj, "Class" ) : "nothing" );
         done( "read", t );
         if( !obj ) break;
         exercise( obj );
         t = now();
         AstFitsChan *out = astFitsChan( NULL, NULL, " " );
         astSetC( out, "Encoding", encoding );
         int nobj = astWrite( out, obj );
         printf( "wrote %d Object(s) in %d cards\n", nobj, astOK ? astGetI( out, "Ncard" ) : 0 );
         out = astAnnul( out );
         done( "  write to a FitsChan", t );
         obj = astAnnul( obj );
      }
   }
   printf( "status %d\n", status );
   return 0;
}
