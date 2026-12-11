/* xml_readcontent_crashes: badly formed XML, and some well-formed XML, that
   makes ReadContent (xml.c) pass a null string to "%s", use an element it
   failed to make, write through a null pointer or before a buffer, or read
   through a null prologue.  The argument names the case, whose document an
   XmlChan reads at Skip 0:

     end-tag            "<Frame></1Frame>": CheckPrefName refuses the end
                        tag's name, and the next message formats the
                        enclosing tag astXmlGetTag no longer gives
     value-name         "<Frame =>": a value with no attribute name, whose
                        message formats the null name
     empty-tag-name     "<Frame><1a/></Frame>": CheckName refuses the name
                        of an empty-element tag, and state 103 marks the
                        element it failed to make as complete
     start-tag-name     "<1Frame>": CheckName refuses the name of a start
                        tag outside every element, and state 200 makes the
                        element it failed to make the root
     comment-arrow      " <!-->--><Frame/>": state 10 takes the dashes of
                        "<!--" as the end of the comment and writes through
                        its null text
     comment-dash-arrow " <!--->--><Frame/>": the same, with one character
                        of text, writes one byte before it
     prologue-comment   "<!--c--><Frame/>", prologue-pi "<?p x?><Frame/>"
     and prologue-doctype "<!DOCTYPE Frame><Frame/>": the first item's
                        branch reads the DOCTYPE of a prologue that does
                        not exist yet

   The program prints the class of each Object read, "read none", or the
   error status after AST's messages on standard error. */
#include <stdio.h>
#include <string.h>
#include "ast.h"

static const struct {
   const char *name;
   const char *document;
} CASES[] = {
   { "end-tag", "<Frame></1Frame>" },
   { "value-name", "<Frame =>" },
   { "empty-tag-name", "<Frame><1a/></Frame>" },
   { "start-tag-name", "<1Frame>" },
   { "comment-arrow", " <!-->--><Frame/>" },
   { "comment-dash-arrow", " <!--->--><Frame/>" },
   { "prologue-comment", "<!--c--><Frame/>" },
   { "prologue-pi", "<?p x?><Frame/>" },
   { "prologue-doctype", "<!DOCTYPE Frame><Frame/>" },
};

static const char *document = NULL;

static const char *source( void ) {
   const char *result = document;
   document = NULL;
   return result;
}

int main( int argc, char **argv ) {
   AstObject *obj;
   AstXmlChan *chan;
   int i;
   int ncase = (int) ( sizeof( CASES ) / sizeof( CASES[ 0 ] ) );
   int status = 0;

   setvbuf( stdout, NULL, _IONBF, 0 );
   for( i = 0; argc == 2 && i < ncase; i++ ) {
      if( !strcmp( argv[ 1 ], CASES[ i ].name ) ) document = CASES[ i ].document;
   }
   if( !document ) {
      fprintf( stderr, "usage: xml_readcontent_crashes CASE, CASE one of:" );
      for( i = 0; i < ncase; i++ ) fprintf( stderr, " %s", CASES[ i ].name );
      fprintf( stderr, "\n" );
      return 2;
   }
   printf( "document: %s\n", document );
   astWatch( &status );
   chan = astXmlChan( source, NULL, " " );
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
