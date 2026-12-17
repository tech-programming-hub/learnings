# migration-assessor

This tool fills the Java → Azure migration template for many services at once.
It reads each service's code with **static analysis only**: it never builds or runs the code.

- **No libraries, no Maven, no internet.** It uses only the JDK (Java 21).
- **Read-only.** It never changes the source code, and it makes no network calls, so it is safe to run inside the client network.
- **Fixed targets:** Kubernetes → **AKS**, Kafka/Axual → **Azure Event Hubs**, secrets → **Azure Key Vault**.
  To change a target, edit the `T_...` constants at the top of `Analyzer.java`.

## What you get

For every service, `output/<service>.xlsx` contains these tabs:

| Tab | Filled from |
|---|---|
| Description | pom `<description>`, or the README |
| Technologies | pom dependencies and plugins, Dockerfile, CI files |
| Details | `application*.yaml` / `.properties` and Java source patterns |
| Up and DownStream | YAML endpoints, OpenAPI client generators, Kafka topics, **plus callers found in the other services** |
| Remediation | every relevant config key → its current source → its Azure target → the action to take |
| Runtime & AKS *(new)* | Kubernetes/Helm manifests: port, probes, CPU/memory, replicas, secrets, storage |
| Azure Mapping *(new)* | each current component → its Azure service, the change needed, and the effort |
| Open Questions *(new)* | everything the code could not answer, and who should answer it |

`output/00_INDEX.xlsx` lists all services in one table, sorted by effort (High first).

## How to run it in IntelliJ (one time setup)

1. **Unzip** `migration-assessor.zip` anywhere, for example `C:\work\migration-assessor`.
2. In IntelliJ, choose **File → Open** and select that folder.
   It opens as a plain Java project, so no dependencies are needed.
3. If IntelliJ shows *"Project JDK is not defined"*, click **Setup SDK** and pick your JDK 21.
4. Put the services into the `input` folder. Each one can be:
   - a `.zip` exactly as downloaded (the tool unzips it into `output/_extracted`), or
   - an already-unzipped folder.
5. At the top right, choose the run configuration **Run Assessor** and press ▶.
6. Open the `output` folder. It contains one workbook per service plus `00_INDEX.xlsx`.

The console prints one line per service, for example:
`[ok] bspr-fraudedossierbeheer   effort=Medium downstream=5`

### Running it without IntelliJ

Use `run.bat` on Windows or `run.sh` on macOS/Linux. For these, the JDK `bin` folder must be on your PATH.

- `javac -d out --source-path src src\assessor\Main.java` compiles `Main` and every class it uses into the `out` folder.
- `java -cp out assessor.Main input output` runs the tool. The first argument is the input folder and the second is the output folder.

## Code map (read in this order)

| File | What it does |
|---|---|
| `Main.java` | Unzips the inputs, finds the services, runs the analysis, writes the workbooks |
| `ServiceFiles.java` | Collects the files of one service: pom, YAML, Kubernetes, Dockerfile, CI, API specs, Java code patterns |
| `Pom.java` | Reads `pom.xml` with the JDK's built-in XML parser (`javax.xml`) |
| `Yaml.java` | A small YAML reader that flattens files into dotted keys (`a.b.c = value`) |
| `Analyzer.java` | **The rules.** It turns those facts into the tabs. Add or adjust rules here |
| `DependencyGraph.java` | Looks across all services: if A calls B, it marks A as upstream of B; if A produces a topic that B consumes, it links them |
| `XlsxWriter.java` | Writes a real `.xlsx` file without Apache POI (an `.xlsx` is a ZIP of XML files) |

## Adding your own rules

- **A new Java code pattern:** add a line to `CODE_PATTERNS` in `ServiceFiles.java`, for example a BSP-specific annotation.
- **A new remediation rule:** add a case in `azureTarget(...)` in `Analyzer.java`. The first matching rule wins.
- **A new technology label:** extend the `Map.of(...)` lists in `technologiesSheet()`.

## Known limits

- **Inherited versions.** Versions inherited from an internal parent pom (such as `bsp-core-service-parent`) are not visible, because the tool does not download it.
- **Hidden topic names.** Kafka topic names that live only inside a shared AsyncAPI artifact are not in the repo. Each of these becomes an Open Question.
- **Separate deploy repo.** If the Kubernetes manifests live in a separate GitOps or deploy repo, zip that repo into the same service folder.
- **Values are hidden.** Secret values are never written to the workbook; only the variable names are.
