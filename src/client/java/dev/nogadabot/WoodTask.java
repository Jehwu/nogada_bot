package dev.nogadabot;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import dev.nogadabot.core.Goal;
import dev.nogadabot.core.Grid;
import dev.nogadabot.core.P;
import dev.nogadabot.core.Sight;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;

/** 벌목: 땅에 선 채로 손이 닿는 원목을 캠. 가리거나 길을 막는 자연 나뭇잎은 부숨 */
final class WoodTask implements Task {
	private enum Step { FIND, GO, CUT, PICKUP, CHEST }

	private static final double REACH = 4.3;
	/** 나무 하나에서 부수는 나뭇잎 수 */
	private static final int MAX_LEAVES = 400;
	/** 이 거리 안에 떨어진 원목은 다 주우러 감 */
	private static final int GATHER = 20;

	private final Bot bot;
	private final int total;
	private final int startCount;
	private final Walker walker;
	private final ChestRun chest;
	private final Pickup pickup;
	private final Set<P> skip = new HashSet<>();
	private Step step = Step.FIND;
	private int deposited;
	private int depositStart;
	private Set<P> tree = Set.of();
	private boolean going;
	private boolean hadAxe;
	/** 도끼가 없어서 상자에 가지러 가는 중 */
	private boolean needAxe;
	private int cutTrips;
	private int leavesCut;
	private P leaf;
	/** 한 그루라도 캤는지 */
	private boolean cutAny;
	private int pickTicks;
	/** 나뭇잎 위에 걸려 있는 원목과 그 자리 */
	private ItemEntity hanging;
	private Vec3 hungAt;
	private boolean underIt;
	private int hangTicks;
	private final Map<Integer, Vec3> hangSkip = new HashMap<>();
	/** 나뭇잎만 뚫고 지나갈 수 있는 길 */
	private final Grid leafy = this::leafy;

	WoodTask(Bot bot, int total) {
		this.bot = bot;
		this.total = total;
		this.startCount = bot.inv.count(WoodTask::isLog);
		this.walker = new Walker(bot);
		this.chest = new ChestRun(bot, WoodTask::isLog, WoodTask::isAxe);
		this.pickup = new Pickup(bot, WoodTask::isLog, true);
		pickup.grid = leafy;
		pickup.drop = 3;
		pickup.radius = GATHER;
		pickup.patience = 400;
		this.hadAxe = bot.inv.find(s -> Inv.usable(s) && isAxe(s)) >= 0;
		bot.grid.logsAreFloor = false;
	}

	static boolean isAxe(ItemStack s) {
		return Inv.id(s).endsWith("_axe");
	}

	static boolean isLog(ItemStack s) {
		String id = Inv.id(s);
		return id.endsWith("_log") && !id.startsWith("stripped_");
	}

	static boolean isLog(BlockState s) {
		if (!s.is(BlockTags.LOGS)) return false;
		String n = McGrid.name(s);
		return n.endsWith("_log") && !n.startsWith("stripped_");
	}

	@Override
	public int done() {
		return Math.max(0, deposited + bot.inv.count(WoodTask::isLog) - startCount);
	}

	@Override
	public int total() {
		return total;
	}

	@Override
	public String title() {
		return "벌목";
	}

	@Override
	public ItemStack icon() {
		return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("oak_log")));
	}

	@Override
	public String status() {
		return switch (step) {
			case FIND -> "나무 찾는 중";
			case GO -> "나무로 가는 중";
			case CUT -> "나무 캐는 중";
			case PICKUP -> "원목 줍는 중";
			case CHEST -> chest.status();
		};
	}

	@Override
	public void resume() {
		going = false;
		walker.stop();
		pickup.reset();
		leaf = null;
		hanging = null;
		if (step == Step.CHEST) chest.resume();
		else if (step == Step.CUT) step = Step.GO;
	}

	@Override
	public void leave(String reason) {
		GoTask.homeOrStop(bot, reason);
	}

	private boolean full() {
		return total > 0 && done() >= total;
	}

	private void to(Step s) {
		step = s;
		going = false;
		walker.stop();
	}

	@Override
	public void tick() {
		// 다 채웠어도 캐던 나무가 조금 남았으면 마저 캐고, 바닥에 남은 원목은 줍고 끝냄
		if (step != Step.CHEST && step != Step.PICKUP && full() && (step == Step.FIND || remaining().size() > 16 || remaining().isEmpty())) collect();
		switch (step) {
			case FIND -> find();
			case GO -> go();
			case CUT -> cut();
			case PICKUP -> {
				if (bot.inv.freeSlots() == 0 && !full()) {
					fullInventory();
					return;
				}
				if (++pickTicks < 3600 && (hanging == null && !pickup.tick() || freeHanging())) return;
				if (full()) {
					bot.complete("벌목 끝! 원목 " + done() + "개");
				} else if (bot.inv.freeSlots() <= 1) {
					fullInventory();
				} else {
					to(Step.FIND);
				}
			}
			case CHEST -> {
				switch (chest.tick()) {
					case DONE -> {
						deposited += depositStart - bot.inv.count(WoodTask::isLog);
						if (needAxe && bot.inv.find(s -> Inv.usable(s) && isAxe(s)) < 0) {
							leave("쓸 수 있는 도끼가 없어요");
							return;
						}
						needAxe = false;
						to(Step.FIND);
					}
					case FAIL -> bot.giveUp(chest.problem);
					default -> { }
				}
			}
		}
	}

	private void fullInventory() {
		if (!ChestRun.ready(bot)) {
			bot.giveUp(ChestRun.fullMessage());
			return;
		}
		goChest();
	}

	private void goChest() {
		depositStart = bot.inv.count(WoodTask::isLog);
		chest.begin();
		to(Step.CHEST);
	}

	// ───────── 나무 찾기 ─────────

	private void collect() {
		leaf = null;
		hanging = null;
		pickTicks = 0;
		pickup.reset();
		to(Step.PICKUP);
	}

	private void find() {
		// 지나온 나무에서 나중에 떨어진 원목이 있으면 먼저 주움
		if (cutAny && (pickup.near() || nextHanging() != null)) {
			collect();
			return;
		}
		for (int radius : new int[] {2, 5}) {
			tree = nearestTree(radius);
			if (!tree.isEmpty()) {
				cutTrips = 0;
				leavesCut = 0;
				leaf = null;
				to(Step.GO);
				return;
			}
		}
		bot.giveUp("근처에 캘 수 있는 나무가 없어요");
	}

	private Set<P> nearestTree(int radius) {
		P me = bot.here();
		List<P> logs = new ArrayList<>();
		var level = bot.level();
		for (int cx = (me.x() >> 4) - radius; cx <= (me.x() >> 4) + radius; cx++) {
			for (int cz = (me.z() >> 4) - radius; cz <= (me.z() >> 4) + radius; cz++) {
				if (!(level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false) instanceof LevelChunk chunk)) continue;
				LevelChunkSection[] sections = chunk.getSections();
				for (int i = 0; i < sections.length; i++) {
					int baseY = chunk.getSectionYFromSectionIndex(i) << 4;
					if (baseY + 16 < me.y() - 16 || baseY > me.y() + 24) continue;
					LevelChunkSection sec = sections[i];
					if (sec == null || sec.hasOnlyAir() || !sec.maybeHas(WoodTask::isLog)) continue;
					for (int y = 0; y < 16; y++) {
						for (int z = 0; z < 16; z++) {
							for (int x = 0; x < 16; x++) {
								if (isLog(sec.getBlockState(x, y, z))) logs.add(new P((cx << 4) + x, baseY + y, (cz << 4) + z));
							}
						}
					}
				}
			}
		}
		logs.removeIf(skip::contains);
		logs.sort(Comparator.comparingDouble(p -> p.flatDist(me) + 0.5 * Math.abs(p.y() - me.y())));
		Set<P> seen = new HashSet<>();
		for (P l : logs) {
			if (seen.contains(l)) continue;
			Set<P> cluster = cluster(l);
			seen.addAll(cluster);
			if (naturalTree(cluster)) return cluster;
			skip.addAll(cluster);
		}
		return Set.of();
	}

	private Set<P> cluster(P from) {
		Set<P> out = new HashSet<>();
		ArrayDeque<P> queue = new ArrayDeque<>();
		queue.add(from);
		out.add(from);
		while (!queue.isEmpty() && out.size() < 300) {
			P c = queue.poll();
			for (int dx = -1; dx <= 1; dx++) {
				for (int dy = -1; dy <= 1; dy++) {
					for (int dz = -1; dz <= 1; dz++) {
						P n = c.add(dx, dy, dz);
						if (!out.contains(n) && isLog(bot.grid.state(n))) {
							out.add(n);
							queue.add(n);
						}
					}
				}
			}
		}
		return out;
	}

	/** 자연 나뭇잎이 붙어 있고, 사람이 지은 블록과 닿아 있지 않은 나무만 */
	private boolean naturalTree(Set<P> logs) {
		if (logs.size() >= 300) return false;
		int leaves = 0;
		for (P l : logs) {
			for (int dx = -1; dx <= 1; dx++) {
				for (int dy = -1; dy <= 1; dy++) {
					for (int dz = -1; dz <= 1; dz++) {
						P n = l.add(dx, dy, dz);
						if ((bot.grid.at(n) & Grid.BUILT) != 0) return false;
						BlockState s = bot.grid.state(n);
						if (s.getBlock() instanceof LeavesBlock) {
							// 손으로 놓은 나뭇잎은 persistent
							if (s.getValue(LeavesBlock.PERSISTENT)) return false;
							leaves++;
						}
					}
				}
			}
		}
		return leaves >= 4;
	}

	// ───────── 캐기 ─────────

	private List<P> remaining() {
		List<P> out = new ArrayList<>();
		for (P l : tree) if (!skip.contains(l) && isLog(bot.grid.state(l))) out.add(l);
		return out;
	}

	private void go() {
		if (!going) {
			List<P> logs = remaining();
			if (logs.isEmpty() || cutTrips >= 12) {
				giveUpTree();
				return;
			}
			going = true;
			P base = logs.stream().min(Comparator.comparingInt(P::y)).get();
			walker.go(new Goal() {
				@Override
				public boolean done(int x, int y, int z) {
					if ((bot.grid.at(x, y, z) & Grid.WATER) != 0) return false;
					for (P l : logs) if (Sight.canReach(WoodTask.this::throughLeaves, x + 0.5, y + 1.62, z + 0.5, l, REACH)) return true;
					return false;
				}

				@Override
				public double left(int x, int y, int z) {
					return Math.max(0, Goal.octile(x - base.x(), z - base.z()) + 0.6 * Math.abs(y - base.y()) - 9);
				}
			}, leafy, true, 3, cutTrips == 0 ? 15000 : 1500, bot.avoid());
		}
		switch (walker.tick()) {
			case DONE -> {
				cutTrips++;
				to(Step.CUT);
			}
			case FAIL -> giveUpTree();
			default -> { }
		}
	}

	private boolean naturalLeaf(P p) {
		BlockState s = bot.grid.state(p);
		return s.getBlock() instanceof LeavesBlock && !s.getValue(LeavesBlock.PERSISTENT);
	}

	private int leafy(int x, int y, int z) {
		int f = bot.grid.at(x, y, z) & ~Grid.DIG;
		return (f & Grid.OPEN) == 0 && naturalLeaf(new P(x, y, z)) ? f | Grid.DIG : f;
	}

	private int throughLeaves(int x, int y, int z) {
		int f = bot.grid.at(x, y, z);
		return (f & Grid.OPEN) == 0 && naturalLeaf(new P(x, y, z)) ? f | Grid.OPEN : f;
	}

	/** 원목을 가리는 나뭇잎 하나. 없거나 너무 많이 치웠으면 null */
	private P leafInFront(List<P> logs) {
		if (leavesCut >= MAX_LEAVES) return null;
		var eye = bot.player().getEyePosition();
		for (P l : logs) {
			if (!Sight.canReach(this::throughLeaves, eye.x, eye.y, eye.z, l, REACH)) continue;
			P front = bot.hands.inFront(l);
			if (front != null && naturalLeaf(front) && bot.hands.visible(front) != null) return front;
		}
		return null;
	}

	/** 떨어진 원목을 받치고 있는 나뭇잎. 땅에 닿아 있으면 null */
	private P leafUnder(ItemEntity item) {
		P found = null;
		int y = (int) Math.floor(item.getY() - 0.1);
		for (double dx : new double[] {0, -0.12, 0.12}) {
			for (double dz : new double[] {0, -0.12, 0.12}) {
				P p = new P((int) Math.floor(item.getX() + dx), y, (int) Math.floor(item.getZ() + dz));
				if ((bot.grid.at(p) & Grid.OPEN) != 0) continue;
				if (!naturalLeaf(p)) return null;
				if (found == null) found = p;
			}
		}
		return found;
	}

	/** 나뭇잎 위에 걸린 원목 중 가장 가까운 것 */
	private ItemEntity nextHanging() {
		ItemEntity best = null;
		double bestD = GATHER * GATHER;
		for (var e : bot.level().entitiesForRendering()) {
			if (!(e instanceof ItemEntity item) || !item.isAlive() || !isLog(item.getItem()) || !item.onGround()) continue;
			Vec3 gaveUp = hangSkip.get(e.getId());
			double d = e.distanceToSqr(bot.player());
			if (d >= bestD || gaveUp != null && gaveUp.distanceToSqr(e.position()) < 0.5 || leafUnder(item) == null) continue;
			bestD = d;
			best = item;
		}
		return best;
	}

	/** 걸린 원목 아래 나뭇잎을 부숴서 떨어뜨림. 하는 중이면 true */
	private boolean freeHanging() {
		if (hanging == null) {
			hanging = nextHanging();
			if (hanging == null) return false;
			hungAt = hanging.position();
			hangTicks = 0;
			underIt = false;
			leaf = null;
			P on = leafUnder(hanging);
			walker.go(new Goal() {
				@Override
				public boolean done(int x, int y, int z) {
					return (bot.grid.at(x, y, z) & Grid.WATER) == 0 && Sight.canReach(WoodTask.this::throughLeaves, x + 0.5, y + 1.62, z + 0.5, on, REACH);
				}

				@Override
				public double left(int x, int y, int z) {
					return Math.max(0, Goal.octile(x - on.x(), z - on.z()) - 5);
				}
			}, leafy, true, 3, 4000, bot.avoid());
		}
		P on = hanging.isAlive() ? leafUnder(hanging) : null;
		if (on == null || hanging.position().distanceToSqr(hungAt) > 0.3) {
			// 떨어졌으니 주우러
			hanging = null;
			walker.stop();
			pickup.reset();
			return true;
		}
		if (++hangTicks > 400) return skipHanging();
		if (!underIt) {
			switch (walker.tick()) {
				case DONE -> underIt = true;
				case FAIL -> {
					return skipHanging();
				}
				default -> { }
			}
			return true;
		}
		if (leaf == null) {
			leaf = bot.hands.visible(on) != null ? on : bot.hands.inFront(on);
			if (leaf == null || !naturalLeaf(leaf) || bot.hands.visible(leaf) == null) return skipHanging();
		}
		switch (bot.hands.dig(leaf)) {
			case DONE -> leaf = null;
			case FAIL, NO_TOOL -> {
				return skipHanging();
			}
			default -> { }
		}
		return true;
	}

	private boolean skipHanging() {
		hangSkip.put(hanging.getId(), hungAt);
		hanging = null;
		leaf = null;
		walker.stop();
		return true;
	}

	private void giveUpTree() {
		skip.addAll(tree);
		if (cutTrips == 0) to(Step.FIND);
		else collect();
	}

	private P cutting;

	private void cut() {
		if (leaf != null) {
			if (bot.hands.dig(leaf) == Hands.Result.WORKING) return;
			leavesCut++;
			leaf = null;
		}
		if (cutting == null || skip.contains(cutting) || !isLog(bot.grid.state(cutting))) {
			cutting = null;
			List<P> logs = remaining();
			logs.sort(Comparator.comparingInt(P::y).thenComparingDouble(l -> l.dist(bot.here())));
			for (P l : logs) {
				if (bot.hands.visible(l) != null) {
					cutting = l;
					break;
				}
			}
			if (cutting == null) {
				leaf = leafInFront(logs);
				if (leaf != null) return;
				to(Step.GO);
				return;
			}
		}
		BlockState s = bot.grid.state(cutting);
		int tool = bot.inv.toolFor(s);
		if (hadAxe && !(tool >= 0 && Inv.id(bot.player().getInventory().getItem(tool)).endsWith("_axe"))) {
			if (!needAxe && Config.restock && ChestRun.ready(bot)) {
				needAxe = true;
				goChest();
			} else {
				leave("쓸 수 있는 도끼가 없어요");
			}
			return;
		}
		switch (bot.hands.dig(cutting)) {
			case FAIL, NO_TOOL -> {
				skip.add(cutting);
				cutting = null;
			}
			case DONE -> {
				cutting = null;
				cutAny = true;
			}
			default -> { }
		}
	}
}
