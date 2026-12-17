package assessor;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Collects everything we need from ONE service folder, without compiling it:
 * pom files, Spring config YAML, Kubernetes/Helm manifests, Dockerfile, CI files,
 * OpenAPI/AsyncAPI specs and simple text signals from the Java source code.
 */
public final class ServiceFiles {

    public final Path root;
    public final List<Pom> poms = new ArrayList<>();
    public final LinkedHashMap<String, Yaml.Entry> appConfig = new LinkedHashMap<>();   // application*.yaml/properties
    public final List<Path> appConfigFiles = new ArrayList<>();
    public final LinkedHashMap<String, Yaml.Entry> k8s = new LinkedHashMap<>();         // k8s / helm manifests
    public final List<Path> k8sFiles = new ArrayList<>();
    public final List<Path> dockerfiles = new ArrayList<>();
    public final List<String> dockerLines = new ArrayList<>();
    public final List<Path> ciFiles = new ArrayList<>();
    public final Map<String, String> ciEnv = new LinkedHashMap<>();
    public final List<Path> openApiSpecs = new ArrayList<>();
    public final List<Path> asyncApiSpecs = new ArrayList<>();
    public final List<String> asyncChannels = new ArrayList<>();
    /** signal name -> first evidence "File.java:line" */
    public final Map<String, String> codeSignals = new LinkedHashMap<>();
    public final Map<String, Integer> codeSignalCounts = new LinkedHashMap<>();
    public final List<String> hardcodedUrls = new ArrayList<>();
    public final List<String> errors = new ArrayList<>();
    public int javaFileCount = 0;

    private static final Set<String> SKIP_DIRS = Set.of("target", "build", ".git", ".idea", "node_modules", ".mvn", "out", "bin");
    private static final Set<String> K8S_DIR_HINTS = Set.of("k8s", "kubernetes", "helm", "charts", "chart", "deploy",
            "deployment", "deployments", "manifests", "openshift", "kustomize", "overlays", "base", "templates", ".k8s", "infra");

    /** Text patterns searched in src/main/java. Add your own here. */
    static final Map<String, Pattern> CODE_PATTERNS = new LinkedHashMap<>();
    static {
        CODE_PATTERNS.put("Scheduled", Pattern.compile("@Scheduled\\b|@EnableScheduling|SchedulerLock|org\\.quartz"));
        CODE_PATTERNS.put("KafkaListener", Pattern.compile("@KafkaListener\\b|KafkaConsumer<|@StreamListener|Consumer<.*Message|implements\\s+\\w*EventHandler|@EventListener\\b.*Kafka"));
        CODE_PATTERNS.put("KafkaProducer", Pattern.compile("KafkaTemplate<|KafkaProducer<|StreamBridge"));
        CODE_PATTERNS.put("RestController", Pattern.compile("@RestController\\b|@Controller\\b|@RequestMapping\\b"));
        CODE_PATTERNS.put("RestClient", Pattern.compile("RestTemplate\\b|WebClient\\b|@FeignClient\\b|RestClient\\b|HttpClient\\.new"));
        CODE_PATTERNS.put("JMS", Pattern.compile("@JmsListener\\b|JmsTemplate\\b|javax\\.jms|jakarta\\.jms"));
        CODE_PATTERNS.put("JPA", Pattern.compile("@Entity\\b|JpaRepository|CrudRepository|EntityManager\\b"));
        CODE_PATTERNS.put("JDBC", Pattern.compile("JdbcTemplate\\b|DataSource\\b|DriverManager\\."));
        CODE_PATTERNS.put("Caching", Pattern.compile("@Cacheable\\b|@EnableCaching\\b|CacheManager\\b|RedisTemplate\\b"));
        CODE_PATTERNS.put("FileSystem", Pattern.compile("new\\s+File\\(|Files\\.(write|newOutputStream|createFile|createDirector|copy|move)|FileOutputStream|FileWriter|Paths\\.get\\(\"/"));
        CODE_PATTERNS.put("EnvRead", Pattern.compile("System\\.getenv\\("));
        CODE_PATTERNS.put("JNDI", Pattern.compile("InitialContext\\b|lookup\\(\"java:|jndi", Pattern.CASE_INSENSITIVE));
        CODE_PATTERNS.put("javax", Pattern.compile("import\\s+javax\\.(persistence|servlet|validation|annotation\\.PostConstruct|ws|xml\\.bind|transaction|inject|jms)"));
        CODE_PATTERNS.put("jakarta", Pattern.compile("import\\s+jakarta\\."));
        CODE_PATTERNS.put("Session", Pattern.compile("HttpSession\\b|@SessionAttributes|@EnableRedisHttpSession|@EnableJdbcHttpSession"));
        CODE_PATTERNS.put("BatchJob", Pattern.compile("@EnableBatchProcessing|JobBuilder|StepBuilder|JobLauncher"));
        CODE_PATTERNS.put("Localhost", Pattern.compile("\"[^\"]*(localhost|127\\.0\\.0\\.1)[^\"]*\""));
        CODE_PATTERNS.put("Tracing", Pattern.compile("io\\.opentelemetry|brave\\.|io\\.micrometer\\.tracing|Tracer\\b"));
        CODE_PATTERNS.put("ThreadLocalState", Pattern.compile("static\\s+(final\\s+)?(Map|List|Set)<.*=\\s*new\\s+(Hash|ArrayList|Concurrent)"));
    }
    private static final Pattern URL_LITERAL = Pattern.compile("\"(https?://[^\"\\s]+)\"");

    public ServiceFiles(Path root) { this.root = root; }

    public static ServiceFiles scan(Path root) throws IOException {
        ServiceFiles s = new ServiceFiles(root);
        List<Path> files;
        try (Stream<Path> walk = Files.walk(root)) {
            files = walk.filter(p -> !isSkipped(root, p)).filter(Files::isRegularFile).toList();
        }
        for (Path f : files) {
            String name = f.getFileName().toString();
            String lower = name.toLowerCase(Locale.ROOT);
            String rel = root.relativize(f).toString().replace('\\', '/');
            try {
                if (name.equals("pom.xml")) {
                    s.poms.add(Pom.read(f));
                } else if (lower.endsWith(".java") && rel.contains("src/main/java")) {
                    s.javaFileCount++;
                    s.scanJava(f);
                } else if (lower.matches("application(-[\\w.-]+)?\\.(ya?ml)|bootstrap(-[\\w.-]+)?\\.(ya?ml)") && rel.contains("src/main")) {
                    s.appConfigFiles.add(f);
                    Yaml.flatten(f).forEach((k, v) -> s.appConfig.putIfAbsent(profileKey(name, k), v));
                } else if (lower.matches("application(-[\\w.-]+)?\\.properties") && rel.contains("src/main")) {
                    s.appConfigFiles.add(f);
                    s.readProperties(f, name);
                } else if (lower.startsWith("dockerfile") || lower.equals("containerfile")) {
                    s.dockerfiles.add(f);
                    for (String l : Files.readAllLines(f)) if (!l.isBlank() && !l.strip().startsWith("#")) s.dockerLines.add(l.strip());
                } else if (lower.startsWith(".gitlab-ci") || lower.equals("jenkinsfile") || lower.equals("azure-pipelines.yml")
                        || rel.startsWith(".github/workflows") || lower.startsWith("gitlab-ci")) {
                    s.ciFiles.add(f);
                    if (lower.endsWith(".env")) s.readEnvFile(f);
                } else if (lower.endsWith(".yaml") || lower.endsWith(".yml") || lower.endsWith(".json")) {
                    s.classifyYaml(f, rel);
                }
            } catch (Exception e) {
                s.errors.add(rel + ": " + e.getClass().getSimpleName() + " " + e.getMessage());
            }
        }
        return s;
    }

    /** Keys from application-prd.yaml get a "[prd] " prefix so per-profile values are not lost. */
    private static String profileKey(String fileName, String key) {
        Matcher m = Pattern.compile("^(?:application|bootstrap)-([\\w.-]+)\\.").matcher(fileName);
        return m.find() ? "[" + m.group(1) + "] " + key : key;
    }

    private static boolean isSkipped(Path root, Path p) {
        for (Path part : root.relativize(p)) if (SKIP_DIRS.contains(part.toString())) return true;
        String rel = root.relativize(p).toString().replace('\\', '/');
        return rel.contains("src/test/");
    }

    private void scanJava(Path f) throws IOException {
        List<String> lines;
        try { lines = Files.readAllLines(f); }
        catch (IOException e) { lines = Arrays.asList(Files.readString(f, java.nio.charset.StandardCharsets.ISO_8859_1).split("\\R")); }
        for (int i = 0; i < lines.size(); i++) {
            String l = lines.get(i);
            String t = l.strip();
            if (t.startsWith("//") || t.startsWith("*")) continue;
            for (var e : CODE_PATTERNS.entrySet()) {
                if (e.getValue().matcher(l).find()) {
                    codeSignals.putIfAbsent(e.getKey(), f.getFileName() + ":" + (i + 1));
                    codeSignalCounts.merge(e.getKey(), 1, Integer::sum);
                }
            }
            Matcher m = URL_LITERAL.matcher(l);
            while (m.find()) {
                String url = m.group(1);
                if (!url.contains("w3.org") && !url.contains("swagger.io") && !url.contains("apache.org") && hardcodedUrls.size() < 20)
                    hardcodedUrls.add(url + " (" + f.getFileName() + ":" + (i + 1) + ")");
            }
        }
    }

    private void readProperties(Path f, String fileName) throws IOException {
        List<String> lines = Files.readAllLines(f);
        for (int i = 0; i < lines.size(); i++) {
            String l = lines.get(i).strip();
            if (l.isEmpty() || l.startsWith("#") || l.startsWith("!")) continue;
            int eq = indexOfSep(l);
            if (eq < 0) continue;
            String k = l.substring(0, eq).strip(), v = l.substring(eq + 1).strip();
            appConfig.putIfAbsent(profileKey(fileName, k), new Yaml.Entry(k, v, f, i + 1));
        }
    }

    private static int indexOfSep(String l) {
        int a = l.indexOf('='), b = l.indexOf(':');
        if (a < 0) return b;
        if (b < 0) return a;
        return Math.min(a, b);
    }

    private void readEnvFile(Path f) throws IOException {
        for (String l : Files.readAllLines(f)) {
            int eq = l.indexOf('=');
            if (eq > 0 && !l.strip().startsWith("#")) ciEnv.put(l.substring(0, eq).strip(), l.substring(eq + 1).strip());
        }
    }

    private void classifyYaml(Path f, String rel) throws IOException {
        String head;
        try { head = Files.readString(f); } catch (IOException e) { return; }
        if (head.length() > 400_000) head = head.substring(0, 400_000);
        String top = head.length() > 2000 ? head.substring(0, 2000) : head;
        if (top.matches("(?s).*(^|\\n)\\s*\"?asyncapi\"?\\s*:.*")) {
            asyncApiSpecs.add(f);
            if (f.toString().endsWith(".json")) return;
            Yaml.flatten(f).keySet().stream()
                    .filter(k -> k.startsWith("channels.")).map(k -> k.substring("channels.".length()))
                    .map(k -> k.contains(".") ? k.substring(0, firstTopLevelDot(k)) : k)
                    .distinct().forEach(c -> { if (!asyncChannels.contains(c)) asyncChannels.add(c); });
            return;
        }
        if (top.matches("(?s).*(^|\\n)\\s*\"?(openapi|swagger)\"?\\s*:.*")) { openApiSpecs.add(f); return; }
        boolean k8sDir = false;
        for (Path part : root.relativize(f)) if (K8S_DIR_HINTS.contains(part.toString().toLowerCase(Locale.ROOT))) k8sDir = true;
        boolean k8sContent = head.contains("apiVersion:") && head.contains("kind:");
        String fn = f.getFileName().toString().toLowerCase(Locale.ROOT);
        if (k8sContent || (k8sDir && !rel.contains("src/main")) || fn.startsWith("values")) {
            k8sFiles.add(f);
            String prefix = "[" + root.relativize(f).toString().replace('\\', '/') + "] ";
            Yaml.flatten(f).forEach((k, v) -> k8s.put(prefix + k, v));
        }
    }

    private static int firstTopLevelDot(String k) {
        // channel names may contain dots; keep up to the first sub-key we know (publish/subscribe/messages/...)
        for (String sub : List.of(".publish", ".subscribe", ".messages", ".address", ".description", ".bindings", ".parameters", ".servers"))
            if (k.contains(sub)) return k.indexOf(sub);
        return k.indexOf('.');
    }

    // ---------- helpers used by the analyzer ----------

    public List<Pom.Dep> allDependencies() {
        List<Pom.Dep> l = new ArrayList<>();
        for (Pom p : poms) l.addAll(p.dependencies);
        return l;
    }

    public List<String> allPlugins() {
        List<String> l = new ArrayList<>();
        for (Pom p : poms) l.addAll(p.plugins);
        return l;
    }

    public List<Pom.PluginExec> allExecutions() {
        List<Pom.PluginExec> l = new ArrayList<>();
        for (Pom p : poms) l.addAll(p.executions);
        return l;
    }

    public Pom rootPom() {
        return poms.stream().min(Comparator.comparingInt(p -> p.file.getNameCount())).orElse(null);
    }

    public String property(String... names) {
        for (Pom p : poms) for (String n : names) if (p.properties.containsKey(n)) return p.resolve(p.properties.get(n));
        return "";
    }
}
