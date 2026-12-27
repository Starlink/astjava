/* moc_cell_boundary_probe -- the boundary of single HEALPix cells, in the
 * pinned C library.
 *
 * The Mapping from the grid of an HPX12 projection of the whole sky to ICRS
 * is made as GetHPX12FrameSet (moc.c) makes it, from public functions, but
 * for the WcsMap's LonCheck attribute, which only a description can set. For
 * each cell and number of points per edge, a line
 *    == points <order> <npix> <points per edge>
 * is followed by a line for each point, its RA and Dec: the points at equal
 * steps along the straight lines in the grid that join the corners of the
 * cell, which are taken 0.49999 of a cell from its centre, as MakeCorners
 * (moc.c) takes them, with each RA put in the range 0 to 2 PI. Then a line
 *    == mesh <order> <npix>
 * is followed by the boundary mesh of a Moc of that cell alone. */
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include "ast.h"

#define HALF 0.49999
#define PI 3.1415926535897932384626433832795028841971693993751
#define MAXPT 64

static AstMapping *gridmap( int order ) {
   double nppf = (double) ( 1 << order );
   double shift[ 2 ], matrix[ 4 ], m;
   AstMapping *map, *wm;

   shift[ 0 ] = shift[ 1 ] = -0.5*( 1.0 + 5*nppf );
   map = (AstMapping *) astShiftMap( 2, shift, " " );
   m = PI/( 4.0*nppf );
   matrix[ 0 ] = m;
   matrix[ 1 ] = m;
   matrix[ 2 ] = -m;
   matrix[ 3 ] = m;
   map = (AstMapping *) astCmpMap( map, astMatrixMap( 2, 2, 0, matrix, " " ), 1, " " );
   wm = (AstMapping *) astFromString(
      " Begin WcsMap\n Nin = 2\n IsA Mapping\n Type = \"HPX\"\n PVi_m = 0\n"
      " LonChk = 0\n PV1_3 = 180\n WcsAx1 = 1\n WcsAx2 = 2\n End WcsMap\n" );
   astInvert( wm );
   map = (AstMapping *) astCmpMap( map, wm, 1, " " );
   shift[ 0 ] = PI;
   shift[ 1 ] = 0.0;
   return (AstMapping *) astCmpMap( map, astShiftMap( 2, shift, " " ), 1, " " );
}

/* The one-based indices, in the grid, of a cell given by its nested index. */
static void cellxy( int order, long npix, long *ix, long *iy ) {
   long face = npix >> ( 2*order );
   long tx = 0, ty = 0, fx, fy;
   int i;
   for( i = 0; i < order; i++ ) {
      ty |= ( ( npix >> ( 2*i ) ) & 1 ) << i;
      tx |= ( ( npix >> ( 2*i + 1 ) ) & 1 ) << i;
   }
   tx = ( 1L << order ) - 1 - tx;
   if( face < 4 ) {
      fx = face;
      fy = face + 1;
   } else if( face < 8 ) {
      fx = fy = face - 4;
   } else {
      fx = face - 7;
      fy = face - 8;
   }
   *ix = tx + ( fx << order ) + 1;
   *iy = ty + ( fy << order ) + 1;
}

static void cell( int order, long npix ) {
   static const double dx[] = { -HALF, -HALF, HALF, HALF };
   static const double dy[] = { -HALF, HALF, HALF, -HALF };
   double gx[ MAXPT ], gy[ MAXPT ], ra[ MAXPT ], dec[ MAXPT ], mesh[ 2*MAXPT ];
   long ix, iy;
   int i, j, k, n, npoint;
   AstMoc *moc;

   cellxy( order, npix, &ix, &iy );
   for( n = 1; n <= 4; n += 3 ) {
      for( k = 0; k < 4; k++ ) {
         double x0 = ix + dx[ k ], y0 = iy + dy[ k ];
         double x1 = ix + dx[ ( k + 1 ) % 4 ], y1 = iy + dy[ ( k + 1 ) % 4 ];
         for( j = 0; j < n; j++ ) {
            double f = (double) j/(double) n;
            gx[ k*n + j ] = x0 + f*( x1 - x0 );
            gy[ k*n + j ] = y0 + f*( y1 - y0 );
         }
      }
      astTran2( gridmap( order ), 4*n, gx, gy, 1, ra, dec );
      printf( "== points %d %ld %d\n", order, npix, n );
      for( i = 0; i < 4*n; i++ ) {
         while( ra[ i ] >= 2*PI ) ra[ i ] -= 2*PI;
         while( ra[ i ] < 0.0 ) ra[ i ] += 2*PI;
         printf( "%.17g %.17g\n", ra[ i ], dec[ i ] );
      }
   }

   moc = astMoc( " " );
   astAddCell( moc, AST__OR, order, npix );
   astGetRegionMesh( moc, 1, MAXPT, 2, &npoint, mesh );
   printf( "== mesh %d %ld\n", order, npix );
   for( i = 0; i < npoint; i++ ) {
      printf( "%.17g %.17g\n", mesh[ i ], mesh[ MAXPT + i ] );
   }
}

int main( void ) {
   astBegin;
   cell( 0, 0 );
   cell( 0, 5 );
   cell( 0, 11 );
   cell( 4, 0 );
   cell( 4, 255 );
   cell( 4, 1234 );
   cell( 4, 2048 );
   cell( 4, 3071 );
   cell( 12, 0 );
   cell( 12, 16777215 );
   cell( 12, 150000000 );
   cell( 12, 201326591 );
   astEnd;
   return astOK ? 0 : 1;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11
 * probes.sh source: name
 * probes.sh stderr: merged
 * probes.sh output: moc_cell_boundary_probe.out build-ast-nofma
 */
