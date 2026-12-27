/* plot3d_faults: faults of Plot3D's own methods, chosen by an argument.
   index: the Plot that labels an axis is paired with the other Plot's axis.
   remove: removing a Frame before the pixel Frame uses the old pixel Frame.
   perm: permuting the axes updates the inner Plots before the Mapping.
   last: a Plot3D made from a Plot3D keeps the Domain of its last Frame.
   corner: an unusable RootCorner is reported without its text.
   suffix: a plane's suffix is taken out of the value of a setting.
   pixfrm: a dump whose PixFrm names no Frame is read. */
#include <stdio.h>
#include <string.h>
#include "ast.h"

static int status = 0;
static const float gbox[ 6 ] = { 0, 0, 0, 1, 1, 1 };
static const double bbox[ 6 ] = { 0.5, 0.5, 0.5, 100.5, 100.5, 100.5 };

/* Prints the lines of an object's dump that hold one of two keywords. */
static void lines( AstPlot3D *p, const char *key1, const char *key2 ) {
   char *text = astToString( p );
   char *line = strtok( text, "\n" );
   for( ; line; line = strtok( NULL, "\n" ) ) {
      if( strstr( line, key1 ) || strstr( line, key2 ) ) printf( "%s\n", line );
   }
   astFree( text );
}

static void index_fault( void ) {
   const double matrix[ 9 ] = { 1, 0, 0, 0, 1, 0.5, 0, 0.5, 1 };
   AstFrameSet *fs = astFrameSet( astFrame( 3, "Domain=PIX" ), " " );
   astAddFrame( fs, AST__BASE, astMatrixMap( 3, 3, 0, matrix, " " ),
                astFrame( 3, "Domain=WORLD" ) );
   lines( astPlot3D( fs, gbox, bbox, " " ), "AxPlY1", "AxInY1" );
}

static void remove_fault( void ) {
   AstPlot3D *p = astPlot3D( astFrame( 4, " " ), gbox, bbox, " " );
   printf( "%d Frames\n", astGetI( p, "Nframe" ) );
   astRemoveFrame( p, 2 );
   printf( "status %d\n", status );
   astClearStatus;
   printf( "%d Frames\n", astGetI( p, "Nframe" ) );
   lines( p, "PixFrm", "PixFrm" );
}

static void perm_fault( void ) {
   static const char *cards[] = {
      "NAXIS   = 3", "CTYPE1  = 'RA---TAN'", "CTYPE2  = 'DEC--TAN'",
      "CTYPE3  = 'FREQ    '", "CRVAL1  = 83.6", "CRVAL2  = 22.0",
      "CRVAL3  = 3.4E11", "CRPIX1  = 50.0", "CRPIX2  = 50.0", "CRPIX3  = 50.0",
      "CDELT1  = -0.01", "CDELT2  = 0.01", "CDELT3  = 1.0E6",
      "CUNIT1  = 'deg     '", "CUNIT2  = 'deg     '", "CUNIT3  = 'Hz      '" };
   const int perm[ 3 ] = { 2, 1, 3 };
   AstFitsChan *fc = astFitsChan( NULL, NULL, " " );
   for( size_t i = 0; i < sizeof( cards )/sizeof( *cards ); i++ ) {
      astPutFits( fc, cards[ i ], 0 );
   }
   astClear( fc, "Card" );
   AstPlot3D *p = astPlot3D( (AstFrameSet *) astRead( fc ), gbox, bbox, " " );
   astPermAxes( p, perm );
   char *after = astToString( p );
/* Clearing any attribute brings the inner Plots up to date. */
   astClear( p, "Title" );
   char *updated = astToString( p );
   printf( "status %d, the inner Plots were %s\n", status,
           strcmp( after, updated ) ? "out of date" : "up to date" );
   astFree( after );
   astFree( updated );
}

static void last_fault( void ) {
   AstPlot3D *p = astPlot3D( astFrame( 3, " " ), gbox, bbox, " " );
   astAddFrame( p, AST__CURRENT, astUnitMap( 3, " " ),
                astFrame( 3, "Domain=GRAPHICS" ) );
   AstPlot3D *q = astPlot3D( p, gbox, bbox, " " );
   for( int i = 1; i <= astGetI( q, "Nframe" ); i++ ) {
      AstFrame *f = astGetFrame( q, i );
      printf( "Frame %d: Domain '%s'\n", i, astGetC( f, "Domain" ) );
   }
}

static void corner_fault( void ) {
   AstPlot3D *p = astPlot3D( astFrame( 3, " " ), gbox, bbox, " " );
   astSet( p, "RootCorner=XYZ" );
   astClearStatus;
}

static void suffix_fault( void ) {
   AstPlot3D *p = astPlot3D( astFrame( 3, " " ), gbox, bbox, " " );
   astSet( p, "Title_XY=a_xy" );
   astClearStatus;
}

static void pixfrm_fault( void ) {
   AstPlot3D *p = astPlot3D( astFrame( 3, " " ), gbox, bbox, " " );
   char *text = astToString( p );
   *( strstr( text, "PixFrm = " ) + 9 ) = '9';
   p = astFromString( text );
   printf( "read with status %d and %d Frames\n", status, astGetI( p, "Nframe" ) );
   lines( p, "PixFrm", "PixFrm" );
   astSet( p, "Title=a" );
   printf( "status %d after astSet\n", status );
   astClearStatus;
   astFree( text );
}

int main( int argc, char **argv ) {
   const char *which = argc > 1 ? argv[ 1 ] : "index";
   astWatch( &status );
   astBegin;
   if( !strcmp( which, "index" ) ) index_fault();
   if( !strcmp( which, "remove" ) ) remove_fault();
   if( !strcmp( which, "perm" ) ) perm_fault();
   if( !strcmp( which, "last" ) ) last_fault();
   if( !strcmp( which, "corner" ) ) corner_fault();
   if( !strcmp( which, "suffix" ) ) suffix_fault();
   if( !strcmp( which, "pixfrm" ) ) pixfrm_fault();
   astEnd;
   return 0;
}
