/* fits_write_faults MODE: read a small header, change the FrameSet and write
   it to an empty FitsChan.
     table         a spectrum with a curved axis is written as FITS-PC with
                   TabOK set: astWrite returns 0 but leaves a table behind
     sref          an offset SkyFrame for an image whose longitude axis is
                   FITS axis 2: SREF1 and SREF2 are exchanged
     conditioning  a CAR image at (0,0) changed from FK5 to FK4: an error,
                   where an image that cannot be described gives 0 */
#include <math.h>
#include <stdio.h>
#include <string.h>
#include "ast.h"

static const char *const spectrum[] = {
   "NAXIS   = 1", "NAXIS1  = 50", "CTYPE1  = 'FREQ'", "CRVAL1  = 1.42E9",
   "CRPIX1  = 10.0", "CDELT1  = 1.0E4", "CUNIT1  = 'Hz'",
   "RESTFRQ = 1420405752.0", "SPECSYS = 'LSRK'", NULL };
static const char *const rotated[] = {
   "NAXIS   = 2", "NAXIS1  = 100", "NAXIS2  = 80", "CTYPE1  = 'RA---TAN'",
   "CTYPE2  = 'DEC--TAN'", "CRVAL1  = 150.1", "CRVAL2  = 32.3",
   "CRPIX1  = 50.5", "CRPIX2  = 40.5", "CDELT1  = -0.01",
   "CDELT2  = 0.01", "LONPOLE = 90.0", NULL };
static const char *const car[] = {
   "NAXIS   = 2", "NAXIS1  = 100", "NAXIS2  = 80", "CTYPE1  = 'RA---CAR'",
   "CTYPE2  = 'DEC--CAR'", "CRVAL1  = 0.0", "CRVAL2  = 0.0",
   "CRPIX1  = 50.5", "CRPIX2  = 40.5", "CDELT1  = -0.01",
   "CDELT2  = 0.01", "RADESYS = 'FK5'", "EQUINOX = 2000.0", NULL };

/* A FitsChan holding the first "n" cards, or all of them if "n" is negative. */
static AstFitsChan *fill( const char *const *cards, int n, const char *enc ) {
   AstFitsChan *fc = astFitsChan( NULL, NULL, " " );
   for( int i = 0; cards[ i ] && i != n; i++ ) astPutFits( fc, cards[ i ], 0 );
   if( enc ) astSetC( fc, "Encoding", enc );
   astClear( fc, "Card" );
   return fc;
}

int main( int argc, char **argv ) {
   const char *mode = argc > 1 ? argv[ 1 ] : "";
   int status = 0;
   astWatch( &status );

   if( !strcmp( mode, "table" ) ) {
      AstFrameSet *fs = astRead( fill( spectrum, -1, NULL ) );
      double lut[ 50 ];
      for( int i = 0; i < 50; i++ ) {
         double f = i/49.0;
         lut[ i ] = 1.0 + 49.0*( f + 0.3*f*f )/1.3;
      }
      AstLutMap *map = astLutMap( 50, lut, 1.0, 1.0, " " );
      astInvert( map );
      astRemapFrame( fs, AST__BASE, map );
      AstFitsChan *out = fill( spectrum, 2, "FITS-PC" );
      astSetI( out, "TabOK", 1 );
      int before = astGetI( out, "Ncard" );
      int ret = astWrite( out, fs );
      AstKeyMap *tables = astGetTables( out );
      printf( "astWrite returns %d, status %d, new cards %d, tables %d\n", ret,
              status, astGetI( out, "Ncard" ) - before,
              tables ? astMapSize( tables ) : 0 );

   } else if( !strcmp( mode, "sref" ) ) {
      AstFrameSet *fs = astRead( fill( rotated, -1, NULL ) );
      double x[] = { 50.5, 10.0 }, y[] = { 40.5, 70.0 }, a[ 2 ], b[ 2 ];
      astTran2( fs, 2, x, y, 1, a, b );
      astSetD( fs, "SkyRef(1)", a[ 0 ] );
      astSetD( fs, "SkyRef(2)", b[ 0 ] );
      astSetC( fs, "SkyRefIs", "Origin" );
      AstFitsChan *out = fill( rotated, 3, "FITS-WCS" );
      printf( "SkyRef %.6f %.6f, astWrite returns %d\n", a[ 0 ], b[ 0 ],
              astWrite( out, fs ) );
      char card[ 81 ];
      astClear( out, "Card" );
      while( astFindFits( out, "%f", card, 1 ) ) {
         if( strstr( card, "SREF" ) || strstr( card, "CTYPE" ) )
            printf( "%s\n", card );
      }
      astTran2( fs, 2, x, y, 1, a, b );
      printf( "offsets written:   %.6f %.6f\n", a[ 1 ], b[ 1 ] );
      astClear( out, "Card" );
      AstFrameSet *back = astRead( out );
      astTran2( back, 2, x, y, 1, a, b );
      printf( "offsets read back: %.6f %.6f\n", a[ 1 ], b[ 1 ] );

   } else if( !strcmp( mode, "conditioning" ) ) {
      static const char *const systems[] = { "ICRS", "GALACTIC", "FK4" };
      for( int i = 0; i < 3; i++ ) {
         AstFrameSet *fs = astRead( fill( car, -1, NULL ) );
         astSetC( fs, "System", systems[ i ] );
         int ret = astWrite( fill( car, 3, "FITS-WCS" ), fs );
         printf( "%s: astWrite returns %d, status %d\n", systems[ i ], ret,
                 status );
         astClearStatus;
      }

   } else {
      fprintf( stderr, "usage: %s table|sref|conditioning\n", argv[ 0 ] );
      return 2;
   }
   return 0;
}
