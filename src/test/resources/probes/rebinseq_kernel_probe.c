/* rebinseq_kernel_probe -- every output value, output variance and weight of
 * the cases of the rebinseq oracle (the Rust repository's
 * tools/oracle_fixtures/rebinseq_probe.c) whose weights call sin, cos, exp
 * or pow, for the types D, F, I and B. The oracle gives only a hash of each
 * case's outputs; these values let a test compare outputs one by one where
 * the Java runtime's elementary functions differ from the C library's in
 * the last bit. The Mappings, data, parameters, flags and environment
 * (AST_REPLACE_NAN=1) are the oracle probe's.
 *
 * Each case starts with "== <name> <type>", then "status" with that of each
 * call, "nused <n>", and "out", "var" and "weights", each followed by its
 * values, ten to a line. The input variances, and so the weights, are the
 * same for D and F, and for I and B, so only D and I have the weights. */

/* The oracle probe was compiled without fused multiply-adds. */
#pragma STDC FP_CONTRACT OFF

#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "ast.h"

static AstMapping *mapping( const char *name ) {
   if( !strcmp( name, "unit2" ) ) return (AstMapping *) astUnitMap( 2, " " );
   if( !strcmp( name, "shift_half" ) ) {
      double sh[ 2 ] = { 0.5, -0.25 };
      return (AstMapping *) astShiftMap( 2, sh, " " );
   }
   if( !strcmp( name, "zoom2" ) ) return (AstMapping *) astZoomMap( 2, 1.7, " " );
   if( !strcmp( name, "win3" ) ) {
      double a1[ 3 ] = { 0.0, 0.0, 0.0 }, a2[ 3 ] = { 1.0, 1.0, 1.0 };
      double b1[ 3 ] = { 0.3, -0.2, 0.1 }, b2[ 3 ] = { 1.1, 0.7, 1.4 };
      return (AstMapping *) astWinMap( 3, a1, a2, b1, b2, " " );
   }
   if( !strcmp( name, "nonlin3" ) ) {
      const char *f[] = { "p=a+0.05*b*c", "q=b-0.03*a*a", "r=0.9*c+0.1*a" };
      const char *i[] = { "a=p", "b=q", "c=r" };
      return (AstMapping *) astMathMap( 3, 3, 3, f, 3, i, " " );
   }
   return NULL;
}

typedef struct Case {
   const char *name;
   int ncall;
   const char *maps[ 3 ];
   int end_only;              /* Add a last call with no input? */
   int ndim;
   AstDim lbnd_in[ 3 ], ubnd_in[ 3 ], lbnd_out[ 3 ], ubnd_out[ 3 ], lbnd[ 3 ], ubnd[ 3 ];
   int spread, flags, in_var, out_var, weights, maxpix;
   double tol, wlim;
   double params[ 3 ];
} Case;

static AstDim npix( int n, const AstDim *l, const AstDim *u ) {
   AstDim r = 1;
   int i;
   for( i = 0; i < n; i++ ) r *= u[ i ] - l[ i ] + 1;
   return r;
}

#define RUN(X,Xtype,Floating,Fmt,Weights) \
static void run_##X( const Case *c ) { \
   AstDim nin = npix( c->ndim, c->lbnd_in, c->ubnd_in ); \
   AstDim nout = npix( c->ndim, c->lbnd_out, c->ubnd_out ); \
   Xtype *in = malloc( sizeof( Xtype ) * nin ), *in_var = malloc( sizeof( Xtype ) * nin ); \
   Xtype *out = malloc( sizeof( Xtype ) * nout ), *out_var = malloc( sizeof( Xtype ) * nout ); \
   double *weights = malloc( sizeof( double ) * 2 * nout ); \
   int64_t nused = 9; \
   Xtype badval = (Xtype) 120; \
   AstDim k, j; \
   int status[ 4 ], call, ncall = c->ncall + c->end_only, flags; \
   int nw = ( c->flags & AST__GENVAR ) ? 2 : 1; \
   for( k = 0; k < nout; k++ ) out[ k ] = out_var[ k ] = (Xtype) 77; \
   for( k = 0; k < 2 * nout; k++ ) weights[ k ] = 5.0; \
   for( call = 0; call < ncall; call++ ) { \
      flags = c->flags; \
      if( call == 0 ) flags |= AST__REBININIT; \
      if( call == ncall - 1 ) flags |= AST__REBINEND; \
      for( k = 0; k < nin; k++ ) { \
         j = k + 13 * call; \
         if( Floating ) { \
            in[ k ] = (Xtype) ( ( ( 7 * j ) % 97 ) * 0.37 - 10.0 ); \
            in_var[ k ] = (Xtype) ( ( ( 3 * j ) % 11 ) * 0.5 + 0.25 ); \
         } else { \
            in[ k ] = (Xtype) ( ( ( 7 * j ) % 23 ) - 11 ); \
            in_var[ k ] = (Xtype) ( ( ( 3 * j ) % 11 ) + 1 ); \
         } \
         if( ( c->flags & AST__USEBAD ) && j % 17 == 3 ) in[ k ] = badval; \
         if( ( c->flags & AST__USEBAD ) && j % 19 == 5 ) in_var[ k ] = badval; \
      } \
      AstMapping *m = mapping( c->maps[ call < c->ncall ? call : 0 ] ); \
      astRebinSeq8##X( m, c->wlim, c->ndim, c->lbnd_in, c->ubnd_in, \
                       call < c->ncall ? in : NULL, c->in_var ? in_var : NULL, \
                       c->spread, c->params, flags, c->tol, c->maxpix, badval, \
                       c->ndim, c->lbnd_out, c->ubnd_out, c->lbnd, c->ubnd, out, \
                       c->out_var ? out_var : NULL, c->weights ? weights : NULL, \
                       c->weights ? &nused : NULL ); \
      status[ call ] = astStatus; \
      astClearStatus; \
      m = astAnnul( m ); \
   } \
   printf( "== %s " #X "\nstatus", c->name ); \
   for( call = 0; call < ncall; call++ ) printf( " %d", status[ call ] ); \
   printf( "\nnused %lld\nout", (long long) nused ); \
   for( k = 0; k < nout; k++ ) printf( "%s" Fmt, k % 10 ? " " : "\n", out[ k ] ); \
   printf( "\nvar" ); \
   for( k = 0; k < nout; k++ ) printf( "%s" Fmt, k % 10 ? " " : "\n", out_var[ k ] ); \
   if( Weights ) { \
      printf( "\nweights" ); \
      for( k = 0; k < nw * nout; k++ ) printf( "%s%.17g", k % 10 ? " " : "\n", weights[ k ] ); \
   } \
   printf( "\n" ); \
   free( in ); free( in_var ); free( out ); free( out_var ); free( weights ); \
}

RUN(D,double,1,"%.17g",1)
RUN(F,float,1,"%.9g",0)
RUN(I,int,0,"%d",1)
RUN(B,signed char,0,"%d",0)

#define C2(...) {-3,2}, {16,16}, __VA_ARGS__, {-3,2}, {16,16}

int main( void ) {
   int status = 0, i;
   static const Case cases[] = {
      { "sinc_parwgt", 2, { "shift_half", "unit2" }, 0, 2, C2( {-5,0}, {18,18} ),
        AST__SINC, AST__PARWGT | AST__USEVAR, 1, 1, 1, 50, 0.1, 0.0, {0.7, 2.0, 0.0} },
      { "sincgauss_genvar", 2, { "zoom2", "shift_half" }, 0, 2, C2( {-5,0}, {30,30} ),
        AST__SINCGAUSS, AST__USEBAD | AST__GENVAR, 0, 1, 1, 50, 0.1, 0.0, {0.0, 1.5, 0.0} },
      { "gauss_varwgt", 2, { "unit2", "shift_half" }, 0, 2, C2( {-5,0}, {18,18} ),
        AST__GAUSS, AST__VARWGT | AST__USEVAR, 1, 1, 1, 50, 0.0, 0.0, {2.0, 1.2, 0.0} },
      { "win3_varwgt", 2, { "win3", "nonlin3" }, 0, 3, {-2,0,1}, {6,7,5}, {-3,-1,0}, {9,8,9},
        {-2,0,1}, {6,7,5}, AST__LINEAR, AST__USEBAD | AST__VARWGT | AST__GENVAR, 1, 1, 1, 50, 0.1, 0.0 },
      { "sombcos_win3", 1, { "win3" }, 1, 3, {-2,0,1}, {6,7,5}, {-3,-1,0}, {9,8,9},
        {-2,0,1}, {6,7,5}, AST__SOMBCOS, AST__USEVAR, 1, 1, 1, 50, 0.1, 0.0, {2.0, 2.0, 0.0} },
   };
   astWatch( &status );
   for( i = 0; i < (int) ( sizeof( cases ) / sizeof( cases[ 0 ] ) ); i++ ) {
      run_D( cases + i ); run_F( cases + i ); run_I( cases + i ); run_B( cases + i );
   }
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11
 * probes.sh source: name
 * probes.sh env: AST_REPLACE_NAN=1
 * probes.sh stderr: dropped
 * probes.sh output: rebinseq_kernel_probe.out build-ast-nofma
 */
