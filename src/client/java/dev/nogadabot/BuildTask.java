package dev.nogadabot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import dev.nogadabot.core.Goal;
import dev.nogadabot.core.Grid;
import dev.nogadabot.core.P;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** 설계도대로 짓기: 재료 세기 → 상자에서 꺼내기 → 모자란 것 캐고 굽고 조합하기 → 아래에서부터 놓기 → 발판 치우기 */
final class BuildTask implements Task {
	private enum Step { THINK, CHEST, CRAFT, STATION, FILL, AWAY, SITE, BUILD, MOP }

	private enum Kind { CLEAR, PLACE, CLICK }

	private record Todo(P at, BlockState want, int order, Kind kind) {}

	private static final BlockState PLUG = Plan.state("cobblestone");
	/** 한 번에 들고 다닐 재료 칸 수 */
	private static final int STACKS = 22;
	/** 다락문 열기처럼 다 놓고 나서 하는 것 */
	private static final int CLICK_LATE = 890;

	private final Bot bot;
	private final Plan plan;
	private final P min;
	private final P max;
	private final Walker walker;
	private final Placer placer;
	private final Opener opener;
	private Step step = Step.SITE;
	private int clock;
	private int wait;
	private boolean going;

	// 상자
	private final Map<P, Map<String, Integer>> stored = new HashMap<>();
	private final Set<P> badChests = new HashSet<>();
	private Map<String, Integer> fetch = new HashMap<>();
	private P chest;
	private int slot;

	// 재료
	private Supply.Step now;
	private Crafter crafter;
	private P table;
	private P furnace;
	private String station;
	private P stationAt;
	private P water;
	private final Set<P> dryWater = new HashSet<>();
	private int waterTries;
	private String doing = "";
	private final Map<String, Integer> tried = new HashMap<>();
	private final Set<String> skipped = new HashSet<>();
	private boolean checked;

	// 짓기
	private List<Todo> todo = new ArrayList<>();
	private int doneCells;
	private Todo job;
	private int jobTicks;
	private final Map<P, Integer> later = new HashMap<>();
	private final Map<P, Integer> fails = new HashMap<>();
	private final Set<P> hopeless = new HashSet<>();
	private final Set<P> scaffold = new HashSet<>();
	private final Set<P> stuckScaffold = new HashSet<>();
	private P mopping;
	private int lastProgress;
	/** 와 봤는데 아무것도 못 한 자리. 하나라도 놓으면 잊음 */
	private final Set<P> badSpots = new HashSet<>();

	private BuildTask(Bot bot, Plan plan) {
		this.bot = bot;
		this.plan = plan;
		P[] b = plan.bounds();
		this.min = b[0];
		this.max = b[1];
		this.walker = new Walker(bot);
		this.walker.onPlace = this::laid;
		// 계단이나 길이 있으면 돌아가더라도 걸어서 감
		this.walker.placeCost = 14;
		this.placer = new Placer(bot);
		this.opener = new Opener(bot);
		this.opener.onPlace(this::laid);
	}

	static BuildTask create(Bot bot) {
		Plan p = Site.plan();
		if (p == null) {
			bot.say(Site.picked() == null ? "어떤 팜을 지을지 먼저 골라 주세요" : "지을 자리를 먼저 정해 주세요");
			return null;
		}
		if (!Site.here()) {
			bot.say("자리를 정한 차원이 아니에요");
			return null;
		}
		return new BuildTask(bot, p);
	}

	// ───────── 화면 ─────────

	@Override
	public String title() {
		return plan.name + " 짓기";
	}

	@Override
	public int done() {
		return doneCells;
	}

	@Override
	public int total() {
		return plan.cells.size();
	}

	@Override
	public ItemStack icon() {
		return Site.icon();
	}

	@Override
	public String status() {
		return switch (step) {
			case THINK -> "재료 세는 중";
			case CHEST -> opener.walking() ? "상자로 가는 중" : "상자에서 재료 꺼내는 중";
			case CRAFT -> doing + " 조합하는 중";
			case STATION -> Recipes.label(station) + " 놓는 중";
			case FILL -> "양동이에 물 담는 중";
			case AWAY -> doing + " 구하러 가는 중";
			case SITE -> "지을 자리로 가는 중";
			case BUILD -> walker.active() ? walker.how() + "자리 옮기는 중" : job != null && job.kind() == Kind.CLEAR ? "치우는 중" : "짓는 중";
			case MOP -> "발판 치우는 중";
		};
	}

	String errandStatus(Task t) {
		String count = t.total() > 0 ? " " + t.done() + "/" + t.total() : "";
		return "재료 구하기: " + t.title() + count + " · " + t.status();
	}

	@Override
	public void resume() {
		opener.close();
		walker.stop();
		placer.reset();
		job = null;
		going = false;
		mopping = null;
		if (step == Step.CRAFT && crafter != null) crafter.resume();
		if (step == Step.CHEST && chest != null) opener.go(chest);
	}

	@Override
	public void closed() {
		if (bot.player() != null && bot.player().containerMenu != bot.player().inventoryMenu) bot.player().closeContainer();
	}

	@Override
	public void leave(String reason) {
		GoTask.homeOrStop(bot, reason);
	}

	private void to(Step s) {
		step = s;
		going = false;
		wait = 0;
		job = null;
		mopping = null;
		walker.stop();
		placer.reset();
	}

	// ───────── 매 틱 ─────────

	@Override
	public void tick() {
		clock++;
		bot.grid.onWalls = step == Step.BUILD || step == Step.MOP || step == Step.FILL || step == Step.SITE;
		if (wait > 0) {
			wait--;
			return;
		}
		switch (step) {
			case SITE -> site();
			case THINK -> think();
			case CHEST -> chest();
			case CRAFT -> craft();
			case STATION -> station();
			case FILL -> fill();
			case AWAY -> away();
			case BUILD -> build();
			case MOP -> {
				if (mopStart == 0) mopStart = clock;
				if (clock - mopStart > 2400) stuckScaffold.addAll(scaffold);
				if (mop(new ArrayList<>(scaffold), true)) finish();
			}
		}
	}

	private boolean loaded() {
		for (int x = min.x(); ; x = Math.min(max.x(), x + 16)) {
			for (int z = min.z(); ; z = Math.min(max.z(), z + 16)) {
				if ((bot.grid.at(x, min.y(), z) & Grid.UNLOADED) != 0) return false;
				if (z >= max.z()) break;
			}
			if (x >= max.x()) break;
		}
		return true;
	}

	/** 자리에서 얼마나 떨어져 있는지 (옆으로) */
	private double outside(int x, int z) {
		return Math.hypot(Math.max(0, Math.max(min.x() - x, x - max.x())), Math.max(0, Math.max(min.z() - z, z - max.z())));
	}

	private void site() {
		P me = bot.here();
		if (outside(me.x(), me.z()) <= 6 && loaded()) {
			to(checked ? Step.BUILD : Step.THINK);
			return;
		}
		if (!going) {
			going = true;
			walker.canBuild = true;
			walker.canTunnel = true;
			walker.go(new Goal() {
				@Override
				public boolean done(int x, int y, int z) {
					return outside(x, z) <= 4;
				}

				@Override
				public double left(int x, int y, int z) {
					return Math.max(0, outside(x, z) - 4) + 0.3 * Math.abs(y - min.y());
				}
			}, bot.grid, false, 3, 60000, bot.avoid());
		}
		switch (walker.tick()) {
			case DONE -> going = false;
			case FAIL -> bot.stop("지을 자리까지 길을 못 찾았어요" + walker.hint());
			default -> { }
		}
	}

	// ───────── 무엇이 남았는지 ─────────

	/** 나가는 구멍에서 먼 물길의 다락문부터 */
	private int late(Plan.Cell c) {
		if (plan.exit == null) return c.order() + 1;
		return besideExit(c.at()) ? CLICK_LATE + 1 : CLICK_LATE;
	}

	private void scan() {
		List<Todo> out = new ArrayList<>();
		int ok = 0;
		for (Plan.Cell c : plan.cells.values()) {
			BlockState s = bot.grid.state(c.at());
			if (c.want().isAir() || Plan.partner(c.want()) || plan.done(s, c.want()) || plan.item(c.want()) == null || skipped.contains(plan.item(c.want()))) {
				ok++;
			} else if (hopeless.contains(c.at())) {
				continue;
			} else if (plan.needsClick(s, c.want())) {
				out.add(new Todo(c.at(), c.want(), late(c), Kind.CLICK));
			} else if (!s.canBeReplaced() && !pushed(s)) {
				// 작물 자리의 발판은 심기 전에 다 치움 (심은 뒤엔 발판을 캐다가 작물이 잘림)
				out.add(new Todo(c.at(), c.want(), c.order() - (plan.optional.contains(plan.item(c.want())) ? 15 : 0), Kind.CLEAR));
			} else if (!pushed(s)) {
				out.add(new Todo(c.at(), c.want(), c.order(), Kind.PLACE));
			}
		}
		int least = out.stream().mapToInt(Todo::order).min().orElse(Integer.MAX_VALUE);
		for (P p : plan.plugs) {
			boolean open = bot.grid.state(p).canBeReplaced();
			if (least >= plan.unplugAt) {
				if (!open && !hopeless.contains(p)) out.add(new Todo(p, null, plan.unplugAt, Kind.CLEAR));
			} else if (open && !hopeless.contains(p)) {
				out.add(new Todo(p, PLUG, 231, Kind.PLACE));
			}
		}
		// 마지막에 막을 구멍에 발판이 들어가 있으면 뚫음
		if (least < Integer.MAX_VALUE) {
			for (Plan.Cell c : plan.cells.values()) {
				if (c.order() < plan.sealFrom || c.order() <= least || Plan.fluid(c.want())) continue;
				if (!bot.grid.state(c.at()).canBeReplaced() && !hopeless.contains(c.at())) out.add(new Todo(c.at(), null, 0, Kind.CLEAR));
			}
		}
		for (P p : plan.clear) {
			if (plan.plugs.contains(p)) continue;
			BlockState s = bot.grid.state(p);
			// 발판은 다 쓰고 나서 한꺼번에 치움
			if (s.canBeReplaced() || pushed(s) || scaffold.contains(p) || hopeless.contains(p) || (bot.grid.at(p) & Grid.OPEN) != 0 && !s.getFluidState().isEmpty()) continue;
			out.add(new Todo(p, null, -1000 - p.y(), Kind.CLEAR));
		}
		out.sort(Comparator.comparingInt(Todo::order));
		todo = out;
		doneCells = ok;
	}

	/** 피스톤이 움직이는 중이라 잠깐 다르게 보이는 칸 */
	private static boolean pushed(BlockState s) {
		String n = McGrid.name(s);
		return n.equals("piston_head") || n.equals("moving_piston");
	}

	private int has(String item) {
		return bot.inv.count(s -> Recipes.is(s, item));
	}

	/** 다음에 놓을 것부터, 한 번에 들 수 있는 만큼 */
	private Map<String, Integer> batch(boolean all) {
		Map<String, Integer> out = new LinkedHashMap<>();
		int buckets = 0;
		for (Todo t : todo) {
			if (t.want() == null || t.kind() == Kind.CLICK) continue;
			String i = plan.item(t.want());
			if (i.equals("water_bucket")) {
				// 양동이는 몇 개로 물을 여러 번 떠 옴
				if (buckets >= (plan.exit != null ? 4 : 6)) continue;
				buckets++;
			}
			out.merge(i, Plan.amount(t.want()), Integer::sum);
			if (!all && stacks(out) > STACKS) {
				out.merge(i, -Plan.amount(t.want()), Integer::sum);
				break;
			}
		}
		// 올라가고 건너갈 때 쓸 발판
		if (!out.isEmpty()) out.merge("cobblestone", max.y() - min.y() > 8 ? 64 : max.y() - min.y() > 3 ? 48 : 16, Integer::sum);
		return out;
	}

	private static int stacks(Map<String, Integer> m) {
		int n = 0;
		for (var e : m.entrySet()) {
			List<String> o = Recipes.options(e.getKey());
			int size = o.isEmpty() ? 64 : Job.item(o.get(0)).getMaxStackSize();
			n += (e.getValue() + size - 1) / size;
		}
		return n;
	}

	// ───────── 재료 ─────────

	private Map<String, Integer> inInventory() {
		Map<String, Integer> out = new HashMap<>();
		var inv = bot.player().getInventory();
		for (int i = 0; i < Inv.SLOTS; i++) {
			ItemStack s = inv.getItem(i);
			// 이름을 붙였거나 닳은 건 재료로 안 씀
			if (!s.isEmpty() && !s.isDamageableItem()) out.merge(Inv.id(s), s.getCount(), Integer::sum);
		}
		return out;
	}

	private P unseen() {
		for (P c : Shelves.chests(bot.dimension())) if (!stored.containsKey(c) && !badChests.contains(c)) return c;
		return null;
	}

	private boolean nether() {
		return bot.level().dimension() == Level.NETHER;
	}

	private P near(String block) {
		P me = bot.here();
		P best = null;
		for (int x = -20; x <= 20; x++) {
			for (int y = -5; y <= 5; y++) {
				for (int z = -20; z <= 20; z++) {
					P p = me.add(x, y, z);
					if (!McGrid.name(bot.grid.state(p)).equals(block)) continue;
					if (best == null || p.dist(me) < best.dist(me)) best = p;
				}
			}
		}
		return best;
	}

	private boolean there(P p, String block) {
		return p != null && McGrid.name(bot.grid.state(p)).equals(block);
	}

	private Supply supply(Map<String, Integer> have) {
		if (!there(table, "crafting_table")) table = near("crafting_table");
		if (!there(furnace, "furnace")) furnace = near("furnace");
		return new Supply(have, nether(), table != null, furnace != null);
	}

	private void think() {
		scan();
		if (todo.isEmpty()) {
			to(Step.BUILD);
			return;
		}
		Map<String, Integer> mine = inInventory();
		Map<String, Integer> needs = batch(false);
		boolean enough = true;
		for (var e : needs.entrySet()) if (has(e.getKey()) < e.getValue()) enough = false;
		if (enough && checked) {
			to(Step.SITE);
			return;
		}
		P look = unseen();
		if (look != null) {
			fetch = new HashMap<>();
			visit(look);
			return;
		}
		Map<String, Integer> have = new HashMap<>(mine);
		for (var c : stored.values()) c.forEach((k, v) -> have.merge(k, v, Integer::sum));
		if (!checked) {
			checked = true;
			// 끝까지 지을 수 있는지 먼저 확인
			Supply whole = supply(have);
			whole.solve(batch(true));
			for (String o : plan.optional) {
				if (whole.missing.remove(o) != null) {
					skipped.add(o);
					bot.say(Recipes.label(o) + "는 못 구해서 비워 둘게요");
				}
			}
			if (!whole.missing.isEmpty()) {
				bot.stop("못 구하는 재료가 있어요: " + list(whole.missing) + ". 상자나 인벤에 넣고 다시 시작해 주세요");
				return;
			}
			if (enough) {
				to(Step.SITE);
				return;
			}
			scan();
			needs = batch(false);
		}
		Supply s = supply(have);
		List<Supply.Step> steps = s.solve(needs);
		for (String o : plan.optional) {
			if (s.missing.remove(o) != null) {
				skipped.add(o);
				bot.say(Recipes.label(o) + "는 못 구해서 비워 둘게요");
				return;
			}
		}
		if (!s.missing.isEmpty()) {
			bot.stop("못 구하는 재료가 있어요: " + list(s.missing) + ". 상자나 인벤에 넣고 다시 시작해 주세요");
			return;
		}
		// 상자에 있는 것부터 챙김
		fetch = new HashMap<>();
		s.used(have).forEach((k, v) -> {
			int more = v - mine.getOrDefault(k, 0);
			if (more > 0) fetch.put(k, more);
		});
		P from = holding();
		if (from != null) {
			visit(from);
			return;
		}
		if (steps.isEmpty()) {
			to(Step.SITE);
			return;
		}
		run(steps.get(0));
	}

	static String list(Map<String, Integer> m) {
		StringBuilder b = new StringBuilder();
		m.forEach((k, v) -> b.append(b.isEmpty() ? "" : ", ").append(Recipes.label(k)).append(" ").append(v).append("개"));
		return b.toString();
	}

	private void run(Supply.Step s) {
		String key = s.kind() + ":" + s.what();
		// 같은 일을 여러 번 해도 안 채워지면 그만둠
		if (tried.merge(key, 1, Integer::sum) > (s.kind() == Supply.Kind.CRAFT ? 40 : 12)) {
			bot.stop(Recipes.label(s.what()) + " 구하기가 계속 안 돼요. 직접 구해서 넣고 다시 시작해 주세요");
			return;
		}
		now = s;
		doing = Recipes.label(s.what());
		Bot.LOG.info("재료: {} {} x{}", s.kind(), s.what(), s.job() != null ? s.job().count() : s.times());
		switch (s.kind()) {
			case CRAFT -> {
				if (!s.recipe().small() && table == null) {
					place("crafting_table");
					return;
				}
				crafter = new Crafter(bot, s.recipe(), s.times(), s.recipe().small() ? null : table);
				to(Step.CRAFT);
			}
			case SMELT -> {
				if (furnace == null) {
					place("furnace");
					return;
				}
				bot.errand(this, SmeltTask.one(bot, furnace, s.recipe().grid().get(0), s.times()));
				to(Step.THINK);
			}
			case FILL -> {
				water = null;
				waterTries = 0;
				to(Step.FILL);
			}
			case GET -> to(Step.AWAY);
		}
	}

	/** 심부름에서 돌아옴 */
	void returned(boolean ok, String message) {
		if (!ok) {
			String what = now == null ? null : now.what();
			if (what != null && plan.optional.contains(what)) {
				skipped.add(what);
				bot.say(message + ". " + Recipes.label(what) + "는 비워 둘게요");
			} else {
				bot.say(message);
				tried.merge(now == null ? "" : now.kind() + ":" + what, 4, Integer::sum);
			}
		}
		// 캐는 동안 상자에 넣고 왔을 수 있으니 다시 열어 봄
		stored.clear();
		to(Step.THINK);
	}

	/** 지을 자리 근처를 파헤치지 않게 좀 떨어져서 캠 */
	private void away() {
		P me = bot.here();
		boolean surface = now.job().kind() == Job.Kind.PLANT || now.job().kind() == Job.Kind.WOOD;
		if (!surface && outside(me.x(), me.z()) < 10) {
			if (!going) {
				going = true;
				walker.canBuild = true;
				walker.canTunnel = false;
				walker.go(new Goal() {
					@Override
					public boolean done(int x, int y, int z) {
						return outside(x, z) >= 14 && (bot.grid.at(x, y - 1, z) & (Grid.DIG | Grid.BUILT)) == Grid.DIG && (bot.grid.at(x, y, z) & Grid.WATER) == 0;
					}

					@Override
					public double left(int x, int y, int z) {
						return Math.max(0, 14 - outside(x, z));
					}
				}, bot.grid, false, 3, 20000, bot.avoid());
			}
			if (walker.tick() != Walker.State.FAIL && walker.active()) return;
		}
		Job j = now.job();
		Task t = j.kind() == Job.Kind.PLANT ? new PlantTask(bot, j.count(), now.what()) : null;
		if (t == null) {
			if (j.kind() == Job.Kind.MINE && bot.inv.toolFor(j.ore().sample()) < 0) {
				bot.stop(j.ore().label + " 캘 수 있는 곡괭이가 없어요");
				return;
			}
			t = Jobs.make(bot, j);
		}
		if (t == null) {
			bot.stop(doing + " 구하기를 시작할 수 없어요");
			return;
		}
		to(Step.THINK);
		bot.errand(this, t);
	}

	private void craft() {
		switch (crafter.tick()) {
			case DONE -> to(Step.THINK);
			case FAIL -> {
				Bot.LOG.info("조합 실패: {}", crafter.problem);
				if (crafter.problem.contains("빈칸")) {
					bot.stop("조합할 자리가 없어요. 인벤을 좀 비우고 다시 시작해 주세요");
					return;
				}
				table = null;
				tried.merge(now.kind() + ":" + now.what(), 8, Integer::sum);
				to(Step.THINK);
			}
			default -> { }
		}
	}

	// ───────── 상자 ─────────

	private void visit(P c) {
		chest = c;
		to(Step.CHEST);
		slot = 0;
		opener.go(c);
	}

	private P holding() {
		for (var e : stored.entrySet()) {
			if (badChests.contains(e.getKey())) continue;
			for (String k : fetch.keySet()) if (e.getValue().getOrDefault(k, 0) > 0) return e.getKey();
		}
		return null;
	}

	private void chest() {
		LocalPlayer p = bot.player();
		switch (opener.tick()) {
			case FAIL -> {
				bot.say(opener.problem + ". 다른 상자를 볼게요");
				badChests.add(chest);
				stored.remove(chest);
				opener.close();
				to(Step.THINK);
				return;
			}
			case DONE -> { }
			default -> {
				return;
			}
		}
		AbstractContainerMenu m = p.containerMenu;
		for (; slot < m.slots.size(); slot++) {
			Slot s = m.slots.get(slot);
			if (s.container == p.getInventory() || !s.hasItem()) continue;
			String id = Inv.id(s.getItem());
			int want = fetch.getOrDefault(id, 0);
			if (want <= 0) continue;
			if (bot.inv.freeSlots() <= 1) break;
			int before = s.getItem().getCount();
			bot.mc.gameMode.handleContainerInput(m.containerId, slot, 0, ContainerInput.QUICK_MOVE, p);
			fetch.put(id, want - before);
			slot++;
			wait = 2;
			return;
		}
		Map<String, Integer> in = new HashMap<>();
		for (Slot s : m.slots) {
			if (s.container != p.getInventory() && s.hasItem() && !s.getItem().isDamageableItem()) in.merge(Inv.id(s.getItem()), s.getItem().getCount(), Integer::sum);
		}
		stored.put(chest, in);
		opener.close();
		to(Step.THINK);
		wait = 4;
	}

	// ───────── 조합대와 화로 놓기 ─────────

	private void place(String block) {
		station = block;
		stationAt = null;
		if (has(block) == 0) {
			// 재료 계산에 조합대까지 들어 있으니 먼저 만들어짐
			tried.merge("station:" + block, 1, Integer::sum);
			if (tried.get("station:" + block) > 5) bot.stop(Recipes.label(block) + "가 없어요");
			else to(Step.THINK);
			return;
		}
		to(Step.STATION);
	}

	private boolean free(P p) {
		return (bot.grid.at(p) & Grid.REPLACE) != 0 && (bot.grid.at(p) & (Grid.WATER | Grid.LAVA)) == 0 && (bot.grid.at(p.add(0, -1, 0)) & Grid.FULL) != 0
				&& (bot.grid.at(p.add(0, 1, 0)) & Grid.OPEN) != 0 && (outside(p.x(), p.z()) >= 2 || p.y() < min.y() - 3 || p.y() > max.y() + 1);
	}

	private void station() {
		if (stationAt != null && there(stationAt, station)) {
			if (station.equals("furnace")) furnace = stationAt;
			else table = stationAt;
			to(Step.THINK);
			return;
		}
		int s = bot.inv.find(i -> Inv.id(i).equals(station));
		if (s < 0) {
			to(Step.THINK);
			return;
		}
		if (!bot.inv.hold(s)) return;
		BlockState want = Plan.state(station);
		Plan loose = new Plan("");
		ItemStack held = bot.player().getMainHandItem();
		if (stationAt == null) {
			P me = bot.here();
			for (int r = 1; r <= 3 && stationAt == null; r++) {
				for (int x = -r; x <= r && stationAt == null; x++) {
					for (int z = -r; z <= r && stationAt == null; z++) {
						for (int y = -1; y <= 1; y++) {
							P p = me.add(x, y, z);
							if (p.x() == me.x() && p.z() == me.z() || !free(p)) continue;
							for (BlockState w : facings(want)) {
								if (!placer.can(loose, p, w, held)) continue;
								stationAt = p;
								stationWant = w;
								break;
							}
							if (stationAt != null) break;
						}
					}
				}
			}
			if (stationAt == null) {
				moveForStation();
				return;
			}
		}
		going = false;
		switch (placer.tick(loose, stationAt, stationWant, held)) {
			case DONE -> {
				wait = 6 + bot.delay();
				placer.reset();
			}
			case CANT -> {
				placer.reset();
				stationAt = null;
			}
			default -> { }
		}
	}

	private BlockState stationWant;

	private static List<BlockState> facings(BlockState s) {
		List<BlockState> out = new ArrayList<>();
		for (var r : net.minecraft.world.level.block.Rotation.values()) out.add(s.rotate(r));
		return out;
	}

	/** 놓을 자리가 없으면 자리 밖의 평평한 땅으로 */
	private void moveForStation() {
		if (!going) {
			going = true;
			walker.canBuild = true;
			walker.canTunnel = true;
			P me = bot.here();
			walker.go(new Goal() {
				@Override
				public boolean done(int x, int y, int z) {
					return me.dist(new P(x, y, z)) > 2 && outside(x, z) >= 3 && outside(x, z) <= 24
							&& (free(new P(x + 1, y, z)) || free(new P(x - 1, y, z)) || free(new P(x, y, z + 1)) || free(new P(x, y, z - 1)));
				}

				@Override
				public double left(int x, int y, int z) {
					return Math.max(0, 3 - outside(x, z));
				}
			}, bot.grid, false, 3, 20000, null);
		}
		switch (walker.tick()) {
			case DONE -> going = false;
			case FAIL -> bot.stop(Recipes.label(station) + " 놓을 자리가 없어요");
			default -> { }
		}
	}

	// ───────── 물 뜨기 ─────────

	private boolean source(P p) {
		var f = bot.grid.state(p).getFluidState();
		return f.isSource() && f.is(FluidTags.WATER) && bot.grid.state(p).canBeReplaced();
	}

	private P findWater() {
		P me = bot.here();
		P best = null;
		double bestD = 1e9;
		for (int x = me.x() - 80; x <= me.x() + 80; x++) {
			for (int z = me.z() - 80; z <= me.z() + 80; z++) {
				double flat = Math.hypot(x - me.x(), z - me.z());
				if (flat >= bestD || outside(x, z) < 1 || (bot.grid.at(x, me.y(), z) & Grid.UNLOADED) != 0) continue;
				for (int y = me.y() + 6; y >= me.y() - 26; y--) {
					P p = new P(x, y, z);
					if ((bot.grid.at(p) & Grid.WATER) == 0 || !source(p) || dryWater.contains(p)) continue;
					if ((bot.grid.at(p.add(0, 1, 0)) & Grid.WATER) != 0 || (bot.grid.at(p.add(0, 1, 0)) & Grid.OPEN) == 0) continue;
					// 퍼도 다시 차는 물 (옆에 물이 두 칸 이상)
					int beside = 0;
					for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (source(p.add(d[0], 0, d[1]))) beside++;
					double d = flat + (beside >= 2 ? 0 : 40) + Math.abs(y - me.y());
					if (d < bestD) {
						bestD = d;
						best = p;
					}
					break;
				}
			}
		}
		return best;
	}

	private void fill() {
		int empty = bot.inv.find(s -> Inv.id(s).equals("bucket"));
		if (empty < 0 || has("water_bucket") >= now.times()) {
			to(Step.THINK);
			return;
		}
		if (water == null || !source(water)) {
			going = false;
			walker.stop();
			water = findWater();
			if (water == null) {
				bot.stop("근처에 물이 없어요. 물 양동이를 상자나 인벤에 넣고 다시 시작해 주세요");
				return;
			}
		}
		P w = water;
		Vec3 top = new Vec3(w.x() + 0.5, w.y() + 0.8, w.z() + 0.5);
		if (!walker.active()) {
			Vec3 eye = bot.player().getEyePosition();
			if (eye.distanceTo(top) < bot.hands.reach() && ++waterTries < 60) {
				if (!bot.inv.hold(empty) || !bot.look.at(top)) return;
				BlockHitResult h = bot.level().clip(new ClipContext(eye, eye.add(bot.player().getViewVector(1).scale(bot.hands.reach())), ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, bot.player()));
				if (h.getType() != HitResult.Type.MISS && source(new P(h.getBlockPos().getX(), h.getBlockPos().getY(), h.getBlockPos().getZ()))) {
					bot.hands.useOnce();
					waterTries = 0;
					wait = 6 + 2 * bot.delay();
					return;
				}
			}
			if (going) {
				going = false;
				dryWater.add(w);
				water = null;
				waterTries = 0;
				return;
			}
			going = true;
			walker.canBuild = true;
			walker.canTunnel = true;
			walker.go(new Goal() {
				@Override
				public boolean done(int x, int y, int z) {
					double dx = x + 0.5 - top.x;
					double dy = y + 1.62 - top.y;
					double dz = z + 0.5 - top.z;
					return dx * dx + dy * dy + dz * dz < 12 && dy > 0.8 && (bot.grid.at(x, y, z) & Grid.WATER) == 0
							&& dev.nogadabot.core.Sight.clear(bot.grid, x + 0.5, y + 1.62, z + 0.5, top.x, top.y, top.z);
				}

				@Override
				public double left(int x, int y, int z) {
					return Math.max(0, Goal.octile(x - w.x(), z - w.z()) + 0.6 * Math.abs(y - w.y()) - 3.5);
				}
			}, bot.grid, false, 3, 60000, bot.avoid());
		}
		if (walker.tick() == Walker.State.FAIL) {
			going = false;
			Bot.LOG.info("물까지 길 없음: {} 에서 {}", bot.here(), w);
			dryWater.add(w);
			water = null;
			if (dryWater.size() > 6) bot.stop("물가까지 길을 못 찾았어요. 물 양동이를 넣고 다시 시작해 주세요");
		}
	}

	// ───────── 짓기 ─────────

	/** 길을 가면서 놓은 블록 */
	private void laid(P p) {
		Plan.Cell c = plan.cells.get(p);
		if (c != null && plan.placed(bot.grid.state(p), c.want())) return;
		scaffold.add(p);
		if (step == Step.MOP) laidLast.add(p);
	}

	private void progress() {
		lastProgress = clock;
		later.clear();
		badSpots.clear();
		noWay = 0;
	}

	private void build() {
		if (bot.player().containerMenu != bot.player().inventoryMenu) {
			// 작업대나 상자를 잘못 눌러 열렸으면 닫고 계속
			bot.player().closeContainer();
			wait = 4;
			return;
		}
		if (breaking != null) {
			breakOut();
			return;
		}
		if (job != null) {
			work();
			return;
		}
		if (walker.active() && mopping == null) {
			switch (walker.tick()) {
				case DONE -> { }
				case FAIL -> {
					going = false;
					noWay++;
					Bot.LOG.info("길 없음: {} 에서 {}", bot.here(), heading.isEmpty() ? null : heading.get(0));
					giveUpGroup();
				}
				default -> {
					return;
				}
			}
		}
		scan();
		scaffold.removeIf(p -> bot.grid.state(p).canBeReplaced() || plan.cells.containsKey(p) && plan.placed(bot.grid.state(p), plan.cells.get(p).want()));
		List<Todo> open = new ArrayList<>();
		// 물이나 용암을 다 붓기 전에는 그 뒤 순서를 시작하지 않음 (덮어 버리면 못 부음)
		int pour = Integer.MAX_VALUE;
		for (Todo t : todo) if (t.kind() == Kind.PLACE && Plan.fluid(t.want())) pour = Math.min(pour, t.order());
		int first = todo.isEmpty() ? 0 : todo.get(0).order();
		for (Todo t : todo) if (t.order() <= pour && (t.order() < plan.sealFrom || first >= plan.sealFrom || first < 0) && later.getOrDefault(t.at(), 0) <= clock) open.add(t);
		if (open.isEmpty()) {
			if (todo.isEmpty()) {
				to(Step.MOP);
			} else if (clock - lastProgress > 300 * (escapes + 1) && escapes < 4 && noWay >= 2) {
				noWay = 0;
				escapes++;
				breaking = wall();
			} else if (clock - lastProgress > 1800) {
				Bot.LOG.info("못 놓은 칸 {}: {}", todo.size(), todo.subList(0, Math.min(6, todo.size())));
				for (Todo t : todo) hopeless.add(t.at());
			}
			return;
		}
		int low = open.get(0).order();
		Integer mop = plan.mops.floor(low);
		if (mop != null) {
			// 물길처럼 비어야 하는 칸의 발판을 먼저 치움
			List<P> dirty = new ArrayList<>();
			for (P p : scaffold) if (!stuckScaffold.contains(p) && (plan.wet.contains(p) || low >= Math.min(plan.sealFrom, plan.roofFrom) && plan.inside.contains(p))) dirty.add(p);
			if (!dirty.isEmpty() && !mop(dirty, false)) return;
		}
		if (mopping != null) {
			mopping = null;
			walker.stop();
			going = false;
		}
		List<Todo> group = new ArrayList<>();
		boolean lacking = false;
		for (Todo t : open) {
			if (t.order() > low + 9 || low < plan.roofFrom && t.order() >= plan.roofFrom || t.kind() == Kind.CLICK != (open.get(0).kind() == Kind.CLICK)) break;
			if (mop == null && plan.mops.floor(t.order()) != null) break;
			if (t.kind() == Kind.PLACE && has(plan.item(t.want())) == 0) {
				lacking = true;
				continue;
			}
			group.add(t);
		}
		if (group.isEmpty()) {
			if (lacking) to(Step.THINK);
			return;
		}
		Vec3 eye = bot.player().getEyePosition();
		boolean late = plan.exit != null && (low == CLICK_LATE || low == CLICK_LATE + 1);
		if (late) group.removeIf(t -> t.order() != low);
		if (late) group.sort(Comparator.comparingDouble(t -> -t.at().dist(plan.exit)));
		else group.sort(Comparator.comparingDouble((Todo t) -> t.order() * 0.35 + eye.distanceTo(center(t.at()))));
		if (late) group = group.subList(0, Math.min(4, group.size()));
		P me = bot.here();
		if (bot.player().onGround() && allowed(me.x(), me.y(), me.z(), low, group)) {
			int looked = 0;
			for (Todo t : group) {
				if (++looked > 40) break;
				if (ready(t)) {
					job = t;
					jobTicks = 0;
					placer.reset();
					going = false;
					work();
					return;
				}
			}
		}
		if (going) {
			// 와 봤는데 안 되는 것들
			going = false;
			badSpots.add(me);
			Bot.LOG.info("여기선 안 됨: {} 에서 {}", me, group.get(0));
			if (badSpots.size() % 6 == 0) {
				giveUpGroup();
				return;
			}
		}
		walkTo(group, low);
	}

	/** 벽에 갇혔을 때 나갈 구멍으로 부술 칸들. 나중에 다시 놓음 */
	private List<P> breaking;
	private int escapes;
	/** 하나도 못 놓은 채 길 찾기에 실패한 횟수 */
	private int noWay;

	private List<P> wall() {
		P me = bot.here();
		List<P> best = null;
		for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
			List<P> cut = new ArrayList<>();
			boolean ok = true;
			for (int i = 1; i <= 2 && ok; i++) {
				for (int y = 1; y >= 0; y--) {
					P p = me.add(d[0] * i, y, d[1] * i);
					if ((bot.grid.at(p) & Grid.OPEN) != 0) continue;
					if (!plan.cells.containsKey(p) && !scaffold.contains(p)) ok = false;
					cut.add(p);
				}
				if (bot.grid.open(me.x() + d[0] * (i + 1), me.y(), me.z() + d[1] * (i + 1))) break;
			}
			if (ok && !cut.isEmpty() && (best == null || cut.size() < best.size())) best = cut;
		}
		if (best != null) Bot.LOG.info("갇혀서 나감: {} 에서 {}", me, best);
		return best;
	}

	private void breakOut() {
		breaking.removeIf(p -> (bot.grid.at(p) & Grid.OPEN) != 0);
		if (breaking.isEmpty() || bot.hands.visible(breaking.get(0)) == null) {
			breaking = null;
			later.clear();
			badSpots.clear();
			fails.clear();
			hopeless.clear();
			return;
		}
		Hands.Result r = bot.hands.dig(breaking.get(0));
		if (r == Hands.Result.FAIL || r == Hands.Result.NO_TOOL) breaking = null;
	}

	private static Vec3 center(P p) {
		return new Vec3(p.x() + 0.5, p.y() + 0.5, p.z() + 0.5);
	}

	private List<Todo> heading = List.of();
	private int lastOrder;

	private void giveUpGroup() {
		for (Todo t : heading) {
			if (fails.merge(t.at(), 1, Integer::sum) > 8) hopeless.add(t.at());
			later.put(t.at(), clock + 60 * fails.get(t.at()));
		}
		heading = List.of();
	}

	/** 여기 서서 일해도 되는지 */
	private boolean allowed(int x, int y, int z, int order, List<Todo> group) {
		if (plan.noStand.contains(new P(x, y, z)) || order >= plan.roofFrom && y >= plan.roofY) return false;
		if (order >= plan.sealFrom && plan.inside.contains(new P(x, y, z))) return false;
		if (plan.exit != null && (order == CLICK_LATE || order == CLICK_LATE + 1)) {
			if (plan.cells.get(new P(x, y - 1, z)) instanceof Plan.Cell c && McGrid.name(c.want()).endsWith("trapdoor")) return false;
			for (Todo t : group) if (side(x, z, t.at())) return true;
			return false;
		}
		return true;
	}

	/** 십자 물길의 다락문은 나가는 구멍 쪽에 서서 열어야 갇히지 않음 */
	private boolean side(int x, int z, P t) {
		double cx = plan.plugs.stream().mapToInt(P::x).average().orElse(0);
		double cz = plan.plugs.stream().mapToInt(P::z).average().orElse(0);
		if (Math.abs(t.z() - cz) > Math.abs(t.x() - cx)) return (x > cx) == (plan.exit.x() > cx);
		return (z > cz) == (plan.exit.z() > cz);
	}

	/** 나가는 구멍이 있는 바닥에 붙은 물길인지 */
	private boolean besideExit(P t) {
		double cx = plan.plugs.stream().mapToInt(P::x).average().orElse(0);
		double cz = plan.plugs.stream().mapToInt(P::z).average().orElse(0);
		if (Math.abs(t.z() - cz) > Math.abs(t.x() - cx)) return (t.z() > cz) == (plan.exit.z() > cz);
		return (t.x() > cx) == (plan.exit.x() > cx);
	}

	private boolean ready(Todo t) {
		if (t.kind() != Kind.PLACE) {
			if (plan.exit != null && t.kind() == Kind.CLICK && !side(bot.here().x(), bot.here().z(), t.at())) return false;
			P me = bot.here();
			// 딛고 선 블록은 밑이 가까울 때만 부숨
			if (t.kind() == Kind.CLEAR && t.at().equals(me.add(0, -1, 0)) && !shortDrop(t.at())) return false;
			return bot.hands.visible(t.at()) != null;
		}
		int s = bot.inv.find(i -> Recipes.is(i, plan.item(t.want())));
		return s >= 0 && placer.can(plan, t.at(), t.want(), bot.player().getInventory().getItem(s));
	}

	private boolean shortDrop(P floor) {
		for (int i = 1; i <= 3; i++) if ((bot.grid.at(floor.add(0, -i, 0)) & Grid.FLOOR) != 0) return true;
		return false;
	}

	private void walkTo(List<Todo> group, int order) {
		List<Todo> aim = new ArrayList<>(group.subList(0, Math.min(24, group.size())));
		heading = aim;
		if (order != lastOrder) Bot.LOG.info("다음 할 일 {} (남은 {})", aim.get(0), todo.size());
		lastOrder = order;
		going = true;
		walker.canBuild = true;
		walker.canTunnel = false;
		var danger = bot.avoid();
		walker.go(new Goal() {
			@Override
			public boolean done(int x, int y, int z) {
				if ((bot.grid.at(x, y, z) & Grid.WATER) != 0 || !allowed(x, y, z, order, aim) || badSpots.contains(new P(x, y, z))) return false;
				for (Todo t : aim) {
					if (t.kind() == Kind.PLACE) {
						if (Placer.reaches(bot.grid, x, y, z, t.at(), t.want(), 4.2)) return true;
					} else if (!(t.at().x() == x && t.at().z() == z) && dev.nogadabot.core.Sight.canReach(bot.grid, x + 0.5, y + 1.62, z + 0.5, t.at(), 4.2)
							&& (plan.exit == null || t.kind() != Kind.CLICK || side(x, z, t.at()))) {
						return true;
					}
				}
				return false;
			}

			@Override
			public double left(int x, int y, int z) {
				double best = 1e9;
				for (Todo t : aim) best = Math.min(best, Goal.octile(x - t.at().x(), z - t.at().z()) + 0.6 * Math.abs(y - t.at().y()));
				return Math.max(0, best - 4);
			}
		}, bot.grid, false, 3, 40000, danger);
	}

	private void work() {
		Todo t = job;
		BlockState s = bot.grid.state(t.at());
		boolean finished = switch (t.kind()) {
			case CLEAR -> s.canBeReplaced() || t.want() != null && plan.placed(s, t.want());
			case PLACE -> plan.done(s, t.want()) || plan.needsClick(s, t.want());
			case CLICK -> !plan.needsClick(s, t.want());
		};
		if (finished) {
			fails.remove(t.at());
			scaffold.remove(t.at());
			job = null;
			progress();
			return;
		}
		if (jobTicks == 0 && t.kind() == Kind.CLEAR && todo.size() < 40) Bot.LOG.info("치움: {} 에서 {} 지금 {}", bot.here(), t, s);
		if (++jobTicks > (t.kind() == Kind.CLEAR ? 400 : 90)) {
			putOff();
			return;
		}
		switch (t.kind()) {
			case CLEAR -> {
				boolean soft = s.getCollisionShape(bot.level(), Placer.pos(t.at())).isEmpty();
				Hands.Result r = soft ? bot.hands.harvest(t.at()) : bot.hands.dig(t.at());
				if (r == Hands.Result.FAIL || r == Hands.Result.NO_TOOL) putOff();
			}
			case CLICK -> {
				if (bot.hands.clickVisible(t.at())) wait = 4 + bot.delay();
			}
			case PLACE -> {
				if (!s.canBeReplaced()) {
					// 놓았는데 모양이 다름: 다음에 부수고 다시
					Bot.LOG.info("모양 다름: {} 원하는 {} 지금 {}", t.at(), t.want(), s);
					job = null;
					return;
				}
				int slot = bot.inv.find(i -> Recipes.is(i, plan.item(t.want())));
				if (slot < 0) {
					job = null;
					return;
				}
				if (!bot.inv.hold(slot)) return;
				switch (placer.tick(plan, t.at(), t.want(), bot.player().getMainHandItem())) {
					case DONE -> {
						bot.countPlaced();
						if (jobTicks > 40) Bot.LOG.info("다시 누름: {} {}", t.at(), placer.last);
						wait = Plan.fluid(t.want()) ? 5 + bot.delay() : 2;
						placer.reset();
					}
					case CANT -> {
						job = null;
						int n = fails.merge(t.at(), 1, Integer::sum);
						later.put(t.at(), clock + 10 * n);
						if (n > 12) hopeless.add(t.at());
					}
					default -> { }
				}
			}
		}
	}

	private void putOff() {
		Bot.LOG.info("안 놓임: {} 에서 {} 지금 {} ({})", bot.here(), job, bot.grid.state(job.at()), placer.last);
		int n = fails.merge(job.at(), 1, Integer::sum);
		if (n > 6) hopeless.add(job.at());
		later.put(job.at(), clock + 60 * n);
		job = null;
	}

	// ───────── 발판 치우기 ─────────

	/** 다 치웠으면 true. 끝내기 전에 치울 땐(last) 높은 기둥은 위에서부터 밟고 내려옴 */
	private boolean mop(List<P> what, boolean last) {
		what.removeIf(p -> stuckScaffold.contains(p) || bot.grid.state(p).canBeReplaced());
		if (mopping != null && (bot.grid.state(mopping).canBeReplaced() || stuckScaffold.contains(mopping))) {
			scaffold.remove(mopping);
			mopping = null;
			walker.stop();
			going = false;
		}
		if (mopping == null) {
			if (what.isEmpty()) return true;
			// 기둥이 아닌 것, 높은 것부터
			mopping = what.stream().min(Comparator.comparingInt((P p) -> pillar(p) ? 1 : 0).thenComparingInt(p -> -p.y()).thenComparingDouble(p -> p.dist(bot.here()))).orElseThrow();
			jobTicks = 0;
			going = false;
		}
		P t = mopping;
		if (++jobTicks > 900) {
			stuckScaffold.add(t);
			return false;
		}
		P me = bot.here();
		boolean on = t.equals(me.add(0, -1, 0));
		boolean column = last && pillar(t);
		if (!walker.active() && bot.player().onGround() && (on ? shortDrop(t) : !column || going) && bot.hands.visible(t) != null) {
			Hands.Result r = bot.hands.dig(t);
			if (r == Hands.Result.FAIL || r == Hands.Result.NO_TOOL) stuckScaffold.add(t);
			return false;
		}
		if (!going) {
			going = true;
			// 걸어서 못 가는 높은 발판은 옆에 쌓고 올라가서 치움
			walker.canBuild = climb.contains(t);
			walker.canTunnel = false;
			boolean top = column && !topFailed.contains(t);
			walker.go(new Goal() {
				@Override
				public boolean done(int x, int y, int z) {
					boolean above = x == t.x() && z == t.z() && y == t.y() + 1;
					if (top) return above;
					return (!above || shortDrop(t)) && !(x == t.x() && z == t.z() && !above) && (last || !plan.clear.contains(new P(x, y, z)) || lastOrder >= plan.roofFrom && !plan.wet.contains(new P(x, y, z)) || above)
							&& dev.nogadabot.core.Sight.canReach(bot.grid, x + 0.5, y + 1.62, z + 0.5, t, 4.2);
				}

				@Override
				public double left(int x, int y, int z) {
					return Math.max(0, Goal.octile(x - t.x(), z - t.z()) + 0.6 * Math.abs(y - t.y()) - (top ? 0 : 4));
				}
			}, bot.grid, false, 3, 30000, null);
		}
		switch (walker.tick()) {
			case FAIL -> {
				going = false;
				if (column && topFailed.add(t)) return false;
				// 치우러 올라가느라 쌓은 것까지 쌓아서 치우려 들면 끝이 없음
				if (last && !laidLast.contains(t) && climb.size() < 12 && climb.add(t)) return false;
				stuckScaffold.add(t);
			}
			case DONE -> {
				if (bot.hands.visible(t) == null) stuckScaffold.add(t);
			}
			default -> { }
		}
		return false;
	}

	private final Set<P> topFailed = new HashSet<>();
	private final Set<P> climb = new HashSet<>();
	private final Set<P> laidLast = new HashSet<>();
	private int mopStart;

	/** 세 칸 넘게 쌓은 기둥의 일부인지 */
	private boolean pillar(P p) {
		int n = 1;
		for (int y = 1; scaffold.contains(p.add(0, y, 0)); y++) n++;
		for (int y = 1; scaffold.contains(p.add(0, -y, 0)); y++) n++;
		return n > 3;
	}

	private void finish() {
		StringBuilder b = new StringBuilder(plan.name).append(" 다 지었어요!");
		if (!skipped.isEmpty()) b.append(" ").append(String.join(", ", skipped.stream().map(Recipes::label).toList())).append("만 심으면 돼요.");
		if (!hopeless.isEmpty()) b.append(" ").append(hopeless.size()).append("칸은 못 맞췄어요 (").append(hopeless.iterator().next()).append(").");
		if (!stuckScaffold.isEmpty()) b.append(" 발판 ").append(stuckScaffold.size()).append("개는 못 치웠어요.");
		if (!plan.note.isEmpty()) b.append(" ").append(plan.note);
		bot.complete(b.toString());
	}
}
