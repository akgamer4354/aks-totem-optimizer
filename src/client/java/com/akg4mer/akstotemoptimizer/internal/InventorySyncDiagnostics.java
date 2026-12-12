package com.akg4mer.akstotemoptimizer.internal;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;

public final class InventorySyncDiagnostics {
    private static final int EVENT_CAPACITY = 256;
    private static final long REPORT_INTERVAL_NANOS = 2_000_000_000L;
    private static final String[] EVENTS = new String[EVENT_CAPACITY];

    private static int nextEvent;
    private static int eventCount;
    private static long lastReportNanos;
    private static boolean reportPending;
    private static long pendingTick;
    private static String pendingReason;

    private InventorySyncDiagnostics() {
    }

    public static synchronized void record(long tick, String event, String details) {
        EVENTS[nextEvent] = tick + "t | " + event + " | " + details;
        nextEvent = (nextEvent + 1) % EVENT_CAPACITY;
        eventCount = Math.min(eventCount + 1, EVENT_CAPACITY);
    }

    public static synchronized void reportAnomaly(long tick, String reason) {
        record(tick, "possible-inventory-desync", reason);
        pendingTick = tick;
        pendingReason = reason;
        reportPending = true;

        long now = System.nanoTime();
        if (lastReportNanos == 0 || now - lastReportNanos >= REPORT_INTERVAL_NANOS) {
            writePendingReport(now);
        }
    }

    public static synchronized void tick(long tick) {
        if (!reportPending) {
            return;
        }

        long now = System.nanoTime();
        if (lastReportNanos == 0 || now - lastReportNanos >= REPORT_INTERVAL_NANOS) {
            writePendingReport(now);
        }
    }

    private static void writePendingReport(long now) {
        lastReportNanos = now;
        Path reportPath = Path.of("akstotemoptimizer-diagnostics", "latest-report.txt");
        try {
            Files.createDirectories(reportPath.getParent());
            Files.writeString(
                reportPath,
                buildReport(),
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING
            );
            reportPending = false;
        } catch (IOException | SecurityException exception) {
            System.err.println("[AK's Totem Optimizer] Could not write the local inventory diagnostic report.");
            exception.printStackTrace(System.err);
        }
    }

    private static String buildReport() {
        StringBuilder report = new StringBuilder(4096);
        report.append("AK's Totem Optimizer — local inventory synchronization report\n")
            .append("Generated: ").append(Instant.now()).append('\n')
            .append("Anomaly tick: ").append(pendingTick).append('\n')
            .append("Observation: ").append(pendingReason).append("\n\n")
            .append("Interpretation: this is client-side telemetry, not proof that an action was rejected or that a player/server is cheating. Delayed packets, ordinary server corrections, and event ordering can produce these observations. Vanilla does not acknowledge every inventory action.\n\n")
            .append("Recent local events (oldest first):\n");

        int firstEvent = (nextEvent - eventCount + EVENT_CAPACITY) % EVENT_CAPACITY;
        for (int i = 0; i < eventCount; i++) {
            report.append(EVENTS[(firstEvent + i) % EVENT_CAPACITY]).append('\n');
        }
        return report.toString();
    }
}