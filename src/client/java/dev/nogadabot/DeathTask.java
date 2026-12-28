package dev.nogadabot;

import java.util.List;

import dev.nogadabot.core.Goal;
import dev.nogadabot.core.P;

import net.minecraft.world.item.ItemStack;

/** 죽은 곳으로 가서 떨어진 물건 줍기. 판 굴 안이면 그 굴로 내려감 */
final class DeathTask implements Task {
	private enum Step { ENTRANCE, ROUTE, NEAR, PICKUP }

	private final Bot bot;
	private final P spot;
	private final Walker walker;
	private final Pickup pickup;
	private List<P> route;
	private Step step;
	private boolean going;
	private boolean dig;
	private boolean second;

	DeathTask(Bot bot, P spot) {
		this.bot = bot;
		this.spot = spot;
		this.walker = new Walker(bot);
		walker.canBuild = true;
		this.pickup = new Pickup(bot, s -> true, false);
		this.pickup.radius = 14;
		Mines.Mine mine = Mines.through(bot.dimension(), spot, 10);
		if (mine != null && bot.here().dist(spot) > 16) {
			int best = 0;
			for (int i = 0; i < mine.trail().size(); i++) {
				if (mine.trail().get(i).dist(spot) < mine.trail().get(best).dist(spot)) best = i;
			}
			route = mine.trail().subList(0, best + 1);
			step = Step.ENTRANCE;
		} else {
			step = Step.NEAR;
		}
	}

	private void to(Step s) {
		step = s;
		going = false;
		walker.stop();
	}

	@Override
	public void tick() {
		if (!going) {
			going = true;
			switch (step) {
				case ENTRANCE -> walker.go(Goal.near(route.get(0), 1), bot.grid, false, 3, 60000, bot.avoid());
				case ROUTE -> walker.follow(route, bot.grid, true);
				case NEAR -> walker.go(Goal.near(spot, 1.5), bot.grid, dig, dig ? 1 : 3, dig ? 20000 : 60000, bot.avoid());
				case PICKUP -> pickup.reset();
			}
		}
		if (step == Step.PICKUP) {
			if (!pickup.tick()) return;
			// 흩어져서 놓친 게 있을 수 있으니 한 번 더 둘러봄
			if (second) {
				bot.finish("죽은 곳에서 물건을 주웠어요");
			} else {
				second = true;
				pickup.again();
			}
			return;
		}
		switch (walker.tick()) {
			case DONE -> to(Step.values()[step.ordinal() + 1]);
			case FAIL -> {
				if (step == Step.NEAR && !dig && bot.here().dist(spot) < 40) {
					dig = true;
					going = false;
				} else {
					bot.stop("죽은 곳까지 길을 못 찾았어요 (" + spot + ")" + walker.hint());
				}
			}
			default -> { }
		}
	}

	@Override
	public String title() {
		return "죽은 곳으로";
	}

	@Override
	public String status() {
		return step == Step.PICKUP ? "물건 줍는 중" : "이동 중 (" + (int) Math.round(bot.here().dist(spot)) + "칸 남음)";
	}

	@Override
	public ItemStack icon() {
		return Job.item("skeleton_skull");
	}

	@Override
	public void resume() {
		going = false;
		pickup.reset();
	}

	@Override
	public void leave(String reason) {
		GoTask.homeOrStop(bot, reason);
	}
}
