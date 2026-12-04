/* polygon_box_overlap: region.c OverlapX and BndBaseMesh: the overlap of a Polygon of one vertex,
   which has no boundary mesh, with a PointList holding only the origin. With "circle" the
   PointList is replaced by the Circle of radius 1 about the vertex. */
#include <stdio.h>
#include <string.h>
#include "ast.h"
int main(int argc, char **argv){
  double vertex[2]={1.0,2.0}, origin[2]={0.0,0.0}, radius=1.0;
  AstFrame *f;
  AstRegion *p,*other;
  int r;
  astBegin;
  f=astFrame(2," ");
  p=(AstRegion*)astPolygon(f,1,1,vertex,NULL," ");
  if(argc > 1 && !strcmp(argv[1], "circle")) {
    other=(AstRegion*)astCircle(f,1,vertex,&radius,NULL," ");
  } else {
    other=(AstRegion*)astPointList(f,1,2,1,origin,NULL," ");
  }
  r=astOverlap(p,other);
  printf("overlap %d status %d\n", r, astStatus);
  astEnd; return 0;}
