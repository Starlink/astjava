/* ismaplinear_small_units: an energy axis in joules, sampled linearly in
   velocity (CTYPE1 = 'ENER-VEL'), written as FITS-WCS and read back.
   Over the default 500 pixels the axis runs from 8.95e-25 J to 9.41e-25 J.
   IsMapLinear (fitschan.c) compares these bounds with astEQUAL, whose
   absolute floor of 1e-12 finds them equal, and, their mean being below
   1e-15, tests the range -1 J to 1 J instead, over which the inverse gives
   the same pixel coordinate everywhere, so the pixel axis is taken to be
   independent of the energy and the axis linear. The write gives a linear
   ENER axis, whose values differ from those of the header by more than ten
   pixels at the reference pixel. */
#include <stdio.h>
#include <string.h>
#include "ast.h"
int main( void ) {
   static const char *cards[] = {
      "NAXIS1  =                 1024",
      "CTYPE1  = 'ENER-VEL'",
      "CRVAL1  =          9.4250E-25",
      "CRPIX1  =              512.500",
      "CDELT1  =          9.4250E-29",
      "CUNIT1  = 'J       '",
      "RESTFRQ =           1.4204E+09",
      "SPECSYS = 'BARYCENT'" };
   int status = 0, i;
   double pix[ 3 ] = { 1.0, 100.0, 512.5 }, w1[ 3 ], w2[ 3 ];
   char card[ 81 ];
   astWatch( &status );
   AstFitsChan *in = astFitsChan( NULL, NULL, " " );
   for( i = 0; i < 8; i++ ) astPutFits( in, cards[ i ], 0 );
   astClear( in, "Card" );
   AstFrameSet *fs = astRead( in );
   AstFitsChan *out = astFitsChan( NULL, NULL, "Encoding=FITS-WCS" );
   printf( "written %d\n", astWrite( out, fs ) );
   astClear( out, "Card" );
   if( astFindFits( out, "CTYPE1", card, 0 ) ) printf( "%s\n", card );
   astClear( out, "Card" );
   AstFrameSet *back = astRead( out );
   astTran1( fs, 3, pix, 1, w1 );
   astTran1( back, 3, pix, 1, w2 );
   for( i = 0; i < 3; i++ ) {
      printf( "pixel %g: header %.10g J, read back %.10g J\n", pix[ i ], w1[ i ], w2[ i ] );
   }
   printf( "status %d\n", status );
   return 0;
}
