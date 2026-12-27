package dev.nogadabot;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.trading.MerchantOffer;

/** 주민작으로 뽑고 싶은 인챈트들 (id → 최소 레벨) */
public final class Wishes {
	public static final int MAX_PRICE = 64;
	/** 많이 찾는 순서. 나머지는 뒤에 */
	private static final List<String> POPULAR = List.of("mending", "efficiency", "unbreaking", "fortune", "silk_touch", "sharpness", "protection", "looting",
			"feather_falling", "sweeping_edge", "power", "infinity", "fire_aspect", "respiration", "aqua_affinity", "depth_strider");

	private Wishes() {}

	static String id(Holder<Enchantment> h) {
		return h.unwrapKey().map(k -> k.identifier().getNamespace().equals("minecraft") ? k.identifier().getPath() : k.identifier().toString()).orElse("?");
	}

	/** 주민이 팔 수 있는 인챈트 (저주 빼고) */
	static List<Holder<Enchantment>> all() {
		List<Holder<Enchantment>> out = new ArrayList<>();
		var level = Minecraft.getInstance().level;
		if (level == null) return out;
		for (var h : level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getTagOrEmpty(EnchantmentTags.TRADEABLE)) if (!h.is(EnchantmentTags.CURSE)) out.add(h);
		out.sort(java.util.Comparator.comparingInt(h -> {
			int i = POPULAR.indexOf(id(h));
			return i < 0 ? POPULAR.size() : i;
		}));
		return out;
	}

	static Map<String, Integer> picked() {
		Map<String, Integer> out = new LinkedHashMap<>();
		for (String s : Config.wishes.split(",")) {
			int i = s.lastIndexOf('=');
			if (i > 0) out.put(s.substring(0, i), Integer.parseInt(s.substring(i + 1)));
		}
		return out;
	}

	/** level이 0이면 뺌 */
	public static void set(String id, int level) {
		Map<String, Integer> now = picked();
		if (level <= 0) now.remove(id);
		else now.put(id, level);
		StringBuilder b = new StringBuilder();
		now.forEach((k, v) -> b.append(b.isEmpty() ? "" : ",").append(k).append('=').append(v));
		Config.wishes = b.toString();
		Config.save();
	}

	/** "효율 V", 더 높은 레벨도 되면 "효율 III 이상" */
	static String name(Holder<Enchantment> h, int min) {
		return Enchantment.getFullname(h, min).getString() + (min < h.value().getMaxLevel() ? " 이상" : "");
	}

	static List<String> names() {
		Map<String, Integer> now = picked();
		return all().stream().filter(h -> now.containsKey(id(h))).map(h -> name(h, now.get(id(h)))).toList();
	}

	/** 한 번 바꿀 때마다 나올 확률로 계산한 평균 횟수. 고른 게 없으면 0 */
	static int average() {
		var level = Minecraft.getInstance().level;
		if (level == null) return 0;
		Map<String, Integer> now = picked();
		int n = 0;
		double hit = 0;
		for (var h : level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getTagOrEmpty(EnchantmentTags.TRADEABLE)) {
			n++;
			int max = h.value().getMaxLevel();
			Integer min = now.get(id(h));
			if (min != null) hit += (max - min + 1.0) / max;
		}
		// 첫 거래 두 개는 종이, 책장, 인챈트 책 중에서 골라짐
		return hit <= 0 ? 0 : (int) Math.ceil(n / hit * 1.5);
	}

	static boolean isBook(MerchantOffer o) {
		return Inv.id(o.getResult()).equals("enchanted_book");
	}

	static int price(MerchantOffer o) {
		int n = 0;
		for (ItemStack s : new ItemStack[] {o.getCostA(), o.getCostB()}) if (Inv.id(s).equals("emerald")) n += s.getCount();
		return n;
	}

	/** 책에 붙은 인챈트 "수선 I" */
	static String text(MerchantOffer o) {
		var e = o.getResult().get(DataComponents.STORED_ENCHANTMENTS);
		if (e == null) return "?";
		return String.join(", ", e.entrySet().stream().map(x -> Enchantment.getFullname(x.getKey(), x.getIntValue()).getString()).toList());
	}

	/** 고른 인챈트인지 (가격은 안 봄) */
	static boolean wanted(MerchantOffer o) {
		var e = o.getResult().get(DataComponents.STORED_ENCHANTMENTS);
		if (e == null) return false;
		Map<String, Integer> now = picked();
		return e.entrySet().stream().anyMatch(x -> x.getIntValue() >= now.getOrDefault(id(x.getKey()), 999));
	}
}
