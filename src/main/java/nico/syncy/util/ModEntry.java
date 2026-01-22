package nico.syncy.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import nico.syncy.SyncyPreLaunch;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

public record ModEntry(String name, String hash) {

    public static Map<String, ModEntry> parseRemoteMods(JsonArray remote)
    {
        Map<String, ModEntry> mods = new HashMap<>();

        for (JsonElement element : remote) {
            JsonObject obj = element.getAsJsonObject();

            String name = obj.get("name").getAsString();
            String hash = obj.get("hash").getAsString();

            mods.put(name, new ModEntry(name, hash));
        }

        return mods;
    }

    public static Map<String, ModEntry> getLocalMods() throws IOException {
        Map<String, ModEntry> mods = new HashMap<>();

        File modFolder = FabricLoader.getInstance()
                .getGameDir()
                .resolve("mods")
                .toFile();

        File[] files = modFolder.listFiles((dir, name) -> name.endsWith(".jar"));
        if (files == null) return mods;

        for (File file : files) {
            String hash = hashFile(file);
            mods.put(file.getName(), new ModEntry(file.getName(), hash));
        }

        return mods;
    }

    public static JsonArray getMissingClientMods(JsonArray remoteMods) {
        // Collect local mod names
        Set<String> localMods = new HashSet<>();

        File modFolder = FabricLoader.getInstance()
                .getGameDir()
                .resolve("mods")
                .toFile();

        File[] files = modFolder.listFiles((dir, name) -> name.endsWith(".jar"));
        if (files != null) {
            for (File file : files) {
                localMods.add(file.getName());
            }
        }

        // Find mods present remotely but missing locally
        JsonArray missing = new JsonArray();

        for (JsonElement element : remoteMods) {
            JsonObject obj = element.getAsJsonObject();
            String modName = obj.get("name").getAsString();

            if (!localMods.contains(modName)) {
                missing.add(modName);
            }
        }

        return missing;
    }

    public static JsonArray fetchRemoteList(String baseUrl)
            throws IOException, InterruptedException {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/list"))
                .GET()
                .build();

        HttpResponse<String> response = SyncyPreLaunch.httpClient.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );

        if (response.statusCode() != 200) {
            throw new IOException("Server returned status " + response.statusCode());
        }

        return JsonParser.parseString(response.body()).getAsJsonArray();
    }

    private static String hashFile(File file) throws IOException {
        try (InputStream is = Files.newInputStream(file.toPath())) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            int read;

            while ((read = is.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }

            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }
    }
}