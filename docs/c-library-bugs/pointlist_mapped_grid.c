/* pointlist_mapped_grid: a 2-D PointList mapped into a 1-D Frame with the
   protected astMapRegion (a PermMap dropping the second axis), so that its
   base Frame has more axes than its current Frame, asked for its interior
   grid (astGetRegionMesh, surface 0, which reaches RegBaseGrid and
   RegBaseBox). */
#include <stdio.h>
#include "ast.h"
AstRegion *astMapRegion_( AstRegion *, AstMapping *, AstFrame *, int * );
int main( void ) {
   double pts[ 4 ] = { 1.0, 3.0, 2.0, 4.0 }, con[ 1 ] = { 0.0 };
   int inperm[ 2 ] = { 1, -1 }, outperm[ 1 ] = { 1 };
   int np;
   AstRegion *r = (AstRegion *) astPointList( astFrame( 2, " " ), 2, 2, 2, pts, NULL, " " );
   AstMapping *pm = (AstMapping *) astPermMap( 2, inperm, 1, outperm, con, " " );
   AstRegion *m = astMakeId( astMapRegion_( astMakePointer( r ), astMakePointer( pm ),
                                            astMakePointer( astFrame( 1, " " ) ), astGetStatusPtr ) );
   setvbuf( stdout, NULL, _IONBF, 0 );
   printf( "%s Naxes %d\n", astGetC( m, "Class" ), astGetI( m, "Naxes" ) );
   astGetRegionMesh( m, 0, 0, 1, &np, NULL );
   printf( "grid points %d status %d\n", np, astStatus );
   return 0;
}
