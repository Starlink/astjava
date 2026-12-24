/* Faults in what a YamlChan reads from ASDF documents.
 *
 * argv[ 1 ] names the document, one of those in "cases" below. The program
 * prints what a point or attribute of the FrameSet read comes to, or the
 * errors of the read. */
#include <stdio.h>
#include <string.h>
#include "ast.h"

#define NDARRAY "!core/ndarray-1.0.0 {data: "
#define TIME "!time/time-1.1.0 "
#define SKY( units, frame, attr ) "!<tag:stsci.edu:gwcs/celestial_frame-1.2.0> " \
   "{axis_physical_types: [pos.eq.ra, pos.eq.dec], unit: [" units "], " \
   "reference_frame: !<tag:astropy.org:astropy/coordinates/frames/" frame "> " \
   "{frame_attributes: {" attr "}}}"
#define PLAIN "!<tag:stsci.edu:gwcs/frame-1.2.0> {name: out}"
#define IDENTITY "!transform/identity-1.2.0 {n_dims: 2}"

static const struct {
   const char *name;
   const char *transform;
   const char *frame;
   const char *attrib;
} cases[] = {
   { "arcsec", IDENTITY, SKY( "arcsec, arcsec", "icrs-1.1.0", "" ), NULL },
   { "rad", IDENTITY, SKY( "rad, deg", "icrs-1.1.0", "" ), NULL },
   { "time-number", IDENTITY,
     SKY( "deg, deg", "fk5-1.0.0", "equinox: " TIME "{value: 2010.5, format: jyear, scale: tt}" ),
     "Equinox" },
   { "time-no-scale", IDENTITY,
     SKY( "deg, deg", "fk5-1.0.0", "equinox: " TIME "{value: '2010-01-01', format: iso}" ),
     "Equinox" },
   { "minor-version", "!transform/identity-1.9.0 {n_dims: 2}", PLAIN, NULL },
   { "wrong-length", IDENTITY,
     "!<tag:stsci.edu:gwcs/frame-1.2.0> {name: out, axes_names: [a, b, c], unit: [m, s]}", NULL },
   { "rotate3d", "!transform/rotate3d-1.3.0 {phi: 0.0, theta: 90.0, psi: 180.0}", PLAIN, NULL },
   { "ortho-window",
     "!transform/ortho_polynomial-1.0.0 {polynomial_type: chebyshev, coefficients: " NDARRAY
     "[0.0, 1.0]}, domain: [0.0, 10.0], window: [0.0, 1.0]}", PLAIN, NULL },
   { "ortho-legendre",
     "!transform/ortho_polynomial-1.0.0 {polynomial_type: legendre, coefficients: " NDARRAY
     "[0.0, 0.0, 1.0]}, domain: [-1.0, 1.0]}", PLAIN, NULL }
};

static char doc[ 16 ][ 1024 ];
static int next;

static const char *source( void ) {
   return doc[ next ][ 0 ] ? doc[ next++ ] : NULL;
}

int main( int argc, char *argv[] ) {
   static const char *step = "  - !<tag:stsci.edu:gwcs/step-1.3.0>";
   AstObject *obj;
   double in[ 2 ] = { 0.5, 0.5 };
   double out[ 2 ] = { 0.0, 0.0 };
   int i;
   int n = 0;

   for( i = 0; i < (int) ( sizeof( cases )/sizeof( cases[ 0 ] ) ); i++ ) {
      if( argc > 1 && !strcmp( argv[ 1 ], cases[ i ].name ) ) break;
   }
   if( i == (int) ( sizeof( cases )/sizeof( cases[ 0 ] ) ) ) return 1;

   strcpy( doc[ n++ ], "%YAML 1.1" );
   strcpy( doc[ n++ ], "%TAG ! tag:stsci.edu:asdf/" );
   strcpy( doc[ n++ ], "--- !core/asdf-1.1.0" );
   strcpy( doc[ n++ ], "wcs: !<tag:stsci.edu:gwcs/wcs-1.4.0>" );
   strcpy( doc[ n++ ], "  name: x" );
   strcpy( doc[ n++ ], "  steps:" );
   strcpy( doc[ n++ ], step );
   strcpy( doc[ n++ ], "    frame: !<tag:stsci.edu:gwcs/frame-1.2.0> {name: in}" );
   sprintf( doc[ n++ ], "    transform: %s", cases[ i ].transform );
   strcpy( doc[ n++ ], step );
   sprintf( doc[ n++ ], "    frame: %s", cases[ i ].frame );
   strcpy( doc[ n++ ], "    transform: null" );
   strcpy( doc[ n++ ], "..." );

   obj = astRead( astYamlChan( source, NULL, " " ) );
   if( astOK && cases[ i ].attrib ) {
      printf( "%s = %s\n", cases[ i ].attrib, astGetC( obj, cases[ i ].attrib ) );
   } else if( astOK ) {
      astTranN( obj, 1, astGetI( obj, "Nin" ), 1, in, 1, astGetI( obj, "Nout" ), 1, out );
      printf( "(0.5, 0.5) -> (%.17g, %.17g)\n", out[ 0 ], out[ 1 ] );
   }
   printf( "status %d\n", astStatus );
   return 0;
}
