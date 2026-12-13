package com.lumine.runtime;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;

// im not even going to attempt to document this. its just a VM.

public final class VM implements AutoCloseable {

    public interface Host {
        String call(String operation, String[] arguments) throws Exception;
    }

    private static final int MAX_SOURCE = 1024 * 1024 * 16;
    private static final byte[] RUNTIME;

    private static final int STARTUP_TIMEOUT_MS = 10_000;
    private static final int SERVER_TIMEOUT_MS = 5_000;
    private static final int CLIENT_TIMEOUT_MS = 5_000;
    private static final int TAGS_TIMEOUT_MS = 5_000;
    private static final int EVENT_TIMEOUT_MS = 50;

    private static int getExecutionTimeout(String phase) {
        return switch (phase) {
            case "startup" -> STARTUP_TIMEOUT_MS;
            case "server" -> SERVER_TIMEOUT_MS;
            case "client" -> CLIENT_TIMEOUT_MS;
            case "tags" -> TAGS_TIMEOUT_MS;
            default -> EVENT_TIMEOUT_MS;
        };
    }

    static {
        Lib.load();
        try (
            InputStream in = VM.class.getResourceAsStream(
                "/lumine/runtime.luau"
            )
        ) {
            if (in == null) throw new IOException("Missing runtime");
            RUNTIME = in.readAllBytes();
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private final Thread owner = Thread.currentThread();
    private final Host host;
    private long handle;
    private boolean busy;

    public VM(Host host, String phase) {
        this.host = Objects.requireNonNull(host);
        handle = create(
            this,
            RUNTIME,
            utf8(phase),
            32L * 1024 * 1024,
            getExecutionTimeout(phase)
        );
        if (handle == 0) throw new IllegalStateException(
            "Native VM creation failed"
        );
    }

    public void run(String name, String source) {
        byte[] bytes = utf8(source);
        if (bytes.length > MAX_SOURCE) throw new ScriptException(
            "Script is larger than 16MiB"
        );
        begin();
        try {
            checkError(execute(handle, utf8(name), bytes));
        } finally {
            busy = false;
        }
    }

    public void emit(String event, Map<String, String> data) {
        byte[][] fields = new byte[data.size() * 2][];
        int i = 0;
        for (var entry : data.entrySet()) {
            fields[i++] = utf8(entry.getKey());
            fields[i++] = utf8(entry.getValue());
        }
        begin();
        try {
            checkError(dispatch(handle, utf8(event), fields));
        } finally {
            busy = false;
        }
    }

    private void begin() {
        checkOwner();
        if (handle == 0 || busy) throw new IllegalStateException(
            "VM closed or reentrant"
        );
        busy = true;
    }

    private void checkOwner() {
        if (Thread.currentThread() != owner) throw new IllegalStateException(
            "VM used from another thread"
        );
    }

    @Override
    public void close() {
        checkOwner();
        if (busy) throw new IllegalStateException(
            "Cannot close an executing VM"
        );
        if (handle != 0) {
            destroy(handle);
            handle = 0;
        }
    }

    private byte[] invokeHost(byte[] operation, byte[][] arguments) {
        String op = "<unknown>";

        try {
            op = decode(operation);

            String[] args = new String[arguments.length];

            for (int i = 0; i < args.length; i++) {
                args[i] = decode(arguments[i]);
            }

            return envelope((byte) 0, host.call(op, args));
        } catch (Exception | LinkageError | StackOverflowError e) {
            System.getLogger("Lumine.VM").log(
                System.Logger.Level.ERROR,
                "Host operation failed: " + op,
                e
            );

            return envelope(
                (byte) 1,
                op +
                    ": " +
                    e.getClass().getSimpleName() +
                    ": " +
                    String.valueOf(e.getMessage())
            );
        }
    }

    private static byte[] envelope(byte status, String value) {
        byte[] bytes = utf8(value == null ? "" : value);
        byte[] result = new byte[bytes.length + 1];
        result[0] = status;
        System.arraycopy(bytes, 0, result, 1, bytes.length);
        return result;
    }

    private static byte[] utf8(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static String decode(byte[] value) {
        return new String(value, StandardCharsets.UTF_8);
    }

    private static void checkError(byte[] error) {
        if (error != null) throw new ScriptException(decode(error));
    }

    public static final class ScriptException extends RuntimeException {

        public ScriptException(String message) {
            super(message);
        }
    }

    private static native long create(
        VM bridge,
        byte[] runtime,
        byte[] phase,
        long memoryLimit,
        int ms
    );

    private static native byte[] execute(
        long handle,
        byte[] name,
        byte[] source
    );

    private static native byte[] dispatch(
        long handle,
        byte[] event,
        byte[][] fields
    );

    private static native void destroy(long handle);
}
