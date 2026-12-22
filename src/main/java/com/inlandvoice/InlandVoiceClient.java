package com.inlandvoice;

import com.inlandvoice.VoiceData.VoiceTrigger;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

@Mod.EventBusSubscriber(modid = InlandVoiceMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class InlandVoiceClient {
    private static boolean loaded = false;
    private static String lastWorld = "", lastHeldId = "";
    private static final Map<String, Integer> lastCounts = new HashMap<>();
    private static long lastUseMs = 0L, lastNpcMs = 0L;

    private static boolean canEdit(Minecraft mc) {
        return mc.player != null && mc.player.hasPermissions(2) && mc.player.isCreative();
    }

    private static String itemId(ItemStack s) {
        if (s.isEmpty()) return "";
        ResourceLocation rl = ForgeRegistries.ITEMS.getKey(s.getItem());
        return rl == null ? "" : rl.toString();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            lastWorld = ""; lastHeldId = ""; lastCounts.clear(); VoiceData.getInsidePos().clear(); return;
        }
        String wk = (mc.isLocalServer() && mc.getSingleplayerServer() != null)
                ? mc.getSingleplayerServer().getWorldData().getLevelName()
                : (mc.getCurrentServer() != null ? mc.getCurrentServer().ip : "default");
        if (!loaded || !wk.equals(lastWorld)) { loaded = true; lastWorld = wk; VoiceData.load(); }

        String dim = mc.level.dimension().location().toString();
        for (VoiceTrigger tr : VoiceData.getAll()) {
            if (!"POS".equals(tr.kind)) continue;
            if (tr.dimension != null && !tr.dimension.isEmpty() && !tr.dimension.equals(dim)) continue;
            double dx = mc.player.getX() - tr.x, dy = mc.player.getY() - tr.y, dz = mc.player.getZ() - tr.z;
            boolean inside = dx * dx + dy * dy + dz * dz <= tr.radius * tr.radius;
            if (inside && VoiceData.getInsidePos().add(tr.id)) VoiceData.trigger(tr);
            else if (!inside) VoiceData.getInsidePos().remove(tr.id);
        }

        String held = itemId(mc.player.getMainHandItem());
        if (!held.equals(lastHeldId)) {
            lastHeldId = held;
            if (!held.isEmpty()) for (VoiceTrigger tr : VoiceData.getAll())
                if ("ITEM".equals(tr.kind) && "HOLD".equals(tr.itemMode) && held.equals(tr.itemId)) VoiceData.trigger(tr);
        }

        if (mc.player.tickCount % 10 == 0) {
            Map<String, Integer> now = new HashMap<>();
            for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
                ItemStack s = mc.player.getInventory().getItem(i);
                if (!s.isEmpty()) now.merge(itemId(s), s.getCount(), Integer::sum);
            }
            for (VoiceTrigger tr : VoiceData.getAll()) {
                if ("ITEM".equals(tr.kind) && "PICKUP".equals(tr.itemMode))
                    if (now.getOrDefault(tr.itemId, 0) > lastCounts.getOrDefault(tr.itemId, 0)) VoiceData.trigger(tr);
            }
            lastCounts.clear(); lastCounts.putAll(now);
        }
    }

    @SubscribeEvent
    public static void onUseItem(PlayerInteractEvent.RightClickItem e) {
        if (!e.getLevel().isClientSide || e.getHand() != InteractionHand.MAIN_HAND) return;
        long now = System.currentTimeMillis(); if (now - lastUseMs < 1000L) return;
        String id = itemId(e.getItemStack());
        for (VoiceTrigger tr : VoiceData.getAll())
            if ("ITEM".equals(tr.kind) && "USE".equals(tr.itemMode) && id.equals(tr.itemId)) { lastUseMs = now; VoiceData.trigger(tr); }
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract e) {
        if (!e.getLevel().isClientSide || e.getHand() != InteractionHand.MAIN_HAND) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || e.getEntity() != mc.player) return;
        if (mc.player.isShiftKeyDown() && canEdit(mc)) return;
        long now = System.currentTimeMillis(); if (now - lastNpcMs < 800L) return;
        String uuid = e.getTarget().getUUID().toString();
        for (VoiceTrigger tr : VoiceData.getAll())
            if ("NPC".equals(tr.kind) && uuid.equals(tr.npcUuid)) { lastNpcMs = now; VoiceData.trigger(tr); }
    }

    @SubscribeEvent
    public static void onCommands(RegisterClientCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("iv")
            .requires(src -> canEdit(Minecraft.getInstance()))
            .then(Commands.literal("pos").then(Commands.argument("id", StringArgumentType.word())
                .then(Commands.argument("radius", DoubleArgumentType.doubleArg(0.5))
                .then(Commands.argument("once", BoolArgumentType.bool())
                .then(Commands.argument("sound", StringArgumentType.word())
                .then(Commands.argument("text", StringArgumentType.greedyString()).executes(ctx -> {
                    Minecraft mc = Minecraft.getInstance(); if (mc.player == null || mc.level == null) return 0;
                    VoiceTrigger tr = new VoiceTrigger();
                    tr.id = StringArgumentType.getString(ctx, "id"); tr.kind = "POS";
                    tr.dimension = mc.level.dimension().location().toString();
                    tr.x = mc.player.getX(); tr.y = mc.player.getY(); tr.z = mc.player.getZ();
                    tr.radius = DoubleArgumentType.getDouble(ctx, "radius");
                    tr.once = BoolArgumentType.getBool(ctx, "once");
                    tr.sound = StringArgumentType.getString(ctx, "sound");
                    tr.text = StringArgumentType.getString(ctx, "text");
                    VoiceData.addOrReplace(tr);
                    ctx.getSource().sendSuccess(() -> Component.literal("§d[IV] Локация сохранена: " + tr.id), false); return 1;
                })))))))
            .then(Commands.literal("item").then(Commands.argument("id", StringArgumentType.word())
                .then(Commands.argument("mode", StringArgumentType.word())
                .then(Commands.argument("once", BoolArgumentType.bool())
                .then(Commands.argument("sound", StringArgumentType.word())
                .then(Commands.argument("text", StringArgumentType.greedyString()).executes(ctx -> {
                    Minecraft mc = Minecraft.getInstance(); if (mc.player == null) return 0;
                    String held = itemId(mc.player.getMainHandItem());
                    if (held.isEmpty()) { ctx.getSource().sendFailure(Component.literal("Возьми предмет в руку!")); return 0; }
                    String mode = StringArgumentType.getString(ctx, "mode").toUpperCase(Locale.ROOT);
                    if (!mode.equals("HOLD") && !mode.equals("USE") && !mode.equals("PICKUP")) {
                        ctx.getSource().sendFailure(Component.literal("Режим: HOLD, USE или PICKUP.")); return 0;
                    }
                    VoiceTrigger tr = new VoiceTrigger();
                    tr.id = StringArgumentType.getString(ctx, "id"); tr.kind = "ITEM";
                    tr.itemMode = mode; tr.itemId = held;
                    tr.once = BoolArgumentType.getBool(ctx, "once");
                    tr.sound = StringArgumentType.getString(ctx, "sound");
                    tr.text = StringArgumentType.getString(ctx, "text");
                    VoiceData.addOrReplace(tr);
                    ctx.getSource().sendSuccess(() -> Component.literal("§d[IV] Предмет " + held + " сохранён!"), false); return 1;
                })))))))
            .then(Commands.literal("npc").then(Commands.argument("id", StringArgumentType.word())
                .then(Commands.argument("once", BoolArgumentType.bool())
                .then(Commands.argument("sound", StringArgumentType.word())
                .then(Commands.argument("text", StringArgumentType.greedyString()).executes(ctx -> {
                    Minecraft mc = Minecraft.getInstance(); Entity target = mc.crosshairPickEntity;
                    if (target == null) { ctx.getSource().sendFailure(Component.literal("Наведи прицел на нужного NPC!")); return 0; }
                    VoiceTrigger tr = new VoiceTrigger();
                    tr.id = StringArgumentType.getString(ctx, "id"); tr.kind = "NPC";
                    tr.npcUuid = target.getUUID().toString(); tr.npcName = target.getName().getString();
                    tr.once = BoolArgumentType.getBool(ctx, "once");
                    tr.sound = StringArgumentType.getString(ctx, "sound");
                    tr.text = StringArgumentType.getString(ctx, "text");
                    VoiceData.addOrReplace(tr);
                    ctx.getSource().sendSuccess(() -> Component.literal("§d[IV] Привязано к NPC '" + tr.npcName + "'!"), false); return 1;
                }))))))
            .then(Commands.literal("test").then(Commands.argument("sound", StringArgumentType.word())
                .then(Commands.argument("text", StringArgumentType.greedyString()).executes(ctx -> {
                    VoiceData.playInlandEmpire(StringArgumentType.getString(ctx, "sound"), StringArgumentType.getString(ctx, "text")); return 1;
                }))))
            .then(Commands.literal("list").executes(ctx -> {
                if (VoiceData.getAll().isEmpty()) { ctx.getSource().sendSuccess(() -> Component.literal("§7Пусто."), false); return 1; }
                for (VoiceTrigger tr : VoiceData.getAll()) {
                    String info = "POS".equals(tr.kind) ? String.format(Locale.US, "POS (%.0f,%.0f,%.0f R=%.1f)", tr.x, tr.y, tr.z, tr.radius)
                            : "NPC".equals(tr.kind) ? "NPC " + tr.npcName : "ITEM " + tr.itemId + " [" + tr.itemMode + "]";
                    ctx.getSource().sendSuccess(() -> Component.literal("§d" + tr.id + " §7| " + info + " | звук: " + tr.sound), false);
                }
                return 1;
            }))
            .then(Commands.literal("remove").then(Commands.argument("id", StringArgumentType.word()).executes(ctx -> {
                String id = StringArgumentType.getString(ctx, "id");
                if (VoiceData.remove(id)) ctx.getSource().sendSuccess(() -> Component.literal("§eУдалено: " + id), false);
                else ctx.getSource().sendFailure(Component.literal("Не найдено.")); return 1;
            })))
            .then(Commands.literal("reset").executes(ctx -> {
                VoiceData.resetFired(); ctx.getSource().sendSuccess(() -> Component.literal("§eОдноразовые сброшены."), false); return 1;
            }))
            .then(Commands.literal("reload").executes(ctx -> {
                VoiceAudioPack.syncAutoPack(); VoiceData.load(); Minecraft.getInstance().reloadResourcePacks();
                ctx.getSource().sendSuccess(() -> Component.literal("§a[IV] Звуки и триггеры перезагружены!"), false); return 1;
            }))
        );
    }
}
