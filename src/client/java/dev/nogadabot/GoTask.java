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
	/** 말을 타고 가는 중이면 */
	private Rider rider;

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

	private Goal goal(double r) {
		return anyHeight ? Goal.column(to, Math.max(2, r)) : Goal.near(to, r);
	}

	/** 말 타고 가기. 걸어서 이어가야 하면 false */
	private boolean ride() {
		if (Rider.mounted(bot)) {
			if (rider == null) {
				rider = new Rider(bot);
				rider.go(goal(3));
			}
			int left = (int) Math.round(bot.here().flatDist(to));
			switch (rider.tick()) {
				case DONE -> bot.finish(place ? "도착했어요 (" + bot.here() + ")" : reason == null ? "집에 도착했어요" : reason + ". 집에 와서 멈췄어요");
				case FAIL -> {
					if (rider.problem != null) bot.stop(rider.problem);
					else if (left <= 14) bot.finish("말로 갈 수 있는 데까지 왔어요 (" + left + "칸 남음)");
					else bot.stop("말로 갈 수 있는 길이 없어요. " + left + "칸 남았어요. 내려서 걸어가면 길을 만들면서 갈 수 있어요");
				}
				default -> { }
			}
			return true;
		}
		if (rider == null) return false;
		if (rider.alive()) {
			bot.stop("말에서 내렸어요");
			return true;
		}
		bot.say("말이 없어져서 걸어갈게요");
		rider = null;
		started = false;
		return false;
	}

	@Override
	public void tick() {
		if (ride()) return;
		if (!started) {
			started = true;
			walker.canBuild = true;
			walker.surfaceFirst = anyHeight;
			walker.go(goal(1.5), bot.grid, false, 3, 60000, bot.avoid());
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
		if (rider != null) return rider.state() == Walker.State.SEARCH ? "말이 갈 길 찾는 중" : "말 타고 이동 중 (" + d + "칸 남음)";
		return walker.state() == Walker.State.SEARCH ? "길 찾는 중" : walker.how() + "이동 중 (" + d + "칸 남음)";
	}

	@Override
	public void resume() {
		started = false;
		rider = null;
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
