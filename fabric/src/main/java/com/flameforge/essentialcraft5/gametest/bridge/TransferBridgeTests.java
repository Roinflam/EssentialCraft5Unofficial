package com.flameforge.essentialcraft5.gametest.bridge;

import com.flameforge.essentialcraft5.api.ECCapabilities;
import com.flameforge.essentialcraft5.blockentity.CrafterBlockEntity;
import com.flameforge.essentialcraft5.blockentity.MagicalDisplayBlockEntity;
import com.flameforge.essentialcraft5.blockentity.MRUConverterBlockEntity;
import com.flameforge.essentialcraft5.blockentity.MagmaticSmelteryBlockEntity;
import com.flameforge.essentialcraft5.registry.ECConverters;
import com.flameforge.essentialcraft5.registry.ECCrafter;
import com.flameforge.essentialcraft5.registry.ECHoannaFramework;
import com.flameforge.essentialcraft5.registry.ECMagmatic;
import com.flameforge.essentialcraft5.registry.ECStorage;
import com.flameforge.essentialcraft5.shim.capabilities.CapabilityLifetime;
import com.flameforge.essentialcraft5.shim.common.extensions.IBlockEntityExtension;
import com.flameforge.essentialcraft5.shim.capabilities.BlockCapabilityCache;
import com.flameforge.essentialcraft5.shim.capabilities.Capabilities;
import com.flameforge.essentialcraft5.shim.core.transfer.ExternalEnergy;
import com.flameforge.essentialcraft5.shim.core.transfer.ExternalFluids;
import com.flameforge.essentialcraft5.shim.fluids.FluidStack;
import com.flameforge.essentialcraft5.shim.fluids.FluidUtil;
import com.flameforge.essentialcraft5.shim.fluids.capability.IFluidHandler.FluidAction;
import com.flameforge.essentialcraft5.shim.fluids.capability.templates.FluidTank;
import com.flameforge.essentialcraft5.shim.gametest.GameTestHolder;
import com.flameforge.essentialcraft5.shim.gametest.PrefixGameTestTemplate;
import com.flameforge.essentialcraft5.shim.items.ItemHandlerHelper;
import com.flameforge.essentialcraft5.shim.items.ItemStackHandler;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.base.SingleFluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.base.SimpleEnergyStorage;

import java.util.UUID;

@GameTestHolder("essentialcraft5")
@PrefixGameTestTemplate(false)
public final class TransferBridgeTests {
    private static final BlockPos POS = new BlockPos(2, 1, 2);

    private TransferBridgeTests() {
    }

    private static Storage<ItemVariant> storage(GameTestHelper helper) {
        var found = ItemStorage.SIDED.find(helper.getLevel(), helper.absolutePos(POS), Direction.UP);
        helper.assertTrue(found != null, "找不到机器的物品接口");
        return found;
    }

    @GameTest(template = "empty")
    public static void isolatedBlockEntityLoad(GameTestHelper helper) {
        for (var method : IBlockEntityExtension.class.getMethods()) {
            helper.assertTrue(!method.getName().equals("onLoad") || method.getParameterCount() != 0,
                    "不要向所有方块实体注入通用的 onLoad()");
        }
        for (var block : java.util.List.of(Blocks.CHEST, ECHoannaFramework.NEST_CORE.get())) {
            helper.setBlock(POS, block);
            var entity = helper.getLevel().getBlockEntity(helper.absolutePos(POS));
            helper.assertTrue(entity != null, "缺少方块实体：" + block);
            CapabilityLifetime.load(entity);
            var first = CapabilityLifetime.available(entity);
            CapabilityLifetime.load(entity);
            helper.assertTrue(first.getAsBoolean(), "重复加载不应使接口失效：" + block);
            CapabilityLifetime.unload(entity);
            helper.assertTrue(!first.getAsBoolean(), "卸载后接口仍可用：" + block);
            CapabilityLifetime.load(entity);
            var second = CapabilityLifetime.available(entity);
            helper.assertTrue(!first.getAsBoolean() && second.getAsBoolean(), "重载应只启用新接口：" + block);
            helper.setBlock(POS, Blocks.AIR);
            helper.assertTrue(!second.getAsBoolean(), "移除后接口仍可用：" + block);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void blockEntityExtensionMethodsLiveOnTheClass(GameTestHelper helper) {
        // Placebo 的 IBlockEntityExtension 也往 BlockEntity 上混入同名默认方法。
        // 扩展方法必须是类上的方法，否则同名默认方法并存时 JVM 一调用就抛 Conflicting default methods。
        helper.assertTrue(declares(BlockEntity.class, "handleUpdateTag", CompoundTag.class, HolderLookup.Provider.class)
                        && declares(BlockEntity.class, "onDataPacket", Connection.class,
                                ClientboundBlockEntityDataPacket.class, HolderLookup.Provider.class)
                        && declares(BlockEntity.class, "invalidateCapabilities")
                        && declares(BlockEntity.class, "onChunkUnloaded")
                        && declares(BlockEntity.class, "getModelData")
                        && declares(BlockEntity.class, "ec5$onLoad"),
                "BlockEntity 的扩展方法应落在 BlockEntity 类上");
        helper.setBlock(POS, Blocks.CHEST);
        var chest = helper.getLevel().getBlockEntity(helper.absolutePos(POS));
        helper.assertTrue(chest != null, "缺少箱子方块实体");
        var registries = helper.getLevel().registryAccess();
        chest.handleUpdateTag(chest.saveWithoutMetadata(registries), registries);
        chest.onDataPacket(null, ClientboundBlockEntityDataPacket.create(chest), registries);
        chest.invalidateCapabilities();
        chest.onChunkUnloaded();
        helper.assertTrue(chest.getModelData() != null, "模型数据不应为空");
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

    @GameTest(template = "empty")
    public static void chestRollbackRestoresBothSlots(GameTestHelper helper) {
        helper.setBlock(POS, ECStorage.MAGICAL_CHEST.get());
        Storage<ItemVariant> chest = storage(helper);
        ItemVariant stone = ItemVariant.of(Items.COBBLESTONE);
        try (Transaction outer = Transaction.openOuter()) {
            helper.assertTrue(chest.insert(stone, 65, outer) == 65, "应跨格放入 65 个");
            try (Transaction inner = outer.openNested()) {
                helper.assertTrue(chest.extract(stone, 64, inner) == 64, "内层应能取走一组");
                inner.commit();
            }
        }
        try (Transaction transaction = Transaction.openOuter()) {
            helper.assertTrue(chest.extract(stone, 65, transaction) == 0, "外层撤销后两格都应为空");
            helper.assertTrue(chest.insert(stone, 65, transaction) == 65, "再次放入应成功");
            transaction.commit();
        }
        try (Transaction transaction = Transaction.openOuter()) {
            helper.assertTrue(chest.extract(stone, 100, transaction) == 65, "一次提交只能取回 65 个");
            transaction.commit();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void crafterRespectsSlotsAndRollback(GameTestHelper helper) {
        helper.setBlock(POS, ECCrafter.CRAFTER.get());
        CrafterBlockEntity machine = (CrafterBlockEntity) helper.getBlockEntity(POS);
        SlottedStorage<ItemVariant> port = (SlottedStorage<ItemVariant>) storage(helper);
        ItemVariant planks = ItemVariant.of(Items.OAK_PLANKS);
        try (Transaction tx = Transaction.openOuter()) {
            helper.assertTrue(port.insert(planks, 1, tx) == 0, "没有框架时不能给空格送料");
        }
        machine.getInventory().setStackInSlot(0, planks.toStack());
        try (Transaction tx = Transaction.openOuter()) {
            helper.assertTrue(port.getSlot(CrafterBlockEntity.SLOT_OUTPUT).insert(planks, 1, tx) == 0, "禁止向产物格送料");
            helper.assertTrue(port.getSlot(0).insert(planks, 1, tx) == 1, "应能给合成格送料");
            helper.assertTrue(port.getSlot(0).extract(planks, 1, tx) == 0, "不许从原料格抽回");
        }
        helper.assertTrue(machine.getInventory().getStackInSlot(0).getCount() == 1 && machine.manualCount(0) == 0,
                "撤销只能留下原样品，不能提前结算手投计数");
        try (Transaction tx = Transaction.openOuter()) {
            helper.assertTrue(port.getSlot(0).insert(planks, 1, tx) == 1, "撤销后应能重试");
            try (Transaction inner = tx.openNested()) {
                helper.assertTrue(port.getSlot(0).insert(planks, 3, inner) == 3, "内层应能继续送入");
            }
            try (Transaction inner = tx.openNested()) {
                helper.assertTrue(port.getSlot(0).insert(planks, 2, inner) == 2, "第二次送入失败");
                inner.commit();
            }
            helper.assertTrue(machine.manualCount(0) == 0, "最外层提交前不能结算");
            tx.commit();
        }
        helper.assertTrue(machine.getInventory().getStackInSlot(0).getCount() == 4 && machine.manualCount(0) == 1,
                "同槽分两次送入仍只有最初的一个是手投");
        machine.getInventory().setStackInSlot(CrafterBlockEntity.SLOT_OUTPUT, new ItemStack(Items.STICK, 2));
        try (Transaction tx = Transaction.openOuter()) {
            helper.assertTrue(port.extract(ItemVariant.of(Items.STICK), 8, tx) == 2, "产物只取实际数量");
            tx.commit();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void barrelPartialInsertPreservesRemainder(GameTestHelper helper) {
        helper.setBlock(POS, Blocks.BARREL);
        var barrel = helper.getBlockEntity(POS);
        Container inventory = (Container) barrel;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            inventory.setItem(slot, new ItemStack(Items.STONE, slot == 0 ? 63 : 64));
        }
        var port = ECCapabilities.items(barrel, Direction.UP).orElseThrow(AssertionError::new);
        ItemStack offered = new ItemStack(Items.STONE, 5);
        helper.assertTrue(ItemHandlerHelper.insertItemStacked(port, offered, true).getCount() == 4
                && inventory.getItem(0).getCount() == 63, "模拟不得真放入或重复计算余量");
        ItemStack left = ItemHandlerHelper.insertItemStacked(port, offered, false);
        helper.assertTrue(left.getCount() == 4 && inventory.getItem(0).getCount() == 64, "只应存进一个");
        helper.assertTrue(ItemHandlerHelper.insertItemStacked(port, left, false).getCount() == 4, "放不下的仍归调用方");
        helper.assertTrue(port.extractItem(0, 1, true).getCount() == 1 && inventory.getItem(0).getCount() == 64, "模拟抽取不得改变物品栏");
        helper.assertTrue(port.extractItem(0, 1, false).getCount() == 1 && inventory.getItem(0).getCount() == 63, "实际抽取只能减少一件");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void pipeLeavesUnacceptedItemsInSource(GameTestHelper helper) {
        helper.setBlock(POS, ECStorage.MAGICAL_CHEST.get());
        helper.setBlock(POS.east(), Blocks.BARREL);
        var chest = (SlottedStorage<ItemVariant>) storage(helper);
        Container barrel = (Container) helper.getBlockEntity(POS.east());
        var destination = ItemStorage.SIDED.find(helper.getLevel(), helper.absolutePos(POS.east()), Direction.UP);
        helper.assertTrue(destination != null, "缺少木桶接口");
        for (int slot = 0; slot < barrel.getContainerSize(); slot++) {
            barrel.setItem(slot, new ItemStack(Items.STONE, 64));
        }
        ItemVariant stone = ItemVariant.of(Items.STONE);
        try (Transaction tx = Transaction.openOuter()) {
            helper.assertTrue(chest.insert(stone, 5, tx) == 5, "源箱应有五个物品");
            helper.assertTrue(StorageUtil.move(chest, destination, stone::equals, 5, tx) == 0, "满仓不能再搬入");
            tx.commit();
        }
        helper.assertTrue(chest.getSlot(0).getAmount() == 5, "目标满仓时物品应留在源箱");
        barrel.setItem(0, new ItemStack(Items.STONE, 62));
        try (Transaction tx = Transaction.openOuter()) {
            helper.assertTrue(StorageUtil.move(chest, destination, stone::equals, 5, tx) == 2, "只能搬入两件");
        }
        helper.assertTrue(chest.getSlot(0).getAmount() == 5 && barrel.getItem(0).getCount() == 62, "撤销要同时恢复两边");
        try (Transaction tx = Transaction.openOuter()) {
            helper.assertTrue(StorageUtil.move(chest, destination, stone::equals, 5, tx) == 2, "撤销后应能重试");
            tx.commit();
        }
        helper.assertTrue(chest.getSlot(0).getAmount() == 3 && barrel.getItem(0).getCount() == 64, "两箱物品总数应守恒");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void hoppersFeedCrafterAndOnlyPullOutput(GameTestHelper helper) {
        var middle = POS.above();
        var hopper = Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN);
        helper.setBlock(POS, hopper);
        helper.setBlock(middle, ECCrafter.CRAFTER.get());
        helper.setBlock(middle.above(), hopper);
        Container input = (Container) helper.getBlockEntity(middle.above());
        Container output = (Container) helper.getBlockEntity(POS);
        CrafterBlockEntity machine = helper.getBlockEntity(middle);
        machine.getInventory().setStackInSlot(0, new ItemStack(Items.OAK_PLANKS));
        machine.getInventory().setStackInSlot(CrafterBlockEntity.SLOT_OUTPUT, new ItemStack(Items.STICK, 2));
        input.setItem(0, new ItemStack(Items.OAK_PLANKS, 2));
        helper.startSequence().thenExecuteAfter(35, () -> {
            helper.assertTrue(input.isEmpty() && machine.getInventory().getStackInSlot(0).getCount() == 3,
                    "上方漏斗应补足两块木板，原料不能被下方抽走");
            helper.assertTrue(machine.manualCount(0) == 1, "原样品以外都是漏斗送入");
            helper.assertTrue(machine.getInventory().getStackInSlot(CrafterBlockEntity.SLOT_OUTPUT).isEmpty()
                    && output.countItem(Items.STICK) == 2 && output.countItem(Items.OAK_PLANKS) == 0,
                    "下方漏斗应只拿到两个产物");
        }).thenSucceed();
    }

    @GameTest(template = "empty")
    public static void displayRestoresItemComponentsAfterAbort(GameTestHelper helper) {
        helper.setBlock(POS, ECStorage.MAGICAL_DISPLAY.get());
        MagicalDisplayBlockEntity display = helper.getBlockEntity(POS);
        var storage = storage(helper);
        ItemStack named = new ItemStack(Items.PAPER);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("样品"));
        ItemVariant paper = ItemVariant.of(named);
        try (Transaction tx = Transaction.openOuter()) {
            helper.assertTrue(storage.insert(paper, 8, tx) == 1, "展示台只能收一件");
            tx.commit();
        }
        try (Transaction tx = Transaction.openOuter()) {
            helper.assertTrue(storage.extract(ItemVariant.of(Items.PAPER), 1, tx) == 0, "不能用普通纸取出有名物品");
            helper.assertTrue(storage.extract(paper, 1, tx) == 1, "取出展示物失败");
            helper.assertTrue(storage.insert(ItemVariant.of(Items.DIAMOND), 1, tx) == 1, "空位应能接收替换物");
        }
        helper.assertTrue(ItemStack.matches(named, display.getDisplayed()), "撤销应恢复原物品及其组件");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void shulkerMovesRemainVisibleAcrossLookups(GameTestHelper helper) {
        ItemStack box = new ItemStack(Items.BLUE_SHULKER_BOX);
        box.set(DataComponents.CUSTOM_NAME, Component.literal("材料"));
        var first = ECCapabilities.items(box).orElseThrow();
        var old = ECCapabilities.items(box).orElseThrow();
        helper.assertTrue(first.getSlots() == 27, "潜影盒应有 27 个槽");
        helper.assertTrue(first.insertItem(0, new ItemStack(Items.SHULKER_BOX), false).getCount() == 1,
                "潜影盒不能互相套入");
        helper.assertTrue(first.insertItem(0, new ItemStack(Items.COBBLESTONE, 3), false).isEmpty(), "存入潜影盒失败");
        helper.assertTrue(old.extractItem(0, 1, false).isEmpty(), "旧接口不能用过期内容覆盖潜影盒");
        var before = box.copy();
        try (Transaction tx = Transaction.openOuter()) {
            helper.assertTrue(first.extractItem(0, 2, false).getCount() == 2, "取出数量不符");
            var again = ECCapabilities.items(box).orElseThrow();
            helper.assertTrue(again.getStackInSlot(0).getCount() == 1, "同一事务内重查不能重复取出");
            helper.assertTrue(again.extractItem(0, 2, false).getCount() == 1, "第二次只能取剩余一件");
        }
        helper.assertTrue(ItemStack.matches(before, box), "撤销后潜影盒内容和名字都应还原");
        var readBack = ECCapabilities.items(box).orElseThrow();
        helper.assertTrue(readBack.extractItem(0, 4, false).getCount() == 3
                && ECCapabilities.items(box).orElseThrow().getStackInSlot(0).isEmpty(), "提交后内容应实际写回");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void machineComponentsSurviveSaveAndReload(GameTestHelper helper) {
        var provider = helper.getLevel().registryAccess();
        var handler = new ItemStackHandler(5);
        ItemStack named = new ItemStack(Items.PAPER, 7);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("留样"));
        handler.setStackInSlot(3, named);
        CompoundTag saved = handler.serializeNBT(provider);
        var entry = saved.getList("Items", Tag.TAG_COMPOUND).getCompound(0);
        helper.assertTrue(saved.getInt("Size") == 5 && entry.getInt("Slot") == 3
                && entry.getInt("count") == 7 && entry.contains("components"), "物品存档字段不符");
        var restored = new ItemStackHandler(1);
        restored.deserializeNBT(provider, saved);
        helper.assertTrue(restored.getSlots() == 5 && ItemStack.matches(named, restored.getStackInSlot(3)), "物品组件未恢复");
        var patch = DataComponentPatch.builder().set(DataComponents.CUSTOM_NAME, Component.literal("岩浆")).build();
        var tank = new FluidTank(8000, stack -> true);
        tank.setFluid(new FluidStack(Fluids.LAVA, 123, patch));
        CompoundTag written = tank.writeToNBT(provider, new CompoundTag());
        CompoundTag contents = written.getCompound("Fluid");
        helper.assertTrue("minecraft:lava".equals(contents.getString("id")) && contents.getInt("amount") == 123
                && contents.contains("components"), "流体存档字段不符");
        var copy = new FluidTank(8000, stack -> true).readFromNBT(provider, written);
        helper.assertTrue(copy.getFluidAmount() == 123 && copy.getFluid().isFluidEqual(tank.getFluid()), "流体组件未恢复");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void transferHandlesExpireAcrossReentry(GameTestHelper helper) {
        helper.setBlock(POS, ECStorage.MAGICAL_CHEST.get());
        var level = helper.getLevel();
        var pos = helper.absolutePos(POS);
        var chest = helper.getBlockEntity(POS);
        int[] notifications = {0, 0};
        level.registerCapabilityListener(pos, () -> ++notifications[1] < 2);
        var cache = BlockCapabilityCache.create(Capabilities.ItemHandler.BLOCK, level, pos, Direction.UP,
                () -> true, () -> notifications[0]++);
        helper.assertTrue(cache.getCapability() != null, "新放的箱子应能被查询");
        var old = storage(helper);
        level.removeBlockEntity(pos);
        helper.assertTrue(notifications[0] == 1 && notifications[1] == 1, "移除时应只发一次失效通知");
        level.setBlockEntity(chest);
        helper.assertTrue(notifications[0] == 1 && notifications[1] == 2, "重新放回时应通知观察者，已失效的缓存不用再通知");
        helper.assertTrue(cache.getCapability() != null, "同一个箱子重进区块后应能重新查询");
        try (Transaction tx = Transaction.openOuter()) {
            helper.assertTrue(old.insert(ItemVariant.of(Items.STONE), 1, tx) == 0, "旧接口不应复活");
            helper.assertTrue(storage(helper).insert(ItemVariant.of(Items.STONE), 1, tx) == 1, "新接口未接通");
            tx.commit();
        }
        helper.assertTrue(cache.getCapability().getStackInSlot(0).getCount() == 1, "同一件物品只能存入一次");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void externalTankNeverLosesFractionalUnits(GameTestHelper helper) {
        long unit = FluidUtil.MILLIBUCKET;
        SingleFluidStorage storage = new SingleFluidStorage() {
            @Override
            protected long getCapacity(FluidVariant variant) {
                return 2 * unit + 7;
            }
        };
        var bridge = new ExternalFluids(storage, () -> true);
        FluidStack lava = new FluidStack(Fluids.LAVA, 3);
        helper.assertTrue(bridge.fill(lava, FluidAction.SIMULATE) == 2 && storage.getAmount() == 0, "模拟不能留下余量");
        try (Transaction tx = Transaction.openOuter()) {
            helper.assertTrue(bridge.fill(lava, FluidAction.EXECUTE) == 2 && storage.getAmount() == 2 * unit,
                    "不能多存不足一毫桶的零头");
        }
        helper.assertTrue(storage.getAmount() == 0, "外层撤销应清空");
        try (Transaction tx = Transaction.openOuter()) {
            storage.insert(FluidVariant.of(Fluids.LAVA), 2 * unit + 7, tx);
            tx.commit();
        }
        helper.assertTrue(bridge.drain(lava, FluidAction.EXECUTE).getAmount() == 2 && storage.getAmount() == 7,
                "抽走整毫桶后零头必须留在原罐");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void externalEnergyRespectsOuterTransaction(GameTestHelper helper) {
        var storage = new SimpleEnergyStorage(180, 100, 60);
        var bridge = new ExternalEnergy(storage, () -> true);
        helper.assertTrue(bridge.receiveEnergy(200, true) == 100 && storage.getAmount() == 0, "试充不该改电量");
        helper.assertTrue(bridge.receiveEnergy(200, false) == 100 && storage.getAmount() == 100, "充电不得超过上限");
        try (Transaction tx = Transaction.openOuter()) {
            helper.assertTrue(bridge.extractEnergy(100, false) == 60 && storage.getAmount() == 40, "抽取量不符");
        }
        helper.assertTrue(storage.getAmount() == 100, "撤销要归还外部能量");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void lavaBucketNeedsRoomForTheWholeBucket(GameTestHelper helper) {
        ItemStack bucket = new ItemStack(Items.LAVA_BUCKET);
        FluidTank tank = new FluidTank(1000, fluid -> fluid.getFluid() == Fluids.LAVA);
        helper.assertTrue(FluidUtil.getFluidContained(bucket).orElseThrow().getAmount() == 1000, "应读到一整桶岩浆");
        tank.setFluid(new FluidStack(Fluids.LAVA, 1));
        helper.assertFalse(FluidUtil.tryEmptyContainer(bucket, tank, 1000, null, true).isSuccess(), "不足一桶的空间不能灌入");
        helper.assertTrue(tank.getFluidAmount() == 1 && bucket.is(Items.LAVA_BUCKET), "放不下时不能改变任一容器");
        tank.setFluid(FluidStack.EMPTY);
        var simulated = FluidUtil.tryEmptyContainer(bucket, tank, 1000, null, false);
        helper.assertTrue(simulated.isSuccess() && simulated.getResult().is(Items.BUCKET) && tank.isEmpty(), "模拟必须返回空桶且不写入");
        var result = FluidUtil.tryEmptyContainer(bucket, tank, 1000, null, true);
        helper.assertTrue(result.isSuccess() && result.getResult().is(Items.BUCKET)
                && result.getResult().getCount() == 1 && tank.getFluidAmount() == 1000, "执行后应接收一整桶，退一个空桶");
        helper.assertTrue(bucket.is(Items.LAVA_BUCKET), "由机器消耗输入，不能在装填时重复扣除");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void lavaUsesWholeMillibuckets(GameTestHelper helper) {
        helper.setBlock(POS, ECMagmatic.MAGMATIC_SMELTERY.get());
        var machine = (MagmaticSmelteryBlockEntity) helper.getBlockEntity(POS);
        var lava = FluidVariant.of(Fluids.LAVA);
        var tank = FluidStorage.SIDED.find(helper.getLevel(), helper.absolutePos(POS), Direction.UP);
        helper.assertTrue(tank != null, "找不到岩浆罐");
        try (Transaction tx = Transaction.openOuter()) {
            helper.assertTrue(tank.insert(FluidVariant.of(Fluids.WATER), FluidConstants.BUCKET, tx) == 0, "不能收水");
            helper.assertTrue(tank.insert(lava, FluidUtil.MILLIBUCKET - 1, tx) == 0, "不吞掉零头");
            helper.assertTrue(tank.insert(lava, FluidConstants.BUCKET, tx) == FluidConstants.BUCKET, "应收一桶岩浆");
        }
        helper.assertTrue(machine.getLavaAmount() == 0, "撤销后岩浆应为空");
        machine.getTank().setFluid(new FluidStack(Fluids.LAVA, 7500));
        try (Transaction tx = Transaction.openOuter()) {
            helper.assertTrue(tank.insert(lava, FluidConstants.BUCKET, tx) == FluidConstants.BUCKET / 2, "最多只剩半桶空间");
            helper.assertTrue(tank.extract(lava, FluidConstants.BUCKET, tx) == 0, "只许灌入");
            tx.commit();
        }
        helper.assertTrue(machine.getLavaAmount() == 8000, "罐内应为 8000 mB");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void energyRollbackRestoresQuotaAndCounters(GameTestHelper helper) {
        helper.setBlock(POS, ECConverters.MRU_CONVERTER.get());
        var machine = (MRUConverterBlockEntity) helper.getBlockEntity(POS);
        machine.setOwner(UUID.randomUUID(), "energy");
        machine.markPlaced(0L);
        machine.getMRUStorage().setMRU(machine.getMRUStorage().getMaxMRU());
        helper.onEachTick(() -> machine.getMRUStorage().setMRU(machine.getMRUStorage().getMaxMRU()));
        helper.startSequence().thenExecuteAfter(25, () -> {
            var storage = EnergyStorage.SIDED.find(helper.getLevel(), helper.absolutePos(POS), Direction.UP);
            helper.assertTrue(storage != null, "找不到能量接口");
            int before = machine.buffer();
            long sent = machine.totalOutput();
            try (Transaction tx = Transaction.openOuter()) {
                helper.assertTrue(storage.extract(1000, tx) == 80, "每刻最多 80");
            }
            helper.assertTrue(machine.buffer() == before && machine.totalOutput() == sent, "撤销应归还缓存和累计值");
            try (Transaction tx = Transaction.openOuter()) {
                helper.assertTrue(storage.extract(1000, tx) == 80 && storage.extract(1, tx) == 0, "撤销后额度应只恢复一次");
                tx.commit();
            }
            helper.assertTrue(machine.buffer() == before - 80 && machine.totalOutput() == sent + 80, "实际只输出一次");
        }).thenExecuteAfter(2, () -> helper.assertTrue(machine.recentOutput() == 80, "撤销的抽取不应计入后续产量"))
                .thenSucceed();
    }
}
