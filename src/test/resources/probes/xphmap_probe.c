/* xphmap_probe -- XphMap behaviour of the pinned C library that the
 * xphmap oracle and the fixtures do not hold.
 *
 * XphMap has no public constructor, so every XphMap is read from a dump.
 * The probe prints: the dump of an XphMap of each projection type, of an
 * inverted one and of one whose Type is given in lower case with trailing
 * spaces; the error a Type that is no projection name gives; the
 * IsLinear attribute of each type; astEqual of XphMaps that differ in
 * order, type and Invert attribute; the simplification of a series CmpMap
 * of an XphMap and an inverted copy of it (with the Invert attributes of
 * both before and after), of an XphMap and an uninverted copy, of XphMaps
 * of different orders and types, of the same XphMap twice (the CmpMap
 * holding one object), of the same XphMap twice with the second
 * application inverted, of an XphMap and an inverted copy in parallel,
 * and of three XphMaps in series, with the transformation of a few
 * points through the CmpMap and through its simplification; and the
 * error a dump whose Order and Type are both unusable gives.
 *
 * Each case starts with a line "== <name>"; error reports, which the error
 * module writes to standard error, are merged in order (stdout unbuffered).
 * The arithmetic of xphmap.c that reaches the values printed here is
 * additions and subtractions of whole and half numbers, with no
 * multiplications, so a compiler's multiply-add contraction cannot change
 * it.  The probe is built from the repository root, so that the error
 * reports name it by its path, against the C library at 51123135 with the
 * recipe at the end of this file, which tools/probes.sh follows; it is
 * linked with the library's static archives:
 *   cc -std=c11 -I<build> -o xphmap_probe
 *      src/test/resources/probes/xphmap_probe.c <build>/libast.a
 *      <build>/libast_pal.a <build>/libast_err.a <build>/libast_grf3d.a
 *      <build>/libast_grf_2.0.a <build>/libast_grf_3.2.a
 *      <build>/libast_grf_5.6.a <build>/libast_cminpack.a -lyaml -lm
 * and run as ./xphmap_probe > xphmap_probe.txt 2>&1; the output, with
 * trailing white space removed from every line, is stored as the "output"
 * string of xphmap_probe.json, since the dumps hold C's item names, which
 * the spelling check rejects.  The same output comes from the unoptimised
 * build, the build with the compiler's default flags and the build with
 * -ffp-contract=off.
 */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "ast.h"

#define NPT 6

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

static AstMapping *load( int order, const char *type ) {
   char dump[ 256 ];
   snprintf( dump, sizeof dump, " Begin XphMap\n    Nin = 2\n IsA Mapping\n"
             "    Order = %d\n    Type = \"%s\"\n End XphMap\n", order, type );
   return astFromString( dump );
}

static void invert_attrs( const char *when, AstMapping *p, AstMapping *q ) {
   printf( "%s p %d set %d q %d set %d\n", when, astGetI( p, "Invert" ),
           astTest( p, "Invert" ), astGetI( q, "Invert" ), astTest( q, "Invert" ) );
}

/* Points over the order 1 layout, in and out of the used area. */
static const double xin[ NPT ] = { 1.0, 3.0, 4.25, 6.5, 9.0, 0.5 };
static const double yin[ NPT ] = { 4.0, 2.5, 6.75, 7.0, 9.5, 0.5 };

static void tran( const char *label, AstMapping *map ) {
   double x[ NPT ], y[ NPT ];
   int i;
   astTran2( map, NPT, xin, yin, 1, x, y );
   if( failed() ) return;
   for( i = 0; i < NPT; i++ ) {
      printf( "%s %.17g %.17g -> %.17g %.17g\n", label, xin[ i ], yin[ i ], x[ i ], y[ i ] );
   }
}

/* Simplifies cmp, printing the class of the result and the transformation
   of the points through the CmpMap and through the result. */
static void simplify( AstMapping *cmp ) {
   AstMapping *simp = astSimplify( cmp );
   if( failed() ) return;
   printf( "class %s\n", astGetC( simp, "Class" ) );
   tran( "cmp", cmp );
   tran( "simp", simp );
   simp = astAnnul( simp );
}

int main( void ) {
   int status = 0, k;
   const char *types[] = { "HPX0", "HPX12", "XPHN", "XPHS" };
   AstMapping *a, *b, *c, *cmp, *cmp2;

   astWatch( &status );
   setvbuf( stdout, NULL, _IONBF, 0 );

   for( k = 0; k < 4; k++ ) {
      char name[ 32 ];
      snprintf( name, sizeof name, "dump_%s", types[ k ] );
      head( name );
      a = load( k == 0 ? 0 : 3 + k, types[ k ] );
      astShow( a );
      printf( "IsLinear %d\n", astGetI( a, "IsLinear" ) );
      failed();
      a = astAnnul( a );
   }

   head( "dump_inverted" );
   a = load( 2, "XPHS" );
   astInvert( a );
   astShow( a );
   a = astAnnul( a );

   head( "dump_default" );
   a = astFromString( " Begin XphMap\n    Nin = 2\n IsA Mapping\n End XphMap\n" );
   if( !failed() ) {
      astShow( a );
      a = astAnnul( a );
   }

   head( "type_case" );
   a = load( 3, "xphn  " );
   if( !failed() ) {
      astShow( a );
      a = astAnnul( a );
   }

   head( "type_unknown" );
   a = load( 3, "XPHQ" );
   failed();

   head( "equal" );
   a = load( 3, "XPHN" );
   b = load( 3, "XPHN" );
   printf( "same %d\n", astEqual( a, b ) );
   c = load( 4, "XPHN" );
   printf( "order %d\n", astEqual( a, c ) );
   c = astAnnul( c );
   c = load( 3, "XPHS" );
   printf( "type %d\n", astEqual( a, c ) );
   c = astAnnul( c );
   astInvert( b );
   printf( "inverted %d\n", astEqual( a, b ) );
   astInvert( a );
   printf( "both inverted %d\n", astEqual( a, b ) );
   a = astAnnul( a );
   b = astAnnul( b );

   head( "cancel" );
   a = load( 1, "XPHN" );
   b = load( 1, "XPHN" );
   astInvert( b );
   cmp = (AstMapping *) astCmpMap( a, b, 1, " " );
   invert_attrs( "before", a, b );
   simplify( cmp );
   invert_attrs( "after", a, b );
   cmp = astAnnul( cmp );
   a = astAnnul( a );
   b = astAnnul( b );

   head( "cancel_inverse_first" );
   a = load( 1, "HPX0" );
   b = load( 1, "HPX0" );
   astInvert( a );
   cmp = (AstMapping *) astCmpMap( a, b, 1, " " );
   invert_attrs( "before", a, b );
   simplify( cmp );
   invert_attrs( "after", a, b );
   cmp = astAnnul( cmp );
   a = astAnnul( a );
   b = astAnnul( b );

   head( "no_cancel_same_direction" );
   a = load( 1, "XPHS" );
   b = load( 1, "XPHS" );
   cmp = (AstMapping *) astCmpMap( a, b, 1, " " );
   invert_attrs( "before", a, b );
   simplify( cmp );
   invert_attrs( "after", a, b );
   cmp = astAnnul( cmp );
   a = astAnnul( a );
   b = astAnnul( b );

   head( "no_cancel_orders" );
   a = load( 1, "XPHN" );
   b = load( 2, "XPHN" );
   astInvert( b );
   cmp = (AstMapping *) astCmpMap( a, b, 1, " " );
   simplify( cmp );
   cmp = astAnnul( cmp );
   a = astAnnul( a );
   b = astAnnul( b );

   head( "no_cancel_types" );
   a = load( 1, "XPHN" );
   b = load( 1, "XPHS" );
   astInvert( b );
   cmp = (AstMapping *) astCmpMap( a, b, 1, " " );
   simplify( cmp );
   cmp = astAnnul( cmp );
   a = astAnnul( a );
   b = astAnnul( b );

   head( "same_object_twice" );
   a = load( 1, "XPHN" );
   cmp = (AstMapping *) astCmpMap( a, a, 1, " " );
   simplify( cmp );
   printf( "after p %d set %d\n", astGetI( a, "Invert" ), astTest( a, "Invert" ) );
   cmp = astAnnul( cmp );
   a = astAnnul( a );

   head( "same_object_then_inverse" );
   a = load( 1, "XPHN" );
   /* A series CmpMap of the XphMap and an inverted CmpMap of it and a
      UnitMap, so that the list holds the one object twice with opposite
      Invert values. */
   c = (AstMapping *) astUnitMap( 2, " " );
   b = (AstMapping *) astCmpMap( a, c, 1, " " );
   c = astAnnul( c );
   astInvert( b );
   cmp = (AstMapping *) astCmpMap( a, b, 1, " " );
   simplify( cmp );
   printf( "after p %d set %d\n", astGetI( a, "Invert" ), astTest( a, "Invert" ) );
   cmp = astAnnul( cmp );
   b = astAnnul( b );
   a = astAnnul( a );

   head( "parallel" );
   a = load( 1, "XPHN" );
   b = load( 1, "XPHN" );
   astInvert( b );
   cmp = (AstMapping *) astCmpMap( a, b, 0, " " );
   cmp2 = astSimplify( cmp );
   if( !failed() ) {
      printf( "class %s nin %d\n", astGetC( cmp2, "Class" ), astGetI( cmp2, "Nin" ) );
      cmp2 = astAnnul( cmp2 );
   }
   cmp = astAnnul( cmp );
   a = astAnnul( a );
   b = astAnnul( b );

   head( "three_in_series" );
   a = load( 1, "XPHS" );
   b = load( 1, "XPHS" );
   c = load( 1, "HPX0" );
   astInvert( b );
   cmp2 = (AstMapping *) astCmpMap( a, b, 1, " " );
   cmp = (AstMapping *) astCmpMap( c, cmp2, 1, " " );
   simplify( cmp );
   cmp = astAnnul( cmp );
   cmp2 = astAnnul( cmp2 );
   a = astAnnul( a );
   b = astAnnul( b );
   c = astAnnul( c );

   head( "order_and_type_unusable" );
   a = load( 28, "XPHQ" );
   failed();

   return status;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11
 * probes.sh source: path
 * probes.sh stderr: merged
 * probes.sh output: xphmap_probe.json build-ast-nofma
 */
