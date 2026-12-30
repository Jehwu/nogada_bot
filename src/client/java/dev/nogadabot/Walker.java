package dev.nogadabot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import dev.nogadabot.core.Goal;
import dev.nogadabot.core.Grid;
import dev.nogadabot.core.P;
import dev.nogadabot.core.PathSearch;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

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
	/** 걸어갈 길이 없으면 블록을 놓으면서 가도 되는지 */
	boolean canBuild;
	/** 블록을 놓아도 길이 없으면 캐면서 가도 되는지 */
	boolean canTunnel = true;
	/** 발판을 놓을 때마다 알려 줌 */
	java.util.function.Consumer<P> onPlace;
	/** 블록 하나 놓는 걸 몇 칸 걷는 것만큼으로 칠지. 0이면 기본 */
	double placeCost;
	/** 지금 블록을 놓으면서 가는 중인지 */
	private boolean building;
	/** 캐면서 가는 중인지. 다른 방법이 다 안 될 때만 */
	private boolean digging;
	/** 목표로 곧장이 아니라 먼저 땅 위로 나가는 중인지 */
	private boolean toSurface;
	/** 높이를 모르는 목표라 지하에서 캐면서 가면 안 됨 */
	boolean surfaceFirst;
	private int digs;
	private Goal aim;
	/** 이번에 놓은 블록들. 그 위에선 안 떨어지게 웅크리고 걸음 */
	private final Set<P> laid = new HashSet<>();
	private int placeWait;
	private int placeTicks;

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
		building = false;
		digging = false;
		digs = 0;
		laid.clear();
		placeWait = 0;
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
		building = false;
		digging = false;
		laid.clear();
		placeWait = 0;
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
		placeTicks = 0;
		state = index >= path.size() ? State.DONE : State.WALK;
	}

	private void startSearch() {
		aim = aim();
		search = new PathSearch(grid, bot.here(), aim, canDig(), digging ? 1 : maxDrop, digging ? Math.min(maxNodes, 30000) : maxNodes, cost, building ? blocks() : 0);
		if (placeCost > 0) search.place = placeCost;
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
		// 놓은 블록 끝에 서서 다시 찾는 동안 안 떨어지게
		if (state == State.SEARCH && building) bot.input.sneak = true;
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
			double left = aim.left(end.x(), end.y(), end.z());
			if (left < lastLeft - 3) {
				lastLeft = left;
				partials++;
				begin(found, 1);
				return;
			}
		}
		if (startBuilding()) return;
		state = State.FAIL;
	}

	private int blocks() {
		return bot.inv.count(Inv::isBridge);
	}

	/** 걸어서는 길이 없을 때: 블록을 놓으면서 가 보고, 그래도 없으면 캐면서 감 */
	private boolean startBuilding() {
		if (!canBuild || !Config.build || route != null) return false;
		if (!building && !digging && blocks() > 0) {
			building = true;
		} else if (canTunnel && !digging && digs < 4 && hasPickaxe()) {
			digs++;
			digging = true;
			building = blocks() > 0;
			toSurface = underground() && (surfaceFirst || goal.left(bot.here().x(), bot.here().y(), bot.here().z()) > 40);
		} else if (digging && !toSurface && digs < 4 && underground()) {
			// 곧장 가는 길이 물이나 용암에 막혔으면 일단 땅 위로
			digs++;
			toSurface = true;
		} else {
			return false;
		}
		again();
		return true;
	}

	private void again() {
		retries = 0;
		partials = 0;
		lastLeft = Double.MAX_VALUE;
		startSearch();
	}

	/** 땅 위로 나왔으면 다시 평범하게 걸음 */
	private void stopDigging() {
		digging = false;
		building = false;
		again();
	}

	private boolean hasPickaxe() {
		return bot.inv.find(s -> Inv.usable(s) && Inv.id(s).endsWith("_pickaxe")) >= 0;
	}

	private boolean canDig() {
		return dig || digging;
	}

	private int top(int x, int z) {
		return bot.level().getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
	}

	private boolean underground() {
		return !bot.level().dimensionType().hasCeiling() && !atSurface(bot.here());
	}

	/** 그 자리 땅 위가 물인지 */
	private boolean wet(int x, int z) {
		return (grid.at(x, top(x, z) - 1, z) & (Grid.WATER | Grid.LAVA)) != 0;
	}

	private P nearestLand() {
		P me = bot.here();
		P best = null;
		double bestD = Double.MAX_VALUE;
		for (int dx = -80; dx <= 80; dx++) {
			for (int dz = -80; dz <= 80; dz++) {
				double d = Goal.octile(dx, dz);
				if (d >= bestD || (grid.at(me.x() + dx, me.y(), me.z() + dz) & Grid.UNLOADED) != 0 || wet(me.x() + dx, me.z() + dz)) continue;
				bestD = d;
				best = me.add(dx, 0, dz);
			}
		}
		return best;
	}

	private boolean atSurface(P p) {
		return p.y() >= top(p.x(), p.z());
	}

	/** 지금 찾는 목표. 캐는 중엔 비용에 맞춰 어림값을 키워서 곧장 감 */
	private Goal aim() {
		if (!digging) return goal;
		Goal real = goal;
		if (!toSurface) return new Goal() {
			@Override
			public boolean done(int x, int y, int z) {
				return real.done(x, y, z);
			}

			@Override
			public double left(int x, int y, int z) {
				return real.left(x, y, z) * 4;
			}
		};
		P land = nearestLand();
		return new Goal() {
			@Override
			public boolean done(int x, int y, int z) {
				return (grid.at(x, y, z) & (Grid.UNLOADED | Grid.WATER)) == 0 && y >= top(x, z);
			}

			@Override
			public double left(int x, int y, int z) {
				if ((grid.at(x, y, z) & Grid.UNLOADED) != 0) return 1000;
				// 물 밑에서는 위로 못 나가니 가장 가까운 땅 쪽으로
				return Math.max(0, top(x, z) - y) * 6 + (!wet(x, z) ? 0 : land == null ? 40 : 10 + 5 * Goal.octile(x - land.x(), z - land.z()));
			}
		};
	}

	/** 상태 글자 앞에 붙일 말 */
	String how() {
		return digging ? "길 파면서 " : building ? "블록 놓으면서 " : "";
	}

	/** 길을 못 찾았을 때 덧붙일 말 */
	String hint() {
		if (!canBuild || !Config.build) return "";
		boolean pick = hasPickaxe();
		if (blocks() > 0 && pick) return "";
		return ". " + (blocks() > 0 ? "곡괭이를" : pick ? "흙이나 조약돌을" : "흙이나 조약돌이랑 곡괭이를") + " 들고 있으면 길을 만들면서 갈 수 있어요";
	}

	/** 길이 틀어졌을 때 다시 */
	private void retry(String why) {
		retries++;
		Bot.LOG.debug("길 다시 찾기 {}: {} (위치 {}, 다음 {})", retries, why, bot.here(), index < path.size() ? path.get(index) : null);
		if (retries > 5) {
			if (startBuilding()) return;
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
		if (building && to.y() == from.y() && (laid.contains(from.add(0, -1, 0)) || laid.contains(to.add(0, -1, 0)))) bot.input.sneak = true;
		// 놓은 블록을 서버가 받아 줄 때까지 잠깐 기다림
		if (placeWait > 0) {
			placeWait--;
			bot.input.sneak = to.y() <= from.y();
			return;
		}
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
		if (levelOk && (d < 0.3 || !last && d < 0.45) && (p.onGround() || p.isInWater()) && (!building || grid.stand(to.x(), to.y(), to.z()))) {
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
			if (!canDig() || !diggable(c)) {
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

		// 가려는 칸 바닥이 없으면 놓고, 놓을 데가 아니면 다시
		if (!grid.stand(to.x(), to.y(), to.z())) {
			if (building && (grid.at(to.x(), to.y() - 1, to.z()) & Grid.REPLACE) != 0) {
				place(from, to);
				return;
			}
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

		// 쌓은 블록 위에 내려앉는 중
		if (building && to.x() == from.x() && to.z() == from.z() && d < 0.3) return;

		float off = bot.look.walkTo(cx, cz);
		if (off < 50) bot.input.forward = true;
		if (p.isInWater()) {
			if (to.y() >= from.y() || p.getAirSupply() < p.getMaxAirSupply() / 2) bot.input.jump = true;
		} else if (to.y() > p.getY() + 0.55 && d < 1.35 && off < 25 && p.onGround()) {
			bot.input.jump = true;
		}
		bot.input.sprint = straightAhead() && p.getFoodData().getFoodLevel() > 6;
	}

	/** to에 설 수 있게 발밑 블록을 놓음 */
	private void place(P from, P to) {
		LocalPlayer p = bot.player();
		if (++placeTicks > 240) {
			placeTicks = 0;
			retry("블록 못 놓음");
			return;
		}
		int slot = bot.inv.find(Inv::isBridge);
		if (slot < 0) {
			retry("놓을 블록 없음");
			return;
		}
		if (p.onGround() && (Math.abs(p.getY() - from.y()) > 0.6 || Math.hypot(p.getX() - from.x() - 0.5, p.getZ() - from.z() - 0.5) > 1.3)) {
			retry("경로 이탈");
			return;
		}
		boolean ready = bot.inv.hold(slot);
		P under = to.add(0, -1, 0);
		if (to.x() == from.x() && to.z() == from.z()) pillar(from, under, ready);
		else if (to.y() == from.y()) bridge(from, to, ready);
		else if (to.y() < from.y()) down(from, to, under, ready);
		else step(from, under, ready);
		if (!bot.grid.state(under).canBeReplaced()) {
			// 방금 놓음
			laid.add(under);
			bot.grid.placed(under);
			if (onPlace != null) onPlace.accept(under);
			bot.countPlaced();
			placeTicks = 0;
			still = 0;
			if (to.y() <= from.y() || p.isInWater()) placeWait = 2 + bot.delay();
		}
	}

	/** 제자리에서 뛰면서 발밑에 놓기 */
	private void pillar(P from, P under, boolean ready) {
		LocalPlayer p = bot.player();
		double ox = from.x() + 0.5;
		double oz = from.z() + 0.5;
		if (p.onGround() && Math.hypot(ox - p.getX(), oz - p.getZ()) > 0.2) {
			bot.input.sneak = true;
			if (bot.look.walkTo(ox, oz) < 40) bot.input.forward = true;
			return;
		}
		if (!bot.look.down() || !ready) return;
		if (p.onGround()) bot.input.jump = true;
		else if (p.getY() > from.y() + 1.01) bot.hands.press(under.add(0, -1, 0), new Vec3(ox, under.y(), oz), Direction.UP);
	}

	/** 끝에 웅크리고 몸을 내밀기. 다 내밀었으면 true */
	private boolean lean(P from, P to) {
		LocalPlayer p = bot.player();
		bot.input.sneak = true;
		double out = (p.getX() - from.x() - 0.5) * (to.x() - from.x()) + (p.getZ() - from.z() - 0.5) * (to.z() - from.z());
		if (out >= 0.58) return true;
		if (bot.look.walkTo(to.x() + 0.5, to.z() + 0.5) < 40) bot.input.forward = true;
		return false;
	}

	/** 딛고 있는 블록 옆면에 붙여 놓기 */
	private void bridge(P from, P to, boolean ready) {
		if (!lean(from, to)) return;
		int dx = to.x() - from.x();
		int dz = to.z() - from.z();
		Vec3 face = new Vec3(from.x() + 0.5 + dx * 0.5, from.y() - 0.5, from.z() + 0.5 + dz * 0.5);
		if (!bot.look.at(face) || !ready || !bot.player().isShiftKeyDown()) return;
		bot.hands.press(from.add(0, -1, 0), face, dx > 0 ? Direction.EAST : dx < 0 ? Direction.WEST : dz > 0 ? Direction.SOUTH : Direction.NORTH);
	}

	/** 한 칸 아래에 발판을 붙여 놓기 */
	private void down(P from, P to, P under, boolean ready) {
		if (lean(from, to)) attach(under, ready);
	}

	/** 물에 떠서 옆에 발판 놓기 */
	private void step(P from, P under, boolean ready) {
		LocalPlayer p = bot.player();
		bot.input.jump = true;
		if (p.getBoundingBox().intersects(under.x(), under.y(), under.z(), under.x() + 1, under.y() + 1, under.z() + 1)) {
			if (bot.look.walkTo(2 * from.x() - under.x() + 0.5, 2 * from.z() - under.z() + 0.5) < 40) bot.input.forward = true;
			return;
		}
		attach(under, ready);
	}

	/** 그 칸 옆이나 아래에 있는 블록에 붙여 놓기 */
	private void attach(P at, boolean ready) {
		for (Direction d : Direction.values()) {
			P n = at.add(d.getStepX(), d.getStepY(), d.getStepZ());
			if (d == Direction.UP || !PathSearch.holds(grid.at(n))) continue;
			Vec3 face = new Vec3(at.x() + 0.5 + d.getStepX() * 0.499, at.y() + 0.5 + d.getStepY() * 0.499, at.z() + 0.5 + d.getStepZ() * 0.499);
			if (face.distanceTo(bot.player().getEyePosition()) > bot.hands.reach() || !bot.hands.clear(face)) continue;
			if (ready) bot.hands.click(n, face, d.getOpposite());
			else bot.look.at(face);
			return;
		}
	}

	private void finish() {
		if (route == null && digging && (searchReached ? toSurface : !toSurface && atSurface(bot.here()))) {
			stopDigging();
			return;
		}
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
			if (building && !grid.stand(n.x(), n.y(), n.z())) return false;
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
