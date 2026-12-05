/* cmpregion_regtrace: cmpregion.c RegTrace and RegSplit, the protected methods a Plot uses to draw
   the outline of a Region.  Three cases:
   (1) "second": the OR of a Circle and a PointList, which cannot be traced.  RegTrace tests its
       first component twice, so it says the CmpRegion can be traced.
   (2) "unsplit": the AND of a sky Circle and a sky Box with System set to Galactic.  RegSplit
       cannot split it, returns it whole, and then maps it through the base to current Mapping, which
       it is already in the Frame of, so the Region it returns is not the CmpRegion.  The program
       prints the bounds of the CmpRegion and of the part.
   (3) "negated": the negated OR of two disjoint Circles, the area outside both.  RegSplit tests the
       Negated attribute of the components, not of the CmpRegion, so it returns the two Circles,
       which cover the area inside them; the program prints how many Regions it returns and whether
       the point (50, 50), outside both Circles and so inside the CmpRegion, is inside each. */
#include <stdio.h>
#include <string.h>
#include "ast.h"

extern int astRegTrace_( void *, int, double *, double **, int * );
extern void **astRegSplit_( void *, int *, int * );
extern void *astFree_( void *, int * );

static int status = 0;

static AstRegion *circle( double x, double y, double r ) {
   double c[ 2 ];
   c[ 0 ] = x;
   c[ 1 ] = y;
   return (AstRegion *) astCircle( astFrame( 2, " " ), 1, c, &r, NULL, " " );
}

static AstRegion *skycmp( int oper ) {
   double c[ 2 ] = { 1.0, 0.5 }, r = 0.1, p1[ 2 ] = { 1.05, 0.45 }, p2[ 2 ] = { 1.2, 0.55 };
   AstFrame *sky = (AstFrame *) astSkyFrame( "System=ICRS" );
   AstRegion *a = (AstRegion *) astCircle( sky, 1, c, &r, NULL, " " );
   AstRegion *b = (AstRegion *) astBox( sky, 1, p1, p2, NULL, " " );
   return (AstRegion *) astCmpRegion( a, b, oper, " " );
}

int main( void ) {
   int nlist, i;
   void **parts;
   astWatch( &status );
   astBegin;

   {
      double pts[ 4 ] = { 0.0, 1.0, 0.0, 1.0 };
      AstRegion *pl = (AstRegion *) astPointList( astFrame( 2, " " ), 2, 2, 2, pts, NULL, " " );
      AstRegion *cmp = (AstRegion *) astCmpRegion( circle( 1.0, 1.0, 1.0 ), pl, AST__OR, " " );
      printf( "second: RegTrace of a CmpRegion with a PointList component says %d (0 is right)\n",
              astRegTrace_( astMakePointer( cmp ), 0, NULL, NULL, &status ) );
   }

   {
      AstRegion *cmp = skycmp( AST__AND ), *part;
      double lb[ 2 ], ub[ 2 ], plb[ 2 ], pub[ 2 ];
      astSet( cmp, "System=Galactic" );
      parts = astRegSplit_( astMakePointer( cmp ), &nlist, &status );
      part = (AstRegion *) astMakeId_( parts[ 0 ], &status );
      astGetRegionBounds( cmp, lb, ub );
      astGetRegionBounds( part, plb, pub );
      printf( "unsplit: %d part; CmpRegion bounds %.6f %.6f %.6f %.6f; part bounds %.6f %.6f %.6f %.6f\n",
              nlist, lb[ 0 ], lb[ 1 ], ub[ 0 ], ub[ 1 ], plb[ 0 ], plb[ 1 ], pub[ 0 ], pub[ 1 ] );
      astFree_( parts, &status );
   }

   {
      AstRegion *cmp = (AstRegion *) astCmpRegion( circle( 3.0, 3.0, 1.5 ), circle( 7.0, 7.0, 1.5 ),
                                                   AST__OR, " " );
      double x = 50.0, y = 50.0, xo, yo;
      astNegate( cmp );
      astTran2( cmp, 1, &x, &y, 1, &xo, &yo );
      printf( "negated: (50,50) is inside the CmpRegion: %d\n", xo != AST__BAD );
      parts = astRegSplit_( astMakePointer( cmp ), &nlist, &status );
      printf( "negated: RegSplit returns %d Regions\n", nlist );
      for( i = 0; i < nlist; i++ ) {
         AstRegion *part = (AstRegion *) astMakeId_( parts[ i ], &status );
         astTran2( part, 1, &x, &y, 1, &xo, &yo );
         printf( "negated: (50,50) is inside part %d: %d\n", i, xo != AST__BAD );
      }
      astFree_( parts, &status );
   }
   astEnd;
   return status;
}
