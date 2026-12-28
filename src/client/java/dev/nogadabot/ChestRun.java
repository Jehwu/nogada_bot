package dev.nogadabot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import dev.nogadabot.core.P;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** 보관 상자까지 가서 핫바를 뺀 인벤을 전부 넣음. 상자가 여러 개면 종류에 맞는 상자부터 */
final class ChestRun {
	enum Result { WORKING, DONE, FAIL }

	private enum Step { OPEN, MOVE, TAKE, CLOSE }

	private final Bot bot;
	/** 이 작업에 필요한 도구 (상자에서 챙길 것) */
	private final Predicate<ItemStack> tool;
	private final List<P> chests = new ArrayList<>();
	private Map<Shelf, List<P>> homes = Map.of();
	private P chest;
	/** 다녀온 상자와 그때까지 꽉 찬 상자 수. 그 뒤로 꽉 찬 상자가 늘었을 때만 다시 감 */
	private final Map<P, Integer> visited = new HashMap<>();
	private final Set<P> full = new HashSet<>();
	/** 상자에서 챙긴 물건. 다음 상자에 도로 넣지 않게 */
	private final Set<String> taken = new HashSet<>();
	/** 계속 일하는 데 필요한 도구, 음식, 횃불을 상자에서 챙길지 */
	private final boolean restock;
	private final Opener opener;
	private Step step = Step.OPEN;
	private int wait;
	private int slot;
	String problem = "";

	ChestRun(Bot bot, Predicate<ItemStack> tool, boolean restock) {
		this.bot = bot;
		this.tool = tool;
		this.restock = restock;
		this.opener = new Opener(bot);
	}

	static boolean ready(Bot bot) {
		return Config.deposit && Config.chests().stream().anyMatch(c -> c.dimension().equals(bot.dimension()));
	}

	/** 상자가 없을 때 알려줄 말 */
	static String fullMessage() {
		return Config.chests().isEmpty() ? "인벤이 꽉 찼어요. 메뉴에서 상자를 지정하면 알아서 넣어요" : "인벤이 꽉 찼어요";
	}

	void begin() {
		step = Step.OPEN;
		visited.clear();
		taken.clear();
		full.clear();
		chests.clear();
		chests.addAll(Shelves.chests(bot.dimension()));
		homes = Shelves.homes(bot.dimension());
		chest = next();
		if (chest == null && !chests.isEmpty()) chest = chests.get(0);
		if (chest != null) opener.go(chest);
	}

	void resume() {
		opener.close();
		step = Step.OPEN;
		if (chest != null) opener.go(chest);
	}

	String status() {
		return step == Step.OPEN && opener.walking() ? "상자로 가는 중" : step == Step.TAKE ? "상자에서 챙기는 중" : "상자에 넣는 중";
	}

	/** 이 물건을 이 상자에 넣어도 되는지. 맡은 상자가 따로 있으면 그게 꽉 찼을 때만 */
	private boolean belongs(ItemStack s, P at) {
		List<P> home = homes.getOrDefault(Shelf.of(s), List.of());
		return home.isEmpty() || home.contains(at) || full.containsAll(home);
	}

	/** 다음에 갈 상자. 넣을 것도 챙길 것도 없으면 null */
	private P next() {
		var inv = bot.player().getInventory();
		// 맡은 상자가 있는 물건부터
		for (int pass = 0; pass < 2; pass++) {
			for (P c : chests) {
				if (full.contains(c) || visited.getOrDefault(c, -1) == full.size()) continue;
				for (int i = Inv.HOTBAR; i < Inv.SLOTS; i++) {
					ItemStack s = inv.getItem(i);
					if (!stores(i)) continue;
					if (pass == 0 ? homes.getOrDefault(Shelf.of(s), List.of()).contains(c) : belongs(s, c)) return c;
				}
			}
		}
		if (!Config.restock || !restock) return null;
		// 도구나 음식이 없으면 그게 있을 만한 상자부터 하나씩 열어 봄
		boolean noTool = tool != null && bot.inv.count(i -> tool.test(i) && Inv.usable(i)) == 0;
		boolean noFood = bot.inv.count(Inv::goodFood) == 0;
		for (P c : chests) if (noTool && !visited.containsKey(c) && homes.getOrDefault(Shelf.TOOLS, List.of()).contains(c)) return c;
		for (P c : chests) if (noFood && !visited.containsKey(c) && homes.getOrDefault(Shelf.FOOD, List.of()).contains(c)) return c;
		for (P c : chests) if (noTool && !visited.containsKey(c)) return c;
		return null;
	}

	/** 핫바(0~8)는 그대로 두고 인벤에 있는 건 전부 넣음. 방금 상자에서 챙긴 것만 빼고 */
	private boolean stores(int slot) {
		if (slot < Inv.HOTBAR || slot >= Inv.SLOTS) return false;
		ItemStack s = bot.player().getInventory().getItem(slot);
		return !s.isEmpty() && !taken.contains(Inv.id(s));
	}

	/** 핫바 말고 인벤에 남은 칸 수 */
	static int left(Bot bot) {
		int n = 0;
		for (int i = Inv.HOTBAR; i < Inv.SLOTS; i++) if (!bot.player().getInventory().getItem(i).isEmpty()) n++;
		return n;
	}

	Result tick() {
		if (chest == null) {
			problem = "보관 상자가 없어요";
			return Result.FAIL;
		}
		LocalPlayer p = bot.player();
		if (wait > 0) wait--;
		switch (step) {
			case OPEN -> {
				switch (opener.tick()) {
					case DONE -> {
						step = Step.MOVE;
						slot = 0;
					}
					case FAIL -> {
						// 없어졌거나 못 가는 상자는 건너뛰고 다음 상자로
						problem = opener.problem;
						opener.close();
						full.add(chest);
						visited.put(chest, full.size());
						P other = next();
						if (other == null) return Result.FAIL;
						bot.say(problem + ". 다른 상자로 갈게요");
						chest = other;
						opener.go(chest);
					}
					default -> { }
				}
			}
			case MOVE -> {
				AbstractContainerMenu menu = p.containerMenu;
				if (menu == p.inventoryMenu) {
					// 화면이 닫혔으면 다시 엶
					step = Step.OPEN;
					opener.go(chest);
					return Result.WORKING;
				}
				if (wait > 0) return Result.WORKING;
				while (slot < menu.slots.size()) {
					Slot s = menu.slots.get(slot);
					if (s.container == p.getInventory() && s.hasItem() && stores(s.getContainerSlot()) && belongs(s.getItem(), chest)) {
						bot.mc.gameMode.handleContainerInput(menu.containerId, slot, 0, ContainerInput.QUICK_MOVE, p);
						slot++;
						wait = 3;
						// 일부만 들어갔어도 자리가 없는 것이니 남은 건 다른 상자로
						if (s.hasItem()) full.add(chest);
						return Result.WORKING;
					}
					slot++;
				}
				visited.put(chest, full.size());
				step = Step.TAKE;
				slot = 0;
			}
			case TAKE -> {
				AbstractContainerMenu menu = p.containerMenu;
				if (menu == p.inventoryMenu || !Config.restock || !restock) {
					step = Step.CLOSE;
					wait = 5;
					return Result.WORKING;
				}
				if (wait > 0) return Result.WORKING;
				for (; slot < menu.slots.size(); slot++) {
					Slot s = menu.slots.get(slot);
					if (s.container == p.getInventory() || !s.hasItem() || !needs(s.getItem()) || bot.inv.freeSlots() <= 1) continue;
					taken.add(Inv.id(s.getItem()));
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
				opener.close();
				P more = next();
				if (more != null) {
					chest = more;
					step = Step.OPEN;
					opener.go(chest);
					return Result.WORKING;
				}
				// 다 찼어도 자리가 좀 생겼으면 계속
				if (full.containsAll(chests) && bot.inv.freeSlots() <= 4) {
					problem = "상자가 전부 꽉 찼어요";
					return Result.FAIL;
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
}
