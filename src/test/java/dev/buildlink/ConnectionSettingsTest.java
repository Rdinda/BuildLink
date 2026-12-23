package dev.buildlink;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConnectionSettingsTest {
    @TempDir
    Path dir;

    @Test
    void reusesTheSameTokenOnTheNextLoad() throws IOException {
        Path file = dir.resolve("buildlink/connection.json");
        ConnectionSettings first = ConnectionSettings.loadOrCreate(file);
        assertEquals(25580, first.port());
        assertTrue(first.token().matches("[0-9a-f]{64}"));
        assertEquals(first, ConnectionSettings.loadOrCreate(file));
    }

    @Test
    void refusesInvalidFilesWithoutOverwritingThem() throws IOException {
        Path file = dir.resolve("connection.json");
        for (String content : new String[] {"", "nada", "[]", "{\"port\": 25580}", "{\"port\": 25580, \"token\": \"\"}"}) {
            Files.writeString(file, content);
            assertThrows(IOException.class, () -> ConnectionSettings.loadOrCreate(file), content);
            assertEquals(content, Files.readString(file));
        }
    }
}
