package dev.nogadabot;

import java.util.HashSet;
import java.util.Set;

import dev.nogadabot.core.Goal;
import dev.nogadabot.core.Grid;
import dev.nogadabot.core.P;
import dev.nogadabot.core.Tunnel;

import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

/** 조약돌 모으기: 땅속으로 내려가서 폭 5칸, 높이 3칸 방을 앞으로 넓혀 감. 전에 판 방이 있으면 거기서 이어서 */
final class StoneTask implements Task {
	private enum Step { OLD, DOWN, HALL, PICKUP, UP, CHEST, BACK }

	private static final int DEPTH = 10;
	private static final int[][] DIRS = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};

	private final Bot bot;
	private final int total;
	private final int startCount;
	private final Walker walker;
	private final Pickup pickup;
	private final ChestRun chest;
	private final Set<P> skip = new HashSet<>();
	private Step step = Step.DOWN;
	private P entrance;
	private P stand;
	private int dir;
	private int targetY;
	private int turns;
	private int slices;
	private int torchTimer;
	private boolean going;
	private boolean digUp;
	private boolean finishing;
	private int deposited;
	private int depositStart;
	private P now;

	StoneTask(Bot bot, int total) {
		this.bot = bot;
		this.total = total;
		this.startCount = count();
		this.walker = new Walker(bot);
		this.pickup = new Pickup(bot, s -> Inv.id(s).equals("cobblestone"), false);
		this.pickup.radius = 5;
		this.pickup.patience = 60;
		this.chest = new ChestRun(bot, s -> Inv.id(s).endsWith("_pickaxe"), true);
		this.entrance = bot.here();
		this.targetY = Math.max(bot.level().getMinY() + 8, entrance.y() - DEPTH);
		double yaw = Math.toRadians(bot.player().getYRot());
		double fx = -Math.sin(yaw);
		double fz = Math.cos(yaw);
		this.dir = Math.abs(fx) > Math.abs(fz) ? (fx > 0 ? 0 : 2) : (fz > 0 ? 1 : 3);
		recall();
	}

	// ───────── 전에 판 방 기억 ─────────

	private void recall() {
		String m = Config.memo("quarry");
		if (m == null) return;
		try {
			String[] s = m.split(";");
			P at = new P(Integer.parseInt(s[1]), Integer.parseInt(s[2]), Integer.parseInt(s[3]));
			if (!s[0].equals(bot.dimension()) || at.flatDist(entrance) > 120) return;
			stand = at;
			dir = Integer.parseInt(s[4]);
			entrance = new P(Integer.parseInt(s[5]), Integer.parseInt(s[6]), Integer.parseInt(s[7]));
			step = Step.OLD;
		} catch (RuntimeException e) {
			// 기억이 깨졌으면 새로 팜
		}
	}

	private void remember() {
		if (stand == null) return;
		Config.setMemo("quarry", bot.dimension() + ";" + stand.x() + ";" + stand.y() + ";" + stand.z() + ";" + dir + ";" + entrance.x() + ";" + entrance.y() + ";" + entrance.z());
	}

	@Override
	public void closed() {
		if (step == Step.HALL || step == Step.PICKUP) remember();
	}

	private int count() {
		return bot.inv.count(s -> Inv.id(s).equals("cobblestone"));
	}

	@Override
	public int done() {
		return Math.max(0, deposited + count() - startCount);
	}

	@Override
	public int total() {
		return total;
	}

	@Override
	public String title() {
		return "조약돌 채굴";
	}

	@Override
	public ItemStack icon() {
		return Job.item("cobblestone");
	}

	@Override
	public String status() {
		return switch (step) {
			case OLD, BACK -> "전에 판 방으로 가는 중";
			case DOWN -> "땅속으로 내려가는 중 (Y " + bot.here().y() + " → " + targetY + ")";
			case HALL -> "돌 캐는 중";
			case PICKUP -> "줍는 중";
			case UP -> "나가는 중";
			case CHEST -> chest.status();
		};
	}

	@Override
	public void resume() {
		going = false;
		now = null;
		walker.stop();
		pickup.reset();
		if (step == Step.CHEST) chest.resume();
	}

	private void to(Step s) {
		step = s;
		going = false;
		now = null;
		walker.stop();
		if (s == Step.PICKUP) pickup.reset();
	}

	@Override
	public void leave(String reason) {
		remember();
		GoTask.homeOrStop(bot, reason);
	}

	@Override
	public void tick() {
		if (torchTimer > 0) torchTimer--;
		switch (step) {
			case OLD, BACK -> {
				if (!going) {
					going = true;
					walker.canBuild = true;
					walker.canTunnel = false;
					walker.go(Goal.near(stand, 1), bot.grid, false, 3, 60000, bot.avoid());
				}
				switch (walker.tick()) {
					case DONE -> to(Step.HALL);
					case FAIL -> {
						Config.setMemo("quarry", null);
						entrance = bot.here();
						stand = null;
						targetY = Math.max(bot.level().getMinY() + 8, entrance.y() - DEPTH);
						to(Step.DOWN);
					}
					default -> { }
				}
			}
			case DOWN -> down();
			case HALL -> hall();
			case PICKUP -> {
				if (pickup.tick()) to(Step.HALL);
			}
			case UP -> up();
			case CHEST -> {
				switch (chest.tick()) {
					case DONE -> {
						deposited += depositStart - count();
						to(Step.BACK);
					}
					case FAIL -> bot.giveUp(chest.problem);
					default -> { }
				}
			}
		}
	}

	private void down() {
		P here = bot.here();
		if (here.y() <= targetY && bot.player().onGround()) {
			stand = here;
			to(Step.HALL);
			return;
		}
		if (torch(here)) return;
		if (!going) {
			going = true;
			walker.canBuild = false;
			walker.go(Tunnel.down(Math.max(targetY, here.y() - 12)), bot.grid, true, 1, 20000, Tunnel.straight(here, dir));
		}
		switch (walker.tick()) {
			case DONE -> going = false;
			case FAIL -> {
				if (walker.noTool) {
					leave("쓸 수 있는 곡괭이가 없어요");
				} else if (++turns < 4) {
					dir = (dir + 1) % 4;
					going = false;
				} else {
					bot.giveUp("땅속으로 내려갈 안전한 길이 없어요");
				}
			}
			default -> { }
		}
	}

	/** 앞줄(폭 5, 높이 3)에서 다음에 캘 칸. 가운데부터 */
	private P next(P front) {
		int sx = DIRS[dir][1];
		int sz = DIRS[dir][0];
		for (int side : new int[] {0, 1, -1, 2, -2}) {
			for (int y : new int[] {1, 0, 2}) {
				P p = front.add(sx * side, y, sz * side);
				if (skip.contains(p) || (bot.grid.at(p) & Grid.OPEN) != 0 || !bot.grid.safeDig(p.x(), p.y(), p.z())) continue;
				return p;
			}
		}
		return null;
	}

	private void hall() {
		if (total > 0 && done() >= total) {
			finishing = true;
			remember();
			digUp = false;
			to(Step.UP);
			return;
		}
		if (bot.inv.freeSlots() <= 1) {
			if (!ChestRun.ready(bot)) {
				bot.giveUp(ChestRun.fullMessage());
				return;
			}
			finishing = false;
			remember();
			to(Step.UP);
			return;
		}
		P here = bot.here();
		if (walker.active()) {
			switch (walker.tick()) {
				case FAIL -> turn();
				case DONE -> stand = bot.here();
				default -> {
					return;
				}
			}
		}
		if (torch(here)) return;
		if (now != null) {
			if ((bot.grid.at(now) & Grid.OPEN) != 0) {
				now = null;
			} else {
				switch (bot.hands.dig(now)) {
					case FAIL -> {
						skip.add(now);
						now = null;
					}
					case NO_TOOL -> leave("쓸 수 있는 곡괭이가 없어요");
					default -> { }
				}
				return;
			}
		}
		P front = stand.add(DIRS[dir][0], 0, DIRS[dir][1]);
		now = next(front);
		if (now != null) return;
		// 한 줄을 다 팠으면 앞으로
		if (++slices % 3 == 0 && pickup.near()) {
			to(Step.PICKUP);
			return;
		}
		if (!bot.grid.stand(front.x(), front.y(), front.z()) || (bot.grid.at(front) & Grid.WATER) != 0) {
			turn();
			return;
		}
		turns = 0;
		stand = front;
		walker.canBuild = false;
		walker.go(Goal.at(front), bot.grid, false, 1, 400, null);
	}

	/** 물, 용암, 동굴에 막히면 옆으로 */
	private void turn() {
		walker.stop();
		dir = (dir + 1) % 4;
		skip.clear();
		stand = bot.here();
		if (++turns > 4) {
			// 사방이 막혔으면 다른 데서 새로
			Config.setMemo("quarry", null);
			if (turns > 12) {
				bot.giveUp("돌을 캘 만한 데가 없어요");
				return;
			}
			targetY = Math.max(bot.level().getMinY() + 8, stand.y() - 6);
			to(Step.DOWN);
		}
	}

	private void up() {
		if (!going) {
			going = true;
			walker.canBuild = true;
			walker.canTunnel = true;
			walker.go(Goal.near(entrance, 2), bot.grid, digUp, digUp ? 1 : 3, 60000, null);
		}
		switch (walker.tick()) {
			case DONE -> out();
			case FAIL -> {
				if (!digUp) {
					digUp = true;
					going = false;
				} else {
					out();
				}
			}
			default -> { }
		}
	}

	private void out() {
		if (finishing) {
			bot.complete("채굴 끝! 조약돌 " + done() + "개");
			return;
		}
		depositStart = count();
		chest.begin();
		to(Step.CHEST);
	}

	/** 어두우면 발밑에 횃불. 놓는 중이면 true */
	private boolean torch(P here) {
		if (!Config.torch || torchTimer > 0 || walker.active() && step == Step.HALL || !bot.player().onGround()) return false;
		if (bot.level().getBrightness(LightLayer.BLOCK, bot.player().blockPosition()) > 2) return false;
		int t = bot.inv.find(Inv::isTorch);
		if (t < 0 || !bot.grid.state(here).isAir() || (bot.grid.at(here.add(0, -1, 0)) & (Grid.FLOOR | Grid.FALLS)) != Grid.FLOOR) return false;
		if (!bot.inv.hold(t)) return true;
		if (bot.hands.click(here.add(0, -1, 0), new Vec3(here.x() + 0.5, here.y(), here.z() + 0.5), Direction.UP)) torchTimer = 60;
		return true;
	}
}
