/* tab_wperm_past_end: write, with TabOK=1, a FrameSet whose two world axes
   both depend on the third pixel axis, the first through a LutMap.
   WorldAxes gives the second world axis a FITS axis past the last, and
   OtherAxes, which describes the first with -TAB, builds the PermMap into
   FITS axis order with outperm[ wperm[ i ] ] = i, writing past the end of
   outperm, which also leaves one of its elements uninitialised. */
#include <stdio.h>
#include "ast.h"
int main( void ) {
   int status = 0;
   int inperm[ 3 ] = { -1, -1, 1 };
   int outperm[ 2 ] = { 3, 3 };
   double con[ 1 ] = { 1.0 };
   double lut[ 3 ] = { 0.0, 1.0, 0.0 };
   astWatch( &status );
   AstPermMap *pm = astPermMap( 3, inperm, 2, outperm, con, " " );
   AstMapping *lm = (AstMapping *) astCmpMap( astLutMap( 3, lut, 1.0, 1.0, " " ),
                                              astUnitMap( 1, " " ), 0, " " );
   AstMapping *map = (AstMapping *) astCmpMap( pm, lm, 1, " " );
   AstFrameSet *fs = astFrameSet( astFrame( 3, "Domain=GRID" ), " " );
   astAddFrame( fs, AST__BASE, map, astFrame( 2, "Domain=WORLD" ) );
   AstFitsChan *fc = astFitsChan( NULL, NULL, "Encoding=FITS-WCS,TabOK=1" );
   printf( "written %d\n", astWrite( fc, fs ) );
   printf( "status %d\n", status );
   return 0;
}
