package dev.nogadabot;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import dev.nogadabot.core.P;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

/** 상자가 여러 개일 때 어떤 종류를 어느 상자에 넣을지. 직접 정한 것이 먼저고, 나머지는 정리할 때 알아서 정함 */
final class Shelves {
	private Shelves() {}

	/** 이 차원에 있는 보관 상자들 */
	static List<P> chests(String dimension) {
		List<P> out = new ArrayList<>();
		for (Config.Place c : Config.chests()) if (c.dimension().equals(dimension)) out.add(c.pos());
		return out;
	}

	private static String key(P p) {
		return p.x() + "," + p.y() + "," + p.z();
	}

	private static String pinKey(String dimension, P chest) {
		return "shelf;" + dimension + ";" + key(chest);
	}

	/** 직접 정한 종류. 안 정했으면 null (자동) */
	static Shelf pin(String dimension, P chest) {
		String v = Config.memo(pinKey(dimension, chest));
		for (Shelf s : Shelf.values()) if (s.name().equals(v)) return s;
		return null;
	}

	static void setPin(String dimension, P chest, Shelf shelf) {
		Config.setMemo(pinKey(dimension, chest), shelf == null ? null : shelf.name());
	}

	/** 상자나 정한 종류가 바뀌면 자동으로 나눈 건 버리고 다시 정함 */
	private static String signature(String dimension) {
		StringBuilder b = new StringBuilder();
		for (P c : chests(dimension)) {
			Shelf p = pin(dimension, c);
			b.append(key(c)).append(p == null ? "" : "=" + p.name()).append(' ');
		}
		return b.toString().trim();
	}

	static void saveHomes(String dimension, Map<Shelf, List<P>> homes) {
		StringBuilder b = new StringBuilder(signature(dimension)).append('|');
		for (var e : homes.entrySet()) {
			b.append(e.getKey().name());
			for (P p : e.getValue()) b.append(':').append(key(p));
			b.append(';');
		}
		Config.setMemo("homes;" + dimension, b.toString());
	}

	/** 종류마다 넣을 상자들. 아직 정리한 적이 없으면 직접 정한 것만 */
	static Map<Shelf, List<P>> homes(String dimension) {
		Map<Shelf, List<P>> out = new EnumMap<>(Shelf.class);
		if (!Config.byShelf) return out;
		String v = Config.memo("homes;" + dimension);
		int bar = v == null ? -1 : v.indexOf('|');
		if (bar >= 0 && v.substring(0, bar).equals(signature(dimension))) {
			try {
				for (String part : v.substring(bar + 1).split(";")) {
					String[] f = part.split(":");
					List<P> at = new ArrayList<>();
					for (String s : Arrays.asList(f).subList(1, f.length)) {
						String[] n = s.split(",");
						at.add(new P(Integer.parseInt(n[0]), Integer.parseInt(n[1]), Integer.parseInt(n[2])));
					}
					out.put(Shelf.valueOf(f[0]), at);
				}
				return out;
			} catch (RuntimeException e) {
				out.clear();
			}
		}
		for (P c : chests(dimension)) {
			Shelf s = pin(dimension, c);
			if (s != null) out.computeIfAbsent(s, k -> new ArrayList<>()).add(c);
		}
		return out;
	}

	/** 이 상자에 들어가는 종류 이름들. 없으면 빈 글자 */
	static String label(Map<Shelf, List<P>> homes, P chest) {
		StringBuilder b = new StringBuilder();
		for (Shelf s : Shelf.values()) if (homes.getOrDefault(s, List.of()).contains(chest)) b.append(b.isEmpty() ? "" : ", ").append(s.label);
		return b.toString();
	}

	/** 큰 상자의 반대쪽 칸. 아니면 null */
	static P otherHalf(ClientLevel level, P chest) {
		BlockPos at = new BlockPos(chest.x(), chest.y(), chest.z());
		BlockState s = level.getBlockState(at);
		if (!(s.getBlock() instanceof ChestBlock) || s.getValue(ChestBlock.TYPE) == ChestType.SINGLE) return null;
		BlockPos o = ChestBlock.getConnectedBlockPos(at, s);
		return new P(o.getX(), o.getY(), o.getZ());
	}

	/** 이미 지정한 상자면 그 자리 (큰 상자는 어느 쪽을 봐도 같은 상자). 아니면 null */
	static P known(ClientLevel level, String dimension, P chest) {
		List<P> all = chests(dimension);
		if (all.contains(chest)) return chest;
		P other = otherHalf(level, chest);
		return other != null && all.contains(other) ? other : null;
	}

	// ───────── 나누기 ─────────

	/**
	 * 종류마다 상자를 정함. contents와 sizes는 상자마다 든 물건과 칸 수.
	 * 직접 정한 상자 → 지난번에 정한 상자 → 맡은 종류가 적은 상자 순서로 고르고, 넘치면 여러 상자에 나눔
	 */
	static Map<Shelf, List<P>> assign(String dimension, List<P> chests, List<List<ItemStack>> contents, List<Integer> sizes) {
		int n = chests.size();
		int[] room = new int[n];
		int[] kinds = new int[n];
		boolean[] pinned = new boolean[n];
		for (int i = 0; i < n; i++) {
			room[i] = sizes.get(i);
			pinned[i] = pin(dimension, chests.get(i)) != null;
		}
		List<ItemStack> all = new ArrayList<>();
		contents.forEach(all::addAll);
		Map<Shelf, Integer> need = need(all);
		Map<Shelf, List<P>> before = homes(dimension);
		Map<Shelf, List<P>> out = new EnumMap<>(Shelf.class);

		for (Shelf s : Shelf.values()) {
			int left = need.getOrDefault(s, 0);
			List<P> at = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				if (pin(dimension, chests.get(i)) != s) continue;
				at.add(chests.get(i));
				int put = Math.min(left, room[i]);
				room[i] -= put;
				left -= put;
			}
			out.put(s, at);
			need.put(s, left);
		}
		for (Shelf s : Shelf.values()) {
			int left = need.get(s);
			List<P> old = before.getOrDefault(s, List.of());
			if (!out.get(s).isEmpty() || old.size() != 1) continue;
			int i = chests.indexOf(old.get(0));
			if (i < 0 || pinned[i] || room[i] < left) continue;
			out.get(s).add(old.get(0));
			room[i] -= left;
			kinds[i]++;
			need.put(s, 0);
		}
		List<Shelf> rest = new ArrayList<>(List.of(Shelf.values()));
		rest.removeIf(s -> need.get(s) == 0 && !out.get(s).isEmpty());
		rest.sort(java.util.Comparator.comparing((Shelf s) -> -need.get(s)));
		for (Shelf s : rest) {
			int left = need.get(s);
			do {
				int best = -1;
				double bestScore = 0;
				for (int i = 0; i < n; i++) {
					if (out.get(s).contains(chests.get(i)) || left > 0 && room[i] == 0) continue;
					int here = 0;
					for (ItemStack x : contents.get(i)) if (Shelf.of(x) == s) here++;
					double score = (pinned[i] ? 0 : 1e6) + (room[i] >= left ? 1e5 : room[i] * 100) - kinds[i] * 1000 + here;
					if (best < 0 || score > bestScore) {
						bestScore = score;
						best = i;
					}
				}
				if (best < 0) break;
				int put = Math.min(left, room[best]);
				room[best] -= put;
				left -= put;
				kinds[best]++;
				out.get(s).add(chests.get(best));
			} while (left > 0);
		}
		return out;
	}

	/** 합치고 나면 종류마다 몇 칸이 필요한지 */
	private static Map<Shelf, Integer> need(List<ItemStack> all) {
		Map<Shelf, Integer> out = new EnumMap<>(Shelf.class);
		List<ItemStack> kinds = new ArrayList<>();
		List<Integer> counts = new ArrayList<>();
		for (ItemStack s : all) {
			int i = 0;
			while (i < kinds.size() && !ItemStack.isSameItemSameComponents(kinds.get(i), s)) i++;
			if (i == kinds.size()) {
				kinds.add(s);
				counts.add(0);
			}
			counts.set(i, counts.get(i) + s.getCount());
		}
		for (int i = 0; i < kinds.size(); i++) {
			int max = kinds.get(i).getMaxStackSize();
			out.merge(Shelf.of(kinds.get(i)), (counts.get(i) + max - 1) / max, Integer::sum);
		}
		return out;
	}
}
