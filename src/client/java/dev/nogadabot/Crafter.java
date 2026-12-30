package dev.nogadabot;

import java.util.ArrayList;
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

/** 조합: 2x2로 되는 건 인벤에서, 아니면 조합대를 열어서 */
final class Crafter {
	enum Result { WORKING, DONE, FAIL }

	private final Bot bot;
	private final Recipes.Recipe recipe;
	/** 조합대 자리. 인벤에서 하면 null */
	private final P table;
	private final Walker walker;
	private int left;
	private boolean started;
	private boolean there;
	private int wait;
	private int tries;
	private int idle;
	private boolean filled;
	/** 이번에 칸마다 넣을 개수 */
	private int each;
	private Map<String, String> chosen = new HashMap<>();
	private boolean closing;
	private boolean settled;
	String problem = "";

	Crafter(Bot bot, Recipes.Recipe recipe, int times, P table) {
		this.bot = bot;
		this.recipe = recipe;
		this.left = times;
		this.table = table;
		this.walker = new Walker(bot);
	}

	void resume() {
		LocalPlayer p = bot.player();
		if (p.containerMenu != p.inventoryMenu) p.closeContainer();
		walker.stop();
		started = there = filled = false;
	}

	private Result fail(String why) {
		problem = why;
		LocalPlayer p = bot.player();
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < Math.min(10, p.containerMenu.slots.size()); i++) b.append(p.containerMenu.getSlot(i).getItem()).append(' ');
		Bot.LOG.info("조합 {} 실패 ({}): 칸 {} 손 {} 고른 것 {} 칸마다 {} 남은 {}", recipe.result(), why, b, p.containerMenu.getCarried(), chosen, each, left);
		if (p.containerMenu != p.inventoryMenu) p.closeContainer();
		return Result.FAIL;
	}

	Result tick() {
		LocalPlayer p = bot.player();
		if (wait > 0) {
			wait--;
			return Result.WORKING;
		}
		if (table != null && p.containerMenu == p.inventoryMenu) {
			if (closing) return Result.DONE;
			return open();
		}
		AbstractContainerMenu m = p.containerMenu;
		int w = table == null ? 2 : 3;
		if (closing) {
			// 남은 재료를 도로 인벤에
			if (!m.getCarried().isEmpty()) {
				if (!putBack(m)) return fail("인벤에 빈칸이 없어요");
				settled = false;
				return Result.WORKING;
			}
			for (int i = 1; i <= w * w; i++) {
				if (m.getSlot(i).hasItem()) {
					click(m, i, 0, ContainerInput.QUICK_MOVE);
					settled = false;
					return ++idle > 60 ? fail("인벤에 빈칸이 없어요") : Result.WORKING;
				}
			}
			if (!settled) {
				// 렉이 있으면 서버가 보낸 게 다 올 때까지 기다렸다가 다시 셈
				settled = true;
				wait = 2 + 2 * bot.delay();
				return Result.WORKING;
			}
			if (table == null) return Result.DONE;
			p.closeContainer();
			wait = 4 + bot.delay();
			return Result.WORKING;
		}
		if (left <= 0) {
			closing = true;
			idle = 0;
			return Result.WORKING;
		}
		return filled ? take(m, w) : fill(m, w);
	}

	private Result open() {
		if (!there) {
			if (!started) {
				started = true;
				walker.canBuild = true;
				walker.go(Goal.reach(bot.grid, table, 3.6), bot.grid, false, 3, 20000, null);
			}
			switch (walker.tick()) {
				case DONE -> there = true;
				case FAIL -> {
					return fail("조합대까지 길을 못 찾았어요");
				}
				default -> { }
			}
			return Result.WORKING;
		}
		if (++tries > 120) return fail("조합대를 못 열었어요");
		if (bot.hands.clickVisible(table)) wait = 12 + 2 * bot.delay();
		filled = false;
		return Result.WORKING;
	}

	private int slotOf(int i, int w) {
		return 1 + i / recipe.w() * w + i % recipe.w();
	}

	private Result fill(AbstractContainerMenu m, int w) {
		ItemStack held = m.getCarried();
		if (each == 0) {
			if (!held.isEmpty()) {
				if (!putBack(m)) return fail("인벤에 빈칸이 없어요");
				return Result.WORKING;
			}
			// 격자에 남은 게 있으면 먼저 비움
			for (int i = 1; i <= w * w; i++) {
				if (m.getSlot(i).hasItem()) {
					click(m, i, 0, ContainerInput.QUICK_MOVE);
					settled = false;
					return ++idle > 60 ? fail("인벤에 빈칸이 없어요") : Result.WORKING;
				}
			}
			idle = 0;
			int k = Math.min(left, 64);
			chosen.clear();
			for (var e : recipe.parts().entrySet()) {
				String best = null;
				int most = 0;
				for (String o : Recipes.options(e.getKey())) {
					int n = bot.inv.count(s -> Inv.id(s).equals(o));
					if (n > most) {
						most = n;
						best = o;
					}
				}
				if (best == null || most < e.getValue()) return fail(Recipes.label(e.getKey()) + " 모자람");
				chosen.put(e.getKey(), best);
				k = Math.min(k, Math.min(most / e.getValue(), Job.item(best).getMaxStackSize()));
			}
			each = k;
		}
		for (var e : chosen.entrySet()) {
			List<Integer> want = new ArrayList<>();
			for (int i = 0; i < recipe.grid().size(); i++) {
				if (!e.getKey().equals(recipe.grid().get(i))) continue;
				int s = slotOf(i, w);
				if (m.getSlot(s).getItem().getCount() < each) want.add(s);
			}
			if (want.isEmpty()) continue;
			// 적게 든 칸부터 채워야 고르게 들어감
			want.sort(java.util.Comparator.comparingInt(i -> m.getSlot(i).getItem().getCount()));
			if (++tries > 900) return fail("조합이 안 돼요");
			if (held.isEmpty()) {
				int from = find(m, e.getValue());
				if (from < 0) return fail(Recipes.label(e.getKey()) + " 모자람");
				click(m, from, 0, ContainerInput.PICKUP);
			} else if (!Inv.id(held).equals(e.getValue())) {
				if (!putBack(m)) return fail("인벤에 빈칸이 없어요");
			} else if (want.size() == 1) {
				click(m, want.get(0), 0, ContainerInput.PICKUP);
			} else if (held.getCount() < want.size()) {
				click(m, want.get(0), 1, ContainerInput.PICKUP);
			} else {
				// 끌어서 똑같이 나눠 놓기
				LocalPlayer p = bot.player();
				bot.mc.gameMode.handleContainerInput(m.containerId, -999, 0, ContainerInput.QUICK_CRAFT, p);
				for (int s : want) bot.mc.gameMode.handleContainerInput(m.containerId, s, 1, ContainerInput.QUICK_CRAFT, p);
				bot.mc.gameMode.handleContainerInput(m.containerId, -999, 2, ContainerInput.QUICK_CRAFT, p);
				wait = 2 + pause();
			}
			return Result.WORKING;
		}
		if (!held.isEmpty()) {
			if (!putBack(m)) return fail("인벤에 빈칸이 없어요");
			return Result.WORKING;
		}
		filled = true;
		wait = bot.delay();
		idle = 0;
		return Result.WORKING;
	}

	private Result take(AbstractContainerMenu m, int w) {
		ItemStack out = m.getSlot(0).getItem();
		ItemStack held = m.getCarried();
		if (out.isEmpty() || !Inv.id(out).equals(recipe.result())) {
			// 결과는 서버가 알려줄 때까지 잠깐 기다림
			if (++idle < 15 + 3 * bot.delay()) return Result.WORKING;
			boolean empty = true;
			for (int i = 0; i < recipe.grid().size(); i++) if (recipe.grid().get(i) != null && m.getSlot(slotOf(i, w)).getItem().isEmpty()) empty = false;
			if (empty) return fail(Recipes.label(recipe.result()) + " 조합이 안 돼요");
			filled = false;
			each = 0;
			idle = 0;
			return Result.WORKING;
		}
		if (!held.isEmpty() && (held.getItem() != out.getItem() || held.getCount() + out.getCount() > held.getMaxStackSize())) {
			if (!putBack(m)) return fail("인벤에 빈칸이 없어요");
			return Result.WORKING;
		}
		idle = 0;
		click(m, 0, 0, ContainerInput.PICKUP);
		// 서버의 늦은 답을 새 결과로 착각하지 않게
		wait = 1 + bot.delay();
		left--;
		if (left <= 0) closing = true;
		return Result.WORKING;
	}

	private void click(AbstractContainerMenu m, int slot, int button, ContainerInput kind) {
		bot.mc.gameMode.handleContainerInput(m.containerId, slot, button, kind, bot.player());
		wait = pause();
	}

	/** 핑이 높으면 한 번 누를 때마다 서버 답을 기다림 */
	private int pause() {
		return bot.delay() > 3 ? bot.delay() + 1 : 1;
	}

	private boolean mine(Slot s) {
		return s.container == bot.player().getInventory() && s.getContainerSlot() < Inv.SLOTS;
	}

	private int find(AbstractContainerMenu m, String id) {
		for (int i = 0; i < m.slots.size(); i++) {
			Slot s = m.slots.get(i);
			if (mine(s) && s.hasItem() && Inv.id(s.getItem()).equals(id)) return i;
		}
		return -1;
	}

	/** 들고 있는 걸 인벤에 내려놓음. 자리가 없으면 false */
	private boolean putBack(AbstractContainerMenu m) {
		ItemStack held = m.getCarried();
		int empty = -1;
		for (int i = 0; i < m.slots.size(); i++) {
			Slot s = m.slots.get(i);
			if (!mine(s)) continue;
			if (s.hasItem() && ItemStack.isSameItemSameComponents(s.getItem(), held) && s.getItem().getCount() < held.getMaxStackSize()) {
				click(m, i, 0, ContainerInput.PICKUP);
				return true;
			}
			if (!s.hasItem() && empty < 0) empty = i;
		}
		if (empty < 0) return false;
		click(m, empty, 0, ContainerInput.PICKUP);
		return true;
	}
}
