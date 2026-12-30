/* fitschan_read_fail_probe -- FITS headers whose read the pinned C library
 * refuses, and the status and messages it refuses them with.
 *
 * Each case reads, with astRead, the cards named, each given to astPutFits,
 * from a FitsChan made with the attributes named, and gives the class of the
 * Object read ("read"), "read none" if there is none, or the status of the
 * failure ("status"), after the messages C reports.
 *
 *   cd <where> <encoding>: a TAN header whose CD matrix has a card with no
 *       value, in the primary description or in alternate description B
 *       (fitschan.c GetValue, through WcsFcRead or SpecTrans).
 *   wcsaxes <value>: a TAN header given a WCSAXES card (GetWcsAxes).
 *   wcsaxesA: a TAN header with an alternate description A whose WCSAXESA
 *       is too large.
 *   lone <ctype> [full]: two linear axes and a third axis of the celestial
 *       CTYPE named, which has no partner, alone or with its CRVAL, CRPIX and
 *       CDELT (SpecTrans).
 *
 * Each case starts with a line "== <name>". C's error messages go to
 * standard error, with standard output unbuffered so that they fall within
 * their case. */
#include <stdio.h>
#include <string.h>
#include "ast.h"

#define NCARD( cards ) ( (int) ( sizeof( cards )/sizeof( cards[ 0 ] ) ) )

static void run( const char *name, const char *attrs, const char *cards[],
                 int ncard ) {
   AstFitsChan *fc;
   AstObject *obj;
   int i;

   astBegin;
   printf( "== %s\n", name );
   fc = astFitsChan( NULL, NULL, "%s", attrs );
   for( i = 0; i < ncard; i++ ) astPutFits( fc, cards[ i ], 0 );
   astClear( fc, "Card" );
   obj = astRead( fc );
   if( !astOK ) {
      printf( "status %d\n", astStatus );
      astClearStatus;
   } else if( !obj ) {
      printf( "read none\n" );
   } else {
      printf( "read %s\n", astGetC( obj, "Class" ) );
   }
   astEnd;
}

/* Reads a header as "run" does, and also gives the number of Frames read and
 * each card that is left in the FitsChan, warnings included.
 *
 *   wcsaxesA <value> [ignored]: a TAN header with an alternate description A
 *       whose WCSAXESA is not usable and whose CUNIT1A is not an angle, with
 *       IgnoreBadAlt set for "ignored" (WcsMapFrm, AddFrame).
 *   wcsaxes <value> units: the same with the primary description alone.
 *   observation <card>: a TAN header with a card that gives a detail of the
 *       observation (WcsFcRead).
 *   observation <telescope> <card>: the same with a TELESCOP card. */
static void run_cards( const char *name, int ignore,
                       const char *cards[], int ncard, const char *more[],
                       int nmore ) {
   AstFitsChan *fc;
   AstObject *obj;
   char card[ 81 ];
   int i;

   astBegin;
   printf( "== %s\n", name );
   fc = astFitsChan( NULL, NULL, "Warnings=BadVal BadUnit BadAlt,IgnoreBadAlt=%d",
                     ignore );
   for( i = 0; i < ncard; i++ ) astPutFits( fc, cards[ i ], 0 );
   for( i = 0; i < nmore; i++ ) astPutFits( fc, more[ i ], 0 );
   astClear( fc, "Card" );
   obj = astRead( fc );
   if( !astOK ) {
      printf( "status %d\n", astStatus );
      astClearStatus;
   } else if( !obj ) {
      printf( "read none\n" );
   } else {
      printf( "read %s %d\n", astGetC( obj, "Class" ),
              astGetI( obj, "Nframe" ) );
   }
   astClear( fc, "Card" );
   while( astFindFits( fc, "%f", card, 1 ) ) {
      printf( "card %.*s\n", (int) astChrLen( card ), card );
   }
   astEnd;
}

int main( void ) {
   const char *encodings[] = { " ", "Encoding=FITS-WCS", "Encoding=FITS-PC",
      "Encoding=FITS-IRAF", "Encoding=FITS-AIPS", "Encoding=FITS-AIPS++",
      "Encoding=FITS-CLASS" };
   const char *encname[] = { "default", "FITS-WCS", "FITS-PC", "FITS-IRAF",
      "FITS-AIPS", "FITS-AIPS++", "FITS-CLASS" };
   const char *cd_primary[] = {
      "NAXIS   =                    2",
      "NAXIS1  =                  100",
      "NAXIS2  =                  100",
      "CTYPE1  = 'RA---TAN'",
      "CTYPE2  = 'DEC--TAN'",
      "CRVAL1  =                 10.0",
      "CRVAL2  =                 20.0",
      "CRPIX1  =                 50.0",
      "CRPIX2  =                 50.0",
      "CD1_1   =               -0.001",
      "CD2_2   =" };
   const char *cd_alternate[] = {
      "NAXIS   =                    2",
      "NAXIS1  =                  100",
      "NAXIS2  =                  100",
      "CTYPE1  = 'RA---TAN'",
      "CTYPE2  = 'DEC--TAN'",
      "CRVAL1  =                 10.0",
      "CRVAL2  =                 20.0",
      "CRPIX1  =                 50.0",
      "CRPIX2  =                 50.0",
      "CDELT1  =               -0.001",
      "CDELT2  =                0.001",
      "CTYPE1B = 'GLON-TAN'",
      "CTYPE2B = 'GLAT-TAN'",
      "CRVAL1B =                 10.0",
      "CRVAL2B =                 20.0",
      "CRPIX1B =                 50.0",
      "CRPIX2B =                 50.0",
      "CD1_1B  =               -0.001",
      "CD2_1B  =",
      "CD2_2B  =                0.001" };
   const char *wcsaxes[] = { "2147483647", "1000", "1.0E300", "0", "-3",
      "999.6", "0.4", "100", "2", "1.6", "99" };
   const char *sky[] = {
      "CTYPE1  = 'RA---TAN'",
      "CTYPE2  = 'DEC--TAN'",
      "CRVAL1  =                180.0",
      "CRVAL2  =                 45.0",
      "CRPIX1  =                256.5",
      "CRPIX2  =                256.5",
      "CDELT1  =              -0.0003",
      "CDELT2  =               0.0003",
      NULL };
   const char *wcsaxes_alt[] = {
      "NAXIS   =                    2",
      "NAXIS1  =                  100",
      "NAXIS2  =                  100",
      "CTYPE1  = 'RA---TAN'",
      "CTYPE2  = 'DEC--TAN'",
      "CRVAL1  =                 10.0",
      "CRVAL2  =                 20.0",
      "CRPIX1  =                 50.0",
      "CRPIX2  =                 50.0",
      "CDELT1  =               -0.001",
      "CDELT2  =                0.001",
      "WCSAXESA=           2147483648",
      "CTYPE1A = 'GLON-TAN'",
      "CTYPE2A = 'GLAT-TAN'",
      "CRVAL1A =                 10.0",
      "CRVAL2A =                 20.0",
      "CRPIX1A =                 50.0",
      "CRPIX2A =                 50.0",
      "CDELT1A =               -0.001",
      "CDELT2A =                0.001" };
   const char *lone[] = {
      "CTYPE1  = 'XPOS'",
      "CTYPE2  = 'YPOS'",
      "CRVAL1  =                 10.0",
      "CRVAL2  =                 20.0",
      "CRPIX1  =                 50.0",
      "CRPIX2  =                100.0",
      "CDELT1  =                  1.0",
      "CDELT2  =                  1.0",
      NULL,
      "CRVAL3  =                  5.0",
      "CRPIX3  =                  1.0",
      "CDELT3  =                  1.0" };
   const int nlone = NCARD( lone ) - 4;
   const char *lonetype[] = { "DEC--GLS", "RA---GLS", "DEC--ATF", "RA---NCP",
      "DEC--NCP", "DEC--CAR", "RA---CAR", "DEC--ZPX", "RA---TNX",
      "DEC--TPV" };
   const char *observation[] = { "DUT1    =", "MJD-OBS =", "MJD-AVG =",
      "OBSGEO-X=", "OBSGEO-Y=", "OBSGEO-Z=", "TIMESYS =", "DTAI    =",
      "DUT1    = 'abc'", "MJD-OBS = 'FREQ-LSR'", "MJD-AVG = 'abc'",
      "OBSGEO-X= 'abc'", "OBSGEO-Z= 'abc'", "DTAI    = 'abc'",
      "MJD-OBS = '51234.5'" };
   char card[ 81 ];
   char name[ 100 ];
   int i;

   setvbuf( stdout, NULL, _IONBF, 0 );

   for( i = 0; i < NCARD( encodings ); i++ ) {
      sprintf( name, "cd primary %s", encname[ i ] );
      run( name, encodings[ i ], cd_primary, NCARD( cd_primary ) );
   }
   for( i = 0; i < NCARD( encodings ); i++ ) {
      sprintf( name, "cd alternate %s", encname[ i ] );
      run( name, encodings[ i ], cd_alternate, NCARD( cd_alternate ) );
   }

   for( i = 0; i < NCARD( wcsaxes ); i++ ) {
      sprintf( card, "WCSAXES = %s", wcsaxes[ i ] );
      sky[ NCARD( sky ) - 1 ] = card;
      sprintf( name, "wcsaxes %s", wcsaxes[ i ] );
      run( name, " ", sky, NCARD( sky ) );
   }
   run( "wcsaxesA", " ", wcsaxes_alt, NCARD( wcsaxes_alt ) );

   for( i = 0; i < NCARD( lonetype ); i++ ) {
      sprintf( card, "CTYPE3  = '%s'", lonetype[ i ] );
      lone[ nlone ] = card;
      sprintf( name, "lone %s", lonetype[ i ] );
      run( name, " ", lone, nlone + 1 );
      sprintf( name, "lone %s full", lonetype[ i ] );
      run( name, " ", lone, nlone + 4 );
   }

   for( i = 0; i < 2; i++ ) {
      const char *value = i ? "200" : "1000";
      const char *more[] = { card, "CUNIT1A = 'Jy'", "CTYPE1A = 'RA---TAN'",
         "CTYPE2A = 'DEC--TAN'", "CRVAL1A =                181.0",
         "CRVAL2A =                 45.0", "CRPIX1A =                256.5",
         "CRPIX2A =                256.5", "CDELT1A =              -0.0003",
         "CDELT2A =               0.0003" };
      const char *units[] = { card, "CUNIT1  = 'Jy'" };
      sprintf( card, "WCSAXESA= %s", value );
      sprintf( name, "wcsaxesA %s", value );
      run_cards( name, 0, sky, NCARD( sky ) - 1, more, NCARD( more ) );
      sprintf( name, "wcsaxesA %s ignored", value );
      run_cards( name, 1, sky, NCARD( sky ) - 1, more,
                 NCARD( more ) );
      sprintf( card, "WCSAXES = %s", value );
      sprintf( name, "wcsaxes %s units", value );
      run_cards( name, 0, sky, NCARD( sky ) - 1, units, NCARD( units ) );
   }
   for( i = 0; i < NCARD( observation ); i++ ) {
      sprintf( name, "observation %s", observation[ i ] );
      run_cards( name, 0, sky, NCARD( sky ) - 1, observation + i, 1 );
   }
   for( i = 0; i < 6; i++ ) {
      const char *telescope[] = { "JCMT", "UKIRT", "Keck I" };
      const char *more[] = { card, i % 2 ? "DTAI    = 'abc'" : "DTAI    =" };
      sprintf( card, "TELESCOP= '%s'", telescope[ i/2 ] );
      sprintf( name, "observation %s %s", telescope[ i/2 ], more[ 1 ] );
      run_cards( name, 0, sky, NCARD( sky ) - 1, more, NCARD( more ) );
   }
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off
 * probes.sh source: name
 * probes.sh stderr: merged
 * probes.sh output: fitschan_read_fail_probe.out build-ast-nofma
 */
