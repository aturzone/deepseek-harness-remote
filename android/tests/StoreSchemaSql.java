package ir.aturzone.dshremote;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.Map;

/** Prints the statements of {@link StoreSchema} as JSON for store_schema_test.py, which runs them with SQLite. */
public final class StoreSchemaSql {
    public static void main(String[] args) throws IllegalAccessException {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("version", StoreSchema.VERSION);
        out.put("create", StoreSchema.createStatements());
        out.put("tables", StoreSchema.TABLES);
        out.put("session_tables", StoreSchema.SESSION_TABLES);
        Map<String, Object> steps = new LinkedHashMap<>();
        for (int version = 0; version <= StoreSchema.VERSION; version++) steps.put("from" + version, StoreSchema.migrate(version));
        out.put("migrate", steps);
        for (Field field : StoreSchema.class.getDeclaredFields()) {
            if (field.getName().matches("(SAVE|TRIM|LOAD|LAST)_[A-Z]+")) out.put(field.getName(), field.get(null));
        }
        System.out.println(Json.write(out));
    }
}
