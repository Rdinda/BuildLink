package dev.buildlink;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.HexFormat;

/** Porta e token locais. Ficam na pasta do usuário para que uma só configuração da IA sirva a todos os modpacks. */
public record ConnectionSettings(int port, String token) {
    public static final int DEFAULT_PORT = 25580;

    public static Path defaultFile() {
        String directory = System.getProperty("buildlink.dir");
        return (directory == null ? Path.of(System.getProperty("user.home"), ".buildlink") : Path.of(directory))
                .resolve("connection.json");
    }

    static String randomToken() {
        byte[] random = new byte[32];
        new SecureRandom().nextBytes(random);
        return HexFormat.of().formatHex(random);
    }

    /** Lê o arquivo ou o cria. Um arquivo inválido gera erro e nunca é sobrescrito. */
    public static ConnectionSettings loadOrCreate(Path file) throws IOException {
        if (Files.exists(file)) {
            return read(file);
        }
        ConnectionSettings created = new ConnectionSettings(DEFAULT_PORT, randomToken());
        JsonObject json = new JsonObject();
        json.addProperty("port", created.port);
        json.addProperty("token", created.token);
        Files.createDirectories(file.getParent());
        Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(json));
        return created;
    }

    private static ConnectionSettings read(Path file) throws IOException {
        try {
            JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            int port = json.get("port").getAsInt();
            String token = json.get("token").getAsString();
            if (port < 1 || port > 65535 || !token.matches("[A-Za-z0-9_-]{32,}")) {
                throw new IllegalArgumentException("porta ou token fora do formato");
            }
            return new ConnectionSettings(port, token);
        } catch (RuntimeException e) {
            throw new IOException("Arquivo inválido: " + file + ". Corrija-o ou apague-o para gerar outro.", e);
        }
    }
}
