package com.flameforge.essentialcraft5.gametest.bridge;

import com.flameforge.essentialcraft5.gametest.ProtectionFrameworkTests;
import com.flameforge.essentialcraft5.item.EssentialTool;
import com.flameforge.essentialcraft5.registry.ECComputer;
import com.flameforge.essentialcraft5.registry.ECDecorations;
import com.flameforge.essentialcraft5.registry.ECEssentialTools;
import com.flameforge.essentialcraft5.shim.core.item.ItemHooks;
import com.flameforge.essentialcraft5.shim.gametest.GameTestHolder;
import com.flameforge.essentialcraft5.shim.gametest.PrefixGameTestTemplate;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;

@GameTestHolder("essentialcraft5")
@PrefixGameTestTemplate(false)
public final class ItemExtensionBridgeTests {
    private ItemExtensionBridgeTests() {
    }

    @GameTest(template = "empty")
    public static void recipeRemaindersAndFuelUseTheStack(GameTestHelper helper) {
        ItemStack chisel = new ItemStack(ECDecorations.MAGICAL_CHISEL.get());
        chisel.setDamageValue(chisel.getMaxDamage() - 2);
        ItemStack next = chisel.getRecipeRemainder();
        helper.assertTrue(!next.isEmpty() && next.getDamageValue() == chisel.getMaxDamage() - 1
                && ItemStack.matches(next, chisel.getCraftingRemainingItem()), "配方和机器应退回同一损耗的凿子");
        helper.assertTrue(chisel.getDamageValue() == chisel.getMaxDamage() - 2 && next.getRecipeRemainder().isEmpty(),
                "查询不能修改输入，用完也不能多退一件");
        var fuel = new ItemStack(Items.LAVA_BUCKET);
        helper.assertTrue(fuel.getBurnTime(null) == 20000 && fuel.getCraftingRemainingItem().is(Items.BUCKET),
                "岩浆桶应保持原版燃烧时间并退回空桶");
        helper.assertTrue(ItemStack.EMPTY.getBurnTime(null) == 0 && new ItemStack(Items.STONE).getBurnTime(null) == 0,
                "空物品与石头不能当燃料");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void toolChargeAndHotbarChangesAreDistinct(GameTestHelper helper) {
        var tool = ECEssentialTools.ESSENTIAL_PICKAXE.get();
        var full = EssentialTool.full(tool);
        var used = EssentialTool.withMRU(tool, EssentialTool.capacity() - 1);
        var empty = EssentialTool.withMRU(tool, 0);
        helper.assertTrue(!ItemStack.matches(full, used) && ItemHooks.keepInHand(full, used, false, false),
                "只消耗少量 MRU 时不应重新抬手");
        helper.assertFalse(ItemHooks.keepInHand(full, used, true, false), "更换快捷栏槽位时应更新手部动画");
        helper.assertTrue(!full.shouldCauseBlockBreakReset(used) && full.shouldCauseBlockBreakReset(empty),
                "只有失去供能才重置挖掘进度");
        helper.assertTrue(full.shouldCauseBlockBreakReset(new ItemStack(Items.DIAMOND_PICKAXE)),
                "换成其他工具应重新挖掘");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void playerArmorDurabilityPreservesVanillaItems(GameTestHelper helper) {
        var player = ProtectionFrameworkTests.realPlayer(helper);
        player.setGameMode(GameType.SURVIVAL);
        ItemStack protectedHelmet = new ItemStack(ECComputer.COMPUTER_HELMET.get());
        ItemStack ordinary = new ItemStack(Items.DIAMOND_HELMET);
        protectedHelmet.hurtAndBreak(3, player, EquipmentSlot.HEAD);
        ordinary.hurtAndBreak(3, player, EquipmentSlot.HEAD);
        helper.assertTrue(protectedHelmet.getDamageValue() == 0 && ordinary.getDamageValue() == 3,
                "玩家穿戴的特殊头盔应免损耗，普通头盔仍按原版扣除");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void extensionMethodsLiveOnTheVanillaClasses(GameTestHelper helper) {
        // 精妙核心的 SophisticatedItem / SophisticatedItemStack 也往 Item / ItemStack 混入带默认方法的接口。
        // 扩展方法只靠接口默认值时同名默认方法并存，JVM 一调用就抛 Conflicting default methods；
        // 必须是类上的方法才压得住，这里盯住和精妙核心撞名的那几个。
        helper.assertTrue(declares(Item.class, "shouldCauseReequipAnimation", ItemStack.class, ItemStack.class, boolean.class)
                        && declares(Item.class, "getBurnTime", ItemStack.class, RecipeType.class)
                        && declares(Item.class, "onItemUseFirst", ItemStack.class, UseOnContext.class)
                        && declares(Item.class, "getFoodProperties", ItemStack.class, LivingEntity.class)
                        && declares(Item.class, "onDroppedByPlayer", ItemStack.class, Player.class)
                        && declares(Item.class, "getEnchantmentLevel", ItemStack.class, Holder.class),
                "Item 的扩展方法应落在 Item 类上");
        helper.assertTrue(declares(ItemStack.class, "onDroppedByPlayer", Player.class)
                        && declares(ItemStack.class, "getBurnTime", RecipeType.class)
                        && declares(ItemStack.class, "onItemUseFirst", UseOnContext.class)
                        && declares(ItemStack.class, "getEnchantmentLevel", Holder.class),
                "ItemStack 的扩展方法应落在 ItemStack 类上");
        ItemStack stone = new ItemStack(Items.STONE);
        helper.assertTrue(stone.getItem().shouldCauseReequipAnimation(stone, stone.copy(), false)
                        && stone.getBurnTime(null) == 0 && stone.onDroppedByPlayer(null),
                "类上的扩展方法照常按原行为调用");
        helper.succeed();
    }

    private static boolean declares(Class<?> owner, String name, Class<?>... parameters) {
        try {
            owner.getDeclaredMethod(name, parameters);
            return true;
        } catch (NoSuchMethodException e) {
            return false;
        }
    }
}
