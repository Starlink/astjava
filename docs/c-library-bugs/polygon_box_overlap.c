/* polygon_box_overlap: region.c OverlapX and BndBaseMesh: the overlap of a Polygon of one vertex,
   which has no boundary mesh, with a PointList holding only the origin. With "circle" the
   PointList is replaced by the Circle of radius 1 about the vertex. With "cmpregion" the overlap is
   that of a triangle and the union of the outsides of an Interval with a missing limit and of a Box,
   and with "simplify" the union of those three is simplified. */
#include <stdio.h>
#include <string.h>
#include "ast.h"
int main(int argc, char **argv){
  double vertex[2]={1.0,2.0}, origin[2]={0.0,0.0}, radius=1.0;
  AstFrame *f;
  double lbnd[2]={-3.0,-3.0}, ubnd[2]={AST__BAD,-1.0}, centre[2]={0.5,1.0}, corner[2]={1.0,1.5};
  double triangle[6]={0.0,1.0,0.0, 0.0,0.0,1.0};
  AstObject *simple;
  AstRegion *p,*other;
  int r;
  astBegin;
  f=astFrame(2," ");
  if(argc > 1 && strcmp(argv[1], "circle")) {
    p=(AstRegion*)astInterval(f,lbnd,ubnd,NULL," ");
    astNegate(p);
    other=(AstRegion*)astBox(f,0,centre,corner,NULL," ");
    astNegate(other);
    p=(AstRegion*)astCmpRegion(p,other,AST__OR," ");
    other=(AstRegion*)astPolygon(f,3,3,triangle,NULL," ");
    if(!strcmp(argv[1], "simplify")) {
      astNegate(other);
      simple=astSimplify(astCmpRegion(p,other,AST__OR," "));
      printf("simplified %s status %d\n", simple ? astGetC(simple,"Class") : "null", astStatus);
      return 0;
    }
    r=astOverlap(p,other);
    printf("overlap %d status %d\n", r, astStatus);
    return 0;
  }
  p=(AstRegion*)astPolygon(f,1,1,vertex,NULL," ");
  if(argc > 1 && !strcmp(argv[1], "circle")) {
    other=(AstRegion*)astCircle(f,1,vertex,&radius,NULL," ");
  } else {
    other=(AstRegion*)astPointList(f,1,2,1,origin,NULL," ");
  }
  r=astOverlap(p,other);
  printf("overlap %d status %d\n", r, astStatus);
  astEnd; return 0;}
