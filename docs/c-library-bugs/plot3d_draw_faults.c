/* plot3d_draw_faults: faults in what a Plot3D draws, chosen by an argument.
   border: three edges of the box are drawn after an error.
   ticks: a grid that fails leaves tick values in one of the three Plots.
   unset: values a grid works out are read as those of an unset attribute.
   labels: a label on a mirrored face is drawn towards the plot.
   outline: a Region whose outline cannot be drawn stays the current Frame.
   reload: a setting of one plane is lost when a dump is read. */
#include <stdio.h>
#include <string.h>
#include "ast.h"

void astGrf3DLogInit( FILE * );

static int status = 0;
static const float gbox[ 6 ] = { -1, -1, -1, 1, 1, 1 };

static AstPlot3D *cube( const char *attr ) {
   static const char *cards[] = {
      "NAXIS   = 3", "CTYPE1  = 'RA---TAN'", "CTYPE2  = 'DEC--TAN'",
      "CTYPE3  = 'FREQ    '", "CRVAL1  = 83.6", "CRVAL2  = 22.0",
      "CRVAL3  = 3.4E11", "CRPIX1  = 50.0", "CRPIX2  = 50.0", "CRPIX3  = 50.0",
      "CDELT1  = -0.01", "CDELT2  = 0.01", "CDELT3  = 1.0E6",
      "CUNIT1  = 'deg     '", "CUNIT2  = 'deg     '", "CUNIT3  = 'Hz      '" };
   static const double bbox[ 6 ] = { 0.5, 0.5, 0.5, 100.5, 100.5, 100.5 };
   AstFitsChan *fc = astFitsChan( NULL, NULL, " " );
   for( size_t i = 0; i < sizeof( cards )/sizeof( *cards ); i++ ) {
      astPutFits( fc, cards[ i ], 0 );
   }
   astClear( fc, "Card" );
   return astPlot3D( (AstFrameSet *) astRead( fc ), gbox, bbox, "%s", attr );
}

static void border_fault( void ) {
   const int inperm[ 3 ] = { 1, 2, -1 };
   const int outperm[ 2 ] = { 1, 2 };
   const double zero = 0.0;
   AstPlot3D *p = cube( " " );
   astAddFrame( p, AST__CURRENT, astPermMap( 3, inperm, 2, outperm, &zero, " " ),
                astFrame( 2, " " ) );
   printf( "status %d after adding a 2-D Frame\n", status );
   astClearStatus;
   astGrf3DLogInit( stdout );
   astBorder( p );
   astClearStatus;
}

static void ticks_fault( void ) {
   AstPlot3D *p = cube( " " );
   astSet( p, "Gap_YZ(2)=1.0E-12" );
   astClearStatus;
   astGrid( p );
   printf( "status %d after astGrid\n", status );
   astClearStatus;
   char *text = astToString( p );
   for( char *line = strtok( text, "\n" ); line; line = strtok( NULL, "\n" ) ) {
      if( strstr( line, "NMjTk" ) || strstr( line, "FrcExt" ) ) printf( "%s\n", line );
   }
   astFree( text );
}

static void unset_fault( void ) {
   static const char *names[] = { "Gap(1)", "Gap_XY(1)", "Edge(1)", "Edge_XY(1)",
                                  "Grid", "Grid_XY", "Labelling", "Labelling_XY" };
   AstPlot3D *p = cube( " " );
   for( int i = 0; i < 8; i++ ) printf( "%s = %s\n", names[ i ], astGetC( p, names[ i ] ) );
}

static void labels_fault( void ) {
   AstPlot3D *p = cube( " " );
   astGrf3DLogInit( stdout );
   astGrid( p );
}

static void outline_fault( void ) {
   const double centre[ 2 ] = { 0.0, 0.0 };
   const double radius = 0.1;
   AstPlot3D *p = cube( " " );
   printf( "%d Frames\n", astGetI( p, "Nframe" ) );
   astRegionOutline( p, astCircle( astSkyFrame( " " ), 1, centre, &radius, NULL, " " ) );
   printf( "status %d after astRegionOutline\n", status );
   astClearStatus;
   printf( "%d Frames, and the current one is %d\n", astGetI( p, "Nframe" ),
           astGetI( p, "Current" ) );
   astSet( p, "Colour=2" );
   printf( "status %d after astSet\n", status );
   astClearStatus;
}

static void reload_fault( void ) {
   AstPlot3D *p = cube( "Colour(Border)=3,Colour_XY(Border)=2" );
   printf( "%s\n", astGetC( p, "Colour_XY(Border)" ) );
   char *text = astToString( p );
   AstPlot3D *q = (AstPlot3D *) astFromString( text );
   printf( "%s after a dump and a read\n", astGetC( q, "Colour_XY(Border)" ) );
   astFree( text );
}

int main( int argc, char **argv ) {
   const char *which = argc > 1 ? argv[ 1 ] : "border";
   astWatch( &status );
   astBegin;
   if( !strcmp( which, "border" ) ) border_fault();
   if( !strcmp( which, "ticks" ) ) ticks_fault();
   if( !strcmp( which, "unset" ) ) unset_fault();
   if( !strcmp( which, "labels" ) ) labels_fault();
   if( !strcmp( which, "outline" ) ) outline_fault();
   if( !strcmp( which, "reload" ) ) reload_fault();
   astEnd;
   return 0;
}

/* build.sh: grf3d_log */
