/* plot3d_box_probe: the calls a Plot3D makes to the 3-D graphics when the
   corners of its graphics box are given the other way round on one or more
   axes. For each box and root corner it prints a line "== <six numbers>
   <root corner>" and then what grf3d_log.c writes for astGrid and astBorder.
   Run from the repository's root directory. */
#include <stdio.h>
#include <string.h>
#include "ast.h"
#include "grf3d_log.h"

int main( int argc, char **argv ) {
   static const float boxes[][ 6 ] = { { 1, -1, -1, -1, 1, 1 },
                                       { -1, 1, -1, 1, -1, 1 },
                                       { -1, -1, 1, 1, 1, -1 },
                                       { 1, 1, 1, -1, -1, -1 } };
   static const char *corners[] = { "LLL", "ULU" };
   const double bbox[ 6 ] = { 0.5, 0.5, 0.5, 155.5, 107.5, 1640.5 };
   int status = 0;
   char attr[ 400 ];
   if( argc != 2 ) return 1;
   astWatch( &status );
   astBegin;
   snprintf( attr, sizeof( attr ),
             "SourceFile=%s/programs/testplot3d/plot3d-test1.ast", argv[ 1 ] );
   AstObject *fs = astRead( astChannel( NULL, NULL, "%s", attr ) );
   for( size_t i = 0; i < sizeof( boxes )/sizeof( *boxes ); i++ ) {
      for( int j = 0; j < 2; j++ ) {
         const float *b = boxes[ i ];
         printf( "== %g %g %g %g %g %g %s\n", b[ 0 ], b[ 1 ], b[ 2 ], b[ 3 ],
                 b[ 4 ], b[ 5 ], corners[ j ] );
         fflush( stdout );
         astGrf3DLogInit( stdout );
         AstPlot3D *p = astPlot3D( (AstFrameSet *) fs, b, bbox, "RootCorner=%s",
                                   corners[ j ] );
         astGrid( p );
         astBorder( p );
         fflush( stdout );
         if( !astOK ) {
            printf( "status %d\n", status );
            astClearStatus;
         }
      }
   }
   astEnd;
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off -DHAVE_CONFIG_H
 * probes.sh source: name
 * probes.sh args: <fixtures>
 * probes.sh stderr: merged
 * probes.sh grf: log
 * probes.sh include: src
 * probes.sh compile: src/grf3d_log.c
 * probes.sh output: plot3d_box_probe.out build-ast-nofma
 */
