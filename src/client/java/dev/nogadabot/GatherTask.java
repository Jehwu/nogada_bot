package dev.nogadabot;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import dev.nogadabot.core.Goal;
import dev.nogadabot.core.Grid;
import dev.nogadabot.core.P;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** 모래, 자갈, 흙 모으기: 땅 위에 드러난 것만 겉에서부터 얕게 캠. 걸어 나올 수 없는 구덩이는 안 만듦 */
final class GatherTask implements Task {
	private enum Step { DIG, PICKUP, CHEST }

	/** 이만큼 캘 때마다 떨어진 걸 주움 */
	private static final int PICK_EVERY = 10;

	private final Bot bot;
	private final Job.Kind kind;
	private final int total;
	private final int startCount;
	private final Walker walker;
	private final ChestRun chest;
	private final Pickup pickup;
	private final Set<P> skip = new HashSet<>();
	private final Map<P, Boolean> nearBuilding = new HashMap<>();
	private Step step = Step.DIG;
	private P target;
	private boolean going;
	private int deposited;
	private int depositStart;
	private int loose;
	private boolean finding;

	GatherTask(Bot bot, Job.Kind kind, int total) {
		this.bot = bot;
		this.kind = kind;
		this.total = total;
		this.startCount = bot.inv.count(this::wanted);
		this.walker = new Walker(bot);
		this.chest = new ChestRun(bot, this::wanted, s -> Inv.id(s).endsWith("_shovel"));
		this.pickup = new Pickup(bot, this::wanted, false);
	}

	private boolean wanted(ItemStack s) {
		String id = Inv.id(s);
		return switch (kind) {
			case SAND -> id.equals("sand") || id.equals("red_sand");
			case GRAVEL -> id.equals("gravel") || id.equals("flint");
			default -> id.equals("dirt");
		};
	}

	private boolean source(BlockState s) {
		String n = McGrid.name(s);
		return switch (kind) {
			case SAND -> n.equals("sand") || n.equals("red_sand");
			case GRAVEL -> n.equals("gravel");
			default -> n.equals("dirt") || n.equals("grass_block");
		};
	}

	@Override
	public int done() {
		return Math.max(0, deposited + bot.inv.count(this::wanted) - startCount);
	}

	@Override
	public int total() {
		return total;
	}

	@Override
	public String title() {
		return kind.label;
	}

	@Override
	public ItemStack icon() {
		return Job.item(kind.icon);
	}

	@Override
	public String status() {
		return switch (step) {
			case DIG -> finding ? "찾는 중" : walker.active() ? "다음 자리로 가는 중" : "캐는 중";
			case PICKUP -> "줍는 중";
			case CHEST -> chest.status();
		};
	}

	@Override
	public void resume() {
		going = false;
		walker.stop();
		pickup.reset();
		if (step == Step.CHEST) chest.resume();
	}

	@Override
	public void leave(String reason) {
		GoTask.homeOrStop(bot, reason);
	}

	private boolean full() {
		return total > 0 && done() >= total;
	}

	private void to(Step s) {
		step = s;
		going = false;
		target = null;
		walker.stop();
		if (s == Step.PICKUP) pickup.reset();
	}

	@Override
	public void tick() {
		if (step != Step.CHEST && full()) {
			bot.complete(kind.label + " 끝! " + done() + "개");
			return;
		}
		switch (step) {
			case DIG -> dig();
			case PICKUP -> {
				if (!pickup.tick()) return;
				loose = 0;
				if (bot.inv.freeSlots() > 1) {
					to(Step.DIG);
				} else if (ChestRun.ready(bot)) {
					depositStart = bot.inv.count(this::wanted);
					chest.begin();
					to(Step.CHEST);
				} else {
					bot.giveUp(ChestRun.fullMessage());
				}
			}
			case CHEST -> {
				switch (chest.tick()) {
					case DONE -> {
						deposited += depositStart - bot.inv.count(this::wanted);
						to(Step.DIG);
					}
					case FAIL -> bot.giveUp(chest.problem);
					default -> { }
				}
			}
		}
	}

	private void dig() {
		if (target != null && !source(bot.grid.state(target))) {
			loose++;
			target = null;
			going = false;
			walker.stop();
		}
		if (target == null) {
			if (loose >= PICK_EVERY || total > 0 && loose > 0 && done() + loose >= total || bot.inv.freeSlots() <= 1) {
				to(Step.PICKUP);
				return;
			}
			target = next();
			finding = target == null;
			if (target == null) {
				if (loose > 0) to(Step.PICKUP);
				else bot.giveUp("근처에 더 캘 " + kind.label + (kind == Job.Kind.SAND ? "가" : "이") + " 없어요");
				return;
			}
		}
		// 서 있는 칸 바로 아래는 안 팜
		boolean below = target.equals(bot.here().add(0, -1, 0));
		if (!walker.active() && !below && bot.hands.visible(target) != null) {
			switch (bot.hands.dig(target)) {
				case FAIL, NO_TOOL -> giveUpOn();
				default -> { }
			}
			return;
		}
		if (!going) {
			going = true;
			P t = target;
			Goal reach = Goal.reach(bot.grid, t, 4.1);
			walker.go(new Goal() {
				@Override
				public boolean done(int x, int y, int z) {
					return !(x == t.x() && z == t.z()) && (bot.grid.at(x, y, z) & Grid.WATER) == 0 && reach.done(x, y, z);
				}

				@Override
				public double left(int x, int y, int z) {
					return reach.left(x, y, z);
				}
			}, bot.grid, false, 3, 15000, bot.avoid());
		}
		switch (walker.tick()) {
			case FAIL -> giveUpOn();
			case DONE -> {
				if (bot.hands.visible(target) == null) giveUpOn();
				going = false;
			}
			default -> { }
		}
	}

	private void giveUpOn() {
		skip.add(target);
		target = null;
		going = false;
		walker.stop();
	}

	/** 가까운 것부터. 없으면 점점 넓게 */
	private P next() {
		P me = bot.here();
		for (int radius : new int[] {5, 14, 32, 64}) {
			P best = null;
			double bestD = 1e9;
			for (int x = me.x() - radius; x <= me.x() + radius; x++) {
				for (int z = me.z() - radius; z <= me.z() + radius; z++) {
					double flat = Math.hypot(x - me.x(), z - me.z());
					if (flat >= bestD) continue;
					int y = surface(x, me.y(), z);
					if (y == Integer.MIN_VALUE) continue;
					// 높은 데부터 캐야 층층이 고르게 내려감
					double d = flat + (y >= me.y() ? -1.5 : 0) + (x == me.x() && z == me.z() ? 4 : 0) + Math.abs(y - me.y()) * 0.4;
					if (d >= bestD) continue;
					P p = new P(x, y, z);
					if (skip.contains(p) || !allowed(p)) continue;
					bestD = d;
					best = p;
				}
			}
			if (best != null) return best;
		}
		return null;
	}

	/** 그 자리 땅의 맨 위 블록 높이 */
	private int surface(int x, int around, int z) {
		boolean air = false;
		for (int y = around + 7; y >= around - 8; y--) {
			int f = bot.grid.at(x, y, z);
			if ((f & Grid.UNLOADED) != 0) return Integer.MIN_VALUE;
			if ((f & Grid.OPEN) != 0) air = true;
			else if (air) return y;
		}
		return Integer.MIN_VALUE;
	}

	private boolean allowed(P p) {
		int x = p.x();
		int y = p.y();
		int z = p.z();
		if (!source(bot.grid.state(p)) || !bot.grid.safeDig(x, y, z)) return false;
		BlockState above = bot.grid.state(p.add(0, 1, 0));
		if (!above.isAir() && !above.canBeReplaced()) return false;
		// 아래가 비어 있으면 (굴 천장) 안 팜
		if ((bot.grid.at(x, y - 1, z) & (Grid.OPEN | Grid.HURT)) != 0) return false;
		// 옆 땅보다 두 칸 이상 낮아지지 않게
		if ((bot.grid.at(x + 1, y + 1, z) & bot.grid.at(x - 1, y + 1, z) & bot.grid.at(x, y + 1, z + 1) & bot.grid.at(x, y + 1, z - 1) & Grid.OPEN) == 0) return false;
		return !nearBuilding.computeIfAbsent(p, this::besideBuilding);
	}

	/** 사람이 지은 것 근처의 땅은 안 건드림 */
	private boolean besideBuilding(P p) {
		for (int dx = -3; dx <= 3; dx++) {
			for (int dy = -1; dy <= 3; dy++) {
				for (int dz = -3; dz <= 3; dz++) if ((bot.grid.at(p.x() + dx, p.y() + dy, p.z() + dz) & Grid.BUILT) != 0) return true;
			}
		}
		return false;
	}
}
