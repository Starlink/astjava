/* plot_empty_label: astGrid of a Plot of a plain 2-D Frame with
 * Format(1)= (an empty format, so empty numerical labels on axis 1) reads
 * the extent of a label that was never measured.  Overlap (plot.c) calls
 * DrawText for each label; DrawText returns at once for empty text and leaves
 * the bounding box it was asked for, xbn and ybn, unset, and Overlap then
 * compares those uninitialised values with the boxes of the other labels.
 * The program prints the status, which is 0, and the log, which has no text
 * call for the empty labels; the read of uninitialised values shows only
 * under MemorySanitizer.
 *
 * usage: plot_empty_label [FORMAT]
 * FORMAT (default empty) is the value of Format(1).
 * build.sh: grf_log */
#include <stdio.h>
#include <stdlib.h>
#include "ast.h"

void astGrfLogInit( FILE * );
void astGrfLogClose( void );

int main( int argc, char **argv ) {
   float gbox[ 4 ] = { 0.1f, 0.1f, 0.9f, 0.9f };
   double pbox[ 4 ] = { 0.0, 0.0, 10.0, 10.0 };
   AstFrame *frame = astFrame( 2, "" );
   AstPlot *plot;
   FILE *log = tmpfile();
   int c;
   astSet( frame, "Format(1)=%s", argc > 1 ? argv[ 1 ] : "" );
   plot = astPlot( frame, gbox, pbox, "" );
   astGrfLogInit( log );
   astGrid( plot );
   astGrfLogClose();
   printf( "astGrid status %d\n", astStatus );
   rewind( log );
   while( ( c = fgetc( log ) ) != EOF ) putchar( c );
   return astOK ? 0 : 1;
}
