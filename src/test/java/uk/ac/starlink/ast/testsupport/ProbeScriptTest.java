package uk.ac.starlink.ast.testsupport;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Every C probe under {@code src/test/resources/probes} ends with a comment holding a recipe that
 * {@code tools/probes.sh} understands, and every committed probe output is made by exactly one
 * recipe.
 */
class ProbeScriptTest {

    /** The recipe items {@code tools/probes.sh} reads, as its {@code KEYS} line lists them. */
    private static final List<String> KEYS =
            Arrays.asList("cflags", "source", "args", "env", "grf", "include", "compile", "stderr", "output");

    /** The builds an output may come from. */
    private static final Set<String> BUILDS =
            new LinkedHashSet<>(Arrays.asList("build-ast", "build-ast-o3", "build-ast-nofma"));

    /** The first line of the comment holding a probe's recipe, which ends the source. */
    private static final String RECIPE_START = "/* The recipe tools/probes.sh reads:\n";

    /** A recipe line: {@code * probes.sh <key>: <value>}. */
    private static final Pattern RECIPE = Pattern.compile("^ \\* probes\\.sh ([a-z]+):(.*)$");

    private static Path root() {
        return Paths.get(System.getProperty("basedir", System.getProperty("user.dir")));
    }

    private static Path probes() {
        return root().resolve(Paths.get("src", "test", "resources", "probes"));
    }

    private static String read(Path p) throws IOException {
        return new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
    }

    private static List<Path> list(String glob) throws IOException {
        List<Path> out = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(probes(), glob)) {
            for (Path p : ds) {
                out.add(p);
            }
        }
        out.sort(null);
        return out;
    }

    private static String probeName(Path c) {
        String f = c.getFileName().toString();
        return f.substring(0, f.length() - ".c".length());
    }

    @Test
    void theScriptReadsTheseItems() throws IOException {
        String script = read(root().resolve(Paths.get("tools", "probes.sh")));
        assertTrue(
                script.contains("\nKEYS=\"" + String.join(" ", KEYS) + "\"\n"),
                "tools/probes.sh does not read the items " + KEYS);
    }

    @Test
    void everyProbeHasARecipe() throws IOException {
        List<String> problems = new ArrayList<>();
        Map<String, String> made = new HashMap<>();
        List<Path> sources = list("*.c");
        assertFalse(sources.isEmpty(), "no probes found in " + probes());
        for (Path c : sources) {
            String name = probeName(c);
            String text = read(c);
            int start = text.lastIndexOf(RECIPE_START);
            if (start < 0 || !text.endsWith("\n */\n") || text.indexOf("*/", start) != text.length() - 3) {
                problems.add(name + ": does not end with a comment starting \"" + RECIPE_START.trim() + "\"");
                continue;
            }
            Map<String, List<String>> items = new HashMap<>();
            for (String line : CValues.lines(text.substring(start))) {
                Matcher m = RECIPE.matcher(line);
                if (m.matches()) {
                    items.computeIfAbsent(m.group(1), k -> new ArrayList<>())
                            .add(m.group(2).trim());
                }
            }
            for (String line : CValues.lines(text.substring(0, start))) {
                if (RECIPE.matcher(line).matches()) {
                    problems.add(name + ": a recipe line before the recipe comment: " + line);
                }
            }
            for (String key : items.keySet()) {
                if (!KEYS.contains(key)) {
                    problems.add(name + ": unknown item " + key);
                }
            }
            for (String key : Arrays.asList("cflags", "source", "stderr")) {
                if (items.getOrDefault(key, new ArrayList<>()).size() != 1) {
                    problems.add(name + ": needs one " + key + " line");
                }
            }
            for (String key : Arrays.asList("args", "env")) {
                if (items.getOrDefault(key, new ArrayList<>()).size() > 1) {
                    problems.add(name + ": more than one " + key + " line");
                }
            }
            for (String flags : items.getOrDefault("cflags", new ArrayList<>())) {
                problems.addAll(flagProblems(name, flags));
            }
            for (String envs : items.getOrDefault("env", new ArrayList<>())) {
                for (String e : envs.split("\\s+", -1)) {
                    if (!e.matches("[A-Z_][A-Z0-9_]*=\\S*")) {
                        problems.add(name + ": env " + e + " is not NAME=value");
                    }
                }
            }
            for (String s : items.getOrDefault("source", new ArrayList<>())) {
                if (!"name".equals(s) && !"path".equals(s)) {
                    problems.add(name + ": source " + s + " is neither name nor path");
                }
            }
            for (String key : Arrays.asList("grf", "include")) {
                List<String> values = items.getOrDefault(key, new ArrayList<>());
                if (values.size() > 1) {
                    problems.add(name + ": more than one " + key + " line");
                }
                for (String v : values) {
                    if (!("grf".equals(key) ? "log" : "src").equals(v)) {
                        problems.add(name + ": " + key + " " + v + " is not " + ("grf".equals(key) ? "log" : "src"));
                    }
                }
            }
            problems.addAll(compileProblems(
                    name,
                    items.getOrDefault("compile", new ArrayList<>()),
                    items.getOrDefault("output", new ArrayList<>())));
            for (String s : items.getOrDefault("stderr", new ArrayList<>())) {
                if (!"merged".equals(s) && !"dropped".equals(s)) {
                    problems.add(name + ": stderr " + s + " is neither merged nor dropped");
                }
            }
            List<String> outputs = items.getOrDefault("output", new ArrayList<>());
            if (outputs.isEmpty()) {
                problems.add(name + ": no output line");
            }
            for (String o : outputs) {
                String[] f = o.split("\\s+", 3);
                if (f.length < 2) {
                    problems.add(name + ": output \"" + o + "\" needs a file and a build");
                    continue;
                }
                if (!f[0].matches(Pattern.quote(name) + "(_[a-z0-9]+)?\\.(out|json)")) {
                    problems.add(name + ": output file " + f[0] + " is not <probe>[_<suffix>].out or .json");
                } else if (!Files.isRegularFile(probes().resolve(f[0]))) {
                    problems.add(name + ": output file " + f[0] + " is not committed");
                }
                if (!BUILDS.contains(f[1])) {
                    problems.add(name + ": build " + f[1] + " is not one of " + BUILDS);
                }
                if (f.length > 2) {
                    problems.addAll(flagProblems(name, f[2]));
                }
                String other = made.put(f[0], name);
                if (other != null) {
                    problems.add(f[0] + " is made by both " + other + " and " + name);
                }
            }
        }
        Set<String> committed = new TreeSet<>();
        for (Path p : list("*.{out,json}")) {
            committed.add(p.getFileName().toString());
        }
        committed.removeAll(made.keySet());
        for (String f : committed) {
            problems.add(f + " is committed, but no recipe makes it");
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    /**
     * Checks the compile lines of a recipe: {@code [<output file>] <file>.c [<patch>]}, the patch an
     * existing file named from the repository root, and at most one line for each output.
     */
    private static List<String> compileProblems(String name, List<String> compiles, List<String> outputs) {
        List<String> problems = new ArrayList<>();
        Set<String> outputFiles = new TreeSet<>();
        for (String o : outputs) {
            outputFiles.add(o.split("\\s+", 2)[0]);
        }
        Set<String> targets = new TreeSet<>();
        for (String line : compiles) {
            List<String> words = new ArrayList<>(Arrays.asList(line.split("\\s+")));
            String target = "";
            if (words.get(0).matches(".*\\.(out|json)")) {
                target = words.remove(0);
                if (!outputFiles.contains(target)) {
                    problems.add(name + ": compile names " + target + ", which is not an output");
                }
            }
            if (!targets.add(target)) {
                problems.add(name + ": more than one compile line for " + (target.isEmpty() ? "all outputs" : target));
            }
            if (words.isEmpty() || words.size() > 2 || !words.get(0).matches("src/[A-Za-z0-9_]+\\.c")) {
                problems.add(name + ": compile \"" + line + "\" is not [<output>] src/<file>.c [<patch>]");
            } else if (words.size() == 2 && !Files.isRegularFile(root().resolve(words.get(1)))) {
                problems.add(name + ": compile patch " + words.get(1) + " does not exist");
            }
        }
        return problems;
    }

    private static List<String> flagProblems(String name, String flags) {
        List<String> problems = new ArrayList<>();
        if (flags.isEmpty()) {
            return problems;
        }
        for (String flag : flags.split("\\s+", -1)) {
            if (!flag.startsWith("-")) {
                problems.add(name + ": " + flag + " is not a compiler flag");
            }
        }
        return problems;
    }
}
