/* tab_missing_table: read a FITS-WCS header whose second axis uses -TAB with a
   table the FitsChan does not hold, after a linear first axis, with
   TabOK=1.  TabMapping annuls the first axis's UnitMap twice.
   With the argument "first", the -TAB axis is the first axis instead, and
   the read fails cleanly. */
#include <stdio.h>
#include <string.h>
#include "ast.h"

int main( int argc, char **argv ) {
   int status = 0;
   int first = argc > 1 && !strcmp( argv[ 1 ], "first" );
   const char *later[] = { "NAXIS   = 2", "NAXIS1  = 10", "NAXIS2  = 10",
                           "CRPIX1  = 1", "CRPIX2  = 1", "CDELT1  = 1.0",
                           "CDELT2  = 1.0", "CTYPE1  = 'XPOS'",
                           "CTYPE2  = 'YPOS-TAB'", "CRVAL1  = 0.0",
                           "CRVAL2  = 0.0", "PS2_0   = 'TABLE2'", NULL };
   const char *early[] = { "NAXIS   = 2", "NAXIS1  = 10", "NAXIS2  = 10",
                           "CRPIX1  = 1", "CRPIX2  = 1", "CDELT1  = 1.0",
                           "CDELT2  = 1.0", "CTYPE1  = 'XPOS-TAB'",
                           "CTYPE2  = 'YPOS'", "CRVAL1  = 0.0",
                           "CRVAL2  = 0.0", "PS1_0   = 'TABLE1'", NULL };
   const char **cards = first ? early : later;
   astWatch( &status );
   AstFitsChan *fc = astFitsChan( NULL, NULL, "TabOK=1" );
   for( int i = 0; cards[ i ]; i++ ) astPutFits( fc, cards[ i ], 0 );
   astClear( fc, "Card" );
   AstObject *obj = astRead( fc );
   printf( "read %s status %d\n", obj ? astGetC( obj, "Class" ) : "(null)", status );
   return 0;
}
