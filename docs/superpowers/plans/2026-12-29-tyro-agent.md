# Tyro Agent Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build `Tyro-sc/tyro-agent`, a Spring Boot 4.2 + Spring AI 2.1 CLI orchestrator compiled to a GraalVM native executable in Docker that ingests local UI stories, business analysis, and wireframes, generates Tyro JUnit 6 Groovy tests using Google Gemini, and dispatches handoff tasks to downstream coding agents (Claude Code, Antigravity).

**Architecture:** Transport-agnostic Spring `@Service` pipeline (`WorkspaceLoader` → `AnalyzeStage` → `GenerateStage` → `StaticGuardrail` → `ArtifactWriter` → `AgentDispatcher`) wrapped by a thin `ApplicationRunner` CLI layer (leaving a clean seam for Phase 2 `@McpTool` adapters). Multi-provider LLM support sits behind `ChatClientFactory` (Google Gemini first via `spring-ai-starter-model-google-genai`), and GraalVM native-image compatibility is enforced via explicit `RuntimeHintsRegistrar` rules and a multi-stage GraalVM 21 → `debian:bookworm-slim` Dockerfile.

**Tech Stack:** Java 21, Spring Boot 4.2.1 (Jackson 3 `tools.jackson.databind.ObjectMapper`, JUnit Jupiter 6), Spring AI 2.1.1 (`spring-ai-starter-model-google-genai`), Maven 3.9+, GraalVM `native-maven-plugin`, Docker.

**Spec:** [2026-12-29-tyro-factory-agent-design.md](file:///home/antigravity/docs/superpowers/specs/2026-12-29-tyro-factory-agent-design.md)

## Global Constraints

- **Target repository:** `Tyro-sc/tyro-agent` at `/home/antigravity/Tyro-sc/tyro-agent`, Maven coordinates `sc.tyro:tyro-agent`, root package `sc.tyro.agent`.
- **Runtime & versions:** Java 21, Spring Boot `4.2.1`, Spring AI BOM `2.1.1`, `spring-ai-starter-model-google-genai`, Jackson 3 (`tools.jackson.databind.ObjectMapper`).
- **Zero Groovy / Selenium runtime:** Never add Groovy, Selenium, or WebDriver dependencies to `pom.xml`.
- **Single feature/screen per invocation:** Flat input folders (`stories/`, `analysis/`, `wireframes/`, optional `bundles/`).
- **Output layout:** Generated `.groovy` files under `<output>/src/test/groovy/<package-path>/`; factory metadata (`test-plan.json`, `handoff.md`, `manifest.json`) under `<output>/.tyro-factory/`. No `pom.xml` scaffolding.
- **No-web CLI mode:** `spring.main.web-application-type: none`; core orchestration services must have zero dependency on CLI parsing so Phase 2 MCP tools can call `FactoryOrchestrator` directly.
- **GraalVM native safety:** All structured-output DTOs and classpath resources (`tyro-knowledge/**`, `prompts/**`) must be registered in `FactoryRuntimeHints`.
- **Conventional Commits:** Use `feat:`, `fix:`, `chore:`, `test:`, `docs:`.

## Review Focus

- **Path traversal in LLM-generated `relativePath`:** LLM outputs `../../escape.groovy` or `/tmp/foo.groovy` → `ArtifactWriter` must reject any path escaping `<output>/src/test/groovy/<package-path>/` before writing any files. (Pinned in Task 6)
- **All-or-nothing collision check on existing `.groovy` files:** If the 2nd generated file collides with an existing file when `--overwrite` is false, `ArtifactWriter` must fail before writing the 1st file. (Pinned in Task 6)
- **Missing or blank `GEMINI_API_KEY` at runtime:** Running without an API key must fail fast in `FactoryCliRunner` / `ChatClientFactory` with an actionable error message rather than an opaque HTTP 401. (Pinned in Task 7)
- **Dotfiles and unsupported files in input directories:** `.DS_Store`, `notes.pdf`, or empty `.md` files in `stories/`, `analysis/`, or `wireframes/` must be skipped cleanly; if no usable inputs remain, `WorkspaceLoader` fails with a clear message. (Pinned in Task 3)
- **Empty or non-Groovy LLM generation output:** If `GenerateStage` returns an empty `files` list or non-`.groovy` filenames, `StaticGuardrail` flags a violation so the bounded repair retry (or failure warning) catches it. (Pinned in Task 5)

---

## File Structure Map

```
/home/antigravity/Tyro-sc/tyro-agent/
├── Dockerfile
├── .dockerignore
├── .gitignore
├── README.md
├── pom.xml
├── docs/superpowers/
│   ├── specs/2026-12-29-tyro-factory-agent-design.md
│   └── plans/2026-12-29-tyro-agent.md
├── src/main/java/sc/tyro/agent/
│   ├── TyroAgentApplication.java
│   ├── config/
│   │   ├── FactoryOptions.java
│   │   └── FactoryRuntimeHints.java
│   ├── model/
│   │   ├── DispatchMode.java
│   │   ├── UiTestPlan.java
│   │   └── GeneratedTestSuite.java
│   ├── workspace/
│   │   ├── WorkspaceInput.java
│   │   └── WorkspaceLoader.java
│   ├── knowledge/
│   │   └── TyroKnowledgeProvider.java
│   ├── ai/
│   │   └── ChatClientFactory.java
│   ├── pipeline/
│   │   ├── AnalyzeStage.java
│   │   ├── GenerateStage.java
│   │   └── StaticGuardrail.java
│   ├── output/
│   │   └── ArtifactWriter.java
│   ├── dispatch/
│   │   ├── AgentDispatcher.java
│   │   ├── DispatchRequest.java
│   │   ├── DispatchResult.java
│   │   ├── FileHandoffDispatcher.java
│   │   └── CommandAgentDispatcher.java
│   ├── orchestrator/
│   │   └── FactoryOrchestrator.java
│   └── cli/
│       └── FactoryCliRunner.java
├── src/main/resources/
│   ├── application.yml
│   ├── tyro-knowledge/tyro-dsl-core.md
│   └── prompts/
│       ├── analyze-system.st
│       └── generate-system.st
└── src/test/java/sc/tyro/agent/
    ├── TyroAgentApplicationTest.java
    ├── config/
    │   ├── FactoryOptionsTest.java
    │   └── FactoryRuntimeHintsTest.java
    ├── workspace/WorkspaceLoaderTest.java
    ├── knowledge/TyroKnowledgeProviderTest.java
    ├── ai/ChatClientFactoryTest.java
    ├── pipeline/
    │   ├── AnalyzeStageTest.java
    │   ├── GenerateStageTest.java
    │   └── StaticGuardrailTest.java
    ├── output/ArtifactWriterTest.java
    ├── dispatch/CommandAgentDispatcherTest.java
    ├── orchestrator/FactoryOrchestratorTest.java
    └── cli/FactoryCliRunnerTest.java
```

---

### Task 1: Repository Creation & Spring Boot 4.2 / Spring AI 2.1 Bootstrap

**Files:**
- Create: `/home/antigravity/Tyro-sc/tyro-agent/pom.xml`
- Create: `/home/antigravity/Tyro-sc/tyro-agent/.gitignore`
- Create: `/home/antigravity/Tyro-sc/tyro-agent/src/main/java/sc/tyro/agent/TyroAgentApplication.java`
- Create: `/home/antigravity/Tyro-sc/tyro-agent/src/main/resources/application.yml`
- Create: `/home/antigravity/Tyro-sc/tyro-agent/docs/superpowers/specs/2026-12-29-tyro-factory-agent-design.md`
- Create: `/home/antigravity/Tyro-sc/tyro-agent/docs/superpowers/plans/2026-12-29-tyro-agent.md`
- Test: `/home/antigravity/Tyro-sc/tyro-agent/src/test/java/sc/tyro/agent/TyroAgentApplicationTest.java`

**Interfaces:**
- Consumes: None
- Produces: Runnable Maven project (`sc.tyro:tyro-agent`), `TyroAgentApplication` entry point, `application.yml` with `spring.main.web-application-type: none` and `spring.ai.google.genai.*` defaults.

- [ ] **Step 1: Create the GitHub repository `Tyro-sc/tyro-agent` and clone it to `/home/antigravity/Tyro-sc/tyro-agent`**

Use `create_github_repository` with `name: "tyro-agent"`, `organization: "Tyro-sc"`, `description: "Spring AI orchestrator agent that generates Tyro functional UI tests from stories, business analysis, and wireframes"`, `auto_init: false`, then clone/initialize `/home/antigravity/Tyro-sc/tyro-agent` and copy the spec and plan into `docs/superpowers/`.

- [ ] **Step 2: Create `pom.xml`, `.gitignore`, `TyroAgentApplication.java`, and `application.yml`**

In `pom.xml`:
- Parent: `org.springframework.boot:spring-boot-starter-parent:4.2.1`
- Properties: `java.version=21`, `spring-ai.version=2.1.1`
- Dependency management: `org.springframework.ai:spring-ai-bom:${spring-ai.version}` (`type=pom`, `scope=import`)
- Dependencies:
  - `org.springframework.boot:spring-boot-starter`
  - `org.springframework.boot:spring-boot-starter-json`
  - `org.springframework.ai:spring-ai-starter-model-google-genai`
  - `org.springframework.boot:spring-boot-starter-test` (`scope=test`)
- Plugins: `org.springframework.boot:spring-boot-maven-plugin` and `org.graalvm.buildtools:native-maven-plugin` (for `-Pnative` profile).

In `application.yml`:
- `spring.main.web-application-type: none`
- `spring.main.banner-mode: off`
- `spring.ai.google.genai.api-key: ${GEMINI_API_KEY:}`
- `spring.ai.google.genai.chat.options.model: ${GEMINI_MODEL:gemini-2.5-flash}`
- `factory.cli.enabled: true`

- [ ] **Step 3: Write the bootstrap smoke test `TyroAgentApplicationTest.java`**

```java
@SpringBootTest(properties = {
    "factory.cli.enabled=false",
    "spring.ai.google.genai.api-key=test-key"
})
class TyroAgentApplicationTest {
    @MockitoBean
    ChatModel chatModel;

    @Test
    void contextLoads() {
        assertThat(chatModel).isNotNull();
    }
}
```

- [ ] **Step 4: Run `mvn test` to verify the Maven build and Spring context bootstrap pass**

Run: `mvn test` in `/home/antigravity/Tyro-sc/tyro-agent`
Expected: `BUILD SUCCESS`, `TyroAgentApplicationTest#contextLoads` PASSES.

- [ ] **Step 5: Commit**

```bash
git add .
git commit -m "chore: bootstrap Spring Boot 4.2 + Spring AI 2.1 tyro-agent project"
```

---

### Task 2: Domain Models, CLI Options & GraalVM Runtime Hints

**Files:**
- Create: `src/main/java/sc/tyro/agent/model/DispatchMode.java`
- Create: `src/main/java/sc/tyro/agent/model/UiTestPlan.java`
- Create: `src/main/java/sc/tyro/agent/model/GeneratedTestSuite.java`
- Create: `src/main/java/sc/tyro/agent/config/FactoryOptions.java`
- Create: `src/main/java/sc/tyro/agent/config/FactoryRuntimeHints.java`
- Modify: `src/main/java/sc/tyro/agent/TyroAgentApplication.java` (add `@ImportRuntimeHints(FactoryRuntimeHints.class)`)
- Test: `src/test/java/sc/tyro/agent/config/FactoryOptionsTest.java`
- Test: `src/test/java/sc/tyro/agent/config/FactoryRuntimeHintsTest.java`

**Interfaces:**
- Consumes: Spring Boot `ApplicationArguments`, Spring Framework `RuntimeHintsRegistrar`
- Produces:
  - `DispatchMode` enum: `FILE`, `COMMAND`
  - `UiTestPlan(String featureName, String routeHint, String summary, List<ComponentSpec> components, List<TestScenario> scenarios, List<String> openQuestions)`
    - `ComponentSpec(String name, String tyroType, String labelOrText, String purpose)`
    - `TestScenario(String name, String category, List<String> steps, List<String> assertions)`
  - `GeneratedTestSuite(List<GeneratedFile> files, List<String> assumptions, List<String> verificationChecklist)`
    - `GeneratedFile(String relativePath, String content)`
  - `FactoryOptions(Path inputDir, Path outputDir, String packageName, boolean overwrite, DispatchMode dispatchMode, String dispatchCommand, String provider, String model, boolean dryRun, Path bundleDocsDir)` with `static FactoryOptions from(ApplicationArguments args)`

- [ ] **Step 1: Write failing tests in `FactoryOptionsTest.java` and `FactoryRuntimeHintsTest.java`**

`FactoryOptionsTest`:
- `parsesDefaultsWhenNoArgsProvided()` → `inputDir=/workspace/input`, `outputDir=/workspace/output`, `packageName="sc.tyro.generated"`, `overwrite=false`, `dispatchMode=FILE`, `provider="google-genai"`, `dryRun=false`, `model=null`, `bundleDocsDir=null`.
- `parsesExplicitCliFlags()` → overrides all fields including `--overwrite`, `--dry-run`, `--dispatch=command`, `--dispatch-command="claude -p {{handoffFile}}"`, `--bundle-docs=/tmp/bundles`.
- `failsWhenCommandDispatchMissingCommandTemplate()` → throws `IllegalArgumentException` mentioning `--dispatch-command`.
- `failsOnInvalidPackageName()` → rejects `"123.bad..pkg"` with `IllegalArgumentException`.
- `failsOnUnknownDispatchMode()` → rejects `"webhook"` with `IllegalArgumentException`.

`FactoryRuntimeHintsTest`:
- Verifies `RuntimeHintsPredicates.reflection().onType(...)` matches `UiTestPlan`, `UiTestPlan.ComponentSpec`, `UiTestPlan.TestScenario`, `GeneratedTestSuite`, `GeneratedTestSuite.GeneratedFile`.
- Verifies `RuntimeHintsPredicates.resource().forResource("tyro-knowledge/tyro-dsl-core.md")` and `"prompts/analyze-system.st"` match.

- [ ] **Step 2: Run tests to verify they fail**

Run: `mvn test -Dtest=FactoryOptionsTest,FactoryRuntimeHintsTest`
Expected: FAIL (classes not found).

- [ ] **Step 3: Implement `DispatchMode`, `UiTestPlan`, `GeneratedTestSuite`, `FactoryOptions`, and `FactoryRuntimeHints`**

- Register `@ImportRuntimeHints(FactoryRuntimeHints.class)` on `TyroAgentApplication`.
- Validate Java package syntax in `FactoryOptions.from(...)` (`^[a-zA-Z_][a-zA-Z0-9_]*(\.[a-zA-Z_][a-zA-Z0-9_]*)*$`).

- [ ] **Step 4: Run tests to verify they pass**

Run: `mvn test -Dtest=FactoryOptionsTest,FactoryRuntimeHintsTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/sc/tyro/agent/ src/test/java/sc/tyro/agent/
git commit -m "feat: add domain records, CLI FactoryOptions, and GraalVM runtime hints"
```

---

### Task 3: Workspace Loader (`WorkspaceLoader`)

**Files:**
- Create: `src/main/java/sc/tyro/agent/workspace/WorkspaceInput.java`
- Create: `src/main/java/sc/tyro/agent/workspace/WorkspaceLoader.java`
- Test: `src/test/java/sc/tyro/agent/workspace/WorkspaceLoaderTest.java`

**Interfaces:**
- Consumes: `Path inputDir`, `@Nullable Path extraBundleDocsDir`
- Produces:
  - `WorkspaceInput(List<TextDocument> stories, List<TextDocument> analyses, List<WireframeImage> wireframes, List<TextDocument> bundleDocs)`
    - `TextDocument(String filename, String content)`
    - `WireframeImage(String filename, byte[] bytes, MimeType mimeType)`
  - `WorkspaceLoader.load(Path inputDir, Path extraBundleDocsDir) -> WorkspaceInput`

- [ ] **Step 1: Write failing tests in `WorkspaceLoaderTest.java` (using `@TempDir`)**

- `loadsStoriesAnalysesWireframesAndBundlesInSortedOrder()` — verifies `.md`/`.txt` under `stories/` and `analysis/`, `.png`/`.jpg`/`.webp` under `wireframes/` with exact MIME types (`image/png`, `image/jpeg`, `image/webp`), and `.adoc`/`.md` under `bundles/` + `extraBundleDocsDir`.
- `ignoresDotfilesUnsupportedExtensionsAndBlankFiles()` *(Review Focus)* — places `.DS_Store`, `spec.pdf`, and an empty `blank.md` alongside a valid `login.md`; asserts only `login.md` is loaded.
- `failsWhenInputDirectoryDoesNotExist()` — throws `IllegalArgumentException`.
- `failsWhenNoUsableSpecsOrWireframesFound()` *(Review Focus)* — empty dirs or only dotfiles/unsupported files throws `IllegalArgumentException` with actionable message.

- [ ] **Step 2: Run test to verify it fails**

Run: `mvn test -Dtest=WorkspaceLoaderTest`
Expected: FAIL.

- [ ] **Step 3: Implement `WorkspaceInput` and `WorkspaceLoader`**

- `@Service` bean; deterministic filename sorting (`Comparator.comparing(Path::getFileName)`).
- Supported text extensions: `.md`, `.txt` (and `.adoc` for `bundles/`).
- Supported image extensions: `.png` (`image/png`), `.jpg`/`.jpeg` (`image/jpeg`), `.webp` (`image/webp`).
- Skip hidden files (starting with `.`) and blank text files (`content.isBlank()`).

- [ ] **Step 4: Run test to verify it passes**

Run: `mvn test -Dtest=WorkspaceLoaderTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/sc/tyro/agent/workspace/ src/test/java/sc/tyro/agent/workspace/
git commit -m "feat: add WorkspaceLoader for local stories, analysis, wireframes, and bundles"
```

---

### Task 4: Tyro DSL Knowledge Provider & Prompt Templates

**Files:**
- Create: `src/main/resources/tyro-knowledge/tyro-dsl-core.md`
- Create: `src/main/resources/prompts/analyze-system.st`
- Create: `src/main/resources/prompts/generate-system.st`
- Create: `src/main/java/sc/tyro/agent/knowledge/TyroKnowledgeProvider.java`
- Test: `src/test/java/sc/tyro/agent/knowledge/TyroKnowledgeProviderTest.java`

**Interfaces:**
- Consumes: `List<WorkspaceInput.TextDocument> bundleDocs`
- Produces:
  - `TyroKnowledgeProvider.buildKnowledgeContext(List<WorkspaceInput.TextDocument> bundleDocs) -> String`
  - `TyroKnowledgeProvider.analyzeSystemPrompt() -> String`
  - `TyroKnowledgeProvider.generateSystemPrompt() -> String`

- [ ] **Step 1: Write failing test in `TyroKnowledgeProviderTest.java`**

- `loadsCoreTyroDslReference()` — asserts returned text contains `import static sc.tyro.core.Tyro.*`, `should {`, `heading(`, `field(`, `dropdown(`, `button(`, `@ExtendWith(TyroExtension)`.
- `appendsCustomBundleDocsWhenProvided()` — passes a mock `spartan1.adoc` doc and asserts its filename and contents appear under a `Custom Component Bundles` section.
- `loadsSystemPromptsFromClasspath()` — asserts `analyzeSystemPrompt()` and `generateSystemPrompt()` are non-blank.

- [ ] **Step 2: Run test to verify it fails**

Run: `mvn test -Dtest=TyroKnowledgeProviderTest`
Expected: FAIL.

- [ ] **Step 3: Author `tyro-dsl-core.md`, `analyze-system.st`, `generate-system.st`, and `TyroKnowledgeProvider`**

- Distill `tyro-dsl-core.md` directly from `/home/antigravity/Tyro-sc/documentation/src/docs/asciidoc/` (`html5-core.adoc`, `finding_components.adoc`, `interacting_with_components.adoc`, `assertions_and_matchers.adoc`) and `/home/antigravity/Tyro-sc/tyro-starters/junit6-webdrivermanager/src/test/groovy/sc/tyro/starter/junit6/LoginPageTest.groovy`.
- Explicitly forbid raw Selenium/WebDriver imports (`org.openqa.selenium`, `By.xpath`, `driver.findElement`) in `generate-system.st`.

- [ ] **Step 4: Run test to verify it passes**

Run: `mvn test -Dtest=TyroKnowledgeProviderTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add src/main/resources/ src/main/java/sc/tyro/agent/knowledge/ src/test/java/sc/tyro/agent/knowledge/
git commit -m "feat: add embedded Tyro DSL knowledge provider and prompt templates"
```

---

### Task 5: `ChatClientFactory`, `AnalyzeStage`, `GenerateStage`, and `StaticGuardrail`

**Files:**
- Create: `src/main/java/sc/tyro/agent/ai/ChatClientFactory.java`
- Create: `src/main/java/sc/tyro/agent/pipeline/AnalyzeStage.java`
- Create: `src/main/java/sc/tyro/agent/pipeline/GenerateStage.java`
- Create: `src/main/java/sc/tyro/agent/pipeline/StaticGuardrail.java`
- Test: `src/test/java/sc/tyro/agent/ai/ChatClientFactoryTest.java`
- Test: `src/test/java/sc/tyro/agent/pipeline/AnalyzeStageTest.java`
- Test: `src/test/java/sc/tyro/agent/pipeline/GenerateStageTest.java`
- Test: `src/test/java/sc/tyro/agent/pipeline/StaticGuardrailTest.java`

**Interfaces:**
- Consumes: Spring AI `ChatModel`, `WorkspaceInput`, `TyroKnowledgeProvider`, `UiTestPlan`, `GeneratedTestSuite`
- Produces:
  - `ChatClientFactory.create(String provider, @Nullable String modelOverride) -> ChatClient`
  - `AnalyzeStage.analyze(ChatClient client, WorkspaceInput input, String tyroKnowledge) -> UiTestPlan`
  - `GenerateStage.generate(ChatClient client, UiTestPlan plan, String tyroKnowledge, String packageName, List<String> repairViolations) -> GeneratedTestSuite`
  - `StaticGuardrail.validate(GeneratedTestSuite suite) -> List<String>` (empty list = valid)

- [ ] **Step 1: Write failing unit tests for all four classes**

- `ChatClientFactoryTest`: resolves `"google-genai"` to the registered `ChatModel`; throws `IllegalArgumentException` listing supported providers on unknown provider; applies `modelOverride` via `ChatOptions.builder().model(modelOverride).build()` when non-blank.
- `AnalyzeStageTest`: uses a fake/stub `ChatModel` returning valid JSON for `UiTestPlan`; verifies wireframe `Media` attachments are included in the `Prompt`'s `UserMessage` and structured `UiTestPlan` is deserialized.
- `GenerateStageTest`: uses a fake/stub `ChatModel` returning valid JSON for `GeneratedTestSuite`; verifies `packageName` and `repairViolations` (when non-empty) appear in the prompt sent to `ChatModel`.
- `StaticGuardrailTest`:
  - Accepts clean Tyro JUnit 6 Groovy test importing `sc.tyro.core.Tyro.*`.
  - Rejects `org.openqa.selenium`, `By.xpath(`, `By.cssSelector(`, `driver.findElement(`.
  - Rejects `*Test.groovy` missing `sc.tyro.core.Tyro` import.
  - *(Review Focus)* Rejects empty `files` list and non-`.groovy` filenames (e.g., `LoginTest.java`).

- [ ] **Step 2: Run tests to verify they fail**

Run: `mvn test -Dtest=ChatClientFactoryTest,AnalyzeStageTest,GenerateStageTest,StaticGuardrailTest`
Expected: FAIL.

- [ ] **Step 3: Implement `ChatClientFactory`, `AnalyzeStage`, `GenerateStage`, and `StaticGuardrail`**

- `ChatClientFactory` accepts a `Map<String, ChatModel>` (or wraps the auto-configured `ChatModel` under `"google-genai"` via a `@Configuration` bean) so adding Anthropic/OpenAI/Ollama later only registers new map entries.
- `AnalyzeStage` attaches each `WireframeImage` as `new Media(img.mimeType(), new ByteArrayResource(img.bytes()))` on the `UserMessage` and calls `.entity(UiTestPlan.class)`.
- `GenerateStage` serializes `UiTestPlan` via Jackson 3 `ObjectMapper` into the user prompt and calls `.entity(GeneratedTestSuite.class)`.

- [ ] **Step 4: Run tests to verify they pass**

Run: `mvn test -Dtest=ChatClientFactoryTest,AnalyzeStageTest,GenerateStageTest,StaticGuardrailTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/sc/tyro/agent/ai/ src/main/java/sc/tyro/agent/pipeline/ src/test/java/sc/tyro/agent/ai/ src/test/java/sc/tyro/agent/pipeline/
git commit -m "feat: add ChatClientFactory, AnalyzeStage, GenerateStage, and StaticGuardrail"
```

---

### Task 6: `ArtifactWriter` & `AgentDispatcher` SPI

**Files:**
- Create: `src/main/java/sc/tyro/agent/output/ArtifactWriter.java`
- Create: `src/main/java/sc/tyro/agent/dispatch/AgentDispatcher.java`
- Create: `src/main/java/sc/tyro/agent/dispatch/DispatchRequest.java`
- Create: `src/main/java/sc/tyro/agent/dispatch/DispatchResult.java`
- Create: `src/main/java/sc/tyro/agent/dispatch/FileHandoffDispatcher.java`
- Create: `src/main/java/sc/tyro/agent/dispatch/CommandAgentDispatcher.java`
- Test: `src/test/java/sc/tyro/agent/output/ArtifactWriterTest.java`
- Test: `src/test/java/sc/tyro/agent/dispatch/CommandAgentDispatcherTest.java`

**Interfaces:**
- Consumes: `UiTestPlan`, `GeneratedTestSuite`, `FactoryOptions`, Jackson 3 `ObjectMapper`
- Produces:
  - `ArtifactWriter.writePlanOnly(Path outputDir, UiTestPlan plan) -> Path` (writes `.tyro-factory/test-plan.json`)
  - `ArtifactWriter.writeAll(Path outputDir, String packageName, boolean overwrite, UiTestPlan plan, GeneratedTestSuite suite, List<String> guardrailWarnings) -> WrittenArtifacts(List<Path> testFiles, Path planFile, Path handoffFile, Path manifestFile)`
  - `AgentDispatcher` interface: `DispatchMode mode()`, `DispatchResult dispatch(DispatchRequest request)`
  - `DispatchRequest(Path outputDir, Path handoffFile, Path manifestFile, List<Path> testFiles, @Nullable String commandTemplate)`
  - `DispatchResult(boolean success, int exitCode, String message)`

- [ ] **Step 1: Write failing tests in `ArtifactWriterTest.java` and `CommandAgentDispatcherTest.java`**

`ArtifactWriterTest`:
- `writesGroovyTestsUnderPackageDirAndMetadataUnderDotTyroFactory()` — checks `<output>/src/test/groovy/com/acme/ui/LoginTest.groovy`, `.tyro-factory/test-plan.json`, `.tyro-factory/handoff.md` (includes assumptions, checklist, guardrail warnings), and `.tyro-factory/manifest.json`.
- `rejectsPathTraversalInRelativePath()` *(Review Focus)* — rejects `../../evil.groovy` and `/tmp/evil.groovy` with `IllegalArgumentException` without writing any file.
- `failsAllOrNothingWhenSecondFileCollidesAndOverwriteIsFalse()` *(Review Focus)* — pre-creates the 2nd test file, asserts `IllegalStateException` is thrown AND the 1st test file was NOT created.
- `overwritesExistingTestFileWhenOverwriteIsTrue()` — succeeds and updates file content.
- `writePlanOnlyWritesOnlyTestPlanJson()` — verifies `.tyro-factory/test-plan.json` exists and `src/` was not created.

`CommandAgentDispatcherTest`:
- `executesCommandTemplateWithPlaceholdersInOutputDir()` — runs `sh -c "cat {{handoffFile}}"` (or `echo {{handoffFile}}`) and asserts `success=true`, `exitCode=0`.
- `returnsFailureResultOnNonZeroExitCode()` — runs `sh -c "exit 42"` and asserts `success=false`, `exitCode=42`.

- [ ] **Step 2: Run tests to verify they fail**

Run: `mvn test -Dtest=ArtifactWriterTest,CommandAgentDispatcherTest`
Expected: FAIL.

- [ ] **Step 3: Implement `ArtifactWriter`, `AgentDispatcher`, `FileHandoffDispatcher`, and `CommandAgentDispatcher`**

- In `ArtifactWriter`: resolve every target path against `packageDir.toAbsolutePath().normalize()`, verify `target.startsWith(packageDir)`, and check all collisions before writing a single byte.
- In `CommandAgentDispatcher`: substitute `{{handoffFile}}`, `{{outputDir}}`, `{{manifestFile}}`, run via `ProcessBuilder("sh", "-c", resolvedCommand)` with `directory(request.outputDir().toFile())`, `redirectErrorStream(true)`.

- [ ] **Step 4: Run tests to verify they pass**

Run: `mvn test -Dtest=ArtifactWriterTest,CommandAgentDispatcherTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/sc/tyro/agent/output/ src/main/java/sc/tyro/agent/dispatch/ src/test/java/sc/tyro/agent/output/ src/test/java/sc/tyro/agent/dispatch/
git commit -m "feat: add ArtifactWriter and pluggable AgentDispatcher SPI"
```

---

### Task 7: `FactoryOrchestrator` & CLI `FactoryCliRunner`

**Files:**
- Create: `src/main/java/sc/tyro/agent/orchestrator/FactoryOrchestrator.java`
- Create: `src/main/java/sc/tyro/agent/orchestrator/FactoryRunResult.java`
- Create: `src/main/java/sc/tyro/agent/cli/FactoryCliRunner.java`
- Test: `src/test/java/sc/tyro/agent/orchestrator/FactoryOrchestratorTest.java`
- Test: `src/test/java/sc/tyro/agent/cli/FactoryCliRunnerTest.java`

**Interfaces:**
- Consumes: `WorkspaceLoader`, `TyroKnowledgeProvider`, `ChatClientFactory`, `AnalyzeStage`, `GenerateStage`, `StaticGuardrail`, `ArtifactWriter`, `List<AgentDispatcher>`
- Produces:
  - `FactoryOrchestrator.run(FactoryOptions options) -> FactoryRunResult(UiTestPlan plan, List<Path> generatedFiles, List<String> guardrailWarnings, DispatchResult dispatchResult)`
  - `FactoryCliRunner` implementing `ApplicationRunner` and `ExitCodeGenerator`, gated by `@ConditionalOnProperty(name = "factory.cli.enabled", havingValue = "true", matchIfMissing = true)`.

- [ ] **Step 1: Write failing tests in `FactoryOrchestratorTest.java` and `FactoryCliRunnerTest.java`**

`FactoryOrchestratorTest`:
- `runsFullPipelineAndDispatchesOnCleanGeneration()` — verifies `AnalyzeStage` → `GenerateStage` (called once) → `ArtifactWriter` → `AgentDispatcher`.
- `retriesGenerationOnceWhenGuardrailFindsViolations()` — first `GenerateStage` returns Selenium leak, second returns clean Tyro test; asserts `GenerateStage` called twice and `guardrailWarnings` is empty.
- `recordsWarningsWhenGuardrailViolationsPersistAfterRetry()` — both attempts violate guardrail; asserts `GenerateStage` called at most twice and `guardrailWarnings` passed to `ArtifactWriter`.
- `dryRunStopsAfterAnalyzeStageAndWritesPlanOnly()` — verifies `GenerateStage` and `AgentDispatcher` are never called.

`FactoryCliRunnerTest`:
- `failsFastWithActionableMessageWhenGeminiApiKeyMissing()` *(Review Focus)* — when `provider=google-genai` and `spring.ai.google.genai.api-key` is blank, sets non-zero exit code without invoking `FactoryOrchestrator`.
- `delegatesParsedOptionsToOrchestratorAndSetsExitCode()` — sets exit code `0` on success, `1` on dispatch failure.

- [ ] **Step 2: Run tests to verify they fail**

Run: `mvn test -Dtest=FactoryOrchestratorTest,FactoryCliRunnerTest`
Expected: FAIL.

- [ ] **Step 3: Implement `FactoryOrchestrator`, `FactoryRunResult`, and `FactoryCliRunner`**

- `FactoryOrchestrator` indexes `List<AgentDispatcher>` by `DispatchMode` in constructor.
- `FactoryCliRunner` validates non-blank API key for `google-genai` before calling `FactoryOrchestrator.run(options)` and catches errors cleanly to print a concise summary and set `exitCode = 1`.

- [ ] **Step 4: Run full test suite**

Run: `mvn test`
Expected: All unit tests PASS.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/sc/tyro/agent/orchestrator/ src/main/java/sc/tyro/agent/cli/ src/test/java/sc/tyro/agent/orchestrator/ src/test/java/sc/tyro/agent/cli/
git commit -m "feat: add FactoryOrchestrator and CLI ApplicationRunner"
```

---

### Task 8: GraalVM Native Image, Multi-Stage Docker Packaging & README

**Files:**
- Create: `Dockerfile`
- Create: `.dockerignore`
- Create: `README.md`

**Interfaces:**
- Consumes: Complete Maven project from Tasks 1–7
- Produces: Reproducible GraalVM native executable Docker image (`tyro-agent:local`) and user-facing `README.md`.

- [ ] **Step 1: Create `.dockerignore` and multi-stage `Dockerfile`**

`Dockerfile`:
- Stage 1 (`builder`): `FROM ghcr.io/graalvm/native-image-community:21` (with Maven installed or using Maven wrapper `./mvnw`), runs `mvn -Pnative -DskipTests native:compile` to produce `/build/target/tyro-agent`.
- Stage 2 (`runtime`): `FROM debian:bookworm-slim`, installs `ca-certificates`, creates non-root user `agent`, copies `/build/target/tyro-agent` to `/app/tyro-agent`, sets `WORKDIR /workspace`, `USER agent`, `ENTRYPOINT ["/app/tyro-agent"]`.

- [ ] **Step 2: Write `README.md`**

Document:
- Input folder layout (`stories/`, `analysis/`, `wireframes/`, optional `bundles/`).
- Output layout (`src/test/groovy/<pkg>/` + `.tyro-factory/handoff.md`, `test-plan.json`, `manifest.json`).
- Running locally (`mvn spring-boot:run`) and via Docker (`docker run --rm -e GEMINI_API_KEY=... -v "$PWD":/workspace tyro-agent --input=/workspace/input --output=/workspace/output`).
- `--dispatch=command`, `--dry-run`, `--overwrite`, `--model`, and Phase 2 MCP roadmap.

- [ ] **Step 3: Run full Maven verification (`mvn clean verify`) and Docker native build verification**

Run: `mvn clean verify` (must pass 100% of tests + Spring AOT check `mvn -Pnative -DskipTests process-aot`).
If Docker daemon can build `docker build -t tyro-agent:local .`, run it and verify `docker run --rm tyro-agent:local --help` (or missing-key fast-fail) starts in <200ms.

- [ ] **Step 4: Commit and push to `Tyro-sc/tyro-agent`**

```bash
git add Dockerfile .dockerignore README.md
git commit -m "chore: add GraalVM native Dockerfile and documentation"
git push -u origin main
```
