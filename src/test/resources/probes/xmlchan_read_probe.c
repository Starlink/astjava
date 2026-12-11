/* xmlchan_read_probe -- what the pinned C library's XmlChan reads from each
 * document of a cases file, the probe's argument (xmlchan_read_cases.txt):
 * the Objects it reads, or the error it refuses the document with.
 *
 * The cases file holds blocks, each a line
 *
 *    == <name> [skip=<s>[,<s>...]] [format=<f>]
 *
 * followed by the lines the XmlChan's source gives, in turn.  "skip" gives
 * the Skip attribute of each read in turn, the last repeated (0 when not
 * given), and "format" the XmlFormat attribute (unset when not given).  A
 * line starting with "#" is a comment; in a source line "\t", "\r", "\\" and
 * "\xHH" stand for a tab, a carriage return, a backslash and the byte HH (the
 * lines being UTF-8).
 *
 * For each case: "== <name>", then, for each read until one gives no Object
 * or fails, "read <Class>" and the Object's dump through a default Channel,
 * or "read none"; a failure gives C's messages (standard error merged, with
 * standard output unbuffered so that they fall within their case) and then
 * "status <name>", the C name of the error code.  Each case is read in a
 * child process, so that a case C crashes on ends with "crashed" and the
 * next starts afresh.
 *
 * The refusal sites of xml.c the cases reach, each named in a case "c-<site>"
 * (the departures from XML 1.0 and Namespaces in XML are the cases
 * "std-<case>"):
 *
 *   ReadContent: :6253 (end of the input inside an element, between items
 *       and inside markup), :6259 (end of the input inside markup outside
 *       every element), :6313 (text in an element left open by a read at
 *       Skip 1, read at Skip 0), :6352 and :6355 ("<>"), :6406 and :6410
 *       ("<!" and another character), :6451 and :6455 ("<!-" and another
 *       character), :6469 and :6473 ("<![" and a name not CDATA), :6485 and
 *       :6489 ("<![" and eight bytes with no "["), :6526 and :6530 (an
 *       attribute with no "="), :6556 (no quote before ">"), :6568 and :6583
 *       (">" in a value), :6599 and :6603 ("<!D" not "<!DOCTYPE"), :6615 and
 *       :6619 ("<!D" and thirteen bytes with no space), :6697 (text after
 *       a DOCTYPE's internal subset), :6724 (an XML declaration in the body),
 *       :6740 (a PI in an element left open, at Skip 0), :6766 (a PI with no
 *       target), :6788 (an end tag naming another element), :6795 (an end
 *       tag with no element open), :6802 ("</>"), :6880 (a comment in an
 *       element left open, at Skip 0), :6919 and :6923 (a CDATA section in
 *       an element left open, or outside every element, at Skip 0), :6963 (a
 *       value with no attribute name), :6985 (a DOCTYPE in the body), :6991
 *       (a second DOCTYPE), :7022 (a second root element), :7045 and :7049
 *       (an element not wanted, in an element left open or outside every
 *       element, at Skip 0).
 *   CheckName (:3052, :3057 and :3063), through InitXmlElement (an element
 *       name and its prefix), InitXmlAttribute (astXmlAddAttr: an attribute
 *       name and its prefix), InitXmlNamespace (a namespace prefix) and
 *       CheckPrefName (an end tag's name and its prefix).
 *   InitXmlCom (:4656): "--" in a comment.
 *   InitXmlPI (:5102): a PI target of "xml" in another case.
 *   astXmlAddCharData (:986): character data outside every element.
 *
 * The sites no XmlChan reaches:
 *
 *   ReadContent :6263: the end of the input in markup outside every element
 *       with no markup saved; "msg" holds every character from the "<" in
 *       states above 1.
 *   ReadContent :6317, :6744, :6884: the branch for no parent inside a test
 *       that there is one.
 *   ReadContent :6703, :7004, :7096 (an illegal state), :6942 (no element at
 *       state 107) and :6976 (none at state 108): the states and the element
 *       of a start tag are always set.
 *   ReadContent :6831, :6848, :6864: a start tag with no name; state 6
 *       starts with the character after the "<" in the name.
 *   ReadContent :6905: a comment with no text; "<!-->", the only way to it,
 *       ends at :6502, which writes through the null text pointer first.
 *   ReadContent :6930: a CDATA section with no text; the "]]" of its end is
 *       always stored before the ">" is read.
 *   CheckName :3046: a null name; no caller passes one where it is required.
 *   InitXmlWhite :4546: astXmlAddCharData gives it only white text.
 *
 * A comment, PI or DOCTYPE before anything else in a document makes
 * ReadContent read through a null prologue, so the cases put white space or
 * an element before them. */
#define _POSIX_C_SOURCE 200809L
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/types.h>
#include <sys/wait.h>
#include <unistd.h>
#include "ast.h"

#define MAXLINES 64
#define MAXLINE 4096
#define MAXREADS 8

/* The C names of the error codes a case can end with. */
static const struct {
   const char *name;
   int code;
} CODES[] = {
   { "AST__BADIN", AST__BADIN },
   { "AST__INTER", AST__INTER },
   { "AST__LDERR", AST__LDERR },
   { "AST__RDERR", AST__RDERR },
   { "AST__XMLCM", AST__XMLCM },
   { "AST__XMLIT", AST__XMLIT },
   { "AST__XMLNM", AST__XMLNM },
   { "AST__XMLPT", AST__XMLPT },
   { "AST__XMLWF", AST__XMLWF },
};

/* The source lines of the case being read, and the next to give. */
static char *lines[ MAXLINES ];
static int nline = 0;
static int iline = 0;

static const char *source( void ) {
   return iline < nline ? lines[ iline++ ] : NULL;
}

/* Print "status <name>" for the error code "code". */
static void print_status( int code ) {
   int i;

   for( i = 0; i < (int) ( sizeof( CODES ) / sizeof( CODES[ 0 ] ) ); i++ ) {
      if( CODES[ i ].code == code ) {
         printf( "status %s\n", CODES[ i ].name );
         return;
      }
   }
   printf( "status %d\n", code );
}

/* Read the case whose source lines are stored, with Skip "skips[ i ]" for
   read i (the last repeated) and XmlFormat "format" if it is not empty, in
   a child process. */
static void run( const int *skips, int nskip, const char *format ) {
   AstChannel *dump;
   AstObject *obj;
   AstXmlChan *chan;
   int i;
   int wstatus;
   pid_t pid;

   pid = fork();
   if( pid < 0 ) {
      perror( "xmlchan_read_probe: fork" );
      exit( 1 );
   } else if( pid > 0 ) {
      if( waitpid( pid, &wstatus, 0 ) < 0 ) {
         perror( "xmlchan_read_probe: waitpid" );
         exit( 1 );
      }
      if( WIFSIGNALED( wstatus ) ) printf( "crashed\n" );
      return;
   }

   astBegin;
   iline = 0;
   chan = astXmlChan( source, NULL, " " );
   if( format[ 0 ] ) astSet( chan, "XmlFormat=%s", format );
   dump = astChannel( NULL, NULL, " " );
   for( i = 0; i < MAXREADS; i++ ) {
      astSetI( chan, "Skip", skips[ i < nskip ? i : nskip - 1 ] );
      obj = astRead( chan );
      if( !astOK ) {
         print_status( astStatus );
         astClearStatus;
         break;
      }
      if( !obj ) {
         printf( "read none\n" );
         break;
      }
      printf( "read %s\n", astGetC( obj, "Class" ) );
      astWrite( dump, obj );
      obj = astAnnul( obj );
   }
   astEnd;
   _exit( 0 );
}

/* The source line "text" with its escapes replaced, in a new string. */
static char *unescape( const char *text ) {
   char *result;
   char *d;
   const char *c;
   unsigned int byte;

   result = malloc( strlen( text ) + 1 );
   d = result;
   for( c = text; *c; c++ ) {
      if( *c != '\\' ) {
         *( d++ ) = *c;
      } else if( c[ 1 ] == 't' ) {
         *( d++ ) = '\t';
         c++;
      } else if( c[ 1 ] == 'r' ) {
         *( d++ ) = '\r';
         c++;
      } else if( c[ 1 ] == '\\' ) {
         *( d++ ) = '\\';
         c++;
      } else if( c[ 1 ] == 'x' && sscanf( c + 2, "%2x", &byte ) == 1 ) {
         *( d++ ) = (char) byte;
         c += 3;
      } else {
         fprintf( stderr, "xmlchan_read_probe: bad escape in \"%s\"\n", text );
         exit( 1 );
      }
   }
   *d = '\0';
   return result;
}

/* Read the header of a case, "== <name> [skip=...] [format=...]", into
   "skips", "nskip" and "format", and print its title. */
static void header( char *line, int *skips, int *nskip, char *format ) {
   char *word;
   char *next;
   char *s;
   int first;

   skips[ 0 ] = 0;
   *nskip = 1;
   format[ 0 ] = '\0';
   first = 1;
   for( word = line + 3; *word; word = next ) {
      next = strchr( word, ' ' );
      if( next ) {
         *( next++ ) = '\0';
      } else {
         next = word + strlen( word );
      }
      if( !*word ) continue;
      if( first ) {
         printf( "== %s\n", word );
         first = 0;
      } else if( !strncmp( word, "skip=", 5 ) ) {
         *nskip = 0;
         for( s = word + 5; *s && *nskip < MAXREADS; s++ ) {
            skips[ ( *nskip )++ ] = atoi( s );
            while( *s && *s != ',' ) s++;
            if( !*s ) break;
         }
      } else if( !strncmp( word, "format=", 7 ) ) {
         snprintf( format, 16, "%s", word + 7 );
      } else {
         fprintf( stderr, "xmlchan_read_probe: unknown key %s\n", word );
         exit( 1 );
      }
   }
}

int main( int argc, char **argv ) {
   FILE *fd;
   char buf[ MAXLINE ];
   char format[ 16 ];
   int skips[ MAXREADS ];
   int inside;
   int nskip;
   size_t n;

   setvbuf( stdout, NULL, _IONBF, 0 );
   if( argc != 2 || !( fd = fopen( argv[ 1 ], "r" ) ) ) {
      fprintf( stderr, "usage: xmlchan_read_probe <cases file>\n" );
      return 1;
   }
   inside = 0;
   nskip = 1;
   skips[ 0 ] = 0;
   format[ 0 ] = '\0';
   while( fgets( buf, sizeof( buf ), fd ) ) {
      n = strlen( buf );
      if( n && buf[ n - 1 ] == '\n' ) buf[ --n ] = '\0';
      if( buf[ 0 ] == '#' ) continue;
      if( !strncmp( buf, "== ", 3 ) ) {
         if( inside ) run( skips, nskip, format );
         while( nline > 0 ) free( lines[ --nline ] );
         header( buf, skips, &nskip, format );
         inside = 1;
      } else if( inside ) {
         if( nline == MAXLINES ) {
            fprintf( stderr, "xmlchan_read_probe: too many lines\n" );
            return 1;
         }
         lines[ nline++ ] = unescape( buf );
      }
   }
   if( inside ) run( skips, nskip, format );
   fclose( fd );
   return 0;
}

/* The output is committed as JSON, since a message may quote a carriage
 * return C read, which the hooks fixing a text file's line ends would change. */

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11
 * probes.sh source: name
 * probes.sh args: src/test/resources/probes/xmlchan_read_cases.txt
 * probes.sh stderr: merged
 * probes.sh output: xmlchan_read_probe.json build-ast
 */
