package dev.nogadabot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import dev.nogadabot.core.Goal;
import dev.nogadabot.core.P;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** 굽기: 근처 화로들에 원석과 연료를 나눠 넣고, 다 구워지면 꺼냄 */
final class SmeltTask implements Task {
	private enum Step { PICK, GO, OPEN, WORK, CLOSE, WAIT }

	private static final int RADIUS = 12;
	private static final int INPUT = 0;
	private static final int FUEL = 1;
	private static final int RESULT = 2;

	private final Bot bot;
	private final List<P> furnaces;
	/** 화로마다 다음에 열어 볼 시각 */
	private final Map<P, Integer> readyAt = new HashMap<>();
	private final Walker walker;
	private final int total;
	private Step step = Step.PICK;
	private P now;
	private int clock;
	private int wait;
	private int tries;
	private int got;
	private int clicks;
	private boolean noFuel;
	/** 정해 두면 이것만 limit개까지 구움 */
	private String only;
	private int limit = Integer.MAX_VALUE;
	private int fed;

	private SmeltTask(Bot bot, List<P> furnaces, int total) {
		this.bot = bot;
		this.furnaces = furnaces;
		this.total = total;
		this.walker = new Walker(bot);
		for (P f : furnaces) readyAt.put(f, 0);
	}

	private static boolean raw(ItemStack s, String furnace) {
		boolean ore = switch (Inv.id(s)) {
			case "raw_iron", "raw_gold", "raw_copper", "ancient_debris" -> true;
			default -> false;
		};
		boolean food = switch (Inv.id(s)) {
			case "beef", "porkchop", "chicken", "mutton", "rabbit", "cod", "salmon", "potato", "kelp" -> true;
			default -> false;
		};
		return switch (furnace) {
			case "blast_furnace" -> ore;
			case "smoker" -> food;
			default -> ore || food;
		};
	}

	private boolean mine(ItemStack s, String furnace) {
		return only == null ? raw(s, furnace) : Recipes.is(s, only) && (furnace.equals("furnace") || raw(s, furnace));
	}

	/** 화로 하나에 정해진 것만 굽기 */
	static SmeltTask one(Bot bot, P furnace, String what, int n) {
		SmeltTask t = new SmeltTask(bot, List.of(furnace), n);
		t.only = what;
		t.limit = n;
		return t;
	}

	private static boolean fuel(ItemStack s) {
		return switch (Inv.id(s)) {
			case "coal", "charcoal" -> true;
			default -> false;
		};
	}

	static SmeltTask create(Bot bot) {
		int n = bot.inv.count(s -> raw(s, "furnace"));
		if (n == 0) {
			bot.say("구울 원석이나 날고기가 없어요");
			return null;
		}
		P me = bot.here();
		List<P> found = new ArrayList<>();
		for (int x = -RADIUS; x <= RADIUS; x++) {
			for (int y = -4; y <= 4; y++) {
				for (int z = -RADIUS; z <= RADIUS; z++) {
					P p = me.add(x, y, z);
					String name = McGrid.name(bot.grid.state(p));
					if (!name.equals("furnace") && !name.equals("blast_furnace") && !name.equals("smoker")) continue;
					if (bot.inv.count(s -> raw(s, name)) > 0) found.add(p);
				}
			}
		}
		if (found.isEmpty()) {
			bot.say("12칸 안에 화로가 없어요");
			return null;
		}
		found.sort(Comparator.comparingDouble(p -> p.dist(me)));
		return new SmeltTask(bot, found.subList(0, Math.min(8, found.size())), n);
	}

	@Override
	public int done() {
		return got;
	}

	@Override
	public int total() {
		return total;
	}

	@Override
	public String title() {
		return "굽기";
	}

	@Override
	public String status() {
		return switch (step) {
			case WAIT -> "다 구워지길 기다리는 중";
			case GO, PICK -> "화로로 가는 중";
			default -> "화로 " + (furnaces.indexOf(now) + 1) + "/" + furnaces.size() + " 넣고 꺼내는 중";
		};
	}

	@Override
	public ItemStack icon() {
		return Job.item("furnace");
	}

	@Override
	public void resume() {
		close();
		walker.stop();
		step = Step.PICK;
	}

	@Override
	public void leave(String reason) {
		close();
		GoTask.homeOrStop(bot, reason);
	}

	@Override
	public void closed() {
		if (bot.player() != null) close();
	}

	private void close() {
		LocalPlayer p = bot.player();
		if (p.containerMenu != p.inventoryMenu) p.closeContainer();
	}

	@Override
	public void tick() {
		clock++;
		if (wait > 0) {
			wait--;
			return;
		}
		LocalPlayer p = bot.player();
		switch (step) {
			case PICK, WAIT -> {
				now = null;
				for (P f : furnaces) if (readyAt.get(f) >= 0 && readyAt.get(f) <= clock) {
					now = f;
					break;
				}
				if (now == null) {
					if (readyAt.values().stream().allMatch(t -> t < 0)) {
						String left = bot.inv.count(s -> mine(s, "furnace")) > 0 && noFuel ? ". 연료(석탄, 숯)가 모자라서 남은 게 있어요" : "";
						bot.complete("굽기 끝! " + got + "개" + left);
						return;
					}
					step = Step.WAIT;
					wait = 10;
					return;
				}
				P f = now;
				walker.go(Goal.reach(bot.grid, f, 3.4), bot.grid, false, 3, 4000, null);
				step = Step.GO;
				tries = 0;
			}
			case GO -> {
				switch (walker.tick()) {
					case DONE -> step = Step.OPEN;
					case FAIL -> {
						readyAt.put(now, -1);
						step = Step.PICK;
					}
					default -> { }
				}
			}
			case OPEN -> {
				if (p.containerMenu != p.inventoryMenu) {
					step = Step.WORK;
					clicks = 0;
					wait = 4;
				} else if (++tries > 80) {
					readyAt.put(now, -1);
					step = Step.PICK;
				} else if (bot.hands.clickVisible(now)) {
					wait = 12;
				}
			}
			case WORK -> work(p.containerMenu);
			case CLOSE -> {
				close();
				step = Step.PICK;
				wait = 5;
			}
		}
	}

	private void click(AbstractContainerMenu m, int slot, int button, ContainerInput kind) {
		bot.mc.gameMode.handleContainerInput(m.containerId, slot, button, kind, bot.player());
		wait = 2;
		clicks++;
	}

	private void work(AbstractContainerMenu m) {
		LocalPlayer p = bot.player();
		if (m == p.inventoryMenu || m.slots.size() < 39 || clicks > 260) {
			step = Step.CLOSE;
			return;
		}
		String name = McGrid.name(bot.grid.state(now));
		ItemStack input = m.getSlot(INPUT).getItem();
		ItemStack fuel = m.getSlot(FUEL).getItem();
		ItemStack result = m.getSlot(RESULT).getItem();
		ItemStack held = m.getCarried();

		// 1. 다 된 것 꺼내기
		if (held.isEmpty() && !result.isEmpty()) {
			int before = result.getCount();
			click(m, RESULT, 0, ContainerInput.QUICK_MOVE);
			got += before - m.getSlot(RESULT).getItem().getCount();
			return;
		}

		// 2. 이 화로 몫만큼 넣기
		int mine = Math.min(limit - fed, bot.inv.count(s -> mine(s, name)) + (held.isEmpty() || !mine(held, name) ? 0 : held.getCount()));
		if (share == 0) share = Math.min(64, (int) Math.ceil(mine / (double) Math.max(1, waiting())));
		if (mine(held, name)) {
			if (input.getCount() < share && (input.isEmpty() || input.getItem() == held.getItem())) {
				if (held.getCount() <= share - input.getCount()) click(m, INPUT, 0, ContainerInput.PICKUP);
				else click(m, INPUT, 1, ContainerInput.PICKUP);
			} else {
				putBack(m);
			}
			return;
		}
		if (held.isEmpty() && input.getCount() < share && share > 0) {
			int s = find(m, i -> mine(i, name) && (m.getSlot(INPUT).getItem().isEmpty() || i.getItem() == m.getSlot(INPUT).getItem().getItem()));
			if (s >= 0) {
				click(m, s, 0, ContainerInput.PICKUP);
				return;
			}
		}

		// 3. 연료: 하나에 8개씩 구워짐
		int need = (int) Math.ceil(input.getCount() / 8.0);
		if (fuel(held)) {
			if (fuel.getCount() < need && (fuel.isEmpty() || fuel.getItem() == held.getItem())) {
				if (held.getCount() <= need - fuel.getCount()) click(m, FUEL, 0, ContainerInput.PICKUP);
				else click(m, FUEL, 1, ContainerInput.PICKUP);
			} else {
				putBack(m);
			}
			return;
		}
		if (!held.isEmpty()) {
			putBack(m);
			return;
		}
		boolean burning = fuel.getCount() > 0;
		if (fuel.getCount() < need) {
			int s = find(m, i -> fuel(i) && (m.getSlot(FUEL).getItem().isEmpty() || i.getItem() == m.getSlot(FUEL).getItem().getItem()));
			if (s >= 0) {
				click(m, s, 0, ContainerInput.PICKUP);
				return;
			}
			if (!burning) noFuel = true;
		}

		// 4. 언제 다시 올지
		int each = name.equals("furnace") ? 200 : 100;
		if (input.isEmpty()) {
			readyAt.put(now, bot.inv.count(s -> mine(s, name)) > 0 && fed < limit && !noFuel ? clock + 20 : -1);
		} else if (!burning && fuel.isEmpty() && idle++ > 1) {
			// 연료가 없으면 넣은 것을 도로 꺼냄
			click(m, INPUT, 0, ContainerInput.QUICK_MOVE);
			readyAt.put(now, -1);
		} else {
			if (input.getCount() > 0) fed += input.getCount();
			readyAt.put(now, clock + input.getCount() * each + 30);
		}
		share = 0;
		step = Step.CLOSE;
	}

	private int share;
	private int idle;

	/** 아직 안 채운 화로 수 */
	private int waiting() {
		return (int) readyAt.values().stream().filter(t -> t >= 0 && t <= clock).count();
	}

	private int find(AbstractContainerMenu m, java.util.function.Predicate<ItemStack> what) {
		for (int i = 3; i < m.slots.size(); i++) {
			Slot s = m.slots.get(i);
			if (s.container == bot.player().getInventory() && s.hasItem() && what.test(s.getItem())) return i;
		}
		return -1;
	}

	/** 들고 있는 것을 인벤에 내려놓음 */
	private void putBack(AbstractContainerMenu m) {
		ItemStack held = m.getCarried();
		int empty = -1;
		for (int i = 3; i < m.slots.size(); i++) {
			Slot s = m.slots.get(i);
			if (s.container != bot.player().getInventory()) continue;
			if (s.hasItem() && s.getItem().getItem() == held.getItem() && s.getItem().getCount() + held.getCount() <= 64) {
				click(m, i, 0, ContainerInput.PICKUP);
				return;
			}
			if (!s.hasItem() && empty < 0) empty = i;
		}
		if (empty >= 0) click(m, empty, 0, ContainerInput.PICKUP);
	}
}
