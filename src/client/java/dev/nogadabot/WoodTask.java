package dev.nogadabot;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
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

/** 벌목: 땅에 선 채로 손이 닿는 원목을 캠. 가리거나 길을 막는 자연 나뭇잎은 부숨 */
final class WoodTask implements Task {
	private enum Step { FIND, GO, CUT, PICKUP, CHEST }

	private static final double REACH = 4.3;
	/** 나무 하나에서 부수는 나뭇잎 수 */
	private static final int MAX_LEAVES = 60;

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
	/** 나뭇잎만 뚫고 지나갈 수 있는 길 */
	private final Grid leafy = this::leafy;

	WoodTask(Bot bot, int total) {
		this.bot = bot;
		this.total = total;
		this.startCount = bot.inv.count(WoodTask::isLog);
		this.walker = new Walker(bot);
		this.chest = new ChestRun(bot, WoodTask::isLog, WoodTask::isAxe);
		this.pickup = new Pickup(bot, WoodTask::isLog, false);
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
		if (step != Step.CHEST && step != Step.PICKUP && full()) {
			bot.complete("벌목 끝! 원목 " + done() + "개");
			return;
		}
		switch (step) {
			case FIND -> find();
			case GO -> go();
			case CUT -> cut();
			case PICKUP -> {
				if (leaf != null || leavesCut < MAX_LEAVES && (leaf = leafUnderLog()) != null) {
					if (bot.hands.dig(leaf) == Hands.Result.WORKING) return;
					leavesCut++;
					leaf = null;
					pickup.again();
					return;
				}
				if (!pickup.tick()) return;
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

	private void find() {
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
			if (logs.isEmpty() || cutTrips >= 6) {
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

	/** 캔 원목이 나뭇잎 위에 걸려 있으면 그 잎 */
	private P leafUnderLog() {
		for (var e : bot.level().entitiesForRendering()) {
			if (!(e instanceof ItemEntity item) || !item.isAlive() || !isLog(item.getItem()) || !item.onGround() || item.distanceTo(bot.player()) > 6) continue;
			P under = new P((int) Math.floor(e.getX()), (int) Math.floor(e.getY() - 0.2), (int) Math.floor(e.getZ()));
			if (naturalLeaf(under) && bot.hands.visible(under) != null) return under;
		}
		return null;
	}

	private void giveUpTree() {
		leaf = null;
		skip.addAll(tree);
		pickup.reset();
		to(cutTrips == 0 ? Step.FIND : Step.PICKUP);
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
			case DONE -> cutting = null;
			default -> { }
		}
	}
}
