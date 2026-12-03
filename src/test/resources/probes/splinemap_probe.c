/* splinemap_probe -- SplineMap behaviour of the pinned C library that no
 * fixture or oracle holds.
 *
 * Whether an Object is a SplineMap, and its dump; its attributes, set,
 * tested, cleared and given as strings, the read-only ones refused; the
 * IsSimple flag after each setter and clearer; the values it gives inside,
 * on the edges of and outside the knots, with OutUnit unset and set, in
 * both directions; positions whose inverse does not converge within
 * InvNiter, with InvTol changed; an order-1 SplineMap; a SplineMap whose
 * knots along X are not repeated at the ends, and two whose range covered
 * along X has zero width; astSplineKnots and
 * astSplineCoeffs of each axis, also inverted; astSimplify of a SplineMap
 * with its inverse, in both orders, in the same direction, in parallel,
 * with a WinMap, inside an inverted CmpMap and with a different OutUnit;
 * its comparisons; its rates, also inverted; a dump read back; and the
 * FITS-WCS writes of the lsst2.ast FrameSet that test_fitschan_wcs_write.rs
 * makes.
 *
 * Each case starts with a line "== <name>"; error reports, which the error
 * module writes to standard error, are merged in order (stdout unbuffered).
 * The probe is run against four builds of the C library on macOS AArch64
 * (Apple clang 21):
 *   1. 3d3f255f (the pin), Release, the compiler's default flags, which
 *      contract a*b+c into a fused multiply-add (splinemap.c's Dbvalu
 *      among others): splinemap_probe.json;
 *   2. 3d3f255f, Release, -ffp-contract=off: splinemap_probe_nocontract.json;
 *   3. 3d3f255f, CMake's default (unoptimised) flags, which gives the
 *      output of the second exactly (checked, not committed);
 *   4. 1d0714fb, the tip of the PR that hardens C (Starlink/ast #104),
 *      Release, -ffp-contract=off, with the probe built with -DPR104:
 *      splinemap_probe_pr104.json.
 * Each library is made with
 *   cmake -S <source> -B <build> [-DCMAKE_BUILD_TYPE=Release]
 *         -DBUILD_TESTING=OFF [-DCMAKE_C_FLAGS=-ffp-contract=off]
 * where <source> is reference/starlink-ast for the first three and a
 * checkout of 1d0714fb for the fourth, and the probe is linked with its
 * static libraries:
 *   cc -std=c11 [-DPR104] -I<build> -o splinemap_probe
 *      src/test/resources/probes/splinemap_probe.c <build>/libast.a
 *      <build>/libast_pal.a <build>/libast_err.a <build>/libast_grf3d.a
 *      <build>/libast_grf_2.0.a <build>/libast_grf_3.2.a
 *      <build>/libast_grf_5.6.a <build>/libast_cminpack.a -lyaml -lm
 * and run from the repository root as
 *   ./splinemap_probe > splinemap_probe.txt 2>&1
 * The output, with trailing white space removed from every line, is stored
 * as the "output" string of the JSON file named above, since the dumps hold
 * C's item names, which the spelling check rejects.  The first two differ
 * only in the lines deferred/oracle-rows.txt lists for this probe.  The
 * fourth adds the cases of open_knot_cases, which evaluate positions the
 * splines do not cover, where the pinned C reads beyond its arrays, so they
 * are not built against it. */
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

/* Transforms npt points of two coordinates, given coordinate by coordinate
   in "in", and prints one line per point. */
static void tran( AstMapping *m, int npt, const double *in, int forward ) {
   double out[ 2 * 32 ];
   astTranN( m, npt, 2, npt, in, forward, 2, npt, out );
   if( failed() ) return;
   for( int i = 0; i < npt; i++ ) {
      printf( "%s %.17g %.17g -> %.17g %.17g\n", forward ? "fwd" : "inv",
              in[ i ], in[ npt + i ], out[ i ], out[ npt + i ] );
   }
}

/* Transforms npt points forward, then the results in the inverse
   direction. */
static void roundtrip( AstMapping *m, int npt, const double *in ) {
   double out[ 2 * 32 ];
   tran( m, npt, in, 1 );
   astTranN( m, npt, 2, npt, in, 1, 2, npt, out );
   if( failed() ) return;
   tran( m, npt, out, 0 );
}

/* The class of the simplified Mapping, whether it is the Mapping itself,
   and its dump. */
static void simp( AstMapping *m ) {
   AstMapping *s = astSimplify( m );
   if( failed() ) return;
   printf( "-- simplified %s same %d\n", astGetC( s, "Class" ), astSame( s, m ) );
   show( (AstObject *) s );
}

static void equal( const char *label, AstObject *a, AstObject *b ) {
   printf( "equal %s %d\n", label, astEqual( a, b ) );
   failed();
}

/* Each attribute of a SplineMap as a string, and whether it is set. */
static void attrs( AstSplineMap *sm ) {
   static const char *names[] = { "InvNiter", "InvTol", "OutUnit", "SplineKx",
                                  "SplineKy", "SplineNx", "SplineNy" };
   for( int i = 0; i < 7; i++ ) {
      const char *v = astGetC( sm, names[ i ] );
      if( failed() ) continue;
      printf( "%s %s test %d\n", names[ i ], v, astTest( sm, names[ i ] ) );
      failed();
   }
}

/* The IsSimple attribute of a Mapping. */
static void issimple( const char *label, AstMapping *m ) {
   printf( "IsSimple %s %d\n", label, astGetI( m, "IsSimple" ) );
   failed();
}

/* Records that a SplineMap has been simplified: astSimplify of a lone
   SplineMap gives the SplineMap itself, flagged, and the extra reference
   is annulled so that the SplineMap's attributes can still be set. */
static void mark_simple( AstMapping *m ) {
   AstMapping *s = astSimplify( m );
   if( !failed() ) astAnnul( s );
}

/* The knots of one axis, as many as the SplineMap has. */
static void knots( AstSplineMap *sm, int axis ) {
   double k[ 32 ];
   int n = axis == 1 ? astGetI( sm, "SplineNx" ) + astGetI( sm, "SplineKx" )
                     : astGetI( sm, "SplineNy" ) + astGetI( sm, "SplineKy" );
   astSplineKnots( sm, axis, n, k );
   if( failed() ) return;
   printf( "knots %d", axis );
   for( int i = 0; i < n; i++ ) printf( " %.17g", k[ i ] );
   printf( "\n" );
}

/* The coefficients of one output, as many as the SplineMap has. */
static void coeffs( AstSplineMap *sm, int axis ) {
   double c[ 64 ];
   int n = astGetI( sm, "SplineNx" ) * astGetI( sm, "SplineNy" );
   astSplineCoeffs( sm, axis, n, c );
   if( failed() ) return;
   printf( "coeffs %d", axis );
   for( int i = 0; i < n; i++ ) printf( " %.17g", c[ i ] );
   printf( "\n" );
}

static void rate( AstMapping *m, double x, double y, int ax1, int ax2 ) {
   double at[ 2 ] = { x, y };
   double r = astRate( m, at, ax1, ax2 );
   if( failed() ) return;
   printf( "rate %.17g %.17g %d %d -> %.17g\n", x, y, ax1, ax2, r );
}

/* A bicubic SplineMap over [0, 3] x [0, 4.5] whose outputs are its inputs
   perturbed by up to 0.03; the coefficients are in SciPy's order, the Y
   index varying fastest, as astSplineMap takes them. */
#define CUBIC_NX 5
#define CUBIC_NY 6
static const double cubic_tx[ CUBIC_NX + 4 ] = { 0.0, 0.0, 0.0, 0.0, 1.5, 3.0, 3.0, 3.0, 3.0 };
static const double cubic_ty[ CUBIC_NY + 4 ] = { 0.0, 0.0, 0.0, 0.0, 1.5, 3.0, 4.5, 4.5, 4.5, 4.5 };
static const double cubic_cu[ CUBIC_NX * CUBIC_NY ] = {
   0.00, 0.01, 0.02, 0.01, 0.00, -0.01,
   0.51, 0.52, 0.49, 0.50, 0.53, 0.50,
   1.52, 1.48, 1.50, 1.53, 1.49, 1.51,
   2.49, 2.51, 2.52, 2.48, 2.50, 2.52,
   3.01, 3.00, 2.99, 3.02, 3.01, 3.00 };
static const double cubic_cv[ CUBIC_NX * CUBIC_NY ] = {
   0.01, 0.50, 1.52, 3.01, 3.98, 4.50,
   0.00, 0.52, 1.49, 2.99, 4.01, 4.51,
   -0.01, 0.49, 1.50, 3.02, 4.02, 4.49,
   0.02, 0.51, 1.51, 2.98, 3.99, 4.50,
   0.00, 0.50, 1.48, 3.00, 4.00, 4.52 };

static AstSplineMap *cubic( void ) {
   return astSplineMap( 4, 4, CUBIC_NX, CUBIC_NY, cubic_tx, cubic_ty, cubic_cu,
                        cubic_cv, " " );
}

/* The linear SplineMap u = 2x, v = 3y over the unit square, of
   testsplinemap_c.c, with a single knot interval on each axis. */
static AstSplineMap *linear( void ) {
   double tk[ 4 ] = { 0.0, 0.0, 1.0, 1.0 };
   double cu[ 4 ] = { 0.0, 0.0, 2.0, 2.0 };
   double cv[ 4 ] = { 0.0, 3.0, 0.0, 3.0 };
   return astSplineMap( 2, 2, 2, 2, tk, tk, cu, cv, " " );
}

/* Writes a FrameSet FITS-WCS into a FitsChan holding NAXIS1 and NAXIS2 of
   1000, at FitsTol "tol" (the default if 0), and prints the number written
   and the keywords of the cards. */
static void fits_write( AstObject *fs, double tol, int cdmatrix ) {
   char card[ 81 ];
   AstFitsChan *fc = astFitsChan( NULL, NULL, "Encoding=FITS-WCS" );
   if( tol > 0.0 ) astSetD( fc, "FitsTol", tol );
   if( cdmatrix ) astSetI( fc, "CDMatrix", 1 );
   astPutFits( fc, "NAXIS1  =                 1000", 0 );
   astPutFits( fc, "NAXIS2  =                 1000", 0 );
   int n = astWrite( fc, fs );
   if( failed() ) return;
   printf( "written %d\n", n );
   astClear( fc, "Card" );
   printf( "keywords" );
   while( astFindFits( fc, "%f", card, 1 ) ) {
      card[ 8 ] = 0;
      for( int i = 7; i >= 0 && card[ i ] == ' '; i-- ) card[ i ] = 0;
      printf( " %s", card );
   }
   printf( "\n" );
   failed();
}

static AstObject *read_lsst2( void ) {
   AstChannel *ch = astChannel( NULL, NULL,
         "SourceFile=reference/starlink-ast/ast_tester/fixtures/wcsconv/inputs/lsst2.ast" );
   AstObject *obj = astRead( ch );
   failed();
   return obj;
}

static void class_cases( void ) {
   AstSplineMap *sm = cubic();

   head( "isa" );
   printf( "IsASplineMap %d IsAMapping %d Nin %d Nout %d IsLinear %d\n",
           astIsASplineMap( sm ), astIsAMapping( sm ), astGetI( sm, "Nin" ),
           astGetI( sm, "Nout" ), astGetI( sm, "IsLinear" ) );
   show( (AstObject *) sm );

   head( "ctor_errors" );
   {
      double t4[ 4 ] = { 0.0, 0.0, 1.0, 1.0 };
      double tbad[ 4 ] = { 0.0, 1.0, 0.5, 1.0 };
      double c4[ 4 ] = { 0.0, 0.0, 0.0, 0.0 };
      double t14[ 14 ] = { 0 };
      double c49[ 49 ] = { 0 };
      astSplineMap( 0, 2, 2, 2, t4, t4, c4, c4, " " );
      failed();
      astSplineMap( 7, 7, 7, 7, t14, t14, c49, c49, " " );
      failed();
      astSplineMap( 2, 0, 2, 2, t4, t4, c4, c4, " " );
      failed();
      astSplineMap( 2, 7, 2, 7, t4, t14, c49, c49, " " );
      failed();
      astSplineMap( 2, 2, 1, 2, t4, t4, c4, c4, " " );
      failed();
      astSplineMap( 2, 2, 2, 1, t4, t4, c4, c4, " " );
      failed();
      astSplineMap( 2, 2, 2, 2, tbad, t4, c4, c4, " " );
      failed();
      astSplineMap( 2, 2, 2, 2, t4, tbad, c4, c4, " " );
      failed();
      astSplineMap( 2, 2, 2, 2, tbad, tbad, c4, c4, " " );
      failed();
   }

   head( "attrs_default" );
   attrs( sm );

   head( "attrs_set" );
   astSet( sm, "InvNiter=10, InvTol=1.0E-8, OutUnit=1" );
   failed();
   attrs( sm );
   show( (AstObject *) sm );
   astSetI( sm, "OutUnit", 5 );
   astSetI( sm, "InvNiter", -3 );
   failed();
   attrs( sm );
   astSetD( sm, "InvTol", BAD );
   failed();
   attrs( sm );
   astClear( sm, "InvNiter" );
   astClear( sm, "InvTol" );
   astClear( sm, "OutUnit" );
   failed();
   attrs( sm );
   show( (AstObject *) sm );

   head( "attrs_readonly" );
   astSet( sm, "SplineKx=3" );
   failed();
   astSetI( sm, "SplineNy", 3 );
   failed();
   astClear( sm, "SplineKy" );
   failed();
   astClear( sm, "SplineNx" );
   failed();
   printf( "test %d %d %d %d\n", astTest( sm, "SplineKx" ), astTest( sm, "SplineKy" ),
           astTest( sm, "SplineNx" ), astTest( sm, "SplineNy" ) );
   failed();

   head( "attrs_shared" );
   {
      AstCmpMap *cmp = astCmpMap( sm, astUnitMap( 2, " " ), 1, " " );
      astSetI( sm, "InvNiter", 3 );
      failed();
      astSetD( sm, "InvTol", 1.0e-3 );
      failed();
      astClear( sm, "OutUnit" );
      failed();
      attrs( sm );
      astAnnul( cmp );
   }

   head( "issimple" );
   {
      static const char *settings[] = { "InvNiter=6", "InvTol=1.0E-6", "OutUnit=0" };
      static const char *names[] = { "InvNiter", "InvTol", "OutUnit" };
      for( int i = 0; i < 3; i++ ) {
         AstSplineMap *s = cubic();
         mark_simple( (AstMapping *) s );
         issimple( "marked", (AstMapping *) s );
         astSet( s, "%s", settings[ i ] );
         issimple( settings[ i ], (AstMapping *) s );
         mark_simple( (AstMapping *) s );
         astSet( s, "%s", settings[ i ] );
         issimple( "same value", (AstMapping *) s );
         astClear( s, names[ i ] );
         issimple( "cleared", (AstMapping *) s );
         mark_simple( (AstMapping *) s );
         astClear( s, names[ i ] );
         issimple( "cleared again", (AstMapping *) s );
         failed();
      }
   }
   {
      AstSplineMap *s = cubic();
      mark_simple( (AstMapping *) s );
      astSet( s, "OutUnit=1" );
      mark_simple( (AstMapping *) s );
      astSet( s, "OutUnit=7" );
      issimple( "OutUnit=7 after 1", (AstMapping *) s );
      astSet( s, "InvNiter=-3" );
      mark_simple( (AstMapping *) s );
      astSetD( s, "InvTol", BAD );
      issimple( "InvTol bad while unset", (AstMapping *) s );
      astInvert( s );
      issimple( "inverted", (AstMapping *) s );
      astInvert( s );
      issimple( "inverted back", (AstMapping *) s );
      failed();
   }
}

static void transform_cases( void ) {
   AstSplineMap *sm;

   head( "tran_inside" );
   {
      double in[] = { 0.25, 1.0, 1.5, 2.2, 2.9, 0.1,
                      0.3, 2.0, 1.5, 4.4, 0.05, 3.7 };
      sm = cubic();
      roundtrip( (AstMapping *) sm, 6, in );
   }

   head( "tran_outside" );
   {
      double in[] = { -0.5, 3.5, 1.0, 1.0, 0.0, 3.0, 0.0, 3.0, 1.0, 3.0, BAD, 1.0,
                      1.0, 1.0, -0.5, 5.0, 0.0, 4.5, 4.5, 0.0, 4.5, 2.0, 1.0, BAD };
      double inv[] = { -0.5, 3.5, 1.0, 1.0, 3.0, 3.01, 0.0, -0.01, 2.99,
                       1.0, 1.0, -0.5, 5.0, 4.5, 4.52, 0.0, 0.0, 4.49 };
      sm = cubic();
      tran( (AstMapping *) sm, 12, in, 1 );
      tran( (AstMapping *) sm, 9, inv, 0 );
      astSetI( sm, "OutUnit", 1 );
      tran( (AstMapping *) sm, 12, in, 1 );
      tran( (AstMapping *) sm, 9, inv, 0 );
      astInvert( sm );
      tran( (AstMapping *) sm, 9, inv, 1 );
      tran( (AstMapping *) sm, 12, in, 0 );
   }

   head( "tran_linear_edges" );
   {
      double in[] = { 0.0, 1.0, 1.0, 0.5, 0.0, 1.0,
                      0.0, 1.0, 0.5, 1.0, 1.0, 0.0 };
      double inv[] = { 0.0, 2.0, 2.0, 1.0, 1.9999999, 1.5,
                       0.0, 3.0, 1.5, 3.0, 1.5, 2.9999999 };
      sm = linear();
      tran( (AstMapping *) sm, 6, in, 1 );
      tran( (AstMapping *) sm, 6, inv, 0 );
      astSetI( sm, "OutUnit", 1 );
      tran( (AstMapping *) sm, 6, in, 1 );
      tran( (AstMapping *) sm, 6, inv, 0 );
   }

   /* Knots along X that are not repeated at the ends: the spline of order
      2 with 3 coefficients is defined from knot 2 to knot 4 (1 to 3),
      inside the box of the knots (0 to 4). */
   head( "tran_open_knots_x" );
   {
      double tx[ 5 ] = { 0.0, 1.0, 2.0, 3.0, 4.0 };
      double ty[ 4 ] = { 0.0, 0.0, 1.0, 1.0 };
      double cu[ 6 ] = { 1.0, 1.0, 2.0, 2.0, 3.0, 3.0 };
      double cv[ 6 ] = { 0.0, 1.0, 0.0, 1.0, 0.0, 1.0 };
      double in[] = { -0.5, 0.0, 0.5, 1.0, 1.5, 2.0, 3.0, 3.5, 4.0, 4.5,
                      0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5 };
      double inv[] = { 1.5, 2.5, 0.5, 3.5,
                       0.5, 0.5, 0.5, 0.5 };
      sm = astSplineMap( 2, 2, 3, 2, tx, ty, cu, cv, " " );
      tran( (AstMapping *) sm, 10, in, 1 );
      tran( (AstMapping *) sm, 4, inv, 0 );
      astSetI( sm, "OutUnit", 1 );
      tran( (AstMapping *) sm, 10, in, 1 );
      tran( (AstMapping *) sm, 4, inv, 0 );
      rate( (AstMapping *) sm, 0.5, 0.5, 1, 1 );
      rate( (AstMapping *) sm, 2.0, 0.5, 1, 1 );
   }

   /* Knots along X whose covered range has zero width: of order 2 with
      knots 0, 1, 1, 2 and of order 1 with knots 1, 1, each covering only
      x = 1.  On that limit the pinned C's Dbvalu steps back to the first
      knot interval, of zero width, and evaluates it (0/0 for order 2); the
      hardening PR gives bad there. */
   head( "tran_zero_width_x" );
   {
      double tx2[ 4 ] = { 0.0, 1.0, 1.0, 2.0 };
      double tx1[ 2 ] = { 1.0, 1.0 };
      double ty[ 4 ] = { 0.0, 0.0, 1.0, 1.0 };
      double cu2[ 4 ] = { 0.0, 0.0, 2.0, 2.0 };
      double cv2[ 4 ] = { 0.0, 3.0, 0.0, 3.0 };
      double cu1[ 2 ] = { 1.5, 1.5 };
      double cv1[ 2 ] = { 0.0, 3.0 };
      double in[] = { 1.0, 1.0, 1.0, 0.0, 0.25, 0.5 };
      sm = astSplineMap( 2, 2, 2, 2, tx2, ty, cu2, cv2, " " );
      tran( (AstMapping *) sm, 3, in, 1 );
      for( int ax1 = 1; ax1 <= 2; ax1++ ) {
         for( int ax2 = 1; ax2 <= 2; ax2++ ) {
            rate( (AstMapping *) sm, 1.0, 0.5, ax1, ax2 );
         }
      }
      sm = astSplineMap( 1, 2, 1, 2, tx1, ty, cu1, cv1, " " );
      tran( (AstMapping *) sm, 3, in, 1 );
      for( int ax1 = 1; ax1 <= 2; ax1++ ) {
         for( int ax2 = 1; ax2 <= 2; ax2++ ) {
            rate( (AstMapping *) sm, 1.0, 0.5, ax1, ax2 );
         }
      }
   }

   head( "inv_iterations" );
   {
      double in[] = { 0.25, 1.0, 1.5, 2.2, 2.9, 0.0, 3.0, 2.0,
                      0.3, 2.0, 1.5, 4.4, 0.05, 2.0, 2.0, 0.0 };
      double out[ 16 ];
      sm = cubic();
      astTranN( sm, 8, 2, 8, in, 1, 2, 8, out );
      failed();
      static const char *settings[] = { "InvNiter=1", "InvNiter=2", "InvNiter=3",
                                        "InvNiter=1, InvTol=1.0E-3",
                                        "InvNiter=2, InvTol=0.1",
                                        "InvNiter=6, InvTol=1.0E-14",
                                        "InvNiter=20, InvTol=1.0E-17",
                                        "InvNiter=0", "InvNiter=-3",
                                        "InvTol=0", "InvTol=-1",
                                        "InvNiter=1, OutUnit=1",
                                        "InvNiter=2, OutUnit=1" };
      for( int i = 0; i < 13; i++ ) {
         astClear( sm, "InvNiter,InvTol,OutUnit" );
         astSet( sm, "%s", settings[ i ] );
         printf( "-- %s\n", settings[ i ] );
         tran( (AstMapping *) sm, 8, out, 0 );
      }
   }

   /* Positions whose inverse leaves the knots, where the guesses are
      held to the knots, with OutUnit unset and set. */
   head( "inv_outside" );
   {
      double inv[] = { -0.02, 3.02, 3.0, 1.0, 0.0, -1.0, 4.0, 1.5,
                       1.0, 1.0, 4.52, -0.02, 0.0, 2.0, 5.0, 4.6 };
      sm = cubic();
      tran( (AstMapping *) sm, 8, inv, 0 );
      astSet( sm, "InvNiter=20" );
      tran( (AstMapping *) sm, 8, inv, 0 );
      astClear( sm, "InvNiter" );
      astSetI( sm, "OutUnit", 1 );
      tran( (AstMapping *) sm, 8, inv, 0 );
   }

   head( "order1" );
   {
      double tx1[ 2 ] = { 0.0, 1.0 };
      double cu1[ 1 ] = { 1.5 };
      double cv1[ 1 ] = { 2.5 };
      double in[] = { 0.5, 0.0, 1.0, 1.5, 0.5, 0.0, 1.0, 0.5 };
      sm = astSplineMap( 1, 1, 1, 1, tx1, tx1, cu1, cv1, " " );
      tran( (AstMapping *) sm, 4, in, 1 );
      tran( (AstMapping *) sm, 4, in, 0 );
      astSetI( sm, "OutUnit", 1 );
      tran( (AstMapping *) sm, 4, in, 0 );
      rate( (AstMapping *) sm, 0.5, 0.5, 1, 1 );
      rate( (AstMapping *) sm, 0.5, 0.5, 2, 1 );
   }

   head( "rate" );
   sm = cubic();
   for( int ax1 = 1; ax1 <= 2; ax1++ ) {
      for( int ax2 = 1; ax2 <= 2; ax2++ ) {
         rate( (AstMapping *) sm, 1.2, 2.7, ax1, ax2 );
         rate( (AstMapping *) sm, 3.0, 4.5, ax1, ax2 );
         rate( (AstMapping *) sm, -1.0, 2.0, ax1, ax2 );
      }
   }
   rate( (AstMapping *) sm, BAD, 2.0, 1, 1 );
   rate( (AstMapping *) sm, 1.0, 2.0, 3, 1 );
   rate( (AstMapping *) sm, 1.0, 2.0, 1, 0 );
   astSetI( sm, "OutUnit", 1 );
   for( int ax1 = 1; ax1 <= 2; ax1++ ) {
      for( int ax2 = 1; ax2 <= 2; ax2++ ) {
         rate( (AstMapping *) sm, -1.0, 2.0, ax1, ax2 );
      }
   }
   astClear( sm, "OutUnit" );
   astInvert( sm );
   for( int ax1 = 1; ax1 <= 2; ax1++ ) {
      for( int ax2 = 1; ax2 <= 2; ax2++ ) {
         rate( (AstMapping *) sm, 1.2, 2.7, ax1, ax2 );
      }
   }

   head( "rate_testsplinemap" );
   sm = linear();
   rate( (AstMapping *) sm, 0.5, 0.5, 1, 1 );
   astInvert( sm );
   rate( (AstMapping *) sm, 1.0, 1.5, 1, 1 );
   rate( (AstMapping *) sm, 1.0, 1.5, 1, 2 );
}

static void accessor_cases( void ) {
   AstSplineMap *sm = cubic();

   head( "knots_coeffs" );
   for( int axis = 0; axis <= 3; axis++ ) {
      knots( sm, axis );
      coeffs( sm, axis );
   }
   astInvert( sm );
   knots( sm, 1 );
   coeffs( sm, 2 );
}

static void simplify_cases( void ) {
   AstSplineMap *sm = cubic();
   AstSplineMap *smi = astCopy( sm );
   AstSplineMap *other = cubic();
   AstCmpMap *cmp;
   double win_a[ 2 ] = { 0.0, 0.0 }, win_b[ 2 ] = { 1.0, 1.0 };
   double win_c[ 2 ] = { 1.0, 2.0 }, win_d[ 2 ] = { 3.0, 5.0 };
   double pt[] = { 1.2, 2.7 };

   astInvert( smi );

   head( "simp_inverse_after" );
   simp( (AstMapping *) astCmpMap( sm, smi, 1, " " ) );

   head( "simp_inverse_before" );
   simp( (AstMapping *) astCmpMap( smi, sm, 1, " " ) );

   head( "simp_same_direction" );
   simp( (AstMapping *) astCmpMap( sm, astCopy( sm ), 1, " " ) );

   head( "simp_parallel" );
   simp( (AstMapping *) astCmpMap( sm, smi, 0, " " ) );

   head( "simp_winmap" );
   simp( (AstMapping *) astCmpMap( sm, astWinMap( 2, win_a, win_b, win_c, win_d, " " ), 1, " " ) );
   simp( (AstMapping *) astCmpMap( astWinMap( 2, win_a, win_b, win_c, win_d, " " ), sm, 1, " " ) );

   head( "simp_unit_between" );
   simp( (AstMapping *) astCmpMap( astCmpMap( sm, astUnitMap( 2, " " ), 1, " " ), smi, 1, " " ) );

   head( "simp_different_coeffs" );
   {
      AstSplineMap *lin = linear();
      astInvert( lin );
      simp( (AstMapping *) astCmpMap( sm, lin, 1, " " ) );
   }

   head( "simp_outunit_differs" );
   {
      AstSplineMap *ou = astCopy( smi );
      astSetI( ou, "OutUnit", 1 );
      astSetI( ou, "InvNiter", 2 );
      simp( (AstMapping *) astCmpMap( sm, ou, 1, " " ) );
   }

   /* The SplineMaps are shared with the CmpMap: what the simplification
      leaves in their Invert attributes, and what the CmpMap then gives. */
   head( "simp_inverted_cmpmap" );
   {
      AstSplineMap *a = cubic();
      AstSplineMap *b = cubic();
      astInvert( b );
      cmp = astCmpMap( a, b, 1, " " );
      astInvert( cmp );
      tran( (AstMapping *) cmp, 1, pt, 1 );
      printf( "Invert a %d test %d b %d test %d\n", astGetI( a, "Invert" ),
              astTest( a, "Invert" ), astGetI( b, "Invert" ), astTest( b, "Invert" ) );
      simp( (AstMapping *) cmp );
      printf( "Invert a %d test %d b %d test %d\n", astGetI( a, "Invert" ),
              astTest( a, "Invert" ), astGetI( b, "Invert" ), astTest( b, "Invert" ) );
      tran( (AstMapping *) cmp, 1, pt, 1 );
   }
   head( "simp_cmpmap_attrs" );
   {
      AstSplineMap *a = cubic();
      AstSplineMap *b = cubic();
      astInvert( b );
      cmp = astCmpMap( a, b, 1, " " );
      simp( (AstMapping *) cmp );
      printf( "Invert a %d test %d b %d test %d\n", astGetI( a, "Invert" ),
              astTest( a, "Invert" ), astGetI( b, "Invert" ), astTest( b, "Invert" ) );
      a = cubic();
      b = cubic();
      astInvert( b );
      cmp = astCmpMap( b, a, 1, " " );
      simp( (AstMapping *) cmp );
      printf( "Invert b %d test %d a %d test %d\n", astGetI( b, "Invert" ),
              astTest( b, "Invert" ), astGetI( a, "Invert" ), astTest( a, "Invert" ) );
   }

   head( "equal" );
   equal( "copy", (AstObject *) sm, astCopy( sm ) );
   equal( "same values", (AstObject *) sm, (AstObject *) other );
   equal( "inverted", (AstObject *) sm, (AstObject *) smi );
   {
      AstSplineMap *twice = astCopy( smi );
      astInvert( twice );
      equal( "inverted twice", (AstObject *) sm, (AstObject *) twice );
      astSet( other, "OutUnit=1, InvNiter=2, InvTol=0.5" );
      equal( "attributes differ", (AstObject *) sm, (AstObject *) other );
      equal( "different", (AstObject *) sm, (AstObject *) linear() );
      equal( "unitmap", (AstObject *) sm, (AstObject *) astUnitMap( 2, " " ) );
   }
   {
      double cu[ CUBIC_NX * CUBIC_NY ], cv[ CUBIC_NX * CUBIC_NY ], tx[ CUBIC_NX + 4 ];
      memcpy( cu, cubic_cu, sizeof cu );
      memcpy( cv, cubic_cv, sizeof cv );
      memcpy( tx, cubic_tx, sizeof tx );
      cu[ 7 ] += 1.0e-13;
      equal( "coefficient within tolerance", (AstObject *) sm,
             (AstObject *) astSplineMap( 4, 4, CUBIC_NX, CUBIC_NY, cubic_tx, cubic_ty, cu, cv, " " ) );
      cu[ 7 ] += 1.0e-9;
      equal( "coefficient beyond tolerance", (AstObject *) sm,
             (AstObject *) astSplineMap( 4, 4, CUBIC_NX, CUBIC_NY, cubic_tx, cubic_ty, cu, cv, " " ) );
      tx[ 4 ] = 1.6;
      equal( "knot", (AstObject *) sm,
             (AstObject *) astSplineMap( 4, 4, CUBIC_NX, CUBIC_NY, tx, cubic_ty, cubic_cu, cubic_cv, " " ) );
   }
}

static void load_cases( void ) {
   head( "load_roundtrip" );
   {
      AstSplineMap *sm = cubic();
      astSet( sm, "InvNiter=9, InvTol=1.0E-9, OutUnit=1" );
      astInvert( sm );
      mark_simple( (AstMapping *) sm );
      char *text = astToString( sm );
      AstObject *back = astFromString( text );
      if( !failed() ) {
         show( back );
         issimple( "loaded", (AstMapping *) back );
         equal( "loaded", back, (AstObject *) sm );
         attrs( (AstSplineMap *) back );
      }
      text = astFree( text );
   }
   head( "load_defaults" );
   {
      AstObject *o = astFromString( " Begin SplineMap\n    Nin = 2\n IsA Mapping\n"
                                    "    KX = 1\n    KY = 1\n    NX = 1\n    NY = 1\n"
                                    "    TX1 = 0\n    TX2 = 1\n    TY1 = 0\n    TY2 = 2\n"
                                    "    CU1 = 4\n End SplineMap\n" );
      if( !failed() ) {
         double in[] = { 0.5, 0.5 };
         show( o );
         attrs( (AstSplineMap *) o );
         tran( (AstMapping *) o, 1, in, 1 );
      }
   }
}

static void fits_cases( void ) {
   AstFrameSet *fs;

   head( "fits_lsst2_tight" );
   fs = (AstFrameSet *) read_lsst2();
   fits_write( (AstObject *) fs, 1.0e-4, 0 );

   head( "fits_lsst2_default" );
   fits_write( (AstObject *) fs, 0.0, 0 );

   head( "fits_lsst2_wrapped" );
   {
      AstFrame *detector = astFrame( 2, "Ident=detector" );
      AstFrameSet *outer = astFrameSet( detector, " " );
      int sky;
      astAddFrame( outer, AST__BASE, fs, astSkyFrame( " " ) );
      sky = astGetI( outer, "Nframe" );
      astAddFrame( outer, AST__BASE, astShiftMap( 2, (double[]){ 1.0, 1.0 }, " " ),
                   astFrame( 2, "Domain=GRID" ) );
      astSetI( outer, "Base", astGetI( outer, "Nframe" ) );
      astSetI( outer, "Current", sky );
      failed();
      fits_write( (AstObject *) outer, 1.0e-4, 1 );
   }

   head( "fits_lsst2_alternate" );
   {
      AstFrameSet *alt = (AstFrameSet *) read_lsst2();
      int sky = astGetI( alt, "Nframe" );
      astAddFrame( alt, AST__BASE, astUnitMap( 2, " " ), astFrame( 2, "Domain=MYALT,Ident=A" ) );
      astSetI( alt, "Current", sky );
      failed();
      fits_write( (AstObject *) alt, 0.0, 0 );
      fits_write( (AstObject *) alt, 1.0e-4, 0 );
   }
}

#ifdef PR104
/* Positions within the knots that the splines do not cover, which the
   pinned C evaluates from bad values combined arithmetically along X, or
   from coefficients and knots beyond its arrays along Y; built only
   against the hardening PR's library (-DPR104), which gives the default
   value there. */
static void open_knot_cases( void ) {
   AstSplineMap *sm;

   /* Knots along X not repeated at the ends, as in tran_open_knots_x,
      at fractional y. */
   head( "pr_open_knots_x" );
   {
      double tx[ 5 ] = { 0.0, 1.0, 2.0, 3.0, 4.0 };
      double ty[ 4 ] = { 0.0, 0.0, 1.0, 1.0 };
      double cu[ 6 ] = { 1.0, 1.0, 2.0, 2.0, 3.0, 3.0 };
      double cv[ 6 ] = { 0.0, 1.0, 0.0, 1.0, 0.0, 1.0 };
      double in[] = { 0.5, 0.5, 0.5, 3.5, 0.0, 4.0, 2.0, 1.0, 3.0,
                      0.1, 0.3, 0.7, 0.3, 0.7, 0.3, 0.3, 0.6, 0.6 };
      double inv[] = { 0.4, 3.6, 2.5, 1.0, 3.0,
                       0.3, 0.3, 0.3, 0.7, 0.7 };
      sm = astSplineMap( 2, 2, 3, 2, tx, ty, cu, cv, " " );
      tran( (AstMapping *) sm, 9, in, 1 );
      tran( (AstMapping *) sm, 5, inv, 0 );
      rate( (AstMapping *) sm, 0.5, 0.3, 1, 1 );
      rate( (AstMapping *) sm, 0.5, 0.3, 2, 2 );
      astSetI( sm, "OutUnit", 1 );
      tran( (AstMapping *) sm, 9, in, 1 );
      tran( (AstMapping *) sm, 5, inv, 0 );
      rate( (AstMapping *) sm, 0.5, 0.3, 1, 1 );
      rate( (AstMapping *) sm, 0.5, 0.3, 2, 2 );
   }

   /* Knots along Y not repeated at the ends: the spline of order 2 with
      3 coefficients covers y from 1 to 3 of the knots' 0 to 4; y = 3 is
      the upper limit of what it covers but not of the knots. */
   head( "pr_open_knots_y" );
   {
      double tx[ 4 ] = { 0.0, 0.0, 4.0, 4.0 };
      double ty[ 5 ] = { 0.0, 1.0, 2.0, 3.0, 4.0 };
      double cu[ 6 ] = { 0.0, 0.0, 0.0, 4.0, 4.0, 4.0 };
      double cv[ 6 ] = { 1.0, 2.0, 3.0, 1.0, 2.0, 3.0 };
      double in[] = { 2.0, 2.0, 2.0, 2.0, 2.0, 2.0, 2.0, 0.0, 4.0, 4.0, 2.0,
                      0.5, 1.0, 2.0, 2.5, 3.0, 3.5, 4.0, 2.0, 2.0, 3.0, 5.0 };
      double inv[] = { 2.0, 2.0, 2.0, 1.0, 4.0,
                       2.0, 2.5, 0.5, 2.9999, 3.0 };
      sm = astSplineMap( 2, 2, 2, 3, tx, ty, cu, cv, " " );
      tran( (AstMapping *) sm, 11, in, 1 );
      tran( (AstMapping *) sm, 5, inv, 0 );
      rate( (AstMapping *) sm, 2.0, 3.0, 2, 2 );
      rate( (AstMapping *) sm, 2.0, 0.5, 2, 2 );
      astSetI( sm, "OutUnit", 1 );
      tran( (AstMapping *) sm, 11, in, 1 );
      tran( (AstMapping *) sm, 5, inv, 0 );
      rate( (AstMapping *) sm, 2.0, 3.0, 2, 2 );
      rate( (AstMapping *) sm, 2.0, 0.5, 2, 2 );
   }
}
#endif

int main( void ) {
   setvbuf( stdout, NULL, _IONBF, 0 );
   astBegin;
   class_cases();
   transform_cases();
   accessor_cases();
   simplify_cases();
   load_cases();
   fits_cases();
#ifdef PR104
   open_knot_cases();
#endif
   astEnd;
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11
 * probes.sh source: path
 * probes.sh stderr: merged
 * probes.sh output: splinemap_probe.json build-ast-o3
 * probes.sh output: splinemap_probe_nocontract.json build-ast-nofma
 * probes.sh output: splinemap_probe_pr104.json build-ast-nofma -DPR104
 */
