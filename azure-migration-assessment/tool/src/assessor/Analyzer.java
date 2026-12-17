package assessor;

import assessor.Model.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Turns the raw facts from {@link ServiceFiles} into the template tabs.
 * Target platform decisions are fixed here: Kubernetes -> AKS, Kafka/Axual -> Azure Event Hubs,
 * secrets -> Azure Key Vault. Change the constants below if a decision changes.
 */
public final class Analyzer {

    // ---- Programme-level target decisions (edit here if they change) ----
    static final String T_RUNTIME = "Azure Kubernetes Service (AKS)";
    static final String T_KAFKA = "Azure Event Hubs (Kafka endpoint, Standard tier or higher)";
    static final String T_SECRETS = "Azure Key Vault + Secrets Store CSI driver + Workload Identity";
    static final String T_CONFIG = "Kubernetes ConfigMap per environment (AKS)";
    static final String T_REGISTRY = "Azure Container Registry (ACR)";
    static final String T_OBS = "Azure Monitor: Application Insights (OpenTelemetry Java agent) + Container Insights";

    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([A-Za-z0-9_.\\-]+)(?::([^}]*))?}");
    private static final Pattern ENDPOINT_KEY = Pattern.compile(
            "(base-?path|base-?url|url|uri|host|hostname|endpoint|endpoints|external-host|external-path|bootstrap-servers|address|server-url)$");
    private static final Set<String> GENERIC_SEGMENTS = Set.of("client", "clients", "rest", "api", "apis", "config", "properties",
            "endpoint", "endpoints", "service", "services", "external", "integration", "integrations", "app", "core", "http",
            "web", "connection", "spring", "default", "ssl", "base", "headers", "remote", "outbound", "downstream");

    private final ServiceFiles f;
    private final ServiceReport r = new ServiceReport();
    private final List<Pom.Dep> deps;
    private final List<String> plugins;
    private final List<Pom.PluginExec> execs;

    private Analyzer(ServiceFiles f) {
        this.f = f;
        this.deps = f.allDependencies();
        this.plugins = f.allPlugins();
        this.execs = f.allExecutions();
    }

    public static ServiceReport analyze(ServiceFiles files) {
        Analyzer a = new Analyzer(files);
        a.run();
        return a.r;
    }

    private void run() {
        Pom root = f.rootPom();
        r.folder = f.root.getFileName().toString();
        r.service = root != null && !root.artifactId.isBlank() ? root.artifactId : r.folder;
        r.errors.addAll(f.errors);
        r.description = describe(root);

        findDownstream();
        findTopics();
        r.exposesApi = f.codeSignals.containsKey("RestController") || !f.openApiSpecs.isEmpty()
                || execs.stream().anyMatch(e -> "server".equalsIgnoreCase(e.config().getOrDefault("configOptions.interfaceOnly", ""))
                || e.config().getOrDefault("generatorName", "").equals("spring") && !"client".equals(libraryOf(e)));

        r.sheets.add(descriptionSheet(root));
        r.sheets.add(technologiesSheet(root));
        r.sheets.add(detailsSheet());
        // "Up and DownStream" is added later by DependencyGraph, once all services are known.
        r.sheets.add(remediationSheet());
        r.sheets.add(runtimeSheet());
        r.sheets.add(azureMappingSheet());
        computeEffort();
        // Open Questions sheet is built last (other steps add questions) -> see finish()
    }

    /** Called after the cross-service graph has added upstream links. */
    public static void finish(ServiceReport r) {
        Sheet q = new Sheet("Open Questions", List.of("#", "Question", "Why it matters", "Owner"), new int[]{5, 70, 55, 18}, false);
        int i = 1;
        for (String[] o : r.openQuestions) q.row(String.valueOf(i++), o[0], o[1], o[2]);
        if (!r.errors.isEmpty()) for (String e : r.errors) q.row(String.valueOf(i++), "File could not be read: " + e, "Values from this file are missing in the sheet", "Analyst");
        r.sheets.add(q);
    }

    // =====================================================================================
    // Description
    // =====================================================================================
    private String describe(Pom root) {
        if (root != null && !root.description.isBlank() && !root.description.contains("${")) return root.description;
        for (String readme : List.of("README.md", "readme.md", "README.MD", "Readme.md", "README.txt")) {
            Path p = f.root.resolve(readme);
            if (Files.exists(p)) {
                try {
                    for (String para : Files.readString(p).split("\\R\\s*\\R")) {
                        String t = para.strip();
                        if (!t.isEmpty() && !t.startsWith("#") && !t.startsWith("[") && !t.startsWith("!") && !t.startsWith("```") && t.length() > 30)
                            return t.replaceAll("\\s+", " ");
                    }
                } catch (Exception ignored) {}
            }
        }
        r.ask("What does this service do (one line for the Description tab)?", "No <description> in pom.xml and no README summary found", "App team");
        return "TODO: add one-line purpose (not found in pom.xml/README)";
    }

    private Sheet descriptionSheet(Pom root) {
        Sheet s = new Sheet("Description", List.of("API's", r.service), new int[]{26, 110}, true);
        s.row("Description", r.description);
        s.row("Group / Artifact", root == null ? "" : root.groupId + ":" + root.artifactId + ":" + root.version);
        s.row("Parent POM", root == null ? "" : root.parent);
        s.row("Packaging", root == null ? "" : root.packaging);
        s.row("Source folder", r.folder);
        s.row("Analysed", java.time.LocalDate.now().toString() + " by migration-assessor (static analysis, no build)");
        s.row("Target platform", T_RUNTIME + "; Kafka -> " + T_KAFKA + "; secrets -> " + T_SECRETS);
        return s;
    }

    // =====================================================================================
    // Technologies
    // =====================================================================================
    private Sheet technologiesSheet(Pom root) {
        Sheet s = new Sheet("Technologies", List.of("Category", "Technologies", "Evidence"), new int[]{26, 45, 80}, true);

        String jv = f.property("java.version", "maven.compiler.release", "maven.compiler.target", "maven.compiler.source", "release", "jdk.version");
        if (jv.isBlank()) for (var e : execs) if (e.plugin().endsWith("maven-compiler-plugin"))
            jv = e.config().getOrDefault("release", e.config().getOrDefault("source", ""));
        r.javaVersion = jv.isBlank() ? "?" : jv;
        if (jv.isBlank()) r.ask("Which Java version does it build with?", "Not set in pom.xml; inherited from parent " + (root == null ? "" : root.parent), "App team");
        s.row("Language", jv.isBlank() ? "Java (version inherited from parent)" : "Java " + jv,
                jv.isBlank() ? "POM: parent " + (root == null ? "" : root.parent) : "POM: java version property");

        String sb = depVersion("org.springframework.boot:spring-boot-starter-parent");
        String fw;
        if (root != null && root.parent.contains("spring-boot-starter-parent")) fw = "Spring Boot " + root.parent.replaceAll(".*:", "");
        else if (any(d -> d.artifactId().contains("spring-boot"))) fw = "Spring Boot" + (root != null && !root.parent.isBlank() ? " / " + root.parent.split(":")[1] : "");
        else if (any(d -> d.groupId().startsWith("io.quarkus"))) fw = "Quarkus";
        else if (any(d -> d.groupId().startsWith("io.micronaut"))) fw = "Micronaut";
        else if (any(d -> d.groupId().startsWith("org.springframework"))) fw = "Spring Framework (no Boot)";
        else fw = "Plain Java / not identified";
        r.framework = fw;
        s.row("Framework", fw, evidence(d -> d.artifactId().contains("spring-boot") || d.groupId().startsWith("io.quarkus") || d.groupId().startsWith("io.micronaut"), root == null ? "" : "POM: " + root.parent));

        String db = detectDatabase();
        r.database = db;
        s.row("Database", db.isEmpty() ? "Not identified" : db, db.isEmpty() ? "No JDBC driver / datasource found" : evidence(this::isDbDriver, cfgEvidence("datasource.url")));
        s.row("ORM", firstLabel(Map.of("hibernate", "Hibernate", "spring-boot-starter-data-jpa", "Spring Data JPA", "mybatis", "MyBatis", "jooq", "jOOQ", "spring-jdbc", "Spring JDBC", "spring-boot-starter-jdbc", "Spring JDBC")),
                evidence(d -> d.artifactId().matches(".*(hibernate|data-jpa|mybatis|jooq|jdbc).*"), signal("JPA")));
        s.row("Caching", firstLabel(Map.of("redis", "Redis", "caffeine", "Caffeine", "ehcache", "Ehcache", "hazelcast", "Hazelcast", "spring-boot-starter-cache", "Spring Cache")),
                evidence(d -> d.artifactId().matches(".*(redis|caffeine|ehcache|hazelcast|starter-cache).*"), signal("Caching")));

        boolean asyncGen = plugins.stream().anyMatch(p -> p.toLowerCase().contains("asyncapi"));
        boolean openGen = plugins.stream().anyMatch(p -> p.toLowerCase().contains("openapi") || p.toLowerCase().contains("swagger-codegen"));
        String spec = (asyncGen || !f.asyncApiSpecs.isEmpty() ? "AsyncAPI" : "") + (openGen || !f.openApiSpecs.isEmpty() ? ((asyncGen || !f.asyncApiSpecs.isEmpty()) ? " + " : "") + "OpenAPI" : "");
        s.row("API Specification", spec.isEmpty() ? "Not identified" : spec,
                plugins.stream().filter(p -> p.toLowerCase().matches(".*(asyncapi|openapi|swagger).*")).map(p -> p.split(":")[1]).distinct().collect(joinOr("POM: ", "")));
        List<String> apiArtifacts = deps.stream().filter(d -> d.artifactId().matches("(?i)^api[a-z]?-.*|.*-api$|.*-spec$|.*-contract.*") || "yaml".equals(d.type()) || "zip".equals(d.type()))
                .map(d -> d.artifactId() + (d.version().isBlank() ? "" : ":" + d.version())).distinct().toList();
        List<String> specFiles = new ArrayList<>();
        f.openApiSpecs.forEach(p -> specFiles.add(p.getFileName().toString()));
        f.asyncApiSpecs.forEach(p -> specFiles.add(p.getFileName().toString()));
        execs.stream().map(e -> e.config().get("inputSpec")).filter(Objects::nonNull).map(x -> x.replaceAll(".*[/\\\\]", "")).forEach(specFiles::add);
        s.row("API Documentation", apiArtifacts.isEmpty() && specFiles.isEmpty() ? "Not identified" : String.join(", ", new LinkedHashSet<>(specFiles)),
                apiArtifacts.isEmpty() ? "Spec files in repo / generator inputSpec" : "POM: " + String.join(", ", apiArtifacts));
        boolean gradle = Files.exists(f.root.resolve("build.gradle")) || Files.exists(f.root.resolve("build.gradle.kts"));
        s.row("Dependency Management", gradle ? "Gradle" : "Maven", gradle ? "build.gradle present (not parsed)" : "POM: " + (root == null ? "pom.xml" : root.parent.isBlank() ? "pom.xml" : root.parent));
        boolean jakarta = f.codeSignals.containsKey("jakarta"), javax = f.codeSignals.containsKey("javax");
        s.row("Jakarta EE", jakarta && javax ? "Mixed javax.* and jakarta.* (fix before migration)" : jakarta ? "jakarta.* namespace" : javax ? "javax.* namespace (legacy)" : "Not explicitly identified",
                jakarta || javax ? "Code: " + signal("jakarta") + " " + signal("javax") : "No explicit Jakarta EE imports");
        if (javax) r.ask("Upgrade javax.* -> jakarta.* needed?", "javax imports found (" + signal("javax") + "); Spring Boot 3+ requires jakarta", "App team");
        s.row("Unit Testing", labels(Map.of("junit", "JUnit", "starter-test", "Spring Boot Test", "mockito", "Mockito", "cucumber", "Cucumber", "logcaptor", "LogCaptor",
                        "archunit", "ArchUnit", "testcontainers", "Testcontainers", "wiremock", "WireMock", "rest-assured", "REST Assured")),
                evidence(d -> d.artifactId().matches(".*(junit|test|mockito|cucumber|logcaptor|archunit|testcontainers|wiremock|rest-assured).*"), ""));
        String pit = plugins.stream().filter(p -> p.contains("pitest")).findFirst().orElse("");
        String pitCfg = execs.stream().filter(e -> e.plugin().contains("pitest")).flatMap(e -> e.config().entrySet().stream())
                .filter(e -> e.getKey().toLowerCase().contains("threshold")).map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining(" and "));
        s.row("Mutation Testing", pit.isEmpty() ? "Not identified" : "PIT Mutation Testing " + pit.replaceAll("^[^:]+:[^:]+:?", ""),
                pit.isEmpty() ? "" : "POM: pitest-maven-plugin" + (pitCfg.isEmpty() ? "" : "; " + pitCfg));
        List<Yaml.Entry> ssl = cfg(k -> k.matches(".*(ssl|key-?store|trust-?store|tls).*"));
        String sslTech = (ssl.stream().anyMatch(e -> !isKafkaKey(e.key())) ? "REST SSL" : "")
                + (ssl.stream().anyMatch(e -> isKafkaKey(e.key())) ? (ssl.stream().anyMatch(e -> !isKafkaKey(e.key())) ? " + " : "") + "Kafka keystore/truststore" : "");
        s.row("SSL/TLS Security", sslTech.isEmpty() ? "Not identified" : sslTech, ssl.isEmpty() ? "" : "YAML: " + shortKeys(ssl, 4));
        s.row("Build Tool", gradle ? "Gradle" : "Maven", "POM: " + plugins.stream().map(p -> p.split(":")[1]).distinct().limit(8).collect(Collectors.joining(", ")));
        s.row("CI/CD", f.ciFiles.isEmpty() ? "Not found in repo" : f.ciFiles.stream().anyMatch(p -> p.toString().contains("gitlab")) ? "GitLab CI" : "CI file present",
                f.ciFiles.stream().map(p -> p.getFileName().toString()).distinct().collect(Collectors.joining(", ")));
        boolean helm = f.k8sFiles.stream().anyMatch(p -> p.toString().contains("chart") || p.getFileName().toString().startsWith("values"))
                || exists("Chart.yaml");
        String deploy = (f.dockerfiles.isEmpty() ? "" : "Docker") + (f.k8sFiles.isEmpty() ? "" : (f.dockerfiles.isEmpty() ? "" : " + ") + (helm ? "Helm/Kubernetes" : "Kubernetes"));
        s.row("Deployment Framework", deploy.isEmpty() ? "Not found in repo" : deploy,
                (f.dockerfiles.isEmpty() ? "" : "Dockerfile present") + (f.k8sFiles.isEmpty() ? "" : "; " + f.k8sFiles.size() + " manifest file(s)"));
        if (f.k8sFiles.isEmpty())
            r.ask("Where are the Kubernetes/Helm manifests for this service (separate deploy/GitOps repo?)", "Needed for ports, probes, CPU/memory, replicas and secret names", "Platform team");
        String from = f.dockerLines.stream().filter(l -> l.toUpperCase().startsWith("FROM")).map(l -> l.substring(4).strip()).collect(Collectors.joining(" -> "));
        s.row("Base Image", from.isEmpty() ? "Not found" : from, from.isEmpty() ? "" : "Dockerfile FROM");
        return s;
    }

    // =====================================================================================
    // Details
    // =====================================================================================
    private Sheet detailsSheet() {
        Sheet s = new Sheet("Details", List.of("Category", "Details", "Evidence"), new int[]{34, 45, 80}, true);

        List<String> sec = new ArrayList<>(), secEv = new ArrayList<>();
        cfg(k -> k.endsWith("authorization-grant-type")).forEach(e -> { sec.add("OAuth2 " + pretty(e.value())); secEv.add("YAML: " + lastSeg(e.key()) + "=" + e.value()); });
        if (!cfg(k -> k.contains("resourceserver")).isEmpty()) { sec.add("OAuth2 Resource Server (JWT)"); secEv.add("YAML: spring.security.oauth2.resourceserver"); }
        List<Yaml.Entry> apiKeys = cfg(k -> k.toLowerCase().matches(".*(x-api-key|api-?key|apikey).*"));
        if (!apiKeys.isEmpty()) { sec.add("REST API Key"); secEv.add("YAML: " + shortKeys(apiKeys, 2)); }
        if (sec.isEmpty() && any(d -> d.artifactId().contains("security"))) { sec.add("Spring Security"); secEv.add(evidence(d -> d.artifactId().contains("security"), "")); }
        s.row("Security", sec.isEmpty() ? "Not identified" : String.join(" + ", new LinkedHashSet<>(sec)), String.join("; ", secEv));

        s.row("Session", f.codeSignals.containsKey("Session") || any(d -> d.artifactId().contains("spring-session")) ? "HTTP session used (state must be externalised for AKS replicas)" : "Not identified",
                f.codeSignals.containsKey("Session") ? "Code: " + signal("Session") : "No Spring Session dependency");
        s.row("Batch Job", f.codeSignals.containsKey("BatchJob") || any(d -> d.artifactId().contains("batch")) ? "Spring Batch" : "Not identified",
                f.codeSignals.containsKey("BatchJob") ? "Code: " + signal("BatchJob") : "No Spring Batch dependency");
        boolean sched = f.codeSignals.containsKey("Scheduled");
        s.row("Scheduled Task", sched ? "@Scheduled / scheduler (" + f.codeSignalCounts.get("Scheduled") + " occurrence(s))" : "Not identified",
                sched ? "Code: " + signal("Scheduled") : "No scheduler configuration");
        if (sched) r.ask("Must scheduled jobs run on only one pod?", "With >1 AKS replica every pod runs the job (use ShedLock or a Kubernetes CronJob)", "App team");
        List<Yaml.Entry> pool = cfg(k -> k.matches(".*(datasource|hikari).*"));
        s.row("Database Connection Pool", pool.isEmpty() ? "Not identified" : pool.stream().anyMatch(e -> e.key().contains("hikari")) ? "HikariCP" : "Spring DataSource (HikariCP default)",
                pool.isEmpty() ? "No datasource or connection-pool configuration" : "YAML: " + shortKeys(pool, 3));
        List<Yaml.Entry> masking = cfg(k -> k.contains("mask"));
        List<Yaml.Entry> logging = cfg(k -> k.startsWith("logging."));
        boolean logback = exists("logback-spring.xml") || exists("logback.xml");
        s.row("Logging", (masking.isEmpty() ? "" : "Sensitive-data masking; ") + (logback ? "Logback config file" : logging.isEmpty() ? "Spring Boot default logging" : "Spring logging properties"),
                (masking.isEmpty() ? "" : "YAML: " + shortKeys(masking, 3) + "; ") + (logback ? "logback(-spring).xml" : shortKeys(logging, 3)));
        List<Yaml.Entry> certs = cfg(k -> k.matches(".*(key-?store|trust-?store|certificate|cert-?path).*") && !isSecretKey(k));
        s.row("Certificate / Public Key", certs.isEmpty() ? "Not identified" : "SSL keystore/truststore",
                certs.isEmpty() ? "" : "YAML: " + certs.stream().map(e -> placeholderNames(e.value()).isEmpty() ? lastSeg(e.key()) : String.join(", ", placeholderNames(e.value()))).distinct().limit(5).collect(Collectors.joining(" and ")));

        List<Yaml.Entry> secrets = cfg(this::isSecretKey);
        List<String> secretVars = secrets.stream().flatMap(e -> placeholderNames(e.value()).stream()).distinct().toList();
        List<Yaml.Entry> hardSecrets = secrets.stream().filter(e -> placeholderNames(e.value()).isEmpty() && !e.value().isBlank()).toList();
        s.row("Credential Management", secrets.isEmpty() ? "Not identified" : hardSecrets.isEmpty() ? "Environment Variables" : "Environment Variables + HARD-CODED secrets (risk)",
                (secretVars.isEmpty() ? "" : "YAML: " + String.join(", ", secretVars)) + (hardSecrets.isEmpty() ? "" : "; hard-coded: " + shortKeys(hardSecrets, 5) + " (values hidden)"));
        if (!hardSecrets.isEmpty()) r.ask("Hard-coded secrets found in config (" + shortKeys(hardSecrets, 5) + "). Rotate and move to Key Vault?", "Secrets in Git are a security finding and block go-live", "Security");

        s.row("Messaging", r.messaging.isEmpty() ? "Not identified" : r.messaging,
                evidence(d -> d.artifactId().matches(".*(kafka|axual|event|jms|amqp|rabbit|activemq|artemis|mq).*"), "") + (f.asyncApiSpecs.isEmpty() && plugins.stream().noneMatch(p -> p.contains("asyncapi")) ? "" : "; AsyncAPI generator/spec"));
        List<Link> rest = r.downstream.stream().filter(l -> l.application.startsWith("Internal")).toList();
        s.row("Integration Services", rest.isEmpty() ? "Not identified" : rest.stream().map(l -> l.name).collect(Collectors.joining(" + ")),
                rest.isEmpty() ? "" : "YAML: " + rest.stream().map(l -> l.prefix).collect(Collectors.joining(", ")) + openApiClientEvidence());
        boolean actuator = any(d -> d.artifactId().contains("actuator"));
        String registry = deps.stream().filter(d -> d.artifactId().startsWith("micrometer-registry")).map(Pom.Dep::artifactId).collect(Collectors.joining(", "));
        s.row("Monitoring", actuator ? "Spring Boot Actuator" + (registry.isEmpty() ? "" : " / Micrometer (" + registry + ")") : "Not identified",
                actuator ? "POM: spring-boot-starter-actuator" + (registry.isEmpty() ? "" : ", " + registry) : "No actuator dependency");
        List<Yaml.Entry> trace = cfg(k -> k.toLowerCase().contains("trac"));
        boolean traceDisabled = trace.stream().anyMatch(e -> e.value().equalsIgnoreCase("false") || e.value().equals("0") || e.value().equals("0.0"));
        boolean traceLib = any(d -> d.artifactId().matches(".*(opentelemetry|tracing|sleuth|brave|zipkin).*")) || f.codeSignals.containsKey("Tracing");
        s.row("Tracing", traceLib ? "Distributed tracing library present" + (traceDisabled ? " (disabled in config)" : "") : traceDisabled ? "REST tracing disabled" : "Not identified",
                trace.isEmpty() ? evidence(d -> d.artifactId().matches(".*(opentelemetry|tracing|sleuth).*"), "") : "YAML: " + trace.stream().map(e -> lastSeg(e.key()) + "=" + e.value()).limit(3).collect(Collectors.joining(", ")));
        List<Yaml.Entry> gw = cfg(k -> k.toLowerCase().contains("gateway"));
        s.row("Gateway", gw.isEmpty() ? "Not identified" : "External API Gateway", gw.isEmpty() ? "" : "YAML: " + shortKeys(gw, 3));
        List<Yaml.Entry> hard = cfg(k -> k.toLowerCase().matches(".*(timeout|retry|retries|max-?attempts|pool-?size|ttl|interval|delay)$"))
                .stream().filter(e -> placeholderNames(e.value()).isEmpty()).toList();
        List<Yaml.Entry> hardEndpoints = cfg(k -> ENDPOINT_KEY.matcher(lastSeg(k).toLowerCase()).find()).stream()
                .filter(e -> placeholderNames(e.value()).isEmpty() && e.value().matches("(?i).*(https?://|\\.[a-z]{2,}|\\d+\\.\\d+\\.\\d+).*")).toList();
        String hardTxt = (hard.isEmpty() ? "" : hard.stream().map(e -> lastSeg(e.key()) + "=" + e.value()).distinct().limit(4).collect(Collectors.joining(", ")))
                + (hardEndpoints.isEmpty() ? "" : (hard.isEmpty() ? "" : "; ") + "endpoints: " + hardEndpoints.stream().map(e -> lastSeg(e.key()) + "=" + e.value()).limit(3).collect(Collectors.joining(", ")))
                + (f.hardcodedUrls.isEmpty() ? "" : "; URLs in code: " + String.join(", ", f.hardcodedUrls.stream().limit(3).toList()));
        s.row("Configurations - Hard Coded", hardTxt.isEmpty() ? "Not identified" : hardTxt,
                hard.isEmpty() && hardEndpoints.isEmpty() ? (f.hardcodedUrls.isEmpty() ? "" : "Java source") : "YAML: " + shortKeys(concat(hard, hardEndpoints), 4));
        if (!hardEndpoints.isEmpty() || !f.hardcodedUrls.isEmpty())
            r.ask("Hard-coded endpoints found. Externalise them before moving to AKS?", "Each environment on Azure needs its own value", "App team");
        Set<String> envVars = new LinkedHashSet<>();
        f.appConfig.values().forEach(e -> envVars.addAll(placeholderNames(e.value())));
        envVars.removeIf(v -> !v.equals(v.toUpperCase()));
        s.row("Configurations - Environment Variables", envVars.isEmpty() ? "Not identified" : envVars.size() + " variable(s)",
                envVars.isEmpty() ? "" : "YAML: " + String.join(", ", envVars));
        return s;
    }

    // =====================================================================================
    // Downstream / topics
    // =====================================================================================
    private void findDownstream() {
        Map<String, Link> byName = new LinkedHashMap<>();
        for (Yaml.Entry e : f.appConfig.values()) {
            String key = e.key();
            String lk = key.toLowerCase(Locale.ROOT);
            if (lk.startsWith("management.") || lk.startsWith("server.") || lk.startsWith("logging.") || lk.startsWith("springdoc")
                    || lk.startsWith("info.") || lk.startsWith("spring.mvc") || lk.contains("mask")) continue;
            String last = lastSeg(lk);
            if (!ENDPOINT_KEY.matcher(last).find() && !lk.contains("bootstrap-servers") && !lk.contains("jdbc-url")) continue;
            if (lk.contains("issuer-uri") || lk.contains("jwk-set-uri") || last.equals("redirect-uri")) {
                if (lk.contains("resourceserver")) addLink(byName, "Identity provider (JWT validation)", "OAuth", e, prefixOf(key));
                continue;
            }
            String name, app;
            if (lk.contains("datasource") || e.value().startsWith("jdbc:")) { name = "Database"; app = "Database"; }
            else if (lk.contains("token-uri") || lk.contains("oauth")) { name = "OAuth token endpoint (" + segmentBefore(key) + ")"; app = "OAuth"; }
            else if (isKafkaKey(lk)) { name = lk.contains("axual") ? "Axual Kafka" : "Kafka"; app = name; }
            else if (lk.contains("redis")) { name = "Redis"; app = "Cache"; }
            else if (lk.contains("gateway")) { name = "API Gateway"; app = "API Gateway"; }
            else { name = serviceNameFrom(key); app = "Internal service"; }
            addLink(byName, name, app, e, app.equals("Internal service") ? prefixOf(key) : groupPrefix(key, app));
        }
        // OpenAPI generator executions with library=client / resttemplate / webclient / feign also point at downstream services
        for (Pom.PluginExec ex : execs) {
            String lib = libraryOf(ex);
            String spec = ex.config().getOrDefault("inputSpec", "");
            if (spec.isBlank() || !(lib.matches("(?i).*(client|resttemplate|webclient|feign|restclient|okhttp|native).*")
                    || ex.config().getOrDefault("generatorName", "").equals("java"))) continue;
            String specName = spec.replaceAll(".*[/\\\\]", "").replaceAll("\\.(ya?ml|json)$", "");
            String norm = normalize(specName.isBlank() ? ex.executionId() : specName);
            Link match = byName.values().stream().filter(l -> normalize(l.name).equals(norm) || norm.contains(normalize(l.name)) || normalize(l.name).contains(norm)).findFirst().orElse(null);
            if (match == null && norm.length() > 2) {
                match = new Link(specName.isBlank() ? ex.executionId() : specName, "Internal service");
                byName.put(match.name, match);
                r.ask("Where is the endpoint of '" + match.name + "' configured?", "An OpenAPI client is generated for it but no matching base URL key was found", "App team");
            }
            if (match != null) match.evidence.add("POM: OpenAPI client generation (" + ex.executionId() + ", library=" + lib + ")");
        }
        // Auth per link: API key / OAuth headers found next to the link's own keys
        boolean oauthClient = !cfg(k -> k.contains("oauth2.client")).isEmpty();
        for (Link l : byName.values()) {
            List<Yaml.Entry> own = l.prefix.isEmpty() ? List.of() : cfg(k -> k.startsWith(l.prefix + "."));
            if (own.stream().anyMatch(x -> x.key().toLowerCase().matches(".*(api-?key|apikey).*"))) l.auth = "API key header";
            else if (l.application.contains("Kafka")) l.auth = own.stream().anyMatch(x -> x.key().toLowerCase().contains("keystore")) ? "mTLS (client keystore)" : "To confirm";
            else if (l.application.equals("OAuth")) l.auth = "Client credentials (client-id/secret)";
            else if (l.application.startsWith("Internal") && oauthClient) l.auth = "OAuth2 bearer token (verify)";
            if (l.application.contains("Kafka")) l.protocol = !cfg(k -> isKafkaKey(k) && k.matches(".*(ssl|keystore|truststore|sasl|security.protocol).*")).isEmpty() ? "Kafka (TLS)" : "Kafka (no TLS config found)";
            else if (l.application.equals("Database")) l.protocol = "JDBC";
            else if (l.endpoint.startsWith("http://")) l.protocol = "HTTP (not TLS!)";
            else l.protocol = "HTTPS";
            if (l.endpoint.contains("${")) {
                l.environment = "Per env: " + String.join(", ", placeholderNames(l.endpoint));
                r.ask("What are the values of " + String.join(", ", placeholderNames(l.endpoint)) + " per environment, and will " + l.name + " be reachable from AKS?",
                        "Needed for Physical Environment/Port/End Point and the network design (Private Endpoint / VPN / ExpressRoute)", "Platform team");
            } else if (!l.endpoint.isBlank()) {
                Matcher m = Pattern.compile("^(\\w+)://([^/:]+)(?::(\\d+))?").matcher(l.endpoint);
                if (m.find()) { l.environment = m.group(2); l.port = m.group(3) != null ? m.group(3) : m.group(1).equals("https") ? "443" : m.group(1).equals("http") ? "80" : ""; }
            }
        }
        r.downstream.addAll(byName.values());
        Set<String> msg = new LinkedHashSet<>();
        if (any(d -> d.artifactId().contains("axual")) || !cfg(k -> k.contains("axual")).isEmpty()) msg.add("Axual / Apache Kafka");
        else if (any(d -> d.artifactId().contains("kafka")) || !cfg(Analyzer::isKafkaKey).isEmpty()) msg.add("Apache Kafka");
        if (any(d -> d.artifactId().matches(".*(activemq|artemis).*"))) msg.add("ActiveMQ");
        if (any(d -> d.artifactId().contains("rabbit") || d.artifactId().contains("amqp"))) msg.add("RabbitMQ/AMQP");
        if (any(d -> d.groupId().startsWith("com.ibm.mq"))) msg.add("IBM MQ");
        if (f.codeSignals.containsKey("JMS") && msg.stream().noneMatch(x -> x.contains("MQ"))) msg.add("JMS");
        boolean consumer = f.codeSignals.containsKey("KafkaListener") || execs.stream().anyMatch(e -> libraryOf(e).equalsIgnoreCase("consumer"));
        boolean producer = f.codeSignals.containsKey("KafkaProducer") || execs.stream().anyMatch(e -> libraryOf(e).equalsIgnoreCase("producer"));
        r.messaging = String.join(" + ", msg) + (msg.isEmpty() ? "" : consumer && producer ? " Consumer + Producer" : consumer ? " Consumer" : producer ? " Producer" : "");
    }

    private void findTopics() {
        boolean consumer = f.codeSignals.containsKey("KafkaListener") || execs.stream().anyMatch(e -> libraryOf(e).equalsIgnoreCase("consumer"));
        boolean producer = f.codeSignals.containsKey("KafkaProducer") || execs.stream().anyMatch(e -> libraryOf(e).equalsIgnoreCase("producer"));
        Set<String> topics = new LinkedHashSet<>(f.asyncChannels);
        cfg(k -> k.toLowerCase().matches(".*topic(s|-name|name)?$")).forEach(e -> topics.add(e.value()));
        for (String t : topics) {
            if (t.isBlank()) continue;
            if (consumer || !producer) r.topicsConsumed.add(t);
            if (producer) r.topicsProduced.add(t);
        }
        if (!r.messaging.isEmpty() && topics.isEmpty())
            r.ask("Which Kafka topic(s) does this service " + (producer ? "produce to" : "consume from") + ", and which service is on the other side?",
                    "Topic names are not in the repo (probably inside a shared starter/AsyncAPI artifact); each topic becomes an event hub", "App team");
    }

    private void addLink(Map<String, Link> byName, String name, String app, Yaml.Entry e, String prefix) {
        Link l = byName.computeIfAbsent(name, n -> new Link(n, app));
        if (l.prefix.isEmpty()) l.prefix = prefix;
        if (l.endpoint.isEmpty() || lastSeg(e.key()).matches("(?i).*(host|url|endpoint|bootstrap-servers)")) l.endpoint = e.value();
        l.evidence.add("YAML: " + e.key() + " (" + e.where() + ")");
    }

    // =====================================================================================
    // Remediation
    // =====================================================================================
    private Sheet remediationSheet() {
        Sheet s = new Sheet("Remediation", List.of("S.No", "Microservice Name", "Dependency", "Application", "Config Key (application.yaml)", "Current Value / Source", "Azure Target", "Action"),
                new int[]{6, 26, 26, 16, 48, 34, 42, 60}, false);
        Map<String, List<String[]>> grouped = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        for (Yaml.Entry e : f.appConfig.values()) {
            String key = e.key(), lk = key.toLowerCase(Locale.ROOT);
            if (lk.contains("mask") || lk.startsWith("springdoc") || lk.startsWith("info.")) continue;
            Link link = r.downstream.stream().filter(l -> !l.prefix.isEmpty() && (key.startsWith(l.prefix + ".") || stripProfile(key).startsWith(l.prefix + ".")))
                    .max(Comparator.comparingInt(l -> l.prefix.length())).orElse(null);
            boolean relevant = link != null || !placeholderNames(e.value()).isEmpty() || isSecretKey(key) || isKafkaKey(lk)
                    || lk.matches(".*(ssl|key-?store|trust-?store|timeout|trac|oauth2|datasource|redis|gateway).*");
            if (!relevant || !seen.add(key)) continue;
            String dep = link != null ? link.name : isKafkaKey(lk) ? "Kafka" : lk.contains("oauth2") ? "OAuth" : "Application config";
            String app = link != null ? link.application : isKafkaKey(lk) ? "Kafka" : lk.contains("oauth2") ? "OAuth" : "Application";
            String[] target = azureTarget(key, e.value(), app);
            grouped.computeIfAbsent(dep + "|" + app, x -> new ArrayList<>()).add(new String[]{key, sourceOf(key, e.value()), target[0], target[1]});
        }
        int n = 1;
        for (var g : grouped.entrySet()) {
            String[] da = g.getKey().split("\\|", 2);
            for (String[] row : g.getValue()) s.row(String.valueOf(n++), r.service, da[0], da[1], row[0], row[1], row[2], row[3]);
        }
        if (grouped.containsKey("Axual Kafka|Axual Kafka") || r.messaging.contains("Axual"))
            s.row(String.valueOf(n++), r.service, "Axual Kafka", "Axual Kafka", "(code / pom) " + evidence(d -> d.artifactId().matches(".*(axual|event).*"), "event starter"),
                    "Axual client library", T_KAFKA, "Replace the Axual client/starter with Spring Kafka (SASL_SSL + OAUTHBEARER via Workload Identity). Best done once in the shared starter for all services.");
        return s;
    }

    /** Returns {Azure target, action} for one config key. Rules are ordered: first match wins. */
    private String[] azureTarget(String key, String value, String app) {
        String lk = key.toLowerCase(Locale.ROOT), last = lastSeg(lk);
        if (isKafkaKey(lk) || app.contains("Kafka")) {
            if (last.matches("(tenant|environment|instance|application-id|application-version|enabled|schema-registry.*)") || lk.contains("axual.") && last.equals("enabled"))
                return new String[]{"Not used by Event Hubs", "Remove (Axual-specific). Event Hubs needs: bootstrap servers, event hub (topic) name, consumer group."};
            if (last.matches(".*(key-?store|trust-?store|key-password).*"))
                return new String[]{"Not needed for Event Hubs", "Remove client keystore/truststore. Event Hubs uses public TLS; authenticate with Microsoft Entra ID (sasl.mechanism=OAUTHBEARER) via Workload Identity."};
            if (last.matches(".*(endpoint|bootstrap-servers|url|host|servers)"))
                return new String[]{T_KAFKA, "Set to <namespace>.servicebus.windows.net:9093 per environment (ConfigMap); security.protocol=SASL_SSL."};
            if (last.contains("topic"))
                return new String[]{"Event hub (= Kafka topic) in the namespace", "Create an event hub with the same name; agree partitions and retention."};
            if (last.contains("group"))
                return new String[]{"Event Hubs consumer group", "Create the consumer group on the event hub."};
            return new String[]{T_CONFIG, "Review: Kafka client property; keep if supported by Event Hubs Kafka endpoint."};
        }
        if (isSecretKey(key)) {
            String var = placeholderNames(value).stream().findFirst().orElse(null);
            return new String[]{T_SECRETS, var != null ? "Create a Key Vault secret per environment and expose it to the pod as env var " + var + "."
                    : "HARD-CODED secret: rotate it, store in Key Vault, replace with ${ENV_VAR}."};
        }
        if (lk.matches(".*(token-uri|issuer-uri|jwk-set-uri|oauth2).*"))
            return new String[]{T_CONFIG, "Keep value per environment. Confirm the identity provider is reachable from AKS (or decide to move to Microsoft Entra ID)."};
        if (last.matches(".*(key-?store|trust-?store|cert).*"))
            return new String[]{"Certificate in Azure Key Vault (mounted via Secrets Store CSI)", "Keep only if the downstream still uses a private CA; mount as file and point this key at the mounted path."};
        if (ENDPOINT_KEY.matcher(last).find())
            return new String[]{T_CONFIG, placeholderNames(value).isEmpty() && !value.isBlank() && !value.startsWith("/")
                    ? "Hard-coded endpoint: externalise to ${ENV_VAR}; point to an Azure-reachable address."
                    : "Set per environment; confirm network path from AKS (Private Endpoint / VPN / ExpressRoute)."};
        if (last.contains("timeout") && placeholderNames(value).isEmpty())
            return new String[]{T_CONFIG, "Hard-coded timeout: externalise if it must differ per environment (Azure adds network latency)."};
        if (lk.contains("trac"))
            return new String[]{T_OBS, "Enable tracing via OpenTelemetry Java agent -> Application Insights."};
        if (lk.contains("datasource"))
            return new String[]{"Azure Database (" + (r.database.isEmpty() ? "per engine" : r.database) + ")", "Point to the Azure database; prefer Entra ID auth over passwords."};
        if (lk.contains("redis")) return new String[]{"Azure Managed Redis", "Point to Azure Managed Redis; use Entra ID auth if supported."};
        return new String[]{T_CONFIG, "Provide value per environment."};
    }

    private String sourceOf(String key, String value) {
        List<String> vars = placeholderNames(value);
        String profile = key.startsWith("[") ? " in profile " + key.substring(1, key.indexOf(']')) : "";
        if (!vars.isEmpty()) {
            Matcher m = PLACEHOLDER.matcher(value);
            boolean def = m.find() && m.group(2) != null && !m.group(2).isEmpty();
            return "Env var " + String.join(", ", vars) + (def ? (isSecretKey(key) ? " (has default - check!)" : " (default: " + trim(m.group(2), 40) + ")") : "") + profile;
        }
        if (value.isBlank()) return "Empty" + profile;
        if (isSecretKey(key)) return "Hard-coded (value hidden)" + profile;
        return "Hard-coded: " + trim(value, 60) + profile;
    }

    // =====================================================================================
    // Runtime & AKS
    // =====================================================================================
    private Sheet runtimeSheet() {
        Sheet s = new Sheet("Runtime & AKS", List.of("Item", "Current", "Evidence", "AKS Target / Action"), new int[]{28, 42, 55, 60}, true);
        List<Yaml.Entry> ports = k8s(k -> k.endsWith("containerPort") || k.endsWith("targetPort") || k.matches(".*service\\.port$"));
        String serverPort = cfgValue("server.port");
        String expose = f.dockerLines.stream().filter(l -> l.toUpperCase().startsWith("EXPOSE")).map(l -> l.substring(6).strip()).collect(Collectors.joining(", "));
        String port = !ports.isEmpty() ? ports.stream().map(Yaml.Entry::value).distinct().collect(Collectors.joining(", ")) : !serverPort.isEmpty() ? serverPort : !expose.isEmpty() ? expose : "";
        s.row("Container port", port.isEmpty() ? "8080 (Spring Boot default, assumed)" : port,
                !ports.isEmpty() ? k8sEv(ports) : !serverPort.isEmpty() ? "YAML: server.port" : !expose.isEmpty() ? "Dockerfile EXPOSE" : "Not set",
                "Same port in AKS Deployment/Service.");
        List<Yaml.Entry> probes = k8s(k -> k.matches(".*(liveness|readiness|startup)Probe.*\\.path$"));
        boolean actuator = any(d -> d.artifactId().contains("actuator"));
        s.row("Health probes", probes.isEmpty() ? "None found in manifests" : probes.stream().map(e -> e.key().replaceAll(".*\\.(\\w+Probe).*", "$1") + "=" + e.value()).distinct().collect(Collectors.joining(", ")),
                probes.isEmpty() ? (actuator ? "Actuator present" : "No actuator") : k8sEv(probes),
                actuator ? "Use /actuator/health/liveness and /actuator/health/readiness (management.endpoint.health.probes.enabled=true)." : "Add spring-boot-starter-actuator for liveness/readiness probes.");
        List<Yaml.Entry> res = k8s(k -> k.matches(".*resources\\.(requests|limits)\\.(cpu|memory)$"));
        s.row("CPU / memory", res.isEmpty() ? "Not found" : res.stream().map(e -> e.key().replaceAll(".*resources\\.", "") + "=" + e.value()).distinct().collect(Collectors.joining(", ")),
                res.isEmpty() ? "" : k8sEv(res), "Reuse as starting point for AKS requests/limits; size the node pool from the totals across services.");
        if (res.isEmpty() && !f.k8sFiles.isEmpty()) r.ask("What CPU/memory does this service use today?", "No resources block in manifests; needed for AKS node sizing and cost", "Platform team");
        List<Yaml.Entry> rep = k8s(k -> k.endsWith(".replicas") || k.endsWith("replicaCount") || k.matches(".*(minReplicas|maxReplicas)$"));
        boolean hpa = f.k8s.values().stream().anyMatch(e -> e.key().endsWith("kind") && e.value().equals("HorizontalPodAutoscaler"));
        s.row("Replicas / autoscaling", rep.isEmpty() ? "Not found" : rep.stream().map(e -> lastSeg(e.key()) + "=" + e.value()).distinct().collect(Collectors.joining(", ")) + (hpa ? " (HPA)" : ""),
                rep.isEmpty() ? "" : k8sEv(rep), "Keep replicas; HPA works the same on AKS. Spread across availability zones for production.");
        String jvm = f.dockerLines.stream().filter(l -> l.matches("(?i).*(JAVA_OPTS|JAVA_TOOL_OPTIONS|-Xmx|-XX:).*")).collect(Collectors.joining(" | "));
        List<Yaml.Entry> jvmEnv = k8s(k -> k.endsWith(".value")).stream().filter(e -> e.value().matches(".*(-Xmx|-XX:|MaxRAMPercentage).*")).toList();
        s.row("JVM options", jvm.isEmpty() && jvmEnv.isEmpty() ? "Not found" : trim(jvm + (jvmEnv.isEmpty() ? "" : " " + jvmEnv.get(0).value()), 150),
                jvm.isEmpty() ? (jvmEnv.isEmpty() ? "" : k8sEv(jvmEnv)) : "Dockerfile", "Use -XX:MaxRAMPercentage=75 so the heap follows the AKS memory limit; add the OpenTelemetry Java agent for App Insights.");
        String user = f.dockerLines.stream().filter(l -> l.toUpperCase().startsWith("USER")).findFirst().orElse("");
        s.row("Runs as non-root", user.isEmpty() ? "No USER in Dockerfile (root)" : user, f.dockerfiles.isEmpty() ? "No Dockerfile" : "Dockerfile",
                user.isEmpty() ? "Add a non-root USER (AKS / Azure Policy baseline expects it)." : "OK");
        List<Yaml.Entry> vols = k8s(k -> k.matches(".*(persistentVolumeClaim|hostPath|nfs|claimName|storageClassName).*"));
        boolean fs = f.codeSignals.containsKey("FileSystem");
        s.row("Persistent storage / file system", vols.isEmpty() && !fs ? "None found" : (vols.isEmpty() ? "" : "Volumes: " + vols.stream().map(e -> lastSeg(e.key()) + "=" + e.value()).distinct().limit(3).collect(Collectors.joining(", ")) + "; ") + (fs ? "File I/O in code" : ""),
                (vols.isEmpty() ? "" : k8sEv(vols) + " ") + (fs ? "Code: " + signal("FileSystem") : ""),
                vols.isEmpty() && !fs ? "Stateless - no change." : "Use Azure Files (shared) or Azure Disk (single pod) storage class; or move files to Blob Storage.");
        boolean session = f.codeSignals.containsKey("Session"), staticState = f.codeSignals.containsKey("ThreadLocalState");
        s.row("Stateless?", session || staticState || fs ? "Possibly stateful" : "Yes (no session, file or in-memory state found)",
                (session ? "Session: " + signal("Session") + " " : "") + (staticState ? "Static collections: " + signal("ThreadLocalState") : ""),
                session || staticState ? "Externalise state (Azure Managed Redis) before running >1 replica." : "No change.");
        List<Yaml.Entry> ingress = f.k8s.values().stream().filter(e -> e.key().endsWith("kind") && e.value().matches("Ingress|Route|Service|Gateway|HTTPRoute")).toList();
        List<Yaml.Entry> hosts = k8s(k -> k.matches(".*(rules|tls)\\.\\[\\d+]\\.host(s)?.*|.*ingress.*host.*"));
        s.row("Exposure (Service / Ingress)", ingress.isEmpty() ? "Not found" : ingress.stream().map(Yaml.Entry::value).distinct().collect(Collectors.joining(", ")) + (hosts.isEmpty() ? "" : " hosts: " + hosts.stream().map(Yaml.Entry::value).distinct().limit(3).collect(Collectors.joining(", "))),
                ingress.isEmpty() ? "" : k8sEv(ingress),
                ingress.stream().anyMatch(e -> e.value().equals("Route")) ? "OpenShift Route -> AKS Ingress (application routing add-on) or Gateway API." : "Recreate Service/Ingress on AKS; internal-only services use ClusterIP.");
        List<Yaml.Entry> secretRefs = k8s(k -> k.matches(".*secretKeyRef\\.name$|.*secretRef\\.name$|.*secretName$"));
        List<Yaml.Entry> cmRefs = k8s(k -> k.matches(".*configMapKeyRef\\.name$|.*configMapRef\\.name$|.*configMap\\.name$"));
        s.row("Kubernetes Secrets used", secretRefs.isEmpty() ? "Not found" : secretRefs.stream().map(Yaml.Entry::value).distinct().collect(Collectors.joining(", ")),
                secretRefs.isEmpty() ? "" : k8sEv(secretRefs), "Move each secret into Key Vault; sync with Secrets Store CSI driver (SecretProviderClass) + Workload Identity.");
        s.row("ConfigMaps used", cmRefs.isEmpty() ? "Not found" : cmRefs.stream().map(Yaml.Entry::value).distinct().collect(Collectors.joining(", ")),
                cmRefs.isEmpty() ? "" : k8sEv(cmRefs), "Recreate per environment in AKS (GitOps/Helm values).");
        List<Yaml.Entry> img = k8s(k -> k.endsWith(".image") || k.endsWith("image.repository") || k.endsWith("image.registry"));
        s.row("Container image / registry", img.isEmpty() ? "Not found" : img.stream().map(Yaml.Entry::value).distinct().limit(2).collect(Collectors.joining(", ")),
                img.isEmpty() ? "" : k8sEv(img), "Push to " + T_REGISTRY + "; attach ACR to AKS (no image pull secrets needed).");
        return s;
    }

    // =====================================================================================
    // Azure mapping
    // =====================================================================================
    private Sheet azureMappingSheet() {
        Sheet s = new Sheet("Azure Mapping", List.of("Current Component", "Azure Service", "Change Needed", "Effort"), new int[]{34, 48, 75, 10}, true);
        s.row("Kubernetes (current runtime)", T_RUNTIME, "Re-deploy existing image with AKS manifests; adapt ingress, storage classes, probes and secrets as per 'Runtime & AKS'.", "Low");
        s.row("Container image", T_REGISTRY, "GitLab CI pushes image to ACR; AKS pulls via attached ACR.", "Low");
        if (r.messaging.contains("Axual"))
            s.row("Axual Kafka", T_KAFKA, "Replace Axual client/starter with Spring Kafka on Event Hubs (SASL_SSL, OAUTHBEARER). Recreate topics as event hubs and consumer groups.", "High");
        else if (r.messaging.contains("Kafka"))
            s.row("Apache Kafka", T_KAFKA, "Change bootstrap servers + SASL_SSL settings; recreate topics as event hubs.", "Medium");
        if (r.messaging.matches(".*(ActiveMQ|RabbitMQ|IBM MQ|JMS).*"))
            s.row(r.messaging, "Azure Service Bus", "Replace JMS/AMQP broker with Service Bus (JMS 2.0 on Premium tier).", "High");
        s.row("Secrets (env vars)", T_SECRETS, "One Key Vault secret per sensitive env var per environment.", "Low");
        s.row("Non-secret configuration", T_CONFIG, "Values per environment from 'Remediation' tab.", "Low");
        r.downstream.stream().filter(l -> l.application.equals("OAuth")).findFirst().ifPresent(l ->
                s.row("OAuth2 provider (" + l.name + ")", "Existing IdP (reachable from AKS) or Microsoft Entra ID", "Decision needed: keep current IdP over private network, or move client registration to Entra ID.", "Medium"));
        for (Link l : r.downstream) if (l.application.startsWith("Internal"))
            s.row("Downstream: " + l.name, "Same service (on AKS or on-prem)", "Endpoint per environment; network path if it stays on-prem (VPN/ExpressRoute).", "Low");
        r.downstream.stream().filter(l -> l.application.equals("API Gateway")).findFirst().ifPresent(l ->
                s.row("External API Gateway", "Existing gateway or Azure API Management", "Confirm the gateway can reach AKS (private ingress) and update routes.", "Medium"));
        if (!r.database.isEmpty()) s.row("Database: " + r.database, dbTarget(r.database), "Data migration (Azure Database Migration Service), connection string, Entra ID auth.", "High");
        if (any(d -> d.artifactId().contains("redis"))) s.row("Redis", "Azure Managed Redis", "Change host/port/auth.", "Low");
        boolean actuator = any(d -> d.artifactId().contains("actuator"));
        s.row("Monitoring / tracing / logs", T_OBS, (actuator ? "Actuator stays. " : "") + "Attach OpenTelemetry Java agent; logs go to Log Analytics via Container Insights.", "Low");
        if (f.codeSignals.containsKey("Scheduled")) s.row("Scheduled tasks", "Same app on AKS (ShedLock) or Kubernetes CronJob", "Ensure only one pod runs each job.", "Medium");
        if (f.codeSignals.containsKey("FileSystem")) s.row("Local file system", "Azure Files / Azure Blob Storage", "Replace local paths with mounted volume or Blob SDK.", "Medium");
        s.row("CI/CD (GitLab)", "GitLab CI -> ACR -> AKS", "Add image push to ACR and deploy step (Helm/kubectl or GitOps with Flux).", "Low");
        return s;
    }

    private static String dbTarget(String db) {
        String d = db.toLowerCase();
        if (d.contains("postgres")) return "Azure Database for PostgreSQL - Flexible Server";
        if (d.contains("mysql") || d.contains("maria")) return "Azure Database for MySQL - Flexible Server";
        if (d.contains("sql server")) return "Azure SQL Database / SQL Managed Instance";
        if (d.contains("oracle")) return "Oracle Database@Azure (or keep on-prem via ExpressRoute)";
        if (d.contains("mongo")) return "Azure Cosmos DB for MongoDB";
        if (d.contains("db2")) return "Keep on-prem via ExpressRoute (decision)";
        return "Decision needed";
    }

    private void computeEffort() {
        int score = 0;
        if (r.messaging.contains("Axual")) score += 3; else if (r.messaging.contains("Kafka")) score += 2;
        if (r.messaging.matches(".*(ActiveMQ|RabbitMQ|IBM MQ|JMS).*")) score += 3;
        if (!r.database.isEmpty() && !r.database.contains("H2")) score += 3;
        if (f.codeSignals.containsKey("FileSystem")) score += 2;
        if (f.codeSignals.containsKey("JNDI")) score += 3;
        if (f.codeSignals.containsKey("javax")) score += 2;
        if (f.codeSignals.containsKey("Session")) score += 2;
        if (f.codeSignals.containsKey("Scheduled")) score += 1;
        if (!f.hardcodedUrls.isEmpty()) score += 1;
        try { if (!r.javaVersion.equals("?") && Integer.parseInt(r.javaVersion.replace("1.", "")) < 17) score += 2; } catch (NumberFormatException ignored) {}
        score += Math.min(3, (int) r.downstream.stream().filter(l -> l.application.startsWith("Internal")).count() / 2);
        r.effortScore = score;
        r.effort = score <= 3 ? "Low" : score <= 7 ? "Medium" : "High";
    }

    // =====================================================================================
    // Helpers
    // =====================================================================================
    private boolean any(Predicate<Pom.Dep> p) { return deps.stream().anyMatch(p); }

    private String depVersion(String ga) { return deps.stream().filter(d -> d.ga().equals(ga)).map(Pom.Dep::version).findFirst().orElse(""); }

    private String evidence(Predicate<Pom.Dep> p, String fallback) {
        List<String> l = deps.stream().filter(p).map(d -> d.artifactId() + (d.version().isBlank() || d.version().contains("${") ? "" : ":" + d.version())).distinct().limit(5).toList();
        return l.isEmpty() ? fallback : "POM: " + String.join(", ", l);
    }

    private String firstLabel(Map<String, String> m) {
        for (Pom.Dep d : deps) for (var e : m.entrySet()) if (d.artifactId().contains(e.getKey())) return e.getValue();
        return "Not identified";
    }

    private String labels(Map<String, String> m) {
        Set<String> out = new LinkedHashSet<>();
        for (Pom.Dep d : deps) for (var e : m.entrySet()) if (d.artifactId().contains(e.getKey())) out.add(e.getValue());
        return out.isEmpty() ? "Not identified" : String.join(" + ", out);
    }

    private boolean isDbDriver(Pom.Dep d) {
        return d.artifactId().matches(".*(postgresql|mysql-connector|mariadb|ojdbc|mssql-jdbc|h2|mongodb-driver|spring-boot-starter-data-mongodb|jcc|db2|cassandra|hsqldb).*")
                || d.groupId().equals("org.postgresql") || d.groupId().equals("com.oracle.database.jdbc");
    }

    private String detectDatabase() {
        for (Pom.Dep d : deps) if (isDbDriver(d)) {
            String a = d.artifactId();
            if (a.contains("postgres") || d.groupId().equals("org.postgresql")) return "PostgreSQL";
            if (a.contains("mysql")) return "MySQL";
            if (a.contains("mariadb")) return "MariaDB";
            if (a.contains("ojdbc") || d.groupId().contains("oracle")) return "Oracle";
            if (a.contains("mssql")) return "SQL Server";
            if (a.contains("mongo")) return "MongoDB";
            if (a.contains("jcc") || a.contains("db2")) return "IBM DB2";
            if (a.contains("cassandra")) return "Cassandra";
            if (a.equals("h2") || a.contains("hsqldb")) return "H2 (in-memory)";
        }
        String url = cfgValue("spring.datasource.url");
        if (url.startsWith("jdbc:")) return url.split(":")[1];
        return "";
    }

    private List<Yaml.Entry> cfg(Predicate<String> keyTest) {
        List<Yaml.Entry> l = new ArrayList<>();
        for (Yaml.Entry e : f.appConfig.values()) if (keyTest.test(stripProfile(e.key()).toLowerCase(Locale.ROOT)) || keyTest.test(e.key())) l.add(e);
        return l;
    }

    private String cfgValue(String key) {
        for (Yaml.Entry e : f.appConfig.values()) if (stripProfile(e.key()).equals(key)) return e.value();
        return "";
    }

    private String cfgEvidence(String keyPart) {
        return cfg(k -> k.contains(keyPart)).stream().findFirst().map(e -> "YAML: " + e.key()).orElse("");
    }

    private List<Yaml.Entry> k8s(Predicate<String> keyTest) {
        List<Yaml.Entry> l = new ArrayList<>();
        for (var e : f.k8s.entrySet()) {
            String k = e.getKey().replaceFirst("^\\[[^]]+] ", "");
            if (keyTest.test(k)) l.add(e.getValue());
        }
        return l;
    }

    private static String k8sEv(List<Yaml.Entry> l) {
        return l.stream().map(Yaml.Entry::where).distinct().limit(3).collect(Collectors.joining(", "));
    }

    private String signal(String name) { return f.codeSignals.getOrDefault(name, ""); }

    private boolean exists(String fileName) {
        try (var s = Files.walk(f.root, 6)) { return s.anyMatch(p -> p.getFileName().toString().equals(fileName)); }
        catch (Exception e) { return false; }
    }

    private String openApiClientEvidence() {
        String libs = execs.stream().filter(e -> !libraryOf(e).isEmpty() && e.config().containsKey("inputSpec")).map(e -> "library=" + libraryOf(e)).distinct().collect(Collectors.joining(", "));
        return libs.isEmpty() ? "" : "; POM: OpenAPI clients generated with " + libs;
    }

    private static String libraryOf(Pom.PluginExec e) {
        return e.config().getOrDefault("library", e.config().getOrDefault("configOptions.library", ""));
    }

    boolean isSecretKey(String key) {
        String lk = stripProfile(key).toLowerCase(Locale.ROOT);
        String last = lastSeg(lk);
        if (last.endsWith("uri") || last.endsWith("url") || last.endsWith("path") || last.endsWith("type") || last.endsWith("enabled") || last.endsWith("location") || last.endsWith("file")) return false;
        return last.matches(".*(password|passwd|pwd|secret|api-?key|apikey|credential|credentials|private-?key|access-?token|token|passphrase)$") || lk.endsWith("x-api-key");
    }

    static boolean isKafkaKey(String key) {
        String lk = key.toLowerCase(Locale.ROOT);
        return lk.contains("kafka") || lk.contains("axual") || lk.contains("bootstrap-servers") || lk.contains(".event.") && (lk.contains("endpoint") || lk.contains("client"));
    }

    static List<String> placeholderNames(String value) {
        List<String> l = new ArrayList<>();
        Matcher m = PLACEHOLDER.matcher(value == null ? "" : value);
        while (m.find()) l.add(m.group(1));
        return l;
    }

    static String stripProfile(String key) { return key.replaceFirst("^\\[[^]]+] ", ""); }

    static String lastSeg(String key) {
        String k = stripProfile(key);
        int i = k.lastIndexOf('.');
        return i < 0 ? k : k.substring(i + 1);
    }

    static String prefixOf(String key) {
        String k = stripProfile(key);
        int i = k.lastIndexOf('.');
        return i < 0 ? "" : k.substring(0, i);
    }

    private static String segmentBefore(String key) {
        String p = prefixOf(key);
        return p.contains(".") ? p.substring(p.lastIndexOf('.') + 1) : p;
    }

    /** For Kafka/OAuth/gateway: the common prefix that groups their keys (e.g. bsp.core.event.axual.client). */
    private static String groupPrefix(String key, String app) {
        String p = prefixOf(key);
        if (app.equals("OAuth")) {
            int i = p.indexOf("oauth2");
            return i >= 0 ? p.substring(0, i + "oauth2".length()) : p;
        }
        return p;
    }

    /** bspc-klantbeheer.base-path -> bspc-klantbeheer ; clients.payments.rest.url -> payments */
    private static String serviceNameFrom(String key) {
        String[] parts = stripProfile(key).split("\\.");
        for (int i = parts.length - 2; i >= 0; i--) {
            String p = parts[i].toLowerCase(Locale.ROOT);
            if (!GENERIC_SEGMENTS.contains(p) && !p.matches("\\[\\d+]")) return parts[i];
        }
        return parts.length > 1 ? parts[parts.length - 2] : parts[0];
    }

    /** Normalise names so apic-klantbeheer, bspc-klantbeheer and klantbeheer all match. */
    static String normalize(String s) {
        String n = s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9-]", "");
        n = n.replaceFirst("^[a-z]{2,6}-", "");
        return n.replaceAll("-(service|api|client|svc)$", "");
    }

    private static String pretty(String grant) { return grant.replace('_', ' ').replace("client credentials", "Client Credentials"); }

    private static String shortKeys(List<Yaml.Entry> l, int max) {
        return l.stream().map(e -> lastSeg(e.key()).matches("\\[\\d+]") ? lastSeg(prefixOf(e.key())) : lastSeg(e.key()))
                .distinct().limit(max).collect(Collectors.joining(", "));
    }

    private static String trim(String s, int n) { return s.length() <= n ? s : s.substring(0, n - 3) + "..."; }

    private static <T> List<T> concat(List<T> a, List<T> b) { List<T> l = new ArrayList<>(a); l.addAll(b); return l; }

    private static java.util.stream.Collector<CharSequence, ?, String> joinOr(String prefix, String empty) {
        return Collectors.collectingAndThen(Collectors.joining(", "), s -> s.isEmpty() ? empty : prefix + s);
    }
}
