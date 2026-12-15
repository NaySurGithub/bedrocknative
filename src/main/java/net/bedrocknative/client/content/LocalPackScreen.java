package net.bedrocknative.client.content;

import com.mojang.blaze3d.Blaze3D;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import java.util.Collections;
import java.util.List;
import net.bedrocknative.BedrockNative;
import net.bedrocknative.content.LocalPacks;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

public final class LocalPackScreen extends Screen {
   private final Screen parent;
   private final Path directory;
   private final List<String> enabled = new ArrayList<>();
   private List<String> available = List.of();
   private int page;
   private int pages;
   private boolean loaded;
   private boolean error;
   private final String server = ServerPacks.address();
   private boolean inherit;
   private boolean importing;
   private int generation;
   private final Map<Integer, Identifier> icons = new HashMap<>();
   private static int nextIcon;

   private static Component label(String key) {
      return Component.translatable("bedrocknative.packs." + key);
   }

   public static void register() {
      ScreenEvents.AFTER_INIT.register((minecraft, screen, width, height) -> {
         if (screen instanceof OptionsScreen) {
            var widgets = Screens.getWidgets(screen);
            widgets.removeIf(PackButton.class::isInstance);
            widgets.add(new PackButton(width, button -> minecraft.gui.setScreen(
               new LocalPackScreen(screen, minecraft.gameDirectory.toPath().resolve("bedrock-resourcepacks")))));
         }
      });
   }

   private static final class PackButton extends Button.Plain {
      PackButton(int width, Button.OnPress press) {
         super(width - 110, 4, 106, 20, label("title"), press, DEFAULT_NARRATION);
      }
   }

   private LocalPackScreen(Screen parent, Path directory) {
      super(label("title"));
      this.parent = parent;
      this.directory = directory;
      inherit = !server.isBlank() && !LocalPacks.hasProfile(directory, server);
   }

   private void scan() {
      try {
         var selection = LocalPacks.scan(directory, inherit ? "" : server);
         available = selection.available();
         if (!loaded) enabled.addAll(selection.enabled());
         enabled.retainAll(available);
         loaded = true;
         error = false;
      } catch (IOException e) {
         error = true;
         BedrockNative.LOGGER.warn("Cannot read local packs", e);
      }
   }

   private Button button(Component text, int x, int y, int width, Runnable action) {
      return addRenderableWidget(Button.builder(text, b -> action.run()).bounds(x, y, width, 20).build());
   }

   @Override
   protected void init() {
      clearIcons();
      if (!loaded) scan();
      int w = Math.min(390, width - 16);
      int x = (width - w) / 2;
      int rows = Math.max(1, (height - 122) / 23);
      if (!server.isBlank()) {
         var scope = button(label(inherit ? "global" : "custom"), width / 2 - 100, 19, 200, () -> {
            inherit = !inherit;
            loaded = false;
            enabled.clear();
            rebuildWidgets();
         });
         scope.setTooltip(Tooltip.create(Component.literal(server)));
      }
      pages = Math.max(1, Math.ceilDiv(available.size(), rows));
      page = Math.clamp(page, 0, pages - 1);
      List<String> names = new ArrayList<>(enabled);
      for (String name : available) if (!enabled.contains(name)) names.add(name);
      for (int i = page * rows; i < Math.min(names.size(), (page + 1) * rows); i++) {
         String name = names.get(i);
         int index = enabled.indexOf(name);
         int y = 44 + (i % rows) * 23;
         boolean active = index >= 0;
         Component status = label(active ? "on" : "off").copy().withColor(active ? 0x9FE870 : 0xCCCCCC);
         Runnable toggle = () -> {
            inherit = false;
            if (active) enabled.remove(name);
            else enabled.add(name);
            rebuildWidgets();
         };
         button(status, x, y, 65, toggle);
         Button row = button(Component.literal(name), x + 92, y, w - 140, toggle);
         row.setTooltip(Tooltip.create(Component.literal(name)));
         preview(name, row, y);
         for (int direction : new int[]{-1, 1}) {
            int target = index + direction;
            Button move = button(Component.literal(direction < 0 ? "↑" : "↓"), x + w - (direction < 0 ? 45 : 21), y, 21, () -> {
               inherit = false;
               Collections.swap(enabled, index, target);
               page = target / rows;
               rebuildWidgets();
            });
            move.active = active && target >= 0 && target < enabled.size();
            move.setTooltip(Tooltip.create(label(direction < 0 ? "up" : "down")));
         }
      }
      int y = height - 68;
      button(label("folder"), x, y, 106, () -> Blaze3D.openUri(directory.toUri()));
      button(label("refresh"), x + w - 106, y, 106, () -> { scan(); rebuildWidgets(); });
      if (pages > 1) {
         button(Component.literal("<"), width / 2 - 43, y, 18, () -> { page--; rebuildWidgets(); }).active = page > 0;
         button(Component.literal(">"), width / 2 + 25, y, 18, () -> { page++; rebuildWidgets(); }).active = page + 1 < pages;
      }
      button(CommonComponents.GUI_CANCEL, width / 2 - 104, height - 26, 100, this::onClose);
      button(CommonComponents.GUI_DONE, width / 2 + 4, height - 26, 100, this::save).active = loaded && !importing;
   }

   private void preview(String name, Button row, int y) {
      int request = generation;
      String language = minecraft.options.languageCode;
      CompletableFuture.supplyAsync(() -> {
         try {
            return LocalPacks.preview(directory.resolve(name), language);
         } catch (IOException | RuntimeException e) {
            return null;
         }
      }, Util.ioPool()).thenAcceptAsync(info -> {
         if (generation != request || info == null) return;
         String title = info.title().equals("pack.name") ? name : info.title();
         row.setMessage(Component.literal(title));
         String details = title + "  v" + info.version() + "\n" + name;
         if (!info.authors().isBlank()) details += "\n" + info.authors();
         if (!info.description().isBlank()) details += "\n" + info.description();
         row.setTooltip(Tooltip.create(Component.literal(details.substring(0, Math.min(600, details.length())))));
         var icon = info.icon();
         if (icon != null) {
            icons.put(y, BedrockTextures.registerArgb("pack_preview/" + nextIcon++, icon.width(), icon.height(), icon.argb(), name));
         }
      }, minecraft);
   }

   private void clearIcons() {
      generation++;
      icons.values().forEach(BedrockTextures::releaseAfterTick);
      icons.clear();
   }

   @Override
   public void removed() {
      clearIcons();
      super.removed();
   }

   @Override
   public void onFilesDrop(List<Path> files) {
      if (importing || files.isEmpty()) return;
      importing = true;
      rebuildWidgets();
      CompletableFuture.supplyAsync(() -> {
         List<String> added = new ArrayList<>();
         for (Path file : files) {
            try {
               added.add(LocalPacks.importPack(directory, file));
            } catch (IOException | RuntimeException e) {
               BedrockNative.LOGGER.warn("Could not import {}: {}", file, e.getMessage());
            }
         }
         return added;
      }, Util.ioPool()).thenAcceptAsync(added -> {
         importing = false;
         if (minecraft.gui.screen() != this) return;
         scan();
         error |= added.size() != files.size();
         if (!added.isEmpty()) {
            inherit = false;
            enabled.addAll(0, added);
            page = 0;
         }
         rebuildWidgets();
      }, minecraft);
   }

   private void save() {
      try {
         if (inherit) LocalPacks.reset(directory, server);
         else LocalPacks.save(directory, server, enabled);
         if (server.equals(ServerPacks.address())) ServerPacks.reloadLocal();
         onClose();
      } catch (IOException e) {
         error = true;
         BedrockNative.LOGGER.warn("Cannot save local pack selection", e);
      }
   }

   @Override
   public void onClose() {
      minecraft.gui.setScreen(parent);
   }

   @Override
   public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
      super.extractRenderState(graphics, mouseX, mouseY, delta);
      centered(graphics, title, 6, -1);
      if (server.isBlank()) centered(graphics, label("priority"), 26, 0xFFBBBBBB);
      int x = (width - Math.min(390, width - 16)) / 2 + 68;
      icons.forEach((y, id) -> graphics.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0F, 0F, 20, 20, 20, 20, 20, 20, -1));
      if (available.isEmpty()) centered(graphics, label("empty"), height / 2 - 18, -1);
      if (pages > 1) centered(graphics, Component.literal((page + 1) + "/" + pages), height - 62, -1);
      centered(graphics, label(importing ? "importing" : error ? "error" : server.isBlank() ? "next" : "apply"), height - 40, error ? 0xFFFF7777 : 0xFFCCCCCC);
   }

   private void centered(GuiGraphicsExtractor graphics, Component text, int y, int color) {
      graphics.text(font, text, (width - font.width(text)) / 2, y, color, true);
   }
}
