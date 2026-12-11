/* xmlchan_write_probe -- the lines the pinned C library's XmlChan writes for
 * an Object, and what an XmlChan reads back from them.
 *
 * Each case writes one Object through an XmlChan with the attributes given,
 * to a sink that keeps the lines, then reads the lines back through a
 * default XmlChan whose source gives them in turn.  It prints "== <name>",
 * the attributes, "line <n>: [<text>]" for each line the sink received, and
 * then what the read gives: "read <Class>", with ", Title [<text>]" for a
 * Frame and ", Text [<text>]" for a KeyMap, or "read none".  A write or read
 * that fails prints C's messages (standard error merged, with standard
 * output unbuffered so that they fall within their case) and then
 * "status <name>", the C name of the error code.  In a line or a string, a
 * byte outside printable ASCII is written "\xHH", and a backslash "\\".
 *
 * Each case runs in a child process, as the line an XmlChan reads is kept
 * in a static buffer that every XmlChan shares.
 *
 * The Objects:
 *
 *   frameset: the FrameSet of testxmlchan.c, a Frame of two axes with Title
 *       "A new title" and a SkyFrame joined by a UnitMap of two axes.
 *   cmpmap: a series CmpMap of two UnitMaps of one axis.
 *   frame1, frame2: a Frame of one or two axes whose Title is the case's
 *       string, set with astSetC.
 *   keymap: a KeyMap whose entry "Text" is the case's string, which may
 *       hold a line feed or a carriage return where a Title cannot (astSet
 *       splits a setting at a line feed, and astSetC turns a carriage return
 *       into a comma).
 *
 * The cases:
 *
 *   cmpmap-len21, frame-words-len30, frame-words-len20, frameset-len10:
 *       lines cut by OutputText at XmlLength 21, 30, 20 and 10.
 *   frameset-indent-len12: at Indent 1 and XmlLength 12 the piece
 *       "</UnitMap>" of the line "   </UnitMap>" ends where OutputText
 *       cuts, and OutputText reads on past the end of the line into the
 *       next, writing an empty line and "t>".
 *   frame-utf8-len10: a Title of characters of two, three and four bytes
 *       in UTF-8, cut by OutputText at XmlLength 10 inside some of them.
 *   frameset-ivoa: XmlFormat IVOA, in which C writes as in NATIVE.
 *   frameset-indent-negative: Indent -1, which lays the text out as any
 *       Indent but 0 does.
 *   keymap-white-space: a tab, a line feed and a carriage return in a
 *       value, written as they are, the carriage return as a line feed.
 *   keymap-special: the five characters XML escapes, a tab and a line feed.
 *   frame-forbidden: U+0001 in a Title, which XML 1.0 does not allow. */
#define _POSIX_C_SOURCE 200809L
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/types.h>
#include <sys/wait.h>
#include <unistd.h>
#include "ast.h"

#define MAXLINES 400

/* A case: its name, the Object, its string, and the XmlChan's attributes. */
typedef struct {
   const char *name;
   const char *object;
   const char *text;
   const char *attrs;
} Case;

static const Case CASES[] = {
   { "cmpmap-len21", "cmpmap", NULL, "XmlLength=21" },
   { "frame-words-len30", "frame1", "A title of several words", "XmlLength=30" },
   { "frame-words-len20", "frame2", "A new title with several words inside it",
     "XmlLength=20" },
   { "frameset-len10", "frameset", NULL, "XmlLength=10" },
   { "frameset-indent-len12", "frameset", NULL, "Indent=1,XmlLength=12" },
   { "frame-utf8-len10", "frame1",
     "\xC3\xA9\xE6\x97\xA5\xE6\x9C\xAC\xF0\x9D\x94\xB8 "
     "\xC3\xA9\xC3\xA9\xE6\x97\xA5\xE6\x9C\xAC\xF0\x9D\x94\xB8"
     "\xC3\xA9\xE6\x97\xA5\xE6\x9C\xAC\xF0\x9D\x94\xB8 "
     "\xC3\xA9\xE6\x97\xA5\xE6\x9C\xAC\xF0\x9D\x94\xB8"
     "\xC3\xA9\xE6\x97\xA5\xE6\x9C\xAC\xF0\x9D\x94\xB8",
     "XmlLength=10" },
   { "frameset-ivoa", "frameset", NULL, "XmlFormat=ivoa" },
   { "frameset-indent-negative", "frameset", NULL, "Indent=-1" },
   { "keymap-white-space", "keymap", "a\tb\nc\rd", " " },
   { "keymap-special", "keymap", "<a> & \"b\" 'c'\tx\ny", " " },
   { "frame-forbidden", "frame1", "a\x01" "b", " " },
};

/* The lines the sink has received, which the source gives in turn. */
static char *lines[ MAXLINES ];
static int nline = 0;
static int next = 0;

static void sink( const char *line ) {
   if( nline < MAXLINES ) {
      lines[ nline ] = malloc( strlen( line ) + 1 );
      strcpy( lines[ nline++ ], line );
   }
}

static const char *source( void ) {
   return next < nline ? lines[ next++ ] : NULL;
}

/* Print "text" with the escapes the header describes. */
static void print_escaped( const char *text ) {
   const unsigned char *c;

   for( c = (const unsigned char *) text; *c; c++ ) {
      if( *c == '\\' ) {
         fputs( "\\\\", stdout );
      } else if( *c < 0x20 || *c > 0x7E ) {
         printf( "\\x%02X", *c );
      } else {
         putchar( *c );
      }
   }
}

/* The C name of an error status. */
static const char *status_name( int code ) {
   static char buf[ 32 ];

   if( code == AST__BADIN ) return "AST__BADIN";
   if( code == AST__XMLCM ) return "AST__XMLCM";
   if( code == AST__XMLNM ) return "AST__XMLNM";
   if( code == AST__XMLPT ) return "AST__XMLPT";
   if( code == AST__XMLWF ) return "AST__XMLWF";
   snprintf( buf, sizeof( buf ), "%d", code );
   return buf;
}

/* The Object of a case. */
static AstObject *make( const Case *c ) {
   AstFrame *frame;
   AstFrameSet *fs;
   AstKeyMap *keymap;

   if( !strcmp( c->object, "frameset" ) ) {
      frame = astFrame( 2, " " );
      astSetC( frame, "Title", "A new title" );
      fs = astFrameSet( frame, " " );
      astAddFrame( fs, 1, astUnitMap( 2, " " ), astSkyFrame( " " ) );
      return (AstObject *) fs;
   } else if( !strcmp( c->object, "cmpmap" ) ) {
      return (AstObject *) astCmpMap( astUnitMap( 1, " " ), astUnitMap( 1, " " ), 1, " " );
   } else if( !strcmp( c->object, "frame1" ) || !strcmp( c->object, "frame2" ) ) {
      frame = astFrame( c->object[ 5 ] - '0', " " );
      astSetC( frame, "Title", c->text );
      return (AstObject *) frame;
   } else {
      keymap = astKeyMap( " " );
      astMapPut0C( keymap, "Text", c->text, NULL );
      return (AstObject *) keymap;
   }
}

/* Run one case. */
static void run( const Case *c ) {
   AstObject *obj;
   AstXmlChan *chan;
   const char *text;
   int i;

   obj = make( c );
   chan = astXmlChan( NULL, sink, " " );
   astSet( chan, "%s", c->attrs );
   astWrite( chan, obj );
   chan = astAnnul( chan );
   for( i = 0; i < nline; i++ ) {
      printf( "line %d: [", i + 1 );
      print_escaped( lines[ i ] );
      printf( "]\n" );
   }
   if( !astOK ) {
      printf( "status %s\n", status_name( astStatus ) );
      astClearStatus;
      return;
   }
   chan = astXmlChan( source, NULL, " " );
   obj = astRead( chan );
   if( !astOK ) {
      printf( "status %s\n", status_name( astStatus ) );
      astClearStatus;
      return;
   }
   if( !obj ) {
      printf( "read none\n" );
      return;
   }
   printf( "read %s", astGetC( obj, "Class" ) );
   if( astIsAKeyMap( obj ) ) {
      if( astMapGet0C( (AstKeyMap *) obj, "Text", &text ) ) {
         printf( ", Text [" );
         print_escaped( text );
         putchar( ']' );
      }
   } else if( astIsAFrame( obj ) ) {
      printf( ", Title [" );
      print_escaped( astGetC( obj, "Title" ) );
      putchar( ']' );
   }
   putchar( '\n' );
}

int main( void ) {
   int wstatus;
   pid_t pid;
   size_t i;

   setvbuf( stdout, NULL, _IONBF, 0 );
   for( i = 0; i < sizeof( CASES ) / sizeof( CASES[ 0 ] ); i++ ) {
      printf( "== %s\n", CASES[ i ].name );
      printf( "attributes: %s\n", CASES[ i ].attrs );
      pid = fork();
      if( pid < 0 ) {
         perror( "xmlchan_write_probe: fork" );
         return 1;
      } else if( pid == 0 ) {
         int status = 0;
         astWatch( &status );
         astBegin;
         run( &CASES[ i ] );
         astEnd;
         _exit( 0 );
      }
      if( waitpid( pid, &wstatus, 0 ) < 0 ) {
         perror( "xmlchan_write_probe: waitpid" );
         return 1;
      }
      if( !WIFEXITED( wstatus ) || WEXITSTATUS( wstatus ) != 0 ) printf( "crashed\n" );
   }
   return 0;
}

/* The output is committed as JSON, since the lines hold names of C's, such
 * as Currnt, that the spelling check of text files would take for typos. */

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11
 * probes.sh source: name
 * probes.sh stderr: merged
 * probes.sh output: xmlchan_write_probe.json build-ast
 */
