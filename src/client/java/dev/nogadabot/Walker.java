package dev.nogadabot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import dev.nogadabot.core.Goal;
import dev.nogadabot.core.Grid;
import dev.nogadabot.core.P;
import dev.nogadabot.core.PathSearch;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** 길을 찾고 그 길을 따라 걸음. 막히면 다시 찾고, 계속 안 되면 포기 */
final class Walker {
	enum State { IDLE, SEARCH, WALK, DONE, FAIL }

	private final Bot bot;
	private State state = State.IDLE;
	private Goal goal;
	private Grid grid;
	private boolean dig;
	private int maxDrop;
	private int maxNodes;
	private PathSearch.Cost cost;
	/** 정해진 길 (굴)을 따라가는 중이면 그 길 */
	private List<P> route;
	private PathSearch search;
	private boolean searchReached;
	private List<P> path = List.of();
	private int index;
	private int still;
	private int retries;
	private int bestIndex;
	private int partials;
	private double lastLeft;
	private int centering;
	private int doorDelay;
	private int budget = 1500;
	boolean noTool;

	Walker(Bot bot) {
		this.bot = bot;
	}

	State state() {
		return state;
	}

	boolean active() {
		return state == State.SEARCH || state == State.WALK;
	}

	void stop() {
		state = State.IDLE;
		search = null;
		route = null;
		path = List.of();
	}

	/** 목표까지. dig면 길이 막혔을 때 안전한 자연 블록을 캐면서 감 */
	void go(Goal goal, Grid grid, boolean dig, int maxDrop, int maxNodes, PathSearch.Cost cost) {
		this.goal = goal;
		this.grid = grid;
		this.dig = dig;
		this.maxDrop = maxDrop;
		this.maxNodes = maxNodes;
		this.cost = cost;
		this.route = null;
		retries = 0;
		partials = 0;
		lastLeft = Double.MAX_VALUE;
		noTool = false;
		startSearch();
	}

	/** 이미 아는 길을 그대로 따라감 */
	void follow(List<P> route, Grid grid, boolean dig) {
		this.goal = null;
		this.grid = grid;
		this.dig = dig;
		this.maxDrop = 1;
		this.maxNodes = 6000;
		this.cost = null;
		this.route = new ArrayList<>(route);
		retries = 0;
		noTool = false;
		P here = bot.here();
		int at = route.indexOf(here);
		if (at >= 0) {
			begin(this.route, at + 1);
		} else {
			rejoin(0);
		}
	}

	private void begin(List<P> p, int from) {
		path = p;
		index = from;
		bestIndex = from;
		still = 0;
		centering = 0;
		state = index >= path.size() ? State.DONE : State.WALK;
	}

	private void startSearch() {
		search = new PathSearch(grid, bot.here(), goal, dig, maxDrop, maxNodes, cost);
		searchReached = false;
		state = State.SEARCH;
	}

	/** 정해진 길로 되돌아가는 짧은 길찾기 */
	private void rejoin(int from) {
		Map<P, Integer> ahead = new HashMap<>();
		for (int i = from; i < Math.min(route.size(), from + 24); i++) ahead.put(route.get(i), i);
		boolean any = from == 0;
		if (any) for (int i = 0; i < route.size(); i++) ahead.put(route.get(i), i);
		if (ahead.isEmpty()) {
			state = State.FAIL;
			return;
		}
		Goal back = new Goal() {
			@Override
			public boolean done(int x, int y, int z) {
				return ahead.containsKey(new P(x, y, z));
			}

			@Override
			public double left(int x, int y, int z) {
				return 0;
			}
		};
		search = new PathSearch(grid, bot.here(), back, dig && retries > 0, maxDrop, maxNodes, null);
		state = State.SEARCH;
	}

	/** 급할 때: 길찾기를 이번 틱에 끝냄 */
	void fast() {
		int old = budget;
		budget = 5000;
		if (state == State.SEARCH) searching();
		budget = old;
	}

	State tick() {
		if (doorDelay > 0) doorDelay--;
		if (state == State.SEARCH) searching();
		if (state == State.WALK) walking();
		return state;
	}

	private void searching() {
		if (!search.run(budget)) return;
		List<P> found = search.path();
		boolean ok = search.found();
		if (route != null) {
			if (!ok) {
				retry("길 없음");
				return;
			}
			P join = found.get(found.size() - 1);
			int at = route.indexOf(join);
			List<P> all = new ArrayList<>(found);
			all.addAll(route.subList(at + 1, route.size()));
			route = all;
			begin(all, 1);
			return;
		}
		searchReached = ok;
		if (ok) {
			begin(found, 1);
			return;
		}
		// 목표가 멀거나 아직 안 불러온 곳: 갈 수 있는 데까지 가서 다시 찾음
		if ((search.touchedUnloaded() || search.ranOut()) && found.size() > 6 && partials < 40) {
			P end = found.get(found.size() - 1);
			double left = goal.left(end.x(), end.y(), end.z());
			if (left < lastLeft - 3) {
				lastLeft = left;
				partials++;
				begin(found, 1);
				return;
			}
		}
		state = State.FAIL;
	}

	/** 길이 틀어졌을 때 다시 */
	private void retry(String why) {
		retries++;
		Bot.LOG.debug("길 다시 찾기 {}: {} (위치 {}, 다음 {})", retries, why, bot.here(), index < path.size() ? path.get(index) : null);
		if (retries > 5) {
			state = State.FAIL;
			return;
		}
		if (route != null) {
			rejoin(Math.max(1, index));
		} else {
			startSearch();
		}
	}

	private void walking() {
		LocalPlayer p = bot.player();
		if (index >= path.size()) {
			finish();
			return;
		}
		P to = path.get(index);
		P from = path.get(index - 1);
		if (index > bestIndex) {
			bestIndex = index;
			still = 0;
			if (index % 8 == 0) retries = 0;
		}

		// 가는 길에 용암이나 아픈 블록이 생겼으면 다시
		int feet = grid.at(to);
		if ((feet & (Grid.LAVA | Grid.HURT | Grid.UNLOADED)) != 0) {
			retry("아픈 블록");
			return;
		}

		double cx = to.x() + 0.5;
		double cz = to.z() + 0.5;
		double dx = cx - p.getX();
		double dz = cz - p.getZ();
		double d = Math.sqrt(dx * dx + dz * dz);
		boolean levelOk = Math.abs(p.getY() - to.y()) < 0.65 || p.isInWater() && Math.abs(p.getY() - to.y()) < 1.2;
		boolean last = index == path.size() - 1;
		if (levelOk && (d < 0.3 || !last && d < 0.45) && (p.onGround() || p.isInWater())) {
			index++;
			if (index >= path.size()) finish();
			else walking();
			return;
		}

		// 지나갈 칸 비우기
		for (P c : PathSearch.needed(from, to)) {
			int f = grid.at(c);
			if ((f & Grid.DOOR) != 0) {
				if (openDoor(c)) return;
				continue;
			}
			if ((f & Grid.OPEN) != 0) continue;
			if (!dig || !diggable(c)) {
				retry("막힌 칸");
				return;
			}
			// 칸 가운데에 서서 캠
			double ox = from.x() + 0.5 - p.getX();
			double oz = from.z() + 0.5 - p.getZ();
			if (ox * ox + oz * oz > 0.09 && Math.abs(p.getY() - from.y()) < 0.65 && centering < 25) {
				centering++;
				if (bot.look.walkTo(from.x() + 0.5, from.z() + 0.5) < 40) bot.input.forward = true;
				return;
			}
			switch (bot.hands.dig(c)) {
				case FAIL -> retry("못 캠");
				case NO_TOOL -> {
					noTool = true;
					state = State.FAIL;
				}
				default -> still = Math.max(0, still - 1);
			}
			return;
		}
		centering = 0;

		// 가려는 칸 바닥이 사라졌으면 다시
		if (!grid.stand(to.x(), to.y(), to.z())) {
			retry("바닥 없음");
			return;
		}

		if (++still > 50) {
			still = 0;
			retry("제자리");
			return;
		}
		if (d > 3.5 || p.getY() < Math.min(from.y(), to.y()) - 1.3 && !p.isInWater()) {
			retry("경로 이탈");
			return;
		}

		float off = bot.look.walkTo(cx, cz);
		if (off < 50) bot.input.forward = true;
		if (p.isInWater()) {
			if (to.y() >= from.y() || p.getAirSupply() < p.getMaxAirSupply() / 2) bot.input.jump = true;
		} else if (to.y() > p.getY() + 0.55 && d < 1.35 && off < 25 && p.onGround()) {
			bot.input.jump = true;
		}
		bot.input.sprint = straightAhead() && p.getFoodData().getFoodLevel() > 6;
	}

	private void finish() {
		if (route == null && !searchReached) {
			startSearch();
			return;
		}
		state = State.DONE;
	}

	private boolean diggable(P c) {
		return grid.safeDig(c.x(), c.y(), c.z());
	}

	/** 앞으로 4칸이 곧고 평평하고 낭떠러지 옆이 아니면 달림 */
	private boolean straightAhead() {
		if (index + 4 >= path.size() || index < 1) return false;
		P a = path.get(index - 1);
		P b = path.get(index);
		int dx = b.x() - a.x();
		int dz = b.z() - a.z();
		if (a.y() != b.y()) return false;
		for (int i = index; i < index + 4; i++) {
			P c = path.get(i);
			P n = path.get(i + 1);
			if (n.x() - c.x() != dx || n.z() - c.z() != dz || n.y() != c.y()) return false;
			for (int[] s : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
				int x = c.x() + s[0];
				int z = c.z() + s[1];
				if ((grid.at(x, c.y(), z) & Grid.OPEN) != 0 && (grid.at(x, c.y() - 1, z) & Grid.OPEN) != 0
						&& (grid.at(x, c.y() - 2, z) & Grid.OPEN) != 0 && (grid.at(x, c.y() - 3, z) & Grid.OPEN) != 0) return false;
			}
		}
		return true;
	}

	/** 닫힌 문이면 열기. 여는 중이면 true */
	private boolean openDoor(P c) {
		BlockState s = bot.grid.state(c);
		if (!s.hasProperty(BlockStateProperties.OPEN) || s.getValue(BlockStateProperties.OPEN)) return false;
		if (doorDelay == 0 && bot.hands.clickVisible(c)) doorDelay = 12;
		if (++still > 60) retry("문");
		return true;
	}
}
