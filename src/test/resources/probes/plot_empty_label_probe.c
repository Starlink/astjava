/* The log of astGrid for a Plot of a plain 2-D Frame with Format(1)= (an empty format, so that the
 * numerical labels on axis 1 are empty).  C leaves the empty labels out, and stores no bounding
 * box for them. */
#include <stdio.h>
#include "ast.h"

void astGrfLogInit( FILE * );
void astGrfLogClose( void );

int main( void ) {
   float gbox[ 4 ] = { 0.1f, 0.1f, 0.9f, 0.9f };
   double pbox[ 4 ] = { 0.0, 0.0, 10.0, 10.0 };
   AstFrame *frame = astFrame( 2, "" );
   AstPlot *plot;
   astSet( frame, "Format(1)=" );
   plot = astPlot( frame, gbox, pbox, "" );
   printf( "== grid\n" );
   astGrfLogInit( stdout );
   astGrid( plot );
   astGrfLogClose();
   return astOK ? 0 : 1;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off
 * probes.sh source: name
 * probes.sh stderr: merged
 * probes.sh grf: log
 * probes.sh output: plot_empty_label_probe.out build-ast-nofma
 */
