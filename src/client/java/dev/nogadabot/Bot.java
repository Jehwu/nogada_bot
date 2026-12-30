package dev.nogadabot;

import dev.nogadabot.core.Grid;
import dev.nogadabot.core.P;
import dev.nogadabot.core.PathSearch;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

/** 전체 조종. 매 틱: 생존 먼저, 안전하면 작업 */
public final class Bot {
	public static final Bot INSTANCE = new Bot();
	static final Logger LOG = LoggerFactory.getLogger("노가다 봇");

	final Minecraft mc = Minecraft.getInstance();
	final BotInput input = new BotInput();
	final Look look = new Look(this);
	final Hands hands = new Hands(this);
	final Inv inv = new Inv(this);
	private Survival survival;
	McGrid grid;
	private Task task;
	private LocalPlayer body;
	private ClientLevel world;
	private boolean surviving;
	private Job job;
	/** 심부름을 시킨 작업. 지금 작업이 끝나면 여기로 돌아감 */
	private BuildTask boss;
	/** 이번 작업에 쓴 틱과 캔 블록 수 */
	private int ticks;
	private int broken;
	private int placed;
	/** 다 했는데 아직 공중이라 땅에 닿기를 기다리는 중이면 끝낼 때 할 말 */
	private String landing;
	private int landingTicks;

	private Bot() {}

	LocalPlayer player() {
		return mc.player;
	}

	ClientLevel level() {
		return mc.level;
	}

	public boolean active() {
		return task != null;
	}

	public Task task() {
		return task;
	}

	public String status() {
		return surviving ? survival.status() : task == null ? "" : boss != null ? boss.errandStatus(task) : task.status();
	}

	PathSearch.Cost avoid() {
		return survival.avoid();
	}

	boolean threatened() {
		return survival.threatened();
	}

	public boolean inDanger() {
		return surviving && survival.danger();
	}

	/** 지금 발을 두고 있는 칸. 반블록이나 흙길 위면 그 윗칸 */
	P here() {
		// 말을 타고 있으면 말이 서 있는 칸
		net.minecraft.world.entity.Entity p = player().getVehicle() != null ? player().getVehicle() : player();
		int x = (int) Math.floor(p.getX());
		int y = (int) Math.floor(p.getY() + 0.01);
		int z = (int) Math.floor(p.getZ());
		if ((grid.at(x, y, z) & Grid.OPEN) == 0) y++;
		if (grid.stand(x, y, z) || !p.onGround()) return new P(x, y, z);
		// 블록 끝에 걸쳐 서 있으면 실제로 딛고 있는 옆 칸
		P best = new P(x, y, z);
		double bestD = 0.85;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if (!grid.stand(x + dx, y, z + dz)) continue;
				double d = Math.hypot(x + dx + 0.5 - p.getX(), z + dz + 0.5 - p.getZ());
				if (d < bestD) {
					bestD = d;
					best = new P(x + dx, y, z + dz);
				}
			}
		}
		return best;
	}

	String dimension() {
		return level().dimension().identifier().toString();
	}

	// ───────── 시작과 정지 ─────────

	/** 작업 준비. 작업을 만들기 전에 불러야 함 */
	void prepare() {
		if (active()) {
			Jobs.remember(job, task.done());
			halt();
		}
		world = level();
		grid = new McGrid(world);
		survival = new Survival(this);
		watchFarm();
	}

	/** 밭은 농사할 때와 이미 밭 위에 서 있을 때만 밟고 지나감 */
	private void watchFarm() {
		LocalPlayer p = player();
		grid.walkOnFarm = task instanceof FarmTask
				|| (grid.at((int) Math.floor(p.getX()), (int) Math.floor(p.getY() - 0.1), (int) Math.floor(p.getZ())) & Grid.FARM) != 0;
	}

	void start(Task t, Job job) {
		Picker.stop();
		Site.stop();
		task = t;
		this.job = job;
		ticks = 0;
		broken = 0;
		placed = 0;
		surviving = false;
		body = player();
		input.clear();
		body.input = input;
	}

	/** 작업을 이어받음 (생존 상태 유지) */
	void change(Task t) {
		task.closed();
		grid.onWalls = false;
		if (boss != null) boss.closed();
		boss = null;
		task = t;
	}

	/** 하던 작업을 잠깐 두고 다른 작업을 시킴 */
	void errand(BuildTask from, Task t) {
		boss = from;
		grid.onWalls = false;
		task = t;
	}

	/** 심부름이 끝났으면 원래 작업으로. 심부름이 아니었으면 false */
	private boolean back(boolean ok, String message) {
		if (boss == null) return false;
		BuildTask b = boss;
		boss = null;
		LOG.info("심부름 {}: {}", ok ? "끝" : "실패", message);
		task.closed();
		hands.release();
		input.clear();
		if (player().containerMenu != player().inventoryMenu) player().closeContainer();
		landing = null;
		landingTicks = 0;
		task = b;
		b.returned(ok, message);
		return true;
	}

	/** 화면에 보일 작업 (심부름 중이면 시킨 쪽) */
	Task shown() {
		return boss != null ? boss : task;
	}

	void countPlaced() {
		placed++;
	}

	int placed() {
		return placed;
	}

	/** 서버까지 갔다 오는 데 걸리는 틱 (최대 1초) */
	int delay() {
		var info = player().connection.getPlayerInfo(player().getUUID());
		return info == null ? 2 : Math.clamp(info.getLatency() / 50 + 1, 1, 20);
	}

	int broken() {
		return broken;
	}

	void countBroken() {
		broken++;
	}

	/** 지금 속도로 남은 시간(초). 아직 모르면 -1 */
	public int secondsLeft() {
		if (boss != null || task == null || task.total() <= 0 || task.done() < 2 || task.done() >= task.total()) return -1;
		return (int) ((long) ticks * (task.total() - task.done()) / task.done() / 20);
	}

	static String time(int seconds) {
		if (seconds < 60) return seconds + "초";
		int m = seconds / 60;
		return m < 60 ? m + "분" : m / 60 + "시간 " + m % 60 + "분";
	}

	private String summary() {
		return time(ticks / 20) + " 걸림" + (broken > 0 ? ", 블록 " + broken + "개 캠" : "");
	}

	/** 집으로 도망가기 전에 하던 일을 기억 */
	void saveProgress() {
		Jobs.remember(job, task.done());
		job = null;
	}

	/** 사람이 멈추거나 더 못 할 때. 예약도 멈춤 */
	public void stop(String reason) {
		if (!active()) return;
		String title = shown().title();
		int done = shown().done();
		int total = shown().total();
		Jobs.remember(job, done);
		halt();
		say(title + " 정지: " + reason + (total > 0 ? " (" + done + "/" + total + ")" : ""));
		if (!Jobs.queue().isEmpty()) say("예약이 " + Jobs.queue().size() + "개 남아 있어요. 메뉴에서 시작할 수 있어요");
		ding(false);
	}

	/** 목표를 채움: 다음 예약을 하거나 집으로 */
	void complete(String message) {
		// 떨어지는 중에 끝내면 상자와 집으로 갈 길을 못 찾음
		if (!player().onGround() && !player().isInWater() && landingTicks < 40) {
			landing = message;
			return;
		}
		if (back(true, message)) return;
		say(message + " (" + summary() + ")");
		ding(true);
		Jobs.forget();
		halt();
		nextOrHome(null);
	}

	/** 이 작업은 더 못 하지만 위험하진 않음: 다음 예약으로 */
	void giveUp(String reason) {
		if (back(false, reason)) return;
		say(task.title() + ": " + reason + (task.total() > 0 ? " (" + task.done() + "/" + task.total() + ")" : ""));
		ding(false);
		Jobs.remember(job, task.done());
		halt();
		nextOrHome(reason);
	}

	private void nextOrHome(String reason) {
		if (Config.storeAfter && ChestRun.ready(this) && StoreTask.anything(this)) {
			prepare();
			P at = here();
			if (grid.stand(at.x(), at.y(), at.z())) {
				start(new StoreTask(this, true), null);
				return;
			}
		}
		moveOn();
	}

	/** 작업을 끝내고 상자에 넣은 뒤 */
	void afterStore() {
		halt();
		moveOn();
	}

	private void moveOn() {
		if (Jobs.next()) return;
		Config.Place home = Config.place("home");
		if (!Config.homeAfter || home == null || !home.dimension().equals(dimension())) return;
		prepare();
		P at = here();
		if (at.dist(home.pos()) < 3 || !grid.stand(at.x(), at.y(), at.z())) return;
		start(new GoTask(this, home.pos(), null), null);
	}

	/** 이동만 하는 작업이 끝남 */
	void finish(String message) {
		halt();
		say(message);
		ding(true);
	}

	private void halt() {
		if (task != null) task.closed();
		if (boss != null) boss.closed();
		boss = null;
		task = null;
		landing = null;
		landingTicks = 0;
		job = null;
		surviving = false;
		input.clear();
		if (mc.player != null) {
			hands.release();
			if (mc.player.containerMenu != mc.player.inventoryMenu) mc.player.closeContainer();
			if (mc.player.input == input) mc.player.input = new KeyboardInput(mc.options);
		}
		Hooks.keepMining = false;
		Hooks.keepUsing = false;
	}

	void say(String message) {
		LOG.info(message);
		if (mc.player == null) return;
		mc.gui.hud.getChat().addClientSystemMessage(Component.literal("[노가다 봇] ").withStyle(ChatFormatting.GOLD)
				.append(Component.literal(message).withStyle(ChatFormatting.WHITE)));
	}

	private void ding(boolean good) {
		if (!Config.sound) return;
		var s = good ? SoundEvents.NOTE_BLOCK_BELL : SoundEvents.NOTE_BLOCK_BASS;
		mc.getSoundManager().play(SimpleSoundInstance.forUI(s, 1.0F, 0.8F));
	}

	// ───────── 매 틱 ─────────

	public void tick() {
		if (!active()) return;
		LocalPlayer p = player();
		if (p == null || level() == null) {
			Jobs.remember(job, task.done());
			halt();
			return;
		}
		if (p.isDeadOrDying()) {
			P at = new P(p.blockPosition().getX(), p.blockPosition().getY(), p.blockPosition().getZ());
			Config.setPlace("death", dimension(), at);
			stop("죽었어요 (" + at + "). 부활한 뒤 메뉴에서 '죽은 곳으로'를 누르면 물건을 주우러 가요");
			return;
		}
		if (p != body || level() != world || p.input != input) {
			stop("월드나 차원이 바뀌었어요");
			return;
		}
		if (mc.isPaused()) return;
		if (Config.moveStops && userMoved()) {
			stop("직접 움직임");
			return;
		}

		// 게임이 갑자기 꺼져도 이어서 할 수 있게
		if (++ticks % 1200 == 0) Jobs.remember(job, task.done());
		grid.refresh();
		watchFarm();
		look.begin();
		hands.begin();
		inv.tick();
		input.clear();

		boolean was = surviving;
		surviving = player().isPassenger() ? survival.riding() : survival.tick();
		if (active() && !surviving) {
			if (was) task.resume();
			if (landing != null) {
				landingTicks++;
				complete(landing);
			} else {
				task.tick();
			}
		}
		if (!active()) return;

		if (inv.busy() && !inDanger()) input.clear();
		hands.end();
		look.apply();
	}

	private boolean userMoved() {
		if (mc.gui.screen() != null) return false;
		var o = mc.options;
		return o.keyUp.isDown() || o.keyDown.isDown() || o.keyLeft.isDown() || o.keyRight.isDown() || o.keyJump.isDown()
				|| o.keyAttack.isDown() || o.keyUse.isDown();
	}

}
