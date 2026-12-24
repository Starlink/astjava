/* What a FitsChan reads from a header in which one keyword at a time holds the
   bad value: the status of the read, the attributes the keywords set and two
   positions. FitsBadValueTest makes the same headers. */
#include <stdio.h>
#include <string.h>
#include "ast.h"

static const char *const base[] = {
   "WCSAXES =                    3", "CTYPE1  = 'RA---AZP'", "CTYPE2  = 'DEC--AZP'",
   "CTYPE3  = 'FREQ'", "CRPIX1  =                 12.0", "CRPIX2  =                 -4.0",
   "CRPIX3  =                  5.0", "CRVAL1  =                 40.0",
   "CRVAL2  =                 30.0", "CRVAL3  =                1.4E9",
   "CDELT1  =                -0.01", "CDELT2  =                 0.02",
   "CDELT3  =                1.0E6", "CUNIT3  = 'Hz'", "PC1_1   =                  0.9",
   "PC1_2   =                  0.1", "PC2_1   =                 -0.1",
   "PV2_1   =                  2.0", "PV2_2   =                 30.0",
   "LONPOLE =                170.0", "LATPOLE =                 20.0", "RADESYS = 'FK5'",
   "EQUINOX =               1990.0", "MJD-OBS =              52000.0",
   "MJD-AVG =              53000.0", "RESTFRQ =               1.42E9", "SPECSYS = 'LSRK'",
   "OBSGEO-X=           -5464487.8", "OBSGEO-Y=           -2492695.0",
   "OBSGEO-Z=            2151240.2", "DUT1    =                1.0E-6", NULL };

static const char *const keys[] = {
   "NONE", "CRPIX1", "CRPIX3", "CRVAL1", "CRVAL2", "CRVAL3", "CDELT1", "CDELT3", "PC1_1", "PC1_2",
   "PC2_1", "PV2_1", "PV2_2", "LONPOLE", "LATPOLE", "EQUINOX", "MJD-OBS", "MJD-AVG", "RESTFRQ",
   "RESTWAV", "OBSGEO-X", "OBSGEO-Z", "DUT1", "ZSOURCE", "SREF1", "AXREF3",
   "CRPIX4", "CRVAL4", "CRVAL1A", "CRPIX1A", "CRPIX5B", NULL };

static const char *const attribs[] = { "Epoch", "Equinox(1)", "RestFreq(3)", "Dut1", NULL };

static void run( const char *key ) {
   AstFitsChan *fc = astFitsChan( NULL, NULL, " " );
   AstObject *obj;
   char card[ 81 ];
   int found = 0;
   double in[ 8 ] = { 1.0, 20.0, 2.0, -3.0, 3.0, 9.0, 4.0, 5.0 };
   double out[ 6 ];
   char bad[ 81 ];

   printf( "== %s\n", key );
   sprintf( bad, "%-8s= -1.7976931348623157E+308", key );
   for( int i = 0; base[ i ]; i++ ) {
      strcpy( card, base[ i ] );
      if( !strncmp( card, bad, 8 ) ) {
         strcpy( card, bad );
         found = 1;
      }
      astPutFits( fc, card, 0 );
   }
   if( !found && strcmp( key, "NONE" ) ) astPutFits( fc, bad, 0 );
   astClear( fc, "Card" );
   obj = astRead( fc );
   printf( "status %d\n", astStatus );
   if( astOK && obj ) {
      printf( "Nframe %d\n", astGetI( obj, "Nframe" ) );
      printf( "Nin %d\n", astGetI( obj, "Nin" ) );
      printf( "ObsLon %s\n", astGetC( obj, "ObsLon" ) );
      printf( "ObsLat %s\n", astGetC( obj, "ObsLat" ) );
      for( int i = 0; attribs[ i ]; i++ ) {
         double v = astGetD( obj, attribs[ i ] );
         printf( "%s %.17g\n", attribs[ i ], v );
      }
      astTranN( obj, 2, astGetI( obj, "Nin" ), 2, in, 1, 3, 2, out );
      for( int i = 0; i < 6; i++ ) printf( "out %.17g\n", out[ i ] );
      if( !astOK ) printf( "error in the values\n" );
   } else {
      printf( "%s\n", obj ? "error" : "null" );
   }
   astClearStatus;
}

int main( void ) {
   int status = 0;
   astWatch( &status );
   for( int i = 0; keys[ i ]; i++ ) run( keys[ i ] );
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off
 * probes.sh source: name
 * probes.sh stderr: dropped
 * probes.sh output: fitschan_bad_value_probe.json build-ast-nofma
 */
