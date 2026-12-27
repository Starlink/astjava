/* Faults in how a StcsChan writes STC-S descriptions, and in descriptions
 * that it reads but cannot write as they were.
 *
 * argv[ 1 ] names the case.  Those in "cases" below read a description and
 * write what was read; the rest are functions of their own. */
#include <stdio.h>
#include <string.h>
#include "ast.h"

static const struct {
   const char *name;
   const char *text;
} cases[] = {
   { "start-error", "StartTime TT 1996-01-01 Error 10" },
   { "stop-error", "StopTime TT 1996-01-01 Error 10" },
   { "last-format", "Time TT MJD 50000 Resolution 1 PixSize 1 Circle ICRS 10.25 20.1e0 1" },
   { "polygon-format", "Polygon ICRS 10 22.125 11.5 21.25 10.75 20" },
   { "position", "Position ICRS 10 20" },
   { "allsky-time", "TimeInterval TT 1996-01-01 1996-01-02 AllSky ICRS" },
   { "no-doppler", "RedshiftInterval TOPOCENTER 0.5 0.6" },
   { "no-doppler-resolution", "RedshiftInterval TOPOCENTER 0.5 0.6 Resolution 0.1" },
   { "radio-redshift", "RedshiftInterval REDSHIFT RADIO 0.5 0.6 Resolution 0.1" }
};

static const char *text;

static const char *source( void ) {
   const char *result = text;
   text = NULL;
   return result;
}

static void sink( const char *line ) {
   printf( "wrote: %s\n", line );
}

static void warnings( AstStcsChan *chan ) {
   AstKeyMap *map = astWarnings( chan );
   const char *value;
   char key[ 30 ];
   int i;
   if( !map ) return;
   for( i = 1; i <= astMapSize( map ); i++ ) {
      snprintf( key, sizeof( key ), "Warning_%d", i );
      if( astMapGet0C( map, key, &value ) ) printf( "warning: %s\n", value );
   }
}

static AstObject *read_text( const char *stcs, const char *options ) {
   AstStcsChan *chan = astStcsChan( source, NULL, "ReportLevel=1" );
   astSet( chan, options );
   printf( "read: %s\n", stcs );
   text = stcs;
   return astRead( chan );
}

static void write_object( AstObject *obj ) {
   AstStcsChan *chan = astStcsChan( NULL, sink, "ReportLevel=1" );
   int n = astWrite( chan, obj );
   printf( "astWrite returned %d, status %d\n", n, astStatus );
   warnings( chan );
}

/* A time in a TimeFrame that has a TimeOrigin and a Format. */
static void time_origin( void ) {
   double lbnd = 0.0;
   double ubnd = 1.0;
   AstTimeFrame *frm = astTimeFrame( "TimeScale=TT,TimeOrigin=1995-10-10" );
   astSetC( frm, "Format", "iso.0" );
   write_object( (AstObject *) astInterval( frm, &lbnd, &ubnd, NULL, " " ) );
}

/* What a StcsChan cannot write. */
static void refused( void ) {
   write_object( (AstObject *) astSkyFrame( " " ) );
   write_object( (AstObject *) astKeyMap( " " ) );
}

/* The dump of a StcsChan that has StcsProps set. */
static void dump( void ) {
   AstStcsChan *chan = astStcsChan( NULL, NULL, "StcsProps=1" );
   char *dumped = astToString( chan );
   AstObject *back = astFromString( dumped );
   printf( "read back: %s, status %d\n", back ? "yes" : "no", astStatus );
}

/* The KeyMaps given are changed. */
static void key_error( void ) {
   AstKeyMap *props = (AstKeyMap *) read_text( "Union ICRS ( Circle 10 20 1 Circle 11 20 1 )",
                                               "StcsArea=0,StcsProps=1" );
   AstObject *obj;
   AstKeyMap *circle;
   if( !astMapGet0A( props, "SPACE_PROPS", &obj ) ) return;
   if( !astMapGet0A( (AstKeyMap *) obj, "REGION1", &obj ) ) return;
   circle = (AstKeyMap *) obj;
   astSetI( circle, "KeyError", 1 );
   printf( "KeyError %d\n", astGetI( circle, "KeyError" ) );
   write_object( (AstObject *) props );
   printf( "KeyError %d\n", astGetI( circle, "KeyError" ) );
}

int main( int argc, char *argv[] ) {
   int status = 0;
   int i;
   const char *name = argc > 1 ? argv[ 1 ] : "";

   astWatch( &status );
   if( !strcmp( name, "time-origin" ) ) {
      time_origin();
   } else if( !strcmp( name, "refused" ) ) {
      refused();
   } else if( !strcmp( name, "dump" ) ) {
      dump();
   } else if( !strcmp( name, "key-error" ) ) {
      key_error();
   } else {
      for( i = 0; i < (int) ( sizeof( cases )/sizeof( cases[ 0 ] ) ); i++ ) {
         if( !strcmp( name, cases[ i ].name ) ) {
            write_object( read_text( cases[ i ].text, "StcsArea=1,StcsCoords=1,StcsProps=1" ) );
            return 0;
         }
      }
      return 1;
   }
   return 0;
}
