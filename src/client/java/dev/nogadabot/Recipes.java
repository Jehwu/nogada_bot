package dev.nogadabot;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.fabricmc.loader.api.FabricLoader;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;

/** 게임 파일에 들어 있는 조합법. 재료 이름이 #으로 시작하면 태그(아무거나) */
final class Recipes {
	/** grid는 가로 w칸씩, 빈칸은 null. smelt면 화로에 굽는 것 */
	record Recipe(String result, int count, int w, int h, List<String> grid, boolean smelt) {
		/** 재료별 개수 */
		Map<String, Integer> parts() {
			Map<String, Integer> out = new java.util.LinkedHashMap<>();
			for (String s : grid) if (s != null) out.merge(s, 1, Integer::sum);
			return out;
		}

		boolean small() {
			return w <= 2 && h <= 2;
		}
	}

	private static Map<String, List<Recipe>> all;

	private Recipes() {}

	static List<Recipe> of(String result) {
		if (all == null) load();
		return all.getOrDefault(result, List.of());
	}

	private static void load() {
		all = new HashMap<>();
		var mod = FabricLoader.getInstance().getModContainer("minecraft");
		Path dir = mod.flatMap(m -> m.findPath("data/minecraft/recipe")).orElse(null);
		if (dir == null) {
			Bot.LOG.warn("조합법을 못 찾음");
			return;
		}
		try (Stream<Path> files = Files.list(dir)) {
			for (Path f : (Iterable<Path>) files.sorted()::iterator) {
				if (!f.toString().endsWith(".json")) continue;
				try (Reader r = Files.newBufferedReader(f)) {
					Recipe one = read(JsonParser.parseReader(r).getAsJsonObject());
					if (one != null && !tools(one)) all.computeIfAbsent(one.result(), k -> new ArrayList<>()).add(one);
				} catch (RuntimeException e) {
					Bot.LOG.debug("못 읽은 조합법 {}", f);
				}
			}
		} catch (java.io.IOException e) {
			Bot.LOG.warn("조합법을 못 읽음", e);
		}
	}

	/** 도구나 갑옷을 녹이는 조합법인지 */
	private static boolean tools(Recipe r) {
		for (String s : r.parts().keySet()) {
			if (!s.startsWith("#") && new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(s.split("\\|")[0]))).isDamageableItem()) return true;
		}
		return false;
	}

	private static Recipe read(JsonObject o) {
		String type = strip(o.get("type").getAsString());
		if (!Set.of("crafting_shaped", "crafting_shapeless", "smelting").contains(type)) return null;
		JsonElement r = o.get("result");
		String id = strip(r.isJsonObject() ? r.getAsJsonObject().get("id").getAsString() : r.getAsString());
		int count = r.isJsonObject() && r.getAsJsonObject().has("count") ? r.getAsJsonObject().get("count").getAsInt() : 1;
		// 이름표나 물약처럼 따로 붙는 게 있는 결과는 안 씀
		if (r.isJsonObject() && r.getAsJsonObject().has("components")) return null;
		List<String> grid = new ArrayList<>();
		if (type.equals("smelting")) {
			grid.add(part(o.get("ingredient")));
			return new Recipe(id, count, 1, 1, grid, true);
		}
		if (type.equals("crafting_shapeless")) {
			JsonArray a = o.getAsJsonArray("ingredients");
			for (JsonElement e : a) grid.add(part(e));
			int w = grid.size() <= 1 ? 1 : grid.size() <= 4 ? 2 : 3;
			while (grid.size() % w != 0) grid.add(null);
			return new Recipe(id, count, w, grid.size() / w, grid, false);
		}
		JsonArray rows = o.getAsJsonArray("pattern");
		JsonObject key = o.getAsJsonObject("key");
		int w = 0;
		for (JsonElement row : rows) w = Math.max(w, row.getAsString().length());
		for (JsonElement row : rows) {
			String s = row.getAsString();
			for (int i = 0; i < w; i++) {
				char c = i < s.length() ? s.charAt(i) : ' ';
				grid.add(c == ' ' ? null : part(key.get("" + c)));
			}
		}
		return new Recipe(id, count, w, rows.size(), grid, false);
	}

	/** 여러 개 중 하나면 "a|b" */
	private static String part(JsonElement e) {
		if (e.isJsonArray()) {
			List<String> l = new ArrayList<>();
			for (JsonElement x : e.getAsJsonArray()) l.add(part(x));
			return String.join("|", l);
		}
		return strip(e.getAsString());
	}

	private static String strip(String s) {
		return s.replace("minecraft:", "");
	}

	private static final Map<String, List<String>> OPTIONS = new HashMap<>();

	/** 재료 이름이 뜻하는 아이템들 */
	static List<String> options(String key) {
		if (!key.contains("|") && !key.startsWith("#")) return List.of(key);
		List<String> known = OPTIONS.get(key);
		if (known != null) return known;
		Set<String> seen = new HashSet<>();
		List<String> out = new ArrayList<>();
		for (String k : key.split("\\|")) {
			if (!k.startsWith("#")) {
				if (seen.add(k)) out.add(k);
				continue;
			}
			var tag = TagKey.create(Registries.ITEM, Identifier.withDefaultNamespace(k.substring(1)));
			for (var h : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) {
				String id = BuiltInRegistries.ITEM.getKey(h.value()).getPath();
				if (seen.add(id)) out.add(id);
			}
		}
		// 태그는 서버에 들어가야 채워지므로 비어 있으면 기억하지 않음
		if (!out.isEmpty()) OPTIONS.put(key, out);
		return out;
	}

	static boolean is(ItemStack s, String key) {
		return !s.isEmpty() && options(key).contains(Inv.id(s));
	}

	/** 화면에 보여 줄 이름 */
	static String label(String key) {
		switch (key) {
			case "#wooden_trapdoors" -> {
				return "나무 다락문";
			}
			case "#logs" -> {
				return "원목";
			}
			case "#beds" -> {
				return "침대";
			}
			case "#planks" -> {
				return "판자";
			}
			default -> { }
		}
		List<String> o = options(key);
		return o.isEmpty() ? key : Job.item(o.get(0)).getHoverName().getString();
	}
}
