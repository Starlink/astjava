/* polygon_infinite_vertex: the Polygon (0, 0), (inf, 0), (0, 1), which astInitPolygon accepts.
   With no argument, polygon.c RegBaseMesh: the edges to the vertex at infinity have an infinite
   length, the number of mesh points per unit length is MeshSize over that total, zero, and the
   number of points on such an edge, 1 + (int)( inf*0 ), converts a NaN to int.  With the argument
   "dump", channel.c: a Channel writes the infinite value as "inf", which its reader refuses, so
   the dump cannot be read back. */
#include <math.h>
#include <stdio.h>
#include <string.h>
#include "ast.h"
static char text[ 20000 ];
static size_t pos;
static void sink( const char *line ) { strcat( text, line ); strcat( text, "\n" ); }
static const char *source( void ) {
  static char line[ 1000 ];
  size_t n;
  if( !text[ pos ] ) return NULL;
  n = strcspn( text + pos, "\n" );
  memcpy( line, text + pos, n );
  line[ n ] = 0;
  pos += n + 1;
  return line;
}
int main( int argc, char **argv ) {
  double v[ 6 ] = { 0.0, INFINITY, 0.0, 0.0, 0.0, 1.0 };
  AstRegion *p;
  AstChannel *ch;
  AstObject *back;
  int n = 0;
  astBegin;
  p = (AstRegion *) astPolygon( astFrame( 2, " " ), 3, 3, v, NULL, " " );
  if( argc > 1 && !strcmp( argv[ 1 ], "dump" ) ) {
    ch = astChannel( NULL, sink, " " );
    astWrite( ch, p );
    printf( "written: %s\n", strstr( text, "= inf" ) ? "with inf" : "without inf" );
    ch = astChannel( source, NULL, " " );
    back = astRead( ch );
    printf( "read back: %s status %d\n", back ? "an Object" : "nothing", astStatus );
  } else {
    astGetRegionMesh( p, 1, 0, 2, &n, NULL );
    printf( "mesh %d points status %d\n", n, astStatus );
  }
  astClearStatus;
  astEnd;
  return 0;
}
