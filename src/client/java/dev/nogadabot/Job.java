package dev.nogadabot;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** 할 일 하나 (예: 다이아 64개). count가 0이면 끝없이 */
public record Job(Kind kind, Ore ore, int count) {
	public enum Kind {
		MINE("채굴", "iron_pickaxe", "광물을 캐요."),
		WOOD("벌목", "oak_log", "근처 나무를 캐고 떨어진 원목을 주워요. 막는 나뭇잎은 부숴요."),
		SAND("모래", "sand", "근처 땅 위의 모래를 겉에서부터 얕게 캐요."),
		GRAVEL("자갈", "gravel", "근처 땅 위의 자갈을 겉에서부터 얕게 캐요."),
		DIRT("흙", "dirt", "근처 땅의 흙을 겉에서부터 얕게 캐요. 건물 근처는 안 건드려요."),
		FARM("농사", "wheat", "다 자란 밀, 당근, 감자, 비트를 캐고 다시 심어요."),
		FISH("낚시", "fishing_rod", "물을 바라보고 시작하면 낚시를 해요."),
		DIG("구역 파기", "iron_shovel", "두 모서리로 정한 구역을 위에서부터 파요."),
		HUNT("사냥", "iron_sword", "제자리에서 손이 닿는 몬스터를 잡아요. 몬스터 타워용이에요."),
		SMELT("굽기", "furnace", "갖고 있는 원석과 날고기를 근처 화로에 나눠 넣고 꺼내요."),
		TRADE("주민작", "lectern", "원하는 인챈트가 나올 때까지 독서대를 부쉈다가 다시 놓아요."),
		PLANT("작물 구하기", "sugar_cane", "근처에 자란 사탕수수와 대나무를 밑동만 남기고 캐요."),
		BUILD("팜 짓기", "piston", "팜을 골라서 자리를 정하면 재료를 구해서 지어요.");

		final String label;
		final String icon;
		final String help;

		Kind(String label, String icon, String help) {
			this.label = label;
			this.icon = icon;
			this.help = help;
		}
	}

	static ItemStack item(String id) {
		return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(id)));
	}

	public String label() {
		return kind == Kind.MINE ? ore.label : kind.label;
	}

	/** "다이아 64개" */
	public String text() {
		if (!counted()) return label();
		return label() + (count == 0 ? " 끝없이" : " " + count + (kind == Kind.FISH ? "번" : kind == Kind.HUNT ? "마리" : "개"));
	}

	/** 개수를 정하는 작업인지 */
	public boolean counted() {
		return kind != Kind.DIG && kind != Kind.SMELT && kind != Kind.TRADE && kind != Kind.BUILD;
	}

	public ItemStack icon() {
		return kind == Kind.MINE ? ore.icon() : item(kind.icon);
	}

	Job withCount(int n) {
		return new Job(kind, ore, n);
	}

	String save() {
		return kind + ":" + (ore == null ? "-" : ore) + ":" + count;
	}

	static Job load(String s) {
		try {
			String[] p = s.split(":");
			return new Job(Kind.valueOf(p[0]), p[1].equals("-") ? null : Ore.valueOf(p[1]), Integer.parseInt(p[2]));
		} catch (RuntimeException e) {
			return null;
		}
	}
}
