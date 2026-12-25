/* attribute_digits_probe -- the text the C library gives for the numerical
 * attributes of a SphMap, a PolyMap, a Region and a WcsMap, and for the
 * angles of the BadLat warning of a FitsChan, whose values need all of the
 * AST__DBL_DIG significant digits that C formats them with.
 *
 * After a line "== digits", each line is "<class> <attribute> <text from astGetC>", or "ASTWARN"
 * followed by the text of one of the warning's cards.
 *
 * Built against the C library at c0962e3d and run through tools/probes.sh. */
#include <stdio.h>
#include <string.h>
#include "ast.h"

static void show( void *obj, const char *attrib ) {
   printf( "%s %s ", astGetC( obj, "Class" ), attrib );
   printf( "%s\n", astGetC( obj, attrib ) );
}

int main( void ) {
   static const char *const cards[] = {
      "NAXIS   = 2", "NAXIS1  = 100", "NAXIS2  = 100", "CTYPE1  = 'RA---CAR'",
      "CTYPE2  = 'DEC--CAR'", "CRVAL1  = 10.1", "CRVAL2  = 95.3",
      "CRPIX1  = 50.5", "CRPIX2  = 50.5", "CDELT1  = -0.01",
      "CDELT2  = 0.01", "LONPOLE = 10.1", "LATPOLE = 77.7", NULL };
   double coeff[] = { 1.0, 1.0, 1.0 }, centre[] = { 0.0, 0.0 }, radius = 1.0;
   char card[ 81 ];
   int status = 0;

   astWatch( &status );
   printf( "== digits\n" );
   show( astSphMap( "PolarLong=0.1" ), "PolarLong" );
   show( astPolyMap( 1, 1, 1, coeff, 0, NULL, "TolInverse=1.1E-7" ), "TolInverse" );
   show( astCircle( astFrame( 2, " " ), 1, centre, &radius, NULL, "FillFactor=0.7" ),
         "FillFactor" );
   AstWcsMap *map = astWcsMap( 2, AST__SIN, 1, 2, "ProjP(1)=0.1,PV2_2=0.7" );
   show( map, "ProjP(1)" );
   show( map, "PV2_1" );
   show( map, "PV2_2" );
   show( map, "NatLat" );
   show( astWcsMap( 2, AST__CAR, 1, 2, "PV1_0=1,PV1_1=0.1,PV1_2=0.7" ), "NatLon" );

   AstFitsChan *fc = astFitsChan( NULL, NULL, "Warnings=BadLat" );
   for( int i = 0; cards[ i ]; i++ ) astPutFits( fc, cards[ i ], 0 );
   astClear( fc, "Card" );
   (void) astRead( fc );
   astClearStatus;
   astClear( fc, "Card" );
   while( astFindFits( fc, "ASTWARN", card, 1 ) ) {
      char *text = strchr( card, '\'' ) + 1;
      char *end = strrchr( card, '\'' );
      while( end > text && end[ -1 ] == ' ' ) end--;
      if( end > text ) printf( "ASTWARN %.*s\n", (int)( end - text ), text );
   }
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off
 * probes.sh source: name
 * probes.sh stderr: dropped
 * probes.sh output: attribute_digits_probe.out build-ast-nofma
 */
