package assessor;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads pom.xml with the JDK's built-in XML parser (javax.xml / DOM).
 * Works without downloading any dependency: we only read what is written in the file.
 * Note: versions inherited from an internal parent pom (e.g. bsp-core-service-parent) show as "managed".
 */
public final class Pom {

    public record Dep(String groupId, String artifactId, String version, String scope, String type, String classifier) {
        public String ga() { return groupId + ":" + artifactId; }
        public String gav() { return ga() + (version.isBlank() ? "" : ":" + version); }
    }

    /** A build plugin execution, with its <configuration> flattened to key=value. */
    public record PluginExec(String plugin, String executionId, Map<String, String> config) {}

    public Path file;
    public String groupId = "", artifactId = "", version = "", packaging = "jar", name = "", description = "";
    public String parent = "";                 // groupId:artifactId:version of parent
    public final Map<String, String> properties = new LinkedHashMap<>();
    public final List<Dep> dependencies = new ArrayList<>();
    public final List<Dep> managedDependencies = new ArrayList<>();
    public final List<String> plugins = new ArrayList<>();        // groupId:artifactId:version
    public final List<PluginExec> executions = new ArrayList<>();
    public final List<String> modules = new ArrayList<>();

    public static Pom read(Path file) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        // Security hardening: never load external entities/DTDs from a file we did not write.
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        f.setExpandEntityReferences(false);
        Document doc = f.newDocumentBuilder().parse(file.toFile());
        Element project = doc.getDocumentElement();
        Pom p = new Pom();
        p.file = file;
        p.groupId = text(project, "groupId");
        p.artifactId = text(project, "artifactId");
        p.version = text(project, "version");
        p.packaging = Optional.ofNullable(emptyToNull(text(project, "packaging"))).orElse("jar");
        p.name = text(project, "name");
        p.description = text(project, "description").replaceAll("\\s+", " ").strip();

        Element parent = child(project, "parent");
        if (parent != null) {
            p.parent = text(parent, "groupId") + ":" + text(parent, "artifactId") + ":" + text(parent, "version");
            if (p.groupId.isBlank()) p.groupId = text(parent, "groupId");
        }
        Element props = child(project, "properties");
        if (props != null) for (Element e : children(props)) p.properties.put(e.getTagName(), e.getTextContent().strip());
        p.properties.putIfAbsent("project.version", p.version);

        Element mods = child(project, "modules");
        if (mods != null) for (Element m : children(mods)) p.modules.add(m.getTextContent().strip());

        Element deps = child(project, "dependencies");
        if (deps != null) for (Element d : children(deps)) p.dependencies.add(dep(d, p));
        Element dm = child(project, "dependencyManagement");
        if (dm != null && child(dm, "dependencies") != null)
            for (Element d : children(child(dm, "dependencies"))) p.managedDependencies.add(dep(d, p));

        // Plugins from <build><plugins> and <build><pluginManagement><plugins>
        Element build = child(project, "build");
        if (build != null) {
            List<Element> pluginEls = new ArrayList<>();
            if (child(build, "plugins") != null) pluginEls.addAll(children(child(build, "plugins")));
            Element pm = child(build, "pluginManagement");
            if (pm != null && child(pm, "plugins") != null) pluginEls.addAll(children(child(pm, "plugins")));
            for (Element pl : pluginEls) {
                String ga = text(pl, "groupId") + ":" + text(pl, "artifactId");
                String v = p.resolve(text(pl, "version"));
                p.plugins.add(ga + (v.isBlank() ? "" : ":" + v));
                Element conf = child(pl, "configuration");
                if (conf != null) p.executions.add(new PluginExec(ga, "(plugin)", flattenXml(conf, p)));
                Element execs = child(pl, "executions");
                if (execs != null) for (Element ex : children(execs)) {
                    Element c = child(ex, "configuration");
                    p.executions.add(new PluginExec(ga, text(ex, "id"), c == null ? Map.of() : flattenXml(c, p)));
                }
            }
        }
        return p;
    }

    private static Dep dep(Element d, Pom p) {
        return new Dep(p.resolve(text(d, "groupId")), p.resolve(text(d, "artifactId")), p.resolve(text(d, "version")),
                text(d, "scope"), text(d, "type"), text(d, "classifier"));
    }

    private static final Pattern PROP = Pattern.compile("\\$\\{([^}]+)}");

    /** Replace ${prop} with values from <properties>. Unknown ones are kept as-is. */
    public String resolve(String s) {
        if (s == null) return "";
        for (int guard = 0; guard < 5 && s.contains("${"); guard++) {
            Matcher m = PROP.matcher(s);
            StringBuilder sb = new StringBuilder();
            boolean changed = false;
            while (m.find()) {
                String v = properties.get(m.group(1));
                if (v != null) changed = true;
                m.appendReplacement(sb, Matcher.quoteReplacement(v != null ? v : m.group()));
            }
            m.appendTail(sb);
            s = sb.toString();
            if (!changed) break;
        }
        return s;
    }

    private static Map<String, String> flattenXml(Element root, Pom p) {
        Map<String, String> out = new LinkedHashMap<>();
        walk(root, "", out, p);
        return out;
    }

    private static void walk(Element e, String prefix, Map<String, String> out, Pom p) {
        List<Element> kids = children(e);
        if (kids.isEmpty()) {
            if (!prefix.isEmpty()) out.merge(prefix, p.resolve(e.getTextContent().strip()), (a, b) -> a + ", " + b);
            return;
        }
        for (Element k : kids) walk(k, prefix.isEmpty() ? k.getTagName() : prefix + "." + k.getTagName(), out, p);
    }

    static Element child(Element parent, String tag) {
        for (Element e : children(parent)) if (e.getTagName().equals(tag)) return e;
        return null;
    }

    static List<Element> children(Element parent) {
        List<Element> l = new ArrayList<>();
        NodeList nl = parent.getChildNodes();
        for (int i = 0; i < nl.getLength(); i++) if (nl.item(i).getNodeType() == Node.ELEMENT_NODE) l.add((Element) nl.item(i));
        return l;
    }

    static String text(Element parent, String tag) {
        Element c = child(parent, tag);
        return c == null ? "" : c.getTextContent().strip();
    }

    private static String emptyToNull(String s) { return s == null || s.isBlank() ? null : s; }
}
