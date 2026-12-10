/* polygon_vertex_ray: polygon.c Transform, frame.c LineCrossing: points on the line from a
   Polygon's reference point through a vertex, beyond the vertex, are counted as inside. The
   triangle and points are those of upstream docs/issues/2026-12-08-polygon-vertex-ray-crossing.md;
   the square's diagonal, whose arithmetic is exact, is classified correctly. */
#include <stdio.h>
#include "ast.h"
int main(void){
  const double v[6]={7.5,55.5,7.5,4.5,4.5,52.5};
  const double sq[8]={0.0,10.0,10.0,0.0,0.0,0.0,10.0,10.0};
  double px[6]={60.0,63.0,69.0,60.0,61.0,12.0}, py[6]={3.0,2.0,0.0,3.5,3.0,12.0}, tx[6], ty[6];
  AstRegion *tri, *square;
  int i;
  astBegin;
  tri=(AstRegion*)astPolygon(astFrame(2," "),3,3,v,NULL," ");
  square=(AstRegion*)astPolygon(astFrame(2," "),4,4,sq,NULL," ");
  astTran2(tri,5,px,py,1,tx,ty);
  printf("triangle kept");
  for(i=0;i<5;i++) printf(" %d", tx[i]!=AST__BAD);
  astTran2(square,1,px+5,py+5,1,tx+5,ty+5);
  printf("; square kept %d status %d\n", tx[5]!=AST__BAD, astStatus);
  astEnd; return 0;}
