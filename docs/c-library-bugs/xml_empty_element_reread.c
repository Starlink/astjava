/* xml_empty_element_reread: a read that returns an element written as an
   empty-element tag, such as "<Axis/>", leaves the document's current
   element on that element, which XmlChan's Remove then deletes, so the
   next read of the same XmlChan starts from the freed element.  The
   argument names the case, whose document an XmlChan reads, with the Skip
   given, until a read gives no Object or fails:

     top          "<Axis/>" at Skip 0: the second read
     top-twice    "<Axis/><Axis/>" at Skip 0: the second read
     frame-top    "<Frame xmlns="http://www.starlink.ac.uk/ast/xml/"/>",
                  an element with an attribute, at Skip 0
     wrapper      "<w><Frame/><Frame/></w>" at Skip 1, the case the Rust
                  port's quirks file records
     top-end-tag  "<Axis></Axis><Axis></Axis>" at Skip 0, the same
                  elements written with end tags, which read as two Axes
     wrapper-end-tag
                  "<w><Frame></Frame><Frame></Frame></w>" at Skip 1, the
                  same, which reads as two Frames
     written      the lines an XmlChan writes for a default Axis and then
                  a UnitMap, which it prints, the Axis being written as an
                  empty-element tag

   The program prints the class of each Object read, "read none", or the
   error status after AST's messages on standard error. */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "ast.h"

static const struct {
   const char *name;
   const char *document;
   int skip;
} CASES[] = {
   { "top", "<Axis/>", 0 },
   { "top-twice", "<Axis/><Axis/>", 0 },
   { "frame-top", "<Frame xmlns=\"http://www.starlink.ac.uk/ast/xml/\"/>", 0 },
   { "wrapper", "<w><Frame/><Frame/></w>", 1 },
   { "top-end-tag", "<Axis></Axis><Axis></Axis>", 0 },
   { "wrapper-end-tag", "<w><Frame></Frame><Frame></Frame></w>", 1 },
   { "written", NULL, 0 },
};

#define MAXLINES 16

/* The lines the source gives, and the next to give. */
static char *lines[ MAXLINES ];
static int nline = 0;
static int next = 0;

static const char *source( void ) {
   return next < nline ? lines[ next++ ] : NULL;
}

static void sink( const char *line ) {
   printf( "written: %s\n", line );
   if( nline < MAXLINES ) {
      lines[ nline ] = malloc( strlen( line ) + 1 );
      strcpy( lines[ nline++ ], line );
   }
}

int main( int argc, char **argv ) {
   AstObject *obj;
   AstXmlChan *chan;
   int i;
   int icase = -1;
   int ncase = (int) ( sizeof( CASES ) / sizeof( CASES[ 0 ] ) );
   int status = 0;

   setvbuf( stdout, NULL, _IONBF, 0 );
   for( i = 0; argc == 2 && i < ncase; i++ ) {
      if( !strcmp( argv[ 1 ], CASES[ i ].name ) ) icase = i;
   }
   if( icase < 0 ) {
      fprintf( stderr, "usage: xml_empty_element_reread CASE, CASE one of:" );
      for( i = 0; i < ncase; i++ ) fprintf( stderr, " %s", CASES[ i ].name );
      fprintf( stderr, "\n" );
      return 2;
   }
   astWatch( &status );
   if( CASES[ icase ].document ) {
      lines[ nline++ ] = (char *) CASES[ icase ].document;
      printf( "document: %s\n", CASES[ icase ].document );
   } else {
      chan = astXmlChan( NULL, sink, " " );
      astWrite( chan, astAxis( " " ) );
      astWrite( chan, astUnitMap( 1, " " ) );
      chan = astAnnul( chan );
   }
   printf( "Skip: %d\n", CASES[ icase ].skip );
   chan = astXmlChan( source, NULL, " " );
   astSetI( chan, "Skip", CASES[ icase ].skip );
   for( i = 0; i < 4; i++ ) {
      obj = astRead( chan );
      if( !astOK ) {
         printf( "status %d\n", status );
         break;
      }
      if( !obj ) {
         printf( "read none\n" );
         break;
      }
      printf( "read %s\n", astGetC( obj, "Class" ) );
      obj = astAnnul( obj );
   }
   return 0;
}
