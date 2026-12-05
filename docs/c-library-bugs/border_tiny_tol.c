/* border_tiny_tol: astBorder of a Plot whose current Frame has coordinates
 * that are invalid over part of the plotting area (an Aitoff all-sky header)
 * takes a time that grows as 1/Tol, and Tol may be as small as 1e-7: the
 * attribute is clamped to 1e-7 to 1 (plot.c SetTol), nothing else bounds
 * the tracing of the boundary (plot.c Boundary and TraceBorder).
 *
 * usage: border_tiny_tol HEADER [TOL]
 * HEADER is a FITS header file, such as
 * reference/starlink-ast/ast_tester/fixtures/wcsconv/inputs/aitoff.head;
 * TOL (default 1e-30, which is clamped to 1e-7) is set with astSet.
 * The plot box is the header's pixel grid and the graphics are drawn through
 * the logging graphics module into a temporary file.  The program prints the
 * time astBorder took.  Build with build.sh and SANITIZE= (empty) for times
 * that mean anything.
 * build.sh: grf_log */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include "ast.h"

void astGrfLogInit( FILE * );
void astGrfLogClose( void );

int main( int argc, char **argv ) {
   char line[ 256 ];
   const char *tol = argc > 2 ? argv[ 2 ] : "1e-30";
   int naxis1 = 100, naxis2 = 100;
   float gbox[ 4 ] = { 0.1f, 0.1f, 0.9f, 0.9f };
   double pbox[ 4 ];
   FILE *fp;
   AstFitsChan *fc;
   AstFrameSet *fs;
   AstPlot *plot;
   struct timespec t0, t1;

   if( argc < 2 ) { fprintf( stderr, "usage: %s HEADER [TOL]\n", argv[ 0 ] ); return 2; }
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
   astSet( plot, "Tol=%s", tol );
   astGrfLogInit( tmpfile() );
   clock_gettime( CLOCK_MONOTONIC, &t0 );
   astBorder( plot );
   clock_gettime( CLOCK_MONOTONIC, &t1 );
   astGrfLogClose();
   printf( "astBorder with Tol=%s took %.3f s, status %d\n", tol,
           ( t1.tv_sec - t0.tv_sec ) + 1e-9 * ( t1.tv_nsec - t0.tv_nsec ), astStatus );
   return astOK ? 0 : 1;
}
