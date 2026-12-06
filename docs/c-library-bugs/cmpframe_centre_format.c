/* cmpframe_centre_format: astCentre on an axis of the second component of a
 * CmpFrame finds the Format to lend with the axis's number in its component,
 * not its number in the CmpFrame (cmpframe.c Centre), so it lends the Format
 * of an axis of the first component.
 *
 * The CmpFrame holds a TimeFrame with the Format iso.0 and a TimeFrame with
 * its default Format.  Axis 2 is the second: its Format is not a date, so its
 * centre is a whole number of gaps from zero (56000).  C lends it the Format
 * of axis 1, iso.0, and so centres it as a date (55986).
 *
 * Build with build.sh; the program takes no arguments. */
#include <stdio.h>
#include "ast.h"

/* astCentre is protected; call its entry point with a real object pointer. */
extern double astCentre_( void *, int, double, double, int * );

int main( void ) {
   int status = 0;
   AstFrame *dated, *plain, *cmp;
   double c1, c2;

   astWatch( &status );
   astBegin;

   dated = (AstFrame *) astTimeFrame( "Format=iso.0" );
   plain = (AstFrame *) astTimeFrame( " " );
   cmp = (AstFrame *) astCmpFrame( dated, plain, " " );

   c1 = astCentre_( astMakePointer( cmp ), 0, 56000.37, 1.0, &status );
   c2 = astCentre_( astMakePointer( cmp ), 1, 56000.37, 1.0, &status );
   printf( "axis 1 (dated component): %.17g\n", c1 );
   printf( "axis 2 (plain component): %.17g, a whole number of gaps would be 56000\n", c2 );

   astEnd;
   return astOK ? 0 : 1;
}
