package dev.nogadabot;

import java.util.HashSet;
import java.util.Set;

import dev.nogadabot.core.Goal;
import dev.nogadabot.core.Grid;
import dev.nogadabot.core.P;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** 주민작: 고른 인챈트가 나올 때까지 독서대를 부쉈다가 다시 놓음. 거래는 안 함 */
final class TradeTask implements Task {
	private static final int NEAR = 5;

	private final Bot bot;
	private final P lectern;
	private final P spot;
	private final Walker walker;
	private final Pickup pickup;
	/** 독서대를 놓을 때 직업이 없던 주민들. 이 중에서 사서가 되는 주민을 봄 */
	private final Set<Integer> jobless = new HashSet<>();
	private Villager villager;
	private boolean goingBack;
	/** 지금 사서의 거래를 이미 봤고 원하는 게 아님 */
	private boolean rejected;
	private boolean collected = true;
	private int seen;
	private int wait;
	/** 지금 단계에서 기다린 틱 */
	private int stuck;
	private int digFails;
	private int menuTicks;
	private String now = "주민 보는 중";
	private String last = "";

	private TradeTask(Bot bot, P lectern, Villager villager) {
		this.bot = bot;
		this.lectern = lectern;
		this.villager = villager;
		this.spot = bot.here();
		this.walker = new Walker(bot);
		this.pickup = new Pickup(bot, TradeTask::isLectern, false);
		pickup.radius = 7;
	}

	private static boolean isLectern(ItemStack s) {
		return Inv.id(s).equals("lectern");
	}

	private static boolean lecternAt(Bot bot, P p) {
		return McGrid.name(bot.grid.state(p)).equals("lectern");
	}

	private static String job(Villager v) {
		return v.getVillagerData().profession().unwrapKey().map(k -> k.identifier().getPath()).orElse("none");
	}

	private double distance(Entity e) {
		return Math.sqrt(e.getBoundingBox().distanceToSqr(bot.player().getEyePosition()));
	}

	private static double toLectern(Entity e, P p) {
		return e.position().distanceTo(new Vec3(p.x() + 0.5, p.y(), p.z() + 0.5));
	}

	static TradeTask create(Bot bot) {
		if (Wishes.picked().isEmpty()) {
			bot.say("먼저 원하는 인챈트를 골라 주세요");
			NogadaBot.openNext = () -> new EnchantScreen(null);
			return null;
		}
		P at = null;
		if (bot.mc.hitResult instanceof BlockHitResult h && h.getType() == HitResult.Type.BLOCK) {
			P look = new P(h.getBlockPos().getX(), h.getBlockPos().getY(), h.getBlockPos().getZ());
			if (lecternAt(bot, look)) at = look;
		}
		P me = bot.here();
		if (at == null) {
			double best = 5;
			for (int x = -4; x <= 4; x++) for (int y = -3; y <= 4; y++) for (int z = -4; z <= 4; z++) {
				P p = me.add(x, y, z);
				if (me.dist(p) < best && lecternAt(bot, p) && bot.hands.visible(p) != null) {
					best = me.dist(p);
					at = p;
				}
			}
		}
		if (at == null || bot.hands.visible(at) == null) {
			bot.say("손이 닿는 곳에 독서대가 없어요. 가둬 둔 주민 옆에 독서대를 놓고 그 앞에서 시작해 주세요");
			return null;
		}
		Villager v = null;
		String why = null;
		double best = NEAR;
		for (Entity e : bot.level().entitiesForRendering()) {
			if (!(e instanceof Villager x) || !x.isAlive() || x.isBaby()) continue;
			double d = toLectern(x, at);
			if (d >= best) continue;
			String job = job(x);
			if (!job.equals("none") && !job.equals("librarian")) {
				if (why == null) why = job.equals("nitwit") ? "초록 옷 주민은 직업을 못 가져요" : "옆에 있는 주민이 이미 다른 직업이에요. 그 직업 블록을 부수면 돼요";
				continue;
			}
			if (x.getVillagerData().level() > 1) {
				if (why == null) why = "이미 거래한 사서라 거래가 안 바뀌어요. 거래한 적 없는 주민으로 해 주세요";
				continue;
			}
			best = d;
			v = x;
		}
		if (v == null) {
			bot.say(why != null ? why : "독서대 옆에 주민이 없어요. 주민을 가둬 두고 바로 옆에 독서대를 놓아 주세요");
			return null;
		}
		TradeTask t = new TradeTask(bot, at, v);
		if (t.distance(v) > bot.player().entityInteractionRange() - 0.1) {
			bot.say("주민이 손에 안 닿아요. 독서대와 주민 둘 다 닿는 곳에 서 주세요");
			return null;
		}
		t.snapshot();
		if (bot.inv.toolFor(bot.grid.state(at)) < 0 || !Inv.id(bot.player().getInventory().getItem(bot.inv.toolFor(bot.grid.state(at)))).endsWith("_axe")) bot.say("도끼가 있으면 훨씬 빨라요");
		return t;
	}

	private void snapshot() {
		jobless.clear();
		for (Entity e : bot.level().entitiesForRendering()) {
			if (e instanceof Villager v && !v.isBaby() && job(v).equals("none") && toLectern(v, lectern) < 8) jobless.add(v.getId());
		}
	}

	@Override
	public int done() {
		return 0;
	}

	@Override
	public String title() {
		return "주민작";
	}

	@Override
	public ItemStack icon() {
		return Job.item("lectern");
	}

	@Override
	public String status() {
		return seen == 0 ? now : seen + "번째" + (last.isEmpty() ? " " + now : " · 방금 " + last);
	}

	@Override
	public void resume() {
		goingBack = false;
		walker.stop();
		pickup.again();
		wait = 5;
		stuck = 0;
	}

	@Override
	public void leave(String reason) {
		GoTask.homeOrStop(bot, reason);
	}

	/** 같은 단계에서 너무 오래 걸리면 true */
	private boolean tooLong(int ticks) {
		return ++stuck > ticks;
	}

	private void step(String text) {
		if (text.equals(now)) return;
		now = text;
		stuck = 0;
	}

	@Override
	public void tick() {
		LocalPlayer p = bot.player();
		if (p.containerMenu instanceof MerchantMenu m) {
			read(m);
			return;
		}
		menuTicks = 0;
		if (wait > 0) {
			wait--;
			return;
		}
		if (bot.level().getEntity(villager.getId()) != villager || !villager.isAlive()) {
			step("주민 찾는 중");
			if (tooLong(100)) bot.stop("주민이 사라졌어요");
			return;
		}
		boolean placed = lecternAt(bot, lectern);
		if (!placed && !collected) {
			step("독서대 줍는 중");
			if (pickup.tick() || tooLong(400)) collected = true;
			return;
		}
		if (goingBack || bot.here().dist(spot) > 0.9) {
			if (!goingBack) {
				goingBack = true;
				walker.go(Goal.near(spot, 0.5), bot.grid, false, 3, 4000, null);
			}
			switch (walker.tick()) {
				case FAIL -> bot.stop("원래 자리로 못 돌아가요");
				case DONE -> goingBack = false;
				default -> { }
			}
			return;
		}
		goingBack = false;
		if (placed) withLectern();
		else withoutLectern();
	}

	private void withLectern() {
		String job = job(villager);
		if (job.equals("none")) {
			rejected = false;
			// 옆에 있던 다른 주민이 먼저 사서가 됐으면 그 주민으로
			for (Entity e : bot.level().entitiesForRendering()) {
				if (e instanceof Villager v && v != villager && jobless.contains(v.getId()) && v.isAlive() && job(v).equals("librarian")) {
					villager = v;
					return;
				}
			}
			step("주민이 사서가 되길 기다리는 중");
			if (villager.isSleeping()) stuck = 0;
			if (tooLong(3600)) bot.stop("주민이 사서가 안 돼요. 주민이 독서대까지 갈 수 있는지, 다른 주민이 독서대를 차지했는지 봐 주세요");
			return;
		}
		if (!job.equals("librarian")) {
			bot.stop("주민이 다른 직업을 가졌어요. 근처에 있는 다른 직업 블록을 치워 주세요");
			return;
		}
		if (!rejected) {
			open();
			return;
		}
		step("독서대 부수는 중");
		if (tooLong(1200)) {
			bot.stop("독서대를 못 부숴요");
			return;
		}
		switch (bot.hands.dig(lectern)) {
			case DONE -> {
				collected = false;
				pickup.again();
			}
			case FAIL, NO_TOOL -> {
				if (++digFails > 5) bot.stop("독서대를 못 부숴요");
				wait = 10;
			}
			default -> { }
		}
	}

	private void open() {
		step("거래 보는 중");
		if (tooLong(400)) {
			bot.stop(villager.isSleeping() ? "주민이 자고 있어요. 아침에 다시 시작해 주세요" : "주민이 손에 안 닿아요. 안 움직이게 가둬 두고 다시 시작해 주세요");
			return;
		}
		if (villager.isSleeping()) return;
		Vec3 at = bot.hands.hittable(villager);
		if (at == null || distance(villager) > bot.player().entityInteractionRange() - 0.1) return;
		// 손에 든 이름표나 끈을 주민에게 쓰지 않게
		int slot = bot.inv.find(s -> isLectern(s) || Inv.id(s).endsWith("_axe"));
		if (slot >= 0 && !bot.inv.hold(slot)) return;
		if (!bot.look.at(at)) return;
		var r = bot.mc.gameMode.interact(bot.player(), villager, new EntityHitResult(villager, at), InteractionHand.MAIN_HAND);
		if (r.consumesAction()) bot.player().swing(InteractionHand.MAIN_HAND, bot.player().getMainHandItem().getInteractAnimation(), false);
		wait = 20;
	}

	private void read(MerchantMenu m) {
		menuTicks++;
		if (m.getOffers().isEmpty() && menuTicks < 60) return;
		// 거래 목록이 온 다음에 화면이 한 번은 보이게
		if (menuTicks < 3) return;
		if (m.getOffers().isEmpty()) {
			bot.player().closeContainer();
			wait = 20;
			return;
		}
		boolean locked = m.getTraderXp() > 0 || m.getTraderLevel() > 1;
		seen++;
		last = "책 없음";
		MerchantOffer hit = null;
		for (MerchantOffer o : m.getOffers()) {
			if (!Wishes.isBook(o)) continue;
			last = Wishes.text(o) + " " + Wishes.price(o) + "개";
			if (Wishes.wanted(o)) {
				if (Wishes.price(o) <= Config.wishPrice) hit = o;
				else bot.say(Wishes.text(o) + " 나왔는데 비싸서 넘어가요 (에메랄드 " + Wishes.price(o) + "개)");
			}
		}
		Bot.LOG.info("주민작 {}번째: {}", seen, last);
		bot.player().closeContainer();
		wait = 3;
		if (hit != null) {
			Jobs.forget();
			bot.finish(Wishes.text(hit) + " 나왔어요! 에메랄드 " + Wishes.price(hit) + "개, " + seen + "번 만에 나옴." + (locked ? "" : " 이 주민이랑 한 번 거래해야 고정돼요. 독서대는 부수지 마세요"));
			return;
		}
		if (locked) {
			bot.stop("이미 거래한 사서라 거래가 안 바뀌어요. 거래한 적 없는 주민으로 해 주세요");
			return;
		}
		rejected = true;
		digFails = 0;
	}

	private void withoutLectern() {
		int slot = bot.inv.find(TradeTask::isLectern);
		if (slot < 0) {
			step("독서대 찾는 중");
			collected = false;
			if (stuck++ == 0) pickup.again();
			if (tooLong(8)) bot.stop("떨어진 독서대를 못 주웠어요. 독서대를 다시 놓고 시작해 주세요");
			return;
		}
		if (!job(villager).equals("none")) {
			step("주민이 직업을 잃길 기다리는 중");
			if (tooLong(600)) {
				bot.stop("독서대를 부숴도 직업이 안 없어져요. 근처에 있는 다른 독서대를 쓰는 주민 같아요");
			}
			return;
		}
		rejected = false;
		step("독서대 놓는 중");
		if (tooLong(400)) {
			bot.stop("독서대를 다시 못 놓겠어요");
			return;
		}
		if (!bot.inv.hold(slot)) return;
		// 독서대 놓을 칸에 몸이 걸쳐 있으면 서 있는 칸 가운데로
		if (bot.player().getBoundingBox().inflate(0.03).intersects(lectern.x(), lectern.y(), lectern.z(), lectern.x() + 1, lectern.y() + 1, lectern.z() + 1)) {
			if (bot.look.walkTo(spot.x() + 0.5, spot.z() + 0.5) < 40) bot.input.forward = true;
			return;
		}
		for (Direction d : new Direction[] {Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.UP}) {
			P n = lectern.add(d.getStepX(), d.getStepY(), d.getStepZ());
			if ((bot.grid.at(n) & Grid.OPEN) != 0) continue;
			Vec3 face = new Vec3(lectern.x() + 0.5 + d.getStepX() * 0.499, lectern.y() + 0.5 + d.getStepY() * 0.499, lectern.z() + 0.5 + d.getStepZ() * 0.499);
			if (face.distanceTo(bot.player().getEyePosition()) > bot.hands.reach() || !bot.hands.clear(face)) continue;
			// 옆 블록이 상자나 다른 독서대여도 안 열리게 웅크림
			bot.input.sneak = true;
			if (!bot.player().isShiftKeyDown()) {
				bot.look.at(face);
				return;
			}
			if (bot.hands.click(n, face, d.getOpposite())) {
				snapshot();
				wait = 10;
			}
			return;
		}
	}
}
