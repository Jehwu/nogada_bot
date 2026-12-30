package dev.nogadabot;

import dev.nogadabot.core.Goal;
import dev.nogadabot.core.P;

import net.minecraft.client.player.LocalPlayer;

/** 상자까지 걸어가서 엶 */
final class Opener {
	enum Result { WORKING, DONE, FAIL }

	private final Bot bot;
	private final Walker walker;
	private P chest;
	private boolean started;
	private boolean there;
	private boolean closer;
	private int tries;
	private int wait;
	private int settle;
	String problem = "";

	Opener(Bot bot) {
		this.bot = bot;
		this.walker = new Walker(bot);
	}

	void onPlace(java.util.function.Consumer<P> what) {
		walker.onPlace = what;
	}

	void go(P chest) {
		this.chest = chest;
		walker.stop();
		started = there = closer = false;
		tries = wait = settle = 0;
	}

	boolean walking() {
		return !there;
	}

	/** 다 열려서 안에 든 게 보이면 DONE */
	Result tick() {
		LocalPlayer p = bot.player();
		if (!there) {
			if (!started) {
				started = true;
				walker.canBuild = true;
				// 못 열었으면 더 바짝 붙어서 다시
				walker.go(Goal.reach(bot.grid, chest, closer ? 2.2 : 3.6), bot.grid, false, 3, 60000, null);
			}
			switch (walker.tick()) {
				case DONE -> {
					there = true;
					wait = 0;
				}
				case FAIL -> {
					problem = "상자까지 길을 못 찾았어요 (" + chest + ")" + walker.hint();
					return Result.FAIL;
				}
				default -> { }
			}
			return Result.WORKING;
		}
		if (wait > 0) wait--;
		if (p.containerMenu != p.inventoryMenu) return ++settle >= 4 ? Result.DONE : Result.WORKING;
		settle = 0;
		if (wait > 0) return Result.WORKING;
		if (!ChestRun.isStorage(McGrid.name(bot.grid.state(chest)))) {
			problem = "지정한 자리에 상자가 없어요 (" + chest + ")";
			return Result.FAIL;
		}
		if (++tries == 40 && !closer) {
			closer = true;
			started = there = false;
			return Result.WORKING;
		}
		if (tries > 100) {
			problem = "상자를 못 열었어요 (" + chest + ")";
			return Result.FAIL;
		}
		if (bot.hands.clickVisible(chest)) wait = 20;
		return Result.WORKING;
	}

	void close() {
		LocalPlayer p = bot.player();
		if (p.containerMenu != p.inventoryMenu) p.closeContainer();
	}
}
