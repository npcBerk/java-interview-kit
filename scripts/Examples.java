import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fills a problem's test with the examples from its LeetCode page.
 *
 *   java scripts/Examples.java [--force] <Solution.java>...
 *
 * The slug comes from the solution's javadoc URL, the Java types from its method signatures.
 * A test is only written while it is still the addExamples() placeholder, unless --force.
 * Prints one line per problem; exits 1 if any problem could not be filled.
 */
public class Examples {

    static final String PLACEHOLDER = "addExamples();";
    static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();

    public static void main(String[] args) throws Exception {
        boolean force = false;
        List<Path> files = new ArrayList<>();
        for (String a : args) {
            if (a.equals("--force")) force = true;
            else files.add(Path.of(a));
        }
        if (files.isEmpty()) {
            System.err.println("usage: java scripts/Examples.java [--force] <Solution.java>...");
            System.exit(2);
        }
        int failed = 0;
        for (Path f : files) {
            String name = f.getFileName().toString().replace(".java", "");
            try {
                System.out.println(fill(f, force));
            } catch (Exception e) {
                failed++;
                System.out.println("  x " + name + ": " + e.getMessage());
            }
        }
        System.exit(failed > 0 ? 1 : 0);
    }

    // ------------------------------------------------------------------ problem

    record Method(String ret, String name, List<String[]> params) {}  // params: {type, name}

    static String fill(Path solution, boolean force) throws Exception {
        String src = Files.readString(solution);
        String pkg = find(src, "package\\s+([\\w.]+);");
        String cls = solution.getFileName().toString().replace(".java", "");
        String slug = find(src, "leetcode\\.com/problems/([^/\\s]+)");
        Path test = Path.of(solution.toString()
                .replace("src" + java.io.File.separator + "main", "src" + java.io.File.separator + "test")
                .replace("src/main", "src/test")
                .replaceAll("\\.java$", "Test.java"));
        if (Files.exists(test) && !Files.readString(test).contains(PLACEHOLDER) && !force) {
            return "  - " + cls + ": already has tests, skipped";
        }

        Map<String, Object> q = fetch(slug);
        String content = (String) q.get("content");
        if (content == null || content.isBlank()) {
            throw new IllegalStateException(Boolean.TRUE.equals(q.get("isPaidOnly"))
                    ? "premium problem, LeetCode only shows its examples to subscribers"
                    : "LeetCode returned no description");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> meta = (Map<String, Object>) new Json((String) q.get("metaData")).parse();
        @SuppressWarnings("unchecked")
        List<String> inputs = (List<String>) q.get("exampleTestcaseList");
        List<String> outputs = outputs(content);
        String lower = text(content).toLowerCase().replace("’", "'");
        boolean anyOrder = lower.contains("any order") || lower.contains("does not matter") || lower.contains("doesn't matter");

        Gen g = new Gen(cls, methods(src, cls), meta, anyOrder, src);
        int n = Math.min(inputs.size(), outputs.size());
        List<String> bodies = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            try {
                bodies.add(g.example(inputs.get(i), outputs.get(i)));
            } catch (Exception e) {
                problems.add("example " + (i + 1) + ": " + e.getMessage());
            }
        }
        if (bodies.isEmpty()) {
            throw new IllegalStateException(n == 0 ? "no examples found on the page" : String.join("; ", problems));
        }
        Files.writeString(test, g.file(pkg, bodies), StandardCharsets.UTF_8);
        String note = problems.isEmpty() ? "" : "  (skipped " + String.join("; ", problems) + ")";
        if (inputs.size() != outputs.size()) note += "  (page has " + inputs.size() + " inputs / " + outputs.size() + " outputs)";
        return "  + " + cls + ": " + bodies.size() + " example(s)" + note;
    }

    static String find(String s, String regex) {
        Matcher m = Pattern.compile(regex).matcher(s);
        if (!m.find()) throw new IllegalStateException("could not find " + regex);
        return m.group(1);
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> fetch(String slug) throws Exception {
        String body = "{\"query\":\"query q($s: String!) { question(titleSlug: $s) "
                + "{ isPaidOnly content exampleTestcaseList metaData } }\",\"variables\":{\"s\":\""
                + slug.replaceAll("[^a-z0-9-]", "") + "\"}}";
        HttpRequest req = HttpRequest.newBuilder(URI.create("https://leetcode.com/graphql"))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .header("Referer", "https://leetcode.com/problems/" + slug + "/")
                .header("User-Agent", "Mozilla/5.0")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200) throw new IllegalStateException("LeetCode answered HTTP " + res.statusCode());
        Map<String, Object> root = (Map<String, Object>) new Json(res.body()).parse();
        Map<String, Object> data = (Map<String, Object>) root.get("data");
        Object question = data == null ? null : data.get("question");
        if (question == null) throw new IllegalStateException("'" + slug + "' not found on LeetCode");
        return (Map<String, Object>) question;
    }

    /** The text after every "Output" label, in page order. */
    static List<String> outputs(String html) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("<strong>Output:?</strong>\\s*(.*?)(?=\\n|</p>|</span>|<strong>)").matcher(html);
        while (m.find()) out.add(text(m.group(1)).trim());
        return out;
    }

    static String text(String html) {
        return html.replaceAll("<[^>]+>", "")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&nbsp;", " ").replace("&amp;", "&");
    }

    /** Public instance methods of the solution class (constructors excluded). */
    static List<Method> methods(String src, String cls) {
        List<Method> out = new ArrayList<>();
        Matcher m = Pattern.compile("(?m)^\\s*public\\s+(?!class\\b|static\\b)([\\w<>\\[\\], ?]+?)\\s+(\\w+)\\s*\\(([^)]*)\\)").matcher(src);
        while (m.find()) {
            List<String[]> params = new ArrayList<>();
            for (String p : splitTop(m.group(3), ',')) {
                p = p.trim();
                if (p.isEmpty()) continue;
                int sp = p.lastIndexOf(' ');
                params.add(new String[] {p.substring(0, sp).replace(" ", ""), p.substring(sp + 1)});
            }
            out.add(new Method(m.group(1).replace(" ", ""), m.group(2), params));
        }
        return out;
    }

    static List<String> splitTop(String s, char sep) {
        List<String> parts = new ArrayList<>();
        int depth = 0, start = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '<') depth++;
            else if (c == '>') depth--;
            else if (c == sep && depth == 0) { parts.add(s.substring(start, i)); start = i + 1; }
        }
        parts.add(s.substring(start));
        return parts;
    }

    // ------------------------------------------------------------------ code generation

    static final class Gen {
        final String cls;
        final List<Method> methods;
        final Map<String, Object> meta;
        final boolean anyOrder;
        final String src;
        final boolean design;
        final Set<String> imports = new TreeSet<>();
        final Set<String> statics = new TreeSet<>();

        Gen(String cls, List<Method> methods, Map<String, Object> meta, boolean anyOrder, String src) {
            this.cls = cls;
            this.methods = methods;
            this.meta = meta;
            this.anyOrder = anyOrder;
            this.src = src;
            this.design = Boolean.TRUE.equals(meta.get("systemdesign"));
            if (methods.isEmpty()) throw new IllegalStateException("no public methods in " + cls);
            statics.add("org.assertj.core.api.Assertions.assertThat");
        }

        Method method(String name) {
            for (Method m : methods) if (m.name.equals(name)) return m;
            return null;
        }

        String file(String pkg, List<String> bodies) {
            imports.add("interviewkit.support.ProblemTest");
            imports.add("org.junit.jupiter.api.Test");
            StringBuilder sb = new StringBuilder("package ").append(pkg).append(";\n\n");
            for (String s : statics) sb.append("import static ").append(s).append(";\n");
            sb.append("\n");
            for (String s : imports) sb.append("import ").append(s).append(";\n");
            sb.append("\nclass ").append(cls).append("Test extends ProblemTest {\n");
            if (!design) sb.append("\n    private final ").append(cls).append(" s = new ").append(cls).append("();\n");
            for (int i = 0; i < bodies.size(); i++) {
                sb.append("\n    @Test\n    void example").append(i + 1).append("() {\n");
                for (String line : bodies.get(i).split("\n")) sb.append(line.isEmpty() ? "" : "        " + line).append("\n");
                sb.append("    }\n");
            }
            return sb.append("}\n").toString();
        }

        String example(String input, String output) {
            if (design) return designExample(input, output);
            Object expected = new Json(output).parse();
            List<Object> values = new ArrayList<>();
            for (String line : input.split("\n")) values.add(new Json(line).parse());

            if (method("serialize") != null && method("deserialize") != null) {  // codec round trip
                Method ser = method("serialize");
                String tree = value(ser.params.get(0)[0], values.get(0));
                return assertion(method("deserialize").ret, "s.deserialize(s.serialize(" + tree + "))", expected);
            }

            Method m = method(String.valueOf(meta.get("name")));
            if (m == null && methods.size() == 1) m = methods.get(0);
            if (m == null) throw new IllegalStateException("no method called " + meta.get("name"));

            @SuppressWarnings("unchecked")
            List<Map<String, Object>> metaParams = (List<Map<String, Object>>) meta.getOrDefault("params", List.of());
            Map<String, Object> byName = new LinkedHashMap<>();
            for (int i = 0; i < metaParams.size() && i < values.size(); i++) byName.put((String) metaParams.get(i).get("name"), values.get(i));

            // One expression per parameter. Some LeetCode inputs are not literals of the Java type:
            // a cycle position next to a list, or a node value standing for a node of the tree.
            List<String> exprs = new ArrayList<>();
            String treeRoot = null;
            boolean refersBack = false;
            for (int i = 0; i < m.params.size(); i++) {
                String type = m.params.get(i)[0], name = m.params.get(i)[1];
                if (!byName.containsKey(name) && i >= values.size()) throw new IllegalStateException("no input for " + name);
                Object v = byName.containsKey(name) ? byName.get(name) : values.get(i);
                if (type.equals("ListNode") && byName.containsKey("pos") && !hasParam(m, "pos")) {
                    statics.add("interviewkit.support.Structures.cycle");
                    exprs.add("cycle(" + value("int[]", v) + ", " + num(byName.get("pos")) + ")");
                } else if (type.equals("TreeNode") && v != null && !(v instanceof List) && treeRoot != null) {
                    statics.add("interviewkit.support.Structures.find");
                    exprs.add("find(" + treeRoot + ", " + num(v) + ")");
                    refersBack = true;
                } else {
                    if (type.equals("TreeNode") && treeRoot == null) treeRoot = name;
                    exprs.add(value(type, v));
                }
            }
            // Locals are only needed when the test refers back to an argument (in-place result, find(root, ..)).
            List<String> lines = new ArrayList<>();
            List<String> args = new ArrayList<>(exprs);
            if (m.ret.equals("void") || refersBack) {
                for (int i = 0; i < m.params.size(); i++) {
                    if (exprs.get(i).startsWith("find(")) continue;
                    String local = local(m.params.get(i)[1]);
                    lines.add(m.params.get(i)[0] + " " + local + " = " + exprs.get(i) + ";");
                    args.set(i, local);
                }
                if (treeRoot != null && !treeRoot.equals(local(treeRoot))) {
                    for (int i = 0; i < args.size(); i++) args.set(i, args.get(i).replace("find(" + treeRoot + ",", "find(" + local(treeRoot) + ","));
                }
            }
            String call = "s." + m.name + "(" + String.join(", ", args) + ")";
            if (m.ret.equals("void")) {
                if (m.params.isEmpty()) throw new IllegalStateException("void method without parameters");
                lines.add(call + ";");
                lines.add(assertion(m.params.get(0)[0], local(m.params.get(0)[1]), expected));
            } else {
                lines.add(assertion(m.ret, call, expected));
            }
            return String.join("\n", lines);
        }

        /** Local variable for a parameter; "s" is taken by the solution instance. */
        static String local(String param) {
            return param.equals("s") ? "input" : param;
        }

        boolean hasParam(Method m, String name) {
            return m.params.stream().anyMatch(p -> p[1].equals(name));
        }

        String designExample(String input, String output) {
            String[] lines = input.split("\n");
            List<?> ops = (List<?>) new Json(lines[0]).parse();
            List<?> args = (List<?>) new Json(lines[1]).parse();
            List<?> expected = (List<?>) new Json(output).parse();
            List<String> out = new ArrayList<>();
            List<?> ctorArgs = (List<?>) args.get(0);
            boolean ctorOk = ctorArgs.isEmpty();
            String ctor = "var s = new " + cls + "(" + raw(ctorArgs) + ");";
            out.add(ctor);
            boolean ok = ctorOk;
            for (int i = 1; i < ops.size(); i++) {
                String name = (String) ops.get(i);
                Method m = method(name);
                if (m == null) { ok = false; out.add("// " + name + "(" + raw((List<?>) args.get(i)) + ") -> " + Json.write(expected.get(i))); continue; }
                List<?> a = (List<?>) args.get(i);
                List<String> rendered = new ArrayList<>();
                for (int j = 0; j < m.params.size(); j++) rendered.add(value(m.params.get(j)[0], a.get(j)));
                String call = "s." + name + "(" + String.join(", ", rendered) + ")";
                Object e = i < expected.size() ? expected.get(i) : null;
                out.add(m.ret.equals("void") || e == null ? call + ";" : assertion(m.ret, call, e));
            }
            if (ok) return String.join("\n", out);
            // the class doesn't have the needed constructor/methods yet: keep the steps as a comment
            StringBuilder sb = new StringBuilder("// Add the constructor/methods LeetCode expects, then uncomment:\n");
            for (String l : out) sb.append("// ").append(l.replaceFirst("^// ", "")).append("\n");
            return sb.append("addExamples();").toString();
        }

        String raw(List<?> values) {
            List<String> parts = new ArrayList<>();
            for (Object v : values) parts.add(Json.write(v));
            return String.join(", ", parts);
        }

        // ---- assertions

        String assertion(String type, String actual, Object exp) {
            switch (type) {
                case "boolean", "Boolean":
                    return "assertThat(" + actual + ")." + (Boolean.TRUE.equals(exp) ? "isTrue()" : "isFalse()") + ";";
                case "double", "Double", "float", "Float":
                    statics.add("org.assertj.core.api.Assertions.within");
                    return "assertThat(" + actual + ").isCloseTo(" + value("double", exp) + ", within(1e-5));";
                case "ListNode":
                    imports.add("interviewkit.common.ListNode");
                    return sequence("ListNode.toArray(" + actual + ")", "int", (List<?>) exp);
                case "TreeNode":
                    imports.add("interviewkit.common.TreeNode");
                    if (!(exp instanceof List<?> l)) return "assertThat(" + actual + ".val).isEqualTo(" + num(exp) + ");";
                    return sequence("TreeNode.toList(" + actual + ")", "Integer", l);
                case "Node":
                    statics.add("interviewkit.support.Structures.adjacency");
                    imports.add("interviewkit.common.Node");
                    return "assertThat(adjacency(" + actual + ")).isDeepEqualTo(" + value("int[][]", exp) + ");";
                default:
                    break;
            }
            if (type.endsWith("[][]")) {
                if (anyOrder) return "assertThat((Object[]) " + actual + ").containsExactlyInAnyOrder(" + elements(type.substring(0, type.length() - 2), (List<?>) exp) + ");";
                return "assertThat(" + actual + ").isDeepEqualTo(" + value(type, exp) + ");";
            }
            if (type.endsWith("[]")) return sequence(actual, type.substring(0, type.length() - 2), (List<?>) exp);
            if (type.startsWith("List<List<")) {
                if (((List<?>) exp).isEmpty()) return "assertThat(" + actual + ").isEmpty();";
                imports.add("java.util.List");
                if (anyOrder) {
                    statics.add("interviewkit.support.Structures.unordered");
                    return "assertThat(unordered(" + actual + ")).isEqualTo(unordered(" + value(type, exp) + "));";
                }
                return "assertThat(" + actual + ").isEqualTo(" + value(type, exp) + ");";
            }
            if (type.startsWith("List<")) return sequence(actual, inner(type), (List<?>) exp);
            return "assertThat(" + actual + ").isEqualTo(" + value(type, exp) + ");";
        }

        String sequence(String actual, String elem, List<?> exp) {
            if (exp == null || exp.isEmpty()) return "assertThat(" + actual + ").isEmpty();";
            return "assertThat(" + actual + ")." + (anyOrder ? "containsExactlyInAnyOrder(" : "containsExactly(") + elements(elem, exp) + ");";
        }

        String elements(String type, List<?> values) {
            List<String> parts = new ArrayList<>();
            for (Object v : values) parts.add(value(type, v));
            return String.join(", ", parts);
        }

        // ---- values

        String value(String type, Object v) {
            switch (type) {
                case "int", "short", "byte": return intLit(v);
                case "Integer": return v == null ? "null" : intLit(v);
                case "long", "Long": return v == null ? "null" : num(v) + "L";
                case "double", "Double", "float", "Float": {
                    String d = Double.toString(Double.parseDouble(num(v)));
                    return type.startsWith("f") || type.startsWith("F") ? d + "f" : d;
                }
                case "boolean", "Boolean": return String.valueOf(v);
                case "char", "Character": return charLit(String.valueOf(v));
                case "String": return v == null ? "null" : strLit((String) v);
                case "ListNode": {
                    imports.add("interviewkit.common.ListNode");
                    return "ListNode.of(" + elements("int", (List<?>) v) + ")";
                }
                case "TreeNode": {
                    imports.add("interviewkit.common.TreeNode");
                    List<?> l = (List<?>) v;
                    if (l == null || l.stream().allMatch(Objects::isNull)) return "null";
                    return "TreeNode.of(" + elements("Integer", l) + ")";
                }
                case "Node": {
                    imports.add("interviewkit.common.Node");
                    return "Node.of(" + value("int[][]", v) + ")";
                }
                default: break;
            }
            if (type.equals("char[][]") && isCharGrid(v)) {
                statics.add("interviewkit.support.Grids.chars");
                List<String> rows = new ArrayList<>();
                for (Object row : (List<?>) v) {
                    StringBuilder sb = new StringBuilder();
                    for (Object c : (List<?>) row) sb.append(c);
                    rows.add(strLit(sb.toString()));
                }
                return "chars(" + String.join(", ", rows) + ")";
            }
            if (type.endsWith("[]")) {
                String base = type.replace("[]", "");
                if (base.equals("ListNode") || base.equals("TreeNode")) imports.add("interviewkit.common." + base);
                return "new " + type + " " + arrayInit(type.substring(0, type.length() - 2), (List<?>) v);
            }
            if (type.startsWith("List<")) {
                imports.add("java.util.List");
                return "List.of(" + elements(inner(type), (List<?>) v) + ")";
            }
            throw new IllegalStateException("don't know how to write a " + type);
        }

        String arrayInit(String elem, List<?> values) {
            List<String> parts = new ArrayList<>();
            for (Object v : values) parts.add(elem.endsWith("[]") ? arrayInit(elem.substring(0, elem.length() - 2), (List<?>) v) : value(elem, v));
            return "{" + String.join(", ", parts) + "}";
        }

        boolean isCharGrid(Object v) {
            if (!(v instanceof List<?> rows) || rows.isEmpty()) return false;
            for (Object row : rows) {
                if (!(row instanceof List<?> cells)) return false;
                for (Object c : cells) if (!(c instanceof String s) || s.length() != 1 || s.equals("\"") || s.equals("\\")) return false;
            }
            return true;
        }

        static String inner(String listType) {
            return listType.substring(listType.indexOf('<') + 1, listType.lastIndexOf('>'));
        }
    }

    static String num(Object v) {
        if (v instanceof Json.Num n) return n.raw();
        if (v instanceof String s && s.matches("-?\\d+")) return s;
        throw new IllegalStateException("expected a number, got " + Json.write(v));
    }

    static String intLit(Object v) {
        String n = num(v);
        long l = Long.parseLong(n);
        return l > Integer.MAX_VALUE || l < Integer.MIN_VALUE ? "(int) " + n + "L" : n;
    }

    static String strLit(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) sb.append(escape(c, '"'));
        return sb.append('"').toString();
    }

    static String charLit(String s) {
        if (s.length() != 1) throw new IllegalStateException("not a char: " + s);
        return "'" + escape(s.charAt(0), '\'') + "'";
    }

    static String escape(char c, char quote) {
        if (c == quote || c == '\\') return "\\" + c;
        if (c == '\n') return "\\n";
        if (c == '\t') return "\\t";
        if (c < 0x20 || c > 0x7e) return String.format("\\u%04x", (int) c);
        return String.valueOf(c);
    }

    // ------------------------------------------------------------------ tiny JSON parser

    static final class Json {
        record Num(String raw) {}

        final String s;
        int i;

        Json(String s) { this.s = s.trim(); }

        Object parse() {
            Object v = value();
            ws();
            if (i != s.length()) throw new IllegalStateException("can't read value: " + s);
            return v;
        }

        Object value() {
            ws();
            if (i >= s.length()) throw new IllegalStateException("can't read value: " + s);
            char c = s.charAt(i);
            if (c == '[') {
                i++;
                List<Object> out = new ArrayList<>();
                ws();
                if (peek(']')) { i++; return out; }
                while (true) {
                    out.add(value());
                    ws();
                    if (peek(',')) { i++; continue; }
                    if (peek(']')) { i++; return out; }
                    throw new IllegalStateException("can't read value: " + s);
                }
            }
            if (c == '{') {
                i++;
                Map<String, Object> out = new LinkedHashMap<>();
                ws();
                if (peek('}')) { i++; return out; }
                while (true) {
                    ws();
                    String k = string();
                    ws();
                    i++;  // ':'
                    out.put(k, value());
                    ws();
                    if (peek(',')) { i++; continue; }
                    if (peek('}')) { i++; return out; }
                    throw new IllegalStateException("can't read value: " + s);
                }
            }
            if (c == '"') return string();
            if (s.startsWith("true", i)) { i += 4; return true; }
            if (s.startsWith("false", i)) { i += 5; return false; }
            if (s.startsWith("null", i)) { i += 4; return null; }
            int start = i;
            while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
            if (start == i) throw new IllegalStateException("can't read value: " + s);
            return new Num(s.substring(start, i));
        }

        String string() {
            if (!peek('"')) throw new IllegalStateException("can't read value: " + s);
            i++;
            StringBuilder sb = new StringBuilder();
            while (s.charAt(i) != '"') {
                char c = s.charAt(i++);
                if (c != '\\') { sb.append(c); continue; }
                char e = s.charAt(i++);
                switch (e) {
                    case 'n' -> sb.append('\n');
                    case 't' -> sb.append('\t');
                    case 'r' -> sb.append('\r');
                    case 'b' -> sb.append('\b');
                    case 'f' -> sb.append('\f');
                    case 'u' -> { sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; }
                    default -> sb.append(e);
                }
            }
            i++;
            return sb.toString();
        }

        boolean peek(char c) { return i < s.length() && s.charAt(i) == c; }

        void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }

        static String write(Object v) {
            if (v == null) return "null";
            if (v instanceof Num n) return n.raw();
            if (v instanceof String str) return strLit(str);
            if (v instanceof List<?> l) {
                List<String> parts = new ArrayList<>();
                for (Object o : l) parts.add(write(o));
                return "[" + String.join(",", parts) + "]";
            }
            return String.valueOf(v);
        }
    }
}
