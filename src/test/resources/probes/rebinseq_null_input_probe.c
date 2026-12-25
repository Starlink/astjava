/* rebinseq_null_input_probe.c: astRebinSeqD with no input data, which starts
 * or ends a sequence without adding to it. The arrays hold 7 beforehand, and
 * the count of input pixels used is 4.
 */
#include <stdio.h>
#include "ast.h"

static void call( const char *name, int flags, int var, int norm ) {
   AstDim lbnd = 1, ubnd = 3;
   double out[ 3 ], out_var[ 3 ], weights[ 6 ];
   int64_t nused = 4;
   int i;

   for( i = 0; i < 3; i++ ) out[ i ] = out_var[ i ] = 7.0;
   for( i = 0; i < 6; i++ ) weights[ i ] = i < 3 ? i : 7.0;
   astRebinSeq8D( astUnitMap( 1, " " ), 0.0, 1, NULL, NULL, NULL, NULL,
                  AST__LINEAR, NULL, flags, 0.0, 100, -1.0, 1, &lbnd, &ubnd,
                  NULL, NULL, out, var ? out_var : NULL,
                  norm ? weights : NULL, norm ? &nused : NULL );
   printf( "== %s\nstatus %d\nout", name, astStatus );
   astClearStatus;
   for( i = 0; i < 3; i++ ) printf( " %.17g", out[ i ] );
   printf( "\nvar" );
   for( i = 0; i < 3; i++ ) printf( " %.17g", out_var[ i ] );
   printf( "\nweights" );
   for( i = 0; i < 6; i++ ) printf( " %.17g", weights[ i ] );
   printf( "\nnused %lld\n", (long long) nused );
}

int main( void ) {
   int status = 0;

   astWatch( &status );
   astBegin;
   call( "init", AST__REBININIT, 1, 1 );
   call( "end", AST__REBINEND, 0, 1 );
   call( "init_end", AST__REBININIT | AST__REBINEND, 0, 1 );
   call( "end_var", AST__REBINEND, 1, 1 );
   call( "end_usevar", AST__REBINEND | AST__USEVAR, 1, 1 );
   call( "end_genvar", AST__REBINEND | AST__GENVAR, 1, 1 );
   call( "end_nonorm", AST__REBINEND | AST__NONORM, 1, 1 );
   call( "init_end_no_weights", AST__REBININIT | AST__REBINEND, 1, 0 );
   astEnd;
   return status;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off
 * probes.sh source: name
 * probes.sh stderr: dropped
 * probes.sh output: rebinseq_null_input_probe.out build-ast-nofma
 */
