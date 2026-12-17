package assessor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Minimal YAML reader (JDK only). It does not build objects; it "flattens" a YAML
 * file into dotted keys, e.g.  spring.security.oauth2.client.provider.bspAuth.token-uri = ${OAUTH_TOKEN_URI}
 * That is all we need to fill the template, and it avoids needing SnakeYAML.
 * Supports: nested maps, lists ("- x" and "- key: v"), comments, quotes,
 * block scalars ("|" and ">"), multiple documents ("---"). Helm "{{ }}" lines are skipped.
 */
public final class Yaml {

    /** One flattened value plus where it was found (used for the Evidence column). */
    public record Entry(String key, String value, Path file, int line) {
        public String where() { return file.getFileName() + ":" + line; }
    }

    private Yaml() {}

    public static LinkedHashMap<String, Entry> flatten(Path file) {
        LinkedHashMap<String, Entry> out = new LinkedHashMap<>();
        List<String> lines;
        try {
            lines = Files.readAllLines(file);
        } catch (IOException e) {
            try { lines = Arrays.asList(Files.readString(file, java.nio.charset.StandardCharsets.ISO_8859_1).split("\\R")); }
            catch (IOException ex) { return out; }
        }

        Deque<int[]> indents = new ArrayDeque<>();      // indent of each open key
        Deque<String> names = new ArrayDeque<>();       // name of each open key
        Map<String, Integer> listCounters = new HashMap<>();

        for (int i = 0; i < lines.size(); i++) {
            String raw = lines.get(i);
            String trimmed = raw.strip();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
            if (trimmed.startsWith("{{") || trimmed.startsWith("{{-")) continue;      // Helm template logic
            if (trimmed.equals("---") || trimmed.startsWith("--- ")) {               // new YAML document
                indents.clear(); names.clear(); listCounters.clear();
                continue;
            }
            int indent = raw.length() - raw.stripLeading().length();
            String content = raw.substring(indent);

            // List items: "- something". Treat each item as key "[n]" under its parent.
            while (content.startsWith("- ") || content.equals("-")) {
                pop(indents, names, indent);
                String parent = String.join(".", reversed(names));
                int idx = listCounters.merge(parent + "@" + indent, 1, Integer::sum) - 1;
                indents.push(new int[]{indent});
                names.push("[" + idx + "]");
                content = content.length() > 1 ? content.substring(2) : "";
                indent += 2;
                if (content.isBlank()) break;
                // scalar list item (no "key:")
                if (keyEnd(content) < 0) {
                    String path = String.join(".", reversed(names));
                    out.put(path, new Entry(path, clean(content), file, i + 1));
                    content = "";
                    break;
                }
            }
            if (content.isBlank()) continue;

            int colon = keyEnd(content);
            if (colon < 0) continue; // continuation of a multi-line plain scalar: ignore
            String key = unquote(content.substring(0, colon).strip());
            String value = content.substring(colon + 1).strip();

            pop(indents, names, indent);
            String prefix = String.join(".", reversed(names));
            String path = prefix.isEmpty() ? key : prefix + "." + key;

            if (value.isEmpty() || value.startsWith("#")) {           // opens a nested block
                indents.push(new int[]{indent});
                names.push(key);
                continue;
            }
            if (value.startsWith("|") || value.startsWith(">")) {       // block scalar
                StringBuilder sb = new StringBuilder();
                int j = i + 1;
                for (; j < lines.size(); j++) {
                    String l = lines.get(j);
                    if (!l.isBlank() && (l.length() - l.stripLeading().length()) <= indent) break;
                    sb.append(l.strip()).append(value.startsWith("|") ? "\n" : " ");
                }
                out.put(path, new Entry(path, sb.toString().strip(), file, i + 1));
                i = j - 1;
                continue;
            }
            out.put(path, new Entry(path, clean(value), file, i + 1));
        }
        return out;
    }

    /** Position of the ':' that ends a key, or -1. Ignores ':' inside quotes and URLs like http://x */
    private static int keyEnd(String s) {
        boolean sq = false, dq = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\'' && !dq) sq = !sq;
            else if (c == '"' && !sq) dq = !dq;
            else if (c == ':' && !sq && !dq) {
                if (i == s.length() - 1 || s.charAt(i + 1) == ' ' || s.charAt(i + 1) == '\t') {
                    String k = s.substring(0, i);
                    if (k.contains(" #")) return -1;
                    return i;
                }
            }
        }
        return -1;
    }

    private static void pop(Deque<int[]> indents, Deque<String> names, int indent) {
        while (!indents.isEmpty() && indents.peek()[0] >= indent) { indents.pop(); names.pop(); }
    }

    private static List<String> reversed(Deque<String> d) {
        List<String> l = new ArrayList<>(d);
        Collections.reverse(l);
        return l;
    }

    private static String clean(String v) {
        // strip trailing comment ( " # ..." ) when not inside quotes
        if (!(v.startsWith("\"") || v.startsWith("'"))) {
            int hash = v.indexOf(" #");
            if (hash >= 0) v = v.substring(0, hash).strip();
        }
        return unquote(v);
    }

    private static String unquote(String v) {
        if (v.length() >= 2 && ((v.startsWith("\"") && v.endsWith("\"")) || (v.startsWith("'") && v.endsWith("'"))))
            return v.substring(1, v.length() - 1);
        return v;
    }
}
