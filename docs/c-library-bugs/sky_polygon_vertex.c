/* sky_polygon_vertex: polygon.c Transform and skyframe.c LineIncludes: a triangle round the north
   pole with its vertices at one latitude, tested at both poles. */
#include <stdio.h>
#include "ast.h"
int main(void){
  double v[6]={4.7,2.6,0.5,1.2,1.2,1.2};
  double x[2]={0.0,0.0}, y[2]={1.5707963267948966,-1.5707963267948966}, xo[2], yo[2];
  AstRegion *p;
  astBegin;
  p=(AstRegion*)astPolygon(astSkyFrame("System=ICRS"),3,3,v,NULL," ");
  astTran2(p,2,x,y,1,xo,yo);
  printf("north %d south %d\n", xo[0]!=AST__BAD, xo[1]!=AST__BAD);
  astEnd; return 0;}
