package com.lumine.runtime;

import com.mojang.logging.LogUtils;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;

/**
 * ScriptDebugger
 * tools for (obviously) debugging our dear user-implemented luau scripts.
 */

public final class ScriptDebugger {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static volatile boolean enabled = true;

    private static final AtomicLong SEQUENCE = new AtomicLong();

    private ScriptDebugger() {}

    public static boolean isEnabled() {
        return enabled;
    }

    public static void setEnabled(boolean state) {
        enabled = state;
        LOGGER.info("[Lumine/Debug] Debugging: {}", state);
    }

    public static Session begin(String phase, String action) {
        return new Session(phase, action);
    }

    public static final class Session implements AutoCloseable {

        private final long id;
        private final String phase;
        private final String action;
        private final long start;

        private int loaded;
        private int failed;
        private int skipped;

        private boolean completed;
        private boolean aborted;

        private Session(String phase, String action) {
            this.id = SEQUENCE.incrementAndGet();
            this.phase = phase;
            this.action = action;
            this.start = System.nanoTime();

            log("Beginning " + action);
        }

        public ScriptExecution script(String name) {
            return new ScriptExecution(this, name);
        }

        public void info(String message) {
            log(message);
        }

        public void skip(String name, String reason) {
            skipped++;

            log("Skipped " + name + ": " + reason);
        }

        public void abort(Throwable error) {
            aborted = true;

            LOGGER.error(
                "[Lumine/{}/#{}] {} aborted",
                phase,
                id,
                action,
                error
            );
        }

        public void complete() {
            completed = true;
        }

        private void log(String message) {
            if (!enabled) {
                return;
            }

            LOGGER.info("[Lumine/{}/#{}] {}", phase, id, message);
        }

        @Override
        public void close() {
            String status =
                aborted || !completed
                    ? "ABORTED"
                    : failed > 0
                      ? "COMPLETED WITH ERRORS"
                      : "SUCCESS";

            String summary = String.format(
                Locale.ROOT,
                "%s: %s | Loaded: %d | Failed: %d | Skipped: %d | Time: %.2fms",
                action,
                status,
                loaded,
                failed,
                skipped,
                elapsed(start)
            );

            if (aborted || !completed || failed > 0) {
                LOGGER.warn("[Lumine/{}/#{}] {}", phase, id, summary);
            } else {
                log(summary);
            }
        }
    }

    public static final class ScriptExecution implements AutoCloseable {

        private final Session session;
        private final String name;
        private final long start;

        private boolean finished;

        private ScriptExecution(Session session, String name) {
            this.session = session;
            this.name = name;
            this.start = System.nanoTime();

            session.log("Loading " + name);
        }

        public void success() {
            if (finished) {
                return;
            }

            finished = true;
            session.loaded++;

            session.log(
                String.format(
                    Locale.ROOT,
                    "Loaded %s in %.2fms",
                    name,
                    elapsed(start)
                )
            );
        }

        public void failure(Throwable error) {
            if (finished) {
                return;
            }

            finished = true;
            session.failed++;

            LOGGER.error(
                "[Lumine/{}/#{}] Script {} failed after {}ms",
                session.phase,
                session.id,
                name,
                String.format(Locale.ROOT, "%.2f", elapsed(start)),
                error
            );
        }

        @Override
        public void close() {
            if (!finished) {
                failure(
                    new IllegalStateException(
                        "Script execution terminated before completion"
                    )
                );
            }
        }
    }

    private static double elapsed(long start) {
        return (System.nanoTime() - start) / 1_000_000.0;
    }
}
