package com.fastestway;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.Reader;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Supplier;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

/** Reads and writes the files of this mod in the config folder. */
final class Store {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private Store() {}

    static <T> T load(String name, Class<T> type, Supplier<T> normal) {
        Path file = file(name);
        if (Files.exists(file)) {
            try (Reader in = Files.newBufferedReader(file)) {
                T loaded = GSON.fromJson(in, type);
                if (loaded != null) return repair(loaded, normal.get());
            } catch (Exception e) {
                LoggerFactory.getLogger("fastestway").warn("Can't read {}, the normal settings are used", file, e);
            }
        }
        return normal.get();
    }

    static void save(String name, Object data) {
        Path file = file(name);
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(data));
        } catch (Exception e) {
            LoggerFactory.getLogger("fastestway").warn("Can't write {}", file, e);
        }
    }

    private static Path file(String name) { return FabricLoader.getInstance().getConfigDir().resolve(name + ".json"); }

    /** Something that is missing or wrong in the file gets its normal value. */
    private static <T> T repair(T loaded, T normal) throws IllegalAccessException {
        for (Field field : loaded.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) continue;
            field.setAccessible(true);
            if (field.get(loaded) == null) field.set(loaded, field.get(normal));
        }
        return loaded;
    }
}
