/* pointlist_grid_growth: region.c RegBaseGrid and prism.c RegBaseMesh: the boundary mesh of the
   Prism of the PointList (1, 1), (2, 2) and the Interval 0 to 1, whose MeshSize is the argument
   (2000, the default of a Region of three axes, if none is given). The Prism's mesh needs a grid
   over the PointList, of MeshSize/4 points, whose Box grid grows to about (MeshSize/4)^3/4. */
#include <stdio.h>
#include <stdlib.h>
#include "ast.h"
int main(int argc, char **argv){
  double pts[4]={1.0,2.0,1.0,2.0}, lb=0.0, ub=1.0;
  int meshsize=argc > 1 ? atoi(argv[1]) : 2000, npoint=0;
  AstRegion *pl,*iv,*pr;
  astBegin;
  pl=(AstRegion*)astPointList(astFrame(2," "),2,2,2,pts,NULL," ");
  iv=(AstRegion*)astInterval(astFrame(1," "),&lb,&ub,NULL," ");
  pr=(AstRegion*)astPrism(pl,iv," ");
  astSetI(pr,"MeshSize",meshsize);
  astGetRegionMesh(pr,1,0,0,&npoint,NULL);
  printf("MeshSize %d mesh %d points status %d\n", meshsize, npoint, astStatus);
  astEnd; return 0;}
