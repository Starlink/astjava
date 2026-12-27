/* Faults in how a StcsChan reads STC-S descriptions.
 *
 * argv[ 1 ] names the description, one of those in "cases" below, or is
 * "clear", which clears the StcsProps attribute and reads nothing.  The
 * program prints the class of what was read, the status, and the size of
 * its uncertainty and the number of cells in its Moc, as the case asks. */
#include <stdio.h>
#include <string.h>
#include "ast.h"

static const struct {
   const char *name;
   const char *text;
   int unc;
   int moc;
   int strict;
} cases[] = {
   { "error-range", "Circle ICRS 10 20 1 Error 0.1 0.2 0.3", 1, 0, 0 },
   { "unit-end", "RedshiftInterval 1 2 unit", 0, 0, 0 },
   { "type-end", "Redshift VELOCITY", 0, 0, 0 },
   { "unit-valid", "Circle ICRS 1 2 3 Redshift VELOCITY OPTICAL 200 unit m", 0, 0, 0 },
   { "position-end", "Circle ICRS 10 20 1 Position", 0, 0, 0 },
   { "position-word", "Circle ICRS 10 20 1 Position fred", 0, 0, 0 },
   { "strict-flavour", "Circle CART2 1 2 3", 0, 0, 1 },
   { "spher3", "Circle ICRS SPHER3 10 20 30 1", 0, 0, 0 },
   { "unitspher", "Circle ICRS UNITSPHER 10 20 1", 0, 0, 0 },
   { "allsky", "AllSky ICRS", 0, 1, 0 }
};

static const char *text;

static const char *source( void ) {
   const char *result = text;
   text = NULL;
   return result;
}

int main( int argc, char *argv[] ) {
   AstStcsChan *chan;
   AstObject *obj;
   double lbnd[ 2 ];
   double ubnd[ 2 ];
   int status = 0;
   int i;

   if( argc > 1 && !strcmp( argv[ 1 ], "clear" ) ) {
      astWatch( &status );
      chan = astStcsChan( NULL, NULL, "StcsProps=1" );
      astClear( chan, "StcsProps" );
      printf( "clear StcsProps: status %d, ", astStatus );
      astClearStatus;
      printf( "set %d\n", astTest( chan, "StcsProps" ) );
      astClear( chan, "StcsProp" );
      printf( "clear StcsProp: status %d, ", astStatus );
      astClearStatus;
      printf( "set %d\n", astTest( chan, "StcsProps" ) );
      return 0;
   }

   for( i = 0; i < (int) ( sizeof( cases )/sizeof( cases[ 0 ] ) ); i++ ) {
      if( argc > 1 && !strcmp( argv[ 1 ], cases[ i ].name ) ) break;
   }
   if( i == (int) ( sizeof( cases )/sizeof( cases[ 0 ] ) ) ) return 1;

   astWatch( &status );
   text = cases[ i ].text;
   printf( "%s\n", text );
   chan = astStcsChan( source, NULL, " " );
   if( cases[ i ].strict ) astSet( chan, "Strict=1" );
   obj = astRead( chan );
   printf( "class %s, status %d\n", obj ? astGetC( obj, "Class" ) : "none", astStatus );
   if( obj && cases[ i ].unc ) {
      AstRegion *unc = astGetUnc( obj, 1 );
      astGetRegionBounds( unc, lbnd, ubnd );
      printf( "uncertainty %g by %g degrees\n", ( ubnd[ 0 ] - lbnd[ 0 ] )*57.29577951308232,
              ( ubnd[ 1 ] - lbnd[ 1 ] )*57.29577951308232 );
   }
   if( obj && cases[ i ].moc ) {
      AstMoc *moc = astMoc( "MaxOrder=8" );
      astAddRegion( moc, AST__OR, obj );
      printf( "MocLength %d\n", astGetI( moc, "MocLength" ) );
   }
   return 0;
}
