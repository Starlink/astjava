/* grid_nonfinite_ticklen: astGrid of a Plot whose MajTickLen or MinTickLen is
 * not a finite number never returns.  Fpoly (plot.c) marks drawn[ 0 ], not
 * drawn[ ipoly ], as drawn when it starts a chain from the polyline it chose;
 * a polyline other than the first is marked only when a later search finds it
 * again by the coordinates of its end, and an end that is NaN compares equal
 * to nothing, so the same polyline is chosen and drawn again for ever.
 *
 * usage: grid_nonfinite_ticklen HEADER [ATTRIBUTE [VALUE [SECONDS]]]
 * HEADER is a FITS header file, such as
 * reference/starlink-ast/ast_tester/fixtures/wcsconv/inputs/car3.head;
 * ATTRIBUTE (default MajTickLen) is set with astSetD to VALUE ("nan", "inf"
 * or a number; default nan).  The graphics are drawn through the logging
 * graphics module into a temporary file.  The program gives up after SECONDS
 * (default 10) and says so; otherwise it prints the time astGrid took and
 * the status.
 * build.sh: grf_log */
#include <math.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <unistd.h>
#include "ast.h"

void astGrfLogInit( FILE * );
void astGrfLogClose( void );

static void giveup( int sig ) {
   static const char msg[] = "astGrid still running when the time limit expired\n";
   (void) sig;
   if( write( 1, msg, sizeof msg - 1 ) < 0 ) _exit( 3 );
   _exit( 3 );
}

int main( int argc, char **argv ) {
   char line[ 256 ];
   const char *attr = argc > 2 ? argv[ 2 ] : "MajTickLen";
   const char *vtext = argc > 3 ? argv[ 3 ] : "nan";
   int seconds = argc > 4 ? atoi( argv[ 4 ] ) : 10;
   double value = !strcmp( vtext, "nan" ) ? NAN : !strcmp( vtext, "inf" ) ? INFINITY : atof( vtext );
   int naxis1 = 100, naxis2 = 100;
   float gbox[ 4 ] = { 0.1f, 0.1f, 0.9f, 0.9f };
   double pbox[ 4 ];
   FILE *fp;
   AstFitsChan *fc;
   AstFrameSet *fs;
   AstPlot *plot;
   struct timespec t0, t1;

   if( argc < 2 ) { fprintf( stderr, "usage: %s HEADER [ATTRIBUTE [VALUE [SECONDS]]]\n", argv[ 0 ] ); return 2; }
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
   astSetD( plot, attr, value );
   astGrfLogInit( tmpfile() );
   signal( SIGALRM, giveup );
   alarm( seconds );
   clock_gettime( CLOCK_MONOTONIC, &t0 );
   astGrid( plot );
   clock_gettime( CLOCK_MONOTONIC, &t1 );
   alarm( 0 );
   astGrfLogClose();
   printf( "astGrid with %s=%s took %.3f s, status %d\n", attr, vtext,
           ( t1.tv_sec - t0.tv_sec ) + 1e-9 * ( t1.tv_nsec - t0.tv_nsec ), astStatus );
   return astOK ? 0 : 1;
}
