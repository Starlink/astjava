/* xml_outputtext_overread: XmlChan's OutputText reads past the end of the
   text it cuts into lines when a cut falls at the end of that text.

   Writes the FrameSet of ast_tester/testxmlchan.c (a 2-D Frame with Title
   "A new title" joined to a SkyFrame by a 2-D UnitMap) through an XmlChan
   with the settings given as the one argument (default "XmlLength=12"),
   prints each line the sink receives between brackets, and reads the
   lines back through a default XmlChan, printing the class of the Object
   read or the error status, after AST's messages on standard error.

   At Indent 0 the document is one text, whose last cut falls at its end
   at XmlLength 7, 12 and 24, and what OutputText reads after the text is
   whatever is in memory there.  At Indent 1 WriteEnd cuts the document at
   each line feed and passes each piece to OutputText, so that at
   XmlLength 12, where the cut falls at the end of the piece
   "   </UnitMap>", OutputText reads on into the piece after it. */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "ast.h"

#define MAXLINES 1024

static char *lines[ MAXLINES ];
static int nline = 0;
static int next = 0;

static void sink( const char *line ) {
   printf( "[%s]\n", line );
   if( nline < MAXLINES ) {
      lines[ nline ] = malloc( strlen( line ) + 1 );
      strcpy( lines[ nline++ ], line );
   }
}

static const char *source( void ) {
   return next < nline ? lines[ next++ ] : NULL;
}

int main( int argc, char **argv ) {
   AstFrame *frame;
   AstFrameSet *fs;
   AstObject *obj;
   AstSkyFrame *sky;
   AstXmlChan *chan;
   const char *settings = argc > 1 ? argv[ 1 ] : "XmlLength=12";
   int status = 0;

   setvbuf( stdout, NULL, _IONBF, 0 );
   astWatch( &status );
   astBegin;
   sky = astSkyFrame( " " );
   frame = astFrame( 2, " " );
   astSetC( frame, "Title", "A new title" );
   fs = astFrameSet( frame, " " );
   astAddFrame( fs, AST__BASE, astUnitMap( 2, " " ), sky );

   printf( "Writing with \"%s\":\n", settings );
   chan = astXmlChan( NULL, sink, "%s", settings );
   astWrite( chan, fs );
   chan = astAnnul( chan );
   if( !astOK ) {
      printf( "The write failed, status %d\n", astStatus );
      astClearStatus;
   }

   printf( "Reading the %d lines back:\n", nline );
   chan = astXmlChan( source, NULL, " " );
   obj = astRead( chan );
   if( !astOK ) {
      printf( "The read failed, status %d\n", astStatus );
      astClearStatus;
   } else if( obj ) {
      printf( "Read a %s\n", astGetC( obj, "Class" ) );
   } else {
      printf( "Read nothing\n" );
   }
   astEnd;
   printf( "status %d\n", status );
   return 0;
}
