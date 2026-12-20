package com.biomeria.dualscreen;

import java.io.IOException;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Uses the Java client's own event loop. No transformer, bytecode changes or
 * extra mod loader. Only one sampling task may be pending, even during loading.
 */
public final class PanelAgent {
    private static final AtomicBoolean pending = new AtomicBoolean();
    private static volatile boolean stopped;

    private static void disconnect(Throwable error) {
        stopped = true;
        System.err.println("[BIOMERIA] Panel no disponible: " + error);
        String session = System.getProperty("biomeria.dualscreen.session", "");
        if (!session.isBlank()) {
            try { Files.createFile(Path.of(session, "panel-unavailable")); }
            catch (IOException | RuntimeException ignored) {}
        }
    }

    public static void premain(String ignored, Instrumentation runtime) {
        try {
            PanelNames.load();
            String name = PanelNames.type("310");
            Path session = Path.of(System.getProperty("biomeria.dualscreen.session"));
            Thread thread = new Thread(() -> observe(runtime, name, session), "Biomeria-panel");
            thread.setDaemon(true);
            thread.start();
        } catch (Exception | LinkageError error) {
            disconnect(error);
        }
    }

    private static void observe(Instrumentation runtime, String name, Path session) {
        try {
            Executor client = null;
            while (!stopped && Files.isDirectory(session)) {
                if (!Files.exists(session.resolve("visible")) && !Files.exists(session.resolve("terrain-enabled"))
                        && !Files.exists(session.resolve("terrain-position")) && !Files.exists(session.resolve("quit"))) {
                    Thread.sleep(350);
                    continue;
                }
                if (client == null) {
                    // Do not initialize Minecraft or choose a loader before the game has started.
                    for (Class<?> type : runtime.getAllLoadedClasses()) {
                        if (!type.getName().equals(name) || !Executor.class.isAssignableFrom(type)) continue;
                        Method instance = type.getMethod(PanelNames.member("method_1551"));
                        client = (Executor) instance.invoke(null);
                        if (client != null) break;
                    }
                    if (client == null) { Thread.sleep(1000); continue; }
                }
                enqueue(client);
                Thread.sleep(55);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (Exception | LinkageError error) {
            disconnect(error);
        }
    }

    static void enqueue(Executor client) {
        if (!pending.compareAndSet(false, true)) return;
        client.execute(() -> {
            try {
                GamePanelBridge.tick(client);
            } catch (RuntimeException | LinkageError error) {
                disconnect(error);
            } finally {
                pending.set(false);
            }
        });
    }
}
