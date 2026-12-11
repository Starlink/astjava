/* xmlchan_attrib_probe -- XmlChan's attributes, set, got, tested and cleared
 * by name, and its Native dump, in the pinned C library.
 *
 * Each case starts with a line "== <name>"; C's error messages go to
 * standard error, with standard output unbuffered so that they fall within
 * their case, and a failure is followed by its "status" line.
 *
 *   defaults: astGetC of XmlFormat, XmlLength, XmlPrefix, Comment, Full and
 *       Indent of a default XmlChan, with astTest of each.
 *   set <attribute>=<value>: astSet of the setting, then astGetC and astTest
 *       of the attribute; each of XmlFormat's names in full, in other cases
 *       and abbreviated, and one it does not know; XmlLength negative and
 *       with trailing text; XmlPrefix empty.
 *   clear after <setting>: astClear of the attribute after the set, then
 *       astGetC and astTest.
 *   XmlIndent: astGetC and astSet of the name jniast's XmlIndent had, which
 *       C replaced with Channel's Indent.
 *   show default, show set: astShow of a default XmlChan and of one with
 *       XmlLength, XmlFormat and XmlPrefix set (the Native dump).
 *   show set comment: the same with Comment, Full and Indent set too.
 *   copy: astGetC of XmlFormat of a copy of an XmlChan with it set. */
#include <stdio.h>
#include <string.h>
#include "ast.h"

static void report( AstXmlChan *chan, const char *attr ) {
   const char *v;

   v = astGetC( chan, attr );
   if( !astOK ) {
      printf( "get %s: status %d\n", attr, astStatus );
      astClearStatus;
   } else {
      printf( "get %s: [%s]\n", attr, v );
   }
   printf( "test %s: %d\n", attr, astTest( chan, attr ) );
   if( !astOK ) astClearStatus;
}

static void set( const char *setting, const char *attr ) {
   AstXmlChan *chan;

   astBegin;
   printf( "== set %s\n", setting );
   chan = astXmlChan( NULL, NULL, " " );
   astSet( chan, "%s", setting );
   if( !astOK ) {
      printf( "status %d\n", astStatus );
      astClearStatus;
   }
   report( chan, attr );
   printf( "== clear after %s\n", setting );
   astClear( chan, attr );
   if( !astOK ) {
      printf( "status %d\n", astStatus );
      astClearStatus;
   }
   report( chan, attr );
   astEnd;
}

static void show( const char *name, const char *attrs ) {
   AstXmlChan *chan;

   astBegin;
   printf( "== %s\n", name );
   chan = astXmlChan( NULL, NULL, "%s", attrs );
   astShow( chan );
   astEnd;
}

int main( void ) {
   const char *settings[][ 2 ] = {
      { "XmlFormat=quoted", "XmlFormat" },
      { "XmlFormat=Ivoa", "XmlFormat" },
      { "XmlFormat=NATIVE", "XmlFormat" },
      { "XmlFormat=Q", "XmlFormat" },
      { "XmlFormat=QUOTEDX", "XmlFormat" },
      { "XmlFormat=", "XmlFormat" },
      { "XmlFormat=junk", "XmlFormat" },
      { "XmlLength=-5", "XmlLength" },
      { "XmlLength=72", "XmlLength" },
      { "XmlLength=72x", "XmlLength" },
      { "XmlPrefix=ast", "XmlPrefix" },
      { "XmlPrefix=", "XmlPrefix" },
      { "Comment=1", "Comment" },
      { "Full=1", "Full" },
      { "Indent=2", "Indent" }
   };
   AstXmlChan *chan, *copy;
   const char *attrs[] = { "XmlFormat", "XmlLength", "XmlPrefix", "Comment",
                           "Full", "Indent" };
   int i;

   setvbuf( stdout, NULL, _IONBF, 0 );

   astBegin;
   printf( "== defaults\n" );
   chan = astXmlChan( NULL, NULL, " " );
   for( i = 0; i < 6; i++ ) report( chan, attrs[ i ] );
   astEnd;

   for( i = 0; i < (int) ( sizeof( settings )/sizeof( settings[ 0 ] ) ); i++ ) {
      set( settings[ i ][ 0 ], settings[ i ][ 1 ] );
   }

   astBegin;
   printf( "== XmlIndent\n" );
   chan = astXmlChan( NULL, NULL, " " );
   report( chan, "XmlIndent" );
   astSet( chan, "XmlIndent=1" );
   if( !astOK ) {
      printf( "status %d\n", astStatus );
      astClearStatus;
   }
   astEnd;

   show( "show default", " " );
   show( "show set", "XmlLength=60,XmlFormat=quoted,XmlPrefix=ast" );
   show( "show set comment",
         "XmlLength=60,XmlFormat=quoted,XmlPrefix=ast,Comment=1,Full=1,Indent=2" );

   astBegin;
   printf( "== copy\n" );
   chan = astXmlChan( NULL, NULL, "XmlFormat=ivoa,XmlLength=7,XmlPrefix=x" );
   copy = astCopy( chan );
   for( i = 0; i < 3; i++ ) report( copy, attrs[ i ] );
   astEnd;

/* write <setting>: astWrite of a ZoomMap through an XmlChan with XmlPrefix
   set by the setting and no sink, so that the lines go to standard output,
   then the status if the write fails.  The last setting's value is U+00E9
   in UTF-8.  (This case comes after the others so that the line numbers
   their messages give stay as they are.) */
   {
      const char *prefixes[] = { "XmlPrefix=ast", "XmlPrefix=1ast", "XmlPrefix=a:b",
                                 "XmlPrefix=", "XmlPrefix=xml", "XmlPrefix=xmlns",
                                 "XmlPrefix=\xC3\xA9" };

      for( i = 0; i < (int) ( sizeof( prefixes )/sizeof( prefixes[ 0 ] ) ); i++ ) {
         astBegin;
         printf( "== write %s\n", prefixes[ i ] );
         chan = astXmlChan( NULL, NULL, " " );
         astSet( chan, "%s", prefixes[ i ] );
         astWrite( chan, astZoomMap( 1, 2.0, " " ) );
         if( !astOK ) {
            printf( "status %d\n", astStatus );
            astClearStatus;
         }
         astEnd;
      }
   }
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11
 * probes.sh source: name
 * probes.sh stderr: merged
 * probes.sh output: xmlchan_attrib_probe.out build-ast
 */
