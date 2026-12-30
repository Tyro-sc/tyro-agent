# Tyro Software Factory Agent — Design Document

**Date:** 2026-12-29  
**Status:** Draft (pending user approval)  
**Target Stack:** Java 21, Spring Boot 4.2, Spring AI 2.1.1, GraalVM Native Image, Docker

---

## 1. Intent and Why

This agent is the first building block of a personal **software factory** workflow. In this factory, UI development starts from specification artifacts—**UI stories**, **business analysis documents**, and **wireframe images**—and turns them into **Tyro functional UI tests** *before* (or alongside) UI implementation.

Those Tyro tests act as an executable contract that hardens the UI implementation: an external coding agent (such as **Claude Code** or **Antigravity**) receives the generated Tyro test suite and implementation brief, compiles and runs the Groovy tests, implements or fixes the UI, and iterates until the Tyro suite passes.

The agent is built with **Spring Boot + Spring AI** to leverage existing Spring ecosystem expertise, and compiled into a **GraalVM native executable packaged in a Docker image** for fast startup and frictionless distribution across local machines and CI pipelines.

---

## 2. Goals, Non-Goals, and Anti-Goals

### Goals
- **Orchestrate and dispatch** the "spec → Tyro tests → coding agent handoff" stage of the software factory.
- **Ingest multimodal inputs from a local folder**: UI stories (Markdown/text), business analysis documents (Markdown/text), and wireframes (PNG/JPEG/WebP images).
- **Generate idiomatic Tyro JUnit 6 Groovy tests** grounded in Tyro's semantic DSL (`visit`, `heading`, `field`, `dropdown`, `button`, `form`, `should { ... }`, etc.), HTML5 core components, and optional project-specific component bundle documentation (e.g., `spartan1-bundle`).
- **Support Google Gemini first** via Spring AI (`spring-ai-starter-model-google-genai`), behind a clean abstraction so additional or multiple LLM providers (Anthropic, OpenAI, Ollama) can be enabled later without rewriting orchestration logic.
- **Dispatch work to external coding agents** (Claude Code, Antigravity, etc.) via a pluggable dispatcher interface (`file-handoff` and configurable `command` dispatch in v1).
- **Compile cleanly to a GraalVM native executable** and distribute as a lightweight Docker image.
- **Stay Phase-2 ready for MCP**: keep core orchestration services decoupled from CLI transport so exposing them via a Spring AI MCP server (stdio or Streamable HTTP) in Phase 2 requires only a thin adapter layer.

### Non-Goals (v1)
- **No Groovy compilation or test execution** inside this agent—compilation, browser execution, and code iteration are explicitly delegated to the downstream coding agent.
- **No direct Jira/Confluence/GitHub/Figma integrations** in v1 (inputs come from a local folder).
- **No MCP server** in v1 (planned for Phase 2).
- **No Cucumber `.feature` generation** in v1 (JUnit 6 Groovy specification tests first; extensible later).
- **No web UI or persistent database** in v1.

### Anti-Goals (What Would Make This a Failure)
- **Hallucinated Tyro APIs:** Generating Selenium `By.xpath(...)` calls or non-existent Tyro methods instead of real Tyro DSL constructs and component matchers.
- **Broken GraalVM native builds:** Relying on runtime reflection, dynamic scripting, or un-hinted Jackson DTOs that work on the JVM but crash in the native Docker image.
- **Tight coupling to one LLM or one coding agent:** Hardcoding Gemini SDK classes or Claude Code CLI flags inside the core orchestration pipeline.

---

## 3. Constraints

- **Runtime & Build:** Java 21, Spring Boot 4.2.x, Spring AI 2.1.1, Maven with GraalVM `native-maven-plugin` and Docker packaging.
- **LLM Provider (v1):** Google Gemini Developer API via `spring-ai-starter-model-google-genai` (configured via `GEMINI_API_KEY` / Spring properties).
- **Zero Groovy Runtime:** No Groovy compiler, JUnit runner, or Selenium WebDriver inside the agent binary.
- **Containerized Local Folder I/O:** Must run cleanly as `docker run -v <host-dir>:/workspace ...` with explicit input and output paths.

---

## 4. Approaches Considered

| Approach | Summary | Trade-offs | Decision |
| :--- | :--- | :--- | :--- |
| **1. Modular Native CLI Orchestrator with Pluggable Dispatcher** | Spring Boot + Spring AI CLI app in a GraalVM native Docker image. Two-stage multimodal pipeline (`Analyze` → `Generate`) + `AgentDispatcher` SPI (`file-handoff` and `command`). Transport-agnostic core services ready for Phase 2 MCP. | Fast native startup, minimal v1 moving parts, lowest GraalVM AOT friction, clean seam for Phase 2 MCP. No persistent HTTP API or live status UI in v1. | **Selected** |
| **2. Long-Running Factory Service (HTTP API + Folder Watcher)** | Spring Boot WebMVC native service with REST endpoints (`POST /jobs`, `GET /jobs/{id}`) and optional folder watcher. | Better for webhook-driven daemons and Streamable-HTTP MCP in the same container, but adds unnecessary server lifecycle and job-state complexity for local-folder v1. | Rejected for v1 (can layer on top of Approach 1's core services later) |
| **3. Spring AI Agent Graph + ACP Harness** | Uses incubating Spring AI Agent (`0.8.x`) and ACP Harness Client (`0.9.x`) to model multi-agent graphs with protocol-level coding agent delegation. | Rich autonomous loop out of the box, but incubating dependencies carry higher GraalVM native-image risk and premature coupling before test-generation quality is proven. | Rejected for v1 |

---

## 5. Architecture & Design

### 5.1 High-Level Flow

Each invocation is scoped to **one feature or screen at a time** (flat input folders).

```
Local Input Folder (one feature/screen)
  ├── stories/       (*.md, *.txt)
  ├── analysis/      (*.md, *.txt)
  ├── wireframes/    (*.png, *.jpg, *.jpeg, *.webp)
  └── bundles/       (optional custom Tyro bundle docs, e.g. spartan1 *.adoc/*.md)
        │
        ▼
[1. WorkspaceLoader]  Reads text specs + wireframe images + optional bundle docs
        │
        ▼
[2. AnalyzeStage]     Multimodal ChatClient call (Gemini)
        │             Produces structured UiTestPlan (screen, components, flows, assertions)
        ▼
[3. GenerateStage]    ChatClient call with UiTestPlan + Tyro DSL Knowledge + starter template
        │             Produces GeneratedTestSuite (Groovy test files + helpers if needed)
        ▼
[4. StaticGuardrail]  Pure-Java sanity check (blocks Selenium/WebDriver leaks; 1 bounded retry)
        │
        ▼
[5. ArtifactWriter]   Writes *.groovy into <output>/src/test/groovy/<pkg>/
        │             Writes test-plan.json, handoff.md, manifest.json into <output>/.tyro-factory/
        ▼
[6. AgentDispatcher]  Dispatches work to downstream coding agent
                      - file-handoff (default): emits structured handoff.md + manifest.json
                      - command (optional): invokes configured CLI template (e.g. claude / antigravity script)
```

### 5.2 Core Components (Transport-Agnostic Service Layer)

All business logic lives in plain Spring `@Service` beans with no dependency on CLI argument parsing, so Phase 2 MCP tools (`@McpTool`) can call `FactoryOrchestrator` directly:

1. **`WorkspaceLoader`**
   - Scans the configured input directory (scoped to a single feature/screen) for:
     - `stories/` (Markdown / plain text user stories & acceptance criteria)
     - `analysis/` (Markdown / plain text business rules, domain constraints, edge cases)
     - `wireframes/` (PNG, JPEG, WebP images loaded as Spring AI `Media` resources)
     - `bundles/` (optional extra `.adoc` / `.md` documentation for custom Tyro component bundles such as `spartan1-bundle`)
   - Fails fast with a clear message if no stories/analysis/wireframes are found.

2. **`TyroKnowledgeProvider`**
   - Loads embedded classpath reference documents distilled from `Tyro-sc/documentation` and `Tyro-sc/tyro-starters`:
     - Tyro core DSL syntax (`import static sc.tyro.core.Tyro.*`, `visit`, `fill ... with ...`, `on ... select ...`, `click`, `should { be ...; have ...; contain(...) }`).
     - HTML5 core component catalog (states, properties, actions from `html5-core.adoc`).
     - JUnit 6 starter structure (`@ExtendWith(TyroExtension)`, `@Test`, `@DisplayName`, Groovy 6 conventions).
   - Appends any project-specific bundle documentation found in `<input>/bundles/` (or configured via `--bundle-docs`).

3. **`ChatClientFactory` / Provider Abstraction**
   - Core stages depend only on Spring AI's `ChatClient` (never directly on Google GenAI SDK types).
   - In v1, `spring-ai-starter-model-google-genai` supplies the primary `ChatModel` (configurable model name, e.g., `gemini-2.5-pro` / `gemini-2.5-flash` via properties/env vars).
   - Designed so future versions can register multiple `ChatModel` beans (`gemini`, `anthropic`, `openai`, `ollama`) and select per-run or per-stage via a `--provider` flag / `factory.ai.provider` property.

4. **Two-Stage Generation Pipeline (`FactoryOrchestrator`)**
   - **Stage 1 — `AnalyzeStage`:** Sends stories, business analysis, wireframe images (`Media`), and Tyro component vocabulary to the multimodal model. Requests a structured `UiTestPlan` Java record for the feature/screen containing:
     - Screen / feature summary and target URL/route placeholder
     - Identified UI components mapped to Tyro semantic types (e.g., `Heading`, `Field`, `Dropdown`, `Button`, `DataGrid`, `Form`)
     - Ordered test scenarios (happy path, validation errors, edge cases) with explicit assertions
     - Open ambiguities/assumptions (surfaced in the handoff brief so the downstream agent or human can verify them)
   - **Stage 2 — `GenerateStage`:** Sends the `UiTestPlan` + full Tyro DSL reference + starter template + target Groovy package name to the model. Requests a structured `GeneratedTestSuite` Java record containing:
     - List of `GeneratedFile(relativePath, content)` (e.g., `*Test.groovy`, optional `ComponentFactory.groovy` or domain components)
     - Summary of assumptions and verification checklist for the downstream coding agent
   - **Static Guardrail Pass *(Builder Call)*:** Pure-Java text/regex check (zero Groovy runtime) that flags forbidden Selenium/WebDriver leaks (`org.openqa.selenium`, `By.xpath`, `By.cssSelector`, `driver.findElement`) or missing Tyro imports in test files. On violation, runs at most 1 bounded repair retry via `GenerateStage`; any remaining warnings are recorded in `handoff.md`.

5. **`ArtifactWriter` *(Builder Call for layout & collision safety)***
   - Treats `--output` as the target project root (works for both an existing Tyro/Maven repo and an empty output folder).
   - Writes generated `.groovy` files to `<output>/src/test/groovy/<package-path>/...`.
   - Writes factory metadata (`test-plan.json`, `handoff.md`, `manifest.json`) to `<output>/.tyro-factory/` so it never clutters the root of an existing repository.
   - Fails fast if a target `.groovy` file already exists unless `--overwrite` is passed.
   - Does **not** scaffold `pom.xml` in v1 (the target repo or downstream coding agent owns build setup).

6. **`AgentDispatcher` SPI**
   - Interface: `DispatchResult dispatch(DispatchRequest request)`
   - **`FileHandoffDispatcher` (default, `--dispatch=file`):**
     - Finalizes the `.tyro-factory/handoff.md` prompt and `.tyro-factory/manifest.json` instructing Claude Code / Antigravity to:
       1. Compile the generated Tyro Groovy tests.
       2. Implement or update the UI to satisfy every scenario.
       3. Run the Tyro test suite until green and report any spec ambiguities.
   - **`CommandAgentDispatcher` (optional, `--dispatch=command`):**
     - Executes a user-configured shell/process command template (e.g., `claude -p "{{handoffFile}}"` or a custom wrapper script) with working directory set to `--output`, capturing exit code and stdout/stderr.

### 5.3 CLI Interface *(Builder Calls)*

- **CLI parsing:** Plain Spring Boot `ApplicationRunner` with Spring `ApplicationArguments` (zero Spring Shell overhead).
- **Core options / environment variables:**
  - `--input=<dir>` (default: `/workspace/input`)
  - `--output=<dir>` (default: `/workspace/output`)
  - `--package=<pkg>` (default: `sc.tyro.generated`)
  - `--overwrite` (default: `false`; allows overwriting existing `.groovy` files)
  - `--dispatch=file|command` (default: `file`)
  - `--dispatch-command=<template>` (required when `--dispatch=command`)
  - `--provider=google-genai` (default: `google-genai`; extensible later)
  - `--model=<model-name>` (overrides configured Gemini model)
  - `--dry-run` (runs Stage 1 analysis only, writes `.tyro-factory/test-plan.json` without generating tests or dispatching)
  - `GEMINI_API_KEY` env var for Google Gemini authentication.

### 5.4 GraalVM Native Image & Docker Packaging *(Builder Calls)*

- **AOT & Reflection Hints:**
  - All structured-output Java `record` DTOs (`UiTestPlan`, `TestScenario`, `ComponentSpec`, `GeneratedTestSuite`, `GeneratedFile`, etc.) registered via `@RegisterReflectionForBinding` (or `RuntimeHintsRegistrar`) so Jackson serialization/deserialization and JSON schema generation work in native image.
  - All embedded classpath resources (`tyro-knowledge/*.md`, `prompts/*.st`) registered via `RuntimeHintsRegistrar.resources().registerPattern(...)`.
- **Docker Build:**
  - Multi-stage `Dockerfile` using `ghcr.io/graalvm/native-image-community:21` producing a minimal runtime container based on `debian:bookworm-slim` (chosen over `distroless` so CA certs and `/bin/sh` are present for HTTPS calls and optional mounted wrapper scripts in `--dispatch=command` mode).
  - Default `WORKDIR /workspace`, non-root user, entrypoint pointing directly to the native binary.

### 5.5 Phase 2 MCP Server Seam

- When Phase 2 begins, adding `spring-ai-starter-mcp-server-webmvc` (or stdio starter) exposes thin `@McpTool` wrappers over `FactoryOrchestrator`:
  - `analyze_ui_specs(inputPath)` → returns `UiTestPlan`
  - `generate_tyro_tests(inputPath, outputPath, packageName)` → generates tests + returns summary
- Spring AI 2.1's MCP annotations are GraalVM native-image compatible, so the same native Docker image can run in CLI mode or `--mode=mcp` mode.

---

## 6. What's Left to the Builder

- Exact Maven project coordinates (`groupId`, `artifactId`, package root) once the repository name/owner is confirmed.
- Exact prompt wording and distillation of `Tyro-sc/documentation` into embedded classpath knowledge files.
- Unit tests (with mocked `ChatClient` / `ChatModel` for deterministic offline testing of `WorkspaceLoader`, `AnalyzeStage`, `GenerateStage`, `ArtifactWriter`, and both `AgentDispatcher` implementations) and native-image build verification.
- Choosing between Spring `ApplicationArguments` vs. Picocli for CLI flag parsing.
