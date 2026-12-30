# Tyro Agent (`tyro-agent`)

A Spring Boot 4.2 + Spring AI 2.1 orchestrator agent compiled to a **GraalVM native executable** in Docker.

It ingests **UI stories**, **business analysis**, and **wireframe images** for a single feature or screen, generates idiomatic **Tyro JUnit 6 Groovy functional UI tests** using Google Gemini, and dispatches a structured handoff to a downstream coding agent (**Claude Code**, **Antigravity**, etc.) to compile, implement the UI, and iterate until the Tyro suite passes.

> **No Groovy or Selenium runtime inside `tyro-agent`:** compilation and browser execution are delegated to the downstream coding agent.

---

## Input Folder Layout (One Feature / Screen per Run)

```text
input/
├── stories/       # *.md, *.txt — UI user stories & acceptance criteria
├── analysis/      # *.md, *.txt — business rules, constraints, edge cases
├── wireframes/    # *.png, *.jpg, *.jpeg, *.webp — screen wireframes
└── bundles/       # (optional) *.adoc, *.md, *.txt — custom Tyro bundle docs (e.g., spartan1-bundle)
```

## Output Layout

`--output` points to the target project root (existing Tyro/Maven repo or empty directory):

```text
output/
├── src/test/groovy/<package-path>/
│   └── *Test.groovy          # Generated Tyro JUnit 6 Groovy test files
└── .tyro-factory/
    ├── test-plan.json        # Structured Stage 1 UiTestPlan
    ├── handoff.md            # Self-contained prompt & checklist for Claude Code / Antigravity
    └── manifest.json         # Machine-readable list of generated files and warnings
```

Existing `.groovy` files are never overwritten unless `--overwrite` is passed.

---

## Building the Native Docker Image

```bash
docker build -t tyro-agent:local .
```

## Running with Docker (File Handoff — Default)

```bash
docker run --rm \
  --user "$(id -u):$(id -g)" \
  -e GEMINI_API_KEY="$GEMINI_API_KEY" \
  -v "$PWD/my-feature-specs:/workspace/input:ro" \
  -v "$PWD/my-ui-project:/workspace/output" \
  tyro-agent:local \
  --package=com.acme.ui \
  --model=gemini-2.5-pro
```

### Dry Run (Analyze Only)

```bash
docker run --rm \
  --user "$(id -u):$(id -g)" \
  -e GEMINI_API_KEY="$GEMINI_API_KEY" \
  -v "$PWD/my-feature-specs:/workspace/input:ro" \
  -v "$PWD/my-ui-project:/workspace/output" \
  tyro-agent:local \
  --dry-run
```

### Command Dispatch Mode

Invoke a downstream coding agent CLI or wrapper script after generating tests:

```bash
./mvnw spring-boot:run -Dspring-boot.run.arguments="\
  --input=./my-feature-specs \
  --output=./my-ui-project \
  --package=com.acme.ui \
  --dispatch=command \
  --dispatch-command='claude -p \"Read \$TYRO_HANDOFF_FILE and implement the UI until all Tyro tests pass.\"'"
```

`CommandAgentDispatcher` exports `TYRO_HANDOFF_FILE`, `TYRO_OUTPUT_DIR`, and `TYRO_MANIFEST_FILE` as environment variables (preferred inside quoted strings to avoid shell-expansion issues). Bare `{{handoffFile}}`, `{{outputDir}}`, and `{{manifestFile}}` placeholders are also supported when used outside quotes.

---

## CLI Options

| Flag | Default | Description |
| :--- | :--- | :--- |
| `--input=<dir>` | `/workspace/input` | Input workspace folder for one feature/screen |
| `--output=<dir>` | `/workspace/output` | Target project root |
| `--package=<pkg>` | `sc.tyro.generated` | Groovy package for generated Tyro tests |
| `--overwrite` | `false` | Allow overwriting existing `.groovy` test files |
| `--dispatch=file\|command` | `file` | Dispatch strategy (`file` handoff or `command` runner) |
| `--dispatch-command=<cmd>` | — | Shell command template (required for `--dispatch=command`) |
| `--provider=<name>` | `google-genai` | AI provider (extensible to Anthropic/OpenAI/Ollama) |
| `--model=<model>` | `gemini-2.5-flash` | Override configured model name |
| `--bundle-docs=<dir>` | — | Optional extra directory of custom Tyro bundle docs |
| `--dry-run` | `false` | Run Stage 1 analysis only and write `.tyro-factory/test-plan.json` |
| `--help` | — | Print CLI usage |

## Roadmap (Phase 2)

- Expose `FactoryOrchestrator` as a Spring AI **MCP server** (stdio / Streamable HTTP) with GraalVM native-image-compatible `@McpTool` annotations.
- Add optional Spring AI starters for multi-provider selection (Anthropic Claude, OpenAI, Ollama).
