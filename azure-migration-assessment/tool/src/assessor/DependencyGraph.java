package assessor;

import assessor.Model.*;

import java.util.*;

/**
 * Looks across ALL services at once. This is what fills the "Up" side:
 *  - if service A calls B (REST), A is upstream of B;
 *  - if A produces topic T and B consumes T, A is upstream of B (and B downstream of A).
 * Then it writes the "Up and DownStream" sheet for every service.
 */
public final class DependencyGraph {
    private DependencyGraph() {}

    public static void link(List<ServiceReport> reports) {
        Map<String, ServiceReport> byNorm = new HashMap<>();
        for (ServiceReport r : reports) {
            byNorm.put(Analyzer.normalize(r.service), r);
            byNorm.put(r.service.toLowerCase(Locale.ROOT), r);
        }
        // REST callers become upstream of the called service
        for (ServiceReport caller : reports) {
            for (Link d : caller.downstream) {
                if (!d.application.startsWith("Internal")) continue;
                ServiceReport target = byNorm.getOrDefault(d.name.toLowerCase(Locale.ROOT), byNorm.get(Analyzer.normalize(d.name)));
                if (target == null || target == caller) continue;
                Link up = new Link(caller.service, "Internal service");
                up.up = true;
                up.protocol = d.protocol;
                up.auth = d.auth;
                up.evidence.add("Found in " + caller.service + ": " + String.join("; ", d.evidence));
                target.upstream.add(up);
                d.evidence.add("Matched to analysed service " + target.service);
            }
        }
        // Kafka topics: producers are upstream of consumers
        Map<String, List<ServiceReport>> producers = new HashMap<>();
        for (ServiceReport r : reports) for (String t : r.topicsProduced) producers.computeIfAbsent(t, k -> new ArrayList<>()).add(r);
        for (ServiceReport consumer : reports) {
            for (String t : consumer.topicsConsumed) {
                List<ServiceReport> ps = producers.getOrDefault(t, List.of());
                if (ps.isEmpty() || (ps.size() == 1 && ps.get(0) == consumer)) {
                    Link up = new Link("Producer of topic " + t + " (unknown)", "Kafka topic");
                    up.up = true;
                    up.protocol = "Kafka";
                    up.evidence.add("Topic consumed; no analysed service produces it");
                    consumer.upstream.add(up);
                    continue;
                }
                for (ServiceReport p : ps) {
                    if (p == consumer) continue;
                    Link up = new Link(p.service, "Kafka topic " + t);
                    up.up = true;
                    up.protocol = "Kafka";
                    up.evidence.add(p.service + " produces " + t);
                    consumer.upstream.add(up);
                }
            }
        }
        for (ServiceReport r : reports) {
            if (r.exposesApi && r.upstream.stream().noneMatch(l -> l.application.startsWith("Internal"))) {
                r.ask("Who calls this service's REST API (other teams, gateway, front-end)?",
                        "It exposes an API but no analysed service calls it; callers must be repointed to AKS", "App team");
            }
            r.sheets.add(Math.min(3, r.sheets.size()), upDownSheet(r));
            Analyzer.finish(r);
        }
    }

    private static Sheet upDownSheet(ServiceReport r) {
        Sheet s = new Sheet("Up and DownStream",
                List.of("S.No", "Microservice Name", "Up", "Down", "Microservice", "Application", "Physical Environment", "Port", "Protocol", "End Point", "Auth", "Comment"),
                new int[]{6, 26, 5, 6, 26, 16, 24, 7, 12, 30, 22, 70}, false);
        int n = 1;
        for (Link l : r.upstream)
            s.row(String.valueOf(n++), r.service, "√", "", l.name, l.application, l.environment, l.port, l.protocol, l.endpoint, l.auth, String.join("; ", l.evidence));
        for (String t : r.topicsConsumed)
            s.row(String.valueOf(n++), r.service, "√", "", "Topic: " + t, "Kafka (consumes)", "", "", "Kafka", t, "", "Consumed topic -> becomes an event hub");
        for (Link l : r.downstream)
            s.row(String.valueOf(n++), r.service, "", "√", l.application.startsWith("Internal") ? l.name : "", l.application.startsWith("Internal") ? "Internal" : l.application,
                    l.environment, l.port, l.protocol, l.endpoint, l.auth, String.join("; ", l.evidence));
        for (String t : r.topicsProduced)
            s.row(String.valueOf(n++), r.service, "", "√", "Topic: " + t, "Kafka (produces)", "", "", "Kafka", t, "", "Produced topic -> becomes an event hub");
        return s;
    }
}
