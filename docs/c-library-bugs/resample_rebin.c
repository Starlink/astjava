/* resample_rebin: runs one or more cases through astResample<X> or
 * astRebin<X>, as jniast's Mapping.c calls them.
 *
 * Usage: resample_rebin CASEFILE [ID]
 *
 * Each line of CASEFILE is one case, whitespace-separated:
 *   id op type mapping ndin ndout lbnd_in[ndin] ubnd_in[ndin]
 *   lbnd_out[ndout] ubnd_out[ndout] lbnd[n] ubnd[n] scheme param0 param1
 *   flags usevar tol maxpix badval wlim seed badpm badvarpm nanpm
 * where op is R (resample) or B (rebin), type is one of D F L I S B,
 * mapping names one of the Mappings below, lbnd and ubnd have the output's
 * dimensions for R and the input's for B, and the input data and variances
 * are pseudo-random values from seed, with badpm, badvarpm and nanpm in
 * every 1000 pixels made bad, given a bad variance or made NaN.  With ID
 * only that case is run.
 *
 * Output per case: "C id status nbad", "O" + every output value, and
 * "V" + every output variance when variances are used.  Floating values
 * are printed as the 16 hex digits of the double's bits, integers in
 * decimal. */
#pragma STDC FP_CONTRACT OFF

#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <math.h>
#include "ast.h"

static AstMapping *winmap2( void ) {
   double a1[ 2 ] = { 0.0, 0.0 }, a2[ 2 ] = { 1.0, 1.0 };
   double b1[ 2 ] = { 0.5, -1.0 }, b2[ 2 ] = { 1.8, 0.2 };
   return (AstMapping *) astWinMap( 2, a1, a2, b1, b2, " " );
}

static AstMapping *sqrt1( void ) {
   const char *f[] = { "y=x+0.1*sqrt(x*x+4)" };
   const char *i[] = { "x=y-0.1*sqrt(y*y+4)" };
   return (AstMapping *) astMathMap( 1, 1, 1, f, 1, i, " " );
}

static AstMapping *poly2( void ) {
   double cf[] = { 0.1, 1, 0, 0,   1.02, 1, 1, 0,   0.003, 1, 0, 2,
                   -0.3, 2, 0, 0,  0.97, 2, 0, 1,   0.002, 2, 1, 1 };
   double ci[] = { -0.1, 1, 0, 0,  0.98, 1, 1, 0,   -0.003, 1, 0, 2,
                   0.3, 2, 0, 0,   1.03, 2, 0, 1,   -0.002, 2, 1, 1 };
   return (AstMapping *) astPolyMap( 2, 2, 6, cf, 6, ci, " " );
}

static AstMapping *nonlin2x( void ) {
   const char *f[] = { "p=a+0.02*a*b-0.3", "q=b-0.015*a*a+0.2" };
   const char *i[] = { "a=p-0.02*p*q+0.3", "b=q+0.015*p*p-0.2" };
   return (AstMapping *) astMathMap( 2, 2, 2, f, 2, i, " " );
}

static AstMapping *win3( void ) {
   double a1[ 3 ] = { 0.0, 0.0, 0.0 }, a2[ 3 ] = { 1.0, 1.0, 1.0 };
   double b1[ 3 ] = { 0.3, -0.2, 0.1 }, b2[ 3 ] = { 1.1, 0.7, 1.4 };
   return (AstMapping *) astWinMap( 3, a1, a2, b1, b2, " " );
}

static AstMapping *mapping( const char *name ) {
   if( !strcmp( name, "unit1" ) ) return (AstMapping *) astUnitMap( 1, " " );
   if( !strcmp( name, "shift1" ) ) {
      double sh[ 1 ] = { 0.37 };
      return (AstMapping *) astShiftMap( 1, sh, " " );
   }
   if( !strcmp( name, "zoom1" ) ) return (AstMapping *) astZoomMap( 1, 1.3, " " );
   if( !strcmp( name, "shrink1" ) ) return (AstMapping *) astZoomMap( 1, 0.45, " " );
   if( !strcmp( name, "cubic1r" ) ) {
      const char *f[] = { "p=a" };
      const char *i[] = { "a=0.001*p*p*p+0.5*p" };
      return (AstMapping *) astMathMap( 1, 1, 1, f, 1, i, " " );
   }
   if( !strcmp( name, "cubic1b" ) ) {
      const char *f[] = { "p=0.001*a*a*a+0.5*a" };
      const char *i[] = { "a=p" };
      return (AstMapping *) astMathMap( 1, 1, 1, f, 1, i, " " );
   }
   if( !strcmp( name, "poly1" ) ) {
      double cf[] = { 0.2, 1, 0,   1.1, 1, 1,   0.004, 1, 2 };
      double ci[] = { -0.18, 1, 0,   0.91, 1, 1,   -0.003, 1, 2 };
      return (AstMapping *) astPolyMap( 1, 1, 3, cf, 3, ci, " " );
   }
   if( !strcmp( name, "sqrt1" ) ) return sqrt1();
   if( !strcmp( name, "unit2" ) ) return (AstMapping *) astUnitMap( 2, " " );
   if( !strcmp( name, "shift_half" ) ) {
      double sh[ 2 ] = { 0.5, -0.25 };
      return (AstMapping *) astShiftMap( 2, sh, " " );
   }
   if( !strcmp( name, "zoom2" ) ) return (AstMapping *) astZoomMap( 2, 1.7, " " );
   if( !strcmp( name, "shrink2" ) ) return (AstMapping *) astZoomMap( 2, 0.45, " " );
   if( !strcmp( name, "perm" ) ) {
      int p[ 2 ] = { 2, 1 };
      return (AstMapping *) astPermMap( 2, p, 2, p, NULL, " " );
   }
   if( !strcmp( name, "nonlin2r" ) ) {
      const char *f[] = { "p=a", "q=b" };
      const char *i[] = { "a=p+0.02*p*q-0.3", "b=q-0.015*p*p+0.2" };
      return (AstMapping *) astMathMap( 2, 2, 2, f, 2, i, " " );
   }
   if( !strcmp( name, "nonlin2b" ) ) {
      const char *f[] = { "p=a+0.02*a*b-0.3", "q=b-0.015*a*a+0.2" };
      const char *i[] = { "a=p", "b=q" };
      return (AstMapping *) astMathMap( 2, 2, 2, f, 2, i, " " );
   }
   if( !strcmp( name, "poly2" ) ) return poly2();
   if( !strcmp( name, "cmp_poly_win" ) ) {
      return (AstMapping *) astCmpMap( poly2(), winmap2(), 1, " " );
   }
   if( !strcmp( name, "cmp_perm_zoom" ) ) {
      int p[ 2 ] = { 2, 1 };
      return (AstMapping *) astCmpMap( astPermMap( 2, p, 2, p, NULL, " " ),
                                       astZoomMap( 2, 0.8, " " ), 1, " " );
   }
   if( !strcmp( name, "par_zoom_sqrt" ) ) {
      return (AstMapping *) astCmpMap( astZoomMap( 1, 1.2, " " ), sqrt1(), 0, " " );
   }
   if( !strcmp( name, "cmp_win_nonlin" ) ) {
      return (AstMapping *) astCmpMap( winmap2(), nonlin2x(), 1, " " );
   }
   if( !strcmp( name, "matrix2" ) ) {
      double m[ 4 ] = { 1.1, 0.2, -0.15, 0.9 };
      return (AstMapping *) astMatrixMap( 2, 2, 0, m, " " );
   }
   if( !strcmp( name, "perm23" ) ) {
      int ip[ 2 ] = { 2, 1 }, op[ 3 ] = { 2, 1, -1 };
      double c[ 1 ] = { 1.5 };
      return (AstMapping *) astPermMap( 2, ip, 3, op, c, " " );
   }
   if( !strcmp( name, "perm32" ) ) {
      int ip[ 3 ] = { 1, -1, 2 }, op[ 2 ] = { 1, 3 };
      double c[ 1 ] = { 0.7 };
      return (AstMapping *) astPermMap( 3, ip, 2, op, c, " " );
   }
   if( !strcmp( name, "win3" ) ) return win3();
   if( !strcmp( name, "nonlin3r" ) ) {
      const char *f[] = { "p=a", "q=b", "r=c" };
      const char *i[] = { "a=p+0.05*q*r", "b=q-0.03*p*p", "c=0.9*r+0.1*p" };
      return (AstMapping *) astMathMap( 3, 3, 3, f, 3, i, " " );
   }
   if( !strcmp( name, "nonlin3b" ) ) {
      const char *f[] = { "p=a+0.05*b*c", "q=b-0.03*a*a", "r=0.9*c+0.1*a" };
      const char *i[] = { "a=p", "b=q", "c=r" };
      return (AstMapping *) astMathMap( 3, 3, 3, f, 3, i, " " );
   }
   if( !strcmp( name, "cmp3" ) ) {
      int ip[ 3 ] = { 2, 3, 1 }, op[ 3 ] = { 3, 1, 2 };
      AstMapping *par = (AstMapping *) astCmpMap( winmap2(), astZoomMap( 1, 1.1, " " ), 0, " " );
      return (AstMapping *) astCmpMap( par, astPermMap( 3, ip, 3, op, NULL, " " ), 1, " " );
   }
   if( !strcmp( name, "cmp_nl3_win3" ) ) {
      const char *f[] = { "p=a+0.05*b*c", "q=b-0.03*a*a", "r=0.9*c+0.1*a" };
      const char *i[] = { "a=p-0.05*q*r", "b=q+0.03*p*p", "c=(r-0.1*p)/0.9" };
      return (AstMapping *) astCmpMap( astMathMap( 3, 3, 3, f, 3, i, " " ), win3(), 1, " " );
   }
   if( !strcmp( name, "noinverse" ) ) {
      const char *f[] = { "p=a", "q=b" };
      const char *i[] = { "a", "b" };
      return (AstMapping *) astMathMap( 2, 2, 2, f, 2, i, " " );
   }
   if( !strcmp( name, "noforward" ) ) {
      const char *f[] = { "p", "q" };
      const char *i[] = { "a=p", "b=q" };
      return (AstMapping *) astMathMap( 2, 2, 2, f, 2, i, " " );
   }
   fprintf( stderr, "no mapping %s\n", name );
   exit( 2 );
}

static int scheme( const char *s ) {
   if( !strcmp( s, "nearest" ) ) return AST__NEAREST;
   if( !strcmp( s, "linear" ) ) return AST__LINEAR;
   if( !strcmp( s, "sinc" ) ) return AST__SINC;
   if( !strcmp( s, "sincsinc" ) ) return AST__SINCSINC;
   if( !strcmp( s, "sinccos" ) ) return AST__SINCCOS;
   if( !strcmp( s, "somb" ) ) return AST__SOMB;
   if( !strcmp( s, "sombcos" ) ) return AST__SOMBCOS;
   if( !strcmp( s, "sincgauss" ) ) return AST__SINCGAUSS;
   if( !strcmp( s, "gauss" ) ) return AST__GAUSS;
   if( !strcmp( s, "blockave" ) ) return AST__BLOCKAVE;
   if( !strcmp( s, "ukern1" ) ) return AST__UKERN1;
   if( !strcmp( s, "uinterp" ) ) return AST__UINTERP;
   fprintf( stderr, "no scheme %s\n", s );
   exit( 2 );
}

/* A triangular kernel for AST__UKERN1, scaled by params[1]. */
static void tri_kernel( double offset, const double params[], int flags, double *value ) {
   double a = offset < 0.0 ? -offset : offset;
   *value = ( a < 2.0 ? 1.0 - 0.5 * a : 0.0 ) * ( params[ 1 ] < 0.0 ? 1.0 : params[ 1 ] );
}

/* An interpolation function for AST__UINTERP, scaled by params[0]. */
#define UINTERP(X,Xtype) \
static void uinterp_##X( int ndim_in, const AstDim lbnd_in[], const AstDim ubnd_in[], \
                         const Xtype in[], const Xtype in_var[], AstDim npoint, \
                         const AstDim offset[], const double *const coords[], \
                         const double params[], int flags, Xtype badval, \
                         Xtype *out, Xtype *out_var, AstDim *nbad ) { \
   AstDim point; \
   int idim; \
   double sum; \
   *nbad = 0; \
   for( point = 0; point < npoint; point++ ) { \
      if( coords[ 0 ][ point ] > ubnd_in[ 0 ] ) { \
         out[ offset[ point ] ] = badval; \
         if( out_var ) out_var[ offset[ point ] ] = badval; \
         ( *nbad )++; \
      } else { \
         sum = 0.0; \
         for( idim = 0; idim < ndim_in; idim++ ) sum += params[ 0 ] * coords[ idim ][ point ]; \
         out[ offset[ point ] ] = (Xtype) sum; \
         if( out_var ) out_var[ offset[ point ] ] = in[ 0 ]; \
      } \
   } \
}
UINTERP(D,double)
UINTERP(F,float)
UINTERP(L,long int)
UINTERP(I,int)
UINTERP(S,short int)
UINTERP(B,signed char)

typedef struct Case {
   long id;
   char op, type;
   char map[ 40 ], scheme[ 20 ], badval[ 40 ];
   int ndin, ndout;
   int lbin[ 3 ], ubin[ 3 ], lbout[ 3 ], ubout[ 3 ], lb[ 3 ], ub[ 3 ];
   double params[ 2 ], tol, wlim;
   int flags, usevar, maxpix;
   uint64_t seed;
   int badpm, badvarpm, nanpm;
} Case;

static uint64_t rstate;
static long rnext( void ) {
   rstate = rstate * 6364136223846793005ULL + 1442695040888963407ULL;
   return (long) ( rstate >> 33 );
}

static long npix( int n, const int *l, const int *u ) {
   long r = 1;
   for( int i = 0; i < n; i++ ) r *= (long) u[ i ] - l[ i ] + 1;
   return r;
}

static void pd( double d ) {
   uint64_t b;
   memcpy( &b, &d, 8 );
   printf( " %016llx", (unsigned long long) b );
}

#define RUN(X,Xtype,Floating,Fmt,Cast) \
static void run_##X( const Case *c ) { \
   AstMapping *m = mapping( c->map ); \
   long nin = npix( c->ndin, c->lbin, c->ubin ); \
   long nout = npix( c->ndout, c->lbout, c->ubout ); \
   if( nin < 1 ) nin = 1; \
   if( nout < 1 ) nout = 1; \
   Xtype *in = malloc( sizeof( Xtype ) * nin ), *in_var = malloc( sizeof( Xtype ) * nin ); \
   Xtype *out = malloc( sizeof( Xtype ) * nout ), *out_var = malloc( sizeof( Xtype ) * nout ); \
   Xtype badval; \
   long k, r; \
   int nbad = 0, status; \
   if( !strcmp( c->badval, "nan" ) ) badval = (Xtype) NAN; \
   else badval = (Xtype) strtod( c->badval, NULL ); \
   if( !Floating ) badval = (Xtype) strtoll( c->badval, NULL, 10 ); \
   rstate = c->seed; \
   for( k = 0; k < nin; k++ ) { \
      r = rnext(); \
      switch( c->type ) { \
         case 'D': case 'F': in[ k ] = (Xtype) ( ( r % 20001 - 10000 ) * 0.001 ); break; \
         case 'B': in[ k ] = (Xtype) ( r % 201 - 100 ); break; \
         case 'S': in[ k ] = (Xtype) ( r % 20001 - 10000 ); break; \
         case 'I': in[ k ] = (Xtype) ( r % 2000001 - 1000000 ); break; \
         case 'L': in[ k ] = (Xtype) ( ( r % 2000001 - 1000000 ) * 1000 ); break; \
      } \
      r = rnext(); \
      if( r % 1000 < c->badpm ) in[ k ] = badval; \
      else if( r % 1000 >= 1000 - c->nanpm ) in[ k ] = (Xtype) NAN; \
      r = rnext(); \
      if( Floating ) in_var[ k ] = (Xtype) ( ( r % 1000 ) * 0.01 + 0.01 ); \
      else in_var[ k ] = (Xtype) ( r % 100 ); \
      r = rnext(); \
      if( r % 1000 < c->badvarpm ) in_var[ k ] = badval; \
   } \
   for( k = 0; k < nout; k++ ) out[ k ] = out_var[ k ] = (Xtype) 77; \
   if( c->op == 'R' ) { \
      int interp = scheme( c->scheme ); \
      void (*finterp)( void ) = interp == AST__UKERN1 ? (void (*)( void )) tri_kernel : \
                                interp == AST__UINTERP ? (void (*)( void )) uinterp_##X : NULL; \
      nbad = astResample##X( m, c->ndin, c->lbin, c->ubin, in, c->usevar ? in_var : NULL, \
                             interp, finterp, c->params, c->flags, c->tol, c->maxpix, \
                             badval, c->ndout, c->lbout, c->ubout, c->lb, c->ub, out, \
                             c->usevar ? out_var : NULL ); \
   } else { \
      REBIN_##X( m, c->wlim, c->ndin, c->lbin, c->ubin, in, c->usevar ? in_var : NULL, \
                   scheme( c->scheme ), c->params, c->flags | ( c->usevar ? AST__USEVAR : 0 ), \
                   c->tol, c->maxpix, badval, c->ndout, c->lbout, c->ubout, c->lb, c->ub, \
                   out, c->usevar ? out_var : NULL ); \
   } \
   status = astStatus; \
   astClearStatus; \
   if( status ) nbad = 0; \
   printf( "C %ld %d %d\nO", c->id, status, nbad ); \
   for( k = 0; k < nout; k++ ) { if( Floating ) pd( (double) out[ k ] ); else printf( " " Fmt, (Cast) out[ k ] ); } \
   printf( "\n" ); \
   if( c->usevar ) { \
      printf( "V" ); \
      for( k = 0; k < nout; k++ ) { if( Floating ) pd( (double) out_var[ k ] ); else printf( " " Fmt, (Cast) out_var[ k ] ); } \
      printf( "\n" ); \
   } \
   free( in ); free( in_var ); free( out ); free( out_var ); \
   m = astAnnul( m ); \
}

#define REBIN_D astRebinD
#define REBIN_F astRebinF
#define REBIN_I astRebinI
#define NOREBIN(...) ( fprintf( stderr, "no rebin type\n" ), exit( 2 ) )
#define REBIN_L NOREBIN
#define REBIN_S NOREBIN
#define REBIN_B NOREBIN
RUN(D,double,1,"%lld",long long)
RUN(F,float,1,"%lld",long long)
RUN(L,long int,0,"%lld",long long)
RUN(I,int,0,"%lld",long long)
RUN(S,short int,0,"%lld",long long)
RUN(B,signed char,0,"%lld",long long)

static int readints( char **save, int n, int *a ) {
   for( int i = 0; i < n; i++ ) {
      char *t = strtok_r( NULL, " \n", save );
      if( !t ) return 0;
      a[ i ] = atoi( t );
   }
   return 1;
}

int main( int argc, char **argv ) {
   int status = 0;
   long only = argc > 2 ? atol( argv[ 2 ] ) : -1;
   FILE *f = fopen( argv[ 1 ], "r" );
   char line[ 4096 ];
   astWatch( &status );
   while( fgets( line, sizeof( line ), f ) ) {
      Case c;
      char *save, *t;
      memset( &c, 0, sizeof( c ) );
      t = strtok_r( line, " \n", &save ); c.id = atol( t );
      t = strtok_r( NULL, " \n", &save ); c.op = t[ 0 ];
      t = strtok_r( NULL, " \n", &save ); c.type = t[ 0 ];
      t = strtok_r( NULL, " \n", &save ); strcpy( c.map, t );
      t = strtok_r( NULL, " \n", &save ); c.ndin = atoi( t );
      t = strtok_r( NULL, " \n", &save ); c.ndout = atoi( t );
      readints( &save, c.ndin, c.lbin ); readints( &save, c.ndin, c.ubin );
      readints( &save, c.ndout, c.lbout ); readints( &save, c.ndout, c.ubout );
      /* Resampling's region is on the output grid, rebinning's on the input grid. */
      readints( &save, c.op == 'R' ? c.ndout : c.ndin, c.lb );
      readints( &save, c.op == 'R' ? c.ndout : c.ndin, c.ub );
      t = strtok_r( NULL, " \n", &save ); strcpy( c.scheme, t );
      t = strtok_r( NULL, " \n", &save ); c.params[ 0 ] = strtod( t, NULL );
      t = strtok_r( NULL, " \n", &save ); c.params[ 1 ] = strtod( t, NULL );
      t = strtok_r( NULL, " \n", &save ); c.flags = atoi( t );
      t = strtok_r( NULL, " \n", &save ); c.usevar = atoi( t );
      t = strtok_r( NULL, " \n", &save ); c.tol = strtod( t, NULL );
      t = strtok_r( NULL, " \n", &save ); c.maxpix = atoi( t );
      t = strtok_r( NULL, " \n", &save ); strcpy( c.badval, t );
      t = strtok_r( NULL, " \n", &save ); c.wlim = strtod( t, NULL );
      t = strtok_r( NULL, " \n", &save ); c.seed = strtoull( t, NULL, 10 );
      t = strtok_r( NULL, " \n", &save ); c.badpm = atoi( t );
      t = strtok_r( NULL, " \n", &save ); c.badvarpm = atoi( t );
      t = strtok_r( NULL, " \n", &save ); c.nanpm = atoi( t );
      if( only >= 0 && c.id != only ) continue;
      switch( c.type ) {
         case 'D': run_D( &c ); break;
         case 'F': run_F( &c ); break;
         case 'L': run_L( &c ); break;
         case 'I': run_I( &c ); break;
         case 'S': run_S( &c ); break;
         case 'B': run_B( &c ); break;
      }
      fflush( stdout );
   }
   return 0;
}
