/* tpn_reference_pixel: read a TPN header whose polynomial has a constant term,
   and transform the celestial position of the reference pixel, and positions
   that differ from it by a few units in the last place, back to pixels.  The
   iteration of astTPNfwd must make each correction small relative to x and y,
   which are zero at the reference pixel. */
#include <stdio.h>
#include <math.h>
#include "ast.h"

static const char *const cards[] = {
   "CTYPE1  = 'RA---TPN'", "CTYPE2  = 'DEC--TPN'", "CRPIX1  = 50.0",
   "CRPIX2  = 40.0", "CDELT1  = -0.5", "CDELT2  = 0.5", "CRVAL1  = 10.0",
   "CRVAL2  = 50.0", "RADESYS = 'ICRS'", "PV2_1   = 1.0", "PV1_0   = 1.0",
   "PV1_1   = 20.0", "PV1_2   = 35.0" };

int main( void ) {
   int status = 0, bad = 0, n = 0;
   double x = 50.0, y = 40.0, a, b, worst = 0.0;
   astWatch( &status );
   AstFitsChan *fc = astFitsChan( NULL, NULL, " " );
   for( int i = 0; i < 13; i++ ) astPutFits( fc, cards[ i ], 0 );
   astClear( fc, "Card" );
   AstFrameSet *fs = astRead( fc );
   astTran2( fs, 1, &x, &y, 1, &a, &b );
   for( int i = -20; i <= 20; i++ ) {
      for( int j = -20; j <= 20; j++ ) {
         double p = a + i*ldexp( 1.0, -55 ), q = b + j*ldexp( 1.0, -53 ), u, v;
         astTran2( fs, 1, &p, &q, 0, &u, &v );
         n++;
         if( u == AST__BAD ) {
            bad++;
         } else {
            worst = fmax( worst, fmax( fabs( u - x ), fabs( v - y ) ) );
         }
      }
   }
   printf( "%d of %d positions are bad, and the others are within %.2g pixels\n",
           bad, n, worst );
   return 0;
}
