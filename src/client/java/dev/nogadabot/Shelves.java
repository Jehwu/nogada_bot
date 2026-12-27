package dev.nogadabot;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import dev.nogadabot.core.P;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** 어떤 종류를 어느 상자에 넣을지. 상자마다 종류를 지정하고, 지정 안 한 종류는 나머지 상자로 감 */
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

	/** 이 상자에 넣기로 한 종류들. 종류 없이 지정한 상자는 나머지 상자로 침 */
	static Set<Shelf> pins(String dimension, P chest) {
		Set<Shelf> out = EnumSet.noneOf(Shelf.class);
		String v = Config.memo(pinKey(dimension, chest));
		if (v != null) for (Shelf s : Shelf.values()) if (Arrays.asList(v.split(",")).contains(s.name())) out.add(s);
		if (out.isEmpty()) out.add(Shelf.ETC);
		return out;
	}

	/** 그 종류 상자로 지정하거나 뺌. 지정했으면 true */
	static boolean toggle(ClientLevel level, String dimension, P at, Shelf shelf) {
		P known = known(level, dimension, at);
		P chest = known == null ? at : known;
		Set<Shelf> now = EnumSet.noneOf(Shelf.class);
		if (known != null && Config.memo(pinKey(dimension, chest)) != null) now.addAll(pins(dimension, chest));
		// 종류 없이 지정했던 상자는 나머지 상자였으니, 나머지를 누르면 빠져야 함
		else if (known != null && shelf == Shelf.ETC) now.add(Shelf.ETC);
		boolean added = !now.remove(shelf);
		if (added) now.add(shelf);
		if (known == null) Config.addChest(dimension, chest);
		if (now.isEmpty()) {
			Config.removeChest(dimension, chest);
			Config.setMemo(pinKey(dimension, chest), null);
		} else {
			Config.setMemo(pinKey(dimension, chest), String.join(",", now.stream().map(Shelf::name).toList()));
		}
		return added;
	}

	/** 그 종류로 지정한 상자 수 */
	static int count(String dimension, Shelf shelf) {
		return (int) chests(dimension).stream().filter(c -> pins(dimension, c).contains(shelf)).count();
	}

	/** 부수거나 옮겨서 없어진 상자는 목록에서 뺌 (불러온 청크만) */
	static void clean(ClientLevel level, String dimension) {
		for (P c : chests(dimension)) {
			if (level.getChunkSource().getChunk(c.x() >> 4, c.z() >> 4, ChunkStatus.FULL, false) == null) continue;
			if (ChestRun.isStorage(McGrid.name(level.getBlockState(new BlockPos(c.x(), c.y(), c.z()))))) continue;
			Config.removeChest(dimension, c);
			Config.setMemo(pinKey(dimension, c), null);
		}
	}

	/** 상자나 정한 종류가 바뀌면 자동으로 나눈 건 버리고 다시 정함 */
	private static String signature(String dimension) {
		StringBuilder b = new StringBuilder();
		for (P c : chests(dimension)) {
			b.append(key(c)).append('=').append(pins(dimension, c)).append(' ');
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

	/** 종류마다 넣을 상자들. 정한 상자가 없는 종류는 나머지 상자로, 그것도 없으면 안 들어 있음 */
	static Map<Shelf, List<P>> homes(String dimension) {
		Map<Shelf, List<P>> out = new EnumMap<>(Shelf.class);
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
		for (P c : chests(dimension)) for (Shelf s : pins(dimension, c)) out.computeIfAbsent(s, k -> new ArrayList<>()).add(c);
		// 상자를 안 정한 종류는 나머지 상자로
		List<P> open = out.get(Shelf.ETC);
		if (open != null) for (Shelf s : Shelf.values()) out.putIfAbsent(s, open);
		return out;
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
	 * 지정한 상자에 넣고, 넘치거나 지정 안 한 종류는 나머지 상자들에 나눔.
	 * 나머지 상자도 없으면 결과에 안 들어 있음 (있던 자리에 그대로 둠)
	 */
	static Map<Shelf, List<P>> assign(String dimension, List<P> chests, List<List<ItemStack>> contents, List<Integer> sizes) {
		int n = chests.size();
		int[] room = new int[n];
		int[] kinds = new int[n];
		List<Set<Shelf>> pins = new ArrayList<>();
		boolean anyOpen = false;
		for (int i = 0; i < n; i++) {
			room[i] = sizes.get(i);
			pins.add(pins(dimension, chests.get(i)));
			anyOpen |= pins.get(i).contains(Shelf.ETC);
		}
		List<ItemStack> all = new ArrayList<>();
		contents.forEach(all::addAll);
		Map<Shelf, Integer> need = need(all);
		Map<Shelf, List<P>> before = homes(dimension);
		Map<Shelf, List<P>> out = new EnumMap<>(Shelf.class);

		List<Shelf> rest = new ArrayList<>();
		for (Shelf s : Shelf.values()) {
			if (s != Shelf.ETC && pins.stream().noneMatch(p -> p.contains(s))) {
				if (anyOpen) {
					rest.add(s);
				} else {
					// 갈 데가 없는 종류는 있던 자리를 계속 차지함
					for (int i = 0; i < n; i++) for (ItemStack x : contents.get(i)) if (Shelf.of(x) == s) room[i]--;
				}
			}
		}
		for (Shelf s : Shelf.values()) {
			if (s == Shelf.ETC || rest.contains(s) || pins.stream().noneMatch(p -> p.contains(s))) continue;
			int left = need.getOrDefault(s, 0);
			List<P> at = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				if (!pins.get(i).contains(s)) continue;
				at.add(chests.get(i));
				int put = Math.max(0, Math.min(left, room[i]));
				room[i] -= put;
				left -= put;
			}
			out.put(s, at);
			need.put(s, left);
			if (left > 0 && anyOpen) rest.add(s);
		}
		if (!anyOpen) return out;
		rest.add(Shelf.ETC);

		// 지난번에 정한 나머지 상자에 그대로 들어가면 안 바꿈
		for (Shelf s : List.copyOf(rest)) {
			List<P> old = before.getOrDefault(s, List.of());
			int i = old.size() == 1 && !out.containsKey(s) ? chests.indexOf(old.get(0)) : -1;
			int left = need.getOrDefault(s, 0);
			if (i < 0 || !pins.get(i).contains(Shelf.ETC) || room[i] < left) continue;
			out.put(s, new ArrayList<>(old));
			room[i] -= left;
			kinds[i]++;
			rest.remove(s);
		}
		rest.sort(Comparator.comparing((Shelf s) -> -need.getOrDefault(s, 0)));
		for (Shelf s : rest) {
			int left = need.getOrDefault(s, 0);
			List<P> at = out.computeIfAbsent(s, k -> new ArrayList<>());
			do {
				int best = -1;
				double bestScore = 0;
				for (int i = 0; i < n; i++) {
					if (!pins.get(i).contains(Shelf.ETC) || at.contains(chests.get(i)) || left > 0 && room[i] <= 0) continue;
					int here = 0;
					for (ItemStack x : contents.get(i)) if (Shelf.of(x) == s) here++;
					double score = (room[i] >= left ? 1e5 : room[i] * 100) - kinds[i] * 1000 + here;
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
				at.add(chests.get(best));
			} while (left > 0);
			if (at.isEmpty()) out.remove(s);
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
