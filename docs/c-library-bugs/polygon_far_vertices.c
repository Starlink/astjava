/* polygon_far_vertices: polygon.c Cache and Polywidth, frame.c LineDef: a Polygon with vertices
   near 1e308, whose long edge has an infinite length. */
#include <stdio.h>
#include "ast.h"
int main(void){
  double v[6]={0.0,1.0E308,0.0,0.0,0.0,1.0E308};
  double x[5]={1.0,50.0,0.0,-1.0,0.1}, y[5]={2.0,50.0,0.0,-1.0,0.1}, xo[5], yo[5];
  AstRegion *p;
  int i;
  astBegin;
  p=(AstRegion*)astPolygon(astFrame(2," "),3,3,v,NULL," ");
  astTran2(p,5,x,y,1,xo,yo);
  printf("kept");
  for(i=0;i<5;i++) printf(" %d", xo[i]!=AST__BAD);
  printf(" status %d\n", astStatus);
  astEnd; return 0;}
