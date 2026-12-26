package dev.nogadabot;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

import dev.nogadabot.core.Goal;
import dev.nogadabot.core.Grid;
import dev.nogadabot.core.P;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

/** 근처에 떨어진 아이템 줍기 */
final class Pickup {
	private final Bot bot;
	private final Predicate<ItemStack> what;
	private final boolean dig;
	private final Walker walker;
	private final Set<Integer> skip = new HashSet<>();
	private int target = -1;
	private int timer;
	private int settle = 12;
	double radius = 9;
	Grid grid;

	Pickup(Bot bot, Predicate<ItemStack> what, boolean dig) {
		this.bot = bot;
		this.what = what;
		this.dig = dig;
		this.walker = new Walker(bot);
	}

	void reset() {
		target = -1;
		settle = 12;
		walker.stop();
	}

	/** 못 주워서 건너뛴 것까지 처음부터 다시 */
	void again() {
		reset();
		skip.clear();
	}

	/** 다 주웠으면 true */
	boolean tick() {
		if (settle > 0) {
			settle--;
			return false;
		}
		if (target >= 0) {
			Entity e = bot.level().getEntity(target);
			if (!(e instanceof ItemEntity) || !e.isAlive() || ++timer > 160) {
				if (e != null && e.isAlive()) skip.add(target);
				target = -1;
				walker.stop();
				return false;
			}
			Walker.State s = walker.tick();
			if (s == Walker.State.FAIL) {
				skip.add(target);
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
		ItemEntity best = null;
		double bestD = radius * radius;
		for (Entity e : bot.level().entitiesForRendering()) {
			if (!(e instanceof ItemEntity item) || skip.contains(e.getId()) || !e.isAlive() || !what.test(item.getItem())) continue;
			double d = e.distanceToSqr(bot.player());
			if (d < bestD) {
				bestD = d;
				best = item;
			}
		}
		if (best == null) return true;
		target = best.getId();
		timer = 0;
		P at = new P((int) Math.floor(best.getX()), (int) Math.floor(best.getY() + 0.1), (int) Math.floor(best.getZ()));
		Goal goal = new Goal() {
			@Override
			public boolean done(int x, int y, int z) {
				return Math.abs(x - at.x()) + Math.abs(z - at.z()) <= 1 && at.y() >= y - 1 && at.y() <= y + 1;
			}

			@Override
			public double left(int x, int y, int z) {
				return Math.max(0, Goal.octile(x - at.x(), z - at.z()) - 1);
			}
		};
		walker.go(goal, grid != null ? grid : bot.grid, dig, dig ? 1 : 3, 2500, null);
		return false;
	}
}
