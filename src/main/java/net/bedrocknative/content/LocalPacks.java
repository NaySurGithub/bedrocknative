package net.bedrocknative.content;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.bedrocknative.BedrockNative;

public final class LocalPacks {
   private LocalPacks() {
   }

   // The session owns these sources and closes the archives on disconnect.
   public static List<PackSource> overlay(Path directory, int tier, List<? extends PackSource> server) {
      List<PackSource> packs = new ArrayList<>();
      try {
         Files.createDirectories(directory);
         try (var files = Files.list(directory)) {
            for (Path path : files.sorted().toList()) {
               String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
               if (name.startsWith(".")) {
                  continue;
               }
               try {
                  if (Files.isDirectory(path)) {
                     FolderPack folder = new FolderPack(path);
                     PackManifest.parse(folder.read("manifest.json").orElseThrow(() -> new IOException("Missing manifest.json")));
                     packs.add(folder);
                  } else if (Files.isRegularFile(path) && (name.endsWith(".mcpack") || name.endsWith(".zip"))) {
                     String subpack = ZipPack.readManifest(path).defaultSubpackFolder(tier);
                     packs.add(ZipPack.open(path, null, subpack == null ? "" : subpack));
                  } else {
                     continue;
                  }
                  BedrockNative.LOGGER.info("Applying local Bedrock resource pack {}", path.getFileName());
               } catch (IOException | RuntimeException e) {
                  BedrockNative.LOGGER.warn("Skipping local Bedrock pack {}: {}", path, e.getMessage());
               }
            }
         }
      } catch (IOException | RuntimeException e) {
         BedrockNative.LOGGER.warn("Cannot scan Bedrock packs in {}: {}", directory, e.getMessage());
      }
      packs.addAll(server);
      return List.copyOf(packs);
   }
}
