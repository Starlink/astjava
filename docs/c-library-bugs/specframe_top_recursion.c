/* specframe_top_recursion: specframe.c and timeframe.c SetAttrib, frame.c SetAttrib: a Top,
   Bottom or Direction given without an axis index, with a value that is not a number, on a
   SpecFrame or TimeFrame. With "time" the TimeFrame is used. */
#include <stdio.h>
#include <string.h>
#include "ast.h"
int main(int argc, char **argv){
  AstFrame *f;
  astBegin;
  if(argc > 1 && !strcmp(argv[1], "time")) {
    f=(AstFrame*)astTimeFrame("System=MJD");
  } else {
    f=(AstFrame*)astSpecFrame("System=FREQ");
  }
  astSet(f,"Top=high");
  printf("set status %d\n", astStatus);
  astEnd; return 0;}
