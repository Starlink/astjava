/* stcx_reader_values: reads STC-X documents through an XmlChan whose values
   C's readers take wrongly without an error or a warning, and one that
   crashes them.

     stcx_reader_values time
        Reads the same instant, MJD 53005, as an <MJDTime>, a <JDTime> and
        an <ISOTime>, each in a <Time> whose unit is "d" and then "s", and
        prints the Epoch of the Region read, which should be the same for all.

     stcx_reader_values polygon
        Reads a <Polygon> of 2 by 2 degrees whose edges follow constant
        longitude and latitude, once with its western longitude given as 359
        and once as -1, and prints whether the Region read holds a point
        inside the Polygon, (0,1), and one on the other side of the sky,
        (180,1).

     stcx_reader_values name
        Reads a <Time> with a <Name> and no <Position2D>, so that the first
        axis with a name is not the first axis, which crashes.

   The program prints the class of the Region of each document and the
   number of warnings, and the error status, which is zero. */
#include <stdio.h>
#include <string.h>
#include "ast.h"

#define DD2R 0.017453292519943295

static const char *head =
   "<SearchLocation xmlns=\"http://www.ivoa.net/xml/STC/stc-v1.20.xsd\">\n"
   "<AstroCoordSystem ID=\"SYS\">\n";
static const char *time_frame =
   "<TimeFrame><Name>Time</Name><TimeScale>TT</TimeScale><TOPOCENTER/></TimeFrame>\n";
static const char *space_frame =
   "<SpaceFrame><Name>Space</Name><ICRS/><TOPOCENTER/><SPHERICAL/></SpaceFrame>\n"
   "</AstroCoordSystem>\n";
static const char *all_sky =
   "<AstroCoordArea ID=\"AREA\" coord_system_id=\"SYS\"><Region><AllSky/></Region></AstroCoordArea>\n";

static char text[ 4096 ];
static char *next = NULL;

/* Gives the document a line at a time. */
static const char *source( void ) {
   static char line[ 4096 ];
   char *end;
   if( !next || !*next ) return NULL;
   end = strchr( next, '\n' );
   memcpy( line, next, (size_t)( end - next ) );
   line[ end - next ] = 0;
   next = end + 1;
   return line;
}

/* Reads the document in "text", giving the Region and printing its class and
   the number of warnings. */
static AstRegion *read_text( const char *label ) {
   AstXmlChan *chan = astXmlChan( source, NULL, "ReportLevel=3" );
   AstObject *obj;
   AstKeyMap *warnings;
   next = text;
   obj = astRead( chan );
   warnings = astWarnings( chan );
   printf( "%s: %s, %d warnings, ", label, obj ? astGetC( obj, "Class" ) : "nothing",
           warnings ? astMapSize( warnings ) : 0 );
   return (AstRegion *) obj;
}

static const char *position =
   "<Position2D unit=\"deg\"><Name>RA,Dec</Name><Value2>10 20</Value2></Position2D>";

static void time_case( const char *pos, const char *unit, const char *value ) {
   AstRegion *region;
   char label[ 100 ];
   snprintf( text, sizeof( text ),
             "%s%s%s<AstroCoords coord_system_id=\"SYS\">%s<Time unit=\"%s\"><Name>t</Name>"
             "<TimeInstant>%s</TimeInstant></Time></AstroCoords>\n%s</SearchLocation>\n",
             head, time_frame, space_frame, pos, unit, value, all_sky );
   snprintf( label, sizeof( label ), "unit %s, %s", unit, value );
   region = read_text( label );
   if( region ) printf( "Epoch %.4f\n", astGetD( region, "Epoch" ) );
}

static void polygon_case( const char *west ) {
   AstRegion *region;
   double lon[ 2 ] = { 0.0, 180.0*DD2R }, lat[ 2 ] = { DD2R, DD2R };
   double xout[ 2 ], yout[ 2 ];
   snprintf( text, sizeof( text ),
             "<Polygon xmlns=\"http://www.ivoa.net/xml/STC/STCregion/v1.20\" unit=\"deg\">\n"
             "<Vertex><Position>%s 0</Position></Vertex>\n"
             "<Vertex><Position>1 0</Position><SmallCircle/></Vertex>\n"
             "<Vertex><Position>1 2</Position></Vertex>\n"
             "<Vertex><Position>%s 2</Position><SmallCircle/></Vertex>\n"
             "</Polygon>\n", west, west );
   {
      char polygon[ 1024 ];
      strcpy( polygon, text );
      snprintf( text, sizeof( text ),
                "%s%s<AstroCoordArea ID=\"AREA\" coord_system_id=\"SYS\">\n<Region>\n%s</Region>\n"
                "</AstroCoordArea>\n"
                "</SearchLocation>\n", head, space_frame, polygon );
   }
   region = read_text( west );
   if( region ) {
      astTran2( region, 2, lon, lat, 1, xout, yout );
      printf( "holds (0,1) %s, (180,1) %s\n", xout[ 0 ] != AST__BAD ? "yes" : "no",
              xout[ 1 ] != AST__BAD ? "yes" : "no" );
   }
}

int main( int argc, char **argv ) {
   const char *units[] = { "d", "s" };
   int i;
   if( argc == 2 && !strcmp( argv[ 1 ], "time" ) ) {
      for( i = 0; i < 2; i++ ) {
         time_case( position, units[ i ], "<MJDTime>53005</MJDTime>" );
         time_case( position, units[ i ], "<JDTime>2453005.5</JDTime>" );
         time_case( position, units[ i ], "<ISOTime>2004-01-01T00:00:00</ISOTime>" );
      }
   } else if( argc == 2 && !strcmp( argv[ 1 ], "polygon" ) ) {
      polygon_case( "359" );
      polygon_case( "-1" );
   } else if( argc == 2 && !strcmp( argv[ 1 ], "name" ) ) {
      time_case( "", "d", "<MJDTime>53005</MJDTime>" );
   } else {
      fprintf( stderr, "usage: %s time | polygon | name\n", argv[ 0 ] );
      return 2;
   }
   printf( "status %d\n", astStatus );
   return 0;
}
