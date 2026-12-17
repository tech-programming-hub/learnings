package assessor;

import java.util.*;

/** Plain data classes shared by the analyzer, the cross-service graph and the Excel writer. */
public final class Model {
    private Model() {}

    /** One worksheet: header row + data rows. firstColBold mimics the template's bold "Category" column. */
    public static final class Sheet {
        public final String name;
        public final List<String> headers;
        public final int[] widths;
        public final List<List<String>> rows = new ArrayList<>();
        public boolean firstColBold;

        public Sheet(String name, List<String> headers, int[] widths, boolean firstColBold) {
            this.name = name; this.headers = headers; this.widths = widths; this.firstColBold = firstColBold;
        }
        public Sheet row(String... cells) { rows.add(Arrays.asList(cells)); return this; }
    }

    /** Something this service calls or depends on (REST service, Kafka, OAuth server, gateway, DB...). */
    public static final class Link {
        public String name;          // e.g. bspc-klantbeheer
        public String application;   // Internal service / Kafka / OAuth / API Gateway / Database / Cache
        public String prefix = "";   // YAML key prefix that holds its settings (used to group remediation)
        public String endpoint = ""; // value or ${ENV_VAR}
        public String environment = "";
        public String port = "";
        public String protocol = "";
        public String auth = "";
        public final List<String> evidence = new ArrayList<>();
        public boolean up;           // true = this one calls US (upstream)

        public Link(String name, String application) { this.name = name; this.application = application; }
    }

    /** Everything we learned about one service. */
    public static final class ServiceReport {
        public String service;
        public String folder;
        public String description = "";
        public String javaVersion = "";
        public String framework = "";
        public String messaging = "";
        public String database = "";
        public String effort = "";
        public int effortScore;
        public final List<Link> downstream = new ArrayList<>();
        public final List<Link> upstream = new ArrayList<>();
        public final Set<String> topicsConsumed = new LinkedHashSet<>();
        public final Set<String> topicsProduced = new LinkedHashSet<>();
        public boolean exposesApi;
        public final List<String[]> openQuestions = new ArrayList<>(); // question, why, owner
        public final List<Sheet> sheets = new ArrayList<>();
        public final List<String> errors = new ArrayList<>();

        public void ask(String question, String why, String owner) {
            for (String[] q : openQuestions) if (q[0].equals(question)) return;
            openQuestions.add(new String[]{question, why, owner});
        }
    }
}
