package dev.nogadabot;

import java.util.HashSet;
import java.util.Set;

import dev.nogadabot.core.Goal;
import dev.nogadabot.core.Grid;
import dev.nogadabot.core.P;

import net.minecraft.world.item.ItemStack;

/** 근처에 자란 사탕수수나 대나무를 밑동만 남기고 캠 */
final class PlantTask implements Task {
	private static final int RADIUS = 72;

	private final Bot bot;
	private final int total;
	/** sugar_cane이나 bamboo. null이면 둘 다 */
	private final String only;
	private final int startCount;
	private final Walker walker;
	private final Pickup pickup;
	private final Set<P> skip = new HashSet<>();
	private P target;
	private boolean going;
	private boolean picking;
	private int cut;

	PlantTask(Bot bot, int total, String only) {
		this.bot = bot;
		this.total = total;
		this.only = only;
		this.walker = new Walker(bot);
		this.pickup = new Pickup(bot, s -> plant(Inv.id(s)), false);
		this.startCount = count();
	}

	private boolean plant(String id) {
		return only != null ? id.equals(only) : id.equals("sugar_cane") || id.equals("bamboo");
	}

	private int count() {
		return bot.inv.count(s -> plant(Inv.id(s)));
	}

	@Override
	public void tick() {
		if (picking) {
			if (!pickup.tick()) return;
			picking = false;
			cut = 0;
		}
		if (total > 0 && done() >= total) {
			bot.complete("작물 구하기 끝! " + done() + "개");
			return;
		}
		if (bot.inv.freeSlots() == 0) {
			bot.giveUp("인벤이 꽉 찼어요");
			return;
		}
		if (target != null && !plant(McGrid.name(bot.grid.state(target)))) {
			cut++;
			target = null;
			going = false;
			walker.stop();
		}
		if (target == null) {
			target = next();
			if (target == null || cut >= 8 || total > 0 && done() + cut >= total && cut > 0) {
				if (cut > 0) {
					target = null;
					picking = true;
					pickup.reset();
				} else {
					bot.giveUp("근처에 자란 " + (only == null ? "사탕수수나 대나무" : Recipes.label(only)) + "가 없어요");
				}
				return;
			}
		}
		if (!walker.active() && bot.hands.visible(target) != null) {
			boolean soft = bot.grid.state(target).getCollisionShape(bot.level(), Placer.pos(target)).isEmpty();
			Hands.Result r = soft ? bot.hands.harvest(target) : bot.hands.dig(target);
			if (r == Hands.Result.FAIL || r == Hands.Result.NO_TOOL) skipIt();
			return;
		}
		if (!going) {
			going = true;
			walker.go(Goal.reach(bot.grid, target, 4), bot.grid, false, 3, 20000, bot.avoid());
		}
		switch (walker.tick()) {
			case FAIL -> skipIt();
			case DONE -> {
				if (bot.hands.visible(target) == null) skipIt();
				going = false;
			}
			default -> { }
		}
	}

	private void skipIt() {
		skip.add(target);
		target = null;
		going = false;
		walker.stop();
	}

	/** 가장 가까운 두 번째 마디. 밑동은 남겨서 다시 자람 */
	private P next() {
		P me = bot.here();
		P best = null;
		double bestD = 1e9;
		for (int x = me.x() - RADIUS; x <= me.x() + RADIUS; x++) {
			for (int z = me.z() - RADIUS; z <= me.z() + RADIUS; z++) {
				double flat = Math.hypot(x - me.x(), z - me.z());
				if (flat >= bestD) continue;
				if ((bot.grid.at(x, me.y(), z) & Grid.UNLOADED) != 0) continue;
				for (int y = me.y() - 14; y <= me.y() + 14; y++) {
					P p = new P(x, y, z);
					if (!plant(McGrid.name(bot.grid.state(p))) || !plant(McGrid.name(bot.grid.state(p.add(0, -1, 0))))) continue;
					if (plant(McGrid.name(bot.grid.state(p.add(0, -2, 0)))) || skip.contains(p)) break;
					double d = flat + Math.abs(y - me.y());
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

	@Override
	public int done() {
		return Math.max(0, count() - startCount);
	}

	@Override
	public int total() {
		return total;
	}

	@Override
	public String title() {
		return "작물 구하기";
	}

	@Override
	public String status() {
		return picking ? "줍는 중" : walker.active() ? "다음 자리로 가는 중" : "캐는 중";
	}

	@Override
	public ItemStack icon() {
		return Job.item(only == null ? "sugar_cane" : only);
	}

	@Override
	public void resume() {
		going = false;
		walker.stop();
		pickup.reset();
	}

	@Override
	public void leave(String reason) {
		GoTask.homeOrStop(bot, reason);
	}
}
