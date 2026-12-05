/* grf_colours: the logging graphics module grf_log.c turns an AST Colour
 * attribute into an SVG colour with PLplot's colour map 0 (grf_log.c cmap0),
 * where grf_pgplot.c, the plugin AST's Colour attribute is defined by, passes
 * the index to PGPLOT, whose table is different (1 white, 2 red, 3 green, 4
 * blue and so on).  grf_plplot.c passes the index to PLplot's own colour map
 * in the same way.
 *
 * The program draws one line in colour 1 through grf_log and prints the
 * stroke of its SVG polyline: #ff0000 (red, PLplot's colour 1) where PGPLOT
 * draws white (#ffffff).  With grf_colours.patch applied to grf_log.c, as
 * the "compile" item of the recipe of src/test/resources/probes/grf_log_probe.c
 * does, it prints #ffffff.
 *
 * It also calls grf_log's astGAttr, which returns the value it replaced in
 * old_value as the Plot class expects.  grf_plplot.c's astGAttr never sets
 * old_value (grf_plplot.c 473, "(void)old_value"), so under PLplot Plot
 * cannot restore an attribute it changed; that cannot be shown without
 * PLplot, and the program prints what grf_log returns for comparison.
 *
 * build.sh links grf_log in place of the other graphics archives.  Build
 * with build.sh; the program takes no arguments.
 * build.sh: grf_log */
#include <stdio.h>
#include <string.h>
#include "ast.h"

/* The graphics interface (grf.h) and the logging module (grf_log.h). */
#define GRF__COLOUR 4
#define GRF__LINE 1
int astGAttr( int, double, double *, int );
int astGLine( int, const float *, const float * );
void astGrfLogInit( FILE * );
void astGrfLogSetSvg( FILE *, int, int );
void astGrfLogClose( void );

int main( void ) {
   FILE *log = tmpfile(), *svg = tmpfile();
   float x[ 2 ] = { 0.1f, 0.9f }, y[ 2 ] = { 0.2f, 0.8f };
   double old = -1.0;
   char line[ 512 ];

   astGrfLogInit( log );
   astGrfLogSetSvg( svg, 720, 540 );
   astGAttr( GRF__COLOUR, 1.0, &old, GRF__LINE );
   printf( "astGAttr( COLOUR, 1 ) replaced %g\n", old );
   astGLine( 2, x, y );
   astGrfLogClose();

   rewind( svg );
   while( fgets( line, sizeof line, svg ) ) {
      char *s = strstr( line, "stroke=\"" );
      if( strstr( line, "<polyline" ) && s ) {
         printf( "stroke of a line in colour 1: %.7s\n", s + 8 );
      }
   }
   return 0;
}
