/* merge_invert: simplifying a CmpMap changes the Invert attribute of a
   component Mapping the caller holds.  The merge list of an inverted
   CmpMap applies each component with the opposite of its own Invert
   value.  SplineMap's MapMerge (splinemap.c) sets the nominated
   SplineMap's Invert attribute to the list's value and annuls its pointer
   without setting it back when the SplineMap cancels with its inverse;
   DssMap's MapMerge (dssmap.c) does the same to a WinMap it absorbs.  The
   list holds clones, so the caller's Mapping itself is changed.

   SplineMap: the inverse of the series CmpMap of a SplineMap and the
   inverse of an equal SplineMap b, simplified, leaves b with Invert 0.
   The SplineMap is u = 2x, v = 3y over the unit square
   (testsplinemap_c.c).

   DssMap: the inverse of the series CmpMap of an inverted DssMap and an
   inverted WinMap w, simplified, leaves w with Invert 0.  The DssMap is
   the plate solution of ast_tester's serialisation/c_dssmap.ast, with
   whole pixel offsets so that the WinMap can be absorbed. */
#include <stdio.h>
#include "ast.h"

static void show( const char *when, const char *name, AstMapping *m, double x, double y ) {
   double u, v;
   astTran2( m, 1, &x, &y, 1, &u, &v );
   printf( "%s: %s Invert %d, %s forward (%g, %g) -> (%g, %g)\n", when, name,
           astGetI( m, "Invert" ), name, x, y, u, v );
}

static const char *dssmap =
   " Begin DssMap\n"
   "    Nin = 2\n"
   " IsA Mapping\n"
   "    PltRA = 2.8272374655684112\n"
   "    PltDec = -1.0518122540502668\n"
   "    PltScl = 67.200000000000003\n"
   "    CNPix1 = 4200\n"
   "    CNPix2 = 4200\n"
   "    XPixSz = 25.263000000000002\n"
   "    YPixSz = 25.263000000000002\n"
   "    PPO1 = 0\n"
   "    PPO2 = 0\n"
   "    PPO3 = 105990.5119\n"
   "    PPO4 = 0\n"
   "    PPO5 = 0\n"
   "    PPO6 = 105990.5119\n"
   "    AMDX1 = 67.152600000000007\n"
   "    AMDX2 = 0.0051200000000000004\n"
   "    AMDX3 = -288.40899999999999\n"
   "    AMDX4 = -8.8400000000000001e-06\n"
   "    AMDX5 = -2.9300000000000001e-05\n"
   "    AMDX6 = 3.9099999999999998e-06\n"
   "    AMDX7 = -4.16e-06\n"
   "    AMDX8 = -9.7500000000000005e-10\n"
   "    AMDX9 = 3.2600000000000001e-10\n"
   "    AMDX10 = 7.78e-10\n"
   "    AMDX11 = 2.0700000000000001e-10\n"
   "    AMDX12 = 5.5500000000000001e-09\n"
   "    AMDX13 = 1.4899999999999999e-12\n"
   "    AMDX14 = 0\n"
   "    AMDX15 = 0\n"
   "    AMDX16 = 0\n"
   "    AMDX17 = 0\n"
   "    AMDX18 = 0\n"
   "    AMDX19 = 0\n"
   "    AMDY1 = 67.154200000000003\n"
   "    AMDY2 = -0.0038300000000000001\n"
   "    AMDY3 = 191.56200000000001\n"
   "    AMDY4 = -2.12e-05\n"
   "    AMDY5 = -2.9200000000000002e-05\n"
   "    AMDY6 = -9.4399999999999994e-06\n"
   "    AMDY7 = -4.1400000000000002e-06\n"
   "    AMDY8 = 6.6699999999999997e-10\n"
   "    AMDY9 = 6.9399999999999998e-10\n"
   "    AMDY10 = -2.0800000000000001e-10\n"
   "    AMDY11 = -1.2e-09\n"
   "    AMDY12 = 5.5599999999999998e-09\n"
   "    AMDY13 = 1.5000000000000001e-12\n"
   "    AMDY14 = 0\n"
   "    AMDY15 = 0\n"
   "    AMDY16 = 0\n"
   "    AMDY17 = 0\n"
   "    AMDY18 = 0\n"
   "    AMDY19 = 0\n"
   " End DssMap\n";

int main( void ) {
   int status = 0;
   double tk[ 4 ] = { 0.0, 0.0, 1.0, 1.0 };
   double cu[ 4 ] = { 0.0, 0.0, 2.0, 2.0 };
   double cv[ 4 ] = { 0.0, 3.0, 0.0, 3.0 };
   double ina[ 2 ] = { 0.0, 0.0 }, inb[ 2 ] = { 1.0, 1.0 };
   double outa[ 2 ] = { -0.5, -0.5 }, outb[ 2 ] = { 1.5, 1.5 };
   astWatch( &status );
   setvbuf( stdout, NULL, _IONBF, 0 );

   AstSplineMap *a = astSplineMap( 2, 2, 2, 2, tk, tk, cu, cv, " " );
   AstSplineMap *b = astSplineMap( 2, 2, 2, 2, tk, tk, cu, cv, " " );
   astInvert( b );
   AstCmpMap *cmp = astCmpMap( a, b, 1, " " );
   astInvert( cmp );
   show( "before", "b", (AstMapping *) b, 0.5, 0.6 );
   printf( "simplified class %s\n", astGetC( astSimplify( cmp ), "Class" ) );
   show( "after", "b", (AstMapping *) b, 0.5, 0.6 );

   AstMapping *d = (AstMapping *) astFromString( dssmap );
   AstWinMap *w = astWinMap( 2, ina, inb, outa, outb, " " );
   astInvert( d );
   astInvert( w );
   cmp = astCmpMap( d, w, 1, " " );
   astInvert( cmp );
   show( "before", "w", (AstMapping *) w, 1.0, 1.0 );
   printf( "simplified class %s\n", astGetC( astSimplify( cmp ), "Class" ) );
   show( "after", "w", (AstMapping *) w, 1.0, 1.0 );
   printf( "status %d\n", status );
   return 0;
}
