package com.flameforge.essentialcraft5.mixin.caps;

import java.util.function.Consumer;

import com.flameforge.essentialcraft5.shim.common.ItemAbility;
import com.flameforge.essentialcraft5.shim.common.extensions.IItemExtension;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Item.class)
abstract class ItemExtensionsMixin implements IItemExtension {
    // 扩展方法原本全是接口默认方法。别的模组（精妙核心的 SophisticatedItem 等）也往 Item 上混入带默认方法的
    // 接口，同名默认方法谁也不比谁更具体，JVM 一调用就抛 IncompatibleClassChangeError: Conflicting default
    // methods（换任何没有自己覆盖的物品都炸，源质魔法5、帕秋莉手册只是谁先被拿到）。
    // 在 Item 上落成真正的方法：类上的方法压过所有接口默认值，实现仍然只写在 IItemExtension 里。
    // 这里列全接口的每个方法，以后别的模组的同名默认方法也压得住。

    @Override
    public boolean canContinueUsing(ItemStack from, ItemStack to) {
        return IItemExtension.super.canContinueUsing(from, to);
    }

    @Override
    public boolean isRepairable(ItemStack stack) {
        return IItemExtension.super.isRepairable(stack);
    }

    @Override
    public boolean doesSneakBypassUse(ItemStack stack, LevelReader level, BlockPos pos, Player player) {
        return IItemExtension.super.doesSneakBypassUse(stack, level, pos, player);
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        return IItemExtension.super.onItemUseFirst(stack, context);
    }

    @Override
    public ItemAttributeModifiers getDefaultAttributeModifiers(ItemStack stack) {
        return IItemExtension.super.getDefaultAttributeModifiers(stack);
    }

    @Override
    public ResourceLocation getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot,
                                            ArmorMaterial.Layer layer, boolean innerModel) {
        return IItemExtension.super.getArmorTexture(stack, entity, slot, layer, innerModel);
    }

    @Override
    public boolean canPerformAction(ItemStack stack, ItemAbility action) {
        return IItemExtension.super.canPerformAction(stack, action);
    }

    @Override
    public int getEnchantmentValue(ItemStack stack) {
        return IItemExtension.super.getEnchantmentValue(stack);
    }

    @Override
    public boolean supportsEnchantment(ItemStack stack, Holder<Enchantment> enchantment) {
        return IItemExtension.super.supportsEnchantment(stack, enchantment);
    }

    @Override
    public boolean isPrimaryItemFor(ItemStack stack, Holder<Enchantment> enchantment) {
        return IItemExtension.super.isPrimaryItemFor(stack, enchantment);
    }

    @Override
    public int getEnchantmentLevel(ItemStack stack, Holder<Enchantment> enchantment) {
        return IItemExtension.super.getEnchantmentLevel(stack, enchantment);
    }

    @Override
    public ItemEnchantments getAllEnchantments(ItemStack stack, HolderLookup.RegistryLookup<Enchantment> lookup) {
        return IItemExtension.super.getAllEnchantments(stack, lookup);
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return IItemExtension.super.shouldCauseReequipAnimation(oldStack, newStack, slotChanged);
    }

    @Override
    public boolean shouldCauseBlockBreakReset(ItemStack oldStack, ItemStack newStack) {
        return IItemExtension.super.shouldCauseBlockBreakReset(oldStack, newStack);
    }

    @Override
    public int getMaxStackSize(ItemStack stack) {
        return IItemExtension.super.getMaxStackSize(stack);
    }

    @Override
    public boolean isDamageable(ItemStack stack) {
        return IItemExtension.super.isDamageable(stack);
    }

    @Override
    public <T extends LivingEntity> int damageItem(ItemStack stack, int amount, T entity, Consumer<Item> onBroken) {
        return IItemExtension.super.damageItem(stack, amount, entity, onBroken);
    }

    @Override
    public boolean canElytraFly(ItemStack stack, LivingEntity entity) {
        return IItemExtension.super.canElytraFly(stack, entity);
    }

    @Override
    public boolean onDroppedByPlayer(ItemStack stack, Player player) {
        return IItemExtension.super.onDroppedByPlayer(stack, player);
    }

    @Override
    public FoodProperties getFoodProperties(ItemStack stack, LivingEntity entity) {
        return IItemExtension.super.getFoodProperties(stack, entity);
    }

    @Override
    public int getBurnTime(ItemStack stack, RecipeType<?> recipeType) {
        return IItemExtension.super.getBurnTime(stack, recipeType);
    }

    @Override
    public boolean hasCraftingRemainingItem(ItemStack stack) {
        return IItemExtension.super.hasCraftingRemainingItem(stack);
    }

    @Override
    public ItemStack getCraftingRemainingItem(ItemStack stack) {
        return IItemExtension.super.getCraftingRemainingItem(stack);
    }

    @Override
    public int getEntityLifespan(ItemStack stack, Level level) {
        return IItemExtension.super.getEntityLifespan(stack, level);
    }
}
