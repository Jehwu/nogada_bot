package dev.nogadabot;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import dev.nogadabot.core.Goal;
import dev.nogadabot.core.Grid;
import dev.nogadabot.core.Guard;
import dev.nogadabot.core.P;
import dev.nogadabot.core.PathSearch;
import dev.nogadabot.core.Sight;
import dev.nogadabot.core.Trail;
import dev.nogadabot.core.Tunnel;

import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** 채굴: 계단으로 내려가서 가지치기. 굴에서 드러난 광물만 캠 */
final class MineTask implements Task {
	private enum Step { DESCEND, TUNNEL, VEIN, PICKUP, SPOT, BACK, DETOUR, OUT, CHEST, TO_ENTRANCE, IN, LEAVE }

	private static final int BRANCH = 16;

	private final Bot bot;
	private final Ore ore;
	private final int total;
	private final int startCount;
	private final int targetY;
	private final Walker walker;
	private final ChestRun chest;
	private final Pickup pickup;
	private final Trail trail = new Trail();
	private final Set<P> stairs = new HashSet<>();
	private final Set<P> skip = new HashSet<>();
	/** 광맥을 쫓을 때: 내려온 계단만 보호 */
	private final Grid soft;
	/** 굴을 뚫을 때: 지나온 길 바닥도 보호 */
	private final Grid firm;
	/** 광물 위치를 아는 방식일 때만. 꺼져 있으면 null */
	private final OreMap map;
	private Tunnel tunnel;
	private int dir;
	private Step step = Step.DESCEND;
	private Step after = Step.DESCEND;
	private boolean going;
	private boolean digBack;
	private P spot;
	private P lastHere;
	private P vein;
	private boolean minedAny;
	private int lookTimer;
	private int detour;
	private int deposited;
	private int depositStart;
	private String leaveReason;
	/** 목표를 채워서 나가는 중 (도망이 아니라 완료) */
	private boolean finishing;
	private boolean needTool;
	/** 도구 챙기러 갔을 때까지 캔 블록 수 */
	private int toolTrip = -1;
	/** 전에 판 굴로 들어가는 중. 실패하면 새로 팜 */
	private boolean reusing;
	private boolean torching;
	private int torchTimer;
	private boolean dumping;
	private int dumpTimer;
	private int saveTimer;

	MineTask(Bot bot, Ore ore, int total) {
		this.bot = bot;
		this.ore = ore;
		this.total = total;
		this.startCount = bot.inv.count(ore::is);
		this.walker = new Walker(bot);
		this.chest = new ChestRun(bot, i -> Inv.id(i).endsWith("_pickaxe") && i.isCorrectToolForDrops(ore.sample()), true);
		this.pickup = new Pickup(bot, this::wanted, true);
		this.pickup.radius = 7;
		this.soft = new Guard(bot.grid, stairs::contains);
		this.firm = new Guard(bot.grid, p -> stairs.contains(p) || trail.isFloor(p));
		this.pickup.grid = soft;
		this.map = Config.findOre && ore != Ore.STONE ? new OreMap(bot, ore) : null;
		P here = bot.here();
		this.targetY = Math.min(here.y(), ore.level);
		double yaw = Math.toRadians(bot.player().getYRot());
		double fx = -Math.sin(yaw);
		double fz = Math.cos(yaw);
		this.dir = Math.abs(fx) > Math.abs(fz) ? (fx > 0 ? 0 : 2) : (fz > 0 ? 1 : 3);
		Mines.Mine old = Config.reuseMine ? Mines.find(bot.dimension(), here, targetY, 150) : null;
		if (old != null && here.y() > targetY + 12) {
			reusing = true;
			for (P c : old.trail()) trail.step(c);
			for (P c : old.trail()) stairs.add(c.add(0, -1, 0));
			step = Mines.nearestCell(old, here) < 4 ? Step.IN : Step.TO_ENTRANCE;
			bot.say("전에 판 굴로 내려갈게요 (" + old.entrance() + ")");
		} else {
			this.trail.step(here);
		}
	}

	@Override
	public void closed() {
		Mines.save(bot.dimension(), trail.toFace());
	}

	/** 전에 판 굴이 막혔으면 잊고 지금 자리에서 새로 팜 */
	private void newMine() {
		bot.say("전에 판 굴이 막혀서 새로 팔게요");
		if (trail.entrance() != null) Mines.forget(bot.dimension(), trail.entrance());
		reusing = false;
		trail.clear();
		stairs.clear();
		trail.step(bot.here());
		to(Step.DESCEND);
	}

	/** 도구가 없음: 상자에 여분이 있을 수 있으니 한 번 가 보고, 없으면 집으로 */
	private void toolGone() {
		// 방금 챙겨 왔는데 몇 개 못 캐고 또 없다고 하면 상자에 가도 소용없음
		boolean again = toolTrip >= 0 && bot.broken() - toolTrip < 20;
		if (!needTool && !again && Config.restock && ChestRun.ready(bot)) {
			toolTrip = bot.broken();
			needTool = true;
			depositStart = bot.inv.count(ore::is);
			bot.say("곡괭이가 없어서 상자에서 찾아볼게요");
			to(Step.OUT);
		} else {
			leave("쓸 수 있는 곡괭이가 없어요");
		}
	}

	@Override
	public int done() {
		return Math.max(0, deposited + bot.inv.count(ore::is) - startCount);
	}

	@Override
	public int total() {
		return total;
	}

	@Override
	public String title() {
		return ore.label + " 채굴";
	}

	@Override
	public ItemStack icon() {
		return ore.icon();
	}

	@Override
	public String status() {
		if (map != null && !map.ready() && mining()) return "주변 " + ore.label + " 찾는 중";
		if (mining() && torching) return "횃불 놓는 중";
		if (mining() && dumping) return "돌 버리는 중";
		return switch (step) {
			case DESCEND -> "계단 파는 중 (Y " + bot.here().y() + " → " + targetY + ")";
			case TUNNEL, DETOUR -> tunnel != null && tunnel.inBranch() ? "가지 굴 파는 중" : "큰 굴 파는 중";
			case VEIN -> vein != null && vein.dist(bot.here()) > 6
					? ore.label + " 쪽으로 파는 중 (" + (int) Math.round(vein.dist(bot.here())) + "칸, 근처에 " + map.count() + "개)" : "광맥 캐는 중";
			case PICKUP -> "줍는 중";
			case SPOT, BACK -> "굴로 돌아가는 중";
			case OUT -> "상자 가려고 나가는 중";
			case CHEST -> chest.status();
			case TO_ENTRANCE, IN -> "굴로 다시 가는 중";
			case LEAVE -> "굴에서 나가는 중";
		};
	}

	private boolean mining() {
		return step.ordinal() <= Step.DETOUR.ordinal();
	}

	private void to(Step s) {
		step = s;
		going = false;
		digBack = false;
		walker.stop();
	}

	@Override
	public void resume() {
		pickup.reset();
		vein = null;
		if (mining()) {
			spot = trail.last();
			if (step == Step.DESCEND || tunnel == null) after = Step.DESCEND;
			else after = Step.TUNNEL;
			to(Step.SPOT);
		} else if (step == Step.CHEST) {
			chest.resume();
		} else {
			to(step);
		}
	}

	@Override
	public void leave(String reason) {
		if (step == Step.LEAVE) return;
		boolean inside = step != Step.CHEST && step != Step.TO_ENTRANCE;
		leaveReason = reason;
		if (inside && trail.size() > 3) to(Step.LEAVE);
		else GoTask.homeOrStop(bot, reason);
	}

	private String doneMessage() {
		return "채굴 끝! " + ore.label + " " + done() + "개";
	}

	@Override
	public void tick() {
		if (++saveTimer >= 1200) {
			saveTimer = 0;
			Mines.save(bot.dimension(), trail.toFace());
		}
		P here = bot.here();
		boolean moved = !here.equals(lastHere);
		lastHere = here;
		if (map != null) {
			map.tick();
			if (mining() && !map.ready()) return;
		}
		if (mining()) {
			// 계단을 내려올 땐 공중에서 칸이 바뀌므로, 땅에 닿은 뒤에 기록
			if (bot.player().onGround() && !here.equals(trail.last()) && bot.grid.stand(here.x(), here.y(), here.z())) trail.step(here);
			if (total > 0 && done() >= total && step != Step.PICKUP) {
				finishing = true;
				if (trail.size() > 3) to(Step.LEAVE);
				else bot.complete(doneMessage());
				return;
			}
			if (walker.noTool) {
				walker.noTool = false;
				toolGone();
				return;
			}
			if (torch(here) || dump(here)) return;
			if (step == Step.VEIN && moved && walker.active()) {
				if (bot.inv.freeSlots() <= 1) {
					fullInventory();
					return;
				}
				// 가는 길에 드러난 게 있으면 그것부터
				P seen = exposedOre(here);
				if (seen != null && vein != null && vein.dist(here) > 6) {
					vein = seen;
					going = false;
					walker.stop();
				}
			}
			if ((step == Step.DESCEND || step == Step.TUNNEL) && (moved || --lookTimer <= 0)) {
				lookTimer = 10;
				if (bot.inv.freeSlots() <= 1) {
					fullInventory();
					return;
				}
				if (nextOre(here) != null) {
					spot = here;
					after = step;
					minedAny = false;
					vein = null;
					to(Step.VEIN);
				}
			}
		}
		switch (step) {
			case DESCEND -> descend(here);
			case TUNNEL -> dig(here);
			case VEIN -> vein(here);
			case PICKUP -> {
				if (pickup.tick()) {
					if (nextOre(here) != null) to(Step.VEIN);
					else if (map != null) goOn(here);
					else to(Step.SPOT);
				}
			}
			case SPOT -> {
				if (backTo(spot)) to(after);
			}
			case BACK -> {
				if (backTo(tunnel.mainSpot())) {
					tunnel.arrived(bot.here());
					to(Step.TUNNEL);
				}
			}
			case DETOUR -> detour(here);
			case OUT -> {
				if (walkRoute(trail.toEntrance())) {
					chest.begin();
					to(Step.CHEST);
				}
			}
			case CHEST -> {
				switch (chest.tick()) {
					case DONE -> {
						deposited += depositStart - bot.inv.count(ore::is);
						if (needTool && bot.inv.toolFor(ore.sample()) < 0) {
							leave("쓸 수 있는 곡괭이가 없어요");
							return;
						}
						needTool = false;
						to(Step.TO_ENTRANCE);
					}
					case FAIL -> bot.giveUp(chest.problem);
					default -> { }
				}
			}
			case TO_ENTRANCE -> {
				if (!going) {
					going = true;
					walker.canBuild = true;
					walker.go(Goal.near(trail.entrance(), 1), soft, false, 3, 60000, bot.avoid());
				}
				switch (walker.tick()) {
					case DONE -> {
						walker.canBuild = false;
						to(Step.IN);
					}
					case FAIL -> {
						walker.canBuild = false;
						if (reusing) newMine();
						else bot.stop("굴 입구로 돌아가는 길을 못 찾았어요");
					}
					default -> { }
				}
			}
			case IN -> {
				if (walkRoute(trail.toFace())) {
					reusing = false;
					to(tunnel == null ? Step.DESCEND : Step.TUNNEL);
				}
			}
			case LEAVE -> {
				if (!going) {
					going = true;
					walker.follow(trail.toEntrance(), soft, true);
				}
				Walker.State s = walker.tick();
				if (s == Walker.State.DONE || s == Walker.State.FAIL) {
					if (finishing) bot.complete(doneMessage());
					else GoTask.homeOrStop(bot, leaveReason);
				}
			}
		}
	}

	/** 근처에 아는 광물이 없을 때: 알맞은 높이로 가서 곧게 파면서 새 청크를 찾음 */
	private void goOn(P here) {
		tunnel = null;
		to(Step.DESCEND);
	}

	/** 굴 길을 따라감. 도착하면 true */
	private boolean walkRoute(List<P> route) {
		if (!going) {
			going = true;
			walker.follow(route, soft, true);
		}
		switch (walker.tick()) {
			case DONE -> {
				return true;
			}
			case FAIL -> {
				if (reusing) newMine();
				else bot.stop("굴 길이 막혀서 못 지나가요");
			}
			default -> { }
		}
		return false;
	}

	/** 원래 자리로. 걸어서 안 되면 파면서 감 */
	private boolean backTo(P p) {
		if (!going) {
			going = true;
			walker.go(Goal.near(p, 1), soft, digBack, 1, digBack ? 20000 : 8000, null);
		}
		switch (walker.tick()) {
			case DONE -> {
				return true;
			}
			case FAIL -> {
				if (!digBack) {
					digBack = true;
					going = false;
				} else {
					// 못 돌아가면 지금 자리에서 이어서 팜
					if (tunnel != null) tunnel.restart(bot.here());
					return true;
				}
			}
			default -> { }
		}
		return false;
	}

	/** 어두운 동굴에는 몬스터가 있으니 조금 돌더라도 돌 속으로 파고 감 */
	private PathSearch.Cost caves() {
		PathSearch.Cost seen = bot.avoid();
		Set<P> own = new HashSet<>(trail.toFace());
		return (x, y, z) -> {
			double c = seen == null ? 0 : seen.at(x, y, z);
			if (cave(own, x, y, z)) c += 5;
			for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (cave(own, x + d[0], y, z + d[1])) c += 1.5;
			return c;
		};
	}

	private boolean cave(Set<P> own, int x, int y, int z) {
		return bot.grid.open(x, y, z) && !own.contains(new P(x, y, z))
				&& bot.level().getBrightness(LightLayer.SKY, new net.minecraft.core.BlockPos(x, y, z)) == 0;
	}

	private void fullInventory() {
		if (!ChestRun.ready(bot)) {
			leave(ChestRun.fullMessage());
			return;
		}
		depositStart = bot.inv.count(ore::is);
		to(Step.OUT);
	}

	// ───────── 횃불과 돌 버리기 ─────────

	/** 어두운 곳에 횃불 놓기. 놓는 중이면 true */
	private boolean torch(P here) {
		if (torchTimer > 0) torchTimer--;
		if (!torching) {
			if (!Config.torch || torchTimer > 0 || !(step == Step.DESCEND || step == Step.TUNNEL || step == Step.VEIN || step == Step.BACK)) return false;
			if (!bot.player().onGround() || bot.level().getBrightness(LightLayer.BLOCK, bot.player().blockPosition()) > 2) return false;
			P floor = here.add(0, -1, 0);
			if (!bot.grid.state(here).isAir() || (bot.grid.at(floor) & (Grid.FLOOR | Grid.FALLS)) != Grid.FLOOR) return false;
			if (bot.inv.count(Inv::isTorch) == 0) return false;
			torching = true;
			torchTimer = 40;
			return true;
		}
		int t = bot.inv.find(Inv::isTorch);
		if (t < 0 || torchTimer == 0) {
			torching = false;
			torchTimer = 100;
			return false;
		}
		if (!bot.inv.hold(t)) return true;
		if (bot.hands.click(here.add(0, -1, 0), new Vec3(here.x() + 0.5, here.y(), here.z() + 0.5), Direction.UP)) {
			torching = false;
			torchTimer = 40;
		}
		return true;
	}

	/** 인벤이 거의 찼으면 지나온 쪽으로 돌을 던져 버림. 버리는 중이면 true */
	private boolean dump(P here) {
		if (ore == Ore.STONE) return false;
		if (!dumping) {
			// 상자가 없으면 멈추는 것보다 돌을 버리고 계속 캐는 게 나음
			if (!Config.dropJunk && ChestRun.ready(bot) || bot.inv.freeSlots() > 3 || bot.inv.junkSlot() < 0 || !bot.player().onGround()) return false;
			dumping = true;
			dumpTimer = 0;
		}
		int s = bot.inv.junkSlot();
		if (s < 0 || ++dumpTimer > 300) {
			dumping = false;
			return false;
		}
		List<P> cells = trail.toFace();
		P back = cells.size() > 1 ? cells.get(cells.size() - 2) : here.add(1, 0, 0);
		// 뒤쪽 위로 던져야 멀리 가서 다시 안 주워짐
		if (bot.look.at(new Vec3(back.x() + 0.5, here.y() + 1.8, back.z() + 0.5)) && !bot.inv.busy()) bot.inv.drop(s);
		return true;
	}

	// ───────── 내려가기 ─────────

	private void descend(P here) {
		if (here.y() <= targetY && bot.player().onGround()) {
			for (P c : trail.toFace()) stairs.add(c.add(0, -1, 0));
			// 광물 위치를 알면 가지는 필요 없음
			tunnel = new Tunnel(firm, here, dir, map == null ? BRANCH : 0);
			to(Step.TUNNEL);
			return;
		}
		if (!going) {
			going = true;
			int next = Math.max(targetY, here.y() - 12);
			walker.go(Tunnel.down(next), firm, true, 1, 20000, Tunnel.straight(here, dir));
		}
		switch (walker.tick()) {
			case DONE -> going = false;
			case FAIL -> {
				if (!walker.noTool) leave("내려갈 안전한 길이 없어요. 다른 곳에서 시작해 주세요");
			}
			default -> { }
		}
	}

	// ───────── 가지치기 ─────────

	private void dig(P here) {
		if (!going) {
			if (tunnel.goingBack()) {
				to(Step.BACK);
				return;
			}
			P n = tunnel.next(here);
			if (n == null) {
				detour = 0;
				to(Step.DETOUR);
				return;
			}
			if (tunnel.goingBack()) {
				to(Step.BACK);
				return;
			}
			going = true;
			walker.follow(List.of(here, n), firm, true);
		}
		switch (walker.tick()) {
			case DONE -> going = false;
			case FAIL -> {
				if (walker.noTool) return;
				if (tunnel.blocked()) {
					to(Step.BACK);
				} else {
					detour = 0;
					to(Step.DETOUR);
				}
			}
			default -> { }
		}
	}

	private void detour(P here) {
		if (!going) {
			if (detour >= 3) {
				if (tunnel.turn(here)) {
					to(Step.TUNNEL);
				} else {
					leave("더 팔 수 있는 안전한 곳이 없어요");
				}
				return;
			}
			going = true;
			int k = 4 + 3 * detour++;
			int[] d = Tunnel.DIRS[tunnel.dir()];
			walker.go(Goal.near(here.add(d[0] * k, 0, d[1] * k), 1.5), firm, true, 1, 4000, null);
		}
		switch (walker.tick()) {
			case DONE -> {
				tunnel.restart(bot.here());
				to(Step.TUNNEL);
			}
			case FAIL -> going = false;
			default -> { }
		}
	}

	// ───────── 광맥 ─────────

	/** 지금 굴에서 드러나 있고 안전하게 캘 수 있는 가장 가까운 광물 */
	private P exposedOre(P here) {
		P other = null;
		for (P o : Sight.exposed(bot.grid, here.add(0, 1, 0), 6, p -> wanted(bot.grid.state(p)))) {
			if (!usable(o)) continue;
			if (ore.is(bot.grid.state(o))) return o;
			if (other == null) other = o;
		}
		return other;
	}

	private boolean wanted(BlockState s) {
		if (ore.is(s)) return true;
		if (!Config.otherOres) return false;
		for (Ore o : Ore.values()) if (o.is(s)) return bot.inv.toolFor(s) >= 0;
		return false;
	}

	private boolean wanted(ItemStack s) {
		if (ore.is(s)) return true;
		if (!Config.otherOres) return false;
		for (Ore o : Ore.values()) if (o.is(s)) return true;
		return false;
	}

	private boolean usable(P o) {
		return !skip.contains(o) && soft.safeDig(o.x(), o.y(), o.z());
	}

	/** 다음에 캘 광물: 드러난 것 먼저, 없으면 위치를 아는 것 중 가까운 것 */
	private P nextOre(P here) {
		P seen = exposedOre(here);
		return seen != null || map == null ? seen : map.nearest(here, this::usable);
	}

	private void vein(P here) {
		if (vein == null || !wanted(bot.grid.state(vein))) {
			if (vein != null) minedAny = true;
			vein = nextOre(here);
			// 멀리 가기 전에 떨어진 것부터 주움
			if (minedAny && vein != null && vein.dist(here) > 4.5) vein = null;
			going = false;
			walker.stop();
			if (vein == null) {
				pickup.reset();
				if (minedAny) to(Step.PICKUP);
				else if (map != null) goOn(here);
				else to(Step.SPOT);
				minedAny = false;
				return;
			}
		}
		if (!soft.safeDig(vein.x(), vein.y(), vein.z())) {
			skip.add(vein);
			vein = null;
			return;
		}
		boolean below = vein.equals(here.add(0, -1, 0));
		if (!walker.active() && !below && bot.hands.visible(vein) != null) {
			switch (bot.hands.dig(vein)) {
				case FAIL -> skip.add(vein);
				case NO_TOOL -> {
					toolGone();
					return;
				}
				default -> { }
			}
			if (skip.contains(vein)) vein = null;
			return;
		}
		if (!going) {
			going = true;
			P v = vein;
			boolean far = v.dist(here) > 6;
			// 멀면 굴을 파고 가는 거라 지나온 길 바닥도 지킴
			walker.go(Goal.tunnelTo(bot.grid, v, 4.2), far ? firm : soft, true, 1, far ? 30000 : 4000, far ? caves() : null);
		}
		switch (walker.tick()) {
			case FAIL -> {
				skip.add(vein);
				vein = null;
			}
			case DONE -> {
				if (bot.hands.visible(vein) == null) {
					skip.add(vein);
					vein = null;
				}
			}
			default -> { }
		}
	}
}
