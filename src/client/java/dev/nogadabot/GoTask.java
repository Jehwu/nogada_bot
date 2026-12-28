package dev.nogadabot;

import dev.nogadabot.core.Goal;
import dev.nogadabot.core.P;

/** 정해진 곳까지 걸어가기 */
final class GoTask implements Task {
	private final Bot bot;
	private final P to;
	private final String reason;
	/** 집이 아니라 좌표로 가는 중이면 true */
	private final boolean place;
	/** 높이는 상관없이 그 자리면 됨 */
	private final boolean anyHeight;
	private final Walker walker;
	private boolean started;

	/** reason이 있으면 도착한 뒤 그 이유로 정지했다고 알림 */
	GoTask(Bot bot, P to, String reason) {
		this.bot = bot;
		this.to = to;
		this.reason = reason;
		this.place = false;
		this.anyHeight = false;
		this.walker = new Walker(bot);
	}

	/** 좌표로 가기 */
	GoTask(Bot bot, P to, boolean anyHeight) {
		this.bot = bot;
		this.to = to;
		this.reason = null;
		this.place = true;
		this.anyHeight = anyHeight;
		this.walker = new Walker(bot);
	}

	@Override
	public void tick() {
		if (!started) {
			started = true;
			walker.canBuild = true;
			walker.surfaceFirst = anyHeight;
			walker.go(anyHeight ? Goal.column(to, 2) : Goal.near(to, 1.5), bot.grid, false, 3, 60000, bot.avoid());
		}
		switch (walker.tick()) {
			case DONE -> bot.finish(place ? "도착했어요 (" + bot.here() + (bot.placed() > 0 ? ", 블록 " + bot.placed() + "개 놓음" : "") + ")" : reason == null ? "집에 도착했어요" : reason + ". 집에 와서 멈췄어요");
			case FAIL -> bot.stop(place ? "거기까지 가는 길을 못 찾았어요. " + (int) bot.here().flatDist(to) + "칸 남았어요" + walker.hint() : (reason == null ? "" : reason + ". ") + "집까지 길을 못 찾았어요" + walker.hint());
			default -> { }
		}
	}

	@Override
	public String title() {
		return place ? "좌표로 가기" : "집으로 가기";
	}

	@Override
	public String status() {
		int d = (int) Math.round(bot.here().flatDist(to));
		return walker.state() == Walker.State.SEARCH ? "길 찾는 중" : walker.how() + "이동 중 (" + d + "칸 남음)";
	}

	@Override
	public void resume() {
		started = false;
	}

	@Override
	public void leave(String why) {}

	/** 집이 있으면 가서 멈추고, 없으면 그 자리에서 멈춤 */
	static void homeOrStop(Bot bot, String reason) {
		Config.Place home = Config.place("home");
		if (home == null || !home.dimension().equals(bot.dimension())) {
			bot.stop(reason + (home == null ? ". 집이 없어서 여기서 멈춰요" : ". 집이 다른 차원이라 여기서 멈춰요"));
			return;
		}
		bot.say(reason + ". 집으로 갈게요");
		bot.saveProgress();
		bot.change(new GoTask(bot, home.pos(), reason));
	}
}
