/* moc_of_pointlist: astAddRegion given a PointList makes a Moc that covers
   most of the sky.  A point whose first value is bad is inside a PointList
   (Transform, pointlist.c), and the search for the cells of a Region tests
   points of the projection that are not on the sky, which have bad
   coordinates, so RegionBeyondBox (moc.c) finds the PointList to extend
   beyond its box.  With MinOrder equal to MaxOrder the Moc is empty. */
#include <stdio.h>
#include "ast.h"

static void show( const char *text, AstSkyFrame *sky, int npoint,
                  const double *points, int minorder ) {
   char buf[ 200 ];
   size_t n = 0;
   AstMoc *moc = astMoc( "MaxOrder=6" );
   if( minorder >= 0 ) astSetI( moc, "MinOrder", minorder );
   astAddRegion( moc, AST__OR,
                 astPointList( sky, npoint, 2, npoint, points, NULL, " " ) );
   astGetMocString( moc, 0, sizeof( buf ) - 1, buf, &n );
   buf[ n < sizeof( buf ) ? n : sizeof( buf ) - 1 ] = 0;
   printf( "%s: MocArea %g, cells %s\n", text, astGetD( moc, "MocArea" ), buf );
}

int main( void ) {
   const double one[ 2 ] = { 0.2, 0.1 };
   const double two[ 4 ] = { 0.2, 0.3, 0.1, 0.4 };
   const double lbnd[ 2 ] = { AST__BAD, -0.1 };
   const double ubnd[ 2 ] = { AST__BAD, 0.1 };
   AstInterval *band;
   int minorder;
   AstSkyFrame *sky;

   astBegin;
   sky = astSkyFrame( "System=ICRS" );
   show( "one point", sky, 1, one, -1 );
   show( "two points", sky, 2, two, -1 );
   show( "two points, MinOrder 6", sky, 2, two, 6 );
   band = astInterval( sky, lbnd, ubnd, NULL, " " );
   for( minorder = 1; minorder < 7; minorder += 5 ) {
      AstMoc *moc = astMoc( "MaxOrder=6, MinOrder=%d", minorder );
      astAddRegion( moc, AST__OR, band );
      printf( "band, MinOrder %d: MocLength %d\n", minorder,
              astGetI( moc, "MocLength" ) );
   }
   printf( "status %d\n", astStatus );
   astEnd;
   return 0;
}
