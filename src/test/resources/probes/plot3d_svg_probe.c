/* plot3d_svg_probe: the pictures grf3d_log.c draws of the rows of the
   fixtures' plot3d/cases.txt whose only action is "grid" and that have no
   camera, from the camera it chooses for the graphics box.  A character is a
   thirtieth of the mean side of the box high.  The module stretches what the
   camera sees over the page, so the page has the shape of that, 0.9514 of its
   height wide for a cube, and the pictures keep their proportions.  For each row it prints a line
   "== <name>" and then the SVG document.
   Run from the repository's root directory. */
#include <math.h>
#include <stdio.h>
#include <string.h>
#include "ast.h"
#include "grf3d_log.h"

#define NFIELD 9

/* The text between the spaces at the ends of "s", which is changed. */
static char *trim( char *s ) {
   while( *s == ' ' ) s++;
   size_t n = strlen( s );
   while( n > 0 && ( s[ n - 1 ] == ' ' || s[ n - 1 ] == '\n' ) ) s[ --n ] = 0;
   return s;
}

/* The object in a file: FITS header cards one to a line, if its name ends in
   ".head", and otherwise a Native dump. */
static AstObject *read_input( const char *path ) {
   if( strcmp( strrchr( path, '.' ), ".head" ) ) {
      return astRead( astChannel( NULL, NULL, "SourceFile=%s", path ) );
   }
   AstFitsChan *fc = astFitsChan( NULL, NULL, " " );
   FILE *fp = fopen( path, "r" );
   char card[ 256 ];
   if( !fp ) return NULL;
   while( fgets( card, sizeof( card ), fp ) ) {
      card[ strcspn( card, "\r\n" ) ] = 0;
      astPutFits( fc, card, 0 );
   }
   fclose( fp );
   astClear( fc, "Card" );
   return astRead( fc );
}

int main( int argc, char **argv ) {
   int status = 0;
   char path[ 400 ], line[ 1000 ];
   if( argc != 2 ) return 1;
   astWatch( &status );
   astBegin;
   snprintf( path, sizeof( path ), "%s/plot3d/cases.txt", argv[ 1 ] );
   FILE *cases = fopen( path, "r" );
   if( !cases ) return 1;
   while( fgets( line, sizeof( line ), cases ) ) {
      char *f[ NFIELD ];
      int n = 0;
      if( line[ 0 ] == '#' || !strchr( line, '|' ) ) continue;
      for( char *p = line; p && n < NFIELD; n++ ) {
         f[ n ] = p;
         p = strchr( p, '|' );
         if( p ) *p++ = 0;
      }
      if( n != NFIELD ) return 1;
      for( n = 0; n < NFIELD; n++ ) f[ n ] = trim( f[ n ] );
      if( strcmp( f[ 6 ], "grid" ) || *f[ 7 ] ) continue;

      float g[ 6 ];
      double b[ 6 ];
      if( sscanf( f[ 3 ], "%f %f %f %f %f %f", g, g + 1, g + 2, g + 3, g + 4,
                  g + 5 ) != 6 ||
          sscanf( f[ 4 ], "%lf %lf %lf %lf %lf %lf", b, b + 1, b + 2, b + 3,
                  b + 4, b + 5 ) != 6 ) return 1;
      double side = ( fabs( g[ 3 ] - g[ 0 ] ) + fabs( g[ 4 ] - g[ 1 ] ) +
                      fabs( g[ 5 ] - g[ 2 ] ) )/3.0;

      printf( "== %s\n", f[ 0 ] );
      astGrf3DLogInit( NULL );
      astGrf3DLogSetScale( 120.0/side );
      if( !astGrf3DLogAutoCamera( g, g + 3 ) ) return 1;
      astGrf3DLogSetSvg( stdout, 514, 540 );
      snprintf( path, sizeof( path ), "%s/%s", argv[ 1 ], f[ 1 ] );
      AstPlot3D *p = astPlot3D( (AstFrameSet *) read_input( path ), g, b,
                                "%s", f[ 2 ] );
      astGrid( p );
      astGrf3DLogClose();
      if( !astOK ) return 1;
   }
   fclose( cases );
   astEnd;
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off -DHAVE_CONFIG_H
 * probes.sh source: name
 * probes.sh args: <fixtures>
 * probes.sh stderr: merged
 * probes.sh grf: log
 * probes.sh include: src
 * probes.sh compile: src/grf3d_log.c
 * probes.sh output: plot3d_svg_probe.out build-ast-nofma
 */
