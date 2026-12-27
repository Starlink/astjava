/* moc_mask_axes: astAddPixelMask<X> for a cube whose first grid axis is not
   one of the two on which the sky axes depend.  FindSkyAxes (moc.c) then
   gives astPermMap, for a PermMap with two inputs and two outputs, the
   indices of those axes in the grid, 1 and 2, where it needs their order.
   A sky image is masked with the axes of the cube in six orders. */
#include <stdio.h>
#include "ast.h"

static void run( const char *t1, const char *t2, const char *t3 ) {
   const char *ctype[ 3 ];
   const int dims[ 2 ] = { 20, 20 };
   AstFitsChan *fc;
   AstFrameSet *fs;
   AstMoc *moc;
   char name[ 10 ];
   float data[ 400 ];
   int i, status;

   ctype[ 0 ] = t1;
   ctype[ 1 ] = t2;
   ctype[ 2 ] = t3;
   for( i = 0; i < 400; i++ ) data[ i ] = 1.0f;
   data[ 0 ] = 0.0f;

   astBegin;
   fc = astFitsChan( NULL, NULL, " " );
   for( i = 0; i < 3; i++ ) {
      int vel = ( ctype[ i ][ 0 ] == 'V' );
      int ra = ( ctype[ i ][ 0 ] == 'R' );
      snprintf( name, sizeof( name ), "CTYPE%d", i + 1 );
      astSetFitsS( fc, name, ctype[ i ], " ", 1 );
      snprintf( name, sizeof( name ), "CRVAL%d", i + 1 );
      astSetFitsF( fc, name, vel ? -22.9 : ra ? 35.0 : 55.0, " ", 1 );
      snprintf( name, sizeof( name ), "CRPIX%d", i + 1 );
      astSetFitsF( fc, name, vel ? 1.0 : 10.5, " ", 1 );
      snprintf( name, sizeof( name ), "CDELT%d", i + 1 );
      astSetFitsF( fc, name, vel ? 1.27 : ra ? -0.01 : 0.01, " ", 1 );
      if( vel ) {
         snprintf( name, sizeof( name ), "CUNIT%d", i + 1 );
         astSetFitsS( fc, name, "km/s", " ", 1 );
      }
   }
   astClear( fc, "Card" );
   fs = astRead( fc );
   moc = astMoc( " " );
   astAddPixelMaskF( moc, AST__OR, fs, 0.5f, AST__GT, 0, 0.0f, data, dims );
   status = astStatus;
   if( !astOK ) astClearStatus;
   printf( "%s %s %s: status %d, MaxOrder %d, MocLength %d\n", t1, t2, t3,
           status, astGetI( moc, "MaxOrder" ), astGetI( moc, "MocLength" ) );
   astEnd;
}

int main( void ) {
   run( "RA---TAN", "DEC--TAN", "VRAD" );
   run( "DEC--TAN", "RA---TAN", "VRAD" );
   run( "RA---TAN", "VRAD", "DEC--TAN" );
   run( "DEC--TAN", "VRAD", "RA---TAN" );
   run( "VRAD", "RA---TAN", "DEC--TAN" );
   run( "VRAD", "DEC--TAN", "RA---TAN" );
   return 0;
}
