/*
 * Parses the YAML file named by the argument with libyaml and writes its events again with
 * libyaml's emitter, at each indent from 1 to 10 in turn, to standard output. Exits with status 1
 * if libyaml refuses the file.
 */
#include <stdio.h>
#include <yaml.h>

static int reemit(const char *name, int indent) {
    FILE *in = fopen(name, "rb");
    if (!in) return 0;
    yaml_parser_t parser;
    yaml_emitter_t emitter;
    yaml_event_t event;
    yaml_parser_initialize(&parser);
    yaml_parser_set_input_file(&parser, in);
    yaml_emitter_initialize(&emitter);
    yaml_emitter_set_output_file(&emitter, stdout);
    yaml_emitter_set_break(&emitter, YAML_LN_BREAK);
    yaml_emitter_set_indent(&emitter, indent);
    int ok = 1;
    int end = 0;
    while (ok && !end) {
        ok = yaml_parser_parse(&parser, &event);
        if (ok) {
            end = event.type == YAML_STREAM_END_EVENT;
            ok = yaml_emitter_emit(&emitter, &event);
        }
    }
    yaml_emitter_delete(&emitter);
    yaml_parser_delete(&parser);
    fclose(in);
    return ok;
}

int main(int argc, char **argv) {
    if (argc != 2) return 2;
    for (int indent = 1; indent <= 10; indent++) {
        if (!reemit(argv[1], indent)) return 1;
    }
    return 0;
}
