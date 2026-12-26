package dev.nogadabot;

import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

import dev.nogadabot.core.Goal;
import dev.nogadabot.core.Grid;
import dev.nogadabot.core.P;
import dev.nogadabot.core.Sight;

import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** 농사: 다 자란 작물만 캐고 바로 다시 심음. 다 캐면 자랄 때까지 기다림 */
final class FarmTask implements Task {
	private enum Step { FIND, GO, HARVEST, PLANT, PICKUP, CHEST, WAIT }

	private static final int RADIUS = 24;
	private static final Set<String> CROPS = Set.of("wheat", "wheat_seeds", "carrot", "potato", "beetroot", "beetroot_seeds", "nether_wart", "poisonous_potato",
			"sugar_cane", "melon_slice", "melon", "pumpkin");

	private final Bot bot;
	private final int total;
	private final P origin;
	private final Walker walker;
	private final ChestRun chest;
	private final Pickup pickup;
	/** 캔 자리와 다시 심을 씨앗 */
	private final Map<P, String> empty = new LinkedHashMap<>();
	private final Set<P> skip = new HashSet<>();
	private Step step = Step.FIND;
	private P target;
	private boolean going;
	private int harvested;
	private int sincePickup;
	private int timer;
	private boolean sawCrop;

	FarmTask(Bot bot, int total) {
		this.bot = bot;
		this.total = total;
		this.origin = bot.here();
		this.walker = new Walker(bot);
		// 다시 심을 몫 64개는 남김
		this.chest = new ChestRun(bot, s -> CROPS.contains(Inv.id(s)) && (Inv.id(s).equals("wheat") || Inv.id(s).equals("poisonous_potato")
				|| bot.inv.count(o -> o.getItem() == s.getItem()) - s.getCount() >= 64), null);
		this.pickup = new Pickup(bot, s -> CROPS.contains(Inv.id(s)), false);
		this.pickup.radius = 7;
		bot.grid.walkOnFarm = true;
	}

	private static String seedFor(BlockState s) {
		return switch (McGrid.name(s)) {
			case "wheat" -> "wheat_seeds";
			case "carrots" -> "carrot";
			case "potatoes" -> "potato";
			case "beetroots" -> "beetroot_seeds";
			case "nether_wart" -> "nether_wart";
			default -> null;
		};
	}

	/** 사탕수수는 밑동 하나를 남기고 그 윗칸을, 수박과 호박은 열매만 */
	private boolean ripeAt(P p, BlockState s) {
		return switch (McGrid.name(s)) {
			case "sugar_cane" -> McGrid.name(bot.grid.state(p.add(0, -1, 0))).equals("sugar_cane")
					&& !McGrid.name(bot.grid.state(p.add(0, -2, 0))).equals("sugar_cane");
			case "melon", "pumpkin" -> hasStem(p);
			default -> ripe(s);
		};
	}

	/** 줄기가 붙어 있는 열매만 (장식으로 놓은 건 안 캠) */
	private boolean hasStem(P p) {
		for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
			if (McGrid.name(bot.grid.state(p.add(d[0], 0, d[1]))).startsWith("attached_")) return true;
		}
		return false;
	}

	private static boolean isCrop(BlockState s) {
		if (seedFor(s) != null) return true;
		return switch (McGrid.name(s)) {
			case "sugar_cane", "melon", "pumpkin", "melon_stem", "pumpkin_stem", "attached_melon_stem", "attached_pumpkin_stem" -> true;
			default -> false;
		};
	}

	private static boolean ripe(BlockState s) {
		if (seedFor(s) == null) return false;
		if (s.getBlock() instanceof CropBlock c) return c.isMaxAge(s);
		return s.getBlock() instanceof NetherWartBlock && s.getValue(NetherWartBlock.AGE) >= NetherWartBlock.MAX_AGE;
	}

	@Override
	public int done() {
		return harvested;
	}

	@Override
	public int total() {
		return total;
	}

	@Override
	public String title() {
		return "농사";
	}

	@Override
	public ItemStack icon() {
		return Job.item("wheat");
	}

	@Override
	public String status() {
		return switch (step) {
			case FIND, GO, HARVEST -> "수확하는 중";
			case PLANT -> "다시 심는 중";
			case PICKUP -> "작물 줍는 중";
			case CHEST -> chest.status();
			case WAIT -> "다 자랄 때까지 기다리는 중";
		};
	}

	private void to(Step s) {
		step = s;
		going = false;
		walker.stop();
	}

	@Override
	public void resume() {
		pickup.reset();
		if (step == Step.CHEST) chest.resume();
		else to(Step.FIND);
	}

	@Override
	public void leave(String reason) {
		GoTask.homeOrStop(bot, reason);
	}

	@Override
	public void tick() {
		switch (step) {
			case FIND -> find();
			case GO -> {
				switch (walker.tick()) {
					case DONE -> to(Step.HARVEST);
					case FAIL -> {
						skip.add(target);
						to(Step.FIND);
					}
					default -> { }
				}
			}
			case HARVEST -> harvest();
			case PLANT -> plant();
			case PICKUP -> {
				if (pickup.tick()) {
					sincePickup = 0;
					to(empty.isEmpty() ? Step.FIND : Step.PLANT);
				}
			}
			case CHEST -> {
				switch (chest.tick()) {
					case DONE -> to(Step.FIND);
					case FAIL -> bot.giveUp(chest.problem);
					default -> { }
				}
			}
			case WAIT -> {
				if (++timer % 100 == 0) {
					skip.clear();
					to(Step.FIND);
				}
			}
		}
	}

	private void find() {
		if (total > 0 && harvested >= total && sincePickup == 0 && empty.isEmpty()) {
			bot.complete("농사 끝! 작물 " + harvested + "개 수확");
			return;
		}
		if (bot.inv.freeSlots() <= 1 && ChestRun.ready(bot)) {
			chest.begin();
			to(Step.CHEST);
			return;
		}
		target = total > 0 && harvested >= total ? null : nearestRipe();
		if (target == null || sincePickup >= 12) {
			if (sincePickup > 0) {
				pickup.reset();
				to(Step.PICKUP);
				return;
			}
			if (target == null) {
				if (total > 0 && harvested >= total) {
					// 씨앗이 모자라 못 심은 자리는 어쩔 수 없음
					empty.clear();
					return;
				}
				if (!sawCrop) {
					bot.giveUp("근처에 작물이 없어요");
					return;
				}
				to(Step.WAIT);
				return;
			}
		}
		if (reachable(target)) {
			to(Step.HARVEST);
			return;
		}
		P t = target;
		to(Step.GO);
		walker.go(new Goal() {
			@Override
			public boolean done(int x, int y, int z) {
				return Math.hypot(x - t.x(), z - t.z()) <= 2.3 && Sight.canReach(bot.grid, x + 0.5, y + 1.62, z + 0.5, t, 3.4);
			}

			@Override
			public double left(int x, int y, int z) {
				return Math.max(0, Goal.octile(x - t.x(), z - t.z()) - 2);
			}
		}, bot.grid, false, 1, 8000, bot.avoid());
	}

	private boolean reachable(P t) {
		return bot.here().flatDist(t) <= 2.5 && bot.hands.visible(t) != null;
	}

	private P nearestRipe() {
		P me = bot.here();
		P best = null;
		double bestD = 1e9;
		for (int y = origin.y() - 3; y <= origin.y() + 3; y++) {
			for (int x = origin.x() - RADIUS; x <= origin.x() + RADIUS; x++) {
				for (int z = origin.z() - RADIUS; z <= origin.z() + RADIUS; z++) {
					P p = new P(x, y, z);
					if ((bot.grid.at(p) & Grid.UNLOADED) != 0) continue;
					BlockState s = bot.grid.state(p);
					if (s.isAir() || !isCrop(s)) continue;
					sawCrop = true;
					if (!ripeAt(p, s) || skip.contains(p)) continue;
					double d = p.dist(me);
					if (d < bestD) {
						bestD = d;
						best = p;
					}
				}
			}
		}
		return best;
	}

	private void harvest() {
		BlockState s = bot.grid.state(target);
		if (ripe(s) && !empty.containsKey(target)) empty.put(target, seedFor(s));
		boolean solid = (bot.grid.at(target) & Grid.OPEN) == 0;
		switch (solid || fruit ? bot.hands.dig(target) : bot.hands.harvest(target)) {
			case DONE -> {
				fruit = false;
				harvested++;
				sincePickup++;
				to(hasSeed(target) ? Step.PLANT : Step.FIND);
			}
			case FAIL, NO_TOOL -> {
				fruit = false;
				empty.remove(target);
				skip.add(target);
				to(Step.FIND);
			}
			default -> fruit = solid;
		}
	}

	private boolean hasSeed(P p) {
		String seed = empty.get(p);
		return seed != null && bot.inv.count(i -> Inv.id(i).equals(seed)) > 0;
	}

	/** 비어 있는 자리 중 씨앗이 있고 손이 닿는 곳에 심음 */
	private void plant() {
		if (++timer > 100000) timer = 0;
		Iterator<Map.Entry<P, String>> it = empty.entrySet().iterator();
		while (it.hasNext()) {
			P p = it.next().getKey();
			if (!bot.grid.state(p).isAir()) it.remove();
		}
		P spot = null;
		for (P p : empty.keySet()) {
			if (hasSeed(p) && (spot == null || p.dist(bot.here()) < spot.dist(bot.here()))) spot = p;
		}
		if (spot == null) {
			to(Step.FIND);
			return;
		}
		if (spot.dist(bot.here()) > 3.2) {
			if (!going) {
				going = true;
				walker.go(Goal.near(spot, 2), bot.grid, false, 1, 4000, null);
			}
			if (walker.tick() == Walker.State.FAIL) empty.remove(spot);
			if (walker.active()) return;
			going = false;
			return;
		}
		walker.stop();
		going = false;
		String seed = empty.get(spot);
		if (!bot.inv.hold(bot.inv.find(i -> Inv.id(i).equals(seed)))) return;
		boolean farm = McGrid.name(bot.grid.state(spot.add(0, -1, 0))).equals("farmland");
		Vec3 top = new Vec3(spot.x() + 0.5, spot.y() - (farm ? 0.0625 : 0), spot.z() + 0.5);
		if (bot.hands.click(spot.add(0, -1, 0), top, Direction.UP) && ++plantTries > 20) {
			plantTries = 0;
			empty.remove(spot);
		}
		if (!bot.grid.state(spot).isAir()) plantTries = 0;
	}

	private int plantTries;
	/** 수박, 호박처럼 부딪히는 열매를 캐는 중 */
	private boolean fruit;
}
