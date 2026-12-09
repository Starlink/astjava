/* fitschan_header_roundtrip_probe -- a FITS header of the oracle corpus
 * written with its own encoding and read back, by the pinned C library.
 *
 * Each header named on the command line, a path below the fixtures
 * directory given first, is read as ast_tester/transform_oracle_util.c's
 * oracle_load_mapping reads it: each line, without its line ending, is
 * stored with astPutFits without overwriting, the first card is made
 * current, and the FitsChan is read.  The FrameSet is written with astWrite
 * into a new FitsChan of the header's own Encoding, the first card of that
 * is made current, and it is read back.  The read-back FrameSet's forward
 * transformation is applied to the inputs of the header's forward section
 * of oracle/headers.oracle.
 *
 * Each case starts with a line "== <header>", followed by the encoding and
 * astWrite's return value ("write <encoding> <n>"), and then one line per
 * row of the forward section: the outputs, with %.17g, or BAD for AST__BAD.
 * A header whose cards do not read back gives "read back fails" and the
 * status.  C's error messages go to standard error, with standard output
 * unbuffered so that they fall within their case.
 *
 * The output is made twice: by the build without multiply-add contraction
 * (fitschan_header_roundtrip_probe.out) and by the build with the
 * compiler's default flags, which contract on AArch64
 * (fitschan_header_roundtrip_probe_contract.out).  The PC matrix of
 * hpx-chipass turns the axes through 45 degrees, so each WCS axis is at
 * nearly the same angle to both pixel axes, and which pixel axis astWrite
 * gives each WCS axis turns on the contraction: without it the cards put
 * GLAT on axis 1, and read back give the two outputs swapped.
 *
 * Built against the C library at 8f08a9bd with its static libraries:
 *   cc -std=c11 -ffp-contract=off -I<build> -o fitschan_header_roundtrip_probe
 *      fitschan_header_roundtrip_probe.c <build>/libast.a
 *      <build>/libast_pal.a <build>/libast_err.a <build>/libast_grf3d.a
 *      <build>/libast_grf_2.0.a <build>/libast_grf_3.2.a
 *      <build>/libast_grf_5.6.a <build>/libast_cminpack.a
 *      -L<libyaml>/lib -lyaml -lm
 * and run, through tools/probes.sh, as
 *   ./fitschan_header_roundtrip_probe <fixtures> <header>...
 *      > fitschan_header_roundtrip_probe.out 2>&1
 * with trailing white space then removed from every line. */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "ast.h"

#define MAXAXES 8
#define MAXROWS 64

/* Reads the inputs of the forward section of relpath in
   <fixtures>/oracle/headers.oracle into in[row][axis]; returns the number
   of rows, or -1 if there is no such section, and sets *nin. */
static int section_inputs( const char *fixtures, const char *relpath,
                           double in[][ MAXAXES ], int *nin ) {
   char path[ 1024 ], line[ 8192 ], head[ 1100 ];
   int nrow = -1;
   int inside = 0;
   int nout = 0;
   FILE *fp;

   snprintf( path, sizeof path, "%s/oracle/headers.oracle", fixtures );
   fp = fopen( path, "r" );
   if( !fp ) return -1;
   snprintf( head, sizeof head, "[%s ", relpath );
   while( fgets( line, (int) sizeof line, fp ) ) {
      if( line[ 0 ] == '[' ) {
         if( inside ) break;
         if( strncmp( line, head, strlen( head ) ) == 0 &&
             strstr( line, "dir=forward" ) &&
             sscanf( strstr( line, "nin=" ), "nin=%d nout=%d", nin, &nout ) == 2 ) {
            inside = 1;
            nrow = 0;
         }
         continue;
      }
      if( !inside || line[ 0 ] == '#' || line[ 0 ] == '\n' ) continue;
      if( nrow < MAXROWS && *nin <= MAXAXES ) {
         char *p = line;
         for( int a = 0; a < *nin; a++ ) in[ nrow ][ a ] = strtod( p, &p );
         nrow++;
      }
   }
   fclose( fp );
   return nrow;
}

static void run( const char *fixtures, const char *relpath ) {
   char path[ 1024 ], line[ 256 ], enc[ 64 ];
   double in[ MAXROWS ][ MAXAXES ], out[ MAXAXES ];
   AstFitsChan *fc, *out_fc;
   AstFrameSet *fs, *back;
   int nin = 0;
   int nrow;
   int status_value;
   FILE *fp;

   astBegin;
   printf( "== %s\n", relpath );
   nrow = section_inputs( fixtures, relpath, in, &nin );
   if( nrow < 0 ) {
      printf( "no forward section\n" );
      astEnd;
      return;
   }
   snprintf( path, sizeof path, "%s/%s", fixtures, relpath );
   fp = fopen( path, "r" );
   if( !fp ) {
      printf( "no header\n" );
      astEnd;
      return;
   }
   fc = astFitsChan( NULL, NULL, " " );
   while( fgets( line, (int) sizeof line, fp ) ) {
      size_t n = strlen( line );
      while( n > 0 && ( line[ n - 1 ] == '\n' || line[ n - 1 ] == '\r' ) ) line[ --n ] = '\0';
      astPutFits( fc, line, 0 );
   }
   fclose( fp );
   astClear( fc, "Card" );
   snprintf( enc, sizeof enc, "%s", astGetC( fc, "Encoding" ) );
   fs = astRead( fc );
   out_fc = astFitsChan( NULL, NULL, "Encoding=%s", enc );
   printf( "write %s %d\n", enc, astWrite( out_fc, fs ) );
   astClear( out_fc, "Card" );
   back = astRead( out_fc );
   if( !astOK || !back ) {
      status_value = astStatus;
      astClearStatus;
      printf( "read back fails\nstatus %d\n", status_value );
      astEnd;
      return;
   }
   int nout = astGetI( back, "Nout" );
   for( int r = 0; r < nrow; r++ ) {
      astTranN( back, 1, nin, 1, in[ r ], 1, nout, 1, out );
      for( int a = 0; a < nout; a++ ) {
         if( out[ a ] == AST__BAD ) {
            printf( "%sBAD", a ? " " : "" );
         } else {
            printf( "%s%.17g", a ? " " : "", out[ a ] );
         }
      }
      printf( "\n" );
   }
   astEnd;
}

int main( int argc, char **argv ) {
   int status = 0;

   setvbuf( stdout, NULL, _IONBF, 0 );
   astWatch( &status );
   for( int i = 2; i < argc; i++ ) run( argv[ 1 ], argv[ i ] );
   return 0;
}

/* The recipe tools/probes.sh reads:
 * probes.sh cflags: -std=c11 -ffp-contract=off
 * probes.sh source: name
 * probes.sh args: <fixtures> plot/proj/car.head plot/proj/car-oblique.head plot/proj/csc-oblique.head wcsconv/inputs/hpx-chipass.head
 * probes.sh stderr: merged
 * probes.sh output: fitschan_header_roundtrip_probe.out build-ast-nofma
 * probes.sh output: fitschan_header_roundtrip_probe_contract.out build-ast-o3
 */
