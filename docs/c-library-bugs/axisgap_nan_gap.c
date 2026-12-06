/* axisgap_nan_gap: astGrid of a Plot whose base box is {1e308, 0, -1e308, 1}
 * converts a NaN to an int in AxisGap (axis.c 1026) and reads the table of
 * nice gaps at index -1 (axis.c 1027 and 1033): the logarithm of the gap that
 * AxisGap works out for a box of this width is NaN, which C leaves undefined
 * to convert to an int.
 *
 * usage: axisgap_nan_gap
 * The graphics are drawn through the logging graphics module into a
 * temporary file.  The program prints the status of astGrid.
 * build.sh: grf_log */
#include <stdio.h>
#include "ast.h"

void astGrfLogInit( FILE * );
void astGrfLogClose( void );

int main( void ) {
   float gbox[ 4 ] = { 0.1f, 0.1f, 0.9f, 0.9f };
   double pbox[ 4 ] = { 1.0e308, 0.0, -1.0e308, 1.0 };
   AstFrame *frame = astFrame( 2, "" );
   AstPlot *plot = astPlot( frame, gbox, pbox, "" );
   astGrfLogInit( tmpfile() );
   astGrid( plot );
   astGrfLogClose();
   printf( "astGrid status %d\n", astStatus );
   return astOK ? 0 : 1;
}
