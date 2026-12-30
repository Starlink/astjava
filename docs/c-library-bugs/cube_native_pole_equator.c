/* cube_native_pole_equator [TYPE]: read an image of a whole cube with the
   projection TYPE (TSC by default, or CSC or QSC) and write it as FITS-WCS,
   for reference points at several right ascensions.  With CRVAL2 = 60 and
   LONPOLE = 30 the native pole is on the celestial equator, where a rounding
   error in LONPOLE is magnified, and CRPIX and CDELT put pixel centres on the
   edges between the faces of the cube. */
#include <stdio.h>
#include "ast.h"

int main( int argc, char *argv[] ) {
   static const double lons[] = { 0.0, 10.0, 20.0, 33.0, 47.5, 60.0, 77.0,
      90.0, 101.0, 120.0, 133.0, 150.0, 166.0, 180.0, 200.0, 211.0, 225.0,
      240.0, 255.0, 270.0, 283.0, 300.0, 311.0, 330.0, 345.0 };
   const char *type = argc > 1 ? argv[ 1 ] : "TSC";
   char card[ 81 ];
   int status = 0;
   astWatch( &status );
   for( int i = 0; i < 25; i++ ) {
      AstFitsChan *fc = astFitsChan( NULL, NULL, " " );
      sprintf( card, "CTYPE1  = 'RA---%s'", type );
      astPutFits( fc, card, 0 );
      sprintf( card, "CTYPE2  = 'DEC--%s'", type );
      astPutFits( fc, card, 0 );
      astPutFits( fc, "RADESYS = 'ICRS'", 0 );
      astPutFits( fc, "CRPIX1  = 88.0", 0 );
      astPutFits( fc, "CRPIX2  = 45.5", 0 );
      sprintf( card, "CRVAL1  = %.1f", lons[ i ] );
      astPutFits( fc, card, 0 );
      astPutFits( fc, "CRVAL2  = 60.0", 0 );
      astPutFits( fc, "CDELT1  = -3.6", 0 );
      astPutFits( fc, "CDELT2  = 3.6", 0 );
      astPutFits( fc, "LONPOLE = 30.0", 0 );
      astClear( fc, "Card" );
      AstFrameSet *fs = astRead( fc );
      AstFitsChan *out = astFitsChan( NULL, NULL, "Encoding=FITS-WCS" );
      printf( "%s, CRVAL1 %5.1f: astWrite returns %d\n", type, lons[ i ],
              astWrite( out, fs ) );
   }
   return !astOK;
}
