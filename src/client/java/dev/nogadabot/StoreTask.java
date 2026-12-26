package dev.nogadabot;

import net.minecraft.world.item.ItemStack;

/** 캔 것들을 보관 상자에 정리. 도구, 갑옷, 음식, 횃불과 따로 챙긴 물건은 그대로 둠 */
final class StoreTask implements Task {
	private final Bot bot;
	private final ChestRun chest;
	/** 작업을 끝내고 하는 정리면, 다음에 예약이나 집으로 이어감 */
	private final boolean after;

	StoreTask(Bot bot, boolean after) {
		this.bot = bot;
		this.after = after;
		this.chest = new ChestRun(bot, s -> loot(bot, s), null);
		chest.begin();
	}

	/** 넣을 만한 물건인지. 막을 때 쓸 돌 한 묶음은 남김 */
	static boolean loot(Bot bot, ItemStack s) {
		if (Inv.isFiller(s)) return bot.inv.count(Inv::isFiller) - s.getCount() >= 32;
		if (Inv.isJunk(s) || WoodTask.isLog(s)) return true;
		for (Ore o : Ore.values()) if (o.is(s)) return true;
		String id = Inv.id(s);
		return id.startsWith("raw_") && !s.has(net.minecraft.core.component.DataComponents.FOOD) || id.endsWith("_seeds") || switch (id) {
			case "wheat", "beetroot", "sugar_cane", "pumpkin", "melon_slice", "nether_wart", "sand", "red_sand", "gravel", "flint", "clay_ball",
					"bone", "string", "rotten_flesh", "gunpowder", "spider_eye", "slime_ball", "gold_nugget", "iron_nugget",
					"iron_ingot", "gold_ingot", "copper_ingot", "obsidian", "amethyst_shard", "leather", "feather" -> true;
			default -> false;
		};
	}

	static boolean anything(Bot bot) {
		return bot.inv.count(s -> loot(bot, s)) > 0;
	}

	@Override
	public void tick() {
		switch (chest.tick()) {
			case DONE -> {
				if (after) bot.afterStore();
				else bot.finish("상자에 넣었어요");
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
