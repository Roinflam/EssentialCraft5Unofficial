package com.flameforge.essentialcraft5.mixin.caps;

import com.flameforge.essentialcraft5.shim.capabilities.CapabilityLifetime;
import com.flameforge.essentialcraft5.shim.client.model.data.ModelData;
import com.flameforge.essentialcraft5.shim.common.extensions.IBlockEntityExtension;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntity.class)
abstract class BlockEntityCapabilitiesMixin implements IBlockEntityExtension, CapabilityLifetime {
    // 其他模组（Placebo 的 IBlockEntityExtension 等）也往 BlockEntity 上混入同名默认方法。
    // 由 BlockEntity 消除歧义，仍允许具体方块实体覆写；实现只写在 IBlockEntityExtension 里。
    @Override
    public ModelData getModelData() {
        return IBlockEntityExtension.super.getModelData();
    }

    @Override
    public void ec5$onLoad() {
        IBlockEntityExtension.super.ec5$onLoad();
    }

    @Override
    public void onChunkUnloaded() {
        IBlockEntityExtension.super.onChunkUnloaded();
    }

    @Override
    public void invalidateCapabilities() {
        IBlockEntityExtension.super.invalidateCapabilities();
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider provider) {
        IBlockEntityExtension.super.handleUpdateTag(tag, provider);
    }

    @Override
    public void onDataPacket(Connection connection, ClientboundBlockEntityDataPacket packet, HolderLookup.Provider provider) {
        IBlockEntityExtension.super.onDataPacket(connection, packet, provider);
    }

    @Unique private long ec5$capabilityVersion;
    @Unique private boolean ec5$capabilitiesLoaded;

    @Override
    public long ec5$version() {
        return ec5$capabilityVersion;
    }

    @Override
    public boolean ec5$loaded() {
        return ec5$capabilitiesLoaded;
    }

    @Override
    public void ec5$setLoaded(boolean loaded) {
        ec5$capabilitiesLoaded = loaded;
    }

    @Override
    public void ec5$invalidate() {
        ec5$capabilityVersion++;
    }

    @Inject(method = "setRemoved", at = @At("RETURN"), require = 1)
    private void ec5$removed(CallbackInfo ci) {
        CapabilityLifetime.unload((BlockEntity) (Object) this);
    }
}
