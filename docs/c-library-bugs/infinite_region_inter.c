/* infinite_region_inter: Regions with a coordinate at infinity, which astInitBox and astInitCircle
   accept, reach AST__INTER, the status AST keeps for its own programming errors.  With no argument,
   box.c RegBaseMesh: the boundary mesh of the Box from (0, 0) to (inf, 1), whose length round its
   edges is not a number, so not greater than zero, reported as "Distance around box perimeter is
   zero (internal AST programming error)".  With "cannot", region.c Overlap: the overlap of that Box
   and the Circle of infinite radius about (0, 0), for which astBndBaseMesh finds no mesh ("cannot
   determine the overlap").  With "neither", region.c OverlapX: the overlap of that Box and the Box
   centred on (0, 0) with a corner at (inf, 1), neither of which has a mesh ("Neither of the two
   supplied Regions ... has a finite boundary"). */
#include <math.h>
#include <stdio.h>
#include <string.h>
#include "ast.h"
int main( int argc, char **argv ) {
  double lo[ 2 ] = { 0.0, 0.0 }, hi[ 2 ] = { INFINITY, 1.0 }, r = INFINITY;
  const char *what = argc > 1 ? argv[ 1 ] : "mesh";
  AstRegion *b, *c;
  int n = 0, ov = 0;
  astBegin;
  b = (AstRegion *) astBox( astFrame( 2, " " ), 1, lo, hi, NULL, " " );
  if( !strcmp( what, "cannot" ) ) {
    c = (AstRegion *) astCircle( astFrame( 2, " " ), 1, lo, &r, NULL, " " );
    ov = astOverlap( b, c );
    printf( "overlap %d status %d\n", ov, astStatus );
  } else if( !strcmp( what, "neither" ) ) {
    c = (AstRegion *) astBox( astFrame( 2, " " ), 0, lo, hi, NULL, " " );
    ov = astOverlap( b, c );
    printf( "overlap %d status %d\n", ov, astStatus );
  } else {
    astGetRegionMesh( b, 1, 0, 2, &n, NULL );
    printf( "mesh %d points status %d\n", n, astStatus );
  }
  astClearStatus;
  astEnd;
  return 0;
}
