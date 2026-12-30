package dev.nogadabot;

import java.util.ArrayList;
import java.util.List;

import dev.nogadabot.core.Grid;
import dev.nogadabot.core.P;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.Level;

/** 작업 시작, 예약, 이어서 하기 */
public final class Jobs {
	public static final int MAX_QUEUE = 9;
	private static final List<Job> QUEUE = new ArrayList<>();
	/** 마지막으로 하던 일 (이어서 하기용) */
	private static Job last;
	private static boolean loaded;

	private Jobs() {}

	private static void load() {
		if (loaded) return;
		loaded = true;
		String q = Config.memo("queue");
		if (q != null) {
			for (String s : q.split(",")) {
				Job j = Job.load(s);
				if (j != null) QUEUE.add(j);
			}
		}
		String l = Config.memo("last");
		if (l != null) last = Job.load(l);
	}

	/** 서버를 옮기면 그 서버의 예약을 다시 읽음 */
	static void reload() {
		loaded = false;
		QUEUE.clear();
		last = null;
	}

	private static void save() {
		StringBuilder b = new StringBuilder();
		for (Job j : QUEUE) b.append(b.isEmpty() ? "" : ",").append(j.save());
		Config.setMemo("queue", b.isEmpty() ? null : b.toString());
		Config.setMemo("last", last == null ? null : last.save());
	}

	public static List<Job> queue() {
		load();
		return QUEUE;
	}

	public static Job last() {
		load();
		return last;
	}

	public static boolean add(Job j) {
		load();
		if (QUEUE.size() >= MAX_QUEUE) return false;
		QUEUE.add(j);
		save();
		return true;
	}

	public static void remove(int i) {
		load();
		if (i >= 0 && i < QUEUE.size()) QUEUE.remove(i);
		save();
	}

	/** 다음 예약을 시작. 시작할 게 없으면 false */
	public static boolean next() {
		load();
		while (!QUEUE.isEmpty()) {
			Job j = QUEUE.remove(0);
			save();
			if (start(j)) return true;
		}
		return false;
	}

	/** 하던 일이 끝까지 안 됐을 때 남은 만큼 기억 */
	static void remember(Job job, int done) {
		load();
		if (job == null) return;
		if (job.count() == 0 || !job.counted()) last = job;
		else if (done < job.count()) last = job.withCount(job.count() - done);
		save();
	}

	static void forget() {
		load();
		last = null;
		save();
	}

	public static boolean resume() {
		load();
		if (last == null) {
			Bot.INSTANCE.say("이어서 할 작업이 없어요");
			return false;
		}
		return start(last);
	}

	/** 날거나 뭘 타고 있지 않은지 */
	static boolean onGround() {
		LocalPlayer p = Bot.INSTANCE.player();
		if (p == null) return false;
		if (!p.isSpectator() && !p.getAbilities().flying && !p.isPassenger()) return true;
		Bot.INSTANCE.say(p.isPassenger() ? "뭘 타고 있을 때는 집이나 좌표로 가는 것만 돼요. 내려서 다시 눌러 주세요" : "땅에 서 있을 때만 시작할 수 있어요");
		return false;
	}

	/** 이동은 말을 타고도 됨 */
	static boolean canTravel() {
		LocalPlayer p = Bot.INSTANCE.player();
		if (p == null) return false;
		if (!p.isPassenger()) return onGround();
		if (Rider.mounted(Bot.INSTANCE)) return true;
		Bot.INSTANCE.say(Rider.horse(p.getVehicle()) ? "길들이고 안장을 얹은 말만 몰 수 있어요" : "말, 당나귀, 노새, 낙타를 탔을 때만 이동할 수 있어요");
		return false;
	}

	/** 작업을 만들기만 함. 못 하면 이유를 말하고 null */
	static Task make(Bot b, Job job) {
		Ore ore = job.ore();
		return switch (job.kind()) {
			case MINE -> {
				if (b.inv.toolFor(ore.sample()) < 0) {
					b.say(ore.label + " 캘 수 있는 곡괭이가 없어요");
					yield null;
				}
				yield ore == Ore.STONE ? new StoneTask(b, job.count()) : new MineTask(b, ore, job.count());
			}
			case WOOD -> new WoodTask(b, job.count());
			case SAND, GRAVEL, DIRT -> new GatherTask(b, job.kind(), job.count());
			case FARM -> new FarmTask(b, job.count());
			case FISH -> FishTask.create(b, job.count());
			case DIG -> DigTask.create(b);
			case HUNT -> new HuntTask(b, job.count());
			case SMELT -> SmeltTask.create(b);
			case TRADE -> TradeTask.create(b);
			case PLANT -> new PlantTask(b, job.count(), null);
			case BUILD -> BuildTask.create(b);
		};
	}

	public static boolean start(Job job) {
		Bot b = Bot.INSTANCE;
		LocalPlayer p = b.player();
		if (p == null || !onGround()) return false;
		Ore ore = job.ore();
		if (job.kind() == Job.Kind.MINE && b.level().dimension() != (ore.nether() ? Level.NETHER : Level.OVERWORLD)) {
			b.say(ore.label + " 채굴은 " + (ore.nether() ? "네더" : "오버월드") + "에서만 돼요");
			return false;
		}
		b.prepare();
		P here = b.here();
		if ((b.grid.at(here) & Grid.OPEN) == 0 || (b.grid.at(here.add(0, -1, 0)) & Grid.FLOOR) == 0 && (b.grid.at(here) & Grid.WATER) == 0) {
			b.say("평평한 땅에 내려와서 다시 써 주세요");
			return false;
		}
		Task t = make(b, job);
		if (t == null) return false;
		b.start(t, job);
		b.say(job.text() + " 시작할게요" + (ore == Ore.EMERALD ? ". 에메랄드는 산에서만 나와요" : ""));
		return true;
	}
}
