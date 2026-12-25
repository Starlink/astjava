/* rebinseq_byte_variance.c: astRebinSeqB with AST__GENVAR squares each value
   and adds it to an output variance that holds no more than 127. */
#include <stdio.h>
#include "ast.h"

int main( void ) {
   int status = 0, i;
   int lbnd = 1, ubnd = 1;
   signed char in[ 2 ] = { 100, 102 }, out = 0, out_var = 0;
   double weights[ 2 ];
   int64_t nused = 0;

   astWatch( &status );
   for( i = 0; i < 2; i++ ) {
      astRebinSeqB( astUnitMap( 1, " " ), 0.0, 1, &lbnd, &ubnd, in + i, NULL, AST__NEAREST,
                    NULL, AST__GENVAR | ( i ? AST__REBINEND : AST__REBININIT ), 0.0, 100, -1,
                    1, &lbnd, &ubnd, &lbnd, &ubnd, &out, &out_var, weights, &nused );
   }
   printf( "value %d, variance %d, status %d\n", out, out_var, status );
   return 0;
}
