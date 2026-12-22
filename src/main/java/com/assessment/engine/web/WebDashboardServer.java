package com.assessment.engine.web;

import com.assessment.engine.core.TaskExecutionEngine;
import com.assessment.engine.core.TaskExecutionListener;
import com.assessment.engine.core.TaskRegistry;
import com.assessment.engine.demo.AuditService;
import com.assessment.engine.ioc.CustomIoCContainer;
import com.assessment.engine.model.TaskDefinition;
import com.assessment.engine.model.TaskResult;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/**
 * Lightweight zero-dependency web dashboard powered by JDK's built-in {@link HttpServer}.
 * Exposes REST endpoints for inspecting IoC beans, task DAG definitions, triggering
 * executions, and viewing results, audit entries, and live telemetry events in Chrome.
 */
public class WebDashboardServer {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
            .withZone(ZoneId.systemDefault());

    private final int port;
    private final CustomIoCContainer container;
    private final TaskRegistry registry;
    private final TaskExecutionEngine engine;
    private final AuditService auditService;
    private final List<String> eventLog = new CopyOnWriteArrayList<>();
    private volatile Map<String, TaskResult> latestResults = new LinkedHashMap<>();
    private volatile boolean runningExecution = false;
    private HttpServer server;

    public WebDashboardServer(int port) {
        this.port = port;
        this.container = new CustomIoCContainer("com.assessment.engine.demo");
        this.container.initializeSingletons();
        this.auditService = container.getBean(AuditService.class);
        this.registry = new TaskRegistry();
        this.registry.discoverFromContainer(container);
        this.engine = new TaskExecutionEngine(registry);
        this.engine.addListener(new DashboardEventListener());
        recordEvent("SYSTEM", "Initialized " + container.getContainerType()
                + " with " + container.getBeanNames().size() + " beans and "
                + registry.size() + " discovered tasks.");
    }

    public void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/", this::handleIndex);
        server.createContext("/api/state", this::handleState);
        server.createContext("/api/run", this::handleRun);
        server.createContext("/api/reset", this::handleReset);
        server.setExecutor(Executors.newFixedThreadPool(4));
        server.start();
        System.out.printf("Dashboard running at http://localhost:%d/%n", port);
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
        }
        engine.close();
        container.close();
    }

    private void handleIndex(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        if (!"/".equals(path) && !"/index.html".equals(path)) {
            sendJson(exchange, 404, "{\"error\":\"Not found\"}");
            return;
        }
        byte[] html = loadIndexHtml();
        exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(200, html.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(html);
        }
    }

    private byte[] loadIndexHtml() throws IOException {
        try (InputStream in = WebDashboardServer.class.getResourceAsStream("/web/index.html")) {
            if (in != null) {
                return in.readAllBytes();
            }
        }
        Path fallback = Path.of("src/main/resources/web/index.html");
        if (Files.exists(fallback)) {
            return Files.readAllBytes(fallback);
        }
        return "<h1>Dashboard HTML not found</h1>".getBytes(StandardCharsets.UTF_8);
    }

    private void handleState(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }
        sendJson(exchange, 200, buildStateJson());
    }

    private void handleRun(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }

        if (runningExecution) {
            sendJson(exchange, 409, "{\"error\":\"An execution is already running\"}");
            return;
        }

        Map<String, String> params = parseQuery(exchange.getRequestURI().getRawQuery());
        String mode = params.getOrDefault("mode", "all");
        String target = params.getOrDefault("target", "");

        runningExecution = true;
        try {
            Map<String, TaskResult> runResults;
            if ("group".equalsIgnoreCase(mode) && !target.isBlank()) {
                recordEvent("EXEC", "Running task group '" + target + "'");
                runResults = engine.executeGroup(target);
            } else if ("task".equalsIgnoreCase(mode) && !target.isBlank()) {
                recordEvent("EXEC", "Running single task '" + target + "' (with transitive dependencies)");
                runResults = engine.executeTask(target);
            } else {
                recordEvent("EXEC", "Running all " + registry.size() + " tasks");
                runResults = engine.executeAll();
            }

            Map<String, TaskResult> merged = new LinkedHashMap<>(latestResults);
            merged.putAll(runResults);
            latestResults = merged;

            recordEvent("EXEC", "Completed run (" + runResults.size() + " task(s) processed).");
            sendJson(exchange, 200, buildStateJson());
        } catch (Exception e) {
            recordEvent("ERROR", "Execution failed: " + e.getMessage());
            sendJson(exchange, 400, "{\"error\":" + jsonString(e.getMessage()) + "}");
        } finally {
            runningExecution = false;
        }
    }

    private void handleReset(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }
        latestResults = new LinkedHashMap<>();
        eventLog.clear();
        recordEvent("SYSTEM", "Cleared previous execution results and console events.");
        sendJson(exchange, 200, buildStateJson());
    }

    private String buildStateJson() {
        StringBuilder sb = new StringBuilder();
        sb.append('{');
        sb.append("\"containerType\":").append(jsonString(container.getContainerType())).append(',');
        sb.append("\"running\":").append(runningExecution).append(',');

        // Beans
        sb.append("\"beans\":[");
        List<String> summaries = container.getBeanDefinitionsSummary();
        for (int i = 0; i < summaries.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(jsonString(summaries.get(i)));
        }
        sb.append("],");

        // Tasks (topologically ordered)
        List<TaskDefinition> ordered = registry.resolveExecutionOrder();
        sb.append("\"tasks\":[");
        for (int i = 0; i < ordered.size(); i++) {
            TaskDefinition t = ordered.get(i);
            if (i > 0) sb.append(',');
            sb.append('{');
            sb.append("\"name\":").append(jsonString(t.getName())).append(',');
            sb.append("\"description\":").append(jsonString(t.getDescription())).append(',');
            sb.append("\"group\":").append(jsonString(t.getGroup())).append(',');
            sb.append("\"priority\":").append(jsonString(t.getPriority().name())).append(',');
            sb.append("\"async\":").append(t.isAsync()).append(',');
            sb.append("\"retries\":").append(t.getRetries()).append(',');
            sb.append("\"retryDelayMs\":").append(t.getRetryDelayMs()).append(',');
            sb.append("\"timeoutMs\":").append(t.getTimeoutMs()).append(',');
            sb.append("\"enabled\":").append(t.isEnabled()).append(',');
            sb.append("\"dependencies\":[");
            List<String> deps = t.getDependencies();
            for (int d = 0; d < deps.size(); d++) {
                if (d > 0) sb.append(',');
                sb.append(jsonString(deps.get(d)));
            }
            sb.append("],");

            TaskResult r = latestResults.get(t.getName());
            if (r == null) {
                sb.append("\"result\":null");
            } else {
                sb.append("\"result\":{");
                sb.append("\"status\":").append(jsonString(r.getStatus().name())).append(',');
                sb.append("\"attempts\":").append(r.getAttempts()).append(',');
                sb.append("\"durationMs\":").append(r.getDurationMs()).append(',');
                sb.append("\"threadName\":").append(jsonString(r.getThreadName())).append(',');
                sb.append("\"returnValue\":").append(r.getReturnValue() != null ? jsonString(String.valueOf(r.getReturnValue())) : "null").append(',');
                sb.append("\"error\":").append(r.getError() != null ? jsonString(r.getError().getClass().getSimpleName() + ": " + r.getError().getMessage()) : "null");
                sb.append('}');
            }
            sb.append('}');
        }
        sb.append("],");

        // Audit entries
        List<String> auditEntries = auditService.getEntries();
        sb.append("\"auditEntries\":[");
        for (int i = 0; i < auditEntries.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(jsonString(auditEntries.get(i)));
        }
        sb.append("],");

        // Event log (most recent last, capped at 100)
        List<String> eventsSnapshot = new ArrayList<>(eventLog);
        int start = Math.max(0, eventsSnapshot.size() - 100);
        sb.append("\"events\":[");
        for (int i = start; i < eventsSnapshot.size(); i++) {
            if (i > start) sb.append(',');
            sb.append(jsonString(eventsSnapshot.get(i)));
        }
        sb.append(']');

        sb.append('}');
        return sb.toString();
    }

    private void recordEvent(String level, String message) {
        String ts = TIME_FMT.format(Instant.now());
        eventLog.add(String.format("[%s] [%-8s] %s", ts, level, message));
    }

    private void sendJson(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private Map<String, String> parseQuery(String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return Collections.emptyMap();
        }
        Map<String, String> map = new LinkedHashMap<>();
        for (String pair : rawQuery.split("&")) {
            int idx = pair.indexOf('=');
            if (idx > 0) {
                String k = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8);
                String v = URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8);
                map.put(k, v);
            }
        }
        return map;
    }

    private static String jsonString(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    private final class DashboardEventListener implements TaskExecutionListener {
        @Override
        public void onTaskStarted(TaskDefinition task, int attempt) {
            recordEvent("START", task.getName() + " (attempt #" + attempt
                    + ", priority=" + task.getPriority() + ", thread=" + Thread.currentThread().getName() + ")");
        }

        @Override
        public void onTaskRetrying(TaskDefinition task, int failedAttempt, Throwable error, long delayMs) {
            recordEvent("RETRY", task.getName() + " attempt #" + failedAttempt + " failed: "
                    + error.getMessage() + " — retrying in " + delayMs + "ms");
        }

        @Override
        public void onTaskCompleted(TaskDefinition task, TaskResult result) {
            recordEvent(result.getStatus().name(), task.getName() + " finished in "
                    + result.getDurationMs() + "ms (attempts=" + result.getAttempts() + ")"
                    + (result.getReturnValue() != null ? " -> " + result.getReturnValue() : ""));
        }

        @Override
        public void onTaskSkipped(TaskDefinition task, String reason) {
            recordEvent("SKIPPED", task.getName() + " — " + reason);
        }
    }

    public static void main(String[] args) throws IOException {
        int port = 8080;
        if (args.length > 0) {
            try {
                port = Integer.parseInt(args[0]);
            } catch (NumberFormatException ignored) {}
        }
        WebDashboardServer dashboard = new WebDashboardServer(port);
        dashboard.start();
        Runtime.getRuntime().addShutdownHook(new Thread(dashboard::stop));
    }
}
