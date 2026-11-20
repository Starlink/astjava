/* chebymap_sip: a FrameSet whose pixel to sky Mapping holds a ChebyMap is
   written as a FITS-WCS SIP header that does not describe it.  SIPIntWorld
   takes the first Mapping for which astIsAPolyMap holds, and a ChebyMap is
   a PolyMap; AnalysePoly, which needs an iterative inverse, gives up, but
   SIPIntWorld goes on and stores the coefficients astPolyCoeffs gives, so
   the Chebyshev coefficients of the ChebyMap, which apply to the inputs
   normalised to its bounding box, are written as SIP's coefficients of
   powers of the pixel offsets.  The ChebyMap here is
   u = 50 T1(x/50) + 5 T2(x/50), v = 50 T1(y/50) + 3 T2(y/50) over
   [-50, 50], that is u = x + 5 (2 (x/50)^2 - 1); the header has
   A_1_0 = 49 and A_2_0 = 5 where u - x = 0.004 x^2 - 5.  Reading the
   header back gives sky positions far from the FrameSet's.  The same
   FrameSet with a MathMap of the same transformation in place of the
   ChebyMap is not written at all (the last line, "MathMap written 0"). */
#include <stdio.h>
#include "ast.h"

int main( void ) {
   int status = 0;
   double fc[] = { 50.0, 1, 1, 0, 5.0, 1, 2, 0, 50.0, 2, 0, 1, 3.0, 2, 0, 2 };
   double ic[] = { 50.0, 1, 1, 0, -5.0, 1, 2, 0, 50.0, 2, 0, 1, -3.0, 2, 0, 2 };
   double flb[] = { -50, -50 }, fub[] = { 50, 50 }, ilb[] = { -60, -60 }, iub[] = { 60, 60 };
   double sh[] = { -50, -50 };
   double x[ 2 ] = { 1.0, 90.0 }, y[ 2 ] = { 1.0, 30.0 }, a[ 2 ], b[ 2 ], c[ 2 ], d[ 2 ];
   char card[ 81 ];
   astWatch( &status );
   AstChebyMap *cm = astChebyMap( 2, 2, 4, fc, 4, ic, flb, fub, ilb, iub, " " );
   AstMapping *shift = (AstMapping *) astShiftMap( 2, sh, " " );
   AstMapping *zoom = (AstMapping *) astZoomMap( 2, 1.0/3600*AST__DD2R, " " );
   AstWcsMap *tan = astWcsMap( 2, AST__TAN, 1, 2, " " );
   astInvert( tan );
   AstMapping *m = (AstMapping *) astCmpMap( astCmpMap( astCmpMap( shift, cm, 1, " " ), zoom, 1, " " ),
                                             tan, 1, " " );
   AstFrameSet *fs = astFrameSet( astFrame( 2, " " ), " " );
   astAddFrame( fs, AST__BASE, m, astSkyFrame( " " ) );
   AstFitsChan *fch = astFitsChan( NULL, NULL, " " );
   astPutFits( fch, "NAXIS1  = 100", 0 );
   astPutFits( fch, "NAXIS2  = 100", 0 );
   astSet( fch, "Encoding=FITS-WCS" );
   printf( "written %d\n", astWrite( fch, fs ) );
   astClear( fch, "Card" );
   while( astFindFits( fch, "%f", card, 1 ) ) {
      if( card[ 0 ] == 'A' || card[ 0 ] == 'B' || card[ 0 ] == 'C' ) printf( "%.30s\n", card );
   }
   astClear( fch, "Card" );
   AstFrameSet *back = astRead( fch );
   astTran2( fs, 2, x, y, 1, a, b );
   astTran2( back, 2, x, y, 1, c, d );
   for( int i = 0; i < 2; i++ ) {
      printf( "pixel %g %g: FrameSet %.10g %.10g header %.10g %.10g\n", x[ i ], y[ i ], a[ i ], b[ i ],
              c[ i ], d[ i ] );
   }
   printf( "status %d\n", status );

   const char *fwd[] = { "u = x + 5*(2*(x/50)*(x/50) - 1)", "v = y + 3*(2*(y/50)*(y/50) - 1)" };
   const char *inv[] = { "x = u", "y = v" };
   AstMapping *mm = (AstMapping *) astMathMap( 2, 2, 2, fwd, 2, inv, " " );
   m = (AstMapping *) astCmpMap( astCmpMap( astCmpMap( shift, mm, 1, " " ), zoom, 1, " " ), tan, 1, " " );
   fs = astFrameSet( astFrame( 2, " " ), " " );
   astAddFrame( fs, AST__BASE, m, astSkyFrame( " " ) );
   fch = astFitsChan( NULL, NULL, " " );
   astPutFits( fch, "NAXIS1  = 100", 0 );
   astPutFits( fch, "NAXIS2  = 100", 0 );
   astSet( fch, "Encoding=FITS-WCS" );
   int written = astWrite( fch, fs );
   printf( "MathMap written %d ncard %d status %d\n", written, astGetI( fch, "Ncard" ), status );
   return 0;
}
