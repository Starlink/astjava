/* region_mesh_circle_pars_probe.c: the points of astGetRegionMesh, on the
 * boundary and throughout the Region, and the values of astCirclePars.
 */
#include <stdio.h>
#include "ast.h"

#define MXPNT 2000
#define MXAX 3

static double pts[ MXAX*MXPNT ];

/* Write the points of a mesh, one to a line, or the error. */
static void mesh( const char *name, void *reg, int surface ) {
   int i, j, np = 0, naxes = astGetI( reg, "Naxes" );

   printf( "== %s %s\n", name, surface ? "surface" : "volume" );
   astGetRegionMesh( reg, surface, MXPNT, MXAX, &np, pts );
   if( !astOK ) {
      printf( "status %s\n", astStatus == AST__MBBNF ? "AST__MBBNF" : "other" );
      astClearStatus;
      return;
   }
   for( i = 0; i < np; i++ ) {
      for( j = 0; j < naxes; j++ ) printf( "%s%.17g", j ? " " : "", pts[ j*MXPNT + i ] );
      printf( "\n" );
   }
}

static void both( const char *name, void *reg ) {
   mesh( name, reg, 1 );
   mesh( name, reg, 0 );
}

/* Write the centre, radius and circumference point of a Circle. */
static void pars( const char *name, void *circle ) {
   double centre[ MXAX ], radius, p1[ MXAX ];
   int j, naxes = astGetI( circle, "Naxes" );

   astCirclePars( circle, centre, &radius, p1 );
   printf( "== %s\n", name );
   for( j = 0; j < naxes; j++ ) printf( "%s%.17g", j ? " " : "", centre[ j ] );
   printf( "\n%.17g\n", radius );
   for( j = 0; j < naxes; j++ ) printf( "%s%.17g", j ? " " : "", p1[ j ] );
   printf( "\n" );
}

int main( void ) {
   int status = 0;
   double lo[ 3 ] = { 1.0, 2.0, 3.0 }, hi[ 3 ] = { 3.0, 5.0, 7.0 };
   double cen[ 3 ] = { 1.0, 2.0, 3.0 }, sky[ 2 ] = { 0.0, 0.5 };
   double rad = 2.0, srad = 0.1, bad = AST__BAD, one = 1.0;
   AstCircle *circle, *scircle;

   astWatch( &status );
   astBegin;
   both( "box", astBox( astFrame( 2, " " ), 1, lo, hi, NULL, "MeshSize=20" ) );
   both( "box3", astBox( astFrame( 3, " " ), 1, lo, hi, NULL, "MeshSize=50" ) );
   circle = astCircle( astFrame( 2, " " ), 1, cen, &rad, NULL, "MeshSize=20" );
   scircle = astCircle( astSkyFrame( " " ), 1, sky, &srad, NULL, "MeshSize=20" );
   both( "sky_circle", scircle );
   both( "zoomed", astMapRegion( circle, astZoomMap( 2, 3.0, " " ), astFrame( 2, " " ) ) );
   both( "unbounded", astInterval( astFrame( 1, " " ), &bad, &one, NULL, " " ) );
   pars( "pars_2d", circle );
   pars( "pars_1d", astCircle( astFrame( 1, " " ), 1, cen, &rad, NULL, " " ) );
   pars( "pars_3d", astCircle( astFrame( 3, " " ), 1, cen, &rad, NULL, " " ) );
   pars( "pars_sky", scircle );
   astSetC( scircle, "System", "GALACTIC" );
   pars( "pars_remapped", scircle );
   both( "remapped", scircle );
   astNegate( circle );
   both( "negated", circle );
   pars( "pars_negated", circle );
   astEnd;
   return status;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off
 * probes.sh source: name
 * probes.sh stderr: dropped
 * probes.sh output: region_mesh_circle_pars_probe.out build-ast-nofma
 */
