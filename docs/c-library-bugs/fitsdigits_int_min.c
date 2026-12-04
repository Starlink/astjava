/* fitsdigits_int_min: a FitsChan whose FitsDigits is INT_MIN formats a
   floating value. EncodeFloat (fitschan.c) takes the number of digits as
   -digits for a negative value, which overflows for INT_MIN, and then
   subtracts one from it for a value between -0.001 and -0.0001. */
#include <limits.h>
#include <stdio.h>
#include "ast.h"
int main( void ) {
   int status = 0;
   char card[ 81 ];
   double c[ 2 ] = { -5.1E-4, 1.0E300 };
   astWatch( &status );
   AstFitsChan *fc = astFitsChan( NULL, NULL, " " );
   astSetI( fc, "FitsDigits", INT_MIN );
   astSetFitsCF( fc, "C", c, NULL, 0 );
   astClear( fc, "Card" );
   if( astFindFits( fc, "C", card, 0 ) ) printf( "card %s\n", card );
   printf( "status %d\n", status );
   return 0;
}
