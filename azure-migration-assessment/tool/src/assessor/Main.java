package assessor;

import assessor.Model.*;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Entry point.
 *   java -cp out assessor.Main <inputFolder> <outputFolder>
 * inputFolder: put one .zip per service (e.g. downloaded from GitLab) or already-unzipped folders.
 * outputFolder: gets one <service>.xlsx per service + 00_INDEX.xlsx (summary of all services).
 */
public final class Main {

    public static void main(String[] args) throws Exception {
        Path input = Paths.get(args.length > 0 ? args[0] : "input").toAbsolutePath();
        Path output = Paths.get(args.length > 1 ? args[1] : "output").toAbsolutePath();
        if (!Files.isDirectory(input)) {
            System.err.println("Input folder not found: " + input + "\nCreate it and put the service .zip files (or folders) in it.");
            System.exit(1);
        }
        Files.createDirectories(output);
        System.out.println("Input : " + input + "\nOutput: " + output);

        Path extracted = output.resolve("_extracted");
        List<Path> serviceRoots = new ArrayList<>();
        try (Stream<Path> s = Files.list(input)) {
            for (Path p : s.sorted().toList()) {
                if (p.getFileName().toString().toLowerCase().endsWith(".zip")) {
                    Path dest = extracted.resolve(p.getFileName().toString().replaceAll("(?i)\\.zip$", ""));
                    if (!Files.exists(dest)) unzip(p, dest);
                    serviceRoots.addAll(findServiceRoots(dest));
                } else if (Files.isDirectory(p)) {
                    serviceRoots.addAll(findServiceRoots(p));
                }
            }
        }
        System.out.println("Services found: " + serviceRoots.size());

        List<ServiceReport> reports = new ArrayList<>();
        for (Path root : serviceRoots) {
            try {
                ServiceReport r = Analyzer.analyze(ServiceFiles.scan(root));
                reports.add(r);
                System.out.printf("  [ok] %-45s effort=%-6s downstream=%d%n", r.service, r.effort, r.downstream.size());
            } catch (Exception e) {
                System.out.println("  [FAILED] " + root.getFileName() + " -> " + e);
            }
        }

        DependencyGraph.link(reports);   // fills "Up" using all services together, adds Up/Down + Open Questions tabs

        Set<String> used = new HashSet<>();
        for (ServiceReport r : reports) {
            String name = safe(r.service);
            if (!used.add(name)) name = safe(r.service + "-" + r.folder);
            used.add(name);
            XlsxWriter.write(output.resolve(name + ".xlsx"), r.sheets);
        }
        XlsxWriter.write(output.resolve("00_INDEX.xlsx"), List.of(indexSheet(reports)));
        System.out.println("Done. " + reports.size() + " workbook(s) + 00_INDEX.xlsx written to " + output);
    }

    /** A service = a folder with pom.xml (or build.gradle). GitLab zips wrap the repo in one extra folder. */
    static List<Path> findServiceRoots(Path dir) throws IOException {
        if (Files.exists(dir.resolve("pom.xml")) || Files.exists(dir.resolve("build.gradle")) || Files.exists(dir.resolve("build.gradle.kts")))
            return List.of(dir);
        List<Path> found = new ArrayList<>();
        try (Stream<Path> s = Files.list(dir)) {
            for (Path c : s.filter(Files::isDirectory).sorted().toList()) {
                if (Files.exists(c.resolve("pom.xml")) || Files.exists(c.resolve("build.gradle"))) found.add(c);
                else try (Stream<Path> s2 = Files.list(c)) {
                    for (Path c2 : s2.filter(Files::isDirectory).toList())
                        if (Files.exists(c2.resolve("pom.xml")) || Files.exists(c2.resolve("build.gradle"))) found.add(c2);
                }
            }
        }
        return found;
    }

    /** Unzip with protection against "zip slip" (entries trying to write outside the target folder). */
    static void unzip(Path zip, Path dest) throws IOException {
        Files.createDirectories(dest);
        Path destNorm = dest.toAbsolutePath().normalize();
        try (InputStream in = Files.newInputStream(zip); ZipInputStream zis = new ZipInputStream(in)) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                Path target = destNorm.resolve(e.getName()).normalize();
                if (!target.startsWith(destNorm)) throw new IOException("Unsafe zip entry: " + e.getName());
                if (e.isDirectory()) Files.createDirectories(target);
                else { Files.createDirectories(target.getParent()); Files.copy(zis, target, StandardCopyOption.REPLACE_EXISTING); }
            }
        }
    }

    private static Sheet indexSheet(List<ServiceReport> reports) {
        Sheet s = new Sheet("All Services", List.of("S.No", "Service", "Java", "Framework", "Messaging", "Database",
                "Downstream", "Upstream", "Topics", "Effort", "Effort score", "Open questions", "Workbook"),
                new int[]{6, 34, 7, 30, 30, 16, 11, 10, 26, 9, 9, 10, 36}, false);
        int n = 1;
        List<ServiceReport> sorted = new ArrayList<>(reports);
        sorted.sort(Comparator.comparingInt((ServiceReport r) -> r.effortScore).reversed().thenComparing(r -> r.service));
        for (ServiceReport r : sorted) {
            Set<String> topics = new LinkedHashSet<>(r.topicsConsumed);
            topics.addAll(r.topicsProduced);
            s.row(String.valueOf(n++), r.service, r.javaVersion, r.framework, r.messaging, r.database,
                    String.valueOf(r.downstream.size()), String.valueOf(r.upstream.size()), String.join(", ", topics),
                    r.effort, String.valueOf(r.effortScore), String.valueOf(r.openQuestions.size() + r.errors.size()), safe(r.service) + ".xlsx");
        }
        return s;
    }

    private static String safe(String s) { return s.replaceAll("[^A-Za-z0-9._-]", "_"); }
}
