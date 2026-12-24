# What libyaml makes of the YAML files of the tests

`reemit.txt` has a line for each YAML file, `<result> <set>/<file>`.
The result is the SHA-256 of what libyaml 0.2.7 writes when it parses the file and emits its events again at each indent from 1 to 10, the ten outputs joined, or `refused` if it does not read the file.

| Set | Files |
| --- | --- |
| `native` | `../yamlchan_native_oracle/*.yaml` |
| `docs` | `../yamlchan_native_oracle/docs/*.yaml` |
| `write` | `../yamlchan_write_oracle/*.asdf` |
| `corpus` | `ast_tester/fixtures/yaml/*.asdf` of the C library |
| `rejected` | `ast_tester/fixtures/yaml/rejected/*.asdf` of the C library |

`reemit.sh` writes the file, building `reemit.c` against the libyaml installed, for example with `CFLAGS=-I/opt/homebrew/include LDFLAGS=-L/opt/homebrew/lib`.
