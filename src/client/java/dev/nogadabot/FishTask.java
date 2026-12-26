package dev.nogadabot;

import dev.nogadabot.core.Goal;
import dev.nogadabot.core.P;
import dev.nogadabot.mixin.FishingHookAccessor;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** 낚시: 처음에 바라본 물에 계속 던지고, 물면 당김 */
final class FishTask implements Task {
	private final Bot bot;
	private final int total;
	private final P spot;
	private final Vec3 water;
	private final Walker walker;
	private final ChestRun chest;
	private int caught;
	private int wait = 10;
	private int cast;
	private boolean goingBack;
	private boolean storing;

	private FishTask(Bot bot, int total, Vec3 water) {
		this.bot = bot;
		this.total = total;
		this.spot = bot.here();
		this.water = water;
		this.walker = new Walker(bot);
		this.chest = new ChestRun(bot, s -> switch (Inv.id(s)) {
			case "cod", "salmon", "pufferfish", "tropical_fish" -> true;
			default -> false;
		}, FishTask::isRod);
	}

	static boolean isRod(ItemStack s) {
		return Inv.id(s).equals("fishing_rod");
	}

	static FishTask create(Bot bot, int total) {
		if (bot.inv.find(s -> isRod(s) && Inv.usable(s)) < 0) {
			bot.say("낚싯대가 없어요");
			return null;
		}
		LocalPlayer p = bot.player();
		Vec3 eye = p.getEyePosition();
		var hit = bot.level().clip(new ClipContext(eye, eye.add(p.getViewVector(1).scale(16)), ClipContext.Block.COLLIDER, ClipContext.Fluid.WATER, p));
		if (hit.getType() == HitResult.Type.MISS || bot.level().getFluidState(hit.getBlockPos()).isEmpty()) {
			bot.say("물을 바라보고 시작해 주세요");
			return null;
		}
		// 살짝 위로 던져야 바라본 곳 근처에 떨어짐
		return new FishTask(bot, total, hit.getLocation().add(0, 0.12 * hit.getLocation().distanceTo(eye), 0));
	}

	/** 찌가 물 위에 떠 있는지. 수면에서 오르내려서 바로 아래 칸까지 봄 */
	private boolean floating(Entity hook) {
		return !bot.level().getFluidState(hook.blockPosition()).isEmpty() || !bot.level().getFluidState(hook.blockPosition().below()).isEmpty();
	}

	@Override
	public int done() {
		return caught;
	}

	@Override
	public int total() {
		return total;
	}

	@Override
	public String title() {
		return "낚시";
	}

	@Override
	public ItemStack icon() {
		return Job.item("fishing_rod");
	}

	@Override
	public String status() {
		if (storing) return chest.status();
		if (goingBack) return "낚시 자리로 가는 중";
		return bot.player().fishing == null ? "던지는 중" : "입질 기다리는 중";
	}

	@Override
	public void resume() {
		wait = 20;
		goingBack = false;
		walker.stop();
		if (storing) chest.resume();
	}

	@Override
	public void leave(String reason) {
		GoTask.homeOrStop(bot, reason);
	}

	@Override
	public void tick() {
		if (storing) {
			switch (chest.tick()) {
				case DONE -> storing = false;
				case FAIL -> bot.giveUp(chest.problem);
				default -> { }
			}
			return;
		}
		LocalPlayer p = bot.player();
		if (wait > 0) wait--;
		if (total > 0 && caught >= total && wait == 0) {
			bot.complete("낚시 끝! " + caught + "번 낚음");
			return;
		}
		if (bot.here().dist(spot) > 1.2) {
			if (!goingBack) {
				goingBack = true;
				walker.go(Goal.near(spot, 0.5), bot.grid, false, 3, 20000, null);
			}
			switch (walker.tick()) {
				case FAIL -> bot.giveUp("낚시 자리로 못 돌아가요");
				case DONE -> goingBack = false;
				default -> { }
			}
			return;
		}
		goingBack = false;
		if (p.fishing == null && bot.inv.freeSlots() <= 1) {
			if (ChestRun.ready(bot)) {
				storing = true;
				chest.begin();
			} else {
				bot.giveUp(ChestRun.fullMessage());
			}
			return;
		}
		int rod = bot.inv.find(s -> isRod(s) && Inv.usable(s));
		if (rod < 0) {
			leave("쓸 수 있는 낚싯대가 없어요");
			return;
		}
		if (!bot.inv.hold(rod)) return;
		boolean aimed = bot.look.at(water);
		if (wait > 0) return;
		if (p.fishing == null) {
			if (!aimed) return;
			bot.hands.useOnce();
			wait = 25;
			cast = 0;
			return;
		}
		cast++;
		if (((FishingHookAccessor) p.fishing).nogadabot$isBiting()) {
			bot.hands.useOnce();
			caught++;
			wait = 15;
		} else if (cast > 1200 || cast > 60 && !floating(p.fishing)) {
			// 너무 오래 안 물거나 땅에 떨어졌으면 다시 던짐
			bot.hands.useOnce();
			wait = 15;
		}
	}
}
