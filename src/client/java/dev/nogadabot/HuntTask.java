package dev.nogadabot;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import dev.nogadabot.core.Goal;
import dev.nogadabot.core.P;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** 사냥: 제자리에서 손이 닿는 몬스터만 쿨타임 맞춰 때림 (몬스터 타워용) */
final class HuntTask implements Task {
	private final Bot bot;
	private final int total;
	private final P spot;
	private final Walker walker;
	/** 때린 몬스터와 때린 시각. 곧 죽으면 잡은 것으로 셈 */
	private final Map<Integer, Integer> hit = new HashMap<>();
	private int clock;
	private int killed;
	private boolean back;

	HuntTask(Bot bot, int total) {
		this.bot = bot;
		this.total = total;
		this.spot = bot.here();
		this.walker = new Walker(bot);
	}

	@Override
	public boolean holdsGround() {
		return true;
	}

	@Override
	public int done() {
		return killed;
	}

	@Override
	public int total() {
		return total;
	}

	@Override
	public String title() {
		return "사냥";
	}

	@Override
	public String status() {
		return back ? "자리로 돌아가는 중" : hit.isEmpty() ? "몬스터 기다리는 중" : "몬스터 잡는 중";
	}

	@Override
	public ItemStack icon() {
		return Job.item("iron_sword");
	}

	@Override
	public void resume() {
		back = false;
		walker.stop();
	}

	@Override
	public void leave(String reason) {
		GoTask.homeOrStop(bot, reason);
	}

	@Override
	public void tick() {
		clock++;
		Iterator<Map.Entry<Integer, Integer>> it = hit.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Integer, Integer> h = it.next();
			Entity e = bot.level().getEntity(h.getKey());
			if (e == null || e instanceof LivingEntity l && l.isDeadOrDying()) {
				killed++;
				it.remove();
			} else if (clock - h.getValue() > 60) {
				it.remove();
			}
		}
		if (total > 0 && killed >= total) {
			bot.complete("사냥 끝! " + killed + "마리");
			return;
		}
		if (bot.here().dist(spot) > 1.6) {
			if (!back) {
				back = true;
				walker.go(Goal.near(spot, 0.5), bot.grid, false, 3, 4000, null);
			}
			if (walker.tick() == Walker.State.FAIL) bot.giveUp("자리로 못 돌아가요");
			return;
		}
		back = false;

		Entity best = null;
		double bestD = bot.player().entityInteractionRange() + 0.6;
		for (Entity e : bot.level().entitiesForRendering()) {
			if (!(e instanceof Enemy) || !(e instanceof LivingEntity l) || l.isDeadOrDying()) continue;
			if (Survival.isPeaceful(e)) continue;
			double d = Math.sqrt(e.getBoundingBox().distanceToSqr(bot.player().getEyePosition()));
			if (d < bestD && canHit(e) != null) {
				bestD = d;
				best = e;
			}
		}
		if (best == null) return;
		int w = bot.inv.weapon(best);
		if (w >= 0 && !bot.inv.hold(w)) return;
		bot.look.at(canHit(best));
		if (!bot.hands.attack(best)) return;
		// 휩쓸기로 옆에 있는 것도 같이 맞음
		var swept = best.getBoundingBox().inflate(1, 0.25, 1);
		for (Entity e : bot.level().entitiesForRendering()) {
			if (e instanceof Enemy && e.isAlive() && !Survival.isPeaceful(e) && e.getBoundingBox().intersects(swept)) hit.put(e.getId(), clock);
		}
	}

	/** 눈에서 막히지 않고 보이는 몸의 한 점. 타워 틈새로 발만 보이는 경우도 있어서 여러 높이를 봄 */
	private Vec3 canHit(Entity e) {
		var box = e.getBoundingBox();
		Vec3 c = box.getCenter();
		for (double k : new double[] {0.5, 0.15, 0.85}) {
			Vec3 at = new Vec3(c.x, box.minY + (box.maxY - box.minY) * k, c.z);
			if (bot.hands.clear(at)) return at;
		}
		return null;
	}
}
