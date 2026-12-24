/* Faults in what a YamlChan writes as ASDF.
 *
 * argv[ 1 ] names the case, one of those tested for in "main". The program
 * prints the document written, or how the FrameSet written and the one read
 * back transform a point. For "many-axes" argv[ 2 ] is the number of axes,
 * and for "shared-tranmap" the number of TranMaps. */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "ast.h"

static void sink( const char *line ) {
   if( line[ 0 ] != '#' && line[ 0 ] != '%' && line[ 0 ] != '-' ) puts( line );
}

static void quiet( const char *line ) {
   (void) line;
}

static char *text[ 200 ];
static int ntext;
static int next;

static void keep( const char *line ) {
   if( ntext < 200 ) text[ ntext++ ] = strcpy( malloc( strlen( line ) + 1 ), line );
}

static const char *kept( void ) {
   return next < ntext ? text[ next++ ] : NULL;
}

/* Write a FrameSet of "map" between "base" and a basic Frame, read it back
   and transform a point with both. */
static void round_trip( AstFrame *base, AstMapping *map, int forward ) {
   AstFrameSet *back;
   AstFrameSet *fs = astFrameSet( base, " " );
   double in[ 2 ] = { 0.3, 0.5 };
   double out[ 2 ] = { 0.0, 0.0 };
   int nin = astGetI( map, forward ? "Nin" : "Nout" );
   int nout = astGetI( map, forward ? "Nout" : "Nin" );

   astAddFrame( fs, AST__BASE, map, astFrame( astGetI( map, "Nout" ), "Domain=WORLD" ) );
   astTranN( fs, 1, nin, 1, in, forward, nout, 1, out );
   printf( "written:   (0.3, 0.5) -> (%.6g, %.6g)\n", out[ 0 ], out[ 1 ] );
   astWrite( astYamlChan( NULL, keep, "YamlEncoding=ASDF" ), fs );
   back = astRead( astYamlChan( kept, NULL, " " ) );
   if( !back ) return;
   astTranN( back, 1, nin, 1, in, forward, nout, 1, out );
   printf( "read back: (0.3, 0.5) -> (%.6g, %.6g)\n", out[ 0 ], out[ 1 ] );
}

int main( int argc, char *argv[] ) {
   AstFrameSet *fs;
   AstMapping *map;
   const char *name = argc > 1 ? argv[ 1 ] : "";
   double in[ 2 ] = { 1.0, 2.0 };
   double out[ 2 ];
   double shift = 1.5;
   double *shifts;
   int i;
   int inperm[ 3 ] = { 2, 1, 2 };
   int naxes;
   int outperm[ 2 ] = { 2, 1 };

   if( !strcmp( name, "same-mapping" ) ) {
      map = (AstMapping *) astShiftMap( 1, &shift, " " );
      map = (AstMapping *) astTranMap( map, map, " " );
      astTran1( map, 2, in, 1, out );
      printf( "forward: 1 -> %g\n", out[ 0 ] );
      astWrite( astYamlChan( NULL, sink, "YamlEncoding=ASDF" ), map );
   } else if( !strcmp( name, "wcs-name" ) ) {
      fs = astFrameSet( astFrame( 1, "Domain=PIXEL" ), "ID=myid,Ident=myident" );
      astWrite( astYamlChan( NULL, sink, "YamlEncoding=ASDF" ), fs );
      astWrite( astYamlChan( NULL, sink, "YamlEncoding=ASDF,PreserveName=1" ), fs );
   } else if( !strcmp( name, "proxy" ) ) {
      map = (AstMapping *) astPermMap( 3, inperm, 2, outperm, NULL, " " );
      astWrite( astYamlChan( NULL, sink, "YamlEncoding=ASDF" ), map );
      astSetProxy( map, &shift );
      astWrite( astYamlChan( NULL, sink, "YamlEncoding=ASDF" ), map );
      map = (AstMapping *) astCmpMap( astShiftMap( 1, &shift, " " ), astZoomMap( 1, 2.0, " " ), 1, " " );
      astSetProxy( map, &shift );
      astWrite( astYamlChan( NULL, quiet, "YamlEncoding=ASDF" ), map );
      printf( "Proxy of the CmpMap %s\n", astGetProxy( map ) == &shift ? "kept" : "overwritten" );
   } else if( !strcmp( name, "many-axes" ) ) {
      naxes = argc > 2 ? atoi( argv[ 2 ] ) : 65536;
      shifts = malloc( naxes*sizeof( *shifts ) );
      for( i = 0; i < naxes; i++ ) shifts[ i ] = i + 1.0;
      i = astWrite( astYamlChan( NULL, quiet, "YamlEncoding=ASDF" ), astShiftMap( naxes, shifts, " " ) );
      printf( "%d axes: %d written\n", naxes, i );
      free( shifts );
   } else if( !strcmp( name, "inverse-in-degrees" ) ) {
      double shifts2[ 2 ] = { 0.5, 2.0 };
      map = (AstMapping *) astTranMap( astWcsMap( 2, AST__TAN, 1, 2, " " ), astShiftMap( 2, shifts2, " " ), " " );
      round_trip( astFrame( 2, "Domain=PIXEL" ), map, 0 );
   } else if( !strcmp( name, "named-scaling" ) ) {
      map = (AstMapping *) astCmpMap( astZoomMap( 2, AST__DD2R, " " ), astZoomMap( 2, 3.0, " " ), 1, " " );
      round_trip( (AstFrame *) astSkyFrame( " " ), map, 1 );
   } else if( !strcmp( name, "affine-axes" ) ) {
      double matrix[ 6 ] = { 1.0, 2.0, 3.0, 4.0, 5.0, 6.0 };
      double shifts2[ 2 ] = { 0.1, 10.0 };
      map = (AstMapping *) astMatrixMap( 3, 2, 0, matrix, " " );
      fs = (AstFrameSet *) astCmpMap( map, astShiftMap( 2, shifts2, " " ), 1, " " );
      astInvert( map );
      printf( "Nin %d\n", astGetI( fs, "Nin" ) );
      astWrite( astYamlChan( NULL, sink, "YamlEncoding=ASDF" ), fs );
   } else if( !strcmp( name, "unwritable-inverse" ) ) {
      double lut[ 4 ] = { 0.0, 1.0, 4.0, 9.0 };
      AstLutMap *lutmap = astLutMap( 4, lut, 0.0, 1.0, " " );
      AstMapping *pair = (AstMapping *) astCmpMap( lutmap, lutmap, 0, " " );
      i = astWrite( astYamlChan( NULL, sink, "YamlEncoding=ASDF" ),
                    astTranMap( astWcsMap( 2, AST__TAN, 1, 2, " " ), pair, " " ) );
      printf( "WcsMap: %d written, status %d\n", i, astStatus );
      pair = (AstMapping *) astCmpMap( pair, lutmap, 0, " " );
      map = (AstMapping *) astTranMap( astSphMap( " " ), astCmpMap( pair, astSphMap( " " ), 1, " " ), " " );
      i = astWrite( astYamlChan( NULL, sink, "YamlEncoding=ASDF" ), map );
      printf( "SphMap: %d written\n", i );
   } else if( !strcmp( name, "empty-output" ) ) {
      double coeffs[ 6 ] = { 1.0, 2.0, 1.0, 2.0, 2.0, 2.0 };
      double lbnd = -1.0;
      double ubnd = 2.0;
      map = (AstMapping *) astChebyMap( 1, 2, 2, coeffs, 0, NULL, &lbnd, &ubnd, NULL, NULL, " " );
      round_trip( astFrame( 1, "Domain=PIXEL" ), map, 1 );
   } else if( !strcmp( name, "bad-element" ) ) {
      double matrix[ 4 ] = { 1.0, AST__BAD, 0.0, 1.0 };
      map = (AstMapping *) astMatrixMap( 2, 2, 0, matrix, " " );
      astWrite( astYamlChan( NULL, sink, "YamlEncoding=ASDF" ), map );
      round_trip( (AstFrame *) astSkyFrame( " " ), map, 1 );
      fs = astFrameSet( astFrame( 2, "Domain=PIXEL" ), " " );
      astAddFrame( fs, AST__BASE, map, astSkyFrame( " " ) );
      astWrite( astYamlChan( NULL, sink, "YamlEncoding=ASDF" ), fs );
   } else if( !strcmp( name, "shared-tranmap" ) ) {
      map = (AstMapping *) astShiftMap( 1, &shift, " " );
      for( i = argc > 2 ? atoi( argv[ 2 ] ) : 24; i > 0; i-- ) {
         map = (AstMapping *) astTranMap( map, map, " " );
      }
      printf( "%d written\n", astWrite( astYamlChan( NULL, quiet, "YamlEncoding=ASDF" ), map ) );
   } else {
      return 1;
   }
   printf( "status %d\n", astStatus );
   return 0;
}
