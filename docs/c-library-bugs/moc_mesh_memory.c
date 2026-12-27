/* moc_mesh_memory: the boundary of a Moc with large cells and a high
   MaxOrder takes time and memory in proportion to 4 to the power of
   MaxOrder.  The boundary is found by dividing each cell that is not wholly
   inside the Moc into four, order by order (moc.c), and a cell is inside if
   other cells of the Moc meet it at each of its corners.  Corners are placed
   1E-5 of the width of their own cell inside it, but are taken to be the
   same if they are within a tenth of a cell at MaxOrder, so those of cells
   more than about 12 orders above that never meet and all are divided.

   The program finds the bounds of the whole sky but for one cell.  The
   highest MaxOrder is the argument, 18 by default. */
#include <stdio.h>
#include <stdlib.h>
#include <time.h>
#include <sys/resource.h>
#include "ast.h"

int main( int argc, char *argv[] ) {
   int highest = argc > 1 ? atoi( argv[ 1 ] ) : 18;
   int order;

   for( order = 12; order <= highest; order++ ) {
      AstMoc *moc;
      double lbnd[ 2 ], ubnd[ 2 ];
      struct rusage use;
      clock_t start = clock();

      astBegin;
      moc = astMoc( "MaxOrder=%d", order );
      astAddCell( moc, AST__AND, order, 0 );
      astGetRegionBounds( moc, lbnd, ubnd );
      getrusage( RUSAGE_SELF, &use );
#ifdef __APPLE__
      use.ru_maxrss /= 1024;
#endif
      printf( "MaxOrder %d: %d cells, %.2f s, %ld MB at most so far\n", order,
              astGetI( moc, "MocLength" ),
              (double) ( clock() - start )/CLOCKS_PER_SEC,
              use.ru_maxrss/1024 );
      astEnd;
   }
   printf( "status %d\n", astStatus );
   return 0;
}
