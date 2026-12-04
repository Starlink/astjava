# Pending work: colours by name or RGB

Status: open, for the Rust and Java ports together.

AST gives a Plot element's colour as an integer (`Colour(grid)=3`), which each graphics backend interprets: PGPLOT and PLplot as an index into their colour tables, C's logging backend as an index into a 16-colour table, jniast's `DefaultGrf` as a packed RGB value.
AST's convention comes from PGPLOT, whose plugin came first and passes the index straight to PGPLOT, but C's PLplot plugin passes it unchanged to PLplot's colour map and C's logging plugin copies PLplot's map, so the same index is white under PGPLOT and red under the others; `docs/c-library-bugs.md` records this, with the proposed fix of mapping 0 to 15 through PGPLOT's table in both.
Phase 11 of the Java port settles one rule for its backends: 1 to 15 index PGPLOT's table, 0 keeps its meaning in each backend (white in `DefaultGrf`, as jniast stores white as 0; black in `SvgGrf`), and any other value is ARGB, a zero top byte meaning opaque RGB (`docs/superpowers/specs/2026-12-04-pure-java-ast-phase11-plot-design.md`, "Colour values follow PGPLOT").
The Rust port is to follow the same rule in its backends, and to recapture its colour-bearing C fixtures once C adopts the fix.

Modern plotting systems let a colour be given as `#rrggbb` or by name, and AST would be easier to use if it did too, for example `Colour(grid)=#ffbbcc` or `Colour(grid)=salmon`.
To take up:

- Whether both ports can accept such a setting, how it is stored (the attribute is an integer in C, in Native dumps and in FITS-AST headers), and what `getC` gives back.
- How a backend that only knows colour indices draws an RGB colour.
- Whether the Rust port takes up the same integer rule as the Java port meanwhile.
- Whether to propose it to C upstream; until then it is API that C does not have, so each port needs a discussion issue before adding it.
- If the rule proves awkward, a palette switch per backend (PGPLOT, ARGB, or others), each backend with its own default.
