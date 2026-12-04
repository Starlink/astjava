/* frameset_chain: frameset.c GetMapping and Span, cmpmap.c Transform: a FrameSet read from a
   dump whose NNODE nodes (default 50000) form a chain, each derived from the one before by a
   UnitMap, with a 1-axis Frame at the first node and another at the last. The dump is made in
   memory, read through a Channel and transformed from the first Frame to the last; the program
   prints how far it gets. With "cmpmap" before NNODE, it instead joins NNODE - 1 UnitMaps in
   series one at a time, as GetMapping joins the Mappings of the path, and transforms the CmpMap
   that gives. */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "ast.h"

static char **lines;
static int nline;
static int iline;

static void add( const char *text ) {
   lines[ nline ] = malloc( strlen( text ) + 1 );
   strcpy( lines[ nline++ ], text );
}

static const char *source( void ) {
   return iline < nline ? lines[ iline++ ] : NULL;
}

int main( int argc, char **argv ) {
   char buf[ 64 ];
   double in = 5.0, out = 0.0;
   int cmpmap = argc > 1 && !strcmp( argv[ 1 ], "cmpmap" );
   int k, nnode = argc > 1 + cmpmap ? atoi( argv[ 1 + cmpmap ] ) : 50000;
   setvbuf( stdout, NULL, _IOLBF, 0 );
   if( cmpmap ) {
      astBegin;
      AstMapping *map = (AstMapping *) astUnitMap( 1, " " );
      for( k = 3; k <= nnode; k++ ) {
         AstMapping *tmp = (AstMapping *) astCmpMap( map, astUnitMap( 1, " " ), 1, " " );
         map = astAnnul( map );
         map = tmp;
      }
      printf( "joined %d UnitMaps, status %d\n", nnode - 1, astStatus );
      astTran1( map, 1, &in, 1, &out );
      printf( "transformed %g to %g, status %d\n", in, out, astStatus );
      astEnd;
      return 0;
   }
   lines = malloc( sizeof( char * )*( 7*(size_t) nnode + 20 ) );
   add( " Begin FrameSet" );
   add( " IsA Mapping" );
   add( " IsA Frame" );
   add( " Nframe = 2" );
   add( " Base = 1" );
   add( " Currnt = 2" ); /* codespell:ignore currnt */
   snprintf( buf, sizeof( buf ), " Nnode = %d", nnode );
   add( buf );
   snprintf( buf, sizeof( buf ), " Nod2 = %d", nnode );
   add( buf );
   for( k = 2; k <= nnode; k++ ) {
      snprintf( buf, sizeof( buf ), " Lnk%d = %d", k, k - 1 );
      add( buf );
   }
   for( k = 1; k <= 2; k++ ) {
      snprintf( buf, sizeof( buf ), " Frm%d =", k );
      add( buf );
      add( " Begin Frame" );
      add( " Naxes = 1" );
      add( " End Frame" );
   }
   for( k = 2; k <= nnode; k++ ) {
      snprintf( buf, sizeof( buf ), " Map%d =", k );
      add( buf );
      add( " Begin UnitMap" );
      add( " Nin = 1" );
      add( " IsA Mapping" );
      add( " End UnitMap" );
   }
   add( " End FrameSet" );
   astBegin;
   AstChannel *ch = astChannel( source, NULL, " " );
   AstFrameSet *fs = astRead( ch );
   printf( "read a %s of %d nodes, status %d\n", fs ? astGetC( fs, "Class" ) : "nothing", nnode,
           astStatus );
   if( fs ) {
      astTran1( fs, 1, &in, 1, &out );
      printf( "transformed %g to %g, status %d\n", in, out, astStatus );
   }
   astEnd;
   return 0;
}
