/* grf_svg_aspect: the logging graphics module grf_log.c maps the square
 * graphics world 0 to 1 onto its SVG page with a different scale on each axis
 * (SvgX = wx * svg_w, SvgY = svg_h - wy * svg_h, grf_log.c 146-152), so on the
 * 720 by 540 page of astGrfLogSetSvg( fp, 720, 540 ) every circle is drawn as
 * an ellipse 4/3 as wide as it is high.
 *
 * The program draws a circle of radius 0.4 about (0.5, 0.5) as a polyline
 * through grf_log and prints the extent in SVG pixels of the polyline's
 * points: 576 wide and 432 high, where a circle would have them equal.
 *
 * build.sh links grf_log in place of the other graphics archives.  Build with
 * build.sh; the program takes no arguments.
 * build.sh: grf_log */
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "ast.h"

/* The graphics interface (grf.h) and the logging module (grf_log.h). */
int astGLine( int, const float *, const float * );
void astGrfLogInit( FILE * );
void astGrfLogSetSvg( FILE *, int, int );
void astGrfLogClose( void );

#define NPOINT 361

int main( void ) {
   FILE *log = tmpfile(), *svg = tmpfile();
   float x[ NPOINT ], y[ NPOINT ];
   char line[ 16384 ];
   int i;

   for( i = 0; i < NPOINT; i++ ) {
      double a = i * 2.0 * M_PI / ( NPOINT - 1 );
      x[ i ] = (float)( 0.5 + 0.4 * cos( a ) );
      y[ i ] = (float)( 0.5 + 0.4 * sin( a ) );
   }
   astGrfLogInit( log );
   astGrfLogSetSvg( svg, 720, 540 );
   astGLine( NPOINT, x, y );
   astGrfLogClose();

   rewind( svg );
   while( fgets( line, sizeof line, svg ) ) {
      char *s = strstr( line, "points=\"" );
      if( strstr( line, "<polyline" ) && s ) {
         int xmin = 1 << 30, xmax = -( 1 << 30 ), ymin = xmin, ymax = xmax;
         int px, py, n;
         s += 8;
         while( sscanf( s, "%d,%d%n", &px, &py, &n ) == 2 ) {
            if( px < xmin ) xmin = px;
            if( px > xmax ) xmax = px;
            if( py < ymin ) ymin = py;
            if( py > ymax ) ymax = py;
            s += n;
            while( *s == ' ' ) s++;
         }
         printf( "circle drawn %d pixels wide and %d high\n",
                 xmax - xmin, ymax - ymin );
      }
   }
   return 0;
}
