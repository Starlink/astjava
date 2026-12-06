/* grf_svg_label_gap: the box the logging graphics module grf_log.c blanks
 * under each text in its SVG reaches a fifth of the character height below
 * the text's reference point (TextBox, grf_log.c 263-264: phys_hd is -0.2
 * times the character height of 4 mm), while Plot puts a numerical label
 * that is justified at its bottom NumLabGap (0.01 by default) times the
 * smaller side of the plotting area from the curve it labels.  On a plotting
 * area less than 80 mm high (0.4 of grf_log's 200 mm page) the gap is less
 * than the box's reach, so the box covers the curve beside each such label.
 *
 * The program draws the axes of a Plot of a plain Frame through grf_log, on
 * a plotting area 0.25 of the page (50 mm) high, so the gap is 0.5 mm and the
 * box reaches 0.8 mm, with its numerical labels inside it (Labelling=interior)
 * along the line where axis 2 is 0.5.  It writes the SVG on a page of 7200 by
 * 5400 pixels, ten times the usual, so that rounding to whole pixels does not
 * hide the overlap, and prints the SVG row of that line and the lowest row of
 * the box blanked under each label: every box reaches 8 rows (0.3 mm) below
 * the line it labels.
 *
 * build.sh links grf_log in place of the other graphics archives.  Build with
 * build.sh; the program takes no arguments.
 * build.sh: grf_log */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "ast.h"

/* The logging module (grf_log.h). */
void astGrfLogInit( FILE * );
void astGrfLogSetSvg( FILE *, int, int );
void astGrfLogClose( void );

int main( void ) {
   FILE *log = tmpfile(), *svg = tmpfile();
   float gbox[ 4 ] = { 0.1f, 0.4f, 0.9f, 0.65f };
   double bbox[ 4 ] = { 0.0, 0.0, 1.0, 1.0 };
   char line[ 65536 ];
   int liney = -1;
   AstFrame *frame;
   AstPlot *plot;

   astBegin;
   frame = astFrame( 2, " " );
   plot = astPlot( frame, gbox, bbox, "Labelling=interior,LabelAt(1)=0.5,"
                   "DrawTitle=0,TextLab=0,Border=0,Grid=0,NumLab(2)=0" );
   astGrfLogInit( log );
   astGrfLogSetSvg( svg, 7200, 5400 );
   astGrid( plot );
   astGrfLogClose();
   astEnd;

   /* The axis-1 line is drawn as polylines of many points along a single
      row, one between each pair of major ticks. */
   rewind( svg );
   while( fgets( line, sizeof line, svg ) ) {
      char *s = strstr( line, "points=\"" );
      if( strstr( line, "<polyline" ) && s ) {
         int ymin = 1 << 30, ymax = -( 1 << 30 ), npoint = 0;
         int px, py, n;
         s += 8;
         while( sscanf( s, "%d,%d%n", &px, &py, &n ) == 2 ) {
            if( py < ymin ) ymin = py;
            if( py > ymax ) ymax = py;
            npoint++;
            s += n;
            while( *s == ' ' ) s++;
         }
         if( ymin == ymax && npoint > 5 ) liney = ymin;
      }
   }
   printf( "the line labelled is on row %d\n", liney );

   /* Each label's box is a polygon written just before its text. */
   rewind( svg );
   while( fgets( line, sizeof line, svg ) ) {
      char *s = strstr( line, "points=\"" );
      if( strstr( line, "<polygon" ) && s ) {
         int ymax = -( 1 << 30 ), px, py, n;
         char text[ 64 ] = "";
         s += 8;
         while( sscanf( s, "%d,%d%n", &px, &py, &n ) == 2 ) {
            if( py > ymax ) ymax = py;
            s += n;
            while( *s == ' ' ) s++;
         }
         if( fgets( line, sizeof line, svg ) ) {
            char *t = strchr( line, '>' );
            if( t ) sscanf( t + 1, "%63[^<]", text );
         }
         printf( "the box blanked under \"%s\" reaches row %d\n", text,
                 ymax );
      }
   }
   return 0;
}
