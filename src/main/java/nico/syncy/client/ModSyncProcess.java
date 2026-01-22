package nico.syncy.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

public class ModSyncProcess {

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Server URL is required!");
            System.exit(1);
        }

        String serverUrl = args[0];
        String modDir = args[1];

        try {
            syncMods(serverUrl, modDir);
        } catch (Exception e) {
            e.printStackTrace();
            System.exit(1);
        }
    }

    private static void syncMods(String serverUrl, String modDir) throws IOException, InterruptedException {
        HttpClient client = HttpClient.newHttpClient();

        // Step 1: Fetch remote list
        JsonArray remoteMods = fetchRemoteList(client, serverUrl);

        // Step 2: Get local mods
        File modsFolder = new File(modDir);
        if (!modsFolder.exists()) modsFolder.mkdirs();

        File[] localFiles = modsFolder.listFiles((dir, name) -> name.endsWith(".jar"));
        Map<String, File> localMap = new HashMap<>();
        if (localFiles != null) {
            for (File f : localFiles) localMap.put(f.getName(), f);
        }

        // Step 3: Delete old mods (present locally but not on server)
        Set<String> remoteNames = new HashSet<>();
        for (JsonElement e : remoteMods) {
            remoteNames.add(e.getAsJsonObject().get("name").getAsString());
        }

        for (String localName : localMap.keySet()) {
            if (!remoteNames.contains(localName)) {
                File toDelete = localMap.get(localName);
                System.out.println("Deleting old mod: " + localName);
                Files.deleteIfExists(toDelete.toPath());
            }
        }

        // Step 4: Download missing/outdated mods
        for (JsonElement e : remoteMods) {
            JsonObject obj = e.getAsJsonObject();
            String name = obj.get("name").getAsString();
            String hash = obj.get("hash").getAsString();

            File localFile = new File(modsFolder, name);

            boolean download = true;
            if (localFile.exists()) {
                // Optional: check hash to see if file is outdated
                String localHash = hashFile(localFile);
                if (hash.equals(localHash)) {
                    download = false;
                }
            }

            if (download) {
                System.out.println("Downloading mod: " + name);
                downloadFile(serverUrl + "/mods/" + name, localFile);
            }
        }

        System.out.println("Mod sync completed!");
    }

    private static JsonArray fetchRemoteList(HttpClient client, String baseUrl) throws IOException, InterruptedException {
        if (!baseUrl.startsWith("http://") && !baseUrl.startsWith("https://")) {
            baseUrl = "http://" + baseUrl;
        }

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/list"))
                .GET()
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) throw new IOException("Failed to fetch remote list");

        return JsonParser.parseString(response.body()).getAsJsonArray();
    }

    private static void downloadFile(String url, File destination) throws IOException, InterruptedException {
        HttpClient client = HttpClient.newHttpClient();

        System.out.println("Downloading: " + url);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .GET()
                .header("Accept", "application/octet-stream")
                .build();

        HttpResponse<InputStream> response = client.send(
                request,
                HttpResponse.BodyHandlers.ofInputStream()
        );

        if (response.statusCode() != 200) {
            throw new IOException("Failed to download " + url + " - status " + response.statusCode());
        }

        try (InputStream is = response.body();
             OutputStream os = Files.newOutputStream(destination.toPath())) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = is.read(buffer)) != -1) {
                os.write(buffer, 0, read);
            }
        }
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