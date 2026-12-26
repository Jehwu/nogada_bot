package dev.nogadabot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import dev.nogadabot.core.Goal;
import dev.nogadabot.core.P;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** 보관 상자까지 가서 캔 것들을 넣음. 원래 갖고 있던 물건과 도구, 음식은 그대로 둠 */
final class ChestRun {
	enum Result { WORKING, DONE, FAIL }

	private enum Step { GO, OPEN, MOVE, TAKE, CLOSE }

	private final Bot bot;
	private final Predicate<ItemStack> target;
	/** 이 작업에 필요한 도구 (상자에서 챙길 것) */
	private final Predicate<ItemStack> tool;
	private final List<P> chests = new ArrayList<>();
	private int which;
	private final Map<String, Integer> keep = new HashMap<>();
	private final Walker walker;
	private Step step = Step.GO;
	private boolean started;
	private int wait;
	private int tries;
	private int slot;
	private boolean full;
	private boolean closer;
	String problem = "";

	ChestRun(Bot bot, Predicate<ItemStack> target, Predicate<ItemStack> tool) {
		this.bot = bot;
		this.target = target;
		this.tool = tool;
		this.walker = new Walker(bot);
		var inv = bot.player().getInventory();
		for (int i = 0; i < 36; i++) {
			ItemStack s = inv.getItem(i);
			if (!s.isEmpty()) keep.merge(Inv.id(s), s.getCount(), Integer::sum);
		}
	}

	static boolean ready(Bot bot) {
		return Config.deposit && Config.chests().stream().anyMatch(c -> c.dimension().equals(bot.dimension()));
	}

	/** 상자가 없을 때 알려줄 말 */
	static String fullMessage() {
		return Config.chests().isEmpty() ? "인벤이 꽉 찼어요. 메뉴에서 상자를 지정하면 알아서 넣어요" : "인벤이 꽉 찼어요";
	}

	void begin() {
		step = Step.GO;
		started = false;
		tries = 0;
		full = false;
		closer = false;
		which = 0;
		chests.clear();
		for (Config.Place c : Config.chests()) if (c.dimension().equals(bot.dimension())) chests.add(c.pos());
	}

	void resume() {
		if (step != Step.GO) closeScreen();
		step = Step.GO;
		started = false;
	}

	String status() {
		return step == Step.GO ? "상자로 가는 중" : step == Step.TAKE ? "상자에서 챙기는 중" : "상자에 넣는 중";
	}

	private boolean stores(ItemStack s) {
		if (s.isEmpty() || s.isDamageableItem() || Inv.isTotem(s)) return false;
		if (target.test(s)) return true;
		if (s.has(DataComponents.FOOD)) return false;
		int total = bot.inv.count(o -> o.getItem() == s.getItem());
		int stay = keep.getOrDefault(Inv.id(s), 0);
		if (Inv.isFiller(s)) stay = Math.max(stay, 32);
		if (Inv.isTorch(s)) stay = Math.max(stay, 64);
		return total - s.getCount() >= stay;
	}

	Result tick() {
		if (which >= chests.size()) {
			problem = chests.isEmpty() ? "보관 상자가 없어요" : "상자가 전부 꽉 찼어요";
			return Result.FAIL;
		}
		P chest = chests.get(which);
		LocalPlayer p = bot.player();
		if (wait > 0) wait--;
		switch (step) {
			case GO -> {
				if (!started) {
					started = true;
					// 못 열었으면 더 바짝 붙어서 다시
					walker.go(Goal.reach(bot.grid, chest, closer ? 2.2 : 3.6), bot.grid, false, 3, 60000, null);
				}
				switch (walker.tick()) {
					case DONE -> {
						step = Step.OPEN;
						wait = 0;
					}
					case FAIL -> {
						problem = "상자까지 길을 못 찾았어요";
						return Result.FAIL;
					}
					default -> { }
				}
			}
			case OPEN -> {
				if (p.containerMenu != p.inventoryMenu) {
					step = Step.MOVE;
					slot = 0;
					wait = 4;
				} else if (wait == 0) {
					String name = McGrid.name(bot.grid.state(chest));
					if (!isStorage(name)) {
						problem = "지정한 자리에 상자가 없어요";
						return Result.FAIL;
					}
					if (++tries == 40 && !closer) {
						closer = true;
						started = false;
						step = Step.GO;
						return Result.WORKING;
					}
					if (tries > 100) {
						problem = "상자를 못 열었어요";
						return Result.FAIL;
					}
					if (bot.hands.clickVisible(chest)) wait = 20;
				}
			}
			case MOVE -> {
				AbstractContainerMenu menu = p.containerMenu;
				if (menu == p.inventoryMenu) {
					// 화면이 닫혔으면 다시 엶
					step = Step.OPEN;
					return Result.WORKING;
				}
				if (wait > 0) return Result.WORKING;
				while (slot < menu.slots.size()) {
					Slot s = menu.slots.get(slot);
					if (s.container == p.getInventory() && s.hasItem() && stores(s.getItem())) {
						int before = s.getItem().getCount();
						bot.mc.gameMode.handleContainerInput(menu.containerId, slot, 0, ContainerInput.QUICK_MOVE, p);
						slot++;
						wait = 3;
						if (s.hasItem() && s.getItem().getCount() == before) full = true;
						return Result.WORKING;
					}
					slot++;
				}
				step = Step.TAKE;
				slot = 0;
			}
			case TAKE -> {
				AbstractContainerMenu menu = p.containerMenu;
				if (menu == p.inventoryMenu || !Config.restock) {
					step = Step.CLOSE;
					wait = 5;
					return Result.WORKING;
				}
				if (wait > 0) return Result.WORKING;
				for (; slot < menu.slots.size(); slot++) {
					Slot s = menu.slots.get(slot);
					if (s.container == p.getInventory() || !s.hasItem() || !needs(s.getItem()) || bot.inv.freeSlots() <= 1) continue;
					bot.mc.gameMode.handleContainerInput(menu.containerId, slot, 0, ContainerInput.QUICK_MOVE, p);
					slot++;
					wait = 3;
					return Result.WORKING;
				}
				step = Step.CLOSE;
				wait = 5;
			}
			case CLOSE -> {
				if (wait > 0) return Result.WORKING;
				closeScreen();
				if (full) {
					// 다음 상자로. 마지막 상자까지 찼어도 자리가 좀 생겼으면 계속
					full = false;
					if (which + 1 < chests.size() || bot.inv.freeSlots() <= 4) {
						which++;
						step = Step.GO;
						started = false;
						tries = 0;
						return Result.WORKING;
					}
				}
				return Result.DONE;
			}
		}
		return Result.WORKING;
	}

	/** 상자에서 챙길 물건인지: 여분 도구, 음식, 횃불 */
	private boolean needs(ItemStack s) {
		if (tool != null && tool.test(s) && Inv.usable(s)) return bot.inv.count(i -> tool.test(i) && Inv.usable(i)) < 2;
		if (Inv.goodFood(s)) return bot.inv.count(Inv::goodFood) < 16;
		if (Inv.isTorch(s)) return Config.torch && tool != null && bot.inv.count(Inv::isTorch) < 32;
		return false;
	}

	static boolean isStorage(String name) {
		return name.endsWith("chest") && !name.equals("ender_chest") || name.equals("barrel") || name.endsWith("shulker_box");
	}

	private void closeScreen() {
		LocalPlayer p = bot.player();
		if (p.containerMenu != p.inventoryMenu) p.closeContainer();
	}
}
