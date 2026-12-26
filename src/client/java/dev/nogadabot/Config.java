package dev.nogadabot;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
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
	public static boolean seal = true;
	public static boolean fleeHome = true;
	public static boolean logout = true;
	// 작업
	public static boolean findOre = true;
	public static boolean deposit = true;
	public static boolean toolSwap = true;
	public static boolean moveStops = true;
	// 화면
	public static boolean hud = true;
	public static boolean hudRight = false;
	public static boolean sound = true;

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
		seal = flag(p, "seal", seal);
		fleeHome = flag(p, "fleeHome", fleeHome);
		logout = flag(p, "logout", logout);
		findOre = flag(p, "findOre", findOre);
		deposit = flag(p, "deposit", deposit);
		toolSwap = flag(p, "toolSwap", toolSwap);
		moveStops = flag(p, "moveStops", moveStops);
		hud = flag(p, "hud", hud);
		hudRight = flag(p, "hudRight", hudRight);
		sound = flag(p, "sound", sound);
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
		p.setProperty("seal", "" + seal);
		p.setProperty("fleeHome", "" + fleeHome);
		p.setProperty("logout", "" + logout);
		p.setProperty("findOre", "" + findOre);
		p.setProperty("deposit", "" + deposit);
		p.setProperty("toolSwap", "" + toolSwap);
		p.setProperty("moveStops", "" + moveStops);
		p.setProperty("hud", "" + hud);
		p.setProperty("hudRight", "" + hudRight);
		p.setProperty("sound", "" + sound);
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

	private static String server() {
		Minecraft mc = Minecraft.getInstance();
		ServerData d = mc.getCurrentServer();
		if (d != null) return d.isRealm() ? "realm:" + d.name : "server:" + d.ip;
		if (mc.getSingleplayerServer() != null) return "world:" + mc.getSingleplayerServer().getWorldData().getLevelName();
		return "unknown";
	}

	/** what: home 또는 chest */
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
		PLACES.setProperty(server() + "#" + what, dimension + ";" + p.x() + ";" + p.y() + ";" + p.z());
		write(PLACES, "nogadabot-places.properties");
	}
}
