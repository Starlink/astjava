/* show_fits_probe.c: astShowFits on a FitsChan of an encoding whose read
 * consumes some of its cards, with the current card before and after. A '|'
 * marks the end of each line astShowFits writes, whose cards are padded with
 * blanks.
 */
#include <stdio.h>
#include <unistd.h>
#include "ast.h"

/* Calls astShowFits, and writes what it wrote with a '|' ending each line. */
static void show( AstFitsChan *fc ) {
   FILE *tmp = tmpfile();
   int c, out = dup( 1 );

   fflush( stdout );
   dup2( fileno( tmp ), 1 );
   astShowFits( fc );
   fflush( stdout );
   dup2( out, 1 );
   close( out );
   rewind( tmp );
   while( ( c = getc( tmp ) ) != EOF ) {
      if( c == '\n' ) putchar( '|' );
      putchar( c );
   }
   fclose( tmp );
}

int main( void ) {
   int status = 0;
   AstFitsChan *fc;
   static const char *cards[] = {
      "SIMPLE  =                    T / Standard FITS",
      "NAXIS   =                    2",
      "CTYPE1  = 'RA---TAN'",
      "CTYPE2  = 'DEC--TAN'",
      "CRVAL1  =                 10.0",
      "CRVAL2  =                 20.0",
      "CRPIX1  =                 50.5",
      "CRPIX2  =                 50.5",
      "CDELT1  =                 -0.1",
      "CDELT2  =                  0.1",
      "COMMENT an ordinary comment"
   };
   int i;

   astWatch( &status );
   fc = astFitsChan( NULL, NULL, " " );
   for( i = 0; i < 11; i++ ) astPutFits( fc, cards[ i ], 0 );
   astSetI( fc, "Card", 3 );
   show( fc );
   printf( "Card %d of %d\n", astGetI( fc, "Card" ), astGetI( fc, "Ncard" ) );
   astClear( fc, "Card" );
   printf( "%s\n", astGetC( astRead( fc ), "Class" ) );
   astSetI( fc, "Card", 2 );
   show( fc );
   printf( "Card %d of %d\n", astGetI( fc, "Card" ), astGetI( fc, "Ncard" ) );
   astEmptyFits( fc );
   show( fc );
   printf( "Card %d of %d\n", astGetI( fc, "Card" ), astGetI( fc, "Ncard" ) );
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off
 * probes.sh source: name
 * probes.sh stderr: dropped
 * probes.sh output: show_fits_probe.out build-ast-nofma
 */
