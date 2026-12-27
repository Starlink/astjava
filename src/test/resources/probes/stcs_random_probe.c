/* stcs_random_probe -- what an StcsChan of the pinned C library reads from,
 * and writes for, 300 STC-S descriptions made up at random from a fixed
 * seed (stcschan.c Read and Write).
 *
 * They hold every shape, flavour, frame, unit, time scale and reference
 * position, and compound regions up to three deep.  Those that would reach
 * a fault that makes C crash or use memory it has not set are left out by
 * construction: a range of Error values that is not complete, a redshift
 * that ends with "unit" or its type, the flavours SPHER3 and UNITSPHER, and
 * a redshift of type REDSHIFT RADIO with a Resolution or PixSize.  So is a
 * StartTime or StopTime with an Error, whose uncertainty C centres at the
 * middle of a range that has none.
 *
 * Each case starts with a line "== <number>" and has lines:
 *   T  the text of the description, a line for each sub-phrase
 *   R  what is read with StcsArea, StcsCoords and StcsProps set: the status
 *      and, for the area and the position, the class, the bounds on each
 *      axis and the bounds of an uncertainty that was given
 *   W  each warning of the read, at ReportLevel 3
 *   P  at Indent 0, I at Indent 1 and StcsLength 40: the number of objects
 *      written of the KeyMap read and the status, then each warning, then
 *      each line written followed by " $"
 *   A  the same at Indent 0 for the area alone, with Full set to 1 */
#include <stdarg.h>
#include <stdio.h>
#include <string.h>
#include "ast.h"

static unsigned int seed = 20261227u;

static unsigned int below( unsigned int n ) {
   seed = seed*1664525u + 1013904223u;
   return ( seed >> 8 ) % n;
}

#define PICK( list ) list[ below( (unsigned int) ( sizeof( list )/sizeof( list[ 0 ] ) ) ) ]

static char text[ 8 ][ 4000 ];
static int ntext;
static int nread;

static void add( const char *fmt, ... ) {
   char *line = text[ ntext ];
   size_t n = strlen( line );
   va_list args;
   if( n > 0 ) line[ n++ ] = ' ';
   va_start( args, fmt );
   vsnprintf( line + n, sizeof( text[ 0 ] ) - n, fmt, args );
   va_end( args );
}

/* A number from lo to hi, a whole number of steps of 10^-ndp. */
static void number( double lo, double hi, int ndp ) {
   static const int powers[] = { 1, 10, 100, 1000, 10000 };
   unsigned int range = (unsigned int) ( ( hi - lo )*powers[ ndp ] );
   double value = lo + below( range + 1u )/(double) powers[ ndp ];
   if( below( 12 ) == 0 ) {
      add( "%.*e", ndp + 2, value );
   } else {
      add( "%.*f", ndp, value );
   }
}

static void fillfactor( void ) {
   if( below( 4 ) == 0 ) add( "fillfactor %.2f", ( 1 + below( 100 ) )/100.0 );
}

/* As many as n values from lo to hi for a property, if it is given one. */
static void values( const char *name, int one_in, int n, double lo, double hi, int ndp ) {
   int i;
   if( below( (unsigned int) one_in ) ) return;
   add( name );
   for( i = 0; i < n; i++ ) number( lo, hi, ndp );
}

static const char *refposes[] = { "GEOCENTER", "BARYCENTER", "HELIOCENTER", "TOPOCENTER",
   "GALACTIC_CENTER", "EMBARYCENTER", "MOON", "MERCURY", "VENUS", "MARS", "JUPITER", "SATURN",
   "URANUS", "NEPTUNE", "PLUTO", "UNKNOWNRefPos", "TOPOCENTER", "TOPOCENTER", "topocenter" };

static void refpos( int spectral ) {
   static const char *more[] = { "LSR", "LSRK", "LSRD", "LOCAL_GROUP_CENTER" };
   unsigned int n = below( 3 );
   if( n == 0 ) return;
   if( spectral && n == 1 ) {
      add( PICK( more ) );
   } else {
      add( PICK( refposes ) );
   }
}

static void a_time( int form, int day ) {
   if( form == 0 ) {
      add( "%d-%02u-%02u", 1996 + day, 1 + below( 12 ), 1 + below( 28 ) );
   } else if( form == 1 ) {
      add( "%d-%02u-%02uT%02u:%02u:%02u", 1996 + day, 1 + below( 12 ), 1 + below( 28 ),
           below( 24 ), below( 60 ), below( 60 ) );
   } else if( form == 2 ) {
      add( "%d-%02u-%02uT%02u:%02u:%02u.%02u", 1996 + day, 1 + below( 12 ), 1 + below( 28 ),
           below( 24 ), below( 60 ), below( 60 ), below( 100 ) );
   } else if( form == 3 ) {
      add( "JD" );
      number( 2450000.0 + 1000*day, 2450900.0 + 1000*day, 3 );
   } else {
      add( "MJD" );
      number( 50000.0 + 1000*day, 50900.0 + 1000*day, (int) below( 3 ) );
   }
}

static void time_phrase( void ) {
   static const char *scales[] = { "TT", "TDT", "ET", "TAI", "IAT", "UTC", "TEB", "TDB", "TCG",
      "TCB", "LST", "nil", "tt" };
   static const char *units[] = { "s", "d", "a", "yr", "cy" };
   int kind = (int) below( 4 );
   int form = (int) below( 5 );
   if( kind == 0 ) add( "TimeInterval" );
   if( kind == 1 ) add( "StartTime" );
   if( kind == 2 ) add( "StopTime" );
   if( kind == 3 ) add( "Time" );
   if( kind != 3 ) fillfactor();
   if( below( 5 ) ) add( PICK( scales ) );
   refpos( 0 );
   if( kind == 3 ) {
      a_time( form, 0 );
   } else {
      a_time( form, 0 );
      if( kind == 0 ) a_time( form, 1 );
      if( below( 2 ) ) {
         add( "Time" );
         a_time( (int) below( 5 ), 0 );
      }
   }
   if( below( 3 ) == 0 ) {
      add( "unit" );
      add( PICK( units ) );
   }
   if( kind == 0 || kind == 3 ) values( "Error", 3, 1 + (int) below( 2 ), 0.1, 90.0, 2 );
   values( "Resolution", 4, 1 + (int) below( 2 ), 0.1, 50.0, 1 );
   values( "PixSize", 4, 1 + (int) below( 2 ), 1.0, 2000.0, 1 );
}

/* A position well inside the ranges of longitude and latitude. */
static void position( int naxes, int ndp ) {
   number( 20.0, 340.0, ndp );
   if( naxes > 1 ) number( -70.0, 70.0, ndp );
   if( naxes > 2 ) number( 1.0, 90.0, ndp );
}

static void region( int depth, int naxes, int ndp );

/* The arguments of a shape, which is followed for a region in a compound
 * one by nothing else. */
static void shape_args( int shape, int depth, int naxes, int ndp ) {
   static const double corners[ 6 ][ 2 ] = { { -4.0, -3.0 }, { 3.5, -4.5 }, { 5.0, 0.5 },
      { 2.0, 4.0 }, { -1.5, 3.0 }, { -5.0, 1.0 } };
   double lon;
   double lat;
   int i;
   int n;
   if( shape == 0 ) {
      position( naxes, ndp );
      number( 0.5, 9.0, ndp );
   } else if( shape == 1 ) {
      position( naxes, ndp );
      number( 3.0, 9.0, ndp );
      number( 0.5, 3.0, ndp );
      number( 0.0, 360.0, 1 );
   } else if( shape == 2 ) {
      position( naxes, ndp );
      for( i = 0; i < naxes; i++ ) number( 0.5, 9.0, ndp );
   } else if( shape == 3 ) {
      n = 3 + (int) below( 4 );
      lon = 20.0 + below( 3000 )/10.0;
      lat = -50.0 + below( 1000 )/10.0;
      for( i = 0; i < n; i++ ) {
         add( "%.*f %.*f", ndp, lon + corners[ i ][ 0 ], ndp, lat + corners[ i ][ 1 ] );
      }
   } else if( shape == 4 ) {
      for( i = 0; i < naxes; i++ ) number( -40.0 + 60.0*( i == 0 ), 10.0 + 60.0*( i == 0 ), ndp );
      for( i = 0; i < naxes; i++ ) number( 15.0 + 60.0*( i == 0 ), 60.0 + 60.0*( i == 0 ), ndp );
   } else if( shape == 5 ) {
      position( naxes, ndp );
   } else if( shape >= 7 ) {
      n = shape == 7 ? 1 : ( shape == 8 ? 2 : 2 + (int) below( 2 ) );
      add( "(" );
      for( i = 0; i < n; i++ ) region( depth + 1, naxes, ndp );
      add( ")" );
   }
}

static const char *shapes[] = { "Circle", "Ellipse", "Box", "Polygon", "PositionInterval",
   "Position", "AllSky", "Not", "Difference", "Union", "Intersection" };

static int pick_shape( int depth, int naxes ) {
   int shape;
   do {
      shape = (int) below( depth < 3 ? 11 : 5 );
   } while( ( naxes != 2 && ( shape == 1 || shape == 3 ) ) || ( depth > 0 && shape == 5 ) );
   return shape;
}

static void region( int depth, int naxes, int ndp ) {
   int shape = pick_shape( depth, naxes );
   add( shapes[ shape ] );
   shape_args( shape, depth, naxes, ndp );
}

static void space_phrase( void ) {
   static const char *frames[] = { "ICRS", "FK5", "FK4", "J2000", "B1950", "ECLIPTIC",
      "GALACTIC", "GALACTIC_II", "SUPER_GALACTIC", "GEO_C", "GEO_D", "UNKNOWNFrame", "ICRS",
      "ICRS", "J2000", "icrs" };
   static const char *angles[] = { "deg", "arcmin", "arcsec", "deg deg" };
   static const char *lengths[] = { "deg", "arcmin", "arcsec", "m", "mm", "km", "AU", "pc", "kpc",
      "Mpc" };
   int cart = below( 4 ) == 0;
   int naxes = cart ? 1 + (int) below( 3 ) : 2;
   int ndp = (int) below( 5 );
   int shape = pick_shape( 0, naxes );
   int n;
   add( shapes[ shape ] );
   if( shape != 5 ) fillfactor();
   if( below( 12 ) ) add( PICK( frames ) );
   refpos( 0 );
   if( cart ) {
      add( "CART%d", naxes );
   } else if( below( 4 ) == 0 ) {
      add( "SPHER2" );
   }
   shape_args( shape, 0, naxes, ndp );
   if( shape != 5 && below( 4 ) == 0 ) {
      add( "Position" );
      position( naxes, ndp );
   }
   if( below( 3 ) == 0 ) {
      add( "unit" );
      add( cart ? PICK( lengths ) : PICK( angles ) );
   }
   n = (int) below( 3 );
   n = n == 0 ? 1 : n*naxes;
   values( "Error", 3, n, 0.01, 0.4, 3 );
   values( "Resolution", 5, naxes, 0.01, 0.4, 4 );
   values( "Size", 5, naxes, 0.01, 0.4, 2 );
   values( "PixSize", 5, naxes, 0.01, 0.4, 3 );
}

static void spectral_phrase( void ) {
   static const char *units[] = { "Hz", "MHz", "GHz", "m", "mm", "um", "nm", "Angstrom", "eV",
      "keV", "MeV" };
   int interval = (int) below( 2 );
   add( interval ? "SpectralInterval" : "Spectral" );
   if( interval ) fillfactor();
   refpos( 1 );
   number( 100.0, 900.0, 2 );
   if( interval ) {
      number( 1000.0, 1900.0, 2 );
      values( "Spectral", 3, 1, 200.0, 1500.0, 1 );
   }
   if( below( 2 ) ) {
      add( "unit" );
      add( PICK( units ) );
   }
   values( "Error", 3, 1 + (int) below( 2 ), 0.1, 9.0, 2 );
   values( "Resolution", 4, 1 + (int) below( 2 ), 0.1, 9.0, 1 );
   values( "PixSize", 4, 1 + (int) below( 2 ), 0.1, 9.0, 1 );
}

static void redshift_phrase( void ) {
   static const char *types[] = { "VELOCITY OPTICAL", "VELOCITY RADIO", "VELOCITY RELATIVISTIC",
      "VELOCITY", "REDSHIFT OPTICAL", "REDSHIFT", "REDSHIFT RADIO", "" };
   const char *type = PICK( types );
   int interval = (int) below( 2 );
   int small = strncmp( type, "VELOCITY", 8 ) != 0;
   add( interval ? "RedshiftInterval" : "Redshift" );
   if( interval ) fillfactor();
   refpos( 1 );
   if( *type ) add( type );
   number( 0.1, small ? 0.9 : 900.0, 2 );
   if( interval ) {
      number( small ? 1.0 : 1000.0, small ? 1.9 : 1900.0, 2 );
      values( "Redshift", 3, 1, 0.5, small ? 1.5 : 1500.0, 1 );
   }
   if( below( small ? 12 : 3 ) == 0 ) add( small ? "unit nil" : "unit km/s" );
   values( "Error", 3, 1 + (int) below( 2 ), 0.01, small ? 0.05 : 9.0, 2 );
   if( !strcmp( type, "REDSHIFT RADIO" ) ) return;
   values( "Resolution", 4, 1 + (int) below( 2 ), 0.01, small ? 0.05 : 9.0, 2 );
   values( "PixSize", 4, 1 + (int) below( 2 ), 0.01, small ? 0.05 : 9.0, 2 );
}

static const char *source( void ) {
   return nread < ntext ? text[ nread++ ] : NULL;
}

static const char *prefix;

static void sink( const char *line ) {
   printf( "%s %s $\n", prefix, line );
}

static void warnings( AstStcsChan *chan, const char *start ) {
   AstKeyMap *map = astWarnings( chan );
   const char *value;
   char key[ 30 ];
   int i;
   if( !map ) return;
   for( i = 1; i <= astMapSize( map ); i++ ) {
      snprintf( key, sizeof( key ), "Warning_%d", i );
      if( astMapGet0C( map, key, &value ) ) printf( "%s %s\n", start, value );
   }
   map = astAnnul( map );
}

static void show( const char *name, AstRegion *reg ) {
   double lbnd[ 10 ];
   double ubnd[ 10 ];
   AstRegion *unc;
   int i;
   int nax = astGetI( reg, "Naxes" );
   astGetRegionBounds( reg, lbnd, ubnd );
   printf( "R %s %s", name, astGetC( reg, "Class" ) );
   for( i = 0; i < nax; i++ ) printf( " %.17g %.17g", lbnd[ i ], ubnd[ i ] );
   unc = astGetUnc( reg, 0 );
   if( unc ) {
      astGetRegionBounds( unc, lbnd, ubnd );
      printf( " unc" );
      for( i = 0; i < nax; i++ ) printf( " %.17g %.17g", lbnd[ i ], ubnd[ i ] );
      unc = astAnnul( unc );
   }
   printf( "\n" );
}

/* Writes a copy of obj, since a write changes the properties it is given. */
static void put( const char *start, AstObject *obj, const char *options ) {
   AstStcsChan *chan = astStcsChan( NULL, sink, "ReportLevel=3" );
   AstObject *copy = astCopy( obj );
   int n;
   astSet( chan, options );
   prefix = start;
   n = astWrite( chan, copy );
   printf( "%s %d %d\n", start, n, astStatus );
   astClearStatus;
   warnings( chan, start );
   copy = astAnnul( copy );
   chan = astAnnul( chan );
}

int main( void ) {
   int status = 0;
   int icase;
   int i;
   astWatch( &status );
   for( icase = 0; icase < 300; icase++ ) {
      AstStcsChan *chan;
      AstObject *obj;
      int what = 1 + (int) below( 15 );
      memset( text, 0, sizeof( text ) );
      ntext = 0;
      nread = 0;
      if( what & 1 ) space_phrase();
      if( what & 1 && text[ ntext ][ 0 ] ) ntext++;
      if( what & 2 ) {
         time_phrase();
         ntext++;
      }
      /* The time sub-phrase comes before the space one. */
      if( ( what & 3 ) == 3 ) {
         char swap[ sizeof( text[ 0 ] ) ];
         memcpy( swap, text[ 0 ], sizeof( swap ) );
         memcpy( text[ 0 ], text[ 1 ], sizeof( swap ) );
         memcpy( text[ 1 ], swap, sizeof( swap ) );
      }
      if( what & 4 ) {
         spectral_phrase();
         ntext++;
      }
      if( what & 8 ) {
         redshift_phrase();
         ntext++;
      }
      printf( "== %d\n", icase );
      for( i = 0; i < ntext; i++ ) printf( "T %s\n", text[ i ] );
      chan = astStcsChan( source, NULL, "ReportLevel=3,StcsArea=1,StcsCoords=1,StcsProps=1" );
      obj = astRead( chan );
      printf( "R %d\n", astStatus );
      astClearStatus;
      warnings( chan, "W" );
      chan = astAnnul( chan );
      if( obj ) {
         AstObject *part;
         if( astMapGet0A( (AstKeyMap *) obj, "COORDS", &part ) ) {
            show( "COORDS", (AstRegion *) part );
            part = astAnnul( part );
         }
         if( !astMapGet0A( (AstKeyMap *) obj, "AREA", &part ) ) part = NULL;
         if( part ) show( "AREA", (AstRegion *) part );
         put( "P", obj, "Indent=0" );
         put( "I", obj, "Indent=1,StcsLength=40" );
         if( part ) {
            put( "A", part, "Indent=0,Full=1" );
            part = astAnnul( part );
         }
         obj = astAnnul( obj );
      }
      if( !astOK ) printf( "status %d\n", astStatus );
      astClearStatus;
   }
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off
 * probes.sh source: path
 * probes.sh stderr: dropped
 * probes.sh output: stcs_random_probe.out build-ast-nofma
 */
