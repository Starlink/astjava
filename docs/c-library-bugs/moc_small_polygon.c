/* moc_small_polygon: the Moc of a small Polygon may hold the whole sky but
   the Polygon.  Transform (polygon.c) finds whether a point is in a Polygon
   from where the line to it from a point inside crosses the edges, which
   rounding decides for a line that passes close to a vertex.  "Close" grows
   as the Polygon gets smaller.  RegionBeyondBox (moc.c) tests points outside
   the Polygon, and takes a single one judged to be inside to show that the
   Polygon is the area outside its boundary.  The program makes the Mocs of
   regular Polygons with five vertices, of several sizes, at 500 positions,
   and counts those that hold more than half of the sky, and the Polygons
   that hold any of eight points, twice as far from the centre as the
   vertices are. */
#include <stdio.h>
#include <math.h>
#include "ast.h"

int main( void ) {
   const double pi = 3.14159265358979323846;
   const double size[ 3 ] = { 2.0E-7, 1.0E-6, 1.0E-5 };
   int isize;

   for( isize = 0; isize < 3; isize++ ) {
      int maxorder = (int) ( log( 60.0/size[ isize ] )/log( 2.0 ) );
      int ninverted = 0;
      int nwrong = 0;
      int ipos;
      if( maxorder > 27 ) maxorder = 27;
      for( ipos = 0; ipos < 500; ipos++ ) {
         double centre[ 2 ], points[ 10 ], px[ 8 ], py[ 8 ], qx[ 8 ], qy[ 8 ];
         double out[ 2 ];
         AstMoc *moc;
         AstPolygon *polygon;
         AstSkyFrame *sky;
         int i, wrong = 0;

         astBegin;
         sky = astSkyFrame( "System=ICRS" );
         centre[ 0 ] = fmod( ipos*2.399963, 2.0*pi );
         centre[ 1 ] = asin( ( ipos - 249.5 )/250.0 );
         for( i = 0; i < 5; i++ ) {
            astOffset2( sky, centre, 2.0*pi*i/5.0, size[ isize ], out );
            points[ i ] = out[ 0 ];
            points[ i + 5 ] = out[ 1 ];
         }
         polygon = astPolygon( sky, 5, 5, points, NULL, " " );
         for( i = 0; i < 8; i++ ) {
            astOffset2( sky, centre, 2.0*pi*i/8.0, 2.0*size[ isize ], out );
            px[ i ] = out[ 0 ];
            py[ i ] = out[ 1 ];
         }
         astTran2( polygon, 8, px, py, 1, qx, qy );
         for( i = 0; i < 8; i++ ) wrong = wrong || qx[ i ] != AST__BAD;
         nwrong += wrong;
         moc = astMoc( "MaxOrder=%d", maxorder );
         astAddRegion( moc, AST__OR, polygon );
         if( astGetD( moc, "MocArea" ) > 7.0E7 ) ninverted++;
         astEnd;
      }
      printf( "radius %g, MaxOrder %d: %d of 500 Mocs inverted, "
              "%d Polygons hold a point outside them\n", size[ isize ],
              maxorder, ninverted, nwrong );
   }
   printf( "status %d\n", astStatus );
   return 0;
}
