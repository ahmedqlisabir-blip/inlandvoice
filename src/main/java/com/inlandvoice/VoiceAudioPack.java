package com.inlandvoice;

import com.google.gson.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;

@Mod.EventBusSubscriber(modid = InlandVoiceMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class VoiceAudioPack {
    public static final Path BASE_DIR = FMLPaths.CONFIGDIR.get().resolve("inlandvoice");
    public static final Path SOUNDS_DIR = BASE_DIR.resolve("sounds");
    private static final Path PACK_DIR = BASE_DIR.resolve("auto_pack");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Set<String> REGISTERED = new HashSet<>();
    private static SoundInstance currentVoice;

    public static String sanitize(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_");
    }

    public static void syncAutoPack() {
        try {
            Files.createDirectories(SOUNDS_DIR);
            Path target = PACK_DIR.resolve("assets").resolve(InlandVoiceMod.MODID).resolve("sounds");
            Files.createDirectories(target);
            Files.writeString(PACK_DIR.resolve("pack.mcmeta"),
                    "{\"pack\":{\"pack_format\":15,\"description\":\"Inland Voice Auto Pack\"}}", StandardCharsets.UTF_8);

            REGISTERED.clear();
            JsonObject soundsJson = new JsonObject();
            try (Stream<Path> stream = Files.list(SOUNDS_DIR)) {
                stream.filter(p -> p.toString().toLowerCase(Locale.ROOT).endsWith(".ogg")).forEach(src -> {
                    String raw = src.getFileName().toString();
                    String key = sanitize(raw.substring(0, raw.length() - 4));
                    if (key.isEmpty()) return;
                    try {
                        Files.copy(src, target.resolve(key + ".ogg"), StandardCopyOption.REPLACE_EXISTING);
                        JsonObject entry = new JsonObject();
                        entry.addProperty("category", "voice");
                        JsonArray arr = new JsonArray();
                        JsonObject snd = new JsonObject();
                        snd.addProperty("name", InlandVoiceMod.MODID + ":" + key);
                        snd.addProperty("stream", true);
                        arr.add(snd);
                        entry.add("sounds", arr);
                        soundsJson.add(key, entry);
                        REGISTERED.add(key);
                    } catch (Exception ignored) {}
                });
            }
            Files.writeString(PACK_DIR.resolve("assets").resolve(InlandVoiceMod.MODID).resolve("sounds.json"),
                    GSON.toJson(soundsJson), StandardCharsets.UTF_8);
        } catch (Exception ignored) {}
    }

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) return;
        event.addRepositorySource(consumer -> {
            syncAutoPack();
            Pack pack = Pack.readMetaAndCreate(
                    "inlandvoice_auto", Component.literal("Inland Voice Audio"), true,
                    name -> new PathPackResources(name, PACK_DIR, true),
                    PackType.CLIENT_RESOURCES, Pack.Position.TOP, PackSource.BUILT_IN);
            if (pack != null) consumer.accept(pack);
        });
    }

    public static void playVoice(String soundName) {
        Minecraft mc = Minecraft.getInstance();
        if (currentVoice != null) { mc.getSoundManager().stop(currentVoice); currentVoice = null; }
        String key = sanitize(soundName == null ? "" : soundName.replace(".ogg", ""));
        if (!key.isEmpty() && REGISTERED.contains(key)) {
            SoundEvent se = SoundEvent.createVariableRangeEvent(new ResourceLocation(InlandVoiceMod.MODID, key));
            currentVoice = SimpleSoundInstance.forUI(se, 1.0F, 1.0F);
        } else {
            currentVoice = SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_CHIME, 0.55F, 0.85F);
        }
        mc.getSoundManager().play(currentVoice);
    }
}
