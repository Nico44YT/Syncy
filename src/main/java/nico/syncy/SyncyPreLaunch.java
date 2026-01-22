package nico.syncy;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpServer;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import nico.syncy.client.SyncyInitFrame;
import nico.syncy.util.HttpJsonUtil;
import nico.syncy.util.ModEntry;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.swing.*;
import java.awt.*;
import java.io.*;
import java.lang.reflect.InvocationTargetException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.util.function.Supplier;

public class SyncyPreLaunch implements PreLaunchEntrypoint {

    private static final String MOD_ID = "syncy";
    private static final Logger LOGGER = LogManager.getLogger(MOD_ID);

    public static final Supplier<File> CONFIG_FILE =
            () -> FabricLoader.getInstance()
                    .getGameDir()
                    .resolve("syncy.json")
                    .toFile();

    public static SyncyConfig runningConfig;
    public static HttpClient httpClient;

    public static File getConfig() {
        return CONFIG_FILE.get();
    }

    @Override
    public void onPreLaunch() {
        httpClient = HttpClient.newHttpClient();
        LOGGER.info("Syncy initialized.");

        File configFile = CONFIG_FILE.get();
        boolean isServer = FabricLoader.getInstance().getEnvironmentType() == EnvType.SERVER;

        ensureConfigExists(configFile, isServer);
        loadConfig(configFile);

        if (runningConfig != null && runningConfig.isDistributor) {
            startDistributorServer(runningConfig.servingPort);
        }

        if (runningConfig != null && !runningConfig.isDistributor) {
            try {
                JsonArray remoteList = ModEntry.fetchRemoteList(runningConfig.distributorUrl); // GET /list
                JsonArray missingMods = ModEntry.getMissingClientMods(remoteList);

                if (!missingMods.isEmpty()) {
                    System.out.println("Missing mods: " + missingMods);
                    startModSyncProcess(runningConfig.distributorUrl);
                    System.exit(0);
                }
            }catch (Exception e) {
                LOGGER.error("Failed to load remote mods!", e);
            }
        }
    }

    /* ------------------------- Config handling ------------------------- */

    private void ensureConfigExists(File file, boolean isServer) {
        if (file.exists()) return;

        if (isServer) {
            writeDefaultConfig(file);
            LOGGER.warn("No Syncy config found. Created default config.");
        } else {
            openSetupDialog();
        }
    }

    private void loadConfig(File file) {
        if (!file.exists()) return;

        try {
            runningConfig = new Gson()
                    .fromJson(Files.readString(file.toPath()), SyncyConfig.class);
        } catch (IOException e) {
            throw new RuntimeException("Failed to load Syncy config", e);
        }
    }

    /* ------------------------- UI ------------------------- */

    private void openSetupDialog() {
        try {
            SwingUtilities.invokeAndWait(() -> {
                JDialog dialog = new JDialog((Frame) null, "Syncy Setup", true);
                dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
                dialog.setContentPane(new SyncyInitFrame(dialog));
                dialog.pack();
                dialog.setLocationRelativeTo(null);
                dialog.setVisible(true);
            });
        } catch (Exception e) {
            LOGGER.error("Failed to open Syncy setup dialog", e);
        }
    }

    /* ------------------------- Distributor server ------------------------- */

    private void startDistributorServer(int port) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);

            server.createContext("/", (exchange) -> exchange.sendResponseHeaders(200, -1));
            server.createContext("/list", (exchange) -> {
                if (!"GET".equals(exchange.getRequestMethod())) {
                    HttpJsonUtil.sendEmpty(exchange, 405);
                    return;
                }

                JsonArray jsonArray = new JsonArray();

                File modFolder = FabricLoader.getInstance().getGameDir().resolve("mods").toFile();
                File[] mods = modFolder.listFiles();

                for (File mod : mods) {
                    JsonObject modEntryJson = new JsonObject();

                    if(mod.getName().endsWith(".jar")) {
                        modEntryJson.addProperty("name", mod.getName());
                        modEntryJson.addProperty("hash", mod.hashCode());
                    }

                    jsonArray.add(modEntryJson);
                }

                HttpJsonUtil.sendJson(exchange, 200, jsonArray);
            });
            server.createContext("/mods/", (exchange) -> {
                if (!"GET".equals(exchange.getRequestMethod())) {
                    HttpJsonUtil.sendEmpty(exchange, 405);
                    return;
                }

                String requestedFile = exchange.getRequestURI().getPath().replace("/mods/", "");
                File modFile = FabricLoader.getInstance().getGameDir().resolve("mods").resolve(requestedFile).toFile();

                if (!modFile.exists() || !modFile.isFile()) {
                    HttpJsonUtil.sendEmpty(exchange, 404);
                    return;
                }

                exchange.getResponseHeaders().add("Content-Type", "application/octet-stream");
                exchange.sendResponseHeaders(200, modFile.length());

                try (OutputStream os = exchange.getResponseBody();
                     InputStream is = new FileInputStream(modFile)) {
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = is.read(buffer)) != -1) {
                        os.write(buffer, 0, read);
                    }
                }
            });

            server.setExecutor(null); // default executor
            server.start();

            LOGGER.info("Syncy distributor server started on port {}", port);
        } catch (IOException e) {
            throw new RuntimeException("Failed to start Syncy distributor server", e);
        }
    }

    /* ------------------------- Writing ------------------------- */

    public static void writeConfig(File file, SyncyConfig config) {
        try {
            Gson gson = new GsonBuilder().setPrettyPrinting().create();
            Files.writeString(file.toPath(), gson.toJson(config));
        } catch (Exception e) {
            LOGGER.error("Error while writing Syncy config", e);
        }
    }

    public static void writeDefaultConfig(File file) {
        writeConfig(file, SyncyConfig.DEFAULT);
    }

    public static Process startModSyncProcess(String serverUrl) throws IOException {
        // Path to java executable
        String javaBin = System.getProperty("java.home") + File.separator + "bin" + File.separator + "java";

        // Path to your ModSync JAR (must be a fat JAR with Main-Class manifest)
        File jarFile = FabricLoader.getInstance().getGameDir().resolve("mods/Syncy-1.0.0.0-1.20.1.jar").toFile();

        if (!jarFile.exists()) {
            throw new IOException("ModSync JAR not found: " + jarFile.getAbsolutePath());
        }

        // Build the process: java -jar modsync-client.jar <serverUrl> <modsDir>
        ProcessBuilder builder = new ProcessBuilder(
                javaBin,
                "-jar",
                jarFile.getAbsolutePath(),
                serverUrl,
                FabricLoader.getInstance().getGameDir().resolve("mods").toString()
        );

        builder.inheritIO(); // Optional: pipe output to launcher console
        return builder.start();
    }
}