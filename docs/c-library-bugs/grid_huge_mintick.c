/* grid_huge_mintick: astGrid of a Plot with a huge MinTick draws a tick mark
 * for each of the divisions it asks for on every major tick of both axes,
 * and the time grows as the square of MinTick: the attribute is only
 * clamped to at least 1 (plot.c astMAKE_SET( Plot, MinTick, ... )), nothing
 * else bounds the number of tick marks or the time.
 *
 * usage: grid_huge_mintick HEADER [MINTICK]
 * HEADER is a FITS header file, such as
 * reference/starlink-ast/ast_tester/fixtures/wcsconv/inputs/car3.head;
 * MINTICK (default 1000000) is set with astSet.
 * The plot box is the header's pixel grid and the graphics are drawn through
 * the logging graphics module into a temporary file.  The program prints the
 * time astGrid took, the peak resident memory of the process and the status.
 * Build with build.sh and SANITIZE= (empty) for times and memory that mean
 * anything.
 * build.sh: grf_log */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <sys/resource.h>
#include "ast.h"

void astGrfLogInit( FILE * );
void astGrfLogClose( void );

int main( int argc, char **argv ) {
   char line[ 256 ];
   const char *mintick = argc > 2 ? argv[ 2 ] : "1000000";
   int naxis1 = 100, naxis2 = 100;
   float gbox[ 4 ] = { 0.1f, 0.1f, 0.9f, 0.9f };
   double pbox[ 4 ];
   FILE *fp;
   AstFitsChan *fc;
   AstFrameSet *fs;
   AstPlot *plot;
   struct timespec t0, t1;
   struct rusage ru;

   if( argc < 2 ) { fprintf( stderr, "usage: %s HEADER [MINTICK]\n", argv[ 0 ] ); return 2; }
   fp = fopen( argv[ 1 ], "r" );
   if( !fp ) { fprintf( stderr, "cannot open %s\n", argv[ 1 ] ); return 2; }
   fc = astFitsChan( NULL, NULL, "" );
   while( fgets( line, sizeof line, fp ) ) {
      size_t len = strlen( line );
      while( len > 0 && ( line[ len - 1 ] == '\n' || line[ len - 1 ] == '\r' ) ) line[ --len ] = 0;
      if( !strncmp( line, "NAXIS1  =", 9 ) ) sscanf( line + 10, "%d", &naxis1 );
      if( !strncmp( line, "NAXIS2  =", 9 ) ) sscanf( line + 10, "%d", &naxis2 );
      astPutFits( fc, line, 0 );
   }
   fclose( fp );
   astClear( fc, "Card" );
   fs = astRead( fc );
   pbox[ 0 ] = 0.5; pbox[ 1 ] = 0.5;
   pbox[ 2 ] = naxis1 + 0.5; pbox[ 3 ] = naxis2 + 0.5;
   plot = astPlot( fs, gbox, pbox, "" );
   astSet( plot, "MinTick=%s", mintick );
   astGrfLogInit( tmpfile() );
   clock_gettime( CLOCK_MONOTONIC, &t0 );
   astGrid( plot );
   clock_gettime( CLOCK_MONOTONIC, &t1 );
   astGrfLogClose();
   getrusage( RUSAGE_SELF, &ru );
   printf( "astGrid with MinTick=%s took %.3f s, peak memory %.0f MB, status %d\n", mintick,
           ( t1.tv_sec - t0.tv_sec ) + 1e-9 * ( t1.tv_nsec - t0.tv_nsec ),
#ifdef __APPLE__
           ru.ru_maxrss / 1048576.0,
#else
           ru.ru_maxrss / 1024.0,
#endif
           astStatus );
   return astOK ? 0 : 1;
}
