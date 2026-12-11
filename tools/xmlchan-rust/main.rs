//! Runs XmlChan cases through the Rust port (reference/starlink-ast-rs), so
//! that what it does can be set beside what C and this library do.
//!
//! `reads CASES` reads each case of a cases file in the form of
//! src/test/resources/probes/xmlchan_read_cases.txt, as
//! xmlchan_read_probe.c reads it through C: the case's lines given one at a
//! time, each read made with the case's Skip, until a read gives no Object
//! or fails.
//! The output is the probe's: "== <name>", then "read <Class>" and the
//! Object's Native dump for each Object read, "read none", or "!  " and the
//! message, each piece of context on a line of its own, then
//! "status AST__<CODE>".
//!
//! `writes` writes the writing cases of docs/c-library-bugs/xml_conformance.c
//! and the other XmlPrefix values of xmlchan_attrib_probe.c, printing each
//! line written (as Rust's `{:?}` writes a string) and what a default
//! XmlChan reads back from them, or the error of the write.

use std::collections::VecDeque;

use starlink_ast::frames::BasicFrameBuilder;
use starlink_ast::keymap::KeyMap;
use starlink_ast::{AnyObject, Channel, NativeChannel, Source, XmlChan, XmlFormat};

/// A source giving a list of lines in turn, each exactly as it is.
struct Lines(VecDeque<String>);

impl Source for Lines {
    fn read_line(&mut self) -> Option<String> {
        self.0.pop_front()
    }
}

/// The source line `line` of a cases file with its escapes (`\t`, `\r`,
/// `\\` and `\xHH`) replaced.
fn unescape(line: &[u8]) -> String {
    let mut out = Vec::new();
    let mut i = 0;
    while i < line.len() {
        if line[i] != b'\\' {
            out.push(line[i]);
            i += 1;
            continue;
        }
        match line.get(i + 1) {
            Some(b't') => out.push(b'\t'),
            Some(b'r') => out.push(b'\r'),
            Some(b'\\') => out.push(b'\\'),
            Some(b'x') => {
                let hex = std::str::from_utf8(&line[i + 2..i + 4]).expect("hex escape");
                out.push(u8::from_str_radix(hex, 16).expect("hex escape"));
                i += 2;
            }
            _ => panic!("bad escape in {:?}", String::from_utf8_lossy(line)),
        }
        i += 2;
    }
    String::from_utf8(out).expect("a case line is UTF-8")
}

/// The Native dump of `obj`, each line without white space at its end.
fn dump(obj: &AnyObject) -> String {
    let mut ch = NativeChannel::with_string_sink();
    ch.write(obj).expect("write");
    ch.into_string()
        .lines()
        .map(|l| format!("{}\n", l.trim_end()))
        .collect()
}

/// "!  " and each line of the message and context of `e`, then its status.
fn print_error(e: &starlink_ast::error::AstError) {
    for line in e.message().split('\n') {
        println!("!  {line}");
    }
    for ctx in e.context() {
        println!("!  {ctx}");
    }
    println!("status AST__{}", format!("{:?}", e.code()).to_uppercase());
}

/// Reads one case: its lines, the Skip of each read (the last repeated) and
/// its XmlFormat.
fn read_case(lines: &[String], skips: &[bool], format: Option<&str>) {
    let mut chan = XmlChan::new();
    chan.set_source(Box::new(Lines(lines.iter().cloned().collect())));
    if let Some(f) = format {
        chan.set_xml_format(match f.to_ascii_uppercase().as_str() {
            "NATIVE" => XmlFormat::Native,
            "QUOTED" => XmlFormat::Quoted,
            "IVOA" => XmlFormat::Ivoa,
            other => panic!("unknown XmlFormat {other}"),
        });
    }
    for i in 0..8 {
        chan.config_mut().set_skip(skips[i.min(skips.len() - 1)]);
        match chan.read() {
            Ok(Some(obj)) => print!("read {}\n{}", obj.class_name(), dump(&obj)),
            Ok(None) => {
                println!("read none");
                return;
            }
            Err(e) => {
                print_error(&e);
                return;
            }
        }
    }
}

fn reads(path: &str) {
    let file = std::fs::read(path).expect("read the cases file");
    let mut case: Option<(Vec<bool>, Option<String>)> = None;
    let mut lines = Vec::new();
    for line in file.split(|&b| b == b'\n') {
        if line.first() == Some(&b'#') {
            continue;
        }
        if let Some(header) = line.strip_prefix(b"== ") {
            if let Some((skips, format)) = case.take() {
                read_case(&lines, &skips, format.as_deref());
            }
            let header = std::str::from_utf8(header).expect("a header is UTF-8");
            let mut words = header.split_whitespace();
            println!("== {}", words.next().expect("a case name"));
            let mut skips = vec![false];
            let mut format = None;
            for w in words {
                if let Some(s) = w.strip_prefix("skip=") {
                    skips = s.split(',').map(|x| x != "0").collect();
                } else if let Some(f) = w.strip_prefix("format=") {
                    format = Some(f.to_string());
                } else {
                    panic!("unknown key {w}");
                }
            }
            case = Some((skips, format));
            lines.clear();
        } else if case.is_some() {
            lines.push(unescape(line));
        }
    }
    // The file's last line ends with a line feed, which leaves an empty piece.
    if lines.last().is_some_and(String::is_empty) {
        lines.pop();
    }
    if let Some((skips, format)) = case.take() {
        read_case(&lines, &skips, format.as_deref());
    }
}

/// Writes `obj` through an XmlChan with XmlPrefix `prefix` and XmlLength
/// `xml_length`, each if given, and reads the lines back through a default
/// XmlChan.
fn write_case(name: &str, obj: &AnyObject, prefix: Option<&str>, xml_length: Option<i32>) {
    println!("== {name}");
    let mut chan = XmlChan::with_string_sink();
    if let Some(p) = prefix {
        chan.set_xml_prefix(p);
    }
    if let Some(n) = xml_length {
        chan.set_xml_length(n);
    }
    if let Err(e) = chan.write(obj) {
        print_error(&e);
        return;
    }
    let text = chan.into_string();
    let lines: VecDeque<String> = text.lines().map(str::to_string).collect();
    for line in &lines {
        println!("line: {line:?}");
    }
    let mut back = XmlChan::new();
    back.set_source(Box::new(Lines(lines)));
    match back.read() {
        Ok(Some(o)) => print!("reads back {}\n{}", o.class_name(), dump(&o)),
        Ok(None) => println!("reads back none"),
        Err(e) => print_error(&e),
    }
}

fn writes() {
    let mut km = KeyMap::new();
    km.put_0c("Text", "a\tb\nc\rd", None).expect("put");
    write_case("write-white-space", &AnyObject::KeyMap(Box::new(km)), None, None);
    let frame = BasicFrameBuilder::new(1)
        .title("a\u{1}b")
        .build()
        .expect("frame");
    write_case(
        "write-forbidden-character",
        &AnyObject::BasicFrame(frame),
        None,
        None,
    );
    // The cases of xml_conformance.c, a Frame with no Title set, then the
    // prefixes xmlchan_attrib_probe.c also gives, which are not names.
    for (name, prefix) in [
        ("write-prefix-xml", "xml"),
        ("write-prefix-xmlns", "xmlns"),
        ("write-prefix-non-ascii", "\u{e9}"),
        ("write-prefix-digit-first", "1ast"),
        ("write-prefix-colon", "a:b"),
        ("write-prefix-space", " "),
    ] {
        let frame = BasicFrameBuilder::new(1).build().expect("frame");
        write_case(name, &AnyObject::BasicFrame(frame), Some(prefix), None);
    }
    // The cases of xml_conformance.c with an XmlLength.
    for (name, title, xml_length) in [
        (
            "write-cut-inside-value",
            Some("A new title with several words inside it"),
            20,
        ),
        ("write-cut-inside-name", None, 12),
        (
            "write-cut-inside-character",
            Some(
                "\u{e9}\u{65e5}\u{672c}\u{1d538} \u{e9}\u{e9}\u{65e5}\u{672c}\u{1d538}\
                 \u{e9}\u{65e5}\u{672c}\u{1d538} \u{e9}\u{65e5}\u{672c}\u{1d538}\
                 \u{e9}\u{65e5}\u{672c}\u{1d538}",
            ),
            10,
        ),
    ] {
        let mut builder = BasicFrameBuilder::new(1);
        if let Some(t) = title {
            builder = builder.title(t);
        }
        let frame = builder.build().expect("frame");
        write_case(name, &AnyObject::BasicFrame(frame), None, Some(xml_length));
    }
}

fn main() {
    let args: Vec<String> = std::env::args().collect();
    match args.get(1).map(String::as_str) {
        Some("reads") if args.len() == 3 => reads(&args[2]),
        Some("writes") if args.len() == 2 => writes(),
        _ => {
            eprintln!("usage: xmlchan-rust reads CASES | xmlchan-rust writes");
            std::process::exit(2);
        }
    }
}
