package dev.nogadabot;

import java.util.HashMap;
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

	private enum Step { GO, OPEN, MOVE, CLOSE }

	private final Bot bot;
	private final Predicate<ItemStack> target;
	private final Map<String, Integer> keep = new HashMap<>();
	private final Walker walker;
	private Step step = Step.GO;
	private boolean started;
	private int wait;
	private int tries;
	private int slot;
	private boolean full;
	String problem = "";

	ChestRun(Bot bot, Predicate<ItemStack> target) {
		this.bot = bot;
		this.target = target;
		this.walker = new Walker(bot);
		var inv = bot.player().getInventory();
		for (int i = 0; i < 36; i++) {
			ItemStack s = inv.getItem(i);
			if (!s.isEmpty()) keep.merge(Inv.id(s), s.getCount(), Integer::sum);
		}
	}

	static boolean ready(Bot bot) {
		Config.Place c = Config.place("chest");
		return Config.deposit && c != null && c.dimension().equals(bot.dimension());
	}

	void begin() {
		step = Step.GO;
		started = false;
		tries = 0;
		full = false;
	}

	void resume() {
		if (step != Step.GO) closeScreen();
		begin();
	}

	String status() {
		return step == Step.GO ? "상자로 가는 중" : "상자에 넣는 중";
	}

	private boolean stores(ItemStack s) {
		if (s.isEmpty() || s.isDamageableItem() || s.has(DataComponents.FOOD) || Inv.isTotem(s)) return false;
		if (target.test(s)) return true;
		int total = bot.inv.count(o -> o.getItem() == s.getItem());
		int stay = keep.getOrDefault(Inv.id(s), 0);
		if (Inv.isFiller(s)) stay = Math.max(stay, 32);
		return total - s.getCount() >= stay;
	}

	Result tick() {
		Config.Place place = Config.place("chest");
		if (place == null) {
			problem = "보관 상자가 없어요";
			return Result.FAIL;
		}
		P chest = place.pos();
		LocalPlayer p = bot.player();
		if (wait > 0) wait--;
		switch (step) {
			case GO -> {
				if (!started) {
					started = true;
					walker.go(Goal.reach(bot.grid, chest, 3.6), bot.grid, false, 3, 60000, null);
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
					if (++tries > 80) {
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
				step = Step.CLOSE;
				wait = 5;
			}
			case CLOSE -> {
				if (wait > 0) return Result.WORKING;
				closeScreen();
				if (full && bot.inv.freeSlots() <= 2) {
					problem = "상자가 꽉 찼어요";
					return Result.FAIL;
				}
				return Result.DONE;
			}
		}
		return Result.WORKING;
	}

	static boolean isStorage(String name) {
		return name.endsWith("chest") && !name.equals("ender_chest") || name.equals("barrel") || name.endsWith("shulker_box");
	}

	private void closeScreen() {
		LocalPlayer p = bot.player();
		if (p.containerMenu != p.inventoryMenu) p.closeContainer();
	}
}
