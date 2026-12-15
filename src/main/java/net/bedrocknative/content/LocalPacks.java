package net.bedrocknative.content;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.bedrocknative.BedrockNative;

public final class LocalPacks {
   private LocalPacks() {
   }

   private static final String SELECTION = ".selected.json";

   public record Selection(List<String> available, List<String> enabled) {}

   public static Selection scan(Path directory) throws IOException {
      return scan(directory, "");
   }

   private static Path settings(Path directory, String server) {
      if (server.isBlank()) return directory.resolve(SELECTION);
      String key = server.trim().toLowerCase(Locale.ROOT);
      return directory.resolve(".server-" + UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)) + ".json");
   }

   public static boolean hasProfile(Path directory, String server) {
      return !server.isBlank() && Files.isRegularFile(settings(directory, server));
   }

   public static void reset(Path directory, String server) throws IOException {
      if (!server.isBlank()) Files.deleteIfExists(settings(directory, server));
   }

   public static Selection scan(Path directory, String server) throws IOException {
      Files.createDirectories(directory);
      List<String> available;
      try (var files = Files.list(directory)) {
         available = files.filter(path -> {
            String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
            return !name.startsWith(".") && (Files.isDirectory(path) ? Files.isRegularFile(path.resolve("manifest.json"))
               : Files.isRegularFile(path) && (name.endsWith(".zip") || name.endsWith(".mcpack")));
         }).map(path -> path.getFileName().toString()).sorted().toList();
      }
      Path settings = settings(directory, hasProfile(directory, server) ? server : "");
      if (Files.notExists(settings)) {
         return new Selection(available, available);
      }
      var enabled = new LinkedHashSet<String>();
      try {
         String[] names = new Gson().fromJson(Files.readString(settings), String[].class);
         if (names == null) throw new IOException("Empty pack selection");
         for (String name : names) {
            if (name != null && available.contains(name)) enabled.add(name);
         }
      } catch (com.google.gson.JsonParseException e) {
         throw new IOException("Invalid pack selection", e);
      }
      return new Selection(available, List.copyOf(enabled));
   }

   public static void save(Path directory, List<String> enabled) throws IOException {
      save(directory, "", enabled);
   }

   public static void save(Path directory, String server, List<String> enabled) throws IOException {
      Path temp = Files.createTempFile(directory, ".selected-", ".tmp");
      try {
         Files.writeString(temp, new Gson().toJson(enabled));
         Files.move(temp, settings(directory, server), StandardCopyOption.REPLACE_EXISTING);
      } finally {
         Files.deleteIfExists(temp);
      }
   }

   public static String importPack(Path directory, Path file) throws IOException {
      String name = file.getFileName().toString();
      String lower = name.toLowerCase(Locale.ROOT);
      if (name.startsWith(".") || !Files.isRegularFile(file) || !(lower.endsWith(".zip") || lower.endsWith(".mcpack"))) {
         throw new IOException("Expected a .mcpack or .zip file");
      }
      Files.createDirectories(directory);
      Path temp = Files.createTempFile(directory, ".import-", ".tmp");
      try {
         Files.copy(file, temp, StandardCopyOption.REPLACE_EXISTING);
         ZipPack.readManifest(temp);
         // Freeze the previous defaults so imports stay local to the selected profile.
         if (Files.notExists(directory.resolve(SELECTION))) save(directory, scan(directory).enabled());
         int dot = name.lastIndexOf('.');
         String target = name;
         for (int n = 2; Files.exists(directory.resolve(target)); n++) {
            target = name.substring(0, dot) + " (" + n + ")" + name.substring(dot);
         }
         Files.move(temp, directory.resolve(target));
         return target;
      } finally {
         Files.deleteIfExists(temp);
      }
   }

   public record Preview(String title, String description, String version, String authors, ArgbImage icon) {}

   public static Preview preview(Path file, String language) throws IOException {
      try (PackSource pack = Files.isDirectory(file) ? new FolderPack(file) : ZipPack.open(file, null, "")) {
         byte[] data = pack.read("manifest.json").orElseThrow(() -> new IOException("Missing manifest"));
         PackManifest manifest = PackManifest.parse(data);
         JsonObject root = TextureData.json(data, "manifest.json");
         JsonObject header = root.getAsJsonObject("header");
         String title = header.has("name") ? header.get("name").getAsString() : file.getFileName().toString();
         String description = header.has("description") ? header.get("description").getAsString() : "";
         if (title.startsWith("pack.") || description.startsWith("pack.")) {
            var texts = net.bedrocknative.text.BedrockLanguage.load(PackStack.of(List.of(pack)), language);
            title = texts.getOrDefault(title, title);
            description = texts.getOrDefault(description, description);
         }
         List<String> authors = new ArrayList<>();
         if (root.get("metadata") instanceof JsonObject meta && meta.get("authors") instanceof com.google.gson.JsonArray list) {
            list.forEach(author -> authors.add(author.getAsString()));
         }
         ArgbImage icon = null;
         try {
            var bytes = pack.read("pack_icon.png");
            if (bytes.isPresent() && bytes.get().length <= 4194304) {
               ArgbImage image = BedrockImages.decode(bytes.get());
               if (image.width() <= 1024 && image.height() <= 1024) icon = image;
            }
         } catch (IOException | RuntimeException ignored) {
            // A damaged icon should not hide the rest of the manifest.
         }
         return new Preview(title, description, manifest.version(), String.join(", ", authors), icon);
      }
   }

   // The session owns these sources and closes the archives on disconnect.
   public static List<PackSource> overlay(Path directory, int tier, List<? extends PackSource> server) {
      return overlay(directory, tier, server, "");
   }

   public static List<PackSource> overlay(Path directory, int tier, List<? extends PackSource> server, String address) {
      List<PackSource> packs = new ArrayList<>();
      try {
         for (String name : scan(directory, address).enabled()) {
            Path path = directory.resolve(name);
            try {
               if (Files.isDirectory(path)) {
                  FolderPack folder = new FolderPack(path);
                  PackManifest.parse(folder.read("manifest.json").orElseThrow(() -> new IOException("Missing manifest.json")));
                  packs.add(folder);
               } else {
                  String subpack = ZipPack.readManifest(path).defaultSubpackFolder(tier);
                  packs.add(ZipPack.open(path, null, subpack == null ? "" : subpack));
               }
               BedrockNative.LOGGER.info("Applying local Bedrock resource pack {}", path.getFileName());
            } catch (IOException | RuntimeException e) {
               BedrockNative.LOGGER.warn("Skipping local Bedrock pack {}: {}", path, e.getMessage());
            }
         }
      } catch (IOException | RuntimeException e) {
         BedrockNative.LOGGER.warn("Cannot scan Bedrock packs in {}: {}", directory, e.getMessage());
      }
      packs.addAll(server);
      return List.copyOf(packs);
   }
}
