# Custom Annotation-Driven Task Execution Engine & IoC Container Wrapper

![Java CI](https://github.com/Rubini-0729/Build-a-custom-annotation-driven-task-execution-engine-and-IOC-container-wrapper-/actions/workflows/ci.yml/badge.svg)
![Java](https://img.shields.io/badge/Java-17%20%7C%2021-orange)
![Spring](https://img.shields.io/badge/Spring%20IoC%2FDI-6.1.14-6DB33F)
![Core](https://img.shields.io/badge/Core%20Java%20Mode-Zero%20External%20Dependencies-blue)

**Assessment Work (21-12-26)** — A custom **annotation-driven task execution engine** paired with a **unified IoC container wrapper** supporting both a pure **Core Java Reflection Mini-IoC container** and **Spring Framework (`AnnotationConfigApplicationContext`)**, plus a live **zero-dependency Web Dashboard**.

---

## Live Working Model (Web Dashboard)

![Task Execution Engine & IoC Container Dashboard](docs/dashboard-screenshot.png)

> Run the dashboard locally and open **http://localhost:8080** in Chrome to visualize the dependency DAG, trigger all tasks / groups / individual tasks, inspect IoC container beans, watch live telemetry events, and check `AuditService` lifecycle hooks.

---

## Purpose of This Project

In real-world backend systems (ETL pipelines, order workflows, batch jobs), manually writing `new Service()`, spawning threads, ordering dependencies, retrying transient errors, enforcing timeouts, and logging start/end hooks creates tightly coupled, repetitive code.

This project solves that by separating **what** a task does from **how** its dependencies are wired and **how** it is executed:

1. **Inversion of Control (IoC) & Dependency Injection (DI):** A container instantiates beans, resolves dependencies, prevents circular references, and manages `@InitMethod` / `@DestroyMethod` (or `@PostConstruct` / `@PreDestroy`) lifecycles.
2. **Container-Agnostic Wrapper (`ContainerWrapper`):** Both `CustomIoCContainer` (Core Java) and `SpringContainerWrapper` (Spring) implement the exact same interface so the task engine works identically on either container.
3. **Declarative Task Execution:** Developers annotate methods with `@Task(...)` to get DAG ordering, priority scheduling, parallel async execution, automatic retries, timeouts, cascading skips, shared context propagation, and audit hooks automatically.

---

## Working Architecture

```mermaid
flowchart TD
    subgraph Annotations["1. Custom Annotations"]
        A1["@ManagedBean / @Component"]
        A2["@Inject / @Autowired + @Qualifier"]
        A3["@TaskComponent & @Task"]
        A4["@BeforeTask / @AfterTask / @OnTaskError"]
    end

    subgraph IoC["2. Unified IoC Container Wrapper"]
        CW["ContainerWrapper Interface"]
        CC["CustomIoCContainer (Core Java Reflection DI)"]
        SC["SpringContainerWrapper (AnnotationConfigApplicationContext)"]
        BPP["TaskEngineBeanPostProcessor"]
        CW --> CC
        CW --> SC
        SC --> BPP
    end

    subgraph Engine["3. Task Discovery & Execution Engine"]
        TR["TaskRegistry (Scanner + Kahn DAG Sort + Cycle Check)"]
        TE["TaskExecutionEngine (Waves, Async Pool, Retry, Timeout)"]
        CTX["TaskExecutionContext (Shared Attributes)"]
        LIS["TaskExecutionListener (Telemetry & Audit)"]
        TR --> TE
        TE --> CTX
        TE --> LIS
    end

    subgraph UI["4. Interfaces"]
        CLI["CoreJavaApp / SpringApp (Console)"]
        WEB["WebDashboardServer (JDK HttpServer + SVG DAG UI)"]
    end

    Annotations --> IoC
    CC --> TR
    BPP --> TR
    TE --> CLI
    TE --> WEB
```

### Execution Lifecycle Sequence

```mermaid
sequenceDiagram
    participant App as App / Web Dashboard
    participant IoC as ContainerWrapper (Core / Spring)
    participant Reg as TaskRegistry
    participant Eng as TaskExecutionEngine
    participant Task as @Task Method + Hooks

    App->>IoC: Scan & initialize singleton beans
    IoC-->>IoC: Inject constructor / field / setter deps
    App->>Reg: discoverFromContainer(wrapper)
    Reg-->>Reg: Validate missing deps & detect cycles
    App->>Eng: executeAll() / executeGroup() / executeTask()
    loop For each topological wave (sorted by priority)
        Eng->>Task: @BeforeTask hook
        Eng->>Task: Execute sync or async (with retry & timeout guard)
        Eng->>Task: @AfterTask hook (or @OnTaskError on final failure)
        Eng-->>App: Emit TaskResult & telemetry event
    end
    App->>IoC: close() → invoke @DestroyMethod / @PreDestroy
```

---

## Core Java vs Spring IoC/DI Wrapper

| Capability | `CustomIoCContainer` (Core Java) | `SpringContainerWrapper` (Spring) |
|---|---|---|
| Underlying container | Custom reflection container (zero deps) | Spring `AnnotationConfigApplicationContext` |
| Shared abstraction | Implements `ContainerWrapper` | Implements `ContainerWrapper` |
| Bean registration | `@ManagedBean`, `@TaskComponent`, `scan()` | `@Component`, `@Bean`, `@ComponentScan` |
| Dependency injection | `@Inject` (constructor, field, setter) | `@Autowired` (constructor, field, setter) |
| Disambiguation | `@QualifierName("...")` | `@Qualifier("...")` |
| Scopes | `SINGLETON` / `PROTOTYPE` | Spring Scopes |
| Lifecycle hooks | `@InitMethod` / `@DestroyMethod` | `@PostConstruct` / `@PreDestroy` |
| Task discovery | `TaskRegistry.discoverFromContainer()` | Automatic via `TaskEngineBeanPostProcessor` |

---

## Built-in Sample Workflow

### Data Pipeline (`pipeline` group)
```text
fetchData (CRITICAL, retries=2, retryDelayMs=50)
  │  fails attempt #1 → waits 50ms → succeeds attempt #2 (puts recordCount=250 in context)
  ├──► validateData (HIGH, async=true)  ──┐   run concurrently on
  └──► enrichData   (HIGH, async=true)  ──┤   task-worker threads
                                          ▼
                                   publishSummary (NORMAL)
                                     reads recordCount & region from context
                                     alerts via injected Email & SMS beans
```

### Reporting (`reporting` group)
- `generateReport` (`LOW`) → `SUCCESS` (`report-2026-12-21.pdf`)
- `slowExport` (`timeoutMs=80`) → `TIMED_OUT`
- `archiveExport` (`dependsOn = {"slowExport"}`) → automatically `SKIPPED`
- `legacyCleanup` (`enabled = false`) → automatically `SKIPPED`

---

## Custom Annotations Reference

| Annotation | Target | Description |
|---|---|---|
| `@ManagedBean` | Type | Registers a bean in `CustomIoCContainer` with optional name & `BeanScope` |
| `@TaskComponent` | Type | Marks a class declaring executable `@Task` methods under a logical `group` |
| `@Task` | Method | Declares `name`, `description`, `priority`, `async`, `retries`, `retryDelayMs`, `timeoutMs`, `dependsOn`, `enabled` |
| `@Inject` | Constructor / Field / Method | Core Java DI injection (`required = true/false`) |
| `@QualifierName` | Field / Param / Method / Type | Resolves ambiguity when multiple beans implement one interface |
| `@BeforeTask` / `@AfterTask` / `@OnTaskError` | Method | Lifecycle hooks attached per task or across the entire component |
| `@InitMethod` / `@DestroyMethod` | Method | Container startup & shutdown callbacks |

---

## Project Structure

```text
task-execution-engine/
├── .github/
│   └── workflows/
│       └── ci.yml                 # GitHub Actions CI (Core Java JDK 17/21 + Maven Spring build)
├── docs/
│   └── dashboard-screenshot.png   # Live working web dashboard screenshot
├── pom.xml                        # Maven configuration (Spring Context 6.1.14 + JUnit 5)
├── .gitignore
├── README.md
└── src/
    ├── main/
    │   ├── java/com/assessment/engine/
    │   │   ├── annotation/        # Custom annotations & BeanScope enum
    │   │   ├── ioc/               # ContainerWrapper, BeanDefinition, CustomIoCContainer, IoCException
    │   │   ├── model/             # TaskDefinition, TaskExecutionContext, TaskResult, TaskStatus, TaskPriority
    │   │   ├── core/              # TaskRegistry, TaskExecutionEngine, listeners, TaskEngineException
    │   │   ├── demo/              # AuditService, Notifiers, DataPipelineTasks, ReportingTasks, CoreJavaApp
    │   │   ├── spring/            # SpringContainerWrapper, BeanPostProcessor, AutoConfig, SpringOrderTasks, SpringApp
    │   │   └── web/               # WebDashboardServer (JDK built-in HttpServer)
    │   └── resources/
    │       └── web/
    │           └── index.html     # Zero-CDN interactive SVG DAG & telemetry dashboard
    └── test/java/com/assessment/engine/
        ├── CoreEngineTestRunner.java           # Zero-dependency 10-test Core Java suite
        └── SpringContainerIntegrationTest.java # JUnit 5 Spring IoC/DI integration test
```

---

## How to Run (Step-by-Step)

### Option A — Interactive Web Dashboard (Chrome)
Requires only **JDK 17+** (no Maven or internet needed):

```powershell
# 1. Compile Core Java engine + Web Dashboard
New-Item -ItemType Directory -Force -Path out\web | Out-Null
Copy-Item -Force src\main\resources\web\index.html out\web\index.html
$sources = Get-ChildItem -Path src/main/java -Recurse -Filter *.java |
    Where-Object { $_.FullName -notmatch "\\spring\\" } |
    ForEach-Object { $_.FullName }
javac --release 17 -d out $sources

# 2. Start the dashboard server
java -cp out com.assessment.engine.web.WebDashboardServer 8080
```
Then open **http://localhost:8080** in Chrome and click **Run All Tasks**.

### Option B — Core Java Console Demo & Tests
```powershell
# Run the console demo
java -cp out com.assessment.engine.demo.CoreJavaApp

# Compile and run the 10-test Core Java verification suite
javac --release 17 -cp out -d out src/test/java/com/assessment/engine/CoreEngineTestRunner.java
java -cp out com.assessment.engine.CoreEngineTestRunner
```

### Option C — Full Maven Build with Spring IoC / DI
```bash
# Run both Core Java and Spring JUnit 5 integration tests
mvn test

# Run the Spring IoC/DI demo application
mvn compile exec:java
```

---

## GitHub Actions CI Workflow

Every `push` or `pull_request` to `main` / `master` automatically runs [`.github/workflows/ci.yml`](.github/workflows/ci.yml):
1. **`core-java-tests` (Matrix: JDK 17 & JDK 21)** — compiles the Core Java engine, Web Dashboard, and test runner; runs all 10 assertions (`CoreEngineTestRunner`); smoke-tests `CoreJavaApp`.
2. **`maven-spring-build` (JDK 21)** — runs `mvn -B test` to compile the Spring IoC/DI wrapper and execute `SpringContainerIntegrationTest`.

You can view live workflow runs anytime under the **Actions** tab of this GitHub repository.
