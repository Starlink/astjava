/* gls_pole_half_turn: read an image with the AIPS GLS projection and its
   reference point at the celestial south pole, for reference longitudes at and
   beside 180 degrees, and write it as FITS-WCS.  At exactly 180 degrees the
   rotation from native to celestial coordinates simplifies to a ShiftMap, which
   does not cancel with the rotation that CelestialAxes makes.  The size of the
   image is given, since it decides which pixels are used to test the result. */
#include <stdio.h>
#include "ast.h"

static const char *const cards[] = {
   "NAXIS   = 2", "NAXIS1  = 100", "NAXIS2  = 80", "CTYPE1  = 'RA---GLS'",
   "CTYPE2  = 'DEC--GLS'", "CRPIX1  = 50.0", "CRPIX2  = 40.0",
   "CDELT1  = -0.25", "CDELT2  = 0.25", "CRVAL2  = -90.0",
   "EQUINOX = 2000.0" };

int main( void ) {
   static const double lons[] = { 80.0, 179.999999, 180.0, 180.000001 };
   int status = 0;
   astWatch( &status );
   for( int i = 0; i < 4; i++ ) {
      AstFitsChan *fc = astFitsChan( NULL, NULL, " " );
      for( int j = 0; j < 11; j++ ) astPutFits( fc, cards[ j ], 0 );
      astSetFitsF( fc, "CRVAL1", lons[ i ], " ", 0 );
      astClear( fc, "Card" );
      AstFrameSet *fs = astRead( fc );
      AstFitsChan *out = astFitsChan( NULL, NULL, "Encoding=FITS-WCS" );
      for( int j = 0; j < 3; j++ ) astPutFits( out, cards[ j ], 0 );
      printf( "CRVAL1 %.6f: astWrite returns %d\n", lons[ i ],
              astWrite( out, fs ) );
   }
   return 0;
}
