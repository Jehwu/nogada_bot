package dev.nogadabot;

import net.minecraft.world.item.ItemStack;

/** 핫바를 뺀 인벤을 전부 보관 상자에 넣음 */
final class StoreTask implements Task {
	private final Bot bot;
	private final ChestRun chest;
	/** 작업을 끝내고 하는 정리면, 다음에 예약이나 집으로 이어감 */
	private final boolean after;

	StoreTask(Bot bot, boolean after) {
		this.bot = bot;
		this.after = after;
		this.chest = new ChestRun(bot, null, false);
		chest.begin();
	}

	static boolean anything(Bot bot) {
		return ChestRun.left(bot) > 0;
	}

	@Override
	public void tick() {
		switch (chest.tick()) {
			case DONE -> {
				int left = ChestRun.left(bot);
				String text = left == 0 ? "인벤을 상자에 다 넣었어요" : "상자에 자리가 모자라서 " + left + "칸은 못 넣었어요";
				if (after) {
					if (left > 0) bot.say(text);
					bot.afterStore();
				} else {
					bot.finish(text);
				}
			}
			case FAIL -> {
				if (after) {
					bot.say(chest.problem);
					bot.afterStore();
				} else {
					bot.stop(chest.problem);
				}
			}
			default -> { }
		}
	}

	@Override
	public String title() {
		return "상자에 넣기";
	}

	@Override
	public String status() {
		return chest.status();
	}

	@Override
	public ItemStack icon() {
		return Job.item("chest");
	}

	@Override
	public void resume() {
		chest.resume();
	}

	@Override
	public void leave(String reason) {
		GoTask.homeOrStop(bot, reason);
	}
}
