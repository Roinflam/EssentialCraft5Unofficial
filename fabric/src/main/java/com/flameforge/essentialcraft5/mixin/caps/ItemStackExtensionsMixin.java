package com.flameforge.essentialcraft5.mixin.caps;

import com.flameforge.essentialcraft5.shim.capabilities.ItemCapability;
import com.flameforge.essentialcraft5.shim.common.ItemAbility;
import com.flameforge.essentialcraft5.shim.common.extensions.IItemStackExtension;
import net.minecraft.core.Holder;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ItemStack.class)
abstract class ItemStackExtensionsMixin implements IItemStackExtension {
    // 同 ItemExtensionsMixin：精妙核心的 SophisticatedItemStack 也往 ItemStack 上混入同名默认方法，
    // 落在类上才不会有 Conflicting default methods。
    // getEnchantmentLevel / getAllEnchantments 由 ItemStackSealMixin 给出，这里不重复（封印那两处会检查调用）。
    // 接口方法铺开，别的模组的同名默认方法也压得住。

    @Override
    public <T, C> T getCapability(ItemCapability<T, C> capability, C context) {
        return IItemStackExtension.super.getCapability(capability, context);
    }

    @Override
    public <T> T getCapability(ItemCapability<T, Void> capability) {
        return IItemStackExtension.super.getCapability(capability);
    }

    @Override
    public boolean isRepairable() {
        return IItemStackExtension.super.isRepairable();
    }

    @Override
    public InteractionResult onItemUseFirst(UseOnContext context) {
        return IItemStackExtension.super.onItemUseFirst(context);
    }

    @Override
    public ItemAttributeModifiers getAttributeModifiers() {
        return IItemStackExtension.super.getAttributeModifiers();
    }

    @Override
    public boolean canPerformAction(ItemAbility action) {
        return IItemStackExtension.super.canPerformAction(action);
    }

    @Override
    public int getEnchantmentValue() {
        return IItemStackExtension.super.getEnchantmentValue();
    }

    @Override
    public boolean supportsEnchantment(Holder<Enchantment> enchantment) {
        return IItemStackExtension.super.supportsEnchantment(enchantment);
    }

    @Override
    public boolean isPrimaryItemFor(Holder<Enchantment> enchantment) {
        return IItemStackExtension.super.isPrimaryItemFor(enchantment);
    }

    @Override
    public ItemEnchantments getTagEnchantments() {
        return IItemStackExtension.super.getTagEnchantments();
    }

    @Override
    public boolean shouldCauseBlockBreakReset(ItemStack replacement) {
        return IItemStackExtension.super.shouldCauseBlockBreakReset(replacement);
    }

    @Override
    public boolean onDroppedByPlayer(Player player) {
        return IItemStackExtension.super.onDroppedByPlayer(player);
    }

    @Override
    public boolean canElytraFly(LivingEntity entity) {
        return IItemStackExtension.super.canElytraFly(entity);
    }

    @Override
    public FoodProperties getFoodProperties(LivingEntity entity) {
        return IItemStackExtension.super.getFoodProperties(entity);
    }

    @Override
    public int getBurnTime(RecipeType<?> recipeType) {
        return IItemStackExtension.super.getBurnTime(recipeType);
    }

    @Override
    public boolean hasCraftingRemainingItem() {
        return IItemStackExtension.super.hasCraftingRemainingItem();
    }

    @Override
    public ItemStack getCraftingRemainingItem() {
        return IItemStackExtension.super.getCraftingRemainingItem();
    }

    @Override
    public int getEntityLifespan(Level level) {
        return IItemStackExtension.super.getEntityLifespan(level);
    }

    @Override
    public boolean isComponentsPatchEmpty() {
        return IItemStackExtension.super.isComponentsPatchEmpty();
    }
}
