/* normmap_probe -- NormMap and UnitNormMap behaviour of the pinned C
 * library that no fixture or oracle holds.
 *
 * NormMap: the values a NormMap of a SkyFrame, of a CmpFrame holding a
 * SkyFrame (permuted, as testnormmap.c builds it, and not permuted) and of
 * a plain Frame gives for longitudes outside 0 to 2*pi, latitudes past a
 * pole and points bad on one axis, in both directions; its dump; its
 * simplification alone (a plain Frame gives a UnitMap, a CmpFrame of plain
 * Frames does not), between two other Mappings, next to its inverse, in a
 * run of four, and in parallel; its split, rate and comparisons; and the
 * checks of testnormmap.c.
 *
 * UnitNormMap: the unit vector and norm a UnitNormMap of one, two and three
 * axes gives for its own centre, a point one ulp from it, a bad coordinate
 * and other points, and the inverse for a zero, bad and other norms; the
 * inverse of a CmpMap of an inverted UnitNormMap and a UnitNormMap whose
 * centre the first one reconstructs (fixture
 * neg_unitnormmap_inv_fwd_diffcentre); its dump; its simplification next
 * to a ShiftMap, a WinMap and another UnitNormMap on either side; its
 * comparisons; the constructor's error; and the checks of testunitnormmap.c
 * (testsimplify with every value printed, one case each).
 *
 * Each case starts with a line "== <name>"; error reports, which the error
 * module writes to standard error, are merged in order (stdout unbuffered).
 * The probe is built from the repository root against two builds of the C
 * library at 3d3f255f on macOS AArch64 (Apple clang 21), made with
 *   cmake -S reference/starlink-ast -B <build> -DCMAKE_BUILD_TYPE=Release
 *         -DBUILD_TESTING=OFF [-DCMAKE_C_FLAGS=-ffp-contract=off]
 * The first, with the compiler's default flags, contracts a*b+c into a
 * fused multiply-add (unitnormmap.c's inverse among others); the second
 * does not.  Each is linked with its static libraries:
 *   cc -std=c11 -I<build> -o normmap_probe
 *      src/test/resources/probes/normmap_probe.c <build>/libast.a
 *      <build>/libast_pal.a <build>/libast_err.a <build>/libast_grf3d.a
 *      <build>/libast_grf_2.0.a <build>/libast_grf_3.2.a
 *      <build>/libast_grf_5.6.a <build>/libast_cminpack.a -lyaml -lm
 * and run as ./normmap_probe > normmap_probe.txt 2>&1; the output, with
 * trailing white space removed from every line, is stored as the "output"
 * string of normmap_probe.json (default flags) and of
 * normmap_probe_nocontract.json (-ffp-contract=off), since the dumps hold
 * C's item names, which the spelling check rejects.  The two differ only
 * in the rows deferred/oracle-rows.txt lists for this probe. */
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

/* Transforms npt points of nin coordinates, given coordinate by coordinate
   in "in", and prints one line per point. */
static void tran( AstMapping *m, int npt, int nin, const double *in, int forward ) {
   double out[ 8 * 64 ];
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

/* Transforms in both directions. */
static void both( AstMapping *m, int npt, int nin, const double *in ) {
   tran( m, npt, nin, in, 1 );
   tran( m, npt, nin, in, 0 );
}

/* The class of the simplified Mapping, whether it is the Mapping itself,
   and its dump. */
static void simp( AstMapping *m ) {
   AstMapping *s = astSimplify( m );
   if( failed() ) return;
   printf( "-- simplified %s same %d\n", astGetC( s, "Class" ), astSame( s, m ) );
   astShow( s );
   failed();
}

static void show( AstObject *obj ) {
   astShow( obj );
   failed();
}

/* The NormMap testnormmap.c builds: a CmpFrame of a SpecFrame and a
   SkyFrame, with its axes in the order 3, 1, 2 (sky latitude, wavelength,
   sky longitude). */
static AstNormMap *permuted( void ) {
   int perm[ 3 ] = { 3, 1, 2 };
   AstFrame *f = (AstFrame *) astCmpFrame( astSpecFrame( " " ), astSkyFrame( " " ), " " );
   astPermAxes( f, perm );
   return astNormMap( f, " " );
}

/* Splits a NormMap and prints the outputs and the Mapping. */
static void split( AstMapping *m, int nin, const int *in ) {
   int out[ 8 ];
   AstMapping *sm = NULL;
   astMapSplit( m, nin, in, out, &sm );
   if( failed() ) return;
   if( !sm ) {
      printf( "-- no split\n" );
      return;
   }
   printf( "-- outputs" );
   for( int i = 0; i < astGetI( sm, "Nout" ); i++ ) printf( " %d", out[ i ] );
   printf( "\n" );
   show( (AstObject *) sm );
}

/* testunitnormmap.c's differ. */
static int differ( double aa, double bb ) {
   double diff = fabs( aa - bb );
   double tol = fabs( 0.5*( aa + bb ) ) * 1.0e-14;
   if( tol < 1.0e-14 ) tol = 1.0e-14;
   return diff > tol;
}

/* testunitnormmap.c's checkroundtrip, printing whether it holds. */
static int roundtrip( AstMapping *map, const double *pos ) {
   int good = 1;
   double out[ 7 ], in[ 7 ];
   int nin = astGetI( map, "Nin" );
   int nout = astGetI( map, "Nout" );
   astTranN( map, 1, nin, 1, pos, 1, nout, 1, out );
   astTranN( map, 1, nout, 1, out, 0, nin, 1, in );
   for( int i = 0; i < nin; i++ ) if( differ( in[ i ], pos[ i ] ) ) good = 0;
   AstMapping *mapinv = astCopy( map );
   astInvert( mapinv );
   AstMapping *cmp = (AstMapping *) astCmpMap( map, mapinv, 1, " " );
   astTranN( cmp, 1, nin, 1, pos, 1, nin, 1, in );
   for( int i = 0; i < nin; i++ ) if( differ( in[ i ], pos[ i ] ) ) good = 0;
   return good;
}

static void normmap_cases( void ) {
   double pi = acos( -1.0 );

   /* Review Focus 1: a NormMap of a SkyFrame. */
   head( "nm_sky" );
   {
      double in[ 2 ][ 15 ] = {
         { 3.0*pi, -0.5, 7.0, 1.0, 1.0, -1.0, 0.5, 2.0*pi, -7.5, 100.0, BAD, 1.0, BAD, 0.0, -2.0*pi },
         { 0.25, 0.3, 0.0, 2.0, -2.0, 1.7, 3.5, 0.0, -3.5, -100.0, 0.5, BAD, BAD, 0.0, -0.5*pi } };
      both( (AstMapping *) astNormMap( astSkyFrame( " " ), " " ), 15, 2, &in[ 0 ][ 0 ] );
   }

   /* Review Focus 1: a NormMap of a permuted CmpFrame holding a SkyFrame
      (latitude, wavelength, longitude). */
   head( "nm_cmp_permuted" );
   {
      double in[ 3 ][ 7 ] = {
         { 2.0, -2.0, 1.6, BAD, 0.5, 3.5, BAD },
         { 3.0e4, 5.0, BAD, 1.0, -1.0, 2.0, BAD },
         { 1.0, 7.0, -1.0, 7.0, 7.0, -0.5, BAD } };
      both( (AstMapping *) permuted(), 7, 3, &in[ 0 ][ 0 ] );
   }

   /* A CmpFrame of a plain Frame and a SkyFrame, not permuted. */
   head( "nm_cmp_plain" );
   {
      double in[ 3 ][ 4 ] = {
         { 5.0, -1.0, BAD, 1.0e10 },
         { 7.0, -0.5, 7.0, -4.0 },
         { 2.0, -2.0, BAD, 1.6 } };
      AstFrame *f = (AstFrame *) astCmpFrame( astFrame( 1, " " ), astSkyFrame( " " ), " " );
      both( (AstMapping *) astNormMap( f, " " ), 4, 3, &in[ 0 ][ 0 ] );
   }

   /* A plain Frame, whose normalisation does nothing. */
   head( "nm_frame" );
   {
      double in[ 2 ][ 3 ] = { { 1.0e10, BAD, 7.0 }, { -3.0, 2.0, BAD } };
      both( (AstMapping *) astNormMap( astFrame( 2, " " ), " " ), 3, 2, &in[ 0 ][ 0 ] );
   }

   head( "nm_dump" );
   {
      AstNormMap *nm = astNormMap( astSkyFrame( " " ), " " );
      show( (AstObject *) nm );
      astInvert( nm );
      show( (AstObject *) nm );
   }

   /* Simplification. */
   head( "nm_simplify_frame" );
   simp( (AstMapping *) astNormMap( astFrame( 2, " " ), " " ) );
   head( "nm_simplify_cmpframe_of_frames" );
   simp( (AstMapping *) astNormMap( astCmpFrame( astFrame( 1, " " ), astFrame( 1, " " ), " " ), " " ) );
   head( "nm_simplify_sky" );
   simp( (AstMapping *) astNormMap( astSkyFrame( " " ), " " ) );
   head( "nm_simplify_between" );
   {
      AstMapping *nm = (AstMapping *) astNormMap( astSkyFrame( " " ), " " );
      AstMapping *m = (AstMapping *) astCmpMap(
         astCmpMap( astZoomMap( 2, 2.0, " " ), nm, 1, " " ), astZoomMap( 2, 0.5, " " ), 1, " " );
      simp( m );
   }
   head( "nm_simplify_between_frames" );
   {
      AstMapping *nm = (AstMapping *) astNormMap( astFrame( 2, " " ), " " );
      AstMapping *m = (AstMapping *) astCmpMap(
         astCmpMap( astZoomMap( 2, 2.0, " " ), nm, 1, " " ), astZoomMap( 2, 0.5, " " ), 1, " " );
      simp( m );
   }
   head( "nm_simplify_cancel" );
   {
      AstMapping *nm = (AstMapping *) astNormMap( astSkyFrame( " " ), " " );
      AstMapping *inv = astCopy( nm );
      astInvert( inv );
      simp( (AstMapping *) astCmpMap( nm, inv, 1, " " ) );
      simp( (AstMapping *) astCmpMap( inv, nm, 1, " " ) );
   }
   head( "nm_simplify_unequal" );
   {
      AstMapping *nm = (AstMapping *) astNormMap( astSkyFrame( " " ), " " );
      AstMapping *nm2 = (AstMapping *) astNormMap( astSkyFrame( "System=Galactic" ), " " );
      astInvert( nm2 );
      simp( (AstMapping *) astCmpMap( nm, nm2, 1, " " ) );
   }
   head( "nm_simplify_four" );
   {
      AstMapping *m = (AstMapping *) permuted();
      simp( (AstMapping *) astCmpMap( astCmpMap( m, astCopy( m ), 1, " " ),
                                      astCmpMap( m, astCopy( m ), 1, " " ), 1, " " ) );
   }
   head( "nm_simplify_parallel" );
   {
      AstMapping *nm = (AstMapping *) astNormMap( astSkyFrame( " " ), " " );
      AstMapping *inv = astCopy( nm );
      astInvert( inv );
      simp( (AstMapping *) astCmpMap( nm, inv, 0, " " ) );
   }

   /* Splits of the permuted NormMap. */
   head( "nm_split" );
   {
      AstMapping *m = (AstMapping *) permuted();
      int in1[] = { 1, 3 }, in2[] = { 3, 1 }, in3[] = { 2 }, in4[] = { 1, 2, 3 }, in5[] = { 2, 1, 3 };
      int in6[] = { 4 }, in7[] = { 1, 1 };
      split( m, 2, in1 );
      split( m, 2, in2 );
      split( m, 1, in3 );
      split( m, 3, in4 );
      split( m, 3, in5 );
      split( m, 1, in6 );
      split( m, 2, in7 );
   }

   head( "nm_rate" );
   {
      AstMapping *m = (AstMapping *) permuted();
      double at[ 3 ] = { 2.0, 3.0e4, 1.0 };
      for( int i = 1; i <= 3; i++ ) {
         for( int j = 1; j <= 3; j++ ) {
            double r = astRate( m, at, i, j );
            if( failed() ) continue;
            printf( "rate %d %d %.17g\n", i, j, r );
         }
      }
   }

   head( "nm_equal" );
   {
      AstMapping *nm = (AstMapping *) astNormMap( astSkyFrame( " " ), " " );
      AstMapping *same = (AstMapping *) astNormMap( astSkyFrame( " " ), " " );
      AstMapping *inv = astCopy( nm );
      astInvert( inv );
      AstMapping *flat = (AstMapping *) astNormMap( astFrame( 2, " " ), " " );
      AstMapping *gal = (AstMapping *) astNormMap( astSkyFrame( "System=Galactic" ), " " );
      printf( "same %d\n", astEqual( nm, same ) );
      printf( "copy %d\n", astEqual( nm, astCopy( nm ) ) );
      printf( "inverted %d\n", astEqual( nm, inv ) );
      printf( "plain frame %d\n", astEqual( nm, flat ) );
      printf( "galactic %d\n", astEqual( nm, gal ) );
      printf( "unitmap %d\n", astEqual( flat, astUnitMap( 2, " " ) ) );
   }

   /* testnormmap.c, each check printed. */
   head( "testnormmap" );
   {
      double at[ 3 ] = { 2.0, 3.0e4, 1.0 }, bt[ 3 ];
      AstMapping *m = (AstMapping *) permuted();
      printf( "Nin %d Nout %d TranForward %d TranInverse %d\n", (int) astGetI( m, "Nin" ),
              (int) astGetI( m, "Nout" ), (int) astGetL( m, "TranForward" ), (int) astGetL( m, "TranInverse" ) );
      AstMapping *m2 = astCopy( m );
      astInvert( m2 );
      AstMapping *m3 = astSimplify( astCmpMap( m, m2, 1, " " ) );
      printf( "cancel %s\n", astGetC( m3, "Class" ) );
      astTranN( m, 1, 3, 1, at, 1, 3, 1, bt );
      printf( "tran %.17g %.17g %.17g\n", bt[ 0 ], bt[ 1 ], bt[ 2 ] );
      m2 = (AstMapping *) astCmpMap( astCmpMap( m, astCopy( m ), 1, " " ),
                                     astCmpMap( m, astCopy( m ), 1, " " ), 1, " " );
      printf( "four %s\n", astGetC( astSimplify( m2 ), "Class" ) );
      m = (AstMapping *) astNormMap( astFrame( 2, " " ), " " );
      printf( "frame %s\n", astGetC( astSimplify( m ), "Class" ) );
      failed();
   }
}

static void unitnormmap_cases( void ) {
   /* Review Focus 2: two axes, centre ( 1, -1 ). */
   head( "unm_2d" );
   {
      double c[ 2 ] = { 1.0, -1.0 };
      double fwd[ 2 ][ 10 ] = {
         { 1.0, nextafter( 1.0, 2.0 ), 1.0, nextafter( 1.0, 0.0 ), 5.0, BAD, 1.0, 1.0e300, -3.0, 1.0e-300 },
         { -1.0, -1.0, nextafter( -1.0, -2.0 ), nextafter( -1.0, 0.0 ), 2.0, 2.0, BAD, -1.0e300, 2.0, -1.0 } };
      double inv[ 3 ][ 10 ] = {
         { 0.8, 0.6, 999.0, BAD, 0.6, BAD, 0.6, 0.6, 0.3, -0.70710678118654746 },
         { 0.6, 0.8, -42.0, 0.8, 0.8, BAD, BAD, 0.8, 0.4, -0.70710678118654746 },
         { 5.0, 0.0, 0.0, 5.0, BAD, 0.0, 0.0, -5.0, 1.0e300, 7.0710678118654755 } };
      AstMapping *m = (AstMapping *) astUnitNormMap( 2, c, " " );
      tran( m, 10, 2, &fwd[ 0 ][ 0 ], 1 );
      tran( m, 10, 3, &inv[ 0 ][ 0 ], 0 );
   }

   /* One axis, centre 2. */
   head( "unm_1d" );
   {
      double c[ 1 ] = { 2.0 };
      double fwd[ 1 ][ 7 ] = { { 2.0, nextafter( 2.0, 3.0 ), nextafter( 2.0, 1.0 ), 5.0, -1.0, BAD, 1.0e308 } };
      double inv[ 2 ][ 7 ] = {
         { 1.0, -1.0, 5.0, BAD, 1.0, BAD, 0.5 },
         { 3.0, 3.0, 0.0, 0.0, BAD, 3.0, 4.0 } };
      AstMapping *m = (AstMapping *) astUnitNormMap( 1, c, " " );
      tran( m, 7, 1, &fwd[ 0 ][ 0 ], 1 );
      tran( m, 7, 2, &inv[ 0 ][ 0 ], 0 );
   }

   /* Three axes, centre ( -1, 1, 2 ). */
   head( "unm_3d" );
   {
      double c[ 3 ] = { -1.0, 1.0, 2.0 };
      double fwd[ 3 ][ 6 ] = {
         { -1.0, nextafter( -1.0, 0.0 ), -22.0, BAD, 0.0, -1.0 },
         { 1.0, 1.0, 3.0, 1.0, 0.0, 1.0 },
         { 2.0, 2.0, 0.5, 2.0, 0.0, nextafter( 2.0, 3.0 ) } };
      double inv[ 4 ][ 5 ] = {
         { 0.6, 1.0, BAD, 0.1, -0.95382004166558744 },
         { 0.8, 0.0, 0.0, 0.2, 0.0908400039681512 },
         { 0.0, 0.0, 0.0, 0.3, -0.28614601249967623 },
         { 5.0, 0.0, 1.0, 1.0e-300, 22.01136070305997 } };
      AstMapping *m = (AstMapping *) astUnitNormMap( 3, c, " " );
      tran( m, 6, 3, &fwd[ 0 ][ 0 ], 1 );
      tran( m, 5, 4, &inv[ 0 ][ 0 ], 0 );
   }

   /* The inverse of fixture neg_unitnormmap_inv_fwd_diffcentre at its
      zero sample: UnitNormMap ( 0, 1 ) inverted, then UnitNormMap ( 5, 6 ). */
   head( "unm_inv_fwd_diffcentre" );
   {
      double c1[ 2 ] = { 0.0, 1.0 }, c2[ 2 ] = { 5.0, 6.0 };
      double inv[ 3 ][ 2 ] = {
         { -0.70710678118654746, 0.70710678118654746 },
         { -0.70710678118654746, 0.70710678118654746 },
         { 7.0710678118654755, 1414206.4913052833 } };
      AstMapping *a = (AstMapping *) astUnitNormMap( 2, c1, " " );
      astInvert( a );
      AstMapping *b = (AstMapping *) astUnitNormMap( 2, c2, " " );
      tran( (AstMapping *) astCmpMap( a, b, 1, " " ), 2, 3, &inv[ 0 ][ 0 ], 0 );
      head( "unm_inv_diffcentre_second" );
      tran( b, 2, 3, &inv[ 0 ][ 0 ], 0 );
   }

   head( "unm_dump" );
   {
      double c[ 3 ] = { 1.5, -2.0, 0.0 };
      AstUnitNormMap *m = astUnitNormMap( 3, c, " " );
      show( (AstObject *) m );
      astInvert( m );
      show( (AstObject *) m );
   }

   /* Simplification next to a ShiftMap, WinMaps and another UnitNormMap. */
   {
      double c1[ 2 ] = { 1.0, 2.0 }, c2[ 2 ] = { 4.0, 6.0 }, sh[ 2 ] = { 3.0, -1.0 };
      double zero[ 2 ] = { 0.0, 0.0 }, one[ 2 ] = { 1.0, 1.0 };
      double b1[ 2 ] = { 4.0, 0.0 }, b2[ 2 ] = { 5.0, 0.0 };
      AstMapping *u1 = (AstMapping *) astUnitNormMap( 2, c1, " " );
      AstMapping *u1i = astCopy( u1 );
      astInvert( u1i );
      AstMapping *u2 = (AstMapping *) astUnitNormMap( 2, c2, " " );
      AstMapping *u2i = astCopy( u2 );
      astInvert( u2i );
      AstMapping *shift = (AstMapping *) astShiftMap( 2, sh, " " );
      AstMapping *shifti = astCopy( shift );
      astInvert( shifti );
      AstMapping *win1 = (AstMapping *) astWinMap( 2, zero, one, sh, b1, " " );
      AstMapping *win2 = (AstMapping *) astWinMap( 2, zero, one, sh, b2, " " );
      AstMapping *win1i = astCopy( win1 );
      astInvert( win1i );
      head( "unm_simplify_shift_fwd" );
      simp( (AstMapping *) astCmpMap( shift, u2, 1, " " ) );
      head( "unm_simplify_shift_inverted_fwd" );
      simp( (AstMapping *) astCmpMap( shifti, u2, 1, " " ) );
      head( "unm_simplify_fwd_shift" );
      simp( (AstMapping *) astCmpMap( u1, astShiftMap( 3, (double[]){ 1.0, 2.0, 3.0 }, " " ), 1, " " ) );
      head( "unm_simplify_inv_shift" );
      simp( (AstMapping *) astCmpMap( u1i, shift, 1, " " ) );
      head( "unm_simplify_inv_shift_inverted" );
      simp( (AstMapping *) astCmpMap( u1i, shifti, 1, " " ) );
      head( "unm_simplify_win_fwd" );
      simp( (AstMapping *) astCmpMap( win1, u1, 1, " " ) );
      head( "unm_simplify_win_inverted_fwd" );
      simp( (AstMapping *) astCmpMap( win1i, u1, 1, " " ) );
      head( "unm_simplify_win_nonunit_fwd" );
      simp( (AstMapping *) astCmpMap( win2, u1, 1, " " ) );
      head( "unm_simplify_inv_win" );
      simp( (AstMapping *) astCmpMap( u1i, win1, 1, " " ) );
      head( "unm_simplify_inv_win_nonunit" );
      simp( (AstMapping *) astCmpMap( u1i, win2, 1, " " ) );
      head( "unm_simplify_fwd_inv_same" );
      simp( (AstMapping *) astCmpMap( u1, u1i, 1, " " ) );
      head( "unm_simplify_inv_fwd_same" );
      simp( (AstMapping *) astCmpMap( u1i, u1, 1, " " ) );
      head( "unm_simplify_fwd_inv_diff" );
      simp( (AstMapping *) astCmpMap( u1, u2i, 1, " " ) );
      head( "unm_simplify_inv_fwd_diff" );
      simp( (AstMapping *) astCmpMap( u1i, u2, 1, " " ) );
      head( "unm_simplify_parallel" );
      simp( (AstMapping *) astCmpMap( u1, u1i, 0, " " ) );
      head( "unm_simplify_shift_zoom_unm" );
      simp( (AstMapping *) astCmpMap( astCmpMap( astZoomMap( 2, 3.0, " " ), shift, 1, " " ), u1, 1, " " ) );
      head( "unm_simplify_unm_later_pair" );
      simp( (AstMapping *) astCmpMap( astCmpMap( u1, astUnitMap( 3, " " ), 1, " " ), u1i, 1, " " ) );

      /* unitnormmap.c's MakeMergedMap compares centres and WinMap scales
         with its own EQUAL macro (a tolerance of 1.0E9 epsilons), not
         astEQUAL (1.0E5). */
      double c3[ 2 ] = { 1.0, 2.0 + 2.0e-7 }, b3[ 2 ] = { 3.0 + 1.00000001, -1.0 + 1.00000001 };
      AstMapping *u3i = (AstMapping *) astUnitNormMap( 2, c3, " " );
      astInvert( u3i );
      head( "unm_simplify_near_centres" );
      simp( (AstMapping *) astCmpMap( u1, u3i, 1, " " ) );
      head( "unm_simplify_win_near_unit" );
      simp( (AstMapping *) astCmpMap( astWinMap( 2, zero, one, sh, b3, " " ), u1, 1, " " ) );
   }

   head( "unm_equal" );
   {
      double c1[ 2 ] = { 1.0, 2.0 }, c2[ 2 ] = { 1.0, 3.0 }, c3[ 3 ] = { 1.0, 2.0, 0.0 };
      double c4[ 2 ] = { 1.0, nextafter( 2.0, 3.0 ) };
      AstMapping *a = (AstMapping *) astUnitNormMap( 2, c1, " " );
      AstMapping *ai = astCopy( a );
      astInvert( ai );
      printf( "same %d\n", astEqual( a, astUnitNormMap( 2, c1, " " ) ) );
      printf( "centre %d\n", astEqual( a, astUnitNormMap( 2, c2, " " ) ) );
      printf( "dimension %d\n", astEqual( a, astUnitNormMap( 3, c3, " " ) ) );
      printf( "inverted %d\n", astEqual( a, ai ) );
      printf( "both inverted %d\n", astEqual( ai, astCopy( ai ) ) );
      printf( "one ulp %d\n", astEqual( a, astUnitNormMap( 2, c4, " " ) ) );
   }

   head( "unm_error_no_axes" );
   {
      double c[ 1 ] = { 0.0 };
      astUnitNormMap( 0, c, " " );
      failed();
   }

   /* testunitnormmap.c's main loop, each check printed. */
   head( "testunitnormmap" );
   {
      double centre[] = { -1.0, 1.0, 2.0 }, frompos[] = { -22.0, 3.0, 0.5 }, topos[ 4 ];
      for( int nin = 1; nin <= 3; nin++ ) {
         AstMapping *map = (AstMapping *) astUnitNormMap( nin, centre, " " );
         printf( "nin %d Nin %d Nout %d IsLinear %d\n", nin, (int) astGetI( map, "Nin" ),
                 (int) astGetI( map, "Nout" ), (int) astGetL( map, "IsLinear" ) );
         printf( "roundtrip %d centre %d\n", roundtrip( map, frompos ), roundtrip( map, centre ) );
         AstMapping *invmap = astCopy( map );
         astInvert( invmap );
         AstMapping *smap = astSimplify( astCmpMap( map, invmap, 1, " " ) );
         printf( "fwd inv %s %d\n", astGetC( smap, "Class" ), astGetI( smap, "Nin" ) );
         smap = astSimplify( astCmpMap( invmap, map, 1, " " ) );
         printf( "inv fwd %s %d\n", astGetC( smap, "Class" ), astGetI( smap, "Nin" ) );
         astTranN( map, 1, nin, 1, frompos, 1, nin + 1, 1, topos );
         printf( "tran" );
         for( int i = 0; i <= nin; i++ ) printf( " %.17g", topos[ i ] );
         printf( "\n" );
         failed();
      }
   }

   /* testunitnormmap.c's testsimplify: each case's class, counts and the
      values of the CmpMap and of its simplification at C's test points. */
   {
      double centre1[] = { 2.0, -1.0, 0.0 }, centre2[] = { -1.0, 6.0, 4.0 };
      double shift[] = { 3.0, 7.0, -9.0 }, zeros[] = { 0.0, 0.0, 0.0 }, ones[] = { 1.0, 1.0, 1.0 };
      double a[ 3 ];
      double testpoints[] = { 1.0, 3.0, -5.0, 2.0, 3.0, 99.0, -6.0, -5.0, -7.0, 30.0, 21.0, 37.0 };
      AstMapping *map1[ 7 ], *map2[ 7 ];
      AstMapping *unm1 = (AstMapping *) astUnitNormMap( 3, centre1, " " );
      AstMapping *unm1inv = astCopy( unm1 );
      astSetL( unm1inv, "Invert", 1 );
      AstMapping *unm2 = (AstMapping *) astUnitNormMap( 3, centre2, " " );
      AstMapping *unm2inv = astCopy( unm2 );
      astSetL( unm2inv, "Invert", 1 );
      AstMapping *shiftmap = (AstMapping *) astShiftMap( 3, shift, " " );
      for( int i = 0; i < 3; i++ ) a[ i ] = ones[ i ] + shift[ i ];
      AstMapping *winmap1 = (AstMapping *) astWinMap( 3, zeros, shift, ones, a, " " );
      for( int i = 0; i < 3; i++ ) a[ i ] = 2*ones[ i ] + shift[ i ];
      AstMapping *winmap2 = (AstMapping *) astWinMap( 3, zeros, shift, ones, a, " " );
      map1[ 0 ] = unm1;    map2[ 0 ] = unm2inv;
      map1[ 1 ] = shiftmap; map2[ 1 ] = unm2;
      map1[ 2 ] = winmap1; map2[ 2 ] = unm1;
      map1[ 3 ] = winmap2; map2[ 3 ] = unm1;
      map1[ 4 ] = unm1inv; map2[ 4 ] = shiftmap;
      map1[ 5 ] = unm1inv; map2[ 5 ] = winmap1;
      map1[ 6 ] = unm1inv; map2[ 6 ] = winmap2;
      for( int i = 0; i < 7; i++ ) {
         char name[ 32 ];
         sprintf( name, "testsimplify_%d", i );
         head( name );
         AstMapping *cmp = (AstMapping *) astCmpMap( map1[ i ], map2[ i ], 1, " " );
         AstMapping *s = astSimplify( cmp );
         int nin = astGetI( cmp, "Nin" );
         printf( "-- %s Nin %d %d Nout %d %d\n", astGetC( s, "Class" ), nin,
                 astGetI( s, "Nin" ), astGetI( cmp, "Nout" ), astGetI( s, "Nout" ) );
         tran( cmp, 3, nin, testpoints, 1 );
         printf( "-- simplified\n" );
         tran( s, 3, nin, testpoints, 1 );
      }
   }
}

int main( void ) {
   setvbuf( stdout, NULL, _IONBF, 0 );
   astBegin;
   normmap_cases();
   unitnormmap_cases();
   astEnd;
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11
 * probes.sh source: path
 * probes.sh stderr: merged
 * probes.sh output: normmap_probe.json build-ast-o3
 * probes.sh output: normmap_probe_nocontract.json build-ast-nofma
 */
