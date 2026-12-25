/* fitschan_corpus_write_values_probe -- the numbers C writes for each WCS
 * description in wcsconv/inputs with each FITS encoding.
 *
 * The writes are those of the Rust repository's
 * tools/oracle_fixtures/fitschan_corpus_write_probe.c, from which this is
 * made, but for the header that it adds to the files: a FrameSet read from a
 * header is written back to the FitsChan it was read from, and one read from
 * an AST dump to a FitsChan that holds only the dimensions of its pixel axes.
 *
 * The argument is the fixtures directory. Each write that returns 1 is a
 * case: a line "== <input> <encoding>", and then the keyword and value of
 * each card then in the FitsChan whose value is a number, in order.
 *
 * The output is made twice, by the build without multiply-add contraction
 * and by the build with the compiler's default flags, which contracts on
 * AArch64, to show which digits depend on rounding.
 *
 * Built against the C library at c0962e3d and run through tools/probes.sh. */
#include <dirent.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include "ast.h"

static const char *encodings[] = { "FITS-WCS", "FITS-PC", "FITS-IRAF", "FITS-AIPS",
                                   "FITS-AIPS++", "FITS-CLASS", "DSS", NULL };

static FILE *fd;
static char line[ 10000 ];

static const char *source( void ) {
   if( !fgets( line, sizeof( line ), fd ) ) return NULL;
   line[ strcspn( line, "\r\n" ) ] = 0;
   return line;
}

static int compare( const void *a, const void *b ) {
   return strcmp( *(char *const *) a, *(char *const *) b );
}

/* Read the FrameSet in file "name". Returns the FitsChan to write it to in
   "*fc". */
static AstObject *get_object( const char *name, AstFitsChan **fc ) {
   static const int dims[] = { 40, 30, 50, 1, 1, 1 };
   AstObject *obj = NULL;
   char card[ 81 ], path[ 1000 ];
   int i, nin;

   *fc = astFitsChan( NULL, NULL, " " );
   snprintf( path, sizeof( path ), "wcsconv/inputs/%s", name );
   fd = fopen( path, "r" );
   if( !fd ) exit( 1 );
   if( !strcmp( name + strlen( name ) - 4, ".ast" ) ) {
      obj = astRead( astChannel( source, NULL, " " ) );
      if( obj && astIsAFrameSet( obj ) ) {
         nin = astGetI( obj, "Nin" );
         snprintf( card, sizeof( card ), "NAXIS   = %d", nin );
         astPutFits( *fc, card, 0 );
         for( i = 0; i < nin && i < 6; i++ ) {
            snprintf( card, sizeof( card ), "NAXIS%d  = %d", i + 1, dims[ i ] );
            astPutFits( *fc, card, 0 );
         }
      }
   } else {
      while( source() ) astPutFits( *fc, line, 0 );
      astClear( *fc, "Card" );
      obj = astRead( *fc );
   }
   fclose( fd );
   return obj;
}

static void write_all( const char *name ) {
   AstFitsChan *fc;
   AstObject *obj;
   char card[ 81 ], *value;
   int ie, nwrite;

   for( ie = 0; encodings[ ie ]; ie++ ) {
      astBegin;
      obj = get_object( name, &fc );
      if( !astOK || !obj || !astIsAFrameSet( obj ) ) {
         astClearStatus;
         astEnd;
         return;
      }
      astSet( fc, "Encoding=%s", encodings[ ie ] );
      nwrite = astWrite( fc, obj );
      astClearStatus;
      if( nwrite ) printf( "== %s %s\n", name, encodings[ ie ] );
      astClear( fc, "Card" );
      while( nwrite && astFindFits( fc, "%f", card, 1 ) ) {
         if( strncmp( card + 8, "= ", 2 ) ) continue;
         value = card + 9 + strspn( card + 9, " " );
         if( *value && strchr( "+-.0123456789", *value ) ) {
            printf( "%.*s %.*s\n", (int) strcspn( card, " =" ), card,
                    (int) strcspn( value, " /" ), value );
         }
      }
      if( !astOK ) exit( 1 );
      astEnd;
   }
}

int main( int argc, char **argv ) {
   DIR *dir;
   char *names[ 1000 ];
   int i, n = 0, status = 0;
   struct dirent *entry;

   if( argc != 2 || chdir( argv[ 1 ] ) ) return 1;
   astWatch( &status );
   dir = opendir( "wcsconv/inputs" );
   if( !dir ) return 1;
   while( ( entry = readdir( dir ) ) && n < 1000 ) {
      if( entry->d_name[ 0 ] != '.' ) names[ n++ ] = strdup( entry->d_name );
   }
   closedir( dir );
   qsort( names, n, sizeof( *names ), compare );
   for( i = 0; i < n; i++ ) write_all( names[ i ] );
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off
 * probes.sh source: name
 * probes.sh args: <fixtures>
 * probes.sh stderr: dropped
 * probes.sh output: fitschan_corpus_write_values_probe.json build-ast-nofma
 * probes.sh output: fitschan_corpus_write_values_probe_contract.json build-ast-o3
 */
