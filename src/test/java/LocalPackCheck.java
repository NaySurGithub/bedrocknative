import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import net.bedrocknative.content.*;

public class LocalPackCheck {
   public static void main(String[] args) throws Exception {
      Path root = Files.createTempDirectory("pack-check");
      try {
         Path dir = Files.createDirectory(root.resolve("local"));
         Path server = Files.createDirectories(root.resolve("server/textures"));
         Files.writeString(server.resolve("shared.png"), "server");
         Files.writeString(server.resolve("fallback.png"), "fallback");
         String manifest = "{\"header\":{\"uuid\":\"" + UUID.randomUUID() + "\",\"version\":[1,0,0]}}";
         Path folder = Files.createDirectories(dir.resolve("02-folder/textures"));
         Files.writeString(folder.getParent().resolve("manifest.json"), manifest);
         Files.writeString(folder.resolve("shared.png"), "folder");
         Files.writeString(dir.resolve("00-bad.zip"), "broken");
         try (var zip = new ZipOutputStream(Files.newOutputStream(dir.resolve("01-test.mcpack")))) {
            for (var entry : Map.of("manifest.json", manifest, "textures/shared.png", "local",
                  TextureData.ITEMS, "{\"texture_data\":{\"gem\":{\"textures\":\"textures/shared\"}}}",
                  TextureData.TERRAIN, "{\"texture_data\":{\"ore\":{\"textures\":[{\"path\":\"textures/shared\"}]}}}").entrySet()) {
               zip.putNextEntry(new ZipEntry(entry.getKey()));
               zip.write(entry.getValue().getBytes());
            }
         }
         var packs = LocalPacks.overlay(dir, 1, List.of(new FolderPack(server.getParent())));
         try {
            assert packs.size() == 3;
            var stack = PackStack.of(packs);
            assert new String(stack.texture("textures/shared").orElseThrow().data()).equals("local");
            assert new String(stack.texture("textures/fallback").orElseThrow().data()).equals("fallback");
            var items = TextureData.read(stack, TextureData.ITEMS);
            assert TextureData.resolve(items, "test:gem").equals(List.of("textures/shared"));
            assert TextureData.resolve(TextureData.read(stack, TextureData.TERRAIN), "test:ore").equals(List.of("textures/shared"));
            assert TextureData.resolve(items, "textures/shared.png").equals(List.of("textures/shared.png"));
            assert TextureData.resolve(items, "textures/../invalid") == null;
            assert TextureData.resolve(Map.of("gem", List.of("a"), "test:gem", List.of("b")), "test:gem").equals(List.of("b"));
         } finally {
            packs.forEach(PackSource::close);
         }
         LocalPacks.save(dir, List.of("02-folder", "01-test.mcpack", "../server", "02-folder"));
         assert LocalPacks.scan(dir).enabled().equals(List.of("02-folder", "01-test.mcpack"));
         var reordered = LocalPacks.overlay(dir, 1, List.of());
         try {
            assert new String(PackStack.of(reordered).texture("textures/shared").orElseThrow().data()).equals("folder");
         } finally {
            reordered.forEach(PackSource::close);
         }
         LocalPacks.save(dir, List.of());
         assert LocalPacks.overlay(dir, 1, List.of()).isEmpty();
         Path imports = root.resolve("imports");
         String first = LocalPacks.importPack(imports, dir.resolve("01-test.mcpack"));
         String second = LocalPacks.importPack(imports, dir.resolve("01-test.mcpack"));
         assert !first.equals(second);
         assert LocalPacks.preview(imports.resolve(first), "en_us").version().equals("1.0.0");
         assert LocalPacks.scan(imports).enabled().isEmpty();
         LocalPacks.save(imports, "Example.org:19132", List.of(second, first));
         assert LocalPacks.scan(imports, "example.org:19132").enabled().equals(List.of(second, first));
         assert LocalPacks.scan(imports, "example.org:19133").enabled().isEmpty();
         LocalPacks.reset(imports, "example.org:19132");
         assert LocalPacks.scan(imports, "example.org:19132").enabled().isEmpty();
         try {
            LocalPacks.importPack(imports, dir.resolve("00-bad.zip"));
            throw new AssertionError("Invalid archive imported");
         } catch (java.io.IOException expected) {
            assert LocalPacks.scan(imports).available().size() == 2;
         }
      } finally {
         try (var paths = Files.walk(root)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
         }
      }
   }
}
