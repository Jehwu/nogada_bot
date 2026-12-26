package dev.nogadabot;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import dev.nogadabot.core.Goal;
import dev.nogadabot.core.Grid;
import dev.nogadabot.core.Guard;
import dev.nogadabot.core.P;

import net.minecraft.world.item.ItemStack;

/** 구역 파기: 두 모서리 사이를 위층부터 한 층씩 팜. 나올 수 있게 가장자리에 계단은 남김 */
final class DigTask implements Task {
	private static final int MAX_BLOCKS = 40000;

	private final Bot bot;
	private final P min;
	private final P max;
	private final Set<P> stairs = new HashSet<>();
	private final Set<P> skip = new HashSet<>();
	private final Grid grid;
	private final Walker walker;
	private final ChestRun chest;
	private final int total;
	private int dug;
	private int countTimer;
	private int layer;
	private P target;
	private boolean going;
	private boolean storing;
	private boolean chestFull;

	private DigTask(Bot bot, P min, P max) {
		this.bot = bot;
		this.min = min;
		this.max = max;
		this.walker = new Walker(bot);
		this.chest = new ChestRun(bot, Inv::isJunk, s -> Inv.id(s).endsWith("_pickaxe") || Inv.id(s).endsWith("_shovel"));
		keepStairs();
		this.grid = new Guard(bot.grid, p -> !inside(p) || stairs.contains(p));
		this.layer = max.y();
		this.total = remaining();
	}

	/** 구역 안에 아직 남은 팔 수 있는 블록 수 */
	private int remaining() {
		int n = 0;
		for (int y = min.y(); y <= max.y(); y++) {
			for (int x = min.x(); x <= max.x(); x++) {
				for (int z = min.z(); z <= max.z(); z++) if ((grid.at(x, y, z) & Grid.DIG) != 0) n++;
			}
		}
		return n;
	}

	static P corner(int i) {
		Config.Place c = Config.place("dig" + i);
		return c == null ? null : c.pos();
	}

	/** "9x5x9" 또는 아직이면 null */
	static String size() {
		P a = corner(1);
		P b = corner(2);
		if (a == null || b == null) return null;
		return (Math.abs(a.x() - b.x()) + 1) + "x" + (Math.abs(a.y() - b.y()) + 1) + "x" + (Math.abs(a.z() - b.z()) + 1);
	}

	static DigTask create(Bot bot) {
		Config.Place a = Config.place("dig1");
		Config.Place b = Config.place("dig2");
		if (a == null || b == null) {
			bot.say("먼저 모서리 두 곳을 정해 주세요. 블록을 바라보고 메뉴에서 '모서리 1', '모서리 2'");
			return null;
		}
		if (!a.dimension().equals(bot.dimension()) || !b.dimension().equals(bot.dimension())) {
			bot.say("구역이 다른 차원에 있어요");
			return null;
		}
		P p = a.pos();
		P q = b.pos();
		P min = new P(Math.min(p.x(), q.x()), Math.min(p.y(), q.y()), Math.min(p.z(), q.z()));
		P max = new P(Math.max(p.x(), q.x()), Math.max(p.y(), q.y()), Math.max(p.z(), q.z()));
		long volume = (long) (max.x() - min.x() + 1) * (max.y() - min.y() + 1) * (max.z() - min.z() + 1);
		if (volume > MAX_BLOCKS) {
			bot.say("구역이 너무 커요 (" + volume + "칸). " + MAX_BLOCKS + "칸까지 돼요");
			return null;
		}
		if (bot.here().flatDist(min) > 120) {
			bot.say("구역이 너무 멀어요. 가까이 가서 시작해 주세요");
			return null;
		}
		DigTask t = new DigTask(bot, min, max);
		if (t.total == 0) {
			bot.say("구역 안에 팔 블록이 없어요");
			return null;
		}
		return t;
	}

	private boolean inside(P p) {
		return p.x() >= min.x() && p.x() <= max.x() && p.y() >= min.y() && p.y() <= max.y() && p.z() >= min.z() && p.z() <= max.z();
	}

	/** 가장자리를 빙 돌아 내려가는 계단 자리 */
	private void keepStairs() {
		if (max.y() == min.y()) return;
		List<P> ring = new ArrayList<>();
		int y = 0;
		for (int x = min.x(); x <= max.x(); x++) ring.add(new P(x, y, min.z()));
		for (int z = min.z() + 1; z <= max.z(); z++) ring.add(new P(max.x(), y, z));
		if (max.z() > min.z()) for (int x = max.x() - 1; x >= min.x(); x--) ring.add(new P(x, y, max.z()));
		if (max.x() > min.x()) for (int z = max.z() - 1; z > min.z(); z--) ring.add(new P(min.x(), y, z));
		boolean loop = max.x() > min.x() && max.z() > min.z();
		for (int d = 0; max.y() - d >= min.y(); d++) {
			if (!loop && d >= ring.size()) break;
			P r = ring.get(d % ring.size());
			stairs.add(new P(r.x(), max.y() - d, r.z()));
		}
	}

	@Override
	public int done() {
		return dug;
	}

	@Override
	public int total() {
		return total;
	}

	@Override
	public String title() {
		return "구역 파기";
	}

	@Override
	public ItemStack icon() {
		return Job.item("iron_shovel");
	}

	@Override
	public String status() {
		if (storing) return chest.status();
		return "Y " + layer + " 층 파는 중";
	}

	@Override
	public void resume() {
		going = false;
		walker.stop();
		if (storing) chest.resume();
	}

	@Override
	public void leave(String reason) {
		GoTask.homeOrStop(bot, reason);
	}

	@Override
	public void tick() {
		// 가는 길에 판 것도 세려고 남은 블록으로 계산
		if (++countTimer % 40 == 0) dug = Math.max(0, total - remaining());
		if (storing) {
			switch (chest.tick()) {
				case DONE -> storing = false;
				case FAIL -> {
					// 상자가 차도 파는 건 계속할 수 있음
					bot.say(chest.problem + ". 이제부터는 안 넣고 계속 팔게요");
					chestFull = true;
					storing = false;
				}
				default -> { }
			}
			return;
		}
		if (bot.inv.freeSlots() <= 1 && !chestFull && ChestRun.ready(bot)) {
			storing = true;
			going = false;
			walker.stop();
			chest.begin();
			return;
		}
		if (target == null || (bot.grid.at(target) & Grid.OPEN) != 0) {
			going = false;
			walker.stop();
			if (settle > 0) {
				settle--;
				return;
			}
			target = next();
			if (target == null && settle > 0) return;
			if (target == null) {
				dug = total - remaining();
				int left = total - dug;
				bot.complete("구역 파기 끝! " + dug + "개 팜" + (left > 0 ? ". " + left + "개는 용암, 물, 건축물 옆이거나 못 닿아서 남겼어요" : ""));
				return;
			}
		}
		P here = bot.here();
		boolean below = target.equals(here.add(0, -1, 0));
		if (!walker.active() && !below && bot.hands.visible(target) != null) {
			switch (bot.hands.dig(target)) {
				case FAIL -> giveUpOn(target);
				case NO_TOOL -> {
					if (!chestFull && Config.restock && ChestRun.ready(bot) && !triedTool) {
						triedTool = true;
						storing = true;
						chest.begin();
					} else {
						leave("쓸 수 있는 도구가 없어요");
					}
				}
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
					return !(x == t.x() && z == t.z() && y == t.y() + 1) && reach.done(x, y, z);
				}

				@Override
				public double left(int x, int y, int z) {
					return reach.left(x, y, z);
				}
			}, grid, true, 3, 12000, null);
		}
		switch (walker.tick()) {
			case FAIL -> giveUpOn(target);
			case DONE -> {
				if (bot.hands.visible(target) == null) giveUpOn(target);
				going = false;
			}
			default -> { }
		}
	}

	private boolean triedTool;
	private boolean secondPass;
	private int settle;

	private void giveUpOn(P p) {
		skip.add(p);
		target = null;
		going = false;
	}

	/** 지금 층에서 가까운 블록. 다 팠으면 아래층 */
	private P next() {
		P me = bot.here();
		for (; layer >= min.y(); layer--) {
			P best = null;
			double bestD = 1e9;
			for (int x = min.x(); x <= max.x(); x++) {
				for (int z = min.z(); z <= max.z(); z++) {
					if (!grid.safeDig(x, layer, z)) continue;
					P p = new P(x, layer, z);
					if (skip.contains(p)) continue;
					double d = p.flatDist(me) + (x == me.x() && z == me.z() ? 3 : 0);
					if (d < bestD) {
						bestD = d;
						best = p;
					}
				}
			}
			if (best != null) return best;
		}
		if (!secondPass) {
			// 그때는 못 닿았어도 지금은 닿을 수 있고, 서버가 늦게 되돌린 블록이 있을 수도 있으니 잠깐 뒤에 한 번 더
			secondPass = true;
			skip.clear();
			layer = max.y();
			settle = 15;
		}
		return null;
	}
}
