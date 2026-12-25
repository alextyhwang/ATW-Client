package com.atw.optimalzone;

import com.atw.optimalzone.command.OverlayCommand;
import com.atw.optimalzone.lunar.LunarMap;
import com.atw.optimalzone.lunar.TwoMaps;
import com.atw.optimalzone.render.AfterShaders;
import com.atw.optimalzone.render.BedwarsBaseAlertManager;
import com.atw.optimalzone.render.OccludedPlayerRenderer;
import com.atw.optimalzone.render.OptimalZoneRenderer;
import com.atw.optimalzone.render.PlayerMinimapRenderer;
import com.atw.optimalzone.render.ProjectileTrajectoryRenderer;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Team;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.MovingObjectPosition;
import net.weavemc.api.ModInitializer;
import net.weavemc.api.command.CommandBus;
import net.weavemc.api.event.ChatEvent;
import net.weavemc.api.event.EventBus;
import net.weavemc.api.event.KeyboardEvent;
import net.weavemc.api.event.RenderGameOverlayEvent;
import net.weavemc.api.event.RenderLivingEvent;
import net.weavemc.api.event.RenderWorldEvent;
import net.weavemc.api.event.TickEvent;
import net.weavemc.api.event.WorldEvent;
import org.lwjgl.input.Mouse;

import java.util.Collection;
import java.util.UUID;

public class OptimalZoneMod implements ModInitializer {
    // Same aqua/reset text, without initializing Minecraft enums during preInit.
    public static final String PREFIX = "\u00a7b[ATW's Overlay] \u00a7r";
    private static final long OPTIMAL_ZONE_HIT_WINDOW_MILLIS = 650L;
    private static final long DAMAGE_SOUND_COOLDOWN_MILLIS = 650L;

    private OptimalZoneRenderer optimalZoneRenderer;
    private ProjectileTrajectoryRenderer trajectoryRenderer;
    private OccludedPlayerRenderer occludedPlayerRenderer;
    private BedwarsBaseAlertManager bedwarsBaseAlertManager;
    private PlayerMinimapRenderer minimapRenderer;
    // Commands, keys and the menu page all change this one object.
    private OverlayConfig config = new OverlayConfig(null);
    private boolean renderingOccludedPlayerOverlay;
    private long lastFightCheckMillis;
    private int recentOptimalZoneTargetId = -1;
    private long recentOptimalZoneAimMillis;
    private int lastDamageSoundTargetId = -1;
    private long lastDamageSoundMillis;

    @Override
    public void init() {
        config = OverlayConfig.load();
        optimalZoneRenderer = new OptimalZoneRenderer(this);
        trajectoryRenderer = new ProjectileTrajectoryRenderer(this);
        occludedPlayerRenderer = new OccludedPlayerRenderer(this);
        com.atw.optimalzone.crowd.Game.use(this);
        com.atw.optimalzone.crowd.Bodies.walls = config.behindWalls;
        java.util.function.Consumer<Runnable> outline = OverlayPart.OUTLINES.guard(Runnable::run);
        occludedPlayerRenderer.later = work -> AfterShaders.behind(() -> outline.accept(work));
        bedwarsBaseAlertManager = new BedwarsBaseAlertManager(this);
        minimapRenderer = new PlayerMinimapRenderer(this, bedwarsBaseAlertManager);
        applyMapChoices();
        CommandBus.register(new OverlayCommand(this, "atwoverlay", OverlayCommand.Action.STATUS));
        CommandBus.register(new OverlayCommand(this, "toggleoptimalzone", OverlayCommand.Action.TOGGLE_OPTIMAL_ZONE));
        CommandBus.register(new OverlayCommand(this, "togglechams", OverlayCommand.Action.TOGGLE_CHAMS));
        CommandBus.register(new OverlayCommand(this, "toggleminimap", OverlayCommand.Action.TOGGLE_MINIMAP));
        CommandBus.register(new OverlayCommand(this, "togglebigmap", OverlayCommand.Action.TOGGLE_BIG_MAP));
        CommandBus.register(new OverlayCommand(this, "toggleinvisoverlay", OverlayCommand.Action.TOGGLE_INVIS_OVERLAY));
        // ATW LevelHead owns the package-wide Lunar command packet bridge.
        EventBus.subscribe(RenderLivingEvent.Pre.class, OverlayPart.OUTLINES.guard(occludedPlayerRenderer::renderPre));
        EventBus.subscribe(RenderLivingEvent.Post.class, OverlayPart.OUTLINES.guard(occludedPlayerRenderer::renderPost));
        EventBus.subscribe(RenderLivingEvent.Post.class, AfterShaders.later(OverlayPart.ZONE.guard(optimalZoneRenderer::render)));
        EventBus.subscribe(RenderWorldEvent.class, AfterShaders.later(OverlayPart.PATHS.guard(trajectoryRenderer::render)));
        EventBus.subscribe(RenderGameOverlayEvent.Post.class, OverlayPart.MAP.guard(minimapRenderer::render));
        java.util.function.Consumer<Object> picture = OverlayPart.MAP.guard(nothing -> minimapRenderer.beforeWorld());
        AfterShaders.first(() -> picture.accept(null));
        LunarMap.use(minimapRenderer::paint, this::profile, () -> !OverlayPart.MAP.isOff());
        EventBus.subscribe(KeyboardEvent.class, OverlayPart.MAP.guard(minimapRenderer::onKey));
        EventBus.subscribe(TickEvent.Post.class, OverlayPart.MAP.guard(minimapRenderer::onTick));
        EventBus.subscribe(TickEvent.Post.class, OverlayPart.ALERTS.guard(bedwarsBaseAlertManager::onTick));
        EventBus.subscribe(ChatEvent.Received.class, OverlayPart.ALERTS.guard(bedwarsBaseAlertManager::onChatReceived));
        EventBus.subscribe(WorldEvent.Load.class, OverlayPart.ALERTS.guard(bedwarsBaseAlertManager::onWorldLoad));
        EventBus.subscribe(WorldEvent.Unload.class, OverlayPart.ALERTS.guard(bedwarsBaseAlertManager::onWorldUnload));
        EventBus.subscribe(WorldEvent.Unload.class, event -> trajectoryRenderer.disconnectTrajectoryPreparation());
        EventBus.subscribe(TickEvent.Post.class, this::onTick);
        EventBus.subscribe(TickEvent.Post.class, OverlayPart.MAP.guard(event -> joinMaps()));
        OverlayPart.chat = text -> sendChat(EnumChatFormatting.YELLOW + text);
        OverlaySettings.mod = this;
        log("Loaded.");
    }

    public OverlayConfig config() {
        return config;
    }

    /** Call after changing the config: the change shows at once and lasts. */
    public void changed() {
        com.atw.optimalzone.crowd.Bodies.walls = config.behindWalls;
        OverlayPart.retryAll();
        applyMapChoices();
        config.save();
    }

    // ---- One minimap, Lunar's mod with our map

    private boolean mapsJoined;
    private int waited;

    /** Lunar is about to read a profile. One in which its minimap was never moved gets our place. */
    private void profile(JsonObject saved) {
        if (config.joined && !TwoMaps.placed(saved)) place(saved);
    }

    private void place(JsonObject saved) {
        ScaledResolution size = new ScaledResolution(Minecraft.getMinecraft());
        TwoMaps.place(saved, config.place, size.getScaledWidth(), size.getScaledHeight());
    }

    /** Once in the life of the settings file, and as soon as Lunar has read its own. */
    private void joinMaps() {
        if (mapsJoined) {
            // Lunar's card switches it too, and the launcher reads our file. A server's word is not the player's.
            if (LunarMap.on() == config.minimap || LunarMap.locked()) return;
            config.minimap = !config.minimap;
            config.save();
            return;
        }
        if (!LunarMap.linked() || LunarMap.read().entrySet().isEmpty() && ++waited < 40) return;
        mapsJoined = true;
        if (!config.joined) {
            JsonObject saved = new JsonParser().parse(LunarMap.read().toString()).getAsJsonObject();
            ScaledResolution size = new ScaledResolution(Minecraft.getMinecraft());
            TwoMaps.join(saved, config, size.getScaledWidth(), size.getScaledHeight());
            config.joined = true;
            LunarMap.load(saved);
            LunarMap.save();
            changed();
            log("Lunar's minimap and ours are one now.");
        } else if (LunarMap.on() != config.minimap) LunarMap.turn(config.minimap); // The launcher's switch.
        freeMapKey();
    }

    private void freeMapKey() {
        if (LunarMap.linked() && config.bigMapKey != 0) LunarMap.freeKey("KEY_" + org.lwjgl.input.Keyboard.getKeyName(config.bigMapKey));
    }

    private void applyMapChoices() {
        if (minimapRenderer.isTerrainEnabled() != config.terrain) minimapRenderer.toggleTerrain();
        minimapRenderer.setDiorama(config.diorama);
        minimapRenderer.setRooms(config.rooms);
        minimapRenderer.setZooms(config.smallZoom, config.bigZoom);
    }

    public PlayerMinimapRenderer minimap() {
        return minimapRenderer;
    }

    /** Everything of Overlay's at once: off, or back to what was on. */
    public void toggle() {
        config.minimap = isMinimapEnabled();
        boolean on = config.flipAll();
        LunarMap.turn(config.minimap);
        changed();
        sendChat(EnumChatFormatting.YELLOW + "Overlay " + (on ? "enabled." : "disabled."));
    }

    public boolean isOptimalZoneEnabled() {
        return config.optimalZone;
    }

    public boolean isProjectilesEnabled() {
        return config.projectiles;
    }

    public boolean isChamsEnabled() {
        return config.outlines && config.chams;
    }

    public boolean isMinimapEnabled() {
        return LunarMap.linked() ? LunarMap.on() : config.minimap;
    }

    public boolean isInvisOverlayEnabled() {
        return config.outlines && config.invisible;
    }

    public boolean shouldRenderProjectiles() {
        return config.projectiles;
    }

    public boolean shouldRenderChams() {
        Minecraft mc = Minecraft.getMinecraft();
        return isChamsEnabled() && mc != null && mc.thePlayer != null && mc.theWorld != null && !mc.gameSettings.hideGUI;
    }

    public boolean shouldRenderMinimap() {
        Minecraft mc = Minecraft.getMinecraft();
        return isMinimapEnabled() && mc != null && mc.thePlayer != null && mc.theWorld != null && !mc.gameSettings.hideGUI;
    }

    public boolean shouldRenderInvisOverlay() {
        Minecraft mc = Minecraft.getMinecraft();
        return isInvisOverlayEnabled() && mc != null && mc.thePlayer != null && mc.theWorld != null && !mc.gameSettings.hideGUI;
    }

    public boolean isRenderingOccludedPlayerOverlay() {
        return renderingOccludedPlayerOverlay;
    }

    public void setRenderingOccludedPlayerOverlay(boolean renderingOccludedPlayerOverlay) {
        this.renderingOccludedPlayerOverlay = renderingOccludedPlayerOverlay;
    }

    public void toggleOptimalZone() {
        config.optimalZone = !config.optimalZone;
        changed();
        sendModuleState("Optimal Zone", config.optimalZone);
    }

    public void toggleProjectiles() {
        config.projectiles = !config.projectiles;
        changed();
        sendModuleState("Projectiles", config.projectiles);
    }

    public void toggleChams() {
        config.chams = !isChamsEnabled();
        if (config.chams && !config.outlines) {
            config.outlines = true;
            config.invisible = false;
        }
        changed();
        sendModuleState("Chams", config.chams);
    }

    public void trajectoryPreparationCommand(String action) {
        if ("on".equals(action) || "off".equals(action)) {
            trajectoryRenderer.setTrajectoryPreparation("on".equals(action));
        } else if ("clear".equals(action)) {
            trajectoryRenderer.clearTrajectoryPreparation();
        }
        sendTrajectoryPreparationStatus();
    }

    public boolean isTrajectoryPreparationOn() {
        return trajectoryRenderer.isTrajectoryPreparationRequested();
    }

    public void setTrajectoryPreparation(boolean on) {
        trajectoryRenderer.setTrajectoryPreparation(on);
    }

    public void sendTrajectoryPreparationStatus() {
        for (String line : trajectoryRenderer.trajectoryPreparationStatus()) {
            sendChat(EnumChatFormatting.YELLOW + line);
        }
    }

    public void toggleMinimap() {
        boolean on = !isMinimapEnabled();
        turnMinimap(on);
        if (isMinimapEnabled() != on) sendChat(EnumChatFormatting.YELLOW + "This server decides about the minimap.");
        else sendModuleState("Minimap", on);
    }

    void turnMinimap(boolean on) {
        config.minimap = on;
        LunarMap.turn(on);
        changed();
    }

    public void toggleBigMap() {
        minimapRenderer.toggleExpandedMap();
        sendChat(EnumChatFormatting.YELLOW + "Expanded map "
                + (minimapRenderer.isExpandedMapOpen() ? "opened." : "closed."));
    }

    public void zoomMap(String action) {
        sendChat(EnumChatFormatting.YELLOW + "Map zoom " + minimapRenderer.zoom(action));
    }

    public void toggleMinimapTerrain() {
        config.terrain = !config.terrain;
        changed();
        sendChat(EnumChatFormatting.YELLOW + "Minimap terrain "
                + (config.terrain ? "enabled." : "disabled (markers only)."));
    }

    public void setMinimapStyle(String style) {
        config.diorama = style.isEmpty() ? !config.diorama : "diorama".equals(style);
        changed();
        sendChat(EnumChatFormatting.YELLOW + "Minimap style set to " + minimapRenderer.mapStyle() + ".");
    }

    public void sendMinimapPerformance() {
        String[] lines = minimapRenderer.performanceSummaryLines();
        for (String line : lines) {
            sendChat(EnumChatFormatting.YELLOW + line);
        }
    }

    public void resetMinimapPerformance() {
        minimapRenderer.resetPerformance();
        sendChat(EnumChatFormatting.YELLOW + "Minimap performance counters reset.");
    }

    public void toggleInvisOverlay() {
        config.invisible = !isInvisOverlayEnabled();
        if (config.invisible && !config.outlines) {
            config.outlines = true;
            config.chams = false;
        }
        changed();
        sendModuleState("Invis Overlay", config.invisible);
    }

    public void sendStatus() {
        sendChat(EnumChatFormatting.YELLOW
                + "Optimal Zone: " + state(config.optimalZone)
                + EnumChatFormatting.GRAY + " | "
                + EnumChatFormatting.YELLOW + "Projectiles: " + state(config.projectiles)
                + EnumChatFormatting.GRAY + " | "
                + EnumChatFormatting.YELLOW + "Chams: " + state(isChamsEnabled())
                + EnumChatFormatting.GRAY + " | "
                + EnumChatFormatting.YELLOW + "Minimap: " + state(isMinimapEnabled())
                + EnumChatFormatting.GRAY + " | "
                + EnumChatFormatting.YELLOW + "Big Map: " + state(minimapRenderer.isExpandedMapOpen())
                + EnumChatFormatting.GRAY + " | "
                + EnumChatFormatting.YELLOW + "Terrain: " + state(minimapRenderer.isTerrainEnabled())
                + " (" + minimapRenderer.mapStyle() + ")"
                + EnumChatFormatting.GRAY + " | "
                + EnumChatFormatting.YELLOW + "Invis Overlay: " + state(isInvisOverlayEnabled())
                + EnumChatFormatting.GRAY + " | "
                + EnumChatFormatting.YELLOW + "Base Alerts: " + state(config.alerts));
        sendTrajectoryPreparationStatus();
    }

    public void debugTargetEntity() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.thePlayer == null || mc.theWorld == null) {
            sendChat(EnumChatFormatting.YELLOW + "Debug target unavailable: world/player is not loaded.");
            return;
        }

        MovingObjectPosition hit = mc.objectMouseOver;
        if (hit == null || hit.entityHit == null) {
            sendChat(EnumChatFormatting.YELLOW + "No entity under crosshair. Aim at a player/NPC and run /atwoverlay debugtarget.");
            return;
        }

        Entity entity = hit.entityHit;
        String report = buildEntityDebugReport(mc, entity, hit);
        for (String line : report.split("\n")) {
            log(line);
        }

        sendChat(EnumChatFormatting.YELLOW + "Debugged target: "
                + EnumChatFormatting.WHITE + safe(entity.getName())
                + EnumChatFormatting.GRAY + " | "
                + EnumChatFormatting.YELLOW + "class: "
                + EnumChatFormatting.WHITE + entity.getClass().getName());
        sendChat(EnumChatFormatting.YELLOW + "id: "
                + EnumChatFormatting.WHITE + entity.getEntityId()
                + EnumChatFormatting.GRAY + " | "
                + EnumChatFormatting.YELLOW + "uuid: "
                + EnumChatFormatting.WHITE + safeUuid(entity.getUniqueID()));
        if (entity instanceof EntityPlayer) {
            EntityPlayer player = (EntityPlayer) entity;
            sendChat(EnumChatFormatting.YELLOW + "real player: "
                    + EnumChatFormatting.WHITE + OverlayPlayerClassifier.shouldTreatAsRealPlayer(player)
                    + EnumChatFormatting.GRAY + " | "
                    + EnumChatFormatting.YELLOW + "reason: "
                    + EnumChatFormatting.WHITE + OverlayPlayerClassifier.realPlayerReason(player));
        }
        sendChat(EnumChatFormatting.YELLOW + "Full entity dump written to latest.log with [ATW's Overlay] prefix.");
    }

    public boolean shouldRenderNow() {
        Minecraft mc = Minecraft.getMinecraft();
        if (!config.optimalZone || mc == null || mc.thePlayer == null || mc.theWorld == null || mc.gameSettings.hideGUI) {
            return false;
        }

        if (Mouse.isButtonDown(0)) {
            lastFightCheckMillis = System.currentTimeMillis();
            return true;
        }

        return System.currentTimeMillis() - lastFightCheckMillis <= 1000L;
    }

    public void recordOptimalZoneAim(EntityPlayer target) {
        if (target == null || OptimalZoneMod.isSelf(target)) {
            return;
        }

        recentOptimalZoneTargetId = target.getEntityId();
        recentOptimalZoneAimMillis = System.currentTimeMillis();
    }

    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (!config.optimalZone || mc == null || mc.thePlayer == null || mc.theWorld == null) {
            return;
        }

        long now = System.currentTimeMillis();
        if (recentOptimalZoneTargetId < 0 || now - recentOptimalZoneAimMillis > OPTIMAL_ZONE_HIT_WINDOW_MILLIS) {
            return;
        }

        Entity entity = mc.theWorld.getEntityByID(recentOptimalZoneTargetId);
        if (!(entity instanceof EntityPlayer)) {
            return;
        }

        EntityPlayer target = (EntityPlayer) entity;
        if (target.hurtTime <= 0 || !target.isEntityAlive()) {
            return;
        }

        if (target.getEntityId() == lastDamageSoundTargetId && now - lastDamageSoundMillis < DAMAGE_SOUND_COOLDOWN_MILLIS) {
            return;
        }

        mc.thePlayer.playSound("game.player.hurt", 0.7F, 0.82F);
        lastDamageSoundTargetId = target.getEntityId();
        lastDamageSoundMillis = now;
    }

    public void sendChat(String message) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.thePlayer != null) {
            mc.thePlayer.addChatMessage(new ChatComponentText(PREFIX + message));
        }
    }

    private String buildEntityDebugReport(Minecraft mc, Entity entity, MovingObjectPosition hit) {
        StringBuilder report = new StringBuilder();
        report.append("=== Entity Debug Target Begin ===\n");
        report.append("hit.type=").append(hit.typeOfHit).append("\n");
        appendEntityBasics(report, mc, entity);

        if (entity instanceof EntityLivingBase) {
            appendLivingInfo(report, (EntityLivingBase) entity);
        }

        if (entity instanceof EntityPlayer) {
            appendPlayerInfo(report, mc, (EntityPlayer) entity);
        }

        appendNbtInfo(report, entity);
        report.append("=== Entity Debug Target End ===");
        return report.toString();
    }

    private void appendEntityBasics(StringBuilder report, Minecraft mc, Entity entity) {
        report.append("class=").append(entity.getClass().getName()).append("\n");
        report.append("simpleClass=").append(entity.getClass().getSimpleName()).append("\n");
        report.append("entityId=").append(entity.getEntityId()).append("\n");
        report.append("uuid=").append(safeUuid(entity.getUniqueID())).append("\n");
        report.append("name=").append(safe(entity.getName())).append("\n");
        report.append("displayName.formatted=").append(componentFormatted(entity.getDisplayName())).append("\n");
        report.append("displayName.unformatted=").append(componentUnformatted(entity.getDisplayName())).append("\n");
        report.append("customNameTag=").append(safe(entity.getCustomNameTag())).append("\n");
        report.append("hasCustomName=").append(entity.hasCustomName()).append("\n");
        report.append("isSelf=").append(isSelf(entity)).append("\n");
        report.append("isDead=").append(entity.isDead).append("\n");
        report.append("isInvisible=").append(entity.isInvisible()).append("\n");
        report.append("isInvisibleToLocalPlayer=").append(entity.isInvisibleToPlayer(mc.thePlayer)).append("\n");
        report.append("ticksExisted=").append(entity.ticksExisted).append("\n");
        report.append("pos=").append(format(entity.posX)).append(",").append(format(entity.posY)).append(",").append(format(entity.posZ)).append("\n");
        report.append("lastTickPos=").append(format(entity.lastTickPosX)).append(",").append(format(entity.lastTickPosY)).append(",").append(format(entity.lastTickPosZ)).append("\n");
        report.append("motion=").append(format(entity.motionX)).append(",").append(format(entity.motionY)).append(",").append(format(entity.motionZ)).append("\n");
        report.append("rotationYaw=").append(format(entity.rotationYaw)).append("\n");
        report.append("rotationPitch=").append(format(entity.rotationPitch)).append("\n");
        report.append("width=").append(format(entity.width)).append("\n");
        report.append("height=").append(format(entity.height)).append("\n");
        report.append("onGround=").append(entity.onGround).append("\n");
        report.append("dimension=").append(entity.dimension).append("\n");
        report.append("ridingEntity=").append(entity.ridingEntity == null ? "null" : entity.ridingEntity.getClass().getName() + "#" + entity.ridingEntity.getEntityId()).append("\n");
        report.append("riddenByEntity=").append(entity.riddenByEntity == null ? "null" : entity.riddenByEntity.getClass().getName() + "#" + entity.riddenByEntity.getEntityId()).append("\n");
    }

    private void appendLivingInfo(StringBuilder report, EntityLivingBase living) {
        report.append("living.isEntityAlive=").append(living.isEntityAlive()).append("\n");
        report.append("living.health=").append(format(living.getHealth())).append("\n");
        report.append("living.maxHealth=").append(format(living.getMaxHealth())).append("\n");
        report.append("living.hurtTime=").append(living.hurtTime).append("\n");
        report.append("living.maxHurtTime=").append(living.maxHurtTime).append("\n");
        report.append("living.deathTime=").append(living.deathTime).append("\n");
    }

    private void appendPlayerInfo(StringBuilder report, Minecraft mc, EntityPlayer player) {
        report.append("player.gameProfile.name=").append(safe(player.getGameProfile().getName())).append("\n");
        report.append("player.gameProfile.id=").append(safeUuid(player.getGameProfile().getId())).append("\n");
        appendGameProfileProperties(report, player.getGameProfile());
        appendTeamInfo(report, player);
        appendOverlayPlayerClassifierInfo(report, player);
        appendNetworkPlayerInfo(report, mc, player);
        report.append("player.sleeping=").append(player.isPlayerSleeping()).append("\n");
        report.append("player.capabilities.isCreativeMode=").append(player.capabilities.isCreativeMode).append("\n");
        report.append("player.capabilities.allowFlying=").append(player.capabilities.allowFlying).append("\n");
        report.append("player.capabilities.isFlying=").append(player.capabilities.isFlying).append("\n");
    }

    private void appendGameProfileProperties(StringBuilder report, GameProfile profile) {
        if (profile == null || profile.getProperties() == null || profile.getProperties().isEmpty()) {
            report.append("player.gameProfile.properties=<empty>\n");
            return;
        }

        report.append("player.gameProfile.properties.keys=").append(profile.getProperties().keySet()).append("\n");
        for (String key : profile.getProperties().keySet()) {
            Collection<Property> properties = profile.getProperties().get(key);
            report.append("player.gameProfile.property.").append(key).append(".count=").append(properties.size()).append("\n");
            int index = 0;
            for (Property property : properties) {
                report.append("player.gameProfile.property.").append(key).append("[").append(index).append("].valueLength=")
                        .append(property.getValue() == null ? -1 : property.getValue().length()).append("\n");
                report.append("player.gameProfile.property.").append(key).append("[").append(index).append("].hasSignature=")
                        .append(property.hasSignature()).append("\n");
                index++;
            }
        }
    }

    private void appendTeamInfo(StringBuilder report, EntityPlayer player) {
        Team team = player.getTeam();
        if (team == null) {
            report.append("team=null\n");
            return;
        }

        report.append("team.class=").append(team.getClass().getName()).append("\n");
        report.append("team.registeredName=").append(safe(team.getRegisteredName())).append("\n");
        report.append("team.formattedPlayerName=").append(safe(ScorePlayerTeam.formatPlayerName(team, player.getName()))).append("\n");
        if (team instanceof ScorePlayerTeam) {
            ScorePlayerTeam scoreTeam = (ScorePlayerTeam) team;
            report.append("team.prefix=").append(safe(scoreTeam.getColorPrefix())).append("\n");
            report.append("team.suffix=").append(safe(scoreTeam.getColorSuffix())).append("\n");
            report.append("team.chatFormat=").append(scoreTeam.getChatFormat()).append("\n");
            report.append("team.chatFormatColorIndex=").append(scoreTeam.getChatFormat() == null ? "null" : scoreTeam.getChatFormat().getColorIndex()).append("\n");
            report.append("team.members=").append(scoreTeam.getMembershipCollection()).append("\n");
        }
    }

    private void appendOverlayPlayerClassifierInfo(StringBuilder report, EntityPlayer player) {
        report.append("overlay.realPlayerHeuristic=").append(OverlayPlayerClassifier.shouldTreatAsRealPlayer(player)).append("\n");
        report.append("overlay.realPlayerReason=").append(OverlayPlayerClassifier.realPlayerReason(player)).append("\n");
    }

    private void appendNetworkPlayerInfo(StringBuilder report, Minecraft mc, EntityPlayer player) {
        NetHandlerPlayClient netHandler = mc.getNetHandler();
        if (netHandler == null) {
            report.append("networkPlayerInfo=nullNetHandler\n");
            return;
        }

        NetworkPlayerInfo infoByUuid = netHandler.getPlayerInfo(player.getUniqueID());
        NetworkPlayerInfo infoByName = netHandler.getPlayerInfo(player.getName());
        report.append("networkPlayerInfo.byUuid.present=").append(infoByUuid != null).append("\n");
        report.append("networkPlayerInfo.byName.present=").append(infoByName != null).append("\n");
        appendNetworkPlayerInfoDetails(report, "networkPlayerInfo.byUuid", infoByUuid);
        appendNetworkPlayerInfoDetails(report, "networkPlayerInfo.byName", infoByName);
    }

    private void appendNetworkPlayerInfoDetails(StringBuilder report, String prefix, NetworkPlayerInfo info) {
        if (info == null) {
            return;
        }

        report.append(prefix).append(".profile.name=").append(safe(info.getGameProfile().getName())).append("\n");
        report.append(prefix).append(".profile.id=").append(safeUuid(info.getGameProfile().getId())).append("\n");
        report.append(prefix).append(".displayName.formatted=").append(componentFormatted(info.getDisplayName())).append("\n");
        report.append(prefix).append(".displayName.unformatted=").append(componentUnformatted(info.getDisplayName())).append("\n");
        report.append(prefix).append(".gameType=").append(info.getGameType()).append("\n");
        report.append(prefix).append(".responseTime=").append(info.getResponseTime()).append("\n");
        report.append(prefix).append(".skin=").append(info.getLocationSkin()).append("\n");
    }

    private void appendNbtInfo(StringBuilder report, Entity entity) {
        NBTTagCompound optionalNbt = new NBTTagCompound();
        try {
            report.append("nbt.writeOptionalResult=").append(entity.writeToNBTOptional(optionalNbt)).append("\n");
            report.append("nbt.optional.keys=").append(optionalNbt.getKeySet()).append("\n");
            report.append("nbt.optional=").append(optionalNbt).append("\n");
        } catch (Throwable throwable) {
            report.append("nbt.optional.error=").append(throwable.getClass().getName()).append(": ").append(throwable.getMessage()).append("\n");
        }

        NBTTagCompound fullNbt = new NBTTagCompound();
        try {
            entity.writeToNBT(fullNbt);
            report.append("nbt.full.keys=").append(fullNbt.getKeySet()).append("\n");
            report.append("nbt.full=").append(fullNbt).append("\n");
        } catch (Throwable throwable) {
            report.append("nbt.full.error=").append(throwable.getClass().getName()).append(": ").append(throwable.getMessage()).append("\n");
        }
    }

    public static double interpolate(double previous, double current, float partialTicks) {
        return previous + (current - previous) * partialTicks;
    }

    public static boolean isSelf(Entity entity) {
        Minecraft mc = Minecraft.getMinecraft();
        return mc != null && mc.thePlayer != null && entity == mc.thePlayer;
    }

    public static void log(String message) {
        System.out.println("[ATW's Overlay] " + message);
    }

    private void sendModuleState(String name, boolean state) {
        sendChat(EnumChatFormatting.YELLOW + name + " " + (state ? "enabled." : "disabled."));
    }

    private String state(boolean value) {
        return value ? "on" : "off";
    }

    private String safe(String value) {
        return value == null ? "null" : value.replace('\n', ' ');
    }

    private String safeUuid(UUID value) {
        return value == null ? "null" : value.toString();
    }

    private String componentFormatted(IChatComponent component) {
        return component == null ? "null" : safe(component.getFormattedText());
    }

    private String componentUnformatted(IChatComponent component) {
        return component == null ? "null" : safe(component.getUnformattedText());
    }

    private String format(double value) {
        return String.format(java.util.Locale.ROOT, "%.3f", value);
    }
}
