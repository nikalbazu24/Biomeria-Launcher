package com.biomeria.dualscreen;

import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.Optional;
import static com.biomeria.dualscreen.PanelNames.member;

/** Optional dashboard fields. Never let a missing biome or clock disable inventory input. */
final class WorldHud {
    private final Method yaw, dimension, id, time, biome, key, move;
    private final Object pos;

    WorldHud(ClassLoader loader) {
        yaw = find(loader, "1297", "method_36454");
        dimension = find(loader, "1937", "method_27983");
        id = find(loader, "5321", "method_29177");
        time = find(loader, "1937", "method_8532");
        key = find(loader, "6880", "method_40230");
        Method read = null, set = null;
        Object cursor = null;
        try {
            Class<?> p = loader.loadClass(PanelNames.type("2338"));
            Class<?> m = loader.loadClass(PanelNames.type("2338$class_2339"));
            cursor = m.getConstructor().newInstance();
            set = m.getMethod(member("method_10103"), int.class, int.class, int.class);
            read = loader.loadClass(PanelNames.type("4538")).getMethod(member("method_23753"), p);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {}
        biome = read;
        move = set;
        pos = cursor;
    }

    private static Method find(ClassLoader loader, String owner, String name) {
        try { return loader.loadClass(PanelNames.type(owner)).getMethod(member(name)); }
        catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) { return null; }
    }

    private static Object read(Method m, Object receiver, Object... args) {
        if (m == null || receiver == null) return null;
        try { return m.invoke(receiver, args); }
        catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) { return null; }
    }

    private String label(Object resourceKey) {
        Object value = read(id, resourceKey);
        String name = value == null ? "" : value.toString();
        return name.length() > 128 ? "" : name;
    }

    void write(DataOutputStream data, Object player, Object world, double x, double y, double z) throws IOException {
        Object angle = read(yaw, player);
        Object ticks = read(time, world);
        Object point = read(move, pos, (int)Math.floor(x), (int)Math.floor(y), (int)Math.floor(z));
        Object entry = point == null ? null : read(biome, world, point);
        Object named = read(key, entry);
        data.writeInt(0x48445531);
        data.writeFloat(angle instanceof Float f ? f : Float.NaN);
        data.writeInt(ticks instanceof Long t ? Math.floorMod(t, 24000) : -1);
        data.writeUTF(label(read(dimension, world)));
        data.writeUTF(label(named instanceof Optional<?> handle ? handle.orElse(null) : null));
    }
}
