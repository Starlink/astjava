/* rebinseq_null_input_init.c: astRebinSeqD with no input data. With no argument,
   AST__REBININIT leaves the arrays as they were; with any argument, null
   pointers for the input bounds, which are not used without input, crash. */
#include <stdio.h>
#include "ast.h"

int main( int argc, char **argv ) {
   int status = 0;
   int lbnd = 1, ubnd = 3;
   int *in_bnd = argc > 1 ? NULL : &lbnd;
   double out[ 3 ] = { 7.0, 7.0, 7.0 }, weights[ 3 ] = { 7.0, 7.0, 7.0 };
   int64_t nused = 7;

   (void) argv;
   astWatch( &status );
   astRebinSeqD( astUnitMap( 1, " " ), 0.0, 1, in_bnd, in_bnd, NULL, NULL, AST__NEAREST,
                 NULL, AST__REBININIT, 0.0, 100, -1.0, 1, &lbnd, &ubnd, in_bnd, in_bnd,
                 out, NULL, weights, &nused );
   printf( "out %g, weights %g, nused %d, status %d\n", out[ 0 ], weights[ 0 ], (int) nused, status );
   return 0;
}
