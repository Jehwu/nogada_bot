package dev.nogadabot;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import dev.nogadabot.core.P;

import net.fabricmc.loader.api.FabricLoader;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

/** 설정값 (config/nogadabot.properties). 집과 상자 위치는 서버마다 따로 저장 */
public final class Config {
	// 생존
	public static boolean fight = true;
	public static boolean creeper = true;
	public static boolean shield = true;
	public static boolean enderman = true;
	public static boolean flee = true;
	public static boolean eat = true;
	public static boolean totem = true;
	public static boolean armor = true;
	public static boolean seal = true;
	public static boolean fleeHome = true;
	public static boolean logout = true;
	// 작업
	public static boolean findOre = true;
	public static boolean otherOres = false;
	public static boolean deposit = true;
	public static boolean restock = true;
	public static boolean storeAfter = false;
	public static boolean torch = true;
	public static boolean dropJunk = false;
	public static boolean reuseMine = true;
	public static boolean homeAfter = true;
	public static boolean toolSwap = true;
	public static boolean moveStops = true;
	/** 걸어갈 길이 없으면 블록을 놓으면서 이동 */
	public static boolean build = true;
	// 화면
	public static boolean hud = true;
	public static boolean hudRight = false;
	public static boolean sound = true;
	/** 주민작으로 뽑을 인챈트 (id=최소 레벨,...)와 최대 가격 */
	public static String wishes = "";
	public static int wishPrice = Wishes.MAX_PRICE;
	/** 처음 한 번만 단축키를 알려줌 */
	static boolean greeted = false;

	public static final int MAX_CHESTS = 40;
	private static final Properties PLACES = new Properties();

	public record Place(String dimension, P pos) {}

	private Config() {}

	private static Path file(String name) {
		return FabricLoader.getInstance().getConfigDir().resolve(name);
	}

	public static void load() {
		Properties p = new Properties();
		read(p, "nogadabot.properties");
		fight = flag(p, "fight", fight);
		creeper = flag(p, "creeper", creeper);
		shield = flag(p, "shield", shield);
		enderman = flag(p, "enderman", enderman);
		flee = flag(p, "flee", flee);
		eat = flag(p, "eat", eat);
		totem = flag(p, "totem", totem);
		armor = flag(p, "armor", armor);
		seal = flag(p, "seal", seal);
		fleeHome = flag(p, "fleeHome", fleeHome);
		logout = flag(p, "logout", logout);
		findOre = flag(p, "findOre", findOre);
		otherOres = flag(p, "otherOres", otherOres);
		deposit = flag(p, "deposit", deposit);
		restock = flag(p, "restock", restock);
		storeAfter = flag(p, "storeAfter", storeAfter);
		torch = flag(p, "torch", torch);
		dropJunk = flag(p, "dropJunk", dropJunk);
		reuseMine = flag(p, "reuseMine", reuseMine);
		homeAfter = flag(p, "homeAfter", homeAfter);
		toolSwap = flag(p, "toolSwap", toolSwap);
		moveStops = flag(p, "moveStops", moveStops);
		build = flag(p, "build", build);
		hud = flag(p, "hud", hud);
		hudRight = flag(p, "hudRight", hudRight);
		sound = flag(p, "sound", sound);
		greeted = flag(p, "greetedKeys", greeted);
		wishes = p.getProperty("wishes", wishes).replaceAll("[^a-z0-9_:/.=,-]", "");
		try {
			wishPrice = Math.clamp(Integer.parseInt(p.getProperty("wishPrice", "" + wishPrice)), 1, Wishes.MAX_PRICE);
		} catch (NumberFormatException e) {
			// 숫자가 아니면 기본값
		}
		read(PLACES, "nogadabot-places.properties");
	}

	public static void save() {
		Properties p = new Properties();
		p.setProperty("fight", "" + fight);
		p.setProperty("creeper", "" + creeper);
		p.setProperty("shield", "" + shield);
		p.setProperty("enderman", "" + enderman);
		p.setProperty("flee", "" + flee);
		p.setProperty("eat", "" + eat);
		p.setProperty("totem", "" + totem);
		p.setProperty("armor", "" + armor);
		p.setProperty("seal", "" + seal);
		p.setProperty("fleeHome", "" + fleeHome);
		p.setProperty("logout", "" + logout);
		p.setProperty("findOre", "" + findOre);
		p.setProperty("otherOres", "" + otherOres);
		p.setProperty("deposit", "" + deposit);
		p.setProperty("restock", "" + restock);
		p.setProperty("storeAfter", "" + storeAfter);
		p.setProperty("torch", "" + torch);
		p.setProperty("dropJunk", "" + dropJunk);
		p.setProperty("reuseMine", "" + reuseMine);
		p.setProperty("homeAfter", "" + homeAfter);
		p.setProperty("toolSwap", "" + toolSwap);
		p.setProperty("moveStops", "" + moveStops);
		p.setProperty("build", "" + build);
		p.setProperty("hud", "" + hud);
		p.setProperty("hudRight", "" + hudRight);
		p.setProperty("sound", "" + sound);
		p.setProperty("wishes", wishes);
		p.setProperty("wishPrice", "" + wishPrice);
		p.setProperty("greetedKeys", "" + greeted);
		write(p, "nogadabot.properties");
	}

	private static boolean flag(Properties p, String key, boolean def) {
		return Boolean.parseBoolean(p.getProperty(key, "" + def));
	}

	private static void read(Properties p, String name) {
		Path f = file(name);
		if (!Files.exists(f)) return;
		try (Reader r = Files.newBufferedReader(f)) {
			p.load(r);
		} catch (Exception e) {
			// 설정 파일이 깨졌으면 기본값 사용
		}
	}

	private static void write(Properties p, String name) {
		try {
			Files.createDirectories(file(name).getParent());
			try (Writer w = Files.newBufferedWriter(file(name))) {
				p.store(w, "nogada bot");
			}
		} catch (Exception e) {
			// 저장 실패는 무시
		}
	}

	static String server() {
		Minecraft mc = Minecraft.getInstance();
		ServerData d = mc.getCurrentServer();
		if (d != null) return d.isRealm() ? "realm:" + d.name : "server:" + d.ip;
		if (mc.getSingleplayerServer() != null) return "world:" + mc.getSingleplayerServer().getWorldData().getLevelName();
		return "unknown";
	}

	/** 서버마다 따로 기억하는 값 */
	static String memo(String key) {
		return PLACES.getProperty(server() + "#" + key);
	}

	static void setMemo(String key, String value) {
		String k = server() + "#" + key;
		if (value == null) PLACES.remove(k);
		else PLACES.setProperty(k, value);
		write(PLACES, "nogadabot-places.properties");
	}

	/** 보관 상자들 (지정한 순서대로) */
	public static List<Place> chests() {
		List<Place> out = new ArrayList<>();
		for (int i = 0; i < MAX_CHESTS; i++) {
			Place p = place(i == 0 ? "chest" : "chest" + i);
			if (p != null) out.add(p);
		}
		return out;
	}

	private static void saveChests(List<Place> list) {
		for (int i = 0; i < MAX_CHESTS; i++) {
			String key = server() + "#" + (i == 0 ? "chest" : "chest" + i);
			if (i < list.size()) PLACES.setProperty(key, text(list.get(i).dimension(), list.get(i).pos()));
			else PLACES.remove(key);
		}
		write(PLACES, "nogadabot-places.properties");
	}

	public static void addChest(String dimension, P pos) {
		List<Place> list = chests();
		if (list.size() >= MAX_CHESTS) list.remove(0);
		list.add(new Place(dimension, pos));
		saveChests(list);
	}

	public static void removeChest(String dimension, P pos) {
		List<Place> list = chests();
		list.removeIf(c -> c.dimension().equals(dimension) && c.pos().equals(pos));
		saveChests(list);
	}

	private static String text(String dimension, P p) {
		return dimension + ";" + p.x() + ";" + p.y() + ";" + p.z();
	}

	/** what: home, chest, death, 구역 모서리 등 */
	public static Place place(String what) {
		String v = PLACES.getProperty(server() + "#" + what);
		if (v == null) return null;
		try {
			String[] s = v.split(";");
			return new Place(s[0], new P(Integer.parseInt(s[1]), Integer.parseInt(s[2]), Integer.parseInt(s[3])));
		} catch (RuntimeException e) {
			return null;
		}
	}

	public static void setPlace(String what, String dimension, P p) {
		PLACES.setProperty(server() + "#" + what, text(dimension, p));
		write(PLACES, "nogadabot-places.properties");
	}
}
