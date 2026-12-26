package com.flameforge.essentialcraft5.client.hoanna;

import com.flameforge.essentialcraft5.client.render.ArcEffect;
import com.flameforge.essentialcraft5.hoanna.HoannaClientConfig;
import com.flameforge.essentialcraft5.hoanna.HoannaVisuals;
import com.flameforge.essentialcraft5.hoanna.event.HoannaEvent;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.annotation.Nullable;

// 地平线带不带雾、颜色取当前雾色、写满整个下半球：远景模组推远天空雾时暗天 + 亮雾会成一道硬线，没写的像素开光影时会被画上光影自己的天。
// 地平线带半径 ≤ 100，视距 2 也不被远平面裁掉；isFoggy、细雪、岩浆里、有失明或黑暗时不画天空，同原版。
// 日月顶点 alpha 恒为 1、淡入淡出走 setShaderColor：position_tex_color 有 0.1 的丢弃阈值。电弧不写深度，不能用 RenderType.lightning()。
// 稳态每帧不分配：全是静态 VBO，渲染线程懒建，退出世界、资源重载时 release；复用矩阵和数组，不 pushPose。
@OnlyIn(Dist.CLIENT)
public final class HoannaSkyRenderer {

    private static final ResourceLocation SUN_LOCATION = ResourceLocation.withDefaultNamespace("textures/environment/sun.png");
    private static final ResourceLocation MOON_LOCATION = ResourceLocation.withDefaultNamespace("textures/environment/moon_phases.png");
    private static final float MIN_ALPHA = 0.004F;
    private static final float HALF_PI = (float) Math.PI / 2F;
    private static final float TWO_PI = (float) Math.PI * 2F;

    // 格，在半径 90 的天球上；1080p、视野 70 时芯约 2 像素、光晕约 8 像素
    private static final float ARC_CORE_HALF_WIDTH = 0.12F;
    private static final float ARC_GLOW_HALF_WIDTH = 0.4F;
    private static final float ARC_GLOW_ALPHA = 0.3F;
    private static final float ARC_BRANCH_WIDTH = 0.7F;
    private static final int ARC_BRANCHES = 6;

    @Nullable
    private static VertexBuffer dome;
    @Nullable
    private static VertexBuffer band;
    @Nullable
    private static VertexBuffer fan;
    @Nullable
    private static VertexBuffer suns;
    @Nullable
    private static VertexBuffer sunArray;
    @Nullable
    private static VertexBuffer moons;
    @Nullable
    private static VertexBuffer stars;
    @Nullable
    private static VertexBuffer aurora;
    @Nullable
    private static VertexBuffer arc;
    private static boolean sunsExtras;
    private static int moonsPhase = -1;
    private static boolean moonsExtras;

    private static final Matrix4f CELESTIAL = new Matrix4f();
    private static final Matrix4f AURORA_POSE = new Matrix4f();
    private static final Matrix4f FAN = new Matrix4f();
    private static final float[] RGB = new float[3];

    // 出现时把折线写进这几个数组，下一帧在渲染线程烘成 VBO
    private static final float[] ARC_POINTS = new float[ArcEffect.MAX_SEGMENTS * 4];
    private static final byte[] ARC_KINDS = new byte[ArcEffect.MAX_SEGMENTS];
    private static final RandomSource ARC_RANDOM = RandomSource.create();
    private static int arcSegments;
    private static boolean arcDirty;
    private static long arcStart = Long.MIN_VALUE / 4;
    private static boolean arcActive;
    private static boolean arcHold;

    private HoannaSkyRenderer() {
    }

    static void render(HoannaEffects effects, ClientLevel level, float partialTick, PoseStack poseStack, Camera camera, Matrix4f projection,
                       boolean isFoggy, Runnable setupFog) {
        setupFog.run();
        if (isFoggy) {
            return;
        }
        FogType fluid = camera.getFluidInCamera();
        if (fluid == FogType.POWDER_SNOW || fluid == FogType.LAVA || effectBlocksSky(camera.getEntity())) {
            return;
        }
        ensureStatic();
        boolean extras = HoannaClientConfig.skyExtras();
        float darkness = HoannaClientEvents.fade(HoannaEvent.DARKNESS, partialTick);
        float sunArrayFade = HoannaClientEvents.fade(HoannaEvent.SUN_ARRAY, partialTick);
        float quake = HoannaClientEvents.fade(HoannaEvent.EARTHQUAKE, partialTick);
        float storm = HoannaClientEvents.fade(HoannaEvent.LEY_STORM, partialTick);
        float fume = FumeHazeRenderer.nearby(partialTick);
        float timeOfDay = level.getTimeOfDay(partialTick);
        float rain = level.getRainLevel(partialTick);
        Matrix4f view = poseStack.last().pose();

        Vec3 sky = level.getSkyColor(camera.getPosition(), partialTick);
        HoannaVisuals.tint((float) sky.x, (float) sky.y, (float) sky.z, darkness, sunArrayFade, HoannaVisuals.daylight(timeOfDay), quake, fume, storm, RGB);
        HoannaVisuals.applyNightFloor(RGB);
        FogRenderer.levelFogColor();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionShader);
        ShaderInstance position = RenderSystem.getShader();
        RenderSystem.setShaderColor(RGB[0], RGB[1], RGB[2], 1F);
        draw(dome, view, projection, position);

        float[] fog = RenderSystem.getShaderFogColor();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(fog[0], fog[1], fog[2], 1F);
        draw(band, view, projection, RenderSystem.getShader());
        RenderSystem.enableCull();

        float[] sunrise = effects.getSunriseColor(timeOfDay, partialTick);
        if (sunrise != null) {
            float alpha = sunrise[3] * (1F - 0.75F * darkness);
            if (alpha > MIN_ALPHA) {
                RenderSystem.defaultBlendFunc();
                RenderSystem.setShader(GameRenderer::getPositionColorShader);
                RenderSystem.setShaderColor(sunrise[0], sunrise[1], sunrise[2], alpha);
                float flip = Mth.sin(level.getSunAngle(partialTick)) < 0F ? (float) Math.PI : 0F;
                // 原版：XP(90)·ZP(flip)·ZP(90)，顶点 z = −cos·40·a；这里 VBO 按 a = 1 建，z 方向用矩阵缩放（a 用原版的强度，不含 ×0.55）
                FAN.set(view).rotateX(HALF_PI).rotateZ(flip).rotateZ(HALF_PI)
                        .scale(1F, 1F, sunrise[3] / HoannaVisuals.SUNRISE_ALPHA_SCALE);
                draw(fan, FAN, projection, RenderSystem.getShader());
            }
        }

        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        CELESTIAL.set(view).rotateY(-HALF_PI).rotateX(timeOfDay * TWO_PI);
        float bodyAlpha = HoannaVisuals.celestialAlpha(rain, darkness);
        if (bodyAlpha > MIN_ALPHA) {
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            ShaderInstance textured = RenderSystem.getShader();
            RenderSystem.setShaderTexture(0, SUN_LOCATION);
            ensureSuns(extras);
            RenderSystem.setShaderColor(1F, 1F, 1F, bodyAlpha);
            draw(suns, CELESTIAL, projection, textured);
            if (sunArrayFade > MIN_ALPHA) {
                RenderSystem.setShaderColor(1F, 1F, 1F, bodyAlpha * sunArrayFade);
                draw(sunArray, CELESTIAL, projection, textured);
            }
            RenderSystem.setShaderTexture(0, MOON_LOCATION);
            ensureMoons(level.getMoonPhase(), extras);
            RenderSystem.setShaderColor(1F, 1F, 1F, bodyAlpha);
            draw(moons, CELESTIAL, projection, textured);
        }

        if (extras) {
            // 画星星前关雾、画完按天空雾重设，同原版
            float starBrightness = level.getStarBrightness(partialTick);
            float starAlpha = HoannaVisuals.starAlpha(starBrightness, rain, darkness);
            if (starAlpha > MIN_ALPHA) {
                RenderSystem.setShader(GameRenderer::getPositionColorShader);
                RenderSystem.setShaderColor(starAlpha, starAlpha, starAlpha, starAlpha);
                FogRenderer.setupNoFog();
                draw(stars, CELESTIAL, projection, RenderSystem.getShader());
                setupFog.run();
            }
            float auroraAlpha = HoannaVisuals.auroraAlpha(starBrightness, rain, darkness, HoannaClientEvents.tide(level), storm);
            if (auroraAlpha > MIN_ALPHA) {
                RenderSystem.disableCull();
                RenderSystem.setShader(GameRenderer::getPositionColorShader);
                RenderSystem.setShaderColor(1F, 1F, 1F, auroraAlpha);
                draw(aurora, auroraPose(view, timeOfDay, storm), projection, RenderSystem.getShader());
                RenderSystem.enableCull();
            }
            renderArc(level, partialTick, view, projection);
        }

        RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(true);
    }

    // 极点 n = Rz(tilt)·(0, 1, 0)，所以沿极点拉宽是 Rz(tilt)·S_y·Rz(−tilt)。
    // 天空不写深度，半径 100 × 1.6 也还在 GameRenderer 的远平面内，缩放只改形状。
    private static Matrix4f auroraPose(Matrix4f view, float timeOfDay, float storm) {
        if (storm <= MIN_ALPHA) {
            return CELESTIAL;
        }
        float tilt = HoannaVisuals.AURORA_TILT * Mth.DEG_TO_RAD;
        return AURORA_POSE.set(view).scale(1F, HoannaVisuals.stormAuroraLower(storm), 1F)
                .rotateY(-HALF_PI).rotateX(timeOfDay * TWO_PI)
                .rotateZ(tilt).scale(1F, HoannaVisuals.stormAuroraWiden(storm), 1F).rotateZ(-tilt);
    }

    private static void renderArc(ClientLevel level, float partialTick, Matrix4f view, Matrix4f projection) {
        if (!arcActive) {
            return;
        }
        float age = arcHold ? HoannaVisuals.ARC_RISE + 0.5F : (float) (level.getGameTime() - arcStart) + partialTick;
        if (age >= HoannaVisuals.ARC_LIFETIME || age < 0F) {
            arcActive = false;
            return;
        }
        boolean reduced = Minecraft.getInstance().options.hideLightningFlash().get();
        float alpha = HoannaVisuals.arcAlpha(age, reduced);
        if (alpha <= MIN_ALPHA) {
            return;
        }
        if (arcDirty || arc == null) {
            arcDirty = false;
            arc = replace(arc, buildArc());
        }
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1F, 1F, 1F, alpha);
        draw(arc, view, projection, RenderSystem.getShader());
        RenderSystem.enableCull();
    }

    private static void draw(@Nullable VertexBuffer buffer, Matrix4f pose, Matrix4f projection, @Nullable ShaderInstance shader) {
        if (buffer == null || shader == null || buffer.getFormat() == null) {
            return;
        }
        buffer.bind();
        buffer.drawWithShader(pose, projection, shader);
        VertexBuffer.unbind();
    }

    // 失明、黑暗时原版也不画天空；雾色、毒雾拉近也按它让位
    static boolean effectBlocksSky(@Nullable Entity entity) {
        return entity instanceof LivingEntity living && (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS));
    }

    // 折线现在生成，VBO 下一帧在渲染线程烘
    static void spawnArc(long gameTime) {
        float azimuth = ARC_RANDOM.nextFloat() * 360F;
        spawnArcAt(gameTime, azimuth, Mth.lerp(ARC_RANDOM.nextFloat(), HoannaVisuals.ARC_MIN_ELEVATION, HoannaVisuals.ARC_MAX_ELEVATION));
    }

    private static void spawnArcAt(long gameTime, float azimuth, float elevation) {
        float span = Mth.lerp(ARC_RANDOM.nextFloat(), HoannaVisuals.ARC_MIN_SPAN, HoannaVisuals.ARC_MAX_SPAN);
        float direction = ARC_RANDOM.nextBoolean() ? 1F : -1F;
        float endElevation = Mth.clamp(elevation + (ARC_RANDOM.nextFloat() - 0.5F) * 8F, HoannaVisuals.ARC_MIN_ELEVATION, HoannaVisuals.ARC_MAX_ELEVATION);
        arcSegments = ArcEffect.planar(ARC_RANDOM, azimuth, elevation, azimuth + direction * span, endElevation,
                span * 0.07F, span * 0.25F, ARC_BRANCHES, ARC_POINTS, ARC_KINDS, 0);
        arcDirty = true;
        arcActive = true;
        arcStart = gameTime;
    }

    public static void showroomArc(boolean hold) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) {
            return;
        }
        Entity camera = minecraft.getCameraEntity() != null ? minecraft.getCameraEntity() : minecraft.player;
        float yaw = camera != null ? camera.getYRot() : 0F;
        spawnArcAt(level.getGameTime(), yaw - 5F, 10F);
        arcHold = hold;
    }

    public static void clearShowroomArc() {
        arcHold = false;
        arcActive = false;
    }

    static void resetArc() {
        arcActive = false;
        arcHold = false;
    }

    private static void ensureStatic() {
        if (dome == null) {
            dome = upload(buildSkyDisc(HoannaVisuals.SKY_DISC_HEIGHT));
            band = upload(buildHorizonBand());
            fan = upload(buildFan());
            sunArray = upload(buildBodies(HoannaVisuals.SUN_ARRAY_BODIES, HoannaVisuals.Kind.SUN, true, 0));
            stars = upload(buildStars());
            aurora = upload(buildAurora());
        }
    }

    private static void ensureSuns(boolean extras) {
        if (suns == null || sunsExtras != extras) {
            sunsExtras = extras;
            suns = replace(suns, buildBodies(HoannaVisuals.BODIES, HoannaVisuals.Kind.SUN, extras, 0));
        }
    }

    private static void ensureMoons(int phase, boolean extras) {
        if (moons == null || moonsPhase != phase || moonsExtras != extras) {
            moonsPhase = phase;
            moonsExtras = extras;
            moons = replace(moons, buildBodies(HoannaVisuals.BODIES, HoannaVisuals.Kind.MOON, extras, phase));
        }
    }

    // GL 资源只能在渲染线程释放；客户端断开连接的事件在 Netty 线程上，那边调就排到渲染线程下一帧（同 VfxAtlas）。
    public static void release() {
        if (RenderSystem.isOnRenderThread()) {
            releaseNow();
        } else {
            RenderSystem.recordRenderCall(() -> releaseNow());
        }
    }

    private static void releaseNow() {
        dome = close(dome);
        band = close(band);
        fan = close(fan);
        suns = close(suns);
        sunArray = close(sunArray);
        moons = close(moons);
        stars = close(stars);
        aurora = close(aurora);
        arc = close(arc);
        moonsPhase = -1;
        resetArc();
    }

    @Nullable
    private static VertexBuffer close(@Nullable VertexBuffer buffer) {
        if (buffer != null) {
            buffer.close();
        }
        return null;
    }

    private static VertexBuffer replace(@Nullable VertexBuffer old, @Nullable MeshData data) {
        close(old);
        return upload(data);
    }

    /** 没有顶点（build 给 null）时留一个空的 VBO，{@link #draw} 跳过它；不能返回 null，那样每帧都会重建 */
    private static VertexBuffer upload(@Nullable MeshData data) {
        VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        if (data != null) {
            buffer.bind();
            buffer.upload(data);
            VertexBuffer.unbind();
        }
        return buffer;
    }

    private static BufferBuilder builder(VertexFormat.Mode mode, VertexFormat format) {
        return Tesselator.getInstance().begin(mode, format);
    }

    /** 照原版 {@code LevelRenderer.buildSkyDisc}：半径 512 的扇形圆盘（y 为负时绕向反过来，从上面看是正面） */
    @Nullable
    private static MeshData buildSkyDisc(float y) {
        BufferBuilder b = builder(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION);
        float radius = HoannaVisuals.SKY_DISC_RADIUS;
        float f = Math.signum(y) * radius;
        b.addVertex(0F, y, 0F);
        for (int i = -180; i <= 180; i += 45) {
            float rad = i * Mth.DEG_TO_RAD;
            b.addVertex(f * Mth.cos(rad), y, radius * Mth.sin(rad));
        }
        return b.build();
    }

    // 最低一环 −90° 缩成一点；画的时候关剔除，绕向无所谓
    @Nullable
    private static MeshData buildHorizonBand() {
        BufferBuilder b = builder(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        float[] rings = HoannaVisuals.HORIZON_RINGS;
        int segments = HoannaVisuals.HORIZON_SEGMENTS;
        float radius = HoannaVisuals.HORIZON_RADIUS;
        for (int i = 0; i + 1 < rings.length; i++) {
            float e0 = rings[i] * Mth.DEG_TO_RAD;
            float e1 = rings[i + 1] * Mth.DEG_TO_RAD;
            float a0 = HoannaVisuals.horizonAlpha(rings[i]);
            float a1 = HoannaVisuals.horizonAlpha(rings[i + 1]);
            for (int j = 0; j < segments; j++) {
                float az0 = j * TWO_PI / segments;
                float az1 = (j + 1) * TWO_PI / segments;
                bandVertex(b, e0, az0, radius, a0);
                bandVertex(b, e0, az1, radius, a0);
                bandVertex(b, e1, az1, radius, a1);
                bandVertex(b, e1, az0, radius, a1);
            }
        }
        return b.build();
    }

    private static void bandVertex(BufferBuilder b, float elevation, float azimuth, float radius, float alpha) {
        float horizontal = Mth.cos(elevation) * radius;
        b.addVertex(horizontal * Mth.cos(azimuth), Mth.sin(elevation) * radius, horizontal * Mth.sin(azimuth)).setColor(1F, 1F, 1F, alpha);
    }

    @Nullable
    private static MeshData buildFan() {
        BufferBuilder b = builder(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_COLOR);
        b.addVertex(0F, 100F, 0F).setColor(1F, 1F, 1F, 1F);
        for (int j = 0; j <= 16; j++) {
            float angle = j * TWO_PI / 16F;
            float sin = Mth.sin(angle);
            float cos = Mth.cos(angle);
            b.addVertex(sin * 120F, cos * 120F, -cos * 40F).setColor(1F, 1F, 1F, 0F);
        }
        return b.build();
    }

    // 四边形照原版太阳、月亮的顶点顺序建在 (0, 100, 0)；月亮 UV 照原版按相位取 moon_phases.png 的 4 × 2 格
    @Nullable
    private static MeshData buildBodies(Iterable<HoannaVisuals.Body> bodies, HoannaVisuals.Kind kind, boolean extras, int phase) {
        BufferBuilder b = builder(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        Matrix4f m = new Matrix4f();
        Vector3f v = new Vector3f();
        for (HoannaVisuals.Body body : bodies) {
            if (body.kind() != kind || (body.extra() && !extras)) {
                continue;
            }
            m.identity().rotateX(body.phi() * Mth.DEG_TO_RAD).rotateZ(body.theta() * Mth.DEG_TO_RAD);
            float s = body.halfSize();
            float h = HoannaVisuals.BODY_DISTANCE;
            float r = body.channel(0);
            float g = body.channel(1);
            float bl = body.channel(2);
            float a = HoannaVisuals.BODY_VERTEX_ALPHA;
            float u0 = 0F;
            float v0 = 0F;
            float u1 = 1F;
            float v1 = 1F;
            if (kind == HoannaVisuals.Kind.MOON) {
                int p = Math.floorMod(phase + body.phaseOffset(), 8);
                int col = p % 4;
                int row = p / 4 % 2;
                // 原版月亮在 y = −100：(−s, s)→(u1, v1)、(s, s)→(u0, v1)、(s, −s)→(u0, v0)、(−s, −s)→(u1, v0)；rotX(180°) 换回顶上的坐标
                u0 = (col + 1) / 4F;
                u1 = col / 4F;
                v0 = (row + 1) / 2F;
                v1 = row / 2F;
            }
            quadVertex(b, m, v, -s, h, -s, u0, v0, r, g, bl, a);
            quadVertex(b, m, v, s, h, -s, u1, v0, r, g, bl, a);
            quadVertex(b, m, v, s, h, s, u1, v1, r, g, bl, a);
            quadVertex(b, m, v, -s, h, s, u0, v1, r, g, bl, a);
        }
        return b.build();
    }

    private static void quadVertex(BufferBuilder b, Matrix4f m, Vector3f v, float x, float y, float z, float u, float tv,
                                   float r, float g, float bl, float a) {
        m.transformPosition(x, y, z, v);
        b.addVertex(v.x(), v.y(), v.z()).setUv(u, tv).setColor(r, g, bl, a);
    }

    /** 星星：照原版 {@code drawStars} 的生成法（单位球里取点、随机自转），固定种子、900 颗、大小 0.10~0.20、淡紫白顶点色 */
    @Nullable
    private static MeshData buildStars() {
        RandomSource random = RandomSource.create(HoannaVisuals.STAR_SEED);
        BufferBuilder b = builder(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        float cr = HoannaVisuals.red(HoannaVisuals.STAR_COLOR);
        float cg = HoannaVisuals.green(HoannaVisuals.STAR_COLOR);
        float cb = HoannaVisuals.blue(HoannaVisuals.STAR_COLOR);
        int made = 0;
        for (int attempt = 0; made < HoannaVisuals.STAR_COUNT && attempt < HoannaVisuals.STAR_COUNT * 8; attempt++) {
            double x = random.nextFloat() * 2F - 1F;
            double y = random.nextFloat() * 2F - 1F;
            double z = random.nextFloat() * 2F - 1F;
            double size = HoannaVisuals.STAR_MIN_SIZE + random.nextFloat() * (HoannaVisuals.STAR_MAX_SIZE - HoannaVisuals.STAR_MIN_SIZE);
            double len = x * x + y * y + z * z;
            if (len >= 1D || len <= 0.01D) {
                continue;
            }
            len = 1D / Math.sqrt(len);
            x *= len;
            y *= len;
            z *= len;
            double px = x * HoannaVisuals.STAR_RADIUS;
            double py = y * HoannaVisuals.STAR_RADIUS;
            double pz = z * HoannaVisuals.STAR_RADIUS;
            double yaw = Math.atan2(x, z);
            double sinYaw = Math.sin(yaw);
            double cosYaw = Math.cos(yaw);
            double pitch = Math.atan2(Math.sqrt(x * x + z * z), y);
            double sinPitch = Math.sin(pitch);
            double cosPitch = Math.cos(pitch);
            double spin = random.nextDouble() * Math.PI * 2D;
            double sinSpin = Math.sin(spin);
            double cosSpin = Math.cos(spin);
            for (int j = 0; j < 4; j++) {
                double a = ((j & 2) - 1) * size;
                double c = ((j + 1 & 2) - 1) * size;
                double d21 = a * cosSpin - c * sinSpin;
                double d22 = c * cosSpin + a * sinSpin;
                double d23 = d21 * sinPitch;
                double d24 = -d21 * cosPitch;
                double d25 = d24 * sinYaw - d22 * cosYaw;
                double d26 = d22 * sinYaw + d24 * cosYaw;
                b.addVertex((float) (px + d25), (float) (py + d23), (float) (pz + d26)).setColor(cr, cg, cb, 1F);
            }
            made++;
        }
        return b.build();
    }

    /**
     * MRU 光幕：本地坐标里 XZ 平面的大圆绕 Z 轴倾斜 35°，取以 u = 180° 为中心的 220° 一段（午夜时正好是北方天空、最高仰角 35°，两端各有 20° 落到地平线下），
     * 宽 ±9°（朝大圆的极点方向）：三排顶点——靠地平线的一沿 MRU 蓝、中线紫罗兰、朝天顶的一沿品红；横向 alpha 0 → 1 → 0，纵向两端 sin 淡出。
     */
    @Nullable
    private static MeshData buildAurora() {
        BufferBuilder b = builder(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        float tilt = HoannaVisuals.AURORA_TILT * Mth.DEG_TO_RAD;
        float sinTilt = Mth.sin(tilt);
        float cosTilt = Mth.cos(tilt);
        // 大圆的极点 n = Rz(tilt)·(0, 1, 0)
        float nx = -sinTilt;
        float ny = cosTilt;
        float half = HoannaVisuals.AURORA_HALF_WIDTH * Mth.DEG_TO_RAD;
        float[] rowOffset = {half, 0F, -half};
        float[] rowAlpha = {0F, 1F, 0F};
        int segments = HoannaVisuals.AURORA_SEGMENTS;
        float from = (180F - HoannaVisuals.AURORA_ARC / 2F) * Mth.DEG_TO_RAD;
        float step = HoannaVisuals.AURORA_ARC * Mth.DEG_TO_RAD / segments;
        float radius = HoannaVisuals.AURORA_RADIUS;
        for (int i = 0; i < segments; i++) {
            float ua = from + i * step;
            float ub = ua + step;
            float ea = HoannaVisuals.auroraEnvelope(i / (float) segments);
            float eb = HoannaVisuals.auroraEnvelope((i + 1) / (float) segments);
            for (int row = 0; row < 2; row++) {
                auroraVertex(b, ua, rowOffset[row], cosTilt, sinTilt, nx, ny, radius, row, rowAlpha[row] * ea);
                auroraVertex(b, ub, rowOffset[row], cosTilt, sinTilt, nx, ny, radius, row, rowAlpha[row] * eb);
                auroraVertex(b, ub, rowOffset[row + 1], cosTilt, sinTilt, nx, ny, radius, row + 1, rowAlpha[row + 1] * eb);
                auroraVertex(b, ua, rowOffset[row + 1], cosTilt, sinTilt, nx, ny, radius, row + 1, rowAlpha[row + 1] * ea);
            }
        }
        return b.build();
    }

    private static void auroraVertex(BufferBuilder b, float u, float offset, float cosTilt, float sinTilt, float nx, float ny,
                                     float radius, int row, float alpha) {
        // 大圆上的点 p = Rz(tilt)·(cos u, 0, sin u)；横向偏移 q = cos(w)·p + sin(w)·n（p ⊥ n，q 仍是单位向量）
        float px = Mth.cos(u) * cosTilt;
        float py = Mth.cos(u) * sinTilt;
        float pz = Mth.sin(u);
        float cw = Mth.cos(offset);
        float sw = Mth.sin(offset);
        float qx = cw * px + sw * nx;
        float qy = cw * py + sw * ny;
        float qz = cw * pz;
        int color = HoannaVisuals.AURORA_COLORS[row];
        b.addVertex(qx * radius, qy * radius, qz * radius)
                .setColor(HoannaVisuals.red(color), HoannaVisuals.green(color), HoannaVisuals.blue(color), alpha);
    }

    // 细条宽度方向 = 线段方向 × 指向镜头的方向，和视角无关，所以能烘成静态 VBO。
    // 方位角按原版偏航角：0 = 南（+Z）、90 = 西（−X）。
    @Nullable
    private static MeshData buildArc() {
        BufferBuilder b = builder(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        int color = HoannaVisuals.ARC_COLOR;
        float cr = HoannaVisuals.red(color);
        float cg = HoannaVisuals.green(color);
        float cb = HoannaVisuals.blue(color);
        float gr = Mth.lerp(0.5F, cr, 1F);
        float gg = Mth.lerp(0.5F, cg, 1F);
        float gb = Mth.lerp(0.5F, cb, 1F);
        Vector3f a = new Vector3f();
        Vector3f c = new Vector3f();
        for (int layer = 0; layer < 2; layer++) {
            boolean glow = layer == 0;
            for (int i = 0; i < arcSegments; i++) {
                float width = (glow ? ARC_GLOW_HALF_WIDTH : ARC_CORE_HALF_WIDTH)
                        * (ARC_KINDS[i] == ArcEffect.Kind.BRANCH.ordinal() ? ARC_BRANCH_WIDTH : 1F);
                skyPoint(ARC_POINTS[i * 4], ARC_POINTS[i * 4 + 1], a);
                skyPoint(ARC_POINTS[i * 4 + 2], ARC_POINTS[i * 4 + 3], c);
                if (glow) {
                    strip(b, a, c, width, gr, gg, gb, ARC_GLOW_ALPHA);
                } else {
                    strip(b, a, c, width, cr, cg, cb, 1F);
                }
            }
        }
        return b.build();
    }

    private static void skyPoint(float azimuthDeg, float elevationDeg, Vector3f out) {
        float az = azimuthDeg * Mth.DEG_TO_RAD;
        // 分叉的抖动可能伸到地平线下：托在 1° 以上，海面上看不到电弧从地平线底下冒出来
        float el = Math.max(1F, elevationDeg) * Mth.DEG_TO_RAD;
        float cosEl = Mth.cos(el);
        out.set(-Mth.sin(az) * cosEl, Mth.sin(el), Mth.cos(az) * cosEl).mul(HoannaVisuals.ARC_RADIUS);
    }

    private static void strip(BufferBuilder b, Vector3f a, Vector3f c, float halfWidth, float r, float g, float bl, float alpha) {
        float dx = c.x() - a.x();
        float dy = c.y() - a.y();
        float dz = c.z() - a.z();
        float wx = -(a.x() + c.x()) * 0.5F;
        float wy = -(a.y() + c.y()) * 0.5F;
        float wz = -(a.z() + c.z()) * 0.5F;
        float sx = dy * wz - dz * wy;
        float sy = dz * wx - dx * wz;
        float sz = dx * wy - dy * wx;
        float length = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (length < 1.0E-6F) {
            return;
        }
        float k = halfWidth / length;
        sx *= k;
        sy *= k;
        sz *= k;
        b.addVertex(a.x() + sx, a.y() + sy, a.z() + sz).setColor(r, g, bl, alpha);
        b.addVertex(c.x() + sx, c.y() + sy, c.z() + sz).setColor(r, g, bl, alpha);
        b.addVertex(c.x() - sx, c.y() - sy, c.z() - sz).setColor(r, g, bl, alpha);
        b.addVertex(a.x() - sx, a.y() - sy, a.z() - sz).setColor(r, g, bl, alpha);
    }
}
