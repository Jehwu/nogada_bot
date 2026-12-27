package dev.nogadabot;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import dev.nogadabot.core.P;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** 상자 정리: 상자가 여러 개면 종류별로 나눠 담고, 상자마다 안을 순서대로 맞춤 */
final class SortTask implements Task {
	private enum Step { SCAN, CARRY, TIDY }

	/** 물건 옮기는 간격 (틱) */
	private static final int PACE = 3;

	private final Bot bot;
	private final List<P> chests;
	private final Opener opener;
	private final List<List<ItemStack>> contents = new ArrayList<>();
	private final List<Integer> sizes = new ArrayList<>();
	/** 다른 상자로 옮기려고 인벤에 들고 있는 것 */
	private final List<ItemStack> cargo = new ArrayList<>();
	private Map<Shelf, List<P>> homes = Map.of();
	private Step step = Step.SCAN;
	private int which;
	private boolean open;
	private int wait;
	private int visits;
	private int idle;
	private boolean changed;
	/** 나눠 담을 자리가 모자라서 아무 상자에나 넣는 중 */
	private boolean anywhere;
	private ItemStack[] plan;
	private int moves;
	private int tidied;

	SortTask(Bot bot, List<P> chests) {
		this.bot = bot;
		this.chests = chests;
		this.opener = new Opener(bot);
		for (int i = 0; i < chests.size(); i++) {
			contents.add(new ArrayList<>());
			sizes.add(27);
		}
		opener.go(chests.get(0));
	}

	// ───────── 화면 속 칸 ─────────

	private AbstractContainerMenu menu() {
		return bot.player().containerMenu;
	}

	private void click(int slot) {
		bot.mc.gameMode.handleContainerInput(menu().containerId, slot, 0, ContainerInput.PICKUP, bot.player());
	}

	/** 상자 쪽 칸 번호들 */
	private List<Integer> chestSlots() {
		List<Integer> out = new ArrayList<>();
		for (int i = 0; i < menu().slots.size(); i++) if (menu().slots.get(i).container != bot.player().getInventory()) out.add(i);
		return out;
	}

	private ItemStack item(int slot) {
		return menu().slots.get(slot).getItem();
	}

	/** 내 인벤의 빈칸. 핫바는 나중에. 없으면 -1 */
	private int emptyMine() {
		int hot = -1;
		for (int i = 0; i < menu().slots.size(); i++) {
			Slot s = menu().slots.get(i);
			if (s.container != bot.player().getInventory() || s.hasItem() || s.getContainerSlot() >= 36) continue;
			if (s.getContainerSlot() >= 9) return i;
			if (hot < 0) hot = i;
		}
		return hot;
	}

	private void remember() {
		List<ItemStack> now = contents.get(which);
		now.clear();
		List<Integer> slots = chestSlots();
		sizes.set(which, slots.size());
		for (int i : slots) if (!item(i).isEmpty()) now.add(item(i).copy());
	}

	// ───────── 매 틱 ─────────

	@Override
	public void tick() {
		if (!open) {
			switch (opener.tick()) {
				case DONE -> {
					open = true;
					changed = false;
					plan = null;
					moves = 0;
				}
				case FAIL -> bot.stop(opener.problem);
				default -> { }
			}
			return;
		}
		LocalPlayer p = bot.player();
		if (p.containerMenu == p.inventoryMenu) {
			open = false;
			opener.go(chests.get(which));
			return;
		}
		if (wait > 0) {
			wait--;
			return;
		}
		switch (step) {
			case SCAN -> {
				remember();
				if (which + 1 < chests.size()) {
					visit(which + 1);
				} else if (chests.size() == 1 || !Config.byShelf) {
					step = Step.TIDY;
				} else {
					homes = Shelves.assign(bot.dimension(), chests, contents, sizes);
					Shelves.saveHomes(bot.dimension(), homes);
					step = Step.CARRY;
				}
			}
			case CARRY -> carry();
			case TIDY -> {
				if (tidy()) {
					wait = PACE;
				} else {
					remember();
					if (++tidied >= chests.size()) {
						opener.close();
						bot.finish("상자 정리 끝! " + (chests.size() == 1 ? "" : "상자 " + chests.size() + "개"));
						tell();
					} else {
						visit((which + 1) % chests.size());
					}
				}
			}
		}
	}

	/** 어디에 뭐가 있는지 채팅으로 알려줌 */
	private void tell() {
		if (homes.isEmpty()) return;
		for (int i = 0; i < chests.size(); i++) {
			List<String> in = new ArrayList<>();
			for (Shelf s : Shelf.values()) if (contents.get(i).stream().anyMatch(x -> Shelf.of(x) == s)) in.add(s.label);
			bot.say("상자 " + (i + 1) + " (" + chests.get(i) + "): " + (in.isEmpty() ? "비었음" : String.join(", ", in)));
		}
	}

	private void visit(int i) {
		if (i == which && open) return;
		opener.close();
		open = false;
		which = i;
		opener.go(chests.get(i));
	}

	// ───────── 나눠 담기 ─────────

	private boolean belongs(ItemStack s, int chest) {
		return homes.getOrDefault(Shelf.of(s), List.of()).contains(chests.get(chest));
	}

	private void carry() {
		if (unload() || pick()) {
			changed = true;
			wait = PACE - 1;
			return;
		}
		remember();
		idle = changed ? 0 : idle + 1;
		visits++;
		int next = idle > chests.size() || visits > chests.size() * 12 ? -1 : target();
		if (next < 0 && !cargo.isEmpty() && !anywhere) {
			// 맡은 상자에 다 안 들어가면 빈자리 있는 상자 아무 데나
			anywhere = true;
			idle = 0;
			visits = 0;
			next = target();
		}
		if (next < 0) {
			step = Step.TIDY;
			tidied = 0;
			return;
		}
		if (next == which) {
			changed = false;
			return;
		}
		visit(next);
	}

	/** 들고 있는 것 중 이 상자 것을 하나 넣음 */
	private boolean unload() {
		for (int c = 0; c < cargo.size(); c++) {
			ItemStack want = cargo.get(c);
			if (!anywhere && !belongs(want, which) || !room(want)) continue;
			int slot = -1;
			for (int i = 0; i < menu().slots.size() && slot < 0; i++) {
				if (menu().slots.get(i).container == bot.player().getInventory() && ItemStack.matches(item(i), want)) slot = i;
			}
			if (slot < 0) {
				// 그새 먹었거나 다른 데로 옮겨짐
				cargo.remove(c--);
				continue;
			}
			bot.mc.gameMode.handleContainerInput(menu().containerId, slot, 0, ContainerInput.QUICK_MOVE, bot.player());
			ItemStack left = item(slot);
			if (left.isEmpty()) {
				cargo.remove(c);
				return true;
			}
			if (left.getCount() != want.getCount()) {
				cargo.set(c, left.copy());
				return true;
			}
		}
		return false;
	}

	/** 지금 연 상자에 조금이라도 들어가는지 */
	private boolean room(ItemStack s) {
		for (int i : chestSlots()) {
			ItemStack o = item(i);
			if (o.isEmpty() || ItemStack.isSameItemSameComponents(o, s) && o.getCount() < o.getMaxStackSize()) return true;
		}
		return false;
	}

	/** 이 상자에 있으면 안 되는 것을 하나 집음 */
	private boolean pick() {
		// 꽉 찬 상자끼리도 자리를 바꿀 수 있게, 넣을 게 있는 상자에선 마지막 빈칸까지 씀
		boolean trade = cargo.stream().anyMatch(c -> belongs(c, which));
		if (anywhere || bot.inv.freeSlots() < (trade ? 1 : 2)) return false;
		int to = emptyMine();
		if (to < 0) return false;
		for (int i : chestSlots()) {
			ItemStack s = item(i);
			if (s.isEmpty() || belongs(s, which)) continue;
			cargo.add(s.copy());
			click(i);
			click(to);
			return true;
		}
		return false;
	}

	/** 다음에 열 상자: 들고 있는 걸 넣을 수 있는 곳, 없으면 꺼낼 게 있는 곳. 없으면 -1 */
	private int target() {
		int best = -1;
		int most = 0;
		for (int i = 0; i < chests.size(); i++) {
			int n = 0;
			for (ItemStack s : cargo) if ((anywhere || belongs(s, i)) && fits(s, i)) n += 2;
			if (!anywhere && bot.inv.freeSlots() > 1) for (ItemStack s : contents.get(i)) if (!belongs(s, i)) n++;
			// 꽉 찬 상자에 넣으러 가도, 거기 있는 걸 먼저 꺼내면 자리가 남
			if (i == which) n = 0;
			if (n > most) {
				most = n;
				best = i;
			}
		}
		return best;
	}

	private boolean fits(ItemStack s, int chest) {
		if (contents.get(chest).size() < sizes.get(chest)) return true;
		for (ItemStack o : contents.get(chest)) {
			if (ItemStack.isSameItemSameComponents(o, s) && o.getCount() < o.getMaxStackSize() || !belongs(o, chest)) return true;
		}
		return false;
	}

	// ───────── 상자 하나 안에서 ─────────

	/** 한 번 옮김. 더 할 게 없으면 false */
	private boolean tidy() {
		List<Integer> slots = chestSlots();
		if (++moves > slots.size() * 6) return false;
		// 덜 찬 묶음 합치기
		if (plan == null) {
			for (int a = 0; a < slots.size(); a++) {
				ItemStack x = item(slots.get(a));
				if (x.isEmpty() || x.getCount() >= x.getMaxStackSize()) continue;
				for (int b = a + 1; b < slots.size(); b++) {
					if (!ItemStack.isSameItemSameComponents(x, item(slots.get(b))) || item(slots.get(b)).getCount() >= x.getMaxStackSize()) continue;
					click(slots.get(b));
					click(slots.get(a));
					if (!menu().getCarried().isEmpty()) click(slots.get(b));
					return true;
				}
			}
			List<ItemStack> all = new ArrayList<>();
			for (int i : slots) if (!item(i).isEmpty()) all.add(item(i).copy());
			plan = Shelf.layout(all, slots.size());
		}
		for (int i = 0; i < plan.length; i++) {
			ItemStack now = item(slots.get(i));
			if (ItemStack.matches(now, plan[i])) continue;
			// 여기 올 것을 찾아서 맞바꿈. 비워 둘 칸이면 여기 있는 걸 제자리로 보냄
			ItemStack moving = plan[i].isEmpty() ? now : plan[i];
			for (int j = i + 1; j < plan.length; j++) {
				ItemStack there = item(slots.get(j));
				boolean match = plan[i].isEmpty() ? ItemStack.matches(plan[j], moving) && !ItemStack.matches(there, moving)
						: ItemStack.matches(there, moving) && !ItemStack.matches(plan[j], moving);
				if (match) return swap(slots.get(i), slots.get(j));
			}
			// 서버와 달라졌으면 다시 짬
			plan = null;
			return true;
		}
		return false;
	}

	private boolean swap(int a, int b) {
		boolean mix = !item(a).isEmpty() && ItemStack.isSameItemSameComponents(item(a), item(b));
		int spare = mix ? emptyMine() : -1;
		if (mix && spare >= 0) {
			// 같은 물건끼리는 겹쳐져 버리니 빈칸을 거쳐서
			click(b);
			click(spare);
			click(a);
			click(b);
			click(spare);
			click(a);
			return true;
		}
		int from = item(b).isEmpty() ? a : b;
		int to = from == a ? b : a;
		click(from);
		click(to);
		if (!menu().getCarried().isEmpty()) click(from);
		return true;
	}

	// ───────── 표시 ─────────

	@Override
	public String title() {
		return "상자 정리";
	}

	@Override
	public String status() {
		String at = chests.size() == 1 ? "" : " (상자 " + (which + 1) + "/" + chests.size() + ")";
		if (!open && opener.walking()) return "상자로 가는 중" + at;
		return switch (step) {
			case SCAN -> "뭐가 있는지 보는 중" + at;
			case CARRY -> "종류별로 나누는 중" + at;
			case TIDY -> "순서대로 맞추는 중" + at;
		};
	}

	@Override
	public ItemStack icon() {
		return Job.item("chest");
	}

	@Override
	public void resume() {
		opener.close();
		open = false;
		opener.go(chests.get(which));
	}

	@Override
	public void closed() {
		if (!cargo.isEmpty()) bot.say("옮기던 물건 " + cargo.size() + "칸이 인벤에 있어요");
	}

	@Override
	public void leave(String reason) {
		GoTask.homeOrStop(bot, reason);
	}
}
