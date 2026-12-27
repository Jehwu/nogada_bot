package dev.nogadabot;

import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** 상자 정리할 때 쓰는 물건 종류. 적힌 순서대로 상자에 들어감 */
public enum Shelf {
	TOOLS("도구", "iron_pickaxe", "곡괭이, 도끼, 칼, 활, 양동이"),
	ARMOR("갑옷", "iron_chestplate", "투구, 흉갑, 겉날개"),
	MINERALS("광물", "diamond", "원석, 주괴, 석탄, 레드스톤"),
	WOOD("나무", "oak_log", "원목, 판자, 계단, 울타리, 문"),
	STONE("돌·흙", "cobblestone", "조약돌, 흙, 모래, 자갈"),
	BLOCKS("블록", "bricks", "벽돌, 유리, 양털, 화로"),
	FOOD("음식·농사", "bread", "음식, 씨앗, 밀, 사탕수수"),
	DROPS("몹 재료", "bone", "뼈, 실, 화약, 가죽"),
	ETC("나머지", "chest", "상자를 따로 안 정한 종류는 전부 여기로 가요");

	public final String label;
	final String icon;
	final String examples;

	Shelf(String label, String icon, String examples) {
		this.label = label;
		this.icon = icon;
		this.examples = examples;
	}

	/** 종류, 그 안의 묶음 (원목 0, 판자 1, 나머지 2처럼), 묶음 안의 순서 */
	record Spot(Shelf shelf, int band, int order) {}

	private static final Map<Item, Spot> SPOTS = new HashMap<>();
	private static List<String> woods;

	private static final List<String> TOOL_TYPES = List.of("_pickaxe", "_axe", "_shovel", "_hoe", "_sword", "_spear");
	private static final List<String> TOOL_NAMES = List.of("trident", "mace", "bow", "crossbow", "arrow", "spectral_arrow", "tipped_arrow", "shield",
			"fishing_rod", "shears", "flint_and_steel", "brush", "spyglass", "carrot_on_a_stick", "warped_fungus_on_a_stick",
			"bucket", "water_bucket", "lava_bucket", "compass", "recovery_compass", "clock", "lead", "firework_rocket", "totem_of_undying");
	private static final List<String> ARMOR_TYPES = List.of("_helmet", "_chestplate", "_leggings", "_boots", "elytra", "_armor");
	private static final List<String> MATERIALS = List.of("netherite", "diamond", "iron", "golden", "copper", "chainmail", "stone", "leather", "wooden");

	private static final List<String> METALS = List.of("diamond", "emerald", "netherite", "ancient_debris", "gold", "iron", "copper", "charcoal", "coal",
			"redstone", "lapis", "quartz", "amethyst");
	private static final Set<String> MINERAL_NAMES = Set.of("diamond", "emerald", "coal", "charcoal", "redstone", "lapis_lazuli", "quartz", "amethyst_shard",
			"ancient_debris", "netherite_scrap", "diamond_block", "emerald_block", "gold_block", "iron_block", "copper_block", "coal_block", "redstone_block",
			"lapis_block", "netherite_block", "raw_gold", "raw_iron", "raw_copper", "raw_gold_block", "raw_iron_block", "raw_copper_block");

	private static final List<String> WOOD_REST = List.of("_stairs", "_slab", "_fence", "_fence_gate", "_door", "_trapdoor", "_pressure_plate", "_button",
			"_hanging_sign", "_sign", "_shelf", "_chest_boat", "_boat", "_chest_raft", "_raft", "_sapling", "_leaves");
	private static final List<String> WOOD_NAMES = List.of("stick", "crafting_table", "chest", "trapped_chest", "barrel", "ladder", "bowl", "composter", "bookshelf",
			"chiseled_bookshelf", "lectern");

	private static final List<String> STONES = List.of("cobblestone", "stone", "deepslate", "granite", "diorite", "andesite", "tuff", "calcite", "dripstone",
			"sulfur", "cinnabar", "dirt", "podzol", "mycelium", "mud", "clay", "sand", "sandstone", "gravel", "flint", "snow", "snowball", "ice",
			"obsidian", "netherrack", "nylium", "basalt", "blackstone", "soil", "magma", "moss");

	private static final Set<String> FARM = Set.of("wheat", "sugar_cane", "sugar", "egg", "brown_egg", "blue_egg", "cake", "bone_meal", "nether_wart", "pumpkin",
			"carved_pumpkin", "melon", "hay_block", "cactus", "kelp", "dried_kelp_block", "cocoa_beans", "red_mushroom", "brown_mushroom", "pitcher_pod", "milk_bucket");
	private static final List<String> DROP_NAMES = List.of("rotten_flesh", "bone", "string", "gunpowder", "spider_eye", "fermented_spider_eye", "slime_ball", "ender_pearl",
			"ender_eye", "leather", "feather", "ink_sac", "glow_ink_sac", "rabbit_hide", "rabbit_foot", "phantom_membrane", "blaze_rod", "blaze_powder", "breeze_rod",
			"ghast_tear", "magma_cream", "shulker_shell", "nautilus_shell", "prismarine_shard", "prismarine_crystals", "turtle_scute", "armadillo_scute", "honeycomb",
			"wither_skeleton_skull", "nether_star");

	static Spot spot(ItemStack s) {
		return SPOTS.computeIfAbsent(s.getItem(), i -> find(s));
	}

	static Shelf of(ItemStack s) {
		return spot(s).shelf;
	}

	/** 정리 순서. 같은 물건은 많은 칸부터 */
	static final Comparator<ItemStack> ORDER = Comparator
			.comparing((ItemStack s) -> spot(s).shelf)
			.thenComparing(s -> spot(s).band)
			.thenComparing(s -> spot(s).order)
			.thenComparing(s -> BuiltInRegistries.ITEM.getId(s.getItem()))
			.thenComparing(s -> s.getHoverName().getString())
			.thenComparing(s -> s.getComponents().hashCode())
			.thenComparing(s -> -s.getCount())
			.thenComparing(ItemStack::getDamageValue);

	private static int suffix(List<String> ends, String id) {
		// 긴 이름부터 봐야 _hanging_sign이 _sign으로 안 잡힘
		int best = -1;
		for (int i = 0; i < ends.size(); i++) {
			if (id.endsWith(ends.get(i)) && (best < 0 || ends.get(i).length() > ends.get(best).length())) best = i;
		}
		return best;
	}

	private static int prefix(List<String> starts, String id) {
		int best = -1;
		for (int i = 0; i < starts.size(); i++) {
			String w = starts.get(i);
			if ((id.equals(w) || id.startsWith(w + "_")) && (best < 0 || w.length() > starts.get(best).length())) best = i;
		}
		return best;
	}

	private static int material(String id) {
		int m = prefix(MATERIALS, id);
		return m < 0 ? MATERIALS.size() : m;
	}

	/** 나무 이름들 (판자가 있는 나무 전부) */
	private static List<String> woods() {
		if (woods == null) {
			woods = BuiltInRegistries.ITEM.keySet().stream().filter(k -> k.getNamespace().equals("minecraft") && k.getPath().endsWith("_planks"))
					.sorted(Comparator.comparing(k -> BuiltInRegistries.ITEM.getId(BuiltInRegistries.ITEM.getValue(k))))
					.map(k -> k.getPath().substring(0, k.getPath().length() - 7)).toList();
		}
		return woods;
	}

	private static Spot find(ItemStack s) {
		String id = Inv.id(s);
		List<String> words = Arrays.asList(id.split("_"));

		int t = suffix(TOOL_TYPES, id);
		if (t >= 0) return new Spot(TOOLS, 0, t * 100 + material(id));
		t = TOOL_NAMES.indexOf(id);
		if (t >= 0) return new Spot(TOOLS, 0, 1000 + t);
		t = suffix(ARMOR_TYPES, id);
		if (t >= 0) return new Spot(ARMOR, 0, t * 100 + material(id));
		if (s.isDamageableItem()) return new Spot(TOOLS, 0, 2000);

		if (MINERAL_NAMES.contains(id) || id.endsWith("_ore") || id.endsWith("_ingot") || id.endsWith("_nugget")) {
			int m = METALS.size();
			for (int i = METALS.size() - 1; i >= 0; i--) if (id.contains(METALS.get(i))) m = i;
			int form = id.endsWith("_ore") ? 3 : id.endsWith("_block") ? 2 : id.endsWith("_nugget") ? 1 : 0;
			return new Spot(MINERALS, 0, m * 10 + form);
		}

		int d = DROP_NAMES.indexOf(id);
		if (d >= 0) return new Spot(DROPS, 0, d);
		if (id.endsWith("_seeds") || FARM.contains(id)) return new Spot(FOOD, 1, 0);
		if (s.has(DataComponents.FOOD)) return new Spot(FOOD, 0, Inv.goodFood(s) ? 0 : 1);

		if (id.equals("grass_block")) return new Spot(STONE, 0, STONES.indexOf("dirt"));
		if (id.endsWith("_spawn_egg")) return new Spot(ETC, 0, 0);
		boolean concrete = id.contains("concrete") || id.contains("glass");
		for (int i = 0; i < STONES.size() && !concrete; i++) if (words.contains(STONES.get(i))) return new Spot(STONE, 0, i);

		String bare = id.startsWith("stripped_") ? id.substring(9) : id;
		int w = prefix(woods(), bare);
		if (w >= 0) {
			if (id.endsWith("_planks")) return new Spot(WOOD, 1, w);
			boolean log = bare.endsWith("_log") || bare.endsWith("_stem") || bare.equals("bamboo_block");
			boolean bark = bare.endsWith("_wood") || bare.endsWith("_hyphae");
			if (log || bark) return new Spot(WOOD, 0, w * 10 + (bark ? 2 : 0) + (bare.equals(id) ? 0 : 1));
			int r = suffix(WOOD_REST, id);
			return new Spot(WOOD, 2, (r < 0 ? WOOD_REST.size() : r) * 100 + w);
		}
		if (WOOD_NAMES.contains(id)) return new Spot(WOOD, 2, 5000 + WOOD_NAMES.indexOf(id));

		if (s.getItem() instanceof BlockItem && !id.endsWith("shulker_box")) return new Spot(BLOCKS, 0, 0);
		return new Spot(ETC, 0, 0);
	}

	// ───────── 상자 안 배치 ─────────

	/** 칸마다 놓을 물건. 종류가 바뀌면 되도록 새 줄에서 시작 */
	static ItemStack[] layout(List<ItemStack> stacks, int size) {
		List<ItemStack> sorted = stacks.stream().sorted(ORDER).toList();
		for (int level = 2; level >= 0; level--) {
			ItemStack[] out = new ItemStack[size];
			Arrays.fill(out, ItemStack.EMPTY);
			int at = 0;
			Spot last = null;
			boolean fits = true;
			for (ItemStack s : sorted) {
				Spot now = spot(s);
				boolean newLine = last != null && (level >= 1 && now.shelf != last.shelf || level == 2 && now.shelf == last.shelf && now.band != last.band);
				if (newLine) at = (at + 8) / 9 * 9;
				if (at >= size) {
					fits = false;
					break;
				}
				out[at++] = s;
				last = now;
			}
			if (fits) return out;
		}
		throw new IllegalStateException("칸보다 물건이 많음");
	}
}
