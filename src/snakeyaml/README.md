# The embedded SnakeYAML

`java/` holds the parser and emitter of [SnakeYAML](https://bitbucket.org/snakeyaml/snakeyaml) 2.7, which `YamlChan` reads and writes YAML with.
It is under the Apache License, version 2.0 (`LICENSE`), which the JAR also carries, as `META-INF/licenses/snakeyaml/LICENSE`.

The source is that of `snakeyaml-2.7-sources.jar` from Maven Central, whose SHA-256 is `f7b972dfc3d51ad08af2f6a6e828b4ed449c718ab6b57673238e6d0460a1a626`.
Only the 70 files that `ParserImpl`, `StreamReader` and `Emitter` need are here; the classes that build Java objects from YAML are left out.

## Changes

A changed file says so under its header, and each change has a comment that starts `Modified for astjava`.

- Every file is in package `uk.ac.starlink.ast.snakeyaml` in place of `org.yaml.snakeyaml`, so that an application can use a SnakeYAML of its own.
- `Emitter.chooseScalarStyle` lets a scalar that has a tag be plain, as libyaml does.
- `Emitter.writeDoubleQuoted` is a port of libyaml's `yaml_emitter_write_double_quoted`: it breaks a long line only at a space, and writes the digits of `\x`, `\u` and `\U` escapes in upper case.
- `ScannerImpl` reads or refuses these as libyaml does:
  - a tab that separates tokens where no key can start, such as after `key:`, or that follows a tag, is allowed;
  - `,`, `[` and `]` are part of a tag only if it is written `!<...>` or they are in the prefix of a `%TAG` directive, so that `[!a, b]` has two elements;
  - a `!` within a tag ends its handle only after letters, digits, `_` and `-`, so that `!a/b!c` is one tag;
  - a `?` does not end a plain scalar in a flow collection, so that `[http://a/b?c]` is one scalar;
  - `\/` and an escaped tab are allowed in a double-quoted scalar;
  - the name of an anchor or alias has only ASCII letters, digits, `_` and `-`;
  - an escape for a surrogate, or for a code above that of the last character, is refused, where `\UFFFFFFFF` gave a `NumberFormatException`.
- `DumperOptions` has no anchor generator and `LoaderOptions` no tag inspector, which only classes left out use.

`SnakeYamlTest` compares the parser and emitter with libyaml, `YamlStringsTest` how strings are written, and `YamlParserTest` which documents the two read, listing those for which they still differ.

## Building

The compiler plugin's `compile-snakeyaml` execution compiles `java/` before the library, with no warnings.
It is not a source root of the project, so Error Prone, Checkstyle, PMD and the formatter do not see it, and the Git hooks leave it out by path.

## Taking a newer version

Copy the same files from the new version's sources, make the changes above again, update this file, and run `SnakeYamlTest`, `YamlStringsTest` and `YamlParserTest`.
