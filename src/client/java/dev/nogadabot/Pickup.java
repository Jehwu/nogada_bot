package dev.nogadabot;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

import dev.nogadabot.core.Goal;
import dev.nogadabot.core.Grid;
import dev.nogadabot.core.P;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** 근처에 떨어진 아이템 줍기 */
final class Pickup {
	private final Bot bot;
	private final Predicate<ItemStack> what;
	private final boolean dig;
	private final Walker walker;
	/** 못 주운 것과 그때 있던 자리. 떨어지거나 밀려서 자리가 바뀌면 다시 주우러 감 */
	private final Map<Integer, Vec3> skip = new HashMap<>();
	private int target = -1;
	private int timer;
	private int settle = 12;
	/** 떨어지는 중인 걸 기다린 틱 */
	private int falling;
	double radius = 9;
	/** 하나를 주우러 가는 데 쓰는 최대 틱 */
	int patience = 160;
	Grid grid;
	/** 한 번에 뛰어내려도 되는 높이 */
	int drop;

	Pickup(Bot bot, Predicate<ItemStack> what, boolean dig) {
		this.bot = bot;
		this.what = what;
		this.dig = dig;
		this.walker = new Walker(bot);
		this.drop = dig ? 1 : 3;
	}

	void reset() {
		target = -1;
		settle = 12;
		falling = 0;
		walker.stop();
	}

	/** 못 주워서 건너뛴 것까지 처음부터 다시 */
	void again() {
		reset();
		skip.clear();
	}

	private boolean skipped(Entity e) {
		Vec3 at = skip.get(e.getId());
		return at != null && at.distanceToSqr(e.position()) < 0.5;
	}

	private static boolean settled(Entity e) {
		return e.onGround() || e.isInWater();
	}

	private boolean wanted(Entity e) {
		return e instanceof ItemEntity item && e.isAlive() && what.test(item.getItem()) && !skipped(e) && e.distanceToSqr(bot.player()) < radius * radius;
	}

	/** 아직 안 주운 게 근처에 있는지 */
	boolean near() {
		for (Entity e : bot.level().entitiesForRendering()) if (wanted(e)) return true;
		return false;
	}

	/** 다 주웠으면 true */
	boolean tick() {
		if (settle > 0) {
			settle--;
			return false;
		}
		if (target >= 0) {
			Entity e = bot.level().getEntity(target);
			if (!(e instanceof ItemEntity) || !e.isAlive() || ++timer > patience) {
				if (e != null && e.isAlive()) skip.put(target, e.position());
				target = -1;
				walker.stop();
				return false;
			}
			Walker.State s = walker.tick();
			if (s == Walker.State.FAIL) {
				skip.put(target, e.position());
				target = -1;
			} else if (s == Walker.State.DONE) {
				// 바로 옆까지 왔는데 안 주워지면 조금 더 다가감
				double dx = e.getX() - bot.player().getX();
				double dz = e.getZ() - bot.player().getZ();
				if (dx * dx + dz * dz > 0.5 && bot.look.walkTo(e.getX(), e.getZ()) < 40) {
					P ahead = new P((int) Math.floor(e.getX()), bot.here().y(), (int) Math.floor(e.getZ()));
					if (bot.grid.stand(ahead.x(), ahead.y(), ahead.z())) bot.input.forward = true;
				}
				timer += 3;
			}
			return false;
		}
		Entity best = null;
		double bestD = radius * radius;
		boolean air = false;
		for (Entity e : bot.level().entitiesForRendering()) {
			if (!wanted(e)) continue;
			// 아직 떨어지는 중이면 땅에 닿을 때까지 기다림
			if (!settled(e) && falling < 60) {
				air = true;
				continue;
			}
			double d = e.distanceToSqr(bot.player());
			if (d < bestD) {
				bestD = d;
				best = e;
			}
		}
		if (best == null) {
			if (air) falling++;
			return !air;
		}
		target = best.getId();
		timer = 0;
		double ix = best.getX();
		double iy = best.getY();
		double iz = best.getZ();
		Goal goal = new Goal() {
			@Override
			public boolean done(int x, int y, int z) {
				// 바닐라에서 주워지는 거리: 옆으로 1칸, 발밑으로 반 칸, 머리 위로 반 칸
				return Math.abs(x + 0.5 - ix) <= 1.05 && Math.abs(z + 0.5 - iz) <= 1.05 && iy + 0.25 > y - 0.4 && iy < y + 2.2;
			}

			@Override
			public double left(int x, int y, int z) {
				return Math.max(0, Goal.octile(x - (int) Math.floor(ix), z - (int) Math.floor(iz)) - 2);
			}
		};
		walker.go(goal, grid != null ? grid : bot.grid, dig, drop, 2500, null);
		return false;
	}
}
