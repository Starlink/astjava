/* skyaxis_infinite_angle: skyaxis.c AxisIn moves an angle by whole turns until it is within an
   interval.  An infinite angle, or a finite one so large that a turn does not change it, never
   gets there, so a Box in a SkyFrame never returns from the transformation of such a position.
   With no argument the longitude is infinite; with the argument "large" it is 1e300.  The program
   stops itself after 5 seconds. */
#include <math.h>
#include <signal.h>
#include <stdio.h>
#include <string.h>
#include <unistd.h>
#include "ast.h"
static void stop( int sig ) {
  static const char text[] = "still in astTran2 after 5 seconds\n";
  (void) sig;
  (void) !write( 1, text, sizeof( text ) - 1 );
  _exit( 1 );
}
int main( int argc, char **argv ) {
  double lo[ 2 ] = { 0.0, 0.0 }, hi[ 2 ] = { 1.0, 1.0 };
  double x = argc > 1 && !strcmp( argv[ 1 ], "large" ) ? 1.0e300 : INFINITY;
  double y = 0.5, xo = 0.0, yo = 0.0;
  AstBox *box;
  astBegin;
  box = astBox( astSkyFrame( " " ), 1, lo, hi, NULL, " " );
  signal( SIGALRM, stop );
  alarm( 5 );
  astTran2( box, 1, &x, &y, 1, &xo, &yo );
  printf( "inside %d status %d\n", xo != AST__BAD, astStatus );
  astEnd;
  return 0;
}
