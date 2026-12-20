package com.biomeria.dualscreen;

import java.io.InputStream;
import java.io.IOException;
import java.util.Properties;

/** Runtime names for the current game only. Never guess another version's symbols. */
final class PanelNames {
    static final String mode = System.getProperty("biomeria.panel.namespace", "fabric-mod");
    static final boolean portable = !mode.equals("fabric-mod");
    static final boolean intermediary = !portable || mode.equals("intermediary");
    private static final Properties symbols = new Properties();

    static void load() throws IOException {
        if (intermediary) return;
        String version = System.getProperty("biomeria.panel.version", "");
        if (!version.matches("1\\.[0-9]+(\\.[0-9]+)?")) throw new IOException("Invalid panel version");
        String table = switch (mode) {
            case "vanilla" -> version;
            case "neoforge" -> "neo-" + version;
            default -> throw new IOException("Unknown namespace");
        };
        try (InputStream in = PanelNames.class.getResourceAsStream("/panel/" + table + ".properties")) {
            if (in == null) throw new IOException("Missing panel table");
            symbols.load(in);
        }
    }

    static String type(String id) throws ClassNotFoundException {
        if (intermediary) return "net.minecraft.class_" + id;
        String name = symbols.getProperty("c" + id);
        if (name == null) throw new ClassNotFoundException(id);
        return name;
    }

    static String member(String name) {
        if (intermediary) return name;
        String key = name.charAt(0) + name.substring(name.indexOf('_') + 1);
        return symbols.getProperty(key, name);
    }
}
