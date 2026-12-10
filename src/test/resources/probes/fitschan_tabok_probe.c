/* fitschan_tabok_probe -- what the pinned C library writes, with the FITS-WCS
 * encoding, for one-axis FrameSets whose axis is described with -TAB or not
 * according to TabOK and ForceTab.
 *
 * Each case writes, with astWrite, a FrameSet whose base Frame has Domain
 * GRID to a FitsChan holding "NAXIS = 1" and "NAXIS1 = 100", made with the
 * attributes named, and gives the value astWrite returns ("written"), the
 * status, every card of the FitsChan, and for each table the FitsChan holds
 * its name, its rows, its columns and the cards of its header.
 *
 *   quadratic <c0> <c1> <c2> <attrs>: the world axis, of a Frame with Domain
 *       WORLD, is c0 + c1 p + c2 p^2 of the pixel axis p, a PolyMap with an
 *       iterative inverse (fitschan.c OtherAxes, LogAxis, IsMapTab1D).
 *   shift <domain> <attrs>: the world axis is the pixel axis plus 5, a
 *       ShiftMap, of a Frame with the Domain named, or none for "-".
 *
 * Each case starts with a line "== <name>". */
#include <stdio.h>
#include <string.h>
#include "ast.h"

static void run( const char *name, AstMapping *map, const char *domain,
                 const char *attrs ) {
   AstFitsChan *fc;
   AstFitsTable *table;
   AstFrame *pixel, *wcs;
   AstFrameSet *fs;
   AstKeyMap *tables;
   AstFitsChan *header;
   char card[ 81 ];
   const char *key;
   int i, icol, written;

   printf( "== %s\n", name );
   pixel = astFrame( 1, "Domain=GRID" );
   wcs = astFrame( 1, " " );
   if( strcmp( domain, "-" ) ) astSetC( wcs, "Domain", domain );
   fs = astFrameSet( pixel, " " );
   astAddFrame( fs, AST__BASE, map, wcs );
   fc = astFitsChan( NULL, NULL, "Encoding=FITS-WCS" );
   astPutFits( fc, "NAXIS   = 1", 0 );
   astPutFits( fc, "NAXIS1  = 100", 0 );
   if( strcmp( attrs, "-" ) ) astSet( fc, "%s", attrs );
   written = astWrite( fc, fs );
   printf( "written %d\n", written );
   printf( "status %d\n", astStatus );
   astClearStatus;
   astClear( fc, "Card" );
   while( astFindFits( fc, "%f", card, 1 ) ) printf( "card %s\n", card );
   tables = astGetTables( fc );
   if( tables ) {
      for( i = 0; i < astMapSize( tables ); i++ ) {
         key = astMapKey( tables, i );
         printf( "table %s\n", key );
         if( astMapGet0A( tables, key, &table ) ) {
            printf( "nrow %d\n", astGetI( table, "Nrow" ) );
            for( icol = 1; icol <= astGetI( table, "Ncolumn" ); icol++ ) {
               printf( "column %s\n", astColumnName( table, icol ) );
            }
            header = astGetTableHeader( table );
            astClear( header, "Card" );
            while( astFindFits( header, "%f", card, 1 ) ) {
               printf( "tcard %s\n", card );
            }
         }
      }
   } else {
      printf( "no tables\n" );
   }
}

static AstMapping *quadratic( double c0, double c1, double c2 ) {
   double coeffs[ 9 ];
   coeffs[ 0 ] = c0; coeffs[ 1 ] = 1; coeffs[ 2 ] = 0;
   coeffs[ 3 ] = c1; coeffs[ 4 ] = 1; coeffs[ 5 ] = 1;
   coeffs[ 6 ] = c2; coeffs[ 7 ] = 1; coeffs[ 8 ] = 2;
   return (AstMapping *) astPolyMap( 1, 1, 3, coeffs, 0, NULL,
                                     "IterInverse=1" );
}

int main( void ) {
   double shift[ 1 ] = { 5.0 };
   int status = 0;

   setvbuf( stdout, NULL, _IONBF, 0 );
   astWatch( &status );
   astBegin;
   run( "quadratic 10 1 1e-06 -", quadratic( 10, 1, 1e-6 ), "WORLD", "-" );
   run( "quadratic 10 1 0.01 -", quadratic( 10, 1, 0.01 ), "WORLD", "-" );
   run( "quadratic 10 1 0.01 TabOK=1", quadratic( 10, 1, 0.01 ), "WORLD",
        "TabOK=1" );
   run( "quadratic -25 0 0.01 -", quadratic( -25, 0, 0.01 ), "WORLD", "-" );
   run( "quadratic -25 0 0.01 TabOK=1", quadratic( -25, 0, 0.01 ), "WORLD",
        "TabOK=1" );
   run( "shift WORLD TabOK=1,ForceTab=1",
        (AstMapping *) astShiftMap( 1, shift, " " ), "WORLD",
        "TabOK=1,ForceTab=1" );
   run( "shift - TabOK=1,ForceTab=1",
        (AstMapping *) astShiftMap( 1, shift, " " ), "-",
        "TabOK=1,ForceTab=1" );
   run( "shift - ForceTab=1", (AstMapping *) astShiftMap( 1, shift, " " ),
        "-", "ForceTab=1" );
   astEnd;
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off
 * probes.sh source: name
 * probes.sh stderr: merged
 * probes.sh output: fitschan_tabok_probe.json build-ast-nofma
 */
