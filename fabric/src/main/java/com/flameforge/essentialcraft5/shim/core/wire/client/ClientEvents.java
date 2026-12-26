package com.flameforge.essentialcraft5.shim.core.wire.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.flameforge.essentialcraft5.shim.client.IItemDecorator;
import com.flameforge.essentialcraft5.shim.client.event.ClientChatReceivedEvent;
import com.flameforge.essentialcraft5.shim.client.event.ClientPlayerNetworkEvent;
import com.flameforge.essentialcraft5.shim.client.event.ClientTickEvent;
import com.flameforge.essentialcraft5.shim.client.event.EntityRenderersEvent;
import com.flameforge.essentialcraft5.shim.client.event.ModelEvent;
import com.flameforge.essentialcraft5.shim.client.event.RegisterClientReloadListenersEvent;
import com.flameforge.essentialcraft5.shim.client.event.RegisterClientTooltipComponentFactoriesEvent;
import com.flameforge.essentialcraft5.shim.client.event.RegisterColorHandlersEvent;
import com.flameforge.essentialcraft5.shim.client.event.RegisterDimensionSpecialEffectsEvent;
import com.flameforge.essentialcraft5.shim.client.event.RegisterGuiLayersEvent;
import com.flameforge.essentialcraft5.shim.client.event.RegisterItemDecorationsEvent;
import com.flameforge.essentialcraft5.shim.client.event.RegisterKeyMappingsEvent;
import com.flameforge.essentialcraft5.shim.client.event.RegisterMenuScreensEvent;
import com.flameforge.essentialcraft5.shim.client.event.RegisterShadersEvent;
import com.flameforge.essentialcraft5.shim.client.event.RenderFrameEvent;
import com.flameforge.essentialcraft5.shim.client.event.RenderGuiEvent;
import com.flameforge.essentialcraft5.shim.client.event.RenderLevelStageEvent;
import com.flameforge.essentialcraft5.shim.client.event.RenderLevelStageEvent.Stage;
import com.flameforge.essentialcraft5.shim.client.event.ScreenEvent;
import com.flameforge.essentialcraft5.shim.client.gui.VanillaGuiLayers;
import com.flameforge.essentialcraft5.shim.client.model.geometry.IGeometryLoader;
import com.flameforge.essentialcraft5.shim.core.client.ArmorRendering;
import com.flameforge.essentialcraft5.shim.core.model.BlockLayers;
import com.flameforge.essentialcraft5.shim.core.model.GeometryModels;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.item.Item;

import static com.flameforge.essentialcraft5.shim.core.ShimLoading.GAME_BUS;
import static com.flameforge.essentialcraft5.shim.core.ShimLoading.MOD_BUS;
import static com.flameforge.essentialcraft5.shim.core.ShimLoading.MOD_ID;

public final class ClientEvents {
    private static volatile Map<ResourceLocation, IGeometryLoader<?>> geometryLoaders = Map.of();
    private static Map<Item, List<IItemDecorator>> decorators = Map.of();
    private static Map<ResourceLocation, LayeredDraw.Layer> overlays = Map.of();
    private static List<ResourceLocation> overlayOrder = List.of();

    private ClientEvents() {
    }

    public static void register() {
        MOD_BUS.post(new RegisterKeyMappingsEvent());
        MOD_BUS.post(new RegisterMenuScreensEvent());
        MOD_BUS.post(new EntityRenderersEvent.RegisterLayerDefinitions());
        MOD_BUS.post(new EntityRenderersEvent.RegisterRenderers());
        MOD_BUS.post(new RegisterColorHandlersEvent.Block());
        MOD_BUS.post(new RegisterColorHandlersEvent.Item());
        MOD_BUS.post(new RegisterClientTooltipComponentFactoriesEvent());
        MOD_BUS.post(new RegisterDimensionSpecialEffectsEvent());

        registerResources();
        registerGui();
        registerWorldRendering();

        ClientTickEvents.START_CLIENT_TICK.register(client -> GAME_BUS.post(new ClientTickEvent.Pre()));
        ClientTickEvents.END_CLIENT_TICK.register(client -> GAME_BUS.post(new ClientTickEvent.Post()));
        // Fabric 的进入/断开事件在 Netty 线程上触发，NeoForge 的同名事件在主线程；转回客户端线程（渲染线程），
        // 订阅者里有释放 GL 资源的（海尔纳天空的 VBO、腐蚀滤镜）。
        ClientPlayConnectionEvents.JOIN.register((listener, sender, client) ->
                client.execute(() -> GAME_BUS.post(new ClientPlayerNetworkEvent.LoggingIn())));
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) ->
                client.execute(() -> GAME_BUS.post(new ClientPlayerNetworkEvent.LoggingOut())));
        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) ->
                !GAME_BUS.post(new ClientChatReceivedEvent.System(message, overlay)).isCanceled());
    }

    private static void registerResources() {
        Map<ResourceLocation, IGeometryLoader<?>> loaders = new HashMap<>();
        MOD_BUS.post(new ModelEvent.RegisterGeometryLoaders(loaders));
        geometryLoaders = Map.copyOf(loaders);
        ArmorRendering.register();
        BlockLayers.register();
        GeometryModels.register();
        ModelLoadingPlugin.register(context -> {
            Set<ResourceLocation> additional = new LinkedHashSet<>();
            MOD_BUS.post(new ModelEvent.RegisterAdditional(additional));
            context.addModels(additional);
        });
        CoreShaderRegistrationCallback.EVENT.register(context -> MOD_BUS.post(new RegisterShadersEvent(context)));

        RegisterClientReloadListenersEvent reload = new RegisterClientReloadListenersEvent();
        MOD_BUS.post(reload);
        // 原版实体模型集应用完再烘焙盔甲，每次重载只做一遍。
        reload.registerReloadListener((ResourceManagerReloadListener) manager -> {
            var models = Minecraft.getInstance().getEntityModels();
            ArmorRendering.bake(models);
            MOD_BUS.post(new EntityRenderersEvent.AddLayers(models));
        });
    }

    private static void registerGui() {
        Map<Item, List<IItemDecorator>> items = new IdentityHashMap<>();
        MOD_BUS.post(new RegisterItemDecorationsEvent(items));
        items.replaceAll((item, list) -> List.copyOf(list));
        decorators = Map.copyOf(items);

        Map<ResourceLocation, LayeredDraw.Layer> layers = new HashMap<>();
        List<ResourceLocation> order = new ArrayList<>(List.of(VanillaGuiLayers.CAMERA_OVERLAYS,
                VanillaGuiLayers.CROSSHAIR, VanillaGuiLayers.HOTBAR, VanillaGuiLayers.BOSS_OVERLAY,
                VanillaGuiLayers.SAVING_INDICATOR));
        MOD_BUS.post(new RegisterGuiLayersEvent(layers, order));
        overlays = Map.copyOf(layers);
        overlayOrder = List.copyOf(order);
        HudLayers.register();

        // 手册在 Post 恢复自己的缩放，必须等最上层也画完。
        ResourceLocation post = ResourceLocation.fromNamespaceAndPath(MOD_ID, "hud_post");
        HudRenderCallback.EVENT.addPhaseOrdering(Event.DEFAULT_PHASE, post);
        HudRenderCallback.EVENT.register(post, (graphics, tick) -> GAME_BUS.post(new RenderGuiEvent.Post(graphics, tick)));

        ScreenEvents.AFTER_INIT.register((client, screen, width, height) ->
                ScreenEvents.afterRender(screen).register((current, graphics, mouseX, mouseY, tick) ->
                        GAME_BUS.post(new ScreenEvent.Render.Post(current, graphics, mouseX, mouseY))));
    }

    private static void registerWorldRendering() {
        WorldRenderEvents.START.register(context -> GAME_BUS.post(new RenderFrameEvent.Pre(context.tickCounter())));
        WorldRenderEvents.AFTER_ENTITIES.register(context -> GAME_BUS.post(new RenderLevelStageEvent(Stage.AFTER_ENTITIES, context)));
        WorldRenderEvents.AFTER_TRANSLUCENT.register(context -> {
            // 半透明方块和粒子之间没有单独的回调，保留两组监听的先后。
            GAME_BUS.post(new RenderLevelStageEvent(Stage.AFTER_TRANSLUCENT_BLOCKS, context));
            GAME_BUS.post(new RenderLevelStageEvent(Stage.AFTER_PARTICLES, context));
        });
        WorldRenderEvents.LAST.register(context -> GAME_BUS.post(new RenderLevelStageEvent(Stage.AFTER_WEATHER, context)));
        WorldRenderEvents.END.register(context -> {
            GAME_BUS.post(new RenderLevelStageEvent(Stage.AFTER_LEVEL, context));
            GAME_BUS.post(new RenderFrameEvent.Post(context.tickCounter()));
        });
    }

    public static IGeometryLoader<?> geometryLoader(ResourceLocation id) {
        return geometryLoaders.get(id);
    }

    public static List<IItemDecorator> decorators(Item item) {
        return decorators.getOrDefault(item, List.of());
    }

    public static List<ResourceLocation> overlayOrder() {
        return overlayOrder;
    }

    public static LayeredDraw.Layer overlay(ResourceLocation id) {
        return overlays.get(id);
    }
}
