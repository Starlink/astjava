/* moc_combine_probe -- Mocs made in the pinned C library from random
 * Regions and pixel masks.
 *
 * Each of NCASE cases combines one to three areas with an empty Moc. The
 * first line, "== <case>", is followed by
 *    set <MaxOrder> <MinOrder>               (-1: not set)
 *    region <cmode> <class> <System> <Negated> <Closed> <values...>
 *    mask <cmode> <projection> <CRVAL1> <CRVAL2> <CDELT> <nx> <ny> <a> <b>
 *         <value> <oper> <usebad> <Dec first>
 *    moc <MaxOrder> <MocLength> <hash>
 * with a "region" or "mask" line for each area. The values of a Region are
 * the arguments of its constructor in order, a Polygon's being all the
 * longitudes and then all the latitudes. Pixel (i,j) of a mask, from zero,
 * is (i-a)^2 + (j-b)^2, and the bad value is that of pixel (0,0). The hash
 * is the 64-bit FNV-1a hash of the Moc's string form.
 *
 * A cell is in a Moc if its centre is in the area, which rounding decides
 * for a centre on an edge. So that a case does not depend on the build, one
 * is used only if the Moc is the same when all its areas are moved by
 * SHIFT in longitude and latitude and made larger by as much, and when they
 * are moved the other way and made smaller. */
#include <math.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include "ast.h"

#define NCASE 250
#define MAXAREA 3
#define MAXVAL 16
#define PI 3.1415926535897932384626433832795028841971693993751
#define SHIFT 1.0E-11

typedef struct Area {
   int mask, cmode, kind, sys, neg, closed, nval;
   int nx, ny, a, b, value, oper, usebad, swap;
   double val[ MAXVAL ];
} Area;

typedef struct Case {
   int maxorder, minorder, narea;
   Area area[ MAXAREA ];
} Case;

static const char *kinds[] = { "Circle", "Box", "Ellipse", "Interval", "Polygon" };
static const char *systems[] = { "ICRS", "GALACTIC", "FK5", "ECLIPTIC" };
static const char *projections[] = { "TAN", "SIN", "CAR", "AIT", "ZEA" };

static uint64_t seed = 20261226;

/* A random number from 0 up to 1 (Knuth's MMIX generator). */
static double rnd( void ) {
   seed = seed*6364136223846793005ULL + 1442695040888963407ULL;
   return (double) ( seed >> 11 )/9007199254740992.0;
}
static double uniform( double a, double b ) { return a + ( b - a )*rnd(); }
static int pick( int n ) { return (int) ( n*rnd() ); }

/* A position: a third are near longitude zero and a third near a pole. */
static void position( double size, double *lon, double *lat ) {
   int where = pick( 3 );
   *lon = ( where == 0 ) ? uniform( -0.5, 0.5 )*size : uniform( 0.0, 2*PI );
   *lat = asin( uniform( -1.0, 1.0 ) );
   if( where == 1 ) {
      *lat = PI/2 - uniform( 0.01, 1.0 )*size;
      if( pick( 2 ) ) *lat = -*lat;
   }
}

static void newarea( Area *area, double size, double lon, double lat ) {
   double *v = area->val;
   int i, n;
   area->mask = pick( 3 ) == 0;
   area->neg = pick( 5 ) == 0;
   area->closed = pick( 3 ) != 0;
   area->sys = pick( 4 );
   if( area->mask ) {
      static const int opers[] = { AST__LT, AST__LE, AST__EQ, AST__GE, AST__GT, AST__NE };
      area->kind = pick( 5 );
      area->nx = 5 + pick( 36 );
      area->ny = 5 + pick( 36 );
      area->a = pick( area->nx );
      area->b = pick( area->ny );
      area->value = 1 + pick( area->nx*area->ny/2 );
      area->oper = opers[ pick( 6 ) ];
      area->usebad = pick( 2 );
      area->swap = pick( 2 );
      v[ 0 ] = lon*180.0/PI;
      v[ 1 ] = ( area->kind == 2 || area->kind == 3 ) ? 0.0 : lat*180.0/PI;
      v[ 2 ] = 2.0*size*180.0/PI/( area->nx > area->ny ? area->nx : area->ny );
      area->nval = 3;
      return;
   }
   area->kind = pick( 5 );
   v[ 0 ] = lon;
   v[ 1 ] = lat;
   if( area->kind == 0 ) {
      v[ 2 ] = size;
      area->nval = 3;
   } else if( area->kind == 1 ) {
      v[ 2 ] = lon + size;
      v[ 3 ] = lat + uniform( 0.2, 1.0 )*size;
      area->nval = 4;
   } else if( area->kind == 2 ) {
      v[ 2 ] = size;
      v[ 3 ] = uniform( 0.2, 0.95 )*size;
      v[ 4 ] = uniform( 0.0, 3.0 );
      area->nval = 5;
   } else if( area->kind == 3 ) {
      v[ 1 ] = lat > 0 ? lat - size : lat;
      v[ 2 ] = lon + size;
      v[ 3 ] = v[ 1 ] + size;
      area->nval = 4;
   } else {
      AstSkyFrame *sf = astSkyFrame( " " );
      double centre[ 2 ], out[ 2 ];
      centre[ 0 ] = lon;
      centre[ 1 ] = lat;
      n = 3 + pick( 5 );
      for( i = 0; i < n; i++ ) {
         (void) astOffset2( sf, centre, 2*PI*i/n, uniform( 0.4, 1.0 )*size, out );
         v[ i ] = out[ 0 ];
         v[ n + i ] = out[ 1 ];
      }
      area->nval = 2*n;
   }
}

static void newcase( Case *c ) {
   double size = pow( 10.0, uniform( -3.0, -0.2 ) ), lon, lat;
   int i;
   c->maxorder = (int) ( log( uniform( 10.0, 80.0 )/size )/log( 2.0 ) );
   if( pick( 25 ) == 0 ) {
      c->maxorder = -1;
      c->minorder = -1;
   } else {
      c->minorder = pick( 3 ) ? -1 : pick( c->maxorder + 1 );
   }
   c->narea = 1 + pick( MAXAREA );
   position( size, &lon, &lat );
   for( i = 0; i < c->narea; i++ ) {
      double dlat = lat + ( i ? uniform( -0.7, 0.7 )*size : 0.0 );
      if( fabs( dlat ) > PI/2 ) dlat = lat;
      newarea( c->area + i, size*( i ? uniform( 0.5, 1.2 ) : 1.0 ),
               lon + ( i ? uniform( -0.7, 0.7 )*size : 0.0 ), dlat );
      c->area[ i ].cmode = i ? 1 + pick( 3 ) : AST__OR;
   }
}

static void addmask( AstMoc *moc, const Area *a, const double *v ) {
   AstFitsChan *fc = astFitsChan( NULL, NULL, " " );
   char card[ 81 ];
   double *data = astMalloc( sizeof( double )*a->nx*a->ny );
   int dims[ 2 ], i, j;
   for( i = 0; i < 2; i++ ) {
      int ra = i == a->swap;
      snprintf( card, sizeof( card ), "CTYPE%d  = '%s%s'", i + 1, ra ? "RA---" : "DEC--", projections[ a->kind ] );
      astPutFits( fc, card, 0 );
      snprintf( card, sizeof( card ), "CRVAL%d", i + 1 );
      astSetFitsF( fc, card, v[ ra ? 0 : 1 ], " ", 0 );
      snprintf( card, sizeof( card ), "CRPIX%d", i + 1 );
      astSetFitsF( fc, card, 0.5*( ( i ? a->ny : a->nx ) + 1 ), " ", 0 );
      snprintf( card, sizeof( card ), "CDELT%d", i + 1 );
      astSetFitsF( fc, card, ra ? -v[ 2 ] : v[ 2 ], " ", 0 );
   }
   astClear( fc, "Card" );
   for( j = 0; j < a->ny; j++ ) {
      for( i = 0; i < a->nx; i++ ) {
         data[ i + j*a->nx ] = ( i - a->a )*( i - a->a ) + ( j - a->b )*( j - a->b );
      }
   }
   dims[ 0 ] = a->nx;
   dims[ 1 ] = a->ny;
   astAddPixelMaskD( moc, a->cmode, astRead( fc ), (double) a->value, a->oper,
                     a->usebad ? AST__USEBAD : 0, data[ 0 ], data, dims );
   data = astFree( data );
}

static void addregion( AstMoc *moc, const Area *a, const double *v ) {
   AstSkyFrame *sf = astSkyFrame( "System=%s", systems[ a->sys ] );
   AstRegion *r = NULL;
   if( a->kind == 0 ) {
      r = (AstRegion *) astCircle( sf, 1, v, v + 2, NULL, " " );
   } else if( a->kind == 1 ) {
      r = (AstRegion *) astBox( sf, 0, v, v + 2, NULL, " " );
   } else if( a->kind == 2 ) {
      r = (AstRegion *) astEllipse( sf, 1, v, v + 2, v + 4, NULL, " " );
   } else if( a->kind == 3 ) {
      r = (AstRegion *) astInterval( sf, v, v + 2, NULL, " " );
   } else {
      r = (AstRegion *) astPolygon( sf, a->nval/2, a->nval/2, v, NULL, " " );
   }
   astSetI( r, "Closed", a->closed );
   if( a->neg ) astNegate( r );
   astAddRegion( moc, a->cmode, r );
}

/* Makes the Moc of a case with its areas moved by "dlon" and "dlat" and
   made larger by "grow", all in radians. */
static uint64_t make( const Case *c, double dlon, double dlat, double grow,
                      int *order, int *length ) {
   uint64_t hash = 0xcbf29ce484222325ULL;
   AstMoc *moc;
   char *text;
   size_t i, len;
   int ia, j;

   astBegin;
   moc = astMoc( " " );
   if( c->maxorder >= 0 ) astSetI( moc, "MaxOrder", c->maxorder );
   if( c->minorder >= 0 ) astSetI( moc, "MinOrder", c->minorder );
   for( ia = 0; ia < c->narea; ia++ ) {
      const Area *a = c->area + ia;
      double v[ MAXVAL ];
      for( j = 0; j < a->nval; j++ ) v[ j ] = a->val[ j ];
      if( a->mask ) {
         v[ 0 ] += dlon*180.0/PI;
         if( a->kind != 2 && a->kind != 3 ) v[ 1 ] += dlat*180.0/PI;
         v[ 2 ] += grow*180.0/PI;
         addmask( moc, a, v );
      } else {
         if( a->kind == 4 ) {
            for( j = 0; j < a->nval/2; j++ ) {
               v[ j ] += dlon;
               v[ a->nval/2 + j ] += dlat;
            }
         } else {
            v[ 0 ] += dlon;
            v[ 1 ] += dlat;
            v[ 2 ] += grow;
            if( a->kind != 0 ) v[ 3 ] += grow;
         }
         addregion( moc, a, v );
      }
   }
   *order = astGetI( moc, "MaxOrder" );
   *length = astGetI( moc, "MocLength" );
   astGetMocString( moc, 0, 0, NULL, &len );
   text = astMalloc( len + 1 );
   astGetMocString( moc, 0, len, text, &len );
   for( i = 0; astOK && i < len; i++ ) {
      hash = ( hash ^ (unsigned char) text[ i ] )*0x100000001b3ULL;
   }
   text = astFree( text );
   astEnd;
   return hash;
}

int main( void ) {
   int ncase = 0, nleft = 0;

   while( ncase < NCASE && astOK ) {
      Case c;
      uint64_t hash;
      int i, j, length, order, length2, order2, same = 1;
      astBegin;
      newcase( &c );
      hash = make( &c, 0.0, 0.0, 0.0, &order, &length );
      for( i = 0; i < 2 && same; i++ ) {
         double shift = i ? -SHIFT : SHIFT;
         same = make( &c, shift, shift, shift, &order2, &length2 ) == hash
                && order2 == order;
      }
      astEnd;
      if( !same ) {
         nleft++;
         continue;
      }
      printf( "== %d\n", ncase++ );
      printf( "set %d %d\n", c.maxorder, c.minorder );
      for( i = 0; i < c.narea; i++ ) {
         Area *a = c.area + i;
         if( a->mask ) {
            printf( "mask %d %s %.17g %.17g %.17g %d %d %d %d %d %d %d %d\n",
                    a->cmode, projections[ a->kind ], a->val[ 0 ], a->val[ 1 ],
                    a->val[ 2 ], a->nx, a->ny, a->a, a->b, a->value, a->oper,
                    a->usebad, a->swap );
         } else {
            printf( "region %d %s %s %d %d", a->cmode, kinds[ a->kind ],
                    systems[ a->sys ], a->neg, a->closed );
            for( j = 0; j < a->nval; j++ ) printf( " %.17g", a->val[ j ] );
            printf( "\n" );
         }
      }
      printf( "moc %d %d %016llx\n", order, length, (unsigned long long) hash );
   }
   fprintf( stderr, "%d cases left out\n", nleft );
   return astOK ? 0 : 1;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11
 * probes.sh source: name
 * probes.sh stderr: dropped
 * probes.sh output: moc_combine_probe.out build-ast-nofma
 */
