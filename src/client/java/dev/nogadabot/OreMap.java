package dev.nogadabot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import dev.nogadabot.core.P;

import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** 서버가 보내준 주변 청크를 훑어서 광물 위치를 모아 둠 (예전 구조물 탐지기의 광물 표시와 같은 방식) */
final class OreMap {
	private static final int RADIUS = 10;
	private static final int CHUNKS_PER_TICK = 6;

	private final Bot bot;
	private final Ore ore;
	private final Map<Long, List<P>> byChunk = new HashMap<>();
	private final List<int[]> queue = new ArrayList<>();
	private int timer;
	private boolean ready;

	OreMap(Bot bot, Ore ore) {
		this.bot = bot;
		this.ore = ore;
	}

	private static long key(int cx, int cz) {
		return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
	}

	/** 처음 한 바퀴를 다 훑었는지 */
	boolean ready() {
		return ready;
	}

	void tick() {
		if (timer-- <= 0) {
			timer = 20;
			enqueue();
		}
		for (int i = 0; i < CHUNKS_PER_TICK && !queue.isEmpty(); i++) {
			int[] c = queue.remove(queue.size() - 1);
			scan(c[0], c[1]);
		}
		if (queue.isEmpty()) ready = true;
	}

	private void enqueue() {
		int cx = bot.here().x() >> 4;
		int cz = bot.here().z() >> 4;
		queue.clear();
		Set<Long> near = new HashSet<>();
		for (int dx = -RADIUS; dx <= RADIUS; dx++) {
			for (int dz = -RADIUS; dz <= RADIUS; dz++) {
				long k = key(cx + dx, cz + dz);
				near.add(k);
				if (!byChunk.containsKey(k) && chunk(cx + dx, cz + dz) != null) queue.add(new int[] {cx + dx, cz + dz});
			}
		}
		byChunk.keySet().removeIf(k -> !near.contains(k));
		// 뒤에서부터 꺼내므로 가까운 청크를 뒤로
		queue.sort(Comparator.comparingInt((int[] c) -> (c[0] - cx) * (c[0] - cx) + (c[1] - cz) * (c[1] - cz)).reversed());
	}

	private LevelChunk chunk(int cx, int cz) {
		return bot.level().getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false) instanceof LevelChunk c ? c : null;
	}

	private void scan(int cx, int cz) {
		LevelChunk chunk = chunk(cx, cz);
		if (chunk == null) return;
		List<P> found = new ArrayList<>();
		LevelChunkSection[] sections = chunk.getSections();
		for (int i = 0; i < sections.length; i++) {
			LevelChunkSection s = sections[i];
			if (s == null || s.hasOnlyAir() || !s.maybeHas(ore::is)) continue;
			int baseY = chunk.getSectionYFromSectionIndex(i) << 4;
			for (int y = 0; y < 16; y++) {
				for (int z = 0; z < 16; z++) {
					for (int x = 0; x < 16; x++) {
						if (ore.is(s.getBlockState(x, y, z))) found.add(new P((cx << 4) + x, baseY + y, (cz << 4) + z));
					}
				}
			}
		}
		byChunk.put(key(cx, cz), found);
	}

	/** 가장 빨리 갈 수 있을 것 같은 광물. 없으면 null */
	P nearest(P from, Predicate<P> usable) {
		List<P> all = new ArrayList<>();
		for (List<P> l : byChunk.values()) {
			l.removeIf(p -> !ore.is(bot.grid.state(p)));
			all.addAll(l);
		}
		all.sort(Comparator.comparingDouble(p -> cost(from, p)));
		for (P p : all) if (usable.test(p) && !deepDark(p)) return p;
		return null;
	}

	/** 워든이 나오는 곳은 광물이 있어도 안 감 */
	private boolean deepDark(P p) {
		return p.y() < 0 && bot.level().getBiome(new net.minecraft.core.BlockPos(p.x(), p.y(), p.z())).is(net.minecraft.world.level.biome.Biomes.DEEP_DARK);
	}

	/** 계단은 한 칸 내려가려면 한 칸 나아가야 함 */
	private static double cost(P a, P b) {
		double dy = Math.abs(a.y() - b.y());
		return Math.max(a.flatDist(b), dy) + 0.5 * dy;
	}

	int count() {
		int n = 0;
		for (List<P> l : byChunk.values()) n += l.size();
		return n;
	}
}
