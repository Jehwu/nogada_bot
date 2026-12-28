package dev.nogadabot;

import java.util.function.Predicate;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** 인벤토리: 도구/무기/음식 고르기와 손에 들기 */
final class Inv {
	/** 이만큼 남으면 부서지기 전에 안 씀 */
	static final int TOOL_MARGIN = 10;
	static final int SLOTS = 36;
	/** 0부터 이 앞까지가 핫바 */
	static final int HOTBAR = 9;

	private final Bot bot;
	private int clickDelay;

	Inv(Bot bot) {
		this.bot = bot;
	}

	void tick() {
		if (clickDelay > 0) clickDelay--;
	}

	/** 방금 인벤을 만졌으면 그동안 가만히 있음 (바닐라에선 인벤을 열고 하는 동작) */
	boolean busy() {
		return clickDelay > 0;
	}

	private Inventory inv() {
		return bot.player().getInventory();
	}

	static String id(ItemStack s) {
		return BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
	}

	static boolean usable(ItemStack s) {
		return !s.isEmpty() && (!s.isDamageableItem() || s.getMaxDamage() - s.getDamageValue() > (Config.toolSwap ? TOOL_MARGIN : 0));
	}

	int count(Predicate<ItemStack> what) {
		int n = 0;
		for (int i = 0; i < SLOTS; i++) {
			ItemStack s = inv().getItem(i);
			if (!s.isEmpty() && what.test(s)) n += s.getCount();
		}
		return n;
	}

	int freeSlots() {
		int n = 0;
		for (int i = 0; i < SLOTS; i++) if (inv().getItem(i).isEmpty()) n++;
		return n;
	}

	int find(Predicate<ItemStack> what) {
		int sel = inv().getSelectedSlot();
		if (!inv().getItem(sel).isEmpty() && what.test(inv().getItem(sel))) return sel;
		for (int i = 0; i < SLOTS; i++) {
			ItemStack s = inv().getItem(i);
			if (!s.isEmpty() && what.test(s)) return i;
		}
		return -1;
	}

	/** 손에 들기. 다 들었으면 true, 옮기는 중이면 false */
	boolean hold(int slot) {
		LocalPlayer p = bot.player();
		if (slot < 0) return false;
		if (slot < 9) {
			if (inv().getSelectedSlot() != slot) inv().setSelectedSlot(slot);
			return true;
		}
		if (clickDelay > 0 || p.containerMenu != p.inventoryMenu) return false;
		int hot = hotbarSpace();
		click(slot, hot, ContainerInput.SWAP);
		inv().setSelectedSlot(hot);
		return false;
	}

	/** 왼손으로 옮기기 */
	boolean toOffhand(int slot) {
		LocalPlayer p = bot.player();
		if (slot < 0 || clickDelay > 0 || p.containerMenu != p.inventoryMenu) return false;
		click(slot < 9 ? 36 + slot : slot, 40, ContainerInput.SWAP);
		return true;
	}

	private void click(int menuSlot, int button, ContainerInput kind) {
		LocalPlayer p = bot.player();
		bot.mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, menuSlot, button, kind, p);
		clickDelay = 5;
	}

	private static final String[] ARMOR = {"_helmet", "_chestplate", "_leggings", "_boots"};
	private static final EquipmentSlot[] ARMOR_SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	/** 비어 있는 갑옷 칸에 인벤에 있는 갑옷을 입음. 입었으면 true */
	boolean wearArmor() {
		LocalPlayer p = bot.player();
		if (clickDelay > 0 || p.containerMenu != p.inventoryMenu) return false;
		for (int a = 0; a < ARMOR.length; a++) {
			if (!p.getItemBySlot(ARMOR_SLOTS[a]).isEmpty()) continue;
			for (int i = 0; i < SLOTS; i++) {
				ItemStack s = inv().getItem(i);
				if (s.isEmpty() || !id(s).endsWith(ARMOR[a]) || !usable(s)) continue;
				click(i < 9 ? 36 + i : i, 0, ContainerInput.QUICK_MOVE);
				return true;
			}
		}
		return false;
	}

	/** 핫바에서 비었거나 덜 중요한 칸 */
	private int hotbarSpace() {
		for (int i = 0; i < 9; i++) if (inv().getItem(i).isEmpty()) return i;
		for (int i = 8; i >= 0; i--) {
			ItemStack s = inv().getItem(i);
			if (!s.isDamageableItem() && !s.has(DataComponents.FOOD) && !isTotem(s)) return i;
		}
		return inv().getSelectedSlot();
	}

	// ───────── 고르기 ─────────

	/** 이 블록을 캘 도구. 도구가 꼭 필요한데 없으면 -1 */
	int toolFor(BlockState s) {
		// 눈 블록처럼 무른 건 삽이 없어도 손으로 치울 수 있음
		boolean must = s.requiresCorrectToolForDrops() && s.getDestroySpeed(bot.level(), net.minecraft.core.BlockPos.ZERO) > 0.6f;
		int best = -1;
		float score = 0;
		// 나뭇잎은 도구를 아끼려고 손으로
		boolean byHand = s.is(BlockTags.LEAVES);
		for (int i = 0; i < SLOTS && !byHand; i++) {
			ItemStack t = inv().getItem(i);
			if (!usable(t) || !t.isDamageableItem()) continue;
			if (must && !t.isCorrectToolForDrops(s)) continue;
			float v = t.getDestroySpeed(s);
			if (v <= 1) continue;
			if (i == inv().getSelectedSlot()) v += 0.02f;
			if (i < 9) v += 0.01f;
			if (v > score) {
				score = v;
				best = i;
			}
		}
		if (best >= 0) return best;
		if (must) return -1;
		// 손으로 캐는 블록: 망가지기 직전인 도구나 무기를 들고 있으면 바꿈
		if (!inv().getSelectedItem().isDamageableItem()) return inv().getSelectedSlot();
		for (int i = 0; i < 9; i++) if (!inv().getItem(i).isDamageableItem()) return i;
		return inv().getSelectedSlot();
	}

	/** 때릴 때 쓸 무기. 칼은 휩쓸기로 옆 사람까지 때려서, 근처에 누가 있으면 다른 걸 고름 */
	int weapon(net.minecraft.world.entity.Entity target) {
		if (bot.hands.bystander(target, false)) {
			int w = weapon(false);
			if (w >= 0) return w;
		}
		return weapon(true);
	}

	private int weapon(boolean sword) {
		int best = -1;
		double score = 0;
		for (int i = 0; i < SLOTS; i++) {
			ItemStack s = inv().getItem(i);
			if (!usable(s) || !sword && id(s).endsWith("_sword")) continue;
			double v = weaponScore(id(s));
			if (i < 9) v += 0.01;
			if (v > 0.5 && v > score) {
				score = v;
				best = i;
			}
		}
		return best;
	}

	/** 초당 피해량 (바닐라 기본값) */
	private static double weaponScore(String id) {
		boolean sword = id.endsWith("_sword");
		boolean axe = id.endsWith("_axe");
		if (id.equals("trident")) return 9 * 1.1;
		if (!sword && !axe) return id.endsWith("_pickaxe") ? 3 : 0;
		double sw;
		double ax;
		if (id.startsWith("netherite")) {
			sw = 8;
			ax = 10;
		} else if (id.startsWith("diamond")) {
			sw = 7;
			ax = 9;
		} else if (id.startsWith("iron")) {
			sw = 6;
			ax = 8.1;
		} else if (id.startsWith("stone") || id.startsWith("copper")) {
			sw = 5;
			ax = 7.2;
		} else {
			sw = 4;
			ax = 5.6;
		}
		return sword ? sw * 1.6 : ax;
	}

	/** 먹을 음식. emergency면 황금 사과부터 */
	int food(boolean emergency) {
		int best = -1;
		double score = -1;
		for (int i = 0; i < SLOTS; i++) {
			ItemStack s = inv().getItem(i);
			if (s.isEmpty()) continue;
			var f = s.get(DataComponents.FOOD);
			if (f == null || !s.has(DataComponents.CONSUMABLE)) continue;
			boolean golden = id(s).endsWith("golden_apple");
			if (golden && !emergency) continue;
			if (!golden && !goodFood(s)) continue;
			if (!f.canAlwaysEat() && !bot.player().getFoodData().needsFood()) continue;
			double v = f.nutrition() + f.saturation() + (golden ? 100 : 0) + (i < 9 ? 0.1 : 0);
			if (v > score) {
				score = v;
				best = i;
			}
		}
		return best;
	}

	/** 먹어도 탈이 없고 아깝지 않은 음식 */
	static boolean goodFood(ItemStack s) {
		if (s.isEmpty() || !s.has(DataComponents.FOOD) || !s.has(DataComponents.CONSUMABLE)) return false;
		return switch (id(s)) {
			case "rotten_flesh", "spider_eye", "poisonous_potato", "pufferfish", "chicken", "suspicious_stew", "chorus_fruit",
					"golden_apple", "enchanted_golden_apple" -> false;
			default -> true;
		};
	}

	static boolean isTorch(ItemStack s) {
		return id(s).equals("torch");
	}

	/** 버려도 되는 돌, 흙 종류 */
	static boolean isJunk(ItemStack s) {
		return switch (id(s)) {
			case "cobblestone", "cobbled_deepslate", "granite", "diorite", "andesite", "tuff", "dirt", "gravel", "calcite",
					"netherrack", "blackstone", "basalt", "soul_sand", "soul_soil", "flint" -> true;
			default -> false;
		};
	}

	/** 버릴 돌이 있는 칸. 굴 막을 때 쓸 한 묶음은 남김 */
	int junkSlot() {
		int filler = count(Inv::isFiller);
		for (int i = SLOTS - 1; i >= 0; i--) {
			ItemStack s = inv().getItem(i);
			if (s.isEmpty() || !isJunk(s)) continue;
			if (isFiller(s) && filler - s.getCount() < 32) continue;
			return i;
		}
		return -1;
	}

	/** 한 칸을 통째로 버림 */
	void drop(int slot) {
		LocalPlayer p = bot.player();
		if (clickDelay > 0 || p.containerMenu != p.inventoryMenu) return;
		bot.mc.gameMode.handleContainerInput(p.inventoryMenu.containerId, slot < 9 ? 36 + slot : slot, 1, ContainerInput.THROW, p);
		clickDelay = 3;
	}

	static boolean isTotem(ItemStack s) {
		return id(s).equals("totem_of_undying");
	}

	static boolean isShield(ItemStack s) {
		return id(s).equals("shield");
	}

	/** 굴을 막을 때 쓸 블록 */
	static boolean isFiller(ItemStack s) {
		return switch (id(s)) {
			case "cobblestone", "cobbled_deepslate", "stone", "deepslate", "dirt", "granite", "diorite", "andesite", "tuff", "netherrack" -> true;
			default -> false;
		};
	}

	/** 이동하면서 다리를 놓거나 쌓을 때 쓸 블록 */
	static boolean isBridge(ItemStack s) {
		return isFiller(s) || switch (id(s)) {
			case "blackstone", "basalt", "smooth_basalt", "end_stone", "calcite", "coarse_dirt", "rooted_dirt" -> true;
			default -> false;
		};
	}

	boolean hasShield() {
		return Config.shield && isShield(bot.player().getOffhandItem());
	}
}
