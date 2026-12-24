/* What the C library does with the KeyMap of associated data an Object may carry (object.c
   astGetKeyMap) in the cases the Rust port's probe of the same name leaves out: an Object cast into
   one of its ancestor classes (astCast), the Axis of a Frame and the points of a Region with a
   KeyMap of their own, and an associated KeyMap that is a Table.  Each case is a pair, the dump of
   the Object it starts from ("<name>_in") and that of the result.  astGetKeyMap and astCast are
   protected, so astCLASS is defined. */
#include <stdio.h>
#include <string.h>
#include "ast_err.h"
#define astCLASS assoc_keymap_probe
#include "memory.h"
#include "object.h"
#include "keymap.h"
#include "table.h"
#include "axis.h"
#include "frame.h"
#include "skyframe.h"
#include "specframe.h"
#include "dsbspecframe.h"
#include "fluxframe.h"
#include "specfluxframe.h"
#include "cmpframe.h"
#include "frameset.h"
#include "plot.h"
#include "box.h"
#include "pointset.h"
#include "zoommap.h"
#include "channel.h"

void astBegin_( void );
void astEnd_( int * );

static int status_value = 0;
static int *status = &status_value;

static char text[ 200000 ];
static const char *read_source;

static void sink( const char *line ) {
   strcat( text, line );
   strcat( text, "\n" );
}

static const char *next_line( void ) {
   static char line[ 400 ];
   const char *end;
   size_t n;
   if( !*read_source ) return NULL;
   end = strchr( read_source, '\n' );
   n = end - read_source;
   memcpy( line, read_source, n );
   line[ n ] = 0;
   read_source = end + 1;
   return line;
}

/* The Native dump of "obj", in "text". */
static const char *dump( AstObject *obj ) {
   AstChannel *ch;
   text[ 0 ] = 0;
   ch = astChannel( NULL, sink, " ", status );
   astWrite( ch, obj );
   ch = astAnnul( ch );
   return text;
}

static AstObject *read_text( const char *source ) {
   AstChannel *ch;
   AstObject *obj;
   read_source = source;
   ch = astChannel( next_line, NULL, " ", status );
   obj = astRead( ch );
   ch = astAnnul( ch );
   return obj;
}

static void put( const char *name, const char *suffix, AstObject *obj ) {
   printf( "== %s%s\n%s", name, suffix, obj ? dump( obj ) : "NULL\n" );
}

static void give( void *obj, const char *key ) {
   AstKeyMap *km = astGetKeyMap( (AstObject *) obj );
   astMapPut0I( km, key, 42, NULL );
   km = astAnnul( km );
}

/* "frm" with a KeyMap, and cast into the class of "to". */
static void cast( const char *name, void *frm, void *to ) {
   give( frm, "answer" );
   put( name, "_in", (AstObject *) frm );
   put( name, "", (AstObject *) astCast( (AstFrame *) frm, (AstFrame *) to ) );
}

/* "obj" read back from its dump and written again. */
static void reread( const char *name, void *obj ) {
   static char in[ 200000 ];
   strcpy( in, dump( (AstObject *) obj ) );
   printf( "== %s_in\n%s", name, in );
   put( name, "", read_text( in ) );
}

int main( void ) {
   AstFrame *frm;
   AstAxis *ax;
   AstRegion *reg;
   AstFrame *plain;
   AstSpecFrame *spec;
   AstFluxFrame *flux;
   float gbox[ 4 ] = { 0.0F, 0.0F, 1.0F, 1.0F };
   double bbox[ 4 ] = { 0.0, 0.0, 1.0, 1.0 };
   double centre[ 2 ] = { 0.0, 0.0 };
   double corner[ 2 ] = { 1.0, 1.0 };
   static char edited[ 200000 ];
   static char rest[ 200000 ];
   static char tabtext[ 200000 ];
   AstTable *table;
   char *p;

   astWatch( status );
   astBegin_();

   plain = astFrame( 2, " ", status );
   spec = astSpecFrame( " ", status );
   flux = astFluxFrame( AST__BAD, NULL, " ", status );

   cast( "cast_skyframe", astSkyFrame( "System=Galactic", status ), plain );
   cast( "cast_dsbspecframe", astDSBSpecFrame( " ", status ), spec );
   cast( "cast_specfluxframe", astSpecFluxFrame( spec, flux, " ", status ),
         astCmpFrame( astFrame( 1, " ", status ), astFrame( 1, " ", status ), " ", status ) );
   cast( "cast_plot", astPlot( plain, gbox, bbox, " ", status ), astFrameSet( plain, " ", status ) );

   frm = astFrame( 2, " ", status );
   ax = astGetAxis( frm, 0 );
   give( ax, "axis" );
   ax = astAnnul( ax );
   reread( "frame_axis", frm );
   put( "frame_axis_copy", "", astCopy( (AstObject *) frm ) );

   reg = (AstRegion *) astBox( plain, 1, centre, corner, NULL, " ", status );
   give( reg->points, "points" );
   reread( "region_points", reg );

/* A Table in the place of the associated KeyMap. */
   frm = astFrame( 1, " ", status );
   give( frm, "answer" );
   table = astTable( " ", status );
   astAddColumn( table, "COL", AST__INTTYPE, 0, NULL, "s" );
   astMapPut0I( table, "COL(1)", 5, NULL );
   strcpy( tabtext, dump( (AstObject *) table ) );
   strcpy( edited, dump( (AstObject *) frm ) );
   p = strstr( edited, " Begin KeyMap" );
   strcpy( rest, strstr( edited, "End KeyMap\n" ) + strlen( "End KeyMap\n" ) );
   strcpy( p, tabtext );
   strcat( edited, rest );
   printf( "== table_in\n%s", edited );
   put( "table", "", read_text( edited ) );

   astEnd_( status );
   return astOK ? 0 : 1;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=gnu11 -ffp-contract=off -DHAVE_CONFIG_H -DTHREAD_SAFE
 * probes.sh source: name
 * probes.sh include: src
 * probes.sh stderr: merged
 * probes.sh output: assoc_keymap_probe.out build-ast-nofma
 */
