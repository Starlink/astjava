/* chebymap_probe -- ChebyMap behaviour of the pinned C library that no
 * fixture or oracle holds.
 *
 * Whether a ChebyMap is a PolyMap (astIsAPolyMap) and its dump; the values
 * it gives inside, on the edge of and outside its bounding box, and for
 * bad and NaN inputs, in both directions; a ChebyMap with no inverse
 * coefficients, with IterInverse unset, set and cleared (C's ChebyMap
 * never uses an iterative inverse); astChebyDomain of each direction, of
 * an inverted ChebyMap, of one with no inverse coefficients (found by
 * astMapBox), of one with neither and of one whose box has no width
 * that C can represent; astSimplify of a ChebyMap next to a PolyMap, a
 * WinMap and its own inverse, in series and in parallel; its comparisons;
 * the constructor's and loader's errors; astPolyTran with the ChebyMap's
 * own box; and the checks of testchebymap.c, with every value printed.
 *
 * Each case starts with a line "== <name>"; error reports, which the error
 * module writes to standard error, are merged in order (stdout unbuffered).
 * The probe is built from the repository root against two builds of the C
 * library at 8f08a9bd on macOS AArch64 (Apple clang 21), made with
 *   cmake -S reference/starlink-ast -B <build> -DCMAKE_BUILD_TYPE=Release
 *         -DBUILD_TESTING=OFF [-DCMAKE_C_FLAGS=-ffp-contract=off]
 * The first, with the compiler's default flags, contracts a*b+c into a
 * fused multiply-add (chebymap.c's normalisation and recurrence among
 * others); the second does not.  Each is linked with its static libraries:
 *   cc -std=c11 -I<build> -o chebymap_probe
 *      src/test/resources/probes/chebymap_probe.c <build>/libast.a
 *      <build>/libast_pal.a <build>/libast_err.a <build>/libast_grf3d.a
 *      <build>/libast_grf_2.0.a <build>/libast_grf_3.2.a
 *      <build>/libast_grf_5.6.a <build>/libast_cminpack.a -lyaml -lm
 * and run as ./chebymap_probe > chebymap_probe.txt 2>&1; the output, with
 * trailing white space removed from every line, is stored as the "output"
 * string of chebymap_probe.json (default flags) and of
 * chebymap_probe_nocontract.json (-ffp-contract=off), since the dumps hold
 * C's item names, which the spelling check rejects.  The two differ only
 * in the lines deferred/oracle-rows.txt lists for this probe.  The library
 * built with CMake's default (unoptimised) flags gives the second output. */
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "ast.h"

#define BAD AST__BAD

static void head( const char *name ) {
   printf( "== %s\n", name );
}

/* Reports a failed call, then clears the status. */
static int failed( void ) {
   if( !astOK ) {
      printf( "status %d\n", astStatus );
      astClearStatus;
      return 1;
   }
   return 0;
}

static void show( AstObject *obj ) {
   astShow( obj );
   failed();
}

/* Transforms npt points of nin coordinates, given coordinate by coordinate
   in "in", and prints one line per point. */
static void tran( AstMapping *m, int npt, int nin, const double *in, int forward ) {
   double out[ 4 * 32 ];
   int nout = astGetI( m, forward ? "Nout" : "Nin" );
   astTranN( m, npt, nin, npt, in, forward, nout, npt, out );
   if( failed() ) return;
   for( int i = 0; i < npt; i++ ) {
      printf( "%s", forward ? "fwd" : "inv" );
      for( int j = 0; j < nin; j++ ) printf( " %.17g", in[ j*npt + i ] );
      printf( " ->" );
      for( int j = 0; j < nout; j++ ) printf( " %.17g", out[ j*npt + i ] );
      printf( "\n" );
   }
}

/* The class of the simplified Mapping, whether it is the Mapping itself,
   and its dump. */
static void simp( AstMapping *m ) {
   AstMapping *s = astSimplify( m );
   if( failed() ) return;
   printf( "-- simplified %s same %d\n", astGetC( s, "Class" ), astSame( s, m ) );
   show( (AstObject *) s );
}

/* astChebyDomain in one direction. */
static void domain( AstChebyMap *cm, int forward ) {
   double lbnd[ 4 ], ubnd[ 4 ];
   int naxes = astGetI( cm, forward ? "Nin" : "Nout" );
   astChebyDomain( cm, forward, lbnd, ubnd );
   if( failed() ) return;
   printf( "domain %d", forward );
   for( int i = 0; i < naxes; i++ ) printf( " %.17g", lbnd[ i ] );
   printf( " :" );
   for( int i = 0; i < naxes; i++ ) printf( " %.17g", ubnd[ i ] );
   printf( "\n" );
}

/* astPolyCoeffs in one direction, one line per coefficient. */
static void coeffs( AstPolyMap *pm, int forward ) {
   double cofs[ 400 ];
   int nco;
   int naxes = astGetI( pm, forward ? "Nin" : "Nout" );
   astPolyCoeffs( pm, forward, 400, cofs, &nco );
   if( failed() ) return;
   printf( "coeffs %d n %d\n", forward, nco );
   for( int i = 0; i < nco; i++ ) {
      printf( "cof" );
      for( int j = 0; j < 2 + naxes; j++ ) printf( " %.17g", cofs[ i*( 2 + naxes ) + j ] );
      printf( "\n" );
   }
}

/* The iterative inverse attributes and the definedness of each direction. */
static void iter( AstMapping *m ) {
   printf( "IterInverse %d set %d TranForward %d TranInverse %d\n",
           astGetI( m, "IterInverse" ), astTest( m, "IterInverse" ),
           astGetI( m, "TranForward" ), astGetI( m, "TranInverse" ) );
   failed();
}

static void equal( const char *label, AstObject *a, AstObject *b ) {
   printf( "equal %s %d\n", label, astEqual( a, b ) );
   failed();
}

/* testchebymap.c's coefficient sets. */
/* f(x) = 1.5*T0(x') - 1.0*T2(x') + 2.0*T3(x') + 1.3*T4(x') */
static double coeffs_1[] = { 1.5, 1, 0, -1.0, 1, 2, 2.0, 1, 3, 1.3, 1, 4 };
/* f(x) = 1.0*T0(x') - 2.0*T1(x') */
static double coeffs_2[] = { 1.0, 1, 0, -2.0, 1, 1 };
/* fx(x,y) = 1.0*T0(x')T0(y') - 2.0*T1(x')T2(y') + T1(y')
   fy(x,y) = 1.5*T0(x')T0(y') - 2.5*T1(x')T2(y') */
static double coeffs_3[] = { 1.0, 1, 0, 0, -2.0, 1, 1, 2, 1.0, 1, 0, 1, 1.5, 2, 0, 0, -2.5, 2, 1, 2 };
/* fx(x,y) = T1(x') + T1(y'), fy(x,y) = T1(x') - T1(y') */
static double coeffs_4[] = { 1.0, 1, 1, 0, 1.0, 1, 0, 1, 1.0, 2, 1, 0, -1.0, 2, 0, 1 };

/* The checks of testchebymap.c, in its order, each value printed. */
static void testchebymap_cases( void ) {
   double lbnd[ 2 ] = { -1.0, -1.0 }, ubnd[ 2 ] = { 1.0, 1.0 };
   double xin[ 5 ] = { -1.0, -0.5, 0.0, 0.5, 1.0 };
   AstChebyMap *cm, *cm2, *cm3;

   for( int n = 1; n <= 4; n++ ) {
      char name[ 32 ];
      snprintf( name, sizeof name, "t_eval_%d", n );
      head( name );
      cm = astChebyMap( 1, 1, n, coeffs_1, 0, NULL, lbnd, ubnd, lbnd, ubnd, " " );
      tran( (AstMapping *) cm, 5, 1, xin, 1 );
      if( n == 4 ) iter( (AstMapping *) cm );
   }

   head( "t_polytran_1d" );
   cm = astChebyMap( 1, 1, 2, coeffs_2, 0, NULL, lbnd, ubnd, lbnd, ubnd, " " );
   cm2 = (AstChebyMap *) astPolyTran( cm, 0, 0.01, 0.01, 5, lbnd, ubnd );
   if( !failed() && cm2 ) {
      double xout[ 5 ];
      printf( "-- class %s\n", astGetC( cm2, "Class" ) );
      tran( (AstMapping *) cm2, 5, 1, xin, 1 );
      astTran1( cm2, 5, xin, 1, xout );
      tran( (AstMapping *) cm2, 5, 1, xout, 0 );
      domain( cm2, 0 );
      domain( cm2, 1 );
      coeffs( (AstPolyMap *) cm2, 0 );
      iter( (AstMapping *) cm2 );
      show( (AstObject *) cm2 );
   }

   head( "t_polytran_wide" );
   lbnd[ 0 ] = -100.0;
   ubnd[ 0 ] = 100.0;
   cm = astChebyMap( 1, 1, 4, coeffs_1, 0, NULL, lbnd, ubnd, lbnd, ubnd, " " );
   {
      double fit_lbnd = -5.0, fit_ubnd = 50.0;
      double x[ 5 ] = { 0.0, 10.0, 20.0, 30.0, 40.0 }, xout[ 5 ];
      cm2 = (AstChebyMap *) astPolyTran( cm, 0, 0.01, 0.01, 10, &fit_lbnd, &fit_ubnd );
      if( !failed() && cm2 ) {
         tran( (AstMapping *) cm2, 5, 1, x, 1 );
         astTran1( cm2, 5, x, 1, xout );
         tran( (AstMapping *) cm2, 5, 1, xout, 0 );
         domain( cm2, 0 );
         coeffs( (AstPolyMap *) cm2, 0 );
         cm3 = astCopy( cm2 );
         equal( "copy", (AstObject *) cm2, (AstObject *) cm3 );
         {
            char *text = astToString( cm2 );
            AstObject *back = astFromString( text );
            if( !failed() ) equal( "read", back, (AstObject *) cm2 );
            text = astFree( text );
         }
         show( (AstObject *) cm2 );
      }
   }

   head( "t_2d_unit" );
   lbnd[ 0 ] = -1.0;
   ubnd[ 0 ] = 1.0;
   cm = astChebyMap( 2, 2, 4, coeffs_4, 0, NULL, lbnd, ubnd, lbnd, ubnd, " " );
   cm2 = astCopy( cm );
   astInvert( cm2 );
   simp( (AstMapping *) astCmpMap( cm, cm2, 1, " " ) );
   {
      double in[ 2 ][ 4 ] = { { 0.5, 0.0, -0.5, 0.0 }, { 0.0, 0.5, 0.0, -0.5 } };
      double out[ 2 ][ 4 ];
      tran( (AstMapping *) cm, 4, 2, &in[ 0 ][ 0 ], 1 );
      astTran2( cm, 4, in[ 0 ], in[ 1 ], 1, out[ 0 ], out[ 1 ] );
      cm2 = (AstChebyMap *) astPolyTran( cm, 0, 0.01, 0.01, 10, lbnd, ubnd );
      if( !failed() && cm2 ) {
         tran( (AstMapping *) cm2, 4, 2, &out[ 0 ][ 0 ], 0 );
         coeffs( (AstPolyMap *) cm2, 0 );
         domain( cm2, 0 );
      }
   }

   head( "t_2d_nonunit" );
   lbnd[ 0 ] = 0.0;
   lbnd[ 1 ] = 0.0;
   ubnd[ 0 ] = 10.0;
   ubnd[ 1 ] = 10.0;
   cm = astChebyMap( 2, 2, 5, coeffs_3, 0, NULL, lbnd, ubnd, lbnd, ubnd, " " );
   {
      double in[ 2 ][ 4 ] = { { 0.0, 2.0, 6.0, 10.0 }, { 2.0, 5.0, 8.0, 0.0 } };
      double fit[ 2 ][ 4 ] = { { 4.0, 4.5, 5.0, 5.5 }, { 6.0, 5.5, 5.0, 4.5 } };
      double out[ 2 ][ 4 ];
      double tlbnd[ 2 ] = { 4.0, 4.0 }, tubnd[ 2 ] = { 6.0, 6.0 };
      tran( (AstMapping *) cm, 4, 2, &in[ 0 ][ 0 ], 1 );
      cm2 = (AstChebyMap *) astPolyTran( cm, 0, 0.01, 0.01, 10, tlbnd, tubnd );
      if( !failed() && cm2 ) {
         tran( (AstMapping *) cm2, 4, 2, &fit[ 0 ][ 0 ], 1 );
         astTran2( cm2, 4, fit[ 0 ], fit[ 1 ], 1, out[ 0 ], out[ 1 ] );
         tran( (AstMapping *) cm2, 4, 2, &out[ 0 ][ 0 ], 0 );
         coeffs( (AstPolyMap *) cm2, 1 );
         coeffs( (AstPolyMap *) cm2, 0 );
         domain( cm, 1 );
         domain( cm, 0 );
         domain( cm2, 1 );
         domain( cm2, 0 );
      }
   }

   head( "t_inverted_domain" );
   {
      double fc[] = { 1.0, 1, 1, 0, 1.0, 2, 0, 1, 0.25, 2, 1, 1 };
      double flb[] = { 0.0, -1.0 }, fub[] = { 1.0, 2.0 };
      AstChebyMap *fcm = astChebyMap( 2, 2, 3, fc, 0, NULL, flb, fub, NULL, NULL, " " );
      domain( fcm, 1 );
      domain( fcm, 0 );
      astInvert( fcm );
      domain( fcm, 1 );
      domain( fcm, 0 );
   }

   head( "t_rate" );
   {
      double rate_coeffs[] = { 3.0, 1, 1 };
      double rlbnd = -1.0, rubnd = 1.0;
      double at[ 3 ] = { 0.5, 0.0, 1.0 };
      AstChebyMap *rcm = astChebyMap( 1, 1, 1, rate_coeffs, 0, NULL, &rlbnd, &rubnd, &rlbnd, &rubnd, " " );
      for( int i = 0; i < 3; i++ ) {
         printf( "rate %.17g -> %.17g\n", at[ i ], astRate( rcm, at + i, 1, 1 ) );
         failed();
      }
   }

   head( "t_linear_1d" );
   {
      double lin_coeffs[] = { 2.0, 1, 1 };
      double lin_lbnd = 0.0, lin_ubnd = 10.0;
      double lx[ 3 ] = { 0.0, 1.0, 10.0 }, lref[ 3 ];
      AstChebyMap *lcm = astChebyMap( 1, 1, 1, lin_coeffs, 0, NULL, &lin_lbnd, &lin_ubnd, NULL, NULL, " " );
      AstMapping *lsm = astSimplify( lcm );
      simp( (AstMapping *) lcm );
      tran( (AstMapping *) lcm, 3, 1, lx, 1 );
      tran( lsm, 3, 1, lx, 1 );
      astTran1( lcm, 3, lx, 1, lref );
      tran( lsm, 3, 1, lref, 0 );
   }

   head( "t_linear_2d" );
   {
      double lin2_coeffs[] = { 3.0, 1, 1, 0, 0.5, 1, 0, 0, -1.0, 2, 0, 1, 2.0, 2, 0, 0 };
      double lin2_lbnd[ 2 ] = { 0.0, -5.0 }, lin2_ubnd[ 2 ] = { 10.0, 5.0 };
      double l2[ 2 ][ 4 ] = { { 0.0, 10.0, 3.0, 7.5 }, { -5.0, 5.0, 1.0, -2.0 } };
      double ref[ 2 ][ 4 ];
      AstChebyMap *lcm2 = astChebyMap( 2, 2, 4, lin2_coeffs, 0, NULL, lin2_lbnd, lin2_ubnd, NULL, NULL, " " );
      AstMapping *lsm2 = astSimplify( lcm2 );
      simp( (AstMapping *) lcm2 );
      tran( (AstMapping *) lcm2, 4, 2, &l2[ 0 ][ 0 ], 1 );
      tran( lsm2, 4, 2, &l2[ 0 ][ 0 ], 1 );
      astTran2( lcm2, 4, l2[ 0 ], l2[ 1 ], 1, ref[ 0 ], ref[ 1 ] );
      tran( lsm2, 4, 2, &ref[ 0 ][ 0 ], 0 );
   }
}

/* A 2-D ChebyMap with both transformations: forward over [0,10]x[-2,2],
   inverse over [-1,3]x[0,8]. */
static AstChebyMap *both_ways( void ) {
   double fc[] = { 1.0, 1, 1, 0, 0.5, 1, 2, 1, -0.25, 2, 0, 3, 2.0, 2, 0, 0 };
   double ic[] = { 3.0, 1, 1, 0, 1.5, 1, 0, 0, 0.75, 2, 2, 1 };
   double flb[] = { 0.0, -2.0 }, fub[] = { 10.0, 2.0 };
   double ilb[] = { -1.0, 0.0 }, iub[] = { 3.0, 8.0 };
   return astChebyMap( 2, 2, 4, fc, 3, ic, flb, fub, ilb, iub, " " );
}

/* A 1-D quadratic ChebyMap with no inverse coefficients: 1 + T1 + 0.5 T2
   over [0,10]. */
static AstChebyMap *quadratic( void ) {
   double fc[] = { 1.0, 1, 0, 1.0, 1, 1, 0.5, 1, 2 };
   double lb = 0.0, ub = 10.0;
   return astChebyMap( 1, 1, 3, fc, 0, NULL, &lb, &ub, NULL, NULL, " " );
}

static void focus_cases( void ) {
   AstChebyMap *cm;

   head( "isa" );
   cm = quadratic();
   printf( "IsAPolyMap %d IsAChebyMap %d IsAMapping %d Class %s\n", astIsAPolyMap( cm ),
           astIsAChebyMap( cm ), astIsAMapping( cm ), astGetC( cm, "Class" ) );
   {
      double pc[] = { 1.0, 1, 1 };
      AstPolyMap *pm = astPolyMap( 1, 1, 1, pc, 0, NULL, " " );
      printf( "PolyMap IsAChebyMap %d\n", astIsAChebyMap( pm ) );
   }
   show( (AstObject *) cm );

   /* Review Focus 3: points inside, on the edge of and outside the box, and
      bad and NaN values, in both directions. */
   head( "outside_box" );
   cm = both_ways();
   {
      double qnan = nan( "" );
      double in[ 2 ][ 12 ] = {
         { 5.0, 0.0, 10.0, nextafter( 0.0, -1.0 ), nextafter( 10.0, 20.0 ), -1.0, 11.0, 5.0, 5.0, BAD, qnan, 1.0e300 },
         { 0.5, -2.0, 2.0, 0.0, 0.0, 0.0, 0.0, 2.5, BAD, 1.0, 1.0, 0.0 } };
      double inv[ 2 ][ 10 ] = {
         { 1.0, -1.0, 3.0, -1.5, 3.5, 1.0, 1.0, BAD, qnan, nextafter( 3.0, 4.0 ) },
         { 4.0, 0.0, 8.0, 4.0, 4.0, -0.5, BAD, 4.0, 4.0, 4.0 } };
      tran( (AstMapping *) cm, 12, 2, &in[ 0 ][ 0 ], 1 );
      tran( (AstMapping *) cm, 10, 2, &inv[ 0 ][ 0 ], 0 );
      astInvert( cm );
      tran( (AstMapping *) cm, 10, 2, &inv[ 0 ][ 0 ], 1 );
      tran( (AstMapping *) cm, 12, 2, &in[ 0 ][ 0 ], 0 );
   }

   /* Review Focus 3: no inverse coefficients; IterInverse unset, set and
      cleared. */
   head( "no_inverse" );
   cm = quadratic();
   {
      double y[ 2 ] = { 1.0, 2.0 };
      iter( (AstMapping *) cm );
      tran( (AstMapping *) cm, 2, 1, y, 0 );
      astSetI( cm, "IterInverse", 1 );
      failed();
      iter( (AstMapping *) cm );
      printf( "-- attribute %s\n", astGetC( cm, "IterInverse" ) );
      tran( (AstMapping *) cm, 2, 1, y, 0 );
      show( (AstObject *) cm );
      astSetI( cm, "IterInverse", 0 );
      iter( (AstMapping *) cm );
      show( (AstObject *) cm );
      astClear( cm, "IterInverse" );
      iter( (AstMapping *) cm );
      astSetI( cm, "NiterInverse", 7 );
      astSetD( cm, "TolInverse", 1.0e-9 );
      show( (AstObject *) cm );
   }

   head( "no_inverse_polymap" );
   {
      double fc[] = { 1.0, 1, 0, 1.0, 1, 1, 0.5, 1, 2 };
      double y[ 2 ] = { 1.0, 2.0 };
      AstPolyMap *pm = astPolyMap( 1, 1, 3, fc, 0, NULL, " " );
      iter( (AstMapping *) pm );
      tran( (AstMapping *) pm, 2, 1, y, 0 );
   }

   head( "iterinverse_unequal" );
   {
      double fc[] = { 1.0, 1, 1, 0, 1.0, 1, 0, 1 };
      double lb[] = { 0.0, 0.0 }, ub[] = { 1.0, 1.0 };
      AstChebyMap *c21 = astChebyMap( 2, 1, 2, fc, 0, NULL, lb, ub, NULL, NULL, " " );
      iter( (AstMapping *) c21 );
      astSetI( c21, "IterInverse", 1 );
      failed();
      iter( (AstMapping *) c21 );
   }

   /* astChebyDomain. */
   head( "domain_both" );
   cm = both_ways();
   domain( cm, 1 );
   domain( cm, 0 );
   astInvert( cm );
   domain( cm, 1 );
   domain( cm, 0 );

   head( "domain_no_inverse" );
   cm = quadratic();
   domain( cm, 1 );
   domain( cm, 0 );
   astInvert( cm );
   domain( cm, 1 );
   domain( cm, 0 );

   head( "domain_no_forward" );
   {
      double ic[] = { 2.0, 1, 1, 1.0, 1, 0 };
      double lb = -4.0, ub = 4.0;
      cm = astChebyMap( 1, 1, 0, NULL, 2, ic, NULL, NULL, &lb, &ub, " " );
      iter( (AstMapping *) cm );
      domain( cm, 1 );
      domain( cm, 0 );
      show( (AstObject *) cm );
   }

   head( "domain_neither" );
   {
      double lb[] = { 0.0, 0.0 }, ub[] = { 1.0, 1.0 };
      cm = astChebyMap( 2, 2, 0, NULL, 0, NULL, lb, ub, lb, ub, " " );
      iter( (AstMapping *) cm );
      domain( cm, 1 );
      domain( cm, 0 );
      show( (AstObject *) cm );
   }

   head( "domain_bad_coefficient" );
   {
      double fc[] = { BAD, 1, 1 };
      double lb = 0.0, ub = 1.0, x[ 2 ] = { 0.0, 0.5 };
      cm = astChebyMap( 1, 1, 1, fc, 0, NULL, &lb, &ub, NULL, NULL, " " );
      tran( (AstMapping *) cm, 2, 1, x, 1 );
      domain( cm, 1 );
      domain( cm, 0 );
   }

   head( "domain_infinite_width" );
   {
      double fc[] = { 1.0, 1, 0, 2.0, 1, 1 };
      double lb = -1.0e308, ub = 1.0e308, x[ 3 ] = { -1.0e308, 0.0, 5.0 };
      cm = astChebyMap( 1, 1, 2, fc, 0, NULL, &lb, &ub, NULL, NULL, " " );
      tran( (AstMapping *) cm, 3, 1, x, 1 );
      domain( cm, 1 );
      show( (AstObject *) cm );
   }

   /* Review Focus 3: simplification next to a PolyMap, a WinMap and its own
      inverse. */
   head( "simp_alone" );
   simp( (AstMapping *) quadratic() );

   head( "simp_poly_win" );
   {
      double pc[] = { 1.0, 1, 1, 0.1, 1, 3 };
      double ina = 0.0, inb = 1.0, outa = 2.0, outb = 4.0;
      AstPolyMap *pm = astPolyMap( 1, 1, 2, pc, 0, NULL, " " );
      AstWinMap *wm = astWinMap( 1, &ina, &inb, &outa, &outb, " " );
      AstMapping *m = (AstMapping *) astCmpMap( astCmpMap( wm, quadratic(), 1, " " ), pm, 1, " " );
      double x[ 3 ] = { 0.0, 0.5, 1.0 };
      simp( m );
      tran( m, 3, 1, x, 1 );
   }

   head( "simp_linear_win" );
   {
      double fc[] = { 4.0, 1, 1, 1.0, 1, 0 };
      double lb = 2.0, ub = 6.0;
      double ina = 0.0, inb = 1.0, outa = 2.0, outb = 6.0;
      AstChebyMap *lin = astChebyMap( 1, 1, 2, fc, 0, NULL, &lb, &ub, NULL, NULL, " " );
      AstWinMap *wm = astWinMap( 1, &ina, &inb, &outa, &outb, " " );
      AstMapping *m = (AstMapping *) astCmpMap( wm, lin, 1, " " );
      double x[ 4 ] = { 0.0, 0.25, 1.0, 2.0 };
      simp( m );
      tran( m, 4, 1, x, 1 );
   }

   head( "simp_cancel" );
   {
      AstChebyMap *a = both_ways();
      AstChebyMap *b = both_ways();
      astInvert( b );
      simp( (AstMapping *) astCmpMap( a, b, 1, " " ) );
      simp( (AstMapping *) astCmpMap( b, a, 1, " " ) );
      simp( (AstMapping *) astCmpMap( a, b, 0, " " ) );
   }

   head( "simp_no_cancel_bounds" );
   {
      double fc[] = { 1.0, 1, 0, 1.0, 1, 1, 0.5, 1, 2 };
      double lb = 0.0, ub = 20.0;
      AstChebyMap *a = quadratic();
      AstChebyMap *b = astChebyMap( 1, 1, 3, fc, 0, NULL, &lb, &ub, NULL, NULL, " " );
      astInvert( b );
      simp( (AstMapping *) astCmpMap( a, b, 1, " " ) );
      astInvert( b );
      b = quadratic();
      astInvert( b );
      simp( (AstMapping *) astCmpMap( a, b, 1, " " ) );
   }

   /* A ChebyMap and an inverted PolyMap with the same coefficients. */
   head( "simp_cheby_poly_same_coeffs" );
   {
      double fc[] = { 1.0, 1, 0, 1.0, 1, 1, 0.5, 1, 2 };
      double x[ 3 ] = { 0.0, 5.0, 10.0 };
      AstMapping *m;
      AstPolyMap *pm = astPolyMap( 1, 1, 3, fc, 0, NULL, " " );
      astInvert( pm );
      m = (AstMapping *) astCmpMap( quadratic(), pm, 1, " " );
      equal( "cheby_poly", (AstObject *) quadratic(), (AstObject *) astPolyMap( 1, 1, 3, fc, 0, NULL, " " ) );
      equal( "poly_cheby", (AstObject *) astPolyMap( 1, 1, 3, fc, 0, NULL, " " ), (AstObject *) quadratic() );
      tran( m, 3, 1, x, 1 );
      simp( m );
      cm = quadratic();
      astInvert( cm );
      m = (AstMapping *) astCmpMap( astPolyMap( 1, 1, 3, fc, 0, NULL, " " ), cm, 1, " " );
      simp( m );
   }

   head( "simp_consolidate" );
   {
      double fc[] = { 1.0, 1, 0, 2.0, 1, 2, 0.5, 1, 0, 0.0, 1, 1, -1.0, 1, 2, 3.0, 1, 3 };
      double ic[] = { 1.0, 1, 1, 2.0, 1, 1 };
      double lb = -3.0, ub = 5.0, ilb = 0.0, iub = 4.0;
      double x[ 3 ] = { -3.0, 1.0, 5.0 };
      AstChebyMap *c = astChebyMap( 1, 1, 6, fc, 2, ic, &lb, &ub, &ilb, &iub, " " );
      tran( (AstMapping *) c, 3, 1, x, 1 );
      simp( (AstMapping *) c );
      astInvert( c );
      simp( (AstMapping *) c );
   }

   head( "simp_parallel_win" );
   {
      double ina = 0.0, inb = 1.0, outa = 2.0, outb = 4.0;
      AstWinMap *wm = astWinMap( 1, &ina, &inb, &outa, &outb, " " );
      simp( (AstMapping *) astCmpMap( quadratic(), wm, 0, " " ) );
   }

   /* Comparisons. */
   head( "equal" );
   {
      double fc[] = { 1.0, 1, 0, 1.0, 1, 1, 0.5, 1, 2 };
      double lb = 0.0, ub = 20.0;
      AstChebyMap *a = both_ways(), *b = both_ways();
      AstChebyMap *c;
      double ic[] = { 3.0, 1, 1, 0, 1.5, 1, 0, 0, 0.75, 2, 2, 1 };
      double fcb[] = { 1.0, 1, 1, 0, 0.5, 1, 2, 1, -0.25, 2, 0, 3, 2.0, 2, 0, 0 };
      double flb[] = { 0.0, -2.0 }, fub[] = { 10.0, 2.0 };
      double ilb[] = { -1.0, 0.0 }, iub[] = { 3.0, 9.0 };
      equal( "same", (AstObject *) a, (AstObject *) b );
      c = astChebyMap( 2, 2, 4, fcb, 3, ic, flb, fub, ilb, iub, " " );
      equal( "inverse_bounds", (AstObject *) a, (AstObject *) c );
      fub[ 0 ] = 11.0;
      iub[ 1 ] = 8.0;
      c = astChebyMap( 2, 2, 4, fcb, 3, ic, flb, fub, ilb, iub, " " );
      equal( "forward_bounds", (AstObject *) a, (AstObject *) c );
      astInvert( b );
      equal( "inverted", (AstObject *) a, (AstObject *) b );
      astInvert( a );
      equal( "both_inverted", (AstObject *) a, (AstObject *) b );
      c = astChebyMap( 1, 1, 3, fc, 0, NULL, &lb, &ub, NULL, NULL, " " );
      equal( "bounds_1d", (AstObject *) quadratic(), (AstObject *) c );
      equal( "no_inverse_vs_inverse", (AstObject *) quadratic(),
             (AstObject *) astChebyMap( 1, 1, 3, fc, 1, fc, &lb, &ub, &lb, &ub, " " ) );
   }

   /* The comparisons of test_equal.rs. */
   head( "equal_rust" );
   {
      double fc[] = { 1.0, 1, 1 };
      double l1 = -1.0, u1 = 1.0, l2 = -2.0, u2 = 2.0;
      AstChebyMap *a = astChebyMap( 1, 1, 1, fc, 0, NULL, &l1, &u1, NULL, NULL, " " );
      AstChebyMap *b = astChebyMap( 1, 1, 1, fc, 0, NULL, &l1, &u1, NULL, NULL, " " );
      AstChebyMap *c = astChebyMap( 1, 1, 1, fc, 0, NULL, &l2, &u2, NULL, NULL, " " );
      equal( "chebymap_same", (AstObject *) a, (AstObject *) b );
      equal( "chebymap_different_bounds", (AstObject *) a, (AstObject *) c );
   }

   /* The rates of test_numeric_rate.rs's cubic. */
   head( "rate_cubic" );
   {
      double fc[] = { 0.75, 1, 1, 0.25, 1, 3 };
      double lb = -1.0, ub = 1.0;
      double at[ 2 ] = { 0.5, 0.0 };
      cm = astChebyMap( 1, 1, 2, fc, 0, NULL, &lb, &ub, NULL, NULL, " " );
      for( int i = 0; i < 2; i++ ) {
         printf( "rate %.17g -> %.17g\n", at[ i ], astRate( cm, at + i, 1, 1 ) );
         failed();
      }
   }

   /* The constructor's errors. */
   head( "ctor_zero_width_forward" );
   {
      double fc[] = { 1.0, 1, 1, 0 };
      double lb[] = { 0.0, 3.0 }, ub[] = { 1.0, 3.0 };
      cm = astChebyMap( 2, 1, 1, fc, 0, NULL, lb, ub, NULL, NULL, " " );
      failed();
   }
   head( "ctor_zero_width_inverse" );
   {
      double fc[] = { 1.0, 1, 1 };
      double ic[] = { 1.0, 1, 1, 0 };
      double lb = 0.0, ub = 1.0, ilb[] = { 0.0, 2.0 }, iub[] = { 1.0, 2.0 };
      cm = astChebyMap( 1, 2, 1, fc, 1, ic, &lb, &ub, ilb, iub, " " );
      failed();
   }
   head( "ctor_zero_width_unused" );
   {
      double fc[] = { 1.0, 1, 1 };
      double lb = 0.0, ub = 1.0, ilb = 2.0, iub = 2.0;
      cm = astChebyMap( 1, 1, 1, fc, 0, NULL, &lb, &ub, &ilb, &iub, " " );
      if( !failed() ) show( (AstObject *) cm );
   }
   head( "ctor_reversed" );
   {
      double fc[] = { 1.0, 1, 1 };
      double lb = 10.0, ub = 0.0, x[ 4 ] = { 0.0, 2.5, 10.0, -1.0 };
      cm = astChebyMap( 1, 1, 1, fc, 0, NULL, &lb, &ub, NULL, NULL, " " );
      tran( (AstMapping *) cm, 4, 1, x, 1 );
      domain( cm, 1 );
      show( (AstObject *) cm );
   }
   head( "ctor_bad_output" );
   {
      double fc[] = { 1.0, 2, 1 };
      double lb = 0.0, ub = 1.0;
      cm = astChebyMap( 1, 1, 1, fc, 0, NULL, &lb, &ub, NULL, NULL, " " );
      failed();
   }
   head( "ctor_bad_power" );
   {
      double fc[] = { 1.0, 1, 1 };
      double ic[] = { 1.0, 1, -1 };
      double lb = 0.0, ub = 1.0;
      cm = astChebyMap( 1, 1, 1, fc, 1, ic, &lb, &ub, &lb, &ub, " " );
      failed();
   }
   head( "ctor_no_axes" );
   {
      cm = astChebyMap( 0, 1, 0, NULL, 0, NULL, NULL, NULL, NULL, NULL, " " );
      if( !failed() ) show( (AstObject *) cm );
   }

   /* The loader. */
   head( "load_standard_polynomial" );
   {
      AstObject *o = astFromString( " Begin ChebyMap\n    Nin = 1\n IsA Mapping\n"
                                    "    MPF1 = 2\n    NCF1 = 2\n    CF1 = 1\n    CF2 = 3\n"
                                    "    PF2 = 2\n IsA PolyMap\n End ChebyMap\n" );
      double x[ 3 ] = { -2.0, 0.5, 4.0 };
      if( !failed() ) {
         tran( (AstMapping *) o, 3, 1, x, 1 );
         domain( (AstChebyMap *) o, 1 );
         show( o );
      }
   }
   head( "load_insufficient" );
   {
      astFromString( " Begin ChebyMap\n    Nin = 1\n IsA Mapping\n"
                     "    MPF1 = 1\n    NCF1 = 1\n    CF1 = 1\n    PF1 = 1\n"
                     " IsA PolyMap\n    FSCL1 = 2\n End ChebyMap\n" );
      failed();
   }
   head( "load_insufficient_inverse" );
   {
      astFromString( " Begin ChebyMap\n    Nin = 2\n IsA Mapping\n"
                     "    MPI1 = 1\n    MPI2 = 0\n    NCI1 = 1\n    NCI2 = 0\n    CI1 = 1\n    PI1 = 1\n"
                     " IsA PolyMap\n    ISCL1 = 2\n    ISCL2 = 2\n    IOFF1 = 0\n End ChebyMap\n" );
      failed();
   }
   head( "load_unused_scales" );
   {
      AstObject *o = astFromString( " Begin ChebyMap\n    Nin = 1\n IsA Mapping\n"
                                    "    MPF1 = 1\n    NCF1 = 1\n    CF1 = 1\n    PF1 = 1\n"
                                    " IsA PolyMap\n    FSCL1 = 0.5\n    FOFF1 = -1\n"
                                    "    ISCL1 = 2\n    IOFF1 = 0\n End ChebyMap\n" );
      if( !failed() ) show( o );
   }

   /* astPolyTran with the ChebyMap's own box, and without one. */
   head( "polytran_own_box" );
   {
      double x[ 3 ] = { 0.0, 4.0, 10.0 };
      double y[ 3 ];
      double fc[] = { 1.0, 1, 0, 2.0, 1, 1, 0.1, 1, 2 };
      double lb = 0.0, ub = 10.0;
      AstChebyMap *fit;
      cm = astChebyMap( 1, 1, 3, fc, 0, NULL, &lb, &ub, NULL, NULL, " " );
      fit = (AstChebyMap *) astPolyTran( cm, 0, 1.0e-3, 1.0e-2, 8, NULL, NULL );
      if( !failed() && !fit ) printf( "-- no fit\n" );
      if( fit ) {
         printf( "-- class %s\n", astGetC( fit, "Class" ) );
         tran( (AstMapping *) fit, 3, 1, x, 1 );
         astTran1( fit, 3, x, 1, y );
         tran( (AstMapping *) fit, 3, 1, y, 0 );
         domain( fit, 0 );
         coeffs( (AstPolyMap *) fit, 0 );
      }
   }
   head( "polytran_forward_own_box" );
   {
      double fc[] = { 2.0, 1, 1, 0.5, 1, 0 };
      double ic[] = { 0.5, 1, 1, 0.1, 1, 2 };
      double lb = 0.0, ub = 4.0, ilb = -1.0, iub = 3.0;
      double y[ 3 ] = { -1.0, 1.0, 3.0 };
      AstChebyMap *fit;
      cm = astChebyMap( 1, 1, 2, fc, 2, ic, &lb, &ub, &ilb, &iub, " " );
      fit = (AstChebyMap *) astPolyTran( cm, 1, 1.0e-3, 1.0e-2, 8, NULL, NULL );
      if( !failed() && !fit ) printf( "-- no fit\n" );
      if( fit ) {
         tran( (AstMapping *) fit, 3, 1, y, 0 );
         domain( fit, 1 );
         domain( fit, 0 );
      }
   }
   head( "polytran_no_box" );
   {
      cm = quadratic();
      astPolyTran( cm, 1, 1.0e-6, 1.0e-4, 6, NULL, NULL );
      failed();
      astInvert( cm );
      astPolyTran( cm, 0, 1.0e-6, 1.0e-4, 6, NULL, NULL );
      failed();
   }

   /* astChebyDomain of ChebyMaps with different numbers of inputs and
      outputs. */
   head( "domain_unequal" );
   {
      double fc[] = { 1.0, 1, 1, 2.0, 2, 1 };
      double ic[] = { 1.0, 1, 1, 0 };
      double flb[] = { 0.0 }, fub[] = { 10.0 }, ilb[] = { -1.0, -2.0 }, iub[] = { 1.0, 2.0 };
      double fc2[] = { 1.0, 1, 1, 0, 1.0, 1, 0, 1 };
      double lb2[] = { 0.0, 0.0 }, ub2[] = { 1.0, 1.0 };
      cm = astChebyMap( 1, 2, 2, fc, 1, ic, flb, fub, ilb, iub, " " );
      domain( cm, 1 );
      domain( cm, 0 );
      cm = astChebyMap( 1, 2, 2, fc, 0, NULL, flb, fub, NULL, NULL, " " );
      domain( cm, 1 );
      domain( cm, 0 );
      cm = astChebyMap( 2, 1, 2, fc2, 0, NULL, lb2, ub2, NULL, NULL, " " );
      domain( cm, 1 );
      domain( cm, 0 );
   }

   /* A forward-only ChebyMap dumped in the form written before 73965fec,
      with no IterInv line: u = 1 + T1(x') + 0.5 T2(x'), v = T1(y') over
      [0, 10] on each axis. The inverse of (10, 0) lies outside the box. */
   head( "old_dump_forward_only" );
   {
      AstObject *o = astFromString( " Begin ChebyMap\n    Nin = 2\n    Nout = 2\n IsA Mapping\n"
                                    "    MPF1 = 2\n    MPF2 = 1\n    NCF1 = 3\n    NCF2 = 1\n"
                                    "    CF1 = 1\n    CF2 = 1\n    CF3 = 0.5\n    CF4 = 1\n"
                                    "    PF3 = 1\n    PF5 = 2\n    PF8 = 1\n IsA PolyMap\n"
                                    "    FSCL1 = 0.2\n    FOFF1 = -1\n    FSCL2 = 0.2\n"
                                    "    FOFF2 = -1\n End ChebyMap\n" );
      double uv[ 6 ] = { 10.0, 1.25, 0.5, 0.0, 0.5, 0.5 };
      if( !failed() ) {
         iter( (AstMapping *) o );
         tran( (AstMapping *) o, 3, 2, uv, 0 );
      }
   }

   /* A copy of a ChebyMap whose iterative inverse has been used, carrying
      its initial guess, with its forward transformation refitted:
      0.7x + 0.4x^3 = T1(x) + 0.1 T3(x) over [-1, 1], inverse coefficients
      x = T1(u/1.1) over [-1.1, 1.1], IterInverse set. The refit's inverse
      is taken first with NiterInverse zero, so only its initial guess is
      checked, then with NiterInverse cleared; then the original's again. */
   head( "refit_copy_inverse" );
   {
      double fc[] = { 1.0, 1, 1, 0.1, 1, 3 };
      double ic[] = { 1.0, 1, 1 };
      double lb = -1.0, ub = 1.0, ilb = -1.1, iub = 1.1;
      double t[ 3 ] = { -0.9, 0.3, 1.05 };
      double x[ 3 ] = { -1.0, 0.5, 1.0 };
      AstChebyMap *cp, *fit;
      cm = astChebyMap( 1, 1, 2, fc, 1, ic, &lb, &ub, &ilb, &iub, "IterInverse=1" );
      tran( (AstMapping *) cm, 3, 1, t, 0 );
      cp = astCopy( cm );
      fit = (AstChebyMap *) astPolyTran( cp, 1, 0.01, 0.1, 3, NULL, NULL );
      if( !failed() && !fit ) printf( "-- no fit\n" );
      if( fit ) {
         iter( (AstMapping *) fit );
         astSet( fit, "IterInverse=1,NiterInverse=0" );
         tran( (AstMapping *) fit, 3, 1, t, 0 );
         astClear( fit, "NiterInverse" );
         tran( (AstMapping *) fit, 3, 1, t, 0 );
         tran( (AstMapping *) fit, 3, 1, x, 1 );
      }
      tran( (AstMapping *) cm, 3, 1, t, 0 );
   }
}

int main( void ) {
   setvbuf( stdout, NULL, _IONBF, 0 );
   astBegin;
   testchebymap_cases();
   focus_cases();
   astEnd;
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11
 * probes.sh source: path
 * probes.sh stderr: merged
 * probes.sh output: chebymap_probe.json build-ast-o3
 * probes.sh output: chebymap_probe_nocontract.json build-ast-nofma
 */
