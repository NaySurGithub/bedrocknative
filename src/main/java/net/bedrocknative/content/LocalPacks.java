package net.bedrocknative.content;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashSet;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.bedrocknative.BedrockNative;

public final class LocalPacks {
   private LocalPacks() {
   }

   private static final String SELECTION = ".selected.json";

   public record Selection(List<String> available, List<String> enabled) {}

   public static Selection scan(Path directory) throws IOException {
      Files.createDirectories(directory);
      List<String> available;
      try (var files = Files.list(directory)) {
         available = files.filter(path -> {
            String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
            return !name.startsWith(".") && (Files.isDirectory(path) ? Files.isRegularFile(path.resolve("manifest.json"))
               : Files.isRegularFile(path) && (name.endsWith(".zip") || name.endsWith(".mcpack")));
         }).map(path -> path.getFileName().toString()).sorted().toList();
      }
      Path settings = directory.resolve(SELECTION);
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
      Path temp = Files.createTempFile(directory, ".selected-", ".tmp");
      try {
         Files.writeString(temp, new Gson().toJson(enabled));
         Files.move(temp, directory.resolve(SELECTION), StandardCopyOption.REPLACE_EXISTING);
      } finally {
         Files.deleteIfExists(temp);
      }
   }

   // The session owns these sources and closes the archives on disconnect.
   public static List<PackSource> overlay(Path directory, int tier, List<? extends PackSource> server) {
      List<PackSource> packs = new ArrayList<>();
      try {
         for (String name : scan(directory).enabled()) {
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
