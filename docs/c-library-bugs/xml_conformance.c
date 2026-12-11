/* xml_conformance: the ways an XmlChan's reading and writing of XML depart
   from XML 1.0 (Fifth Edition, https://www.w3.org/TR/xml/) and Namespaces
   in XML 1.0 (Third Edition, https://www.w3.org/TR/xml-names/).

   Each reading case is a document that a conforming parser reads otherwise
   than C does: one it accepts and C refuses, one it refuses and C accepts,
   or one it reads with other values.  The case is read through an XmlChan
   whose source gives the document as one line, with the Skip given, until
   a read gives no Object or fails.  The program prints the case, what the
   standard requires and the section saying so, and what C does: the
   Objects read (for a Frame its Naxes and Title, for a KeyMap its entry
   Text), or the error status, after AST's messages on standard error.

   Each writing case writes an Object holding a string that an attribute
   value cannot carry as it is, through an XmlChan whose sink keeps the
   lines, prints the lines, and reads them back through an XmlChan whose
   source gives those lines in turn.  A string holding a tab, a line feed
   and a carriage return is a KeyMap entry, since astSetC cannot give a
   Title a line feed (astSet splits settings at line feeds) or a carriage
   return (astSetC turns it into a comma); one holding U+0001 is a Title.

   Each case runs in a child process, so that one C crashes on does not
   stop the others, and so that the line an XmlChan keeps between reads
   (in a static buffer, shared by every XmlChan) starts empty.  In what is
   printed, a byte outside printable ASCII is written "\xHH", and a tab,
   line feed, carriage return and backslash "\t", "\n", "\r" and "\\".  A
   document never starts with a comment, PI or DOCTYPE, which makes C read
   through a null prologue and crash; those cases start with a space. */
#define _POSIX_C_SOURCE 200809L
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/types.h>
#include <sys/wait.h>
#include <unistd.h>
#include "ast.h"

#define MAXREADS 8
#define MAXLINES 16

/* A reading case: its name, the Skip of each read, the document, and
   what the standard requires of it. */
typedef struct {
   const char *name;
   int skip;
   const char *input;
   const char *standard;
} ReadCase;

/* A writing case: its name, whether the string is a KeyMap entry or a
   Frame's Title, the string, and what the standard requires of it. */
typedef struct {
   const char *name;
   int keymap;
   const char *text;
   const char *standard;
} WriteCase;

static const ReadCase READS[] = {

/* Refused by C, accepted by the standard. */
   { "std-gt-in-value", 0,
     "<Frame><_attribute name=\"Title\" value=\"a>b\"/><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "well-formed: XML 1.0 section 2.3, [10] AttValue, allows \">\" in an "
     "attribute value, so the Title is \"a>b\"" },
   { "std-space-around-equals", 0,
     "<Frame><_attribute name = \"Naxes\" value=\"1\"/></Frame>",
     "well-formed: XML 1.0 section 3.1, [41] Attribute, joins the name and "
     "value with [25] Eq (section 2.8), which allows white space on either "
     "side of the \"=\"" },
   { "std-end-tag-space", 0,
     "<Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame >",
     "well-formed: XML 1.0 section 3.1, [42] ETag, allows white space "
     "before the \">\" of an end tag" },
   { "std-non-ascii-name", 0,
     "<Frame><_attribute name=\"Naxes\" value=\"1\"/><Ax\xC3\xA9></Ax\xC3\xA9></Frame>",
     "well-formed: XML 1.0 section 2.3, [4] NameStartChar and [4a] "
     "NameChar, allow letters outside ASCII, such as U+00E9, in a name" },

/* Accepted by C, refused by the standard. */
   { "std-no-space-between-attributes", 0,
     "<Frame><_attribute name=\"Naxes\"value=\"1\"/></Frame>",
     "not well-formed: XML 1.0 section 3.1, [40] STag and [44] "
     "EmptyElemTag, require white space before each attribute" },
   { "std-slash-in-attribute-name", 0,
     "<Frame><_attribute na/me=\"Naxes\" value=\"1\"/></Frame>",
     "not well-formed: \"/\" is not a [4a] NameChar (XML 1.0 section 2.3), "
     "so \"na/me\" is not the Name of a [41] Attribute (section 3.1)" },
   { "std-text-before-quote", 0,
     "<Frame><_attribute name=junk\"Naxes\" value=\"1\"/></Frame>",
     "not well-formed: XML 1.0 section 3.1, [41] Attribute, is Name Eq "
     "AttValue, and an [10] AttValue (section 2.3) starts with its quote" },
   { "std-lt-in-value", 0,
     "<Frame><_attribute name=\"Title\" value=\"a<b\"/><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "not well-formed: XML 1.0 section 2.3, [10] AttValue, excludes \"<\" "
     "from an attribute value" },
   { "std-repeated-attribute", 0,
     "<Frame><_attribute name=\"Title\" value=\"a\" value=\"b\"/><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "not well-formed: XML 1.0 section 3.1, WFC Unique Att Spec: an "
     "attribute name may appear only once in a tag" },
   { "std-forbidden-character-in-value", 0,
     "<Frame><_attribute name=\"Title\" value=\"a\x01" "b\"/><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "not well-formed: XML 1.0 section 2.2, [2] Char, excludes U+0001 from "
     "a document" },
   { "std-forbidden-character-in-comment", 0,
     " <!--a\xEF\xBF\xBF" "b--><Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "not well-formed: XML 1.0 section 2.2, [2] Char, excludes U+FFFF from "
     "a document, and section 2.5, [15] Comment, holds only Chars" },
   { "std-reference-to-forbidden-character", 0,
     "<Frame><_attribute name=\"Title\" value=\"a&#1;b\"/><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "not well-formed: XML 1.0 section 4.1, [66] CharRef and WFC Legal "
     "Character: \"&#1;\" refers to a character [2] Char excludes" },
   { "std-unknown-entity", 0,
     "<Frame><_attribute name=\"Title\" value=\"&nbsp;\"/><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "not well-formed: XML 1.0 section 4.1, WFC Entity Declared: a "
     "document without a DTD may refer only to the five entities of "
     "section 4.6" },
   { "std-bare-ampersand", 0,
     "<Frame><_attribute name=\"Title\" value=\"a & b\"/><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "not well-formed: XML 1.0 section 2.3, [10] AttValue, allows \"&\" "
     "only as the start of a [67] Reference (section 4.1)" },

/* Read by C with other values than the standard gives. */
   { "std-numeric-reference", 0,
     "<Frame><_attribute name=\"Title\" value=\"&#65;&#x42;\"/><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "well-formed: XML 1.0 section 4.1, [66] CharRef, and section 3.3.3: "
     "a character reference stands for its character, so the Title is "
     "\"AB\"" },
   { "std-attribute-value-white-space", 0,
     "<Frame><_attribute name=\"Title\" value=\"a\tb&#9;c\"/><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "well-formed: XML 1.0 section 3.3.3: a tab written as itself in an "
     "attribute value becomes a space, and \"&#9;\" a tab, so the Title is "
     "\"a b\\tc\"" },
   { "std-doctype-with-subset", 0,
     " <!DOCTYPE Frame [<!ENTITY t \"T\">]><Frame><_attribute name=\"Title\" value=\"&t;\"/><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "well-formed: XML 1.0 section 5.1 requires a non-validating processor "
     "to use the internal subset's declarations, and section 3.3.3 replaces "
     "\"&t;\" by the entity's replacement text, so the Title is \"T\"" },

/* Namespaces and the structure of the document. */
   { "std-unbound-prefix", 0,
     "<p:Frame><p:_attribute name=\"Naxes\" value=\"1\"/></p:Frame>",
     "not namespace-well-formed: Namespaces in XML 1.0 section 5, NSC "
     "Prefix Declared: the prefix \"p\" is declared nowhere" },
   { "std-empty-prefixed-uri", 1,
     "<p:w xmlns:p=\"\"><Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame></p:w>",
     "not namespace-well-formed: Namespaces in XML 1.0 section 5, NSC No "
     "Prefix Undeclaring: a declaration of a prefix may not have an empty "
     "value" },
   { "std-cdata-outside-skip1", 1,
     "<![CDATA[x]]><Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "not well-formed: XML 1.0 section 2.1, [1] document, and section "
     "2.8, [22] prolog, allow outside the root element only an XML "
     "declaration, a DOCTYPE and [27] Misc (a comment, PI or white "
     "space), and a [18] CDSect (section 2.7) is allowed only in [43] "
     "content (section 3.1)" },
   { "std-cdata-end-in-text", 1,
     "<w>]]><Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame></w>",
     "not well-formed: XML 1.0 section 2.4, [14] CharData, excludes \"]]>\"" },

/* Processing instructions, XML declarations and comments. */
   { "std-pi-target-not-name", 0,
     " <?1x y?><Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "not well-formed: XML 1.0 section 2.6, [17] PITarget, is a Name, and "
     "\"1x\" is not one ([4] NameStartChar, section 2.3)" },
   { "std-pi-target-colon", 0,
     " <?a:b y?><Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "not namespace-well-formed: Namespaces in XML 1.0 section 7: no "
     "processing instruction target contains a colon" },
   { "std-pi-target-empty", 0,
     " <?\?><Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "not well-formed: XML 1.0 section 2.6, [16] PI, requires a [17] "
     "PITarget, a Name, which is never empty" },
   { "std-xml-declaration-without-version", 0,
     "<?xml encoding=\"UTF-8\"?><Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "not well-formed: XML 1.0 section 2.8, [23] XMLDecl, requires [24] "
     "VersionInfo" },
   { "std-comment-ending-in-dash", 0,
     " <!--a---><Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "not well-formed: XML 1.0 section 2.5, [15] Comment, does not allow a "
     "comment ending in \"--->\"" },
   { "std-comment-dash-arrow", 0,
     " <!--->--><Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "well-formed: XML 1.0 section 2.5, [15] Comment: \"<!--->-->\" is the "
     "comment \"->\"" },
   { "std-comment-arrow", 0,
     " <!-->--><Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "well-formed: XML 1.0 section 2.5, [15] Comment: \"<!-->-->\" is the "
     "comment \">\"" },
   { "std-comment-double-dash-skipped", 1,
     "<w><!--a--b--><Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame></w>",
     "not well-formed: XML 1.0 section 2.5, [15] Comment: \"--\" may not "
     "occur in a comment, wherever the comment is" },
   { "std-pi-target-xml-skipped", 1,
     "<w><?XML x?><Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame></w>",
     "not well-formed: XML 1.0 section 2.6, [17] PITarget, excludes \"xml\" "
     "in any case, wherever the PI is" },

/* Tags. */
   { "std-slash-in-element-name", 0,
     "<Frame><_attribute name=\"Naxes\" value=\"1\"/><Ax/is label=\"Ax1\"/></Frame>",
     "not well-formed: \"/\" is not a [4a] NameChar (XML 1.0 section 2.3), "
     "so \"<Ax/is ...\" is neither a [40] STag nor a [44] EmptyElemTag "
     "(section 3.1)" },
   { "std-space-before-empty-end", 0,
     "<Frame><_attribute name=\"Naxes\" value=\"1\"/ ></_attribute></Frame>",
     "not well-formed: XML 1.0 section 3.1, [44] EmptyElemTag, ends \"/>\" "
     "with nothing between the \"/\" and \">\", and [40] STag allows no \"/\"" },
   { "std-leading-colon", 0,
     "<Frame><_attribute :name=\"Naxes\" value=\"1\"/></Frame>",
     "not namespace-well-formed: Namespaces in XML 1.0 section 7 requires "
     "an attribute name to be a [7] QName (section 4), and \":name\" is not "
     "one" },
   { "std-empty-declared-prefix", 0,
     "<Frame xmlns:=\"http://www.starlink.ac.uk/ast/xml/\"><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "not namespace-well-formed: the attribute name \"xmlns:\" is neither a "
     "[2] PrefixedAttName, \"xmlns:\" and an NCName (Namespaces in XML 1.0 "
     "section 3), nor a [7] QName (section 4)" },
   { "std-reference-in-namespace", 0,
     "<Frame xmlns=\"http://www.starlink.ac.uk/ast/xml&#47;\"><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "namespace-well-formed: Namespaces in XML 1.0 section 3 makes the "
     "namespace name the attribute's normalised value, in which \"&#47;\" "
     "is \"/\" (XML 1.0 section 3.3.3), so the Frame is in the AST "
     "namespace" },

/* Document type declarations. */
   { "std-doctype-literal-gt", 0,
     " <!DOCTYPE Frame SYSTEM \"a>b\"><Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "well-formed: XML 1.0 section 2.3, [11] SystemLiteral, may hold \">\", "
     "and the [28] doctypedecl (section 2.8) ends at the \">\" after it" },
   { "std-doctype-name", 0,
     " <!DOCTYPE 1Frame><Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "not well-formed: XML 1.0 section 2.8, [28] doctypedecl, requires a "
     "Name, and \"1Frame\" is not one ([4] NameStartChar, section 2.3)" },
   { "std-doctype-external-id", 0,
     " <!DOCTYPE Frame junk><Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "not well-formed: XML 1.0 section 2.8, [28] doctypedecl, allows only "
     "an [75] ExternalID (section 4.2.2), starting SYSTEM or PUBLIC, after "
     "the name" },
   { "std-doctype-system-without-space", 0,
     " <!DOCTYPE Frame SYSTEM\"frame.dtd\"><Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "not well-formed: XML 1.0 section 4.2.2, [75] ExternalID, requires "
     "white space after SYSTEM" },
   { "std-doctype-public-without-system", 0,
     " <!DOCTYPE Frame PUBLIC \"-//a//b\"><Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "not well-formed: XML 1.0 section 4.2.2, [75] ExternalID, requires a "
     "SystemLiteral after the PubidLiteral" },
   { "std-doctype-pubid-char", 0,
     " <!DOCTYPE Frame PUBLIC \"a{b\" \"frame.dtd\"><Frame><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "not well-formed: XML 1.0 section 2.3, [13] PubidChar, excludes \"{\" "
     "from a [12] PubidLiteral" },

/* Namespace rules. */
   { "std-attribute-repeated-by-namespace", 0,
     "<Frame xmlns:a=\"urn:x\" xmlns:b=\"urn:x\"><_attribute name=\"Naxes\" value=\"1\" a:v=\"1\" b:v=\"2\"/></Frame>",
     "not namespace-well-formed: Namespaces in XML 1.0 section 6.3, NSC "
     "Attributes Unique: \"a:v\" and \"b:v\" have one expanded name, \"a\" "
     "and \"b\" being bound to one namespace name" },
   { "std-xmlns-prefix-declared", 0,
     "<Frame xmlns:xmlns=\"urn:x\"><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "not namespace-well-formed: Namespaces in XML 1.0 section 3, NSC "
     "Reserved Prefixes and Namespace Names: the prefix \"xmlns\" must not "
     "be declared" },
   { "std-xml-prefix-rebound", 0,
     "<Frame xmlns:xml=\"urn:x\"><_attribute name=\"Naxes\" value=\"1\"/></Frame>",
     "not namespace-well-formed: Namespaces in XML 1.0 section 3, NSC "
     "Reserved Prefixes and Namespace Names: the prefix \"xml\" must not be "
     "bound to any namespace name but "
     "http://www.w3.org/XML/1998/namespace" },
};

static const WriteCase WRITES[] = {
   { "write-white-space", 1, "a\tb\nc\rd",
     "XML 1.0 section 3.3.3: a conforming parser reads a tab, line feed or "
     "carriage return written as itself in an attribute value as a space "
     "(after section 2.11 has made the carriage return a line feed), so "
     "they must be written \"&#9;\", \"&#10;\" and \"&#13;\" for the "
     "value to read back" },
   { "write-forbidden-character", 0, "a\x01" "b",
     "XML 1.0 section 2.2, [2] Char, excludes U+0001, and section 4.1, WFC "
     "Legal Character, excludes it as a character reference too, so no "
     "well-formed document holds this Title and the write must fail" },
};

/* The lines the current source gives, and the next to give. */
static const char *src_lines[ MAXLINES ];
static int src_n = 0;
static int src_i = 0;

static const char *source( void ) {
   return src_i < src_n ? src_lines[ src_i++ ] : NULL;
}

/* The lines the current sink has received. */
static char *sink_lines[ MAXLINES ];
static int sink_n = 0;

static void sink( const char *line ) {
   if( sink_n < MAXLINES ) {
      sink_lines[ sink_n ] = malloc( strlen( line ) + 1 );
      strcpy( sink_lines[ sink_n++ ], line );
   }
}

/* Print "text" with the escapes the header describes. */
static void print_escaped( const char *text ) {
   const unsigned char *c;

   for( c = (const unsigned char *) text; *c; c++ ) {
      if( *c == '\t' ) {
         fputs( "\\t", stdout );
      } else if( *c == '\n' ) {
         fputs( "\\n", stdout );
      } else if( *c == '\r' ) {
         fputs( "\\r", stdout );
      } else if( *c == '\\' ) {
         fputs( "\\\\", stdout );
      } else if( *c < 0x20 || *c > 0x7E ) {
         printf( "\\x%02X", *c );
      } else {
         putchar( *c );
      }
   }
}

/* The C name of an XmlChan read's error status. */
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

/* Read the source's lines through an XmlChan with Skip "skip" until a read
   gives no Object or fails, printing what each read gives. */
static void read_all( int skip ) {
   AstObject *obj;
   AstXmlChan *chan;
   const char *text;
   int i;

   src_i = 0;
   chan = astXmlChan( source, NULL, " " );
   astSetI( chan, "Skip", skip );
   for( i = 0; i < MAXREADS; i++ ) {
      obj = astRead( chan );
      if( !astOK ) {
         printf( "C: refused, status %s\n", status_name( astStatus ) );
         astClearStatus;
         break;
      }
      if( !obj ) {
         printf( "C: read none\n" );
         break;
      }
      printf( "C: read %s", astGetC( obj, "Class" ) );
      if( astIsAKeyMap( obj ) ) {
         if( astMapGet0C( (AstKeyMap *) obj, "Text", &text ) ) {
            printf( ", Text \"" );
            print_escaped( text );
            putchar( '"' );
         }
      } else if( astIsAFrame( obj ) ) {
         printf( ", Naxes %d, Title ", astGetI( obj, "Naxes" ) );
         if( astTest( obj, "Title" ) ) {
            putchar( '"' );
            print_escaped( astGetC( obj, "Title" ) );
            putchar( '"' );
         } else {
            printf( "not set" );
         }
      }
      putchar( '\n' );
      obj = astAnnul( obj );
   }
   chan = astAnnul( chan );
}

/* Run one reading case. */
static void run_read( const ReadCase *rc ) {
   src_lines[ 0 ] = rc->input;
   src_n = 1;
   read_all( rc->skip );
}

/* Run one writing case. */
static void run_write( const WriteCase *wc ) {
   AstKeyMap *keymap;
   AstObject *obj;
   AstXmlChan *chan;
   int i;

   if( wc->keymap ) {
      keymap = astKeyMap( " " );
      astMapPut0C( keymap, "Text", wc->text, NULL );
      obj = (AstObject *) keymap;
   } else {
      obj = (AstObject *) astFrame( 1, " " );
      astSetC( obj, "Title", wc->text );
   }
   sink_n = 0;
   chan = astXmlChan( NULL, sink, " " );
   astWrite( chan, obj );
   chan = astAnnul( chan );
   if( !astOK ) {
      printf( "C: refused, status %s\n", status_name( astStatus ) );
      astClearStatus;
      return;
   }
   for( i = 0; i < sink_n; i++ ) {
      printf( "C writes line %d: ", i + 1 );
      print_escaped( sink_lines[ i ] );
      putchar( '\n' );
      src_lines[ i ] = sink_lines[ i ];
   }
   src_n = sink_n;
   printf( "C reads the lines back:\n" );
   read_all( 0 );
}

/* Run "run( arg )" in a child process, and report a crash. */
static void in_child( void (*run)( const void * ), const void *arg ) {
   int wstatus;
   pid_t pid;

   pid = fork();
   if( pid < 0 ) {
      perror( "xml_conformance: fork" );
      exit( 1 );
   } else if( pid == 0 ) {
      int status = 0;
      astWatch( &status );
      astBegin;
      run( arg );
      astEnd;
      _exit( 0 );
   }
   if( waitpid( pid, &wstatus, 0 ) < 0 ) {
      perror( "xml_conformance: waitpid" );
      exit( 1 );
   }
   if( WIFSIGNALED( wstatus ) ) {
      printf( "C: crashed (signal %d)\n", WTERMSIG( wstatus ) );
   } else if( WEXITSTATUS( wstatus ) != 0 ) {
      printf( "C: crashed (exit status %d)\n", WEXITSTATUS( wstatus ) );
   }
}

static void read_case( const void *arg ) {
   run_read( (const ReadCase *) arg );
}

static void write_case( const void *arg ) {
   run_write( (const WriteCase *) arg );
}

int main( void ) {
   size_t i;

   setvbuf( stdout, NULL, _IONBF, 0 );
   for( i = 0; i < sizeof( READS ) / sizeof( READS[ 0 ] ); i++ ) {
      printf( "== %s\n", READS[ i ].name );
      printf( "input: " );
      print_escaped( READS[ i ].input );
      printf( "\nSkip: %d\n", READS[ i ].skip );
      printf( "standard: %s\n", READS[ i ].standard );
      in_child( read_case, &READS[ i ] );
   }
   for( i = 0; i < sizeof( WRITES ) / sizeof( WRITES[ 0 ] ); i++ ) {
      printf( "== %s\n", WRITES[ i ].name );
      printf( "%s: \"", WRITES[ i ].keymap ? "KeyMap entry Text" : "Title" );
      print_escaped( WRITES[ i ].text );
      printf( "\"\nstandard: %s\n", WRITES[ i ].standard );
      in_child( write_case, &WRITES[ i ] );
   }
   return 0;
}
