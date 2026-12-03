/* pointlist_subset_overlap: region.c OverlapX and GetSubMesh: the overlap of a PointList and a
   PointList holding one of its two points. */
#include <stdio.h>
#include "ast.h"
int main(void){
  double two[4]={1.0,3.0,2.0,4.0}, one[2]={1.0,2.0};
  AstRegion *a,*b;
  int r;
  astBegin;
  a=(AstRegion*)astPointList(astFrame(2," "),2,2,2,two,NULL," ");
  b=(AstRegion*)astPointList(astFrame(2," "),1,2,1,one,NULL," ");
  r=astOverlap(a,b);
  printf("overlap %d status %d\n", r, astStatus);
  astEnd; return 0;}
