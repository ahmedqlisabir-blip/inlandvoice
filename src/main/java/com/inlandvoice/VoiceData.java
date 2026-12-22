package com.inlandvoice;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public class VoiceData {
    public static class VoiceTrigger {
        public String id, kind, itemMode, dimension, itemId, npcUuid, npcName, sound, text;
        public double x, y, z, radius;
        public boolean once;
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = VoiceAudioPack.BASE_DIR.resolve("triggers.json");
    private static final List<VoiceTrigger> TRIGGERS = new ArrayList<>();
    private static final Set<String> FIRED = new HashSet<>();
    private static final Set<String> INSIDE_POS = new HashSet<>();

    private static final int COL_DIV = 0x4A3F5C, COL_HEAD = 0xA882E0, COL_TAG = 0x74B3C7, COL_TEXT = 0xE8DEC9;

    public static List<VoiceTrigger> getAll() { return TRIGGERS; }
    public static Set<String> getInsidePos() { return INSIDE_POS; }

    public static void load() {
        try {
            Files.createDirectories(VoiceAudioPack.BASE_DIR);
            if (!Files.exists(FILE)) { save(); return; }
            Type t = new TypeToken<List<VoiceTrigger>>() {}.getType();
            List<VoiceTrigger> loaded = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8), t);
            TRIGGERS.clear();
            if (loaded != null) TRIGGERS.addAll(loaded);
        } catch (Exception ignored) {}
        loadFired();
    }

    public static void save() {
        try {
            Files.createDirectories(VoiceAudioPack.BASE_DIR);
            Files.writeString(FILE, GSON.toJson(TRIGGERS), StandardCharsets.UTF_8);
        } catch (Exception ignored) {}
    }

    private static Path firedFile() {
        Minecraft mc = Minecraft.getInstance();
        String key = "default";
        if (mc.isLocalServer() && mc.getSingleplayerServer() != null)
            key = mc.getSingleplayerServer().getWorldData().getLevelName();
        else if (mc.getCurrentServer() != null) key = mc.getCurrentServer().ip;
        return VoiceAudioPack.BASE_DIR.resolve("fired_" + VoiceAudioPack.sanitize(key) + ".json");
    }

    public static void loadFired() {
        FIRED.clear();
        try {
            Path f = firedFile();
            if (!Files.exists(f)) return;
            Type t = new TypeToken<Set<String>>() {}.getType();
            Set<String> s = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), t);
            if (s != null) FIRED.addAll(s);
        } catch (Exception ignored) {}
    }

    public static void saveFired() {
        try {
            Files.createDirectories(VoiceAudioPack.BASE_DIR);
            Files.writeString(firedFile(), GSON.toJson(FIRED), StandardCharsets.UTF_8);
        } catch (Exception ignored) {}
    }

    public static void resetFired() { FIRED.clear(); INSIDE_POS.clear(); saveFired(); }
    public static boolean remove(String id) { boolean ok = TRIGGERS.removeIf(t -> t.id.equals(id)); if (ok) save(); return ok; }
    public static void addOrReplace(VoiceTrigger tr) { TRIGGERS.removeIf(t -> t.id.equals(tr.id)); TRIGGERS.add(tr); save(); }

    public static void trigger(VoiceTrigger tr) {
        if (tr.once && FIRED.contains(tr.id)) return;
        if (tr.once) { FIRED.add(tr.id); saveFired(); }
        playInlandEmpire(tr.sound, tr.text);
    }

    public static void playInlandEmpire(String sound, String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        VoiceAudioPack.playVoice(sound);
        Component div = Component.literal("──────────────────────────────").withStyle(Style.EMPTY.withColor(COL_DIV));
        MutableComponent head = Component.literal("ВНУТРЕННЯЯ ИМПЕРИЯ ").withStyle(Style.EMPTY.withColor(COL_HEAD).withBold(true))
                .append(Component.literal("[Предчувствие]").withStyle(Style.EMPTY.withColor(COL_TAG).withBold(false)));
        Component line = Component.literal("«" + text + "»").withStyle(Style.EMPTY.withColor(COL_TEXT).withItalic(true));
        mc.player.sendSystemMessage(div);
        mc.player.sendSystemMessage(head);
        mc.player.sendSystemMessage(line);
        mc.player.sendSystemMessage(div);
    }
}
