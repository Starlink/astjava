/* stcs_two_documents_probe -- how an StcsChan of the pinned C library reads
 * a source that holds more than one STC-S description (stcschan.c Read,
 * ReadProps and GetNextWord).
 *
 * Each case starts with a line "== <name>" and gives its lines of text to
 * one StcsChan, which is read four times.  A "read" line gives, for each
 * read, the class of what was read ("-" for nothing), the status, and the
 * number of lines the source had given when the read returned.  A line
 * GAP is one at which the source says that it has no more, once.
 *
 * Each case "cut_<i>" cuts one description after each of its words.  A
 * "cut" line gives the number of words, and the class and status of what
 * is read.  The cuts at which C reads a null pointer are left out: those
 * after "unit" and after the type of a redshift, and one after "Position". */
#include <stdio.h>
#include <string.h>
#include "ast.h"

static const char **lines;
static int nline;
static const char GAP[] = "GAP";

static const char *source( void ) {
   const char *line = lines[ nline ];
   if( line ) nline++;
   return line == GAP ? NULL : line;
}

/* Whether C reads a null pointer in a description that ends at "end", the
   end of its last word, which starts at "word". */
static int crashes( const char *text, const char *word, const char *end ) {
   const char *red = strstr( text, "Redshift" );
   size_t n = (size_t) ( end - word );
   if( n == 8 && !strncmp( word, "Position", n ) ) return word != text;
   if( !red || word <= red ) return 0;
   return ( n == 4 && !strncmp( word, "unit", n ) ) ||
          ( n == 8 && !strncmp( word, "VELOCITY", n ) );
}

static void cut_all( int icase, const char *text ) {
   const char *end = text;
   const char *one[ 2 ] = { NULL, NULL };
   char buf[ 1000 ];
   int nword = 0;
   printf( "== cut_%d\n", icase );
   while( *end ) {
      AstStcsChan *ch;
      AstObject *obj;
      const char *word = end + ( *end == ' ' );
      end = word + strcspn( word, " " );
      nword++;
      if( crashes( text, word, end ) ) continue;
      memcpy( buf, text, (size_t) ( end - text ) );
      buf[ end - text ] = 0;
      one[ 0 ] = buf;
      lines = one;
      nline = 0;
      ch = astStcsChan( source, NULL, " " );
      obj = astRead( ch );
      printf( "cut %d %s", nword, obj ? astGetC( obj, "Class" ) : "-" );
      printf( " %d\n", astStatus );
      astClearStatus;
      if( obj ) obj = astAnnul( obj );
      ch = astAnnul( ch );
   }
}

static void read_all( const char *name, const char **text ) {
   AstStcsChan *ch;
   AstObject *obj;
   int i;
   printf( "== %s\n", name );
   lines = text;
   nline = 0;
   ch = astStcsChan( source, NULL, " " );
   for( i = 0; i < 4; i++ ) {
      obj = astRead( ch );
      printf( "read %s", obj ? astGetC( obj, "Class" ) : "-" );
      printf( " %d %d\n", astStatus, nline );
      astClearStatus;
      if( obj ) obj = astAnnul( obj );
   }
   ch = astAnnul( ch );
}

int main( void ) {
   int status = 0;
   const char *circles[] = { "Circle ICRS 10 20 1", "Circle ICRS 11 21 2", NULL };
   const char *times[] = { "Time TT 1996-01-01", "Time TT 1997-01-01", NULL };
   const char *redshifts[] = { "Redshift VELOCITY OPTICAL 200", "Circle ICRS 11 21 2",
                               "Circle ICRS 12 22 3", NULL };
   const char *redshift_short[] = { "Redshift VELOCITY OPTICAL 200", "Circle",
                                    "ICRS 11 21 2", "Circle ICRS 12 22 3", NULL };
   const char *one_line[] = { "Redshift VELOCITY OPTICAL 200 Circle ICRS 11 21 2",
                              "Circle ICRS 12 22 3", NULL };
   const char *error[] = { "Circle ICRS 10 fred", "Circle ICRS 11 21 2", NULL };
   const char *blank[] = { "", "  ", "Circle ICRS 10 20 1", "", NULL };
   const char *gap1[] = { "Circle ICRS 1 2 3", GAP, "Circle ICRS 4 5 6", NULL };
   const char *gap2[] = { "Circle ICRS 1 2 3", GAP, GAP, "Circle ICRS 4 5 6", NULL };
   const char *gap3[] = { "Circle ICRS 1 2 3", GAP, GAP, GAP, "Circle ICRS 4 5 6", NULL };
   const char *gap_redshift[] = { "Circle ICRS 1 2 3", GAP, "RedshiftInterval 1 2", NULL };
   const char *gap_first[] = { GAP, "Circle ICRS 1 2 3", NULL };
   const char *gap_time[] = { "Time TT 1996-01-01", GAP, "Redshift 0.1", NULL };
   const char *gap_end[] = { "Redshift 0.1", GAP, "Circle ICRS 1 2 3", NULL };
   astWatch( &status );
   read_all( "circles", circles );
   read_all( "times", times );
   read_all( "redshift_then_circles", redshifts );
   read_all( "redshift_then_short_line", redshift_short );
   read_all( "redshift_and_circle_on_a_line", one_line );
   read_all( "circle_after_an_error", error );
   read_all( "blank_lines", blank );
   read_all( "gap", gap1 );
   read_all( "two_gaps", gap2 );
   read_all( "three_gaps", gap3 );
   read_all( "gap_then_redshift", gap_redshift );
   read_all( "gap_first", gap_first );
   read_all( "time_gap_redshift", gap_time );
   read_all( "redshift_gap_circle", gap_end );
   cut_all( 1, "TimeInterval fillfactor 0.5 TT GEOCENTER 1996-01-01T00:00:00 1996-01-02T00:00:00 "
            "Time MJD 50083.5 unit s Error 1 Resolution 2 PixSize 3 "
            "Circle fillfactor 0.9 ICRS BARYCENTER SPHER2 10 20 1 Position 10 20 unit deg "
            "Error 0.1 0.2 Resolution 0.1 Size 1 2 PixSize 0.1 "
            "SpectralInterval fillfactor 0.8 LSRK 4000 7000 Spectral 5000 unit Angstrom "
            "Error 1 Resolution 2 PixSize 3 "
            "RedshiftInterval fillfactor 0.7 HELIOCENTER VELOCITY OPTICAL 200 400 Redshift 300 "
            "unit km/s Error 1 Resolution 2 PixSize 3" );
   cut_all( 2, "StartTime TT 1996-01-01 Union FK5 ( Circle 10 20 1 Not ( Box 11 21 1 1 ) ) "
            "Spectral BARYCENTER 5 unit GHz Redshift BARYCENTER 0.1" );
   cut_all( 3, "Position ICRS 10 20 Redshift 0.1" );
   return astOK ? 0 : 1;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off
 * probes.sh source: path
 * probes.sh stderr: dropped
 * probes.sh output: stcs_two_documents_probe.out build-ast-nofma
 */
