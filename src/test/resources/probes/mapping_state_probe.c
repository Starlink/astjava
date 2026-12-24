/* What the C library writes for Mappings whose state a merge or a constructor changes: the
   records of simplification on the components of a TranMap, a RateMap and a CmpMap; the Ident of a
   MatrixMap a ZoomMap is merged into; the entries of a PermMap that
   name no coordinate; a Mapping with no inputs; and a MatrixMap with infinite elements.  Then the
   messages for a Mapping that does not fit a FrameSet, a zoom factor of zero, and a value that
   cannot be appended to a KeyMap entry. */
#include <math.h>
#include <stdio.h>
#include <string.h>
#include "ast.h"

static void sink( const char *line ) {
   printf( "%s\n", line );
}

static void dump( const char *name, void *obj ) {
   AstChannel *ch = astChannel( NULL, sink, " " );
   printf( "== %s\n", name );
   astWrite( ch, (AstObject *) obj );
   astAnnul( ch );
}

/* The dump of "map", and that of its simplification. */
static void simp( const char *name, void *map ) {
   char buf[ 100 ];
   dump( name, map );
   sprintf( buf, "%s_simplified", name );
   dump( buf, astSimplify( map ) );
}

static void putErr( int status, const char *message ) {
   (void) status;
   if( !strstr( message, "Error in routine" ) ) printf( "%s\n", message );
}

static void failed( int *status ) {
   printf( "status %d\n", *status );
   astClearStatus;
}

int main( void ) {
   int status = 0;
   double con = 2.5, diag[ 2 ] = { 2.0, 4.0 }, full[ 4 ] = { 1.0, 2.0, 3.0, 4.0 };
   double inf[ 4 ] = { INFINITY, 1.0, -1.0, 2.0 }, infdiag[ 2 ] = { -INFINITY, 2.0 };
   int in3[ 2 ] = { 3, 1 }, out4[ 2 ] = { -1, 4 }, in4[ 1 ] = { 4 }, out12[ 3 ] = { 1, 2, -1 };
   int none[ 1 ] = { 0 }, outc[ 1 ] = { -1 };
   AstMapping *m;
   AstFrameSet *fs;
   AstKeyMap *km;
   AstMatrixMap *mm;
   AstZoomMap *zm;

   astWatch( &status );
   astBegin;

   simp( "tranmap_unreduced", astTranMap( astZoomMap( 1, 6.0, " " ), astZoomMap( 1, 7.0, " " ), " " ) );
   simp( "tranmap_first_reduced",
         astTranMap( astCmpMap( astZoomMap( 1, 2.0, " " ), astZoomMap( 1, 3.0, " " ), 1, " " ),
                     astZoomMap( 1, 7.0, " " ), " " ) );
   simp( "tranmap_second_reduced",
         astTranMap( astZoomMap( 1, 7.0, " " ),
                     astCmpMap( astZoomMap( 1, 2.0, " " ), astZoomMap( 1, 3.0, " " ), 1, " " ), " " ) );
   simp( "tranmap_in_parallel",
         astCmpMap( astTranMap( astZoomMap( 1, 6.0, " " ), astZoomMap( 1, 7.0, " " ), " " ),
                    astPcdMap( 0.2, (double[]){ 0.0, 0.0 }, " " ), 0, " " ) );
   simp( "ratemap", astRateMap( astZoomMap( 2, 6.0, " " ), 1, 1, " " ) );

   mm = astMatrixMap( 2, 2, 0, full, "Ident=mtx" );
   simp( "matrix_then_zoom", astCmpMap( mm, astZoomMap( 2, 3.0, " " ), 1, " " ) );
   mm = astMatrixMap( 2, 2, 0, full, "Ident=mtx,Invert=1" );
   simp( "inverted_matrix_then_zoom", astCmpMap( mm, astZoomMap( 2, 3.0, " " ), 1, " " ) );
   mm = astMatrixMap( 2, 2, 1, diag, "Ident=mtx" );
   m = astSimplify( mm );
   simp( "simplified_diagonal_then_zoom", astCmpMap( m, astZoomMap( 2, 3.0, " " ), 1, " " ) );

   dump( "permmap_missing", astPermMap( 2, in3, 2, out4, &con, " " ) );
   dump( "permmap_missing_inverted", astPermMap( 1, in4, 3, out12, &con, "Invert=1" ) );
   dump( "permmap_no_inputs", astPermMap( 0, none, 1, outc, &con, " " ) );

   dump( "matrix_infinite", astMatrixMap( 2, 2, 0, inf, " " ) );
   dump( "matrix_infinite_diagonal", astMatrixMap( 2, 2, 1, infdiag, " " ) );

   astSetPutErr( putErr );
   fs = astFrameSet( astFrame( 2, " " ), " " );
   if( !astOK ) return 1;
   printf( "== addframe_inputs\n" );
   astAddFrame( fs, 1, astZoomMap( 1, 2.0, " " ), astFrame( 1, " " ) );
   failed( &status );
   printf( "== addframe_outputs\n" );
   astAddFrame( fs, 1, astZoomMap( 2, 2.0, " " ), astFrame( 1, " " ) );
   failed( &status );
   printf( "== zoom_zero\n" );
   zm = astZoomMap( 1, 0.0, " " );
   failed( &status );
   printf( "== zoom_set_zero\n" );
   zm = astZoomMap( 1, 2.0, " " );
   astSetD( zm, "Zoom", 0.0 );
   failed( &status );
   printf( "== failed_append\n" );
   km = astKeyMap( " " );
   astMapPut0C( km, "S", "text", NULL );
   astMapPutElemA( km, "S", 1, astKeyMap( " " ) );
   failed( &status );
   printf( "length %d\n", astMapLength( km, "S" ) );
   astSetPutErr( NULL );

   astEnd;
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off
 * probes.sh source: name
 * probes.sh stderr: merged
 * probes.sh output: mapping_state_probe.out build-ast-nofma
 */
